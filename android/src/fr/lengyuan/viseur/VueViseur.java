package fr.lengyuan.viseur;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;

/**
 * Tout l'ecran est dessine ici : une seule vue, aucun fichier de mise en page.
 * Deux facons de bouger le curseur : viser avec le telephone, ou glisser le doigt.
 */
public class VueViseur extends View {

    private static final int FOND = 0xFF0E1116;
    private static final int SURFACE = 0xFF151A21;
    private static final int SURFACE2 = 0xFF1C222B;
    private static final int BORD = 0xFF252C37;
    private static final int TXT = 0xFFE6EAF0;
    private static final int TXT_DOUX = 0xFF8A93A0;
    private static final int BLEU = 0xFF4B84F7;
    private static final int VERT = 0xFF3DD68C;
    private static final int ORANGE = 0xFFE8A33D;

    private static final int MODE_AIR = 0;
    private static final int MODE_PAD = 1;
    private static final int CALIBRAGE_ETAPES = 5;

    private final Reseau reseau = new Reseau();
    private final Air air;
    private final Vibrator vibreur;

    private float dp;
    private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trait = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Typeface police;
    private Typeface policeGras;

    private int margeHaut;
    private int margeBas;

    private final RectF zoneEtat = new RectF();
    private final RectF[] zoneMode = {new RectF(), new RectF()};
    private final RectF zonePad = new RectF();
    private final RectF zoneGauche = new RectF();
    private final RectF zoneDroite = new RectF();
    private final RectF zoneMolette = new RectF();
    private final RectF zonePlus = new RectF();
    private final RectF zoneRecalibrer = new RectF();
    private final RectF zoneAxe = new RectF();
    private final RectF zoneSensMoins = new RectF();
    private final RectF zoneSensPlus = new RectF();
    private final RectF[] zoneNudge = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF zoneCalibrage = new RectF();
    private final RectF zoneBureau = new RectF();
    private final RectF zoneMaj = new RectF();
    private final RectF[][] zoneTouches = {{new RectF(), new RectF(), new RectF(),
            new RectF(), new RectF()}, {new RectF(), new RectF(), new RectF(),
            new RectF(), new RectF()}};
    private final RectF rr = new RectF();
    private final RectF rr2 = new RectF();

    private volatile int mode = MODE_AIR;
    private volatile boolean plusOuvert;
    private volatile int axe = Air.AXE_HAUT;

    private String hoteNom = "";
    private String hoteIp = "";
    private String codeEnCours;
    private Runnable surHoteTrouve;
    private Runnable demandeMaj;
    private volatile boolean connecte;
    private String messageEtat = "";

    private volatile float viseeX = 0.5f;
    private volatile float viseeY = 0.5f;
    private volatile long dernierEnvoi;
    private volatile float dernierX = -1;
    private volatile float dernierY = -1;

    private volatile boolean calibrage;
    private int etapeCalibrage;
    private final float[] lacets = new float[CALIBRAGE_ETAPES];
    private final float[] tangages = new float[CALIBRAGE_ETAPES];
    private volatile float lacet0, tangage0, porteeG = 20f, porteeD = 20f, porteeHt = 14f, porteeBs = 14f;
    private volatile float sensibilite = 0.85f;
    private String messageCalibrage = "";
    private final java.util.ArrayList<float[]> historique = new java.util.ArrayList<float[]>();
    private volatile boolean calibre;
    private long calibrageBattement;
    private boolean sansGyro;
    private float dernierLacetBrut = Float.NaN;
    private float dernierTangageBrut;
    private int sauts;

    private float doigtX, doigtY;
    private boolean doigtPose;
    private long doigtDebut;
    private float cumulX, cumulY;
    private float pincementY;

    // --- le clic ne doit pas deplacer le curseur ---
    /** Visee gelee : le doigt touche l'ecran, on ne bouge plus le curseur. */
    private volatile boolean gele;
    private volatile boolean doigtLeve;
    private long geleDepuis;
    private long stableDepuis;
    private float lacetGele;
    private float tangageGele;
    private long dernierClic;
    /** Ecart residuel a resorber en douceur quand la visee reprend apres un clic. */
    private float rattrapX;
    private float rattrapY;

    // --- gestes : appui = clic, appui maintenu = glisser, deux doigts = clic droit / molette
    /** Debut de l'appui en cours, 0 si le doigt n'a pas commence sur le pave. */
    private long presseDepuis;
    /** Bouton gauche garde enfonce : on glisse (deplacer une fenetre, selectionner). */
    private boolean glisse;
    /** Deux doigts poses : clic droit s'ils ne bougent pas, defilement s'ils glissent. */
    private boolean deuxDoigts;
    private boolean defile;
    private float moletteY;
    private float moletteAccum;
    /** Le doigt qui reste apres un geste a deux doigts ne doit pas cliquer. */
    private boolean ignorerLeve;

    /** Decalage de finesse, en fraction d'ecran, pour corriger la parallaxe. */
    private volatile float decalageX;
    private volatile float decalageY;

    private Runnable demandeConnexion;

    // --- micro-interactions : ressort des boutons, apparition du tiroir, balayage d'etat
    /** Progression du ressort de chaque bouton (0 = relache, 1 = enfonce). */
    private final float[] ressort = new float[6];
    private final float[] ressortVitesse = new float[6];
    private final boolean[] ressortPresse = new boolean[6];
    private boolean ressortAnime;
    private long tiroirDepuis;
    private long modeDepuis;
    private long calibrageDepuis;

    public VueViseur(Context contexte) {
        super(contexte);
        dp = contexte.getResources().getDisplayMetrics().density;
        air = new Air(contexte);
        vibreur = (Vibrator) contexte.getSystemService(Context.VIBRATOR_SERVICE);
        sansGyro = !air.disponible();
        axe = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getInt("axe", Air.AXE_HAUT);
        air.setAxe(axe);
        sensibilite = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("sensibilite", 0.85f);
        decalageX = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("decalageX", 0f);
        decalageY = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("decalageY", 0f);
        // Le calibrage est garde : sinon il faudrait refaire les 5 etapes a chaque
        // demarrage (et apres chaque mise a jour). Le bouton "重新校准" reste la pour ca.
        lacet0 = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_lacet", 0f);
        tangage0 = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_tangage", 0f);
        porteeG = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_gauche", 0f);
        porteeD = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_droite", 0f);
        porteeHt = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_haut", 0f);
        porteeBs = contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .getFloat("cal_bas", 0f);
        calibre = porteeG > 0f && porteeD > 0f && porteeHt > 0f && porteeBs > 0f
                && contexte.getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                        .getInt("cal_axe", -1) == axe;
        if (calibre) {
            // Rien a refaire : on vise directement des la premiere image.
            viseeX = 0.5f;
            viseeY = 0.5f;
        }
        try {
            police = Typeface.createFromAsset(contexte.getAssets(), "fonts/Roboto-Regular.ttf");
            policeGras = Typeface.createFromAsset(contexte.getAssets(), "fonts/Roboto-Bold.ttf");
        } catch (RuntimeException e) {
            police = Typeface.SANS_SERIF;
            policeGras = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        }
        trait.setStyle(Paint.Style.STROKE);
        trait.setStrokeWidth(1.2f * dp);
        reseau.brancher(new Reseau.Ecoute() {
            @Override
            public void surHote(Reseau.Hote hote) {
                if (hote.ip != null) {
                    hoteIp = hote.ip;
                    hoteNom = hote.nom;
                    if (surHoteTrouve != null) {
                        surHoteTrouve.run();
                    }
                }
                invalidate();
            }

            @Override
            public void surAppariement(boolean accepte, int largeur, int hauteur) {
                connecte = accepte;
                if (accepte) {
                    String ip = reseau.cible();
                    if (ip != null && codeEnCours != null) {
                        getContext().getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                                .edit().putString("ip", ip).putString("code", codeEnCours).apply();
                    }
                    vibration(18);
                    if (mode == MODE_AIR && !sansGyro && !calibre) {
                        demarrerCalibrage();
                    } else {
                        reseau.position(32768, 32768);
                    }
                }
                invalidate();
            }

            @Override
            public void surEtat(boolean ok) {
                connecte = ok;
                invalidate();
            }
        });
        air.brancher(new Air.Ecoute() {
            @Override
            public void surVisee(float lacet, float tangage) {
                synchronized (historique) {
                    historique.add(new float[]{lacet, tangage});
                    while (historique.size() > 20) {
                        historique.remove(0);
                    }
                }
                if (mode == MODE_AIR && connecte && calibre && !calibrage) {
                    viser(lacet, tangage);
                }
            }
        });
        reseau.demarrer();
    }

