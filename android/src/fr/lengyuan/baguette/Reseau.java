package fr.lengyuan.baguette;

import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Liaison UDP avec le serveur PC.
 *
 * <p>Deux fils : un qui envoie (toutes les commandes passent par une file, jamais depuis
 * l'interface — Android interdit le reseau sur le fil principal), un qui ecoute les
 * reponses. Les commandes ne sont pas acquittees : en reseau local, un paquet perdu ne
 * se voit pas, et attendre une confirmation ajouterait de la latence au curseur.</p>
 */
public class Reseau {

    public static final int PORT = 48765;
    public static final byte MAGIC = 0x57;

    public static final int T_MOVE_REL = 1;
    public static final int T_MOVE_ABS = 2;
    public static final int T_CLICK = 3;
    public static final int T_SCROLL = 4;
    public static final int T_KEY = 5;
    public static final int T_BYE = 6;
    public static final int T_PAIR = 7;
    public static final int T_PING = 8;
    public static final int T_DISCOVER = 9;
    public static final int T_ANNOUNCE = 10;
    public static final int T_PAIRED = 11;
    public static final int T_BOUTON = 12;

    public static class Hote {
        public final String nom;
        public final String ip;
        public final int largeur;
        public final int hauteur;

        Hote(String nom, String ip, int largeur, int hauteur) {
            this.nom = nom;
            this.ip = ip;
            this.largeur = largeur;
            this.hauteur = hauteur;
        }
    }

    public interface Ecoute {
        void surHote(Hote hote);

        void surAppariement(boolean accepte, int largeur, int hauteur);

        void surEtat(boolean connecte);
    }

    private static class Envoi {
        final byte[] data;
        final String hote;

        Envoi(byte[] data, String hote) {
            this.data = data;
            this.hote = hote;
        }
    }

    private final Handler fil = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<Envoi> file = new LinkedBlockingQueue<Envoi>(1024);
    private DatagramSocket socket;
    private Thread emission;
    private Thread reception;
    private boolean actif;
    private byte sequence;
    private volatile String cible;
    private Ecoute ecoute;
    private volatile long dernierContact;

    public void brancher(Ecoute e) {
        this.ecoute = e;
    }

    public String cible() {
        return cible;
    }

    public long dernierContact() {
        return dernierContact;
    }

    public boolean connecte() {
        return cible != null && System.currentTimeMillis() - dernierContact < 4000;
    }

    private synchronized DatagramSocket socket() throws IOException {
        if (socket == null || socket.isClosed()) {
            DatagramSocket s = new DatagramSocket();
            s.setBroadcast(true);
            s.setSoTimeout(1000);
            socket = s;
        }
        return socket;
    }

    public synchronized void demarrer() {
        if (actif) {
            return;
        }
        actif = true;
        emission = new Thread(new Runnable() {
            @Override
            public void run() {
                // L'adresse du PC ne change pas : on la resout une fois, sinon chaque
                // paquet repaie une resolution d'adresse (et ca se sent, ca saccade).
                String hoteConnu = null;
                InetAddress adresse = null;
                while (actif) {
                    Envoi envoi;
                    try {
                        envoi = file.poll(300, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException stop) {
                        return;
                    }
                    if (envoi == null) {
                        continue;
                    }
                    try {
                        if (adresse == null || !envoi.hote.equals(hoteConnu)) {
                            adresse = InetAddress.getByName(envoi.hote);
                            hoteConnu = envoi.hote;
                        }
                        DatagramSocket s = socket();
                        s.send(new DatagramPacket(envoi.data, envoi.data.length, adresse, PORT));
                    } catch (IOException e) {
                        // reseau qui tombe : l'interface affichera l'etat
                        adresse = null;
                    }
                }
            }
        }, "baguette-emission");
        emission.setDaemon(true);
        emission.start();

        reception = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] tampon = new byte[512];
                while (actif) {
                    try {
                        DatagramSocket s = socket();
                        DatagramPacket p = new DatagramPacket(tampon, tampon.length);
                        s.receive(p);
                        lire(p.getData(), p.getLength(), p.getAddress().getHostAddress());
                    } catch (java.net.SocketTimeoutException ignore) {
                        // rien recu : situation normale
                    } catch (IOException e) {
                        if (!actif) {
                            return;
                        }
                        try {
                            Thread.sleep(120);
                        } catch (InterruptedException stop) {
                            return;
                        }
                    } catch (RuntimeException e) {
                        // un paquet malforme ne doit pas tuer la reception
                    }
                }
            }
        }, "baguette-reception");
        reception.setDaemon(true);
        reception.start();
    }

    public synchronized void arreter() {
        actif = false;
        if (socket != null) {
            socket.close();
            socket = null;
        }
        if (emission != null) {
            emission.interrupt();
            emission = null;
        }
        if (reception != null) {
            reception.interrupt();
            reception = null;
        }
    }

    // --------------------------------------------------------------- lecture

    private void lire(byte[] data, int taille, String ip) {
        if (taille < 3 || data[0] != MAGIC) {
            return;
        }
        int type = data[1] & 0xFF;
        if (type != T_PAIRED) {
            dernierContact = System.currentTimeMillis();
        }
        if (type == T_ANNOUNCE) {
            int fin = 3;
            while (fin < taille && data[fin] != 0) {
                fin++;
            }
            String nom = new String(data, 3, Math.max(0, fin - 3), Charset.forName("UTF-8"));
            int largeur = 0;
            int hauteur = 0;
            if (fin + 4 < taille) {
                ByteBuffer b = ByteBuffer.wrap(data, fin + 1, 4).order(ByteOrder.LITTLE_ENDIAN);
                largeur = b.getShort() & 0xFFFF;
                hauteur = b.getShort() & 0xFFFF;
            }
            final Hote hote = new Hote(nom.isEmpty() ? ip : nom, ip, largeur, hauteur);
            fil.post(new Runnable() {
                @Override
                public void run() {
                    if (ecoute != null) {
                        ecoute.surHote(hote);
                    }
                }
            });
        } else if (type == T_PAIRED) {
            final boolean ok = taille > 3 && data[3] == 1;
            int largeur = 0;
            int hauteur = 0;
            if (taille >= 8) {
                ByteBuffer b = ByteBuffer.wrap(data, 4, 4).order(ByteOrder.LITTLE_ENDIAN);
                largeur = b.getShort() & 0xFFFF;
                hauteur = b.getShort() & 0xFFFF;
            }
            if (ok) {
                cible = ip;
                dernierContact = System.currentTimeMillis();
            }
            final int l = largeur;
            final int h = hauteur;
            fil.post(new Runnable() {
                @Override
                public void run() {
                    if (ecoute != null) {
                        ecoute.surAppariement(ok, l, h);
                        ecoute.surEtat(ok);
                    }
                }
            });
        } else if (type == T_PING && cible == null) {
            cible = ip;
            fil.post(new Runnable() {
                @Override
                public void run() {
                    if (ecoute != null) {
                        ecoute.surEtat(true);
                    }
                }
            });
        }
    }

    // --------------------------------------------------------------- envoi

    private byte[] paquet(int type, int tailleCharge) {
        byte[] b = new byte[3 + tailleCharge];
        b[0] = MAGIC;
        b[1] = (byte) type;
        b[2] = sequence++;
        return b;
    }

    private void poster(byte[] paquet, String hote) {
        if (hote == null) {
            return;
        }
        // Si la file s'engorge (reseau capricieux), on jette : les positions suivantes
        // disent de toute facon ou aller, inutile de rejouer du retard.
        if (file.size() > 320) {
            file.clear();
        }
        file.offer(new Envoi(paquet, hote));
    }

    public void decouvrir() {
        byte[] q = paquet(T_DISCOVER, 0);
        for (String adresse : diffusions()) {
            poster(q, adresse);
        }
    }

    private List<String> diffusions() {
        List<String> liste = new ArrayList<String>();
        liste.add("255.255.255.255");
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                    InetAddress diffusion = ia.getBroadcast();
                    if (diffusion != null) {
                        String ip = diffusion.getHostAddress();
                        if (ip != null && !liste.contains(ip)) {
                            liste.add(ip);
                        }
                    }
                }
            }
        } catch (Exception ignore) {
            // enumeration impossible : la diffusion globale suffit souvent
        }
        return liste;
    }

    public void apparier(String ip, String code) {
        cible = ip;
        byte[] p = paquet(T_PAIR, 4);
        byte[] c = code == null ? new byte[0] : code.getBytes(Charset.forName("US-ASCII"));
        for (int i = 0; i < 4; i++) {
            p[3 + i] = i < c.length ? c[i] : (byte) '0';
        }
        poster(p, ip);
    }

    public void deplacement(int dx, int dy) {
        byte[] p = paquet(T_MOVE_REL, 4);
        p[3] = (byte) (dx & 0xFF);
        p[4] = (byte) ((dx >> 8) & 0xFF);
        p[5] = (byte) (dy & 0xFF);
        p[6] = (byte) ((dy >> 8) & 0xFF);
        poster(p, cible);
    }

    /** Position absolue, 0..65535 sur chaque axe. */
    public void position(int nx, int ny) {
        byte[] p = paquet(T_MOVE_ABS, 4);
        p[3] = (byte) (nx & 0xFF);
        p[4] = (byte) ((nx >> 8) & 0xFF);
        p[5] = (byte) (ny & 0xFF);
        p[6] = (byte) ((ny >> 8) & 0xFF);
        poster(p, cible);
    }

    public void clic(int bouton, int fois) {
        byte[] p = paquet(T_CLICK, 2);
        p[3] = (byte) bouton;
        p[4] = (byte) fois;
        poster(p, cible);
    }

    /**
     * Bouton enfonce ou relache, sans le relacher tout de suite : c'est ce qui permet de
     * glisser (deplacer une fenetre, selectionner du texte) en gardant le doigt pose.
     */
    public void bouton(int bouton, boolean enfonce) {
        byte[] p = paquet(T_BOUTON, 2);
        p[3] = (byte) bouton;
        p[4] = (byte) (enfonce ? 1 : 0);
        poster(p, cible);
    }

    public void molette(int dy, int dx) {
        byte[] p = paquet(T_SCROLL, 4);
        p[3] = (byte) (dy & 0xFF);
        p[4] = (byte) ((dy >> 8) & 0xFF);
        p[5] = (byte) (dx & 0xFF);
        p[6] = (byte) ((dx >> 8) & 0xFF);
        poster(p, cible);
    }

    public void touche(int vk) {
        byte[] p = paquet(T_KEY, 2);
        p[3] = (byte) (vk & 0xFF);
        p[4] = (byte) ((vk >> 8) & 0xFF);
        poster(p, cible);
    }

    public void quitter() {
        poster(paquet(T_BYE, 0), cible);
        cible = null;
    }

    public void oublier() {
        cible = null;
    }
}
