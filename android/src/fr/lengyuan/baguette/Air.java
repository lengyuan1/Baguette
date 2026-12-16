package fr.lengyuan.baguette;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;

/**
 * Orientation du telephone, exprimee en lacet (gauche/droite) et tangage (haut/bas).
 *
 * <p>On prefere le vecteur de rotation : il est deja fusionne par le systeme
 * (gyroscope + accelerometre + magnetometre quand la puce existe), donc le lacet ne
 * derive pas. Sur les telephones sans magnetometre on retombe sur le vecteur de jeu,
 * qui ne bouge pas non plus mais dont le lacet derive lentement : d'ou le bouton de
 * recalibrage dans l'interface.</p>
 */
public class Air implements SensorEventListener {

    public interface Ecoute {
        void surVisee(float lacet, float tangage);
    }

    private static final float RAD = (float) (180.0 / Math.PI);

    /** On vise avec le haut du telephone, comme une telecommande ou un pointeur laser. */
    public static final int AXE_HAUT = 0;
    /** On vise avec la camera arriere : le telephone est tenu face a l'ecran. */
    public static final int AXE_ARRIERE = 1;

    private final SensorManager gestes;
    private final Sensor capteur;
    private final float[] rotation = new float[9];
    private Ecoute ecoute;
    private boolean actif;
    private int axe = AXE_HAUT;
    private volatile float lacet;
    private volatile float tangage;
    private volatile float horizontal = 1f;
    private volatile boolean pret;
    private HandlerThread fil;
    private Handler filMessages;

    /** Historique court (8 mesures = 80 ms a 100 Hz) pour retrouver la pose d'avant le choc. */
    private static final int HIST = 8;
    private final float[] instantLacet = new float[HIST];
    private final float[] instantTangage = new float[HIST];
    private final long[] instantQuand = new long[HIST];
    private final boolean[] instantValide = new boolean[HIST];
    private int instantTete;

    public Air(Context contexte) {
        gestes = (SensorManager) contexte.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = null;
        if (gestes != null) {
            s = gestes.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (s == null) {
                s = gestes.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            }
        }
        capteur = s;
    }

    public boolean disponible() {
        return capteur != null;
    }

    public boolean pret() {
        return pret;
    }

    public void brancher(Ecoute e) {
        ecoute = e;
    }

    public int axe() {
        return axe;
    }

    /** Change l'axe de visee ; la calibration devient caduque, a refaire. */
    public void setAxe(int nouveau) {
        axe = nouveau;
    }

    public void demarrer() {
        if (gestes == null || capteur == null || actif) {
            return;
        }
        actif = true;
        // Les mesures arrivent sur leur propre fil : meme si l'affichage prend 10 ms a
        // redessiner, la visee n'est plus retardee. C'est ce qui faisait "pas collant".
        fil = new HandlerThread("baguette-capteur");
        fil.start();
        filMessages = new Handler(fil.getLooper());
        // Priorite d'affichage : le systeme livre les mesures avant les taches de fond.
        filMessages.post(new Runnable() {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(
                        android.os.Process.THREAD_PRIORITY_DISPLAY);
            }
        });
        int periode = 10000; // 100 Hz : deux fois plus reactif que SENSOR_DELAY_GAME
        if (capteur.getMinDelay() > periode) {
            periode = capteur.getMinDelay();
        }
        gestes.registerListener(this, capteur, periode, filMessages);
    }

    public void arreter() {
        if (gestes == null || !actif) {
            return;
        }
        actif = false;
        gestes.unregisterListener(this);
        if (fil != null) {
            fil.quitSafely();
            fil = null;
            filMessages = null;
        }
    }

    public float lacet() {
        return lacet;
    }

    public float tangage() {
        return tangage;
    }

    /**
     * Longueur de la composante horizontale de la visee, entre 0 (telephone pointe vers le
     * sol ou le plafond) et 1 (a l'horizontale). En dessous de 0,45 le lacet devient
     * instable : le moindre tremblement fait partir le curseur.
     */
    public float horizontal() {
        return horizontal;
    }

    /**
     * Visee telle qu'elle etait il y a environ {@code ms} millisecondes.
     *
     * Le doigt qui touche l'ecran secoue le telephone de 1 a 3 degres en 30 a 80 ms, et ce
     * choc arrive au capteur AVANT que Android ne nous livre le ACTION_DOWN : figer la
     * valeur courante, c'est figer deja secoue. On garde donc 80 ms d'historique et on
     * relit la pose d'avant le choc.
     *
     * @return {lacet, tangage} ou null si l'historique est encore vide
     */
    public synchronized float[] viseeIlYa(int ms) {
        int n = 0;
        for (int i = 0; i < HIST; i++) {
            if (instantValide[i]) {
                n++;
            }
        }
        if (n == 0) {
            return null;
        }
        long cible = System.nanoTime() - ms * 1000000L;
        int meilleur = -1;
        long ecart = Long.MAX_VALUE;
        for (int i = 0; i < HIST; i++) {
            if (!instantValide[i]) {
                continue;
            }
            long d = Math.abs(instantQuand[i] - cible);
            if (d < ecart) {
                ecart = d;
                meilleur = i;
            }
        }
        if (meilleur < 0) {
            return null;
        }
        return new float[]{instantLacet[meilleur], instantTangage[meilleur]};
    }

    @Override
    public void onSensorChanged(SensorEvent evenement) {
        float[] v = evenement.values;
        if (v.length < 3) {
            return;
        }
        SensorManager.getRotationMatrixFromVector(rotation, v);
        // Dans le repere monde d'Android : X = est, Y = nord, Z = vertical (ciel).
        float est;
        float nord;
        float haut;
        if (axe == AXE_HAUT) {
            // Axe +Y du telephone : le bord haut sert de canon.
            est = rotation[1];
            nord = rotation[4];
            haut = rotation[7];
        } else {
            // Axe -Z : la camera arriere regarde vers l'ecran.
            est = -rotation[2];
            nord = -rotation[5];
            haut = -rotation[8];
        }
        float norme = (float) Math.sqrt(est * est + nord * nord + haut * haut);
        if (norme < 1e-4f) {
            return;
        }
        est /= norme;
        nord /= norme;
        haut /= norme;
        // Lacet : angle dans le plan horizontal (0 = nord, positif vers l'est).
        lacet = (float) Math.atan2(est, nord) * RAD;
        // Tangage : elevation au-dessus de l'horizon, positif vers le haut.
        tangage = (float) Math.asin(Math.max(-1f, Math.min(1f, haut))) * RAD;
        horizontal = (float) Math.sqrt(est * est + nord * nord);
        pret = true;
        memoriser(lacet, tangage);
        if (ecoute != null) {
            ecoute.surVisee(lacet, tangage);
        }
    }

    private synchronized void memoriser(float la, float ta) {
        instantLacet[instantTete] = la;
        instantTangage[instantTete] = ta;
        instantQuand[instantTete] = System.nanoTime();
        instantValide[instantTete] = true;
        instantTete = (instantTete + 1) % HIST;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int precision) {
        // rien : le recalibrage manuel suffit
    }
}