    public void reveiller() {
        reseau.demarrer();
        if (mode == MODE_AIR) {
            air.demarrer();
        }
        invalidate();
    }

    public void endormir() {
        air.arreter();
    }

    public void definirMarges(int haut, int bas) {
        margeHaut = haut;
        margeBas = bas;
        invalidate();
    }

    public Reseau reseau() {
        return reseau;
    }

    public void surDemandeConnexion(Runnable r) {
        demandeConnexion = r;
    }

    public void surDemandeMaj(Runnable r) {
        demandeMaj = r;
    }

    public boolean enCalibrage() {
        return calibrage;
    }

    public void chercher() {
        reseau.decouvrir();
        invalidate();
    }

    public String hoteIp() {
        return hoteIp;
    }

    public boolean connecte() {
        return connecte;
    }

    public void surHoteTrouve(Runnable r) {
        surHoteTrouve = r;
    }

    public void connecterA(String ip, String code) {
        hoteNom = ip;
        codeEnCours = code;
        reseau.apparier(ip, code);
        invalidate();
    }

    public void oublierHote() {
        reseau.oublier();
        connecte = false;
        invalidate();
    }

    // ------------------------------------------------------------- visee

    /**
     * Position ecran (0..1) pour un ecart d'angle donne, sans effet de bord.
     * Projection gnomonique : on convertit l'angle en tangente, comme un vrai rayon qui
     * touche l'ecran. Les cotes gauche/droite et haut/bas sont mesures separement, donc un
     * telephone tenu de travers reste juste.
     */
    private float[] positionDepuis(float dx, float dy) {
        float ux = tangenteRapport(dx, dx >= 0 ? porteeD : porteeG);
        float uy = tangenteRapport(dy, dy >= 0 ? porteeHt : porteeBs);
        float nx = 0.5f + 0.5f * ux * sensibilite + decalageX;
        float ny = 0.5f - 0.5f * uy * sensibilite + decalageY;
        return new float[]{Math.max(0f, Math.min(1f, nx)), Math.max(0f, Math.min(1f, ny))};
    }

    private void viser(float lacet, float tangage) {
        // Telephone pointe vers le sol ou le plafond : le lacet n'a plus de sens, on gele
        // le curseur au lieu de le laisser partir dans un coin.
        if (air.horizontal() < 0.45f) {
            return;
        }
        // Un boussole qui hoquette peut sauter de 180 degres d'un coup : on ignore les
        // sauts isoles (mais on les accepte s'ils persistent, l'utilisateur a peut-etre
        // vraiment retourne le telephone).
        if (!Float.isNaN(dernierLacetBrut)) {
            float sautLacet = Math.abs(deltaAngle(lacet - dernierLacetBrut));
            float sautTangage = Math.abs(tangage - dernierTangageBrut);
            if (sautLacet > 35f || sautTangage > 35f) {
                sauts++;
                if (sauts < 3) {
                    return;
                }
            } else {
                sauts = 0;
            }
        }
        dernierLacetBrut = lacet;
        dernierTangageBrut = tangage;

        // Visee gelee : le doigt est pose (ou vient de l'etre). On ne bouge plus rien tant
        // que le telephone n'est pas revenu a son orientation d'avant le tap, sinon le clic
        // atterrit a cote et le curseur "part" a chaque contact.
        if (gele) {
            long maintenant = System.currentTimeMillis();
            if (!doigtLeve) {
                // Appui maintenu plus de 300 ms : l'utilisateur veut glisser (deplacer une
                // fenetre, selectionner du texte). On enfonce le bouton et on rend la main
                // au suivi, sinon le curseur resterait bloque pendant tout l'appui.
                if (!glisse && presseDepuis != 0 && maintenant - presseDepuis >= 220) {
                    glisse = true;
                    gele = false;
                    stableDepuis = 0;
                    // Le glisser part net : on jette le residu de lissage et on force un
                    // envoi immediat, sinon le debut du glisser "flotte" pendant 100 ms.
                    rattrapX = 0f;
                    rattrapY = 0f;
                    dernierX = -1;
                    dernierY = -1;
                    dernierEnvoi = 0;
                    reseau.position((int) (viseeX * 65535), (int) (viseeY * 65535));
                    reseau.bouton(1, true);
                    vibration(14);
                } else {
                    return;
                }
            } else {
                long ecoule = maintenant - geleDepuis;
                // 110 ms : le temps que la secousse du doigt retombe. Plus court, on repart
                // pendant que le telephone tremble encore ; plus long, la souris "colle".
                if (ecoule < 110) {
                    return;
                }
                float retourLacet = Math.abs(deltaAngle(lacet - lacetGele));
                float retourTangage = Math.abs(tangage - tangageGele);
                if (retourLacet <= 0.45f && retourTangage <= 0.45f) {
                    if (stableDepuis == 0) {
                        stableDepuis = maintenant;
                    }
                } else {
                    stableDepuis = 0;
                }
                boolean revenu = stableDepuis != 0 && maintenant - stableDepuis >= 20;
                // Plafond a 200 ms : passe ce delai on repart quoi qu'il arrive. Le residuel
                // est absorbe en douceur par la rampe, donc il n'y a plus de raison d'attendre.
                if (!revenu && ecoule < 200) {
                    return;
                }
                gele = false;
                stableDepuis = 0;
                // Le curseur ne saute pas sur la nouvelle position : on garde l'ecart et on le
                // resorbe en ~150 ms. La correspondance "je pointe la = le curseur est la"
                // redevient donc exacte juste apres, sans a-coup visible.
                rattrapX = viseeX - positionDepuis(deltaAngle(lacet - lacet0),
                        deltaAngle(tangage - tangage0))[0];
                rattrapY = viseeY - positionDepuis(deltaAngle(lacet - lacet0),
                        deltaAngle(tangage - tangage0))[1];
            }
        }

        float dx = deltaAngle(lacet - lacet0);
        float dy = deltaAngle(tangage - tangage0);
        // Zone morte minuscule : juste de quoi ignorer le tremblement du capteur au repos.
        dx = horsZone(dx, 0.02f);
        dy = horsZone(dy, 0.02f);

        float[] cible = positionDepuis(dx, dy);
        float nx = cible[0];
        float ny = cible[1];
        // Rattrapage : quand la visee reprend apres un clic, on ne saute pas d'un coup sur
        // la nouvelle position. On garde un decalage qui s'efface en ~150 ms, donc l'oeil
        // voit un glissement au lieu d'un saut, et la correspondance redevient exacte.
        if (rattrapX != 0f || rattrapY != 0f) {
            nx = Math.max(0f, Math.min(1f, nx + rattrapX));
            ny = Math.max(0f, Math.min(1f, ny + rattrapY));
            rattrapX *= 0.80f;
            rattrapY *= 0.80f;
            if (Math.abs(rattrapX) < 0.0004f) {
                rattrapX = 0f;
            }
            if (Math.abs(rattrapY) < 0.0004f) {
                rattrapY = 0f;
            }
        }
        // Lissage adaptatif : un grand mouvement passe direct (sinon on "traine"), une
        // petite correction est a peine lissee (0,95) pour rester pile sous le doigt.
        float ecart = Math.max(Math.abs(nx - viseeX), Math.abs(ny - viseeY));
        float melange = ecart > 0.02f ? 1f : 0.95f;
        viseeX += (nx - viseeX) * melange;
        viseeY += (ny - viseeY) * melange;

        long maintenant = System.currentTimeMillis();
        if (maintenant - dernierEnvoi < 4) {
            return;
        }
        dernierEnvoi = maintenant;
        if (dernierX >= 0 && Math.abs(viseeX - dernierX) < 0.0003f
                && Math.abs(viseeY - dernierY) < 0.0003f) {
            return;
        }
        dernierX = viseeX;
        dernierY = viseeY;
        reseau.position((int) (viseeX * 65535), (int) (viseeY * 65535));
        postInvalidateOnAnimation();
    }

    /** tan(angle) / tan(bord) : 1 quand on vise exactement le bord calibre. */
    private float tangenteRapport(float angle, float bord) {
        float limite = Math.max(4f, bord);
        float haut = (float) Math.tan(Math.toRadians(angle));
        float bas = (float) Math.tan(Math.toRadians(limite));
        if (Math.abs(bas) < 1e-4f) {
            bas = 1e-4f;
        }
        return Math.max(-1.6f, Math.min(1.6f, haut / bas));
    }

    private float horsZone(float valeur, float zone) {
        if (Math.abs(valeur) <= zone) {
            return 0f;
        }
        return valeur - Math.signum(valeur) * zone;
    }

    private float deltaAngle(float degres) {
        while (degres > 180f) {
            degres -= 360f;
        }
        while (degres < -180f) {
            degres += 360f;
        }
        return degres;
    }

    private float faireCourt(float angle) {
        return deltaAngle(angle);
    }

    // ------------------------------------------------------------- dessin

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.drawColor(FOND);
        if (ressortAnime) {
            avancerRessorts();
        }
        float W = getWidth();
        float H = getHeight() - margeBas;
        float haut = margeHaut;
        float pad = 18 * dp;

        entete(c, W, haut, pad);
        modes(c, W, haut, pad);
        plateau(c, W, haut, H, pad);
        actions(c, W, H, pad);
        if (plusOuvert) {
            tiroir(c, W, H, pad);
        }
        if (calibrage) {
            ecranCalibrage(c, W, H);
        }
        long maintenant = System.currentTimeMillis();
        // Le balayage de la pastille et les apparitions ne tournent que le temps utile :
        // pas d'animation qui tourne dans le vide, donc pas de batterie gaspillee.
        // Le balayage lent se contente de 25 images/s, les vraies animations restent a 60.
        boolean animeVite = connecte
                || ressortAnime
                || maintenant - modeDepuis < 260
                || (plusOuvert && maintenant - tiroirDepuis < 900)
                || (calibrage && maintenant - calibrageDepuis < 700);
        if (animeVite) {
            postInvalidateOnAnimation();
        } else if (!connecte && !calibrage) {
            postInvalidateDelayed(40);
        }
    }

    private void entete(Canvas c, float W, float haut, float pad) {
        float y = haut + 18 * dp;
        f.setTypeface(policeGras);
        f.setColor(TXT);
        f.setTextSize(23 * dp);
        c.drawText("VISEUR", pad, y + 20 * dp, f);

        f.setTypeface(police);
        f.setColor(TXT_DOUX);
        f.setTextSize(11.5f * dp);
        c.drawText("手机当鼠标 · 指哪打哪", pad, y + 40 * dp, f);

        float largeur = 156 * dp;
        float h = 38 * dp;
        zoneEtat.set(W - pad - largeur, y + 2 * dp, W - pad, y + 2 * dp + h);
        rr.set(zoneEtat);
        f.setColor(connecte ? 0x1A3DD68C : SURFACE);
        c.drawRoundRect(rr, h / 2f, h / 2f, f);
        trait.setColor(connecte ? 0x553DD68C : BORD);
        c.drawRoundRect(rr, h / 2f, h / 2f, trait);

        f.setColor(connecte ? VERT : TXT_DOUX);
        c.drawCircle(zoneEtat.left + 17 * dp, zoneEtat.centerY(), 3.5f * dp, f);
        f.setColor(connecte ? TXT : TXT_DOUX);
        f.setTypeface(police);
        f.setTextSize(11 * dp);
        String texte = connecte ? (hoteNom.isEmpty() ? "已连接" : hoteNom) : "未连接 · 点这里";
        texte = couper(texte, zoneEtat.width() - 32 * dp, 11 * dp);
        c.drawText(texte, zoneEtat.left + 29 * dp, zoneEtat.centerY() + 4 * dp, f);

        if (!connecte) {
            balayageEtat(c);
        }
    }

    /**
     * Un reflet qui traverse la pastille d'etat toutes les 1,6 s : l'oeil comprend tout
     * seul qu'il y a quelque chose a toucher. On ne le fait que hors connexion, donc
     * l'animation s'arrete des qu'on est branche.
     */
    private void balayageEtat(Canvas c) {
        long cycle = System.currentTimeMillis() % 1600L;
        if (cycle > 520L) {
            return;
        }
        float p = cycle / 520f;
        c.save();
        rr.set(zoneEtat);
        Path pastille = new Path();
        pastille.addRoundRect(rr, zoneEtat.height() / 2f, zoneEtat.height() / 2f,
                Path.Direction.CW);
        c.clipPath(pastille);
        float largeur = zoneEtat.width();
        float cx = zoneEtat.left - largeur * 0.4f + largeur * 1.8f * p;
        float demi = largeur * 0.3f;
        f.setShader(new LinearGradient(cx - demi, 0f, cx + demi, 0f,
                new int[]{0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(zoneEtat, f);
        f.setShader(null);
        c.restore();
    }

    private void modes(Canvas c, float W, float haut, float pad) {
        float y = haut + 73 * dp;
        float h = 42 * dp;
        float largeur = (W - 2 * pad - 6 * dp) / 2f;
        String[] titres = {"空中鼠标", "触控板"};
        for (int i = 0; i < 2; i++) {
            zoneMode[i].set(pad + i * (largeur + 6 * dp), y,
                    pad + i * (largeur + 6 * dp) + largeur, y + h);
            c.save();
            c.scale(echelle(i), echelle(i), zoneMode[i].centerX(), zoneMode[i].centerY());
            rr.set(zoneMode[i]);
            boolean actif = mode == i;
            f.setColor(actif ? 0x224B84F7 : SURFACE);
            c.drawRoundRect(rr, 12 * dp, 12 * dp, f);
            trait.setColor(actif ? 0x884B84F7 : BORD);
            c.drawRoundRect(rr, 12 * dp, 12 * dp, trait);
            f.setColor(actif ? TXT : TXT_DOUX);
            f.setTypeface(actif ? policeGras : police);
            f.setTextSize(13 * dp);
            float lt = f.measureText(titres[i]);
            c.drawText(titres[i], zoneMode[i].centerX() - lt / 2f,
                    zoneMode[i].centerY() + 4.5f * dp, f);
            c.restore();
        }
    }

    private void plateau(Canvas c, float W, float haut, float H, float pad) {
        float y = haut + 124 * dp;
        float bas = H - 104 * dp;
        zonePad.set(pad, y, W - pad, bas);
        rr.set(zonePad);
        f.setColor(SURFACE);
        c.drawRoundRect(rr, 20 * dp, 20 * dp, f);

        c.save();
        c.clipRect(rr);
        trait.setColor(0x0EFFFFFF);
        trait.setStrokeWidth(1 * dp);
        for (float gx = zonePad.left + 40 * dp; gx < zonePad.right; gx += 40 * dp) {
            c.drawLine(gx, zonePad.top, gx, zonePad.bottom, trait);
        }
        for (float gy = zonePad.top + 40 * dp; gy < zonePad.bottom; gy += 40 * dp) {
            c.drawLine(zonePad.left, gy, zonePad.right, gy, trait);
        }
        c.restore();
        trait.setStrokeWidth(1.2f * dp);

        // A chaque changement de mode, le contenu du pave remonte de 6 dp en 180 ms :
        // on voit que quelque chose a change, sans que l'ecran "saute".
        float pRevele = Math.min(1f, (System.currentTimeMillis() - modeDepuis) / 180f);
        float glisse = (1f - (1f - pRevele) * (1f - pRevele) * (1f - pRevele)) * 6f * dp;
        c.save();
        c.translate(0f, 6f * dp - glisse);

        if (mode == MODE_AIR) {
            dessinerVisee(c);
        } else {
            dessinerPave(c);
        }

        trait.setColor(BORD);
        c.drawRoundRect(rr, 20 * dp, 20 * dp, trait);

        if (mode == MODE_AIR) {
            // Chip : avec quelle partie du telephone on vise.
            float lc = 96 * dp;
            float hc = 30 * dp;
            zoneAxe.set(zonePad.left + 12 * dp, zonePad.top + 12 * dp,
                    zonePad.left + 12 * dp + lc, zonePad.top + 12 * dp + hc);
            rr.set(zoneAxe);
            f.setShader(null);
            f.setColor(0x2EFFFFFF);
            c.drawRoundRect(rr, hc / 2f, hc / 2f, f);
            f.setColor(TXT);
            f.setTypeface(police);
            f.setTextSize(11 * dp);
            String nomAxe = axe == Air.AXE_HAUT ? "顶部指" : "背面对";
            float la = f.measureText(nomAxe);
            c.drawText(nomAxe, zoneAxe.centerX() - la / 2f, zoneAxe.centerY() + 4 * dp, f);

            float w = 74 * dp;
            float h = 30 * dp;
            zoneRecalibrer.set(zonePad.right - w - 12 * dp, zonePad.top + 12 * dp,
                    zonePad.right - 12 * dp, zonePad.top + 12 * dp + h);
            rr.set(zoneRecalibrer);
            f.setShader(null);
            f.setColor(0x2EFFFFFF);
            c.drawRoundRect(rr, h / 2f, h / 2f, f);
            f.setColor(TXT);
            f.setTypeface(police);
            f.setTextSize(11 * dp);
            float lt = f.measureText("重新校准");
            c.drawText("重新校准", zoneRecalibrer.centerX() - lt / 2f,
                    zoneRecalibrer.centerY() + 4 * dp, f);
        } else {
            f.setColor(TXT_DOUX);
            f.setTypeface(police);
            f.setTextSize(10.5f * dp);
            String aide = "单指拖动 · 轻点左键 · 双指上下滚动";
            float lt = f.measureText(aide);
            c.drawText(aide, zonePad.centerX() - lt / 2f, zonePad.bottom - 15 * dp, f);
        }
        c.restore();
    }

    private void dessinerVisee(Canvas c) {
        float cx = zonePad.left + viseeX * zonePad.width();
        float cy = zonePad.top + viseeY * zonePad.height();

        trait.setColor(0x554B84F7);
        trait.setStrokeWidth(1.4f * dp);
        c.drawLine(cx - 22 * dp, cy, cx + 22 * dp, cy, trait);
        c.drawLine(cx, cy - 22 * dp, cx, cy + 22 * dp, trait);
        trait.setStrokeWidth(1.2f * dp);

        f.setShader(new android.graphics.RadialGradient(cx, cy, 48 * dp,
                new int[]{0x554B84F7, 0x00000000}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 48 * dp, f);
        f.setShader(null);
        f.setColor(BLEU);
        c.drawCircle(cx, cy, 7 * dp, f);
        f.setColor(0xCCFFFFFF);
        c.drawCircle(cx, cy, 2.6f * dp, f);

        f.setTypeface(police);
        if (!connecte) {
            f.setColor(TXT_DOUX);
            f.setTextSize(12 * dp);
            String t = "先点右上角连接电脑";
            float lt = f.measureText(t);
            c.drawText(t, zonePad.centerX() - lt / 2f, zonePad.centerY() - 96 * dp, f);
        } else if (sansGyro) {
            f.setColor(ORANGE);
            f.setTextSize(12 * dp);
            String t = "这台手机没有陀螺仪，请用触控板";
            float lt = f.measureText(t);
            c.drawText(t, zonePad.centerX() - lt / 2f, zonePad.centerY() - 96 * dp, f);
        } else if (!calibre) {
            f.setColor(ORANGE);
            f.setTextSize(12 * dp);
            String t = "点右上角「重新校准」开始";
            float lt = f.measureText(t);
            c.drawText(t, zonePad.centerX() - lt / 2f, zonePad.centerY() - 96 * dp, f);
        } else {
            f.setColor(TXT_DOUX);
            f.setTextSize(10.5f * dp);
            String t = String.format("左 %.0f° 右 %.0f° · 上 %.0f° 下 %.0f°",
                    porteeG, porteeD, porteeHt, porteeBs);
            c.drawText(t, zonePad.left + 14 * dp, zonePad.top + 64 * dp, f);
            f.setTextSize(10 * dp);
            f.setColor(0x66FFFFFF);
            c.drawText("轻点 左键 · 按住 拖动 · 双指 右键 · 双指滑 滚轮",
                    zonePad.left + 14 * dp, zonePad.top + 88 * dp, f);
        }

        if (connecte && calibre) {
            dessinerSensibilite(c);
        }
    }

    /** Petit reglage de sensibilite, sous le point de visee. */
    private void dessinerSensibilite(Canvas c) {
        float largeur = zonePad.width() - 28 * dp;
        float h = 44 * dp;
        float gauche = zonePad.centerX() - largeur / 2f;
        float haut = zonePad.bottom - h - 16 * dp;

        zoneSensMoins.set(gauche, haut, gauche + 56 * dp, haut + h);
        zoneSensPlus.set(gauche + largeur - 56 * dp, haut, gauche + largeur, haut + h);

        f.setShader(null);
        for (int i = 0; i < 2; i++) {
            RectF zone = i == 0 ? zoneSensMoins : zoneSensPlus;
            rr.set(zone);
            f.setColor(SURFACE2);
            c.drawRoundRect(rr, h / 2f, h / 2f, f);
            trait.setColor(BORD);
            c.drawRoundRect(rr, h / 2f, h / 2f, trait);
            f.setColor(TXT);
            f.setTypeface(policeGras);
            f.setTextSize(18 * dp);
            String signe = i == 0 ? "−" : "+";
            float ls = f.measureText(signe);
            c.drawText(signe, zone.centerX() - ls / 2f, zone.centerY() + 6.5f * dp, f);
        }

        f.setColor(TXT_DOUX);
        f.setTypeface(police);
        f.setTextSize(11 * dp);
        String t = "灵敏度";
        c.drawText(t, zoneSensMoins.right + 10 * dp, haut + 15 * dp, f);

        f.setColor(TXT);
        f.setTypeface(policeGras);
        f.setTextSize(15 * dp);
        String valeur = String.format("%.2f×", sensibilite);
        c.drawText(valeur, zoneSensMoins.right + 10 * dp, haut + 34 * dp, f);

        // Ligne de micro-reglage : corrige le decalage residuel (parallaxe oeil/telephone).
        float hn = 28 * dp;
        float hautN = haut - 8 * dp - hn;
        float ln = 40 * dp;
        for (int i = 0; i < 4; i++) {
            float bx = gauche + i * (ln + 6 * dp);
            zoneNudge[i].set(bx, hautN, bx + ln, hautN + hn);
            rr.set(zoneNudge[i]);
            f.setShader(null);
            f.setColor(SURFACE2);
            c.drawRoundRect(rr, 8 * dp, 8 * dp, f);
            trait.setColor(BORD);
            c.drawRoundRect(rr, 8 * dp, 8 * dp, trait);
            f.setColor(TXT);
            f.setTypeface(policeGras);
            f.setTextSize(13 * dp);
            String signe = i == 0 ? "←" : i == 1 ? "→" : i == 2 ? "↑" : "↓";
            float ls = f.measureText(signe);
            c.drawText(signe, zoneNudge[i].centerX() - ls / 2f,
                    zoneNudge[i].centerY() + 4.5f * dp, f);
        }

        f.setColor(TXT_DOUX);
        f.setTypeface(police);
        f.setTextSize(10.5f * dp);
        String t2 = String.format("微调 %+.1f%% / %+.1f%%", decalageX * 100f, decalageY * 100f);
        c.drawText(t2, gauche + 4 * (ln + 6 * dp) + 10 * dp, hautN + 18 * dp, f);
    }

    private void dessinerPave(Canvas c) {
        if (!doigtPose) {
            return;
        }
        f.setShader(new android.graphics.RadialGradient(doigtX, doigtY, 54 * dp,
                new int[]{0x334B84F7, 0x00000000}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(doigtX, doigtY, 54 * dp, f);
        f.setShader(null);
        f.setColor(0x444B84F7);
        c.drawCircle(doigtX, doigtY, 26 * dp, f);
        f.setColor(0xCCFFFFFF);
        c.drawCircle(doigtX, doigtY, 6 * dp, f);
    }

    private void actions(Canvas c, float W, float H, float pad) {
        float h = 62 * dp;
        float y = H - 24 * dp - h;
        float ecart = 8 * dp;
        float largeur = (W - 2 * pad - 3 * ecart) / 4f;
        String[] titres = {"左键", "右键", "滚动", "更多"};
        RectF[] zones = {zoneGauche, zoneDroite, zoneMolette, zonePlus};
        for (int i = 0; i < 4; i++) {
            zones[i].set(pad + i * (largeur + ecart), y,
                    pad + i * (largeur + ecart) + largeur, y + h);
            c.save();
            c.scale(echelle(i + 2), echelle(i + 2), zones[i].centerX(), zones[i].centerY());
            rr.set(zones[i]);
            boolean principal = i == 0;
            f.setColor(principal ? BLEU : (i == 3 && plusOuvert ? 0x224B84F7 : SURFACE2));
            c.drawRoundRect(rr, 16 * dp, 16 * dp, f);
            if (!principal) {
                trait.setColor(i == 3 && plusOuvert ? 0x884B84F7 : BORD);
                c.drawRoundRect(rr, 16 * dp, 16 * dp, trait);
            }
            f.setColor(TXT);
            f.setTypeface(policeGras);
            f.setTextSize(12.5f * dp);
            float lt = f.measureText(titres[i]);
            c.drawText(titres[i], zones[i].centerX() - lt / 2f,
                    zones[i].centerY() + 4.5f * dp, f);
            c.restore();
        }
    }

    private void tiroir(Canvas c, float W, float H, float pad) {
        float h = 200 * dp;
        float y = H - 24 * dp - 62 * dp - 10 * dp - h;
        rr.set(pad, y, W - pad, y + h);
        // Le tiroir monte de 12 dp en fondu, puis chaque touche apparait l'une apres
        // l'autre (40 ms d'ecart) : l'oeil suit l'ordre au lieu de tout prendre d'un coup.
        long depuis = System.currentTimeMillis() - tiroirDepuis;
        float p = Math.min(1f, depuis / 180f);
        float montee = (1f - (1f - p) * (1f - p) * (1f - p)) * 12f * dp;
        c.save();
        c.translate(0f, montee);
        f.setColor(SURFACE2);
        f.setAlpha((int) (255 * Math.min(1f, depuis / 150f)));
        c.drawRoundRect(rr, 18 * dp, 18 * dp, f);
        f.setAlpha(255);
        trait.setColor(BORD);
        c.drawRoundRect(rr, 18 * dp, 18 * dp, trait);

        String[][] titres = {
                {"F5", "→", "←", "Esc", "B"},
                {"音量+", "音量−", "静音", "播放", "下一首"},
        };
        int[][] codes = {
                {0x74, 0x27, 0x25, 0x1B, 0x42},
                {0xAF, 0xAE, 0xAD, 0xB3, 0xB0},
        };
        float cote = (rr.width() - 6 * 10 * dp) / 5f;
        for (int ligne = 0; ligne < 2; ligne++) {
            for (int i = 0; i < 5; i++) {
                int k = ligne * 5 + i;
                int a = alphaRevele(depuis, k);
                float bx = rr.left + 5 * dp + i * (cote + 10 * dp);
                float by = rr.top + 12 * dp + ligne * 46 * dp;
                RectF zone = new RectF(bx, by, bx + cote, by + 38 * dp);
                zoneTouches[ligne][i].set(zone);
                rr2.set(zone);
                f.setColor(SURFACE);
                f.setAlpha(a);
                c.drawRoundRect(rr2, 10 * dp, 10 * dp, f);
                f.setColor(TXT);
                f.setAlpha(a);
                f.setTypeface(police);
                f.setTextSize(10.5f * dp);
                float lt = f.measureText(titres[ligne][i]);
                c.drawText(titres[ligne][i], zone.centerX() - lt / 2f,
                        zone.centerY() + 4 * dp, f);
            }
        }
        f.setAlpha(255);

        RectF bureau = new RectF(rr.left + 5 * dp, rr.top + 12 * dp + 92 * dp,
                rr.right - 5 * dp, rr.top + 12 * dp + 128 * dp);
        zoneBureau.set(bureau);
        rr2.set(bureau);
        int aBureau = alphaRevele(depuis, 10);
        f.setColor(0x224B84F7);
        f.setAlpha(aBureau);
        c.drawRoundRect(rr2, 10 * dp, 10 * dp, f);
        f.setColor(TXT);
        f.setAlpha(aBureau);
        f.setTypeface(policeGras);
        f.setTextSize(11 * dp);
        String tdBureau = "显示桌面（Win+D）";
        float lt = f.measureText(tdBureau);
        c.drawText(tdBureau, bureau.centerX() - lt / 2f, bureau.centerY() + 4 * dp, f);

        RectF maj = new RectF(rr.left + 5 * dp, bureau.bottom + 8 * dp,
                rr.right - 5 * dp, bureau.bottom + 44 * dp);
        zoneMaj.set(maj);
        rr2.set(maj);
        int aMaj = alphaRevele(depuis, 11);
        f.setColor(SURFACE);
        f.setAlpha(aMaj);
        c.drawRoundRect(rr2, 10 * dp, 10 * dp, f);
        f.setColor(TXT);
        f.setAlpha(aMaj);
        f.setTypeface(policeGras);
        f.setTextSize(11 * dp);
        String tm = "检查更新 · v" + MiseAJour.VERSION;
        float lm = f.measureText(tm);
        c.drawText(tm, maj.centerX() - lm / 2f, maj.centerY() + 4 * dp, f);
        f.setAlpha(255);
        c.restore();
    }

    /** Fondu par element : 40 ms d'ecart entre deux, 180 ms par element. */
    private int alphaRevele(long depuis, int rang) {
        float p = (depuis - rang * 40f) / 180f;
        if (p <= 0f) {
            return 0;
        }
        if (p >= 1f) {
            return 255;
        }
        float e = 1f - (1f - p) * (1f - p) * (1f - p);
        return (int) (255 * e);
    }

    // ------------------------------------------------------------- micro-interactions

    private void ouvrirTiroir(boolean ouvrir) {
        if (plusOuvert == ouvrir) {
            return;
        }
        plusOuvert = ouvrir;
        tiroirDepuis = System.currentTimeMillis();
        invalidate();
    }

    private void appuyerRessort(int bouton) {
        if (bouton < 0 || bouton >= ressort.length) {
            return;
        }
        ressortPresse[bouton] = true;
        ressortAnime = true;
        postInvalidateOnAnimation();
    }

    private void relacherRessorts() {
        for (int i = 0; i < ressortPresse.length; i++) {
            ressortPresse[i] = false;
        }
        ressortAnime = true;
        postInvalidateOnAnimation();
    }

    /**
     * Ressort simple : le bouton s'enfonce a 0,96 puis revient en depassant legerement sa
     * taille, comme un vrai bouton. On integre par image, pas de dependance.
     */
    private void avancerRessorts() {
        boolean bouge = false;
        for (int i = 0; i < ressort.length; i++) {
            float cible = ressortPresse[i] ? 1f : 0f;
            ressortVitesse[i] += (cible - ressort[i]) * 0.34f;
            ressortVitesse[i] *= 0.60f;
            ressort[i] += ressortVitesse[i];
            if (Math.abs(ressortVitesse[i]) > 0.0008f
                    || Math.abs(cible - ressort[i]) > 0.002f) {
                bouge = true;
            } else {
                ressort[i] = cible;
                ressortVitesse[i] = 0f;
            }
        }
        ressortAnime = bouge;
    }

    private float echelle(int bouton) {
        if (bouton < 0 || bouton >= ressort.length) {
            return 1f;
        }
        float v = Math.max(-0.2f, Math.min(1.2f, ressort[bouton]));
        return 1f - 0.045f * v;
    }

    private void ecranCalibrage(Canvas c, float W, float H) {
        c.drawColor(0xFF05070A);

        long battement = System.currentTimeMillis() - calibrageBattement;
        float pulsation = 1f + 0.045f * (float) Math.sin(battement / 320.0);

        String[] titres = {"屏幕中心", "屏幕左边", "屏幕右边", "屏幕上边", "屏幕下边"};
        int etape = Math.min(etapeCalibrage, CALIBRAGE_ETAPES - 1);

        f.setTypeface(policeGras);
        f.setColor(TXT);
        f.setTextSize(18 * dp);
        String titre = "瞄准" + titres[etape];
        float lt = f.measureText(titre);
        c.drawText(titre, W / 2f - lt / 2f, H * 0.26f, f);

        f.setTypeface(police);
        f.setColor(TXT_DOUX);
        f.setTextSize(11.5f * dp);
        String[] aides = axe == Air.AXE_HAUT
                ? new String[]{
                        "像拿激光笔：手机顶部指着屏幕正中间",
                        "握法别变，只把手机顶部转向屏幕最左边",
                        "再转向屏幕最右边",
                        "把手机顶部抬向屏幕最上边",
                        "再压向屏幕最下边",
                }
                : new String[]{
                        "竖着拿起手机，手机背面对准屏幕正中间",
                        "保持姿势不动，只把手机转向屏幕最左边",
                        "再转向屏幕最右边",
                        "转向屏幕最上边",
                        "转向屏幕最下边",
                };
        String aide = couper(aides[etape], W - 70 * dp, 11.5f * dp);
        float la = f.measureText(aide);
        c.drawText(aide, W / 2f - la / 2f, H * 0.26f + 26 * dp, f);

        float r = 56 * dp * pulsation;
        float cx = W / 2f;
        float cy = H * 0.52f;
        zoneCalibrage.set(cx - r, cy - r, cx + r, cy + r);
        f.setShader(new android.graphics.RadialGradient(cx, cy, r * 1.6f,
                new int[]{0x554B84F7, 0x00000000}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 1.6f, f);
        f.setShader(null);
        f.setColor(0x2A4B84F7);
        c.drawCircle(cx, cy, r, f);
        trait.setColor(0x884B84F7);
        c.drawCircle(cx, cy, r, trait);
        f.setColor(BLEU);
        c.drawCircle(cx, cy - 30 * dp, 8 * dp, f);

        f.setTypeface(police);
        f.setColor(TXT);
        f.setTextSize(12 * dp);
        String action = "对准了，点这里";
        float lact = f.measureText(action);
        c.drawText(action, cx - lact / 2f, cy + 6 * dp, f);

        f.setColor(TXT_DOUX);
        f.setTextSize(10.5f * dp);
        String compte = "第 " + (etape + 1) + " / " + CALIBRAGE_ETAPES + " 步";
        float lc = f.measureText(compte);
        c.drawText(compte, W / 2f - lc / 2f, H * 0.74f, f);

        // Retour en direct : on voit tout de suite si le telephone repond.
        f.setTextSize(10 * dp);
        f.setColor(0xFF5E8BE8);
        String direct;
        if (etape == 0) {
            direct = axe == Air.AXE_HAUT
                    ? "用手机顶部（听筒那一边）对准屏幕"
                    : "手机竖起来、背面对准屏幕";
        } else {
            direct = String.format("相对中心 左右 %.1f° · 上下 %.1f°",
                    deltaAngle(air.lacet() - lacet0),
                    air.tangage() - tangage0);
        }
        float ld = f.measureText(direct);
        c.drawText(direct, W / 2f - ld / 2f, cy + r + 30 * dp, f);

        float largeur = W * 0.44f;
        float gx = (W - largeur) / 2f;
        // Les 5 points arrivent l'un apres l'autre (60 ms) : on lit la progression au lieu
        // de la decouvrir d'un bloc. Chaque point deja valide garde sa taille pleine.
        long depuisPoints = System.currentTimeMillis() - calibrageDepuis;
        for (int i = 0; i < CALIBRAGE_ETAPES; i++) {
            float pi = (depuisPoints - i * 60f) / 220f;
            pi = Math.max(0f, Math.min(1f, pi));
            float ei = 1f - (1f - pi) * (1f - pi) * (1f - pi);
            float rayon = 3.5f * dp * (0.55f + 0.45f * ei);
            f.setColor(i <= etapeCalibrage ? BLEU : SURFACE2);
            f.setAlpha((int) (255 * ei));
            c.drawCircle(gx + i * (largeur / (CALIBRAGE_ETAPES - 1f)), H * 0.765f,
                    rayon, f);
        }
        f.setAlpha(255);

        f.setColor(TXT_DOUX);
        f.setTextSize(10 * dp);
        String sortie = messageCalibrage.isEmpty()
                ? "点哪里都不会退出；想放弃就按返回键"
                : messageCalibrage;
        sortie = couper(sortie, W - 50 * dp, 10 * dp);
        float ls = f.measureText(sortie);
        f.setColor(messageCalibrage.isEmpty() ? TXT_DOUX : ORANGE);
        c.drawText(sortie, W / 2f - ls / 2f, H * 0.84f, f);
    }

    // ------------------------------------------------------------- gestes

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        int action = e.getActionMasked();

        if (calibrage) {
            if (action == MotionEvent.ACTION_UP && zoneCalibrage.contains(x, y)) {
                prendrePoint();
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                // Toucher le telephone le fait tourner de 1 a 3 degres : on gele la visee
                // AVANT tout clic, pour que le clic tombe exactement la ou etait le curseur.
                if (mode == MODE_AIR && connecte && calibre && !gele) {
                    gele = true;
                    doigtLeve = false;
                    stableDepuis = 0;
                    presseDepuis = 0;
                    glisse = false;
                    ignorerLeve = false;
                    deuxDoigts = false;
                    defile = false;
                    // Le choc du doigt arrive au capteur AVANT le ACTION_DOWN : on relit la
                    // pose d'il y a 30 ms, sinon on fige deja secoue et on clique a cote.
                    float[] avant = air.viseeIlYa(30);
                    if (avant != null) {
                        lacetGele = avant[0];
                        tangageGele = avant[1];
                        float[] p = positionDepuis(deltaAngle(avant[0] - lacet0),
                                deltaAngle(avant[1] - tangage0));
                        viseeX = p[0];
                        viseeY = p[1];
                    } else {
                        lacetGele = air.lacet();
                        tangageGele = air.tangage();
                    }
                }
                if (zoneEtat.contains(x, y)) {
                    vibration(12);
                    if (demandeConnexion != null) {
                        demandeConnexion.run();
                    }
                    return true;
                }
                if (zoneMode[0].contains(x, y)) {
                    appuyerRessort(0);
                    changerMode(MODE_AIR);
                    return true;
                }
                if (zoneMode[1].contains(x, y)) {
                    appuyerRessort(1);
                    changerMode(MODE_PAD);
                    return true;
                }
                if (mode == MODE_AIR && zoneAxe.contains(x, y)) {
                    basculerAxe();
                    return true;
                }
                if (mode == MODE_AIR && zoneRecalibrer.contains(x, y)) {
                    demarrerCalibrage();
                    return true;
                }
                if (connecte && calibre && zoneSensMoins.contains(x, y)) {
                    changerSensibilite(-0.05f);
                    return true;
                }
                if (connecte && calibre && zoneSensPlus.contains(x, y)) {
                    changerSensibilite(0.05f);
                    return true;
                }
                if (connecte && calibre) {
                    for (int i = 0; i < 4; i++) {
                        if (zoneNudge[i].contains(x, y)) {
                            nudge(i);
                            return true;
                        }
                    }
                }
                if (plusOuvert) {
                    if (zoneBureau.contains(x, y)) {
                        vibration(12);
                        reseau.touche(0xFFFF);
                        return true;
                    }
                    if (zoneMaj.contains(x, y)) {
                        vibration(10);
                        ouvrirTiroir(false);
                        if (demandeMaj != null) {
                            demandeMaj.run();
                        }
                        invalidate();
                        return true;
                    }
                    for (int ligne = 0; ligne < 2; ligne++) {
                        for (int i = 0; i < 5; i++) {
                            if (zoneTouches[ligne][i].contains(x, y)) {
                                vibration(10);
                                codesTouches = ligne;
                                reseau.touche(touches[ligne][i]);
                                return true;
                            }
                        }
                    }
                }
                if (zoneGauche.contains(x, y)) {
                    appuyerRessort(2);
                    cliquer(1);
                    return true;
                }
                if (zoneDroite.contains(x, y)) {
                    appuyerRessort(3);
                    cliquer(2);
                    return true;
                }
                if (zoneMolette.contains(x, y)) {
                    appuyerRessort(4);
                    vibration(10);
                    reseau.molette(y < zoneMolette.centerY() ? 120 : -120, 0);
                    return true;
                }
                if (zonePlus.contains(x, y)) {
                    appuyerRessort(5);
                    vibration(10);
                    ouvrirTiroir(!plusOuvert);
                    return true;
                }
                if (zonePad.contains(x, y)) {
                    if (mode == MODE_AIR) {
                        // Le clic part au relachement : un appui maintenu devient un
                        // glisser, un appui court un clic.
                        presseDepuis = System.currentTimeMillis();
                        return true;
                    }
                    doigtX = x;
                    doigtY = y;
                    doigtPose = true;
                    doigtDebut = System.currentTimeMillis();
                    cumulX = 0;
                    cumulY = 0;
                    pincementY = 0;
                    invalidate();
                    return true;
                }
                plusOuvert = false;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (mode == MODE_AIR && e.getPointerCount() == 2) {
                    // Deux doigts : on annule le clic gauche en attente. Ce sera un clic
                    // droit s'ils ne bougent pas, un defilement s'ils glissent.
                    if (glisse) {
                        reseau.bouton(1, false);
                        glisse = false;
                    }
                    gele = false;
                    deuxDoigts = true;
                    defile = false;
                    moletteAccum = 0;
                    moletteY = (e.getY(0) + e.getY(1)) / 2f;
                    return true;
                }
                if (e.getPointerCount() >= 2) {
                    pincementY = (e.getY(0) + e.getY(1)) / 2f;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (mode == MODE_AIR && deuxDoigts && e.getPointerCount() >= 2) {
                    float moyenne = (e.getY(0) + e.getY(1)) / 2f;
                    float ecart = moyenne - moletteY;
                    moletteY = moyenne;
                    moletteAccum += ecart;
                    // Il faut avoir glisse franchement : sinon deux doigts qui tremblent
                    // un peu deviendraient un defilement et le clic droit serait perdu.
                    if (!defile && Math.abs(moletteAccum) > 10 * dp) {
                        defile = true;
                    }
                    if (defile) {
                        // Doigts vers le haut = molette vers le haut, comme un pave tactile.
                        // 20 dp par cran : moins nerveux qu'avant, un geste = un vrai cran.
                        int crans = (int) (moletteAccum / (20 * dp));
                        if (crans != 0) {
                            reseau.molette(-crans * 120, 0);
                            moletteAccum -= crans * 20 * dp;
                        }
                    }
                    return true;
                }
                if (mode == MODE_PAD && doigtPose && e.getPointerCount() >= 2) {
                    float moyenne = (e.getY(0) + e.getY(1)) / 2f;
                    if (pincementY == 0) {
                        pincementY = moyenne;
                        return true;
                    }
                    float ecart = moyenne - pincementY;
                    if (Math.abs(ecart) > 10 * dp) {
                        reseau.molette(ecart > 0 ? -120 : 120, 0);
                        pincementY = moyenne;
                    }
                    return true;
                }
                if (mode == MODE_PAD && doigtPose && zonePad.contains(x, y)) {
                    float dx = x - doigtX;
                    float dy = y - doigtY;
                    cumulX += Math.abs(dx);
                    cumulY += Math.abs(dy);
                    if (dx != 0 || dy != 0) {
                        reseau.deplacement(Math.round(dx * 2.2f), Math.round(dy * 2.2f));
                    }
                    doigtX = x;
                    doigtY = y;
                    postInvalidateOnAnimation();
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                if (mode == MODE_AIR && deuxDoigts) {
                    if (!defile) {
                        // Deux doigts sans glisser : clic droit, la ou on visait.
                        vibration(12);
                        cliquer(2);
                    }
                    deuxDoigts = false;
                    defile = false;
                    ignorerLeve = true;
                    return true;
                }
                if (doigtPose && e.getPointerCount() >= 2) {
                    pincementY = 0;
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                relacherRessorts();
                if (mode == MODE_AIR) {
                    if (ignorerLeve) {
                        ignorerLeve = false;
                        deuxDoigts = false;
                        presseDepuis = 0;
                        return true;
                    }
                    if (glisse) {
                        // Fin du glisser : on relache le bouton la ou on a laché.
                        reseau.bouton(1, false);
                        glisse = false;
                        gele = false;
                        doigtLeve = true;
                        rattrapX = 0f;
                        rattrapY = 0f;
                        presseDepuis = 0;
                        vibration(8);
                        return true;
                    }
                    if (gele) {
                        boolean tape = action == MotionEvent.ACTION_UP && presseDepuis != 0
                                && System.currentTimeMillis() - presseDepuis < 220;
                        presseDepuis = 0;
                        doigtLeve = true;
                        geleDepuis = System.currentTimeMillis();
                        stableDepuis = 0;
                        if (tape) {
                            cliquer(1);
                        } else {
                            gele = false;
                        }
                        return true;
                    }
                }
                if (mode == MODE_PAD && doigtPose) {
                    boolean tape = e.getEventTime() - doigtDebut < 230
                            && cumulX < 9 * dp && cumulY < 9 * dp;
                    if (tape) {
                        cliquer(1);
                    }
                    doigtPose = false;
                    pincementY = 0;
                    invalidate();
                }
                return true;

            default:
                return true;
        }
    }

    private final int[][] touches = {
            {0x74, 0x27, 0x25, 0x1B, 0x42},
            {0xAF, 0xAE, 0xAD, 0xB3, 0xB0},
    };
    private int codesTouches;

    /**
     * Un clic = on renvoie d'abord la position gelee, puis le clic. Le serveur applique
     * dans l'ordre, donc le clic tombe pile sur le curseur affiche. L'anti-rebond de
     * 90 ms evite les doubles clics quand le doigt rebondit, sans bloquer le double-clic.
     */
    private void cliquer(int bouton) {
        long maintenant = System.currentTimeMillis();
        if (maintenant - dernierClic < 90) {
            return;
        }
        dernierClic = maintenant;
        vibration(bouton == 1 ? 12 : 10);
        if (mode == MODE_AIR && connecte && calibre) {
            reseau.position((int) (viseeX * 65535), (int) (viseeY * 65535));
        }
        reseau.clic(bouton, 1);
    }

    /** Micro-reglage du pointage, pas de 0,4 % de l'ecran, butee a 4 %. */
    private void nudge(int direction) {
        float pas = 0.004f;
        if (direction == 0) {
            decalageX -= pas;
        } else if (direction == 1) {
            decalageX += pas;
        } else if (direction == 2) {
            decalageY -= pas;
        } else {
            decalageY += pas;
        }
        decalageX = Math.max(-0.04f, Math.min(0.04f, decalageX));
        decalageY = Math.max(-0.04f, Math.min(0.04f, decalageY));
        getContext().getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .edit().putFloat("decalageX", decalageX).putFloat("decalageY", decalageY).apply();
        vibration(6);
        invalidate();
    }

    private void basculerAxe() {
        axe = axe == Air.AXE_HAUT ? Air.AXE_ARRIERE : Air.AXE_HAUT;
        air.setAxe(axe);
        getContext().getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .edit().putInt("axe", axe).apply();
        calibre = false;
        gele = false;
        rattrapX = 0f;
        rattrapY = 0f;
        vibration(12);
        invalidate();
    }

    private void changerSensibilite(float pas) {
        sensibilite = Math.max(0.30f, Math.min(2.00f, sensibilite + pas));
        getContext().getSharedPreferences("VISEUR", Context.MODE_PRIVATE)
                .edit().putFloat("sensibilite", sensibilite).apply();
        vibration(8);
        invalidate();
    }

    private void changerMode(int nouveau) {
        if (mode == nouveau) {
            plusOuvert = false;
            invalidate();
            return;
        }
        mode = nouveau;
        calibre = false;
        plusOuvert = false;
        modeDepuis = System.currentTimeMillis();
        if (mode == MODE_AIR) {
            air.demarrer();
            if (sansGyro) {
                messageEtat = "";
            }
        } else {
            air.arreter();
        }
        vibration(12);
        invalidate();
    }

    private void demarrerCalibrage() {
        if (sansGyro) {
            vibration(30);
            return;
        }
        calibrage = true;
        etapeCalibrage = 0;
        calibre = false;
        gele = false;
        rattrapX = 0f;
        rattrapY = 0f;
        messageCalibrage = "";
        synchronized (historique) {
            historique.clear();
        }
        calibrageBattement = System.currentTimeMillis();
        calibrageDepuis = System.currentTimeMillis();
        air.demarrer();
        invalidate();
    }

    public void abandonnerCalibrage() {
        calibrage = false;
        invalidate();
    }

    /**
     * On enregistre la moyenne des dernieres mesures, pas l'instant du tap : le doigt qui
     * touche l'ecran fait bouger le telephone de un ou deux degres, et cette secousse
     * faussait toute la calibration.
     */
    private void prendrePoint() {
        float lacet = air.lacet();
        float tangage = air.tangage();
        float[][] copie;
        synchronized (historique) {
            copie = historique.toArray(new float[historique.size()][]);
        }
        if (copie.length >= 6) {
            double sommeLacet = 0;
            double sommeTangage = 0;
            int debut = Math.max(0, copie.length - 15);
            int compte = 0;
            for (int i = debut; i < copie.length; i++) {
                sommeLacet += copie[i][0];
                sommeTangage += copie[i][1];
                compte++;
            }
            if (compte > 0) {
                lacet = (float) (sommeLacet / compte);
                tangage = (float) (sommeTangage / compte);
            }
        }

        if (etapeCalibrage == 0 && air.horizontal() < 0.5f) {
            messageCalibrage = axe == Air.AXE_HAUT
                    ? "手机立得太直了：把顶部压向屏幕方向"
                    : "手机平着拿了：竖起来、背面对准屏幕";
            vibration(30);
            invalidate();
            return;
        }

        lacets[etapeCalibrage] = lacet;
        tangages[etapeCalibrage] = tangage;
        etapeCalibrage++;
        messageCalibrage = "";
        vibration(14);
        if (etapeCalibrage >= CALIBRAGE_ETAPES) {
            terminerCalibrage();
        }
        invalidate();
    }

    private void terminerCalibrage() {
        lacet0 = lacets[0];
        tangage0 = tangages[0];
        float gauche = Math.abs(deltaAngle(lacets[1] - lacet0));
        float droite = Math.abs(deltaAngle(lacets[2] - lacet0));
        float haut = Math.abs(tangages[3] - tangage0);
        float bas = Math.abs(tangages[4] - tangage0);

        // Trop petit = l'utilisateur n'a pas vraiment tourne le telephone. Accepter ces
        // valeurs rend le curseur hypersensible : on refuse et on explique.
        if (gauche < 5f || droite < 5f || haut < 4f || bas < 4f) {
            etapeCalibrage = 0;
            messageCalibrage = String.format(
                    "范围太小（左右 %.0f°/%.0f°，上下 %.0f°/%.0f°）——每一步都要真的把手机转到屏幕边缘",
                    gauche, droite, haut, bas);
            vibration(60);
            invalidate();
            return;
        }

        porteeG = gauche;
        porteeD = droite;
        porteeHt = haut;
        porteeBs = bas;
        calibrage = false;
        calibre = true;
        getContext().getSharedPreferences("VISEUR", Context.MODE_PRIVATE).edit()
                .putFloat("cal_lacet", lacet0)
                .putFloat("cal_tangage", tangage0)
                .putFloat("cal_gauche", porteeG)
                .putFloat("cal_droite", porteeD)
                .putFloat("cal_haut", porteeHt)
                .putFloat("cal_bas", porteeBs)
                .putInt("cal_axe", axe)
                .apply();
        viseeX = 0.5f;
        viseeY = 0.5f;
        dernierX = -1;
        vibration(26);
        reseau.position(32768, 32768);
        invalidate();
    }

    private void vibration(int ms) {
        try {
            if (vibreur != null && vibreur.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    vibreur.vibrate(android.os.VibrationEffect.createOneShot(ms, 90));
                } else {
                    vibreur.vibrate(ms);
                }
            }
        } catch (RuntimeException ignore) {
            // pas de vibreur utilisable : sans importance
        }
    }

    private String couper(String texte, float largeur, float taille) {
        f.setTextSize(taille);
        if (f.measureText(texte) <= largeur) {
            return texte;
        }
        String t = texte;
        while (t.length() > 1 && f.measureText(t + "…") > largeur) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }
}
