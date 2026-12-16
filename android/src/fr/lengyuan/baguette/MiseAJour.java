package fr.lengyuan.baguette;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Cherche la derniere version sur GitHub, la telecharge, puis passe la main au
 * programme d'installation d'Android.
 *
 * <p>Pas de bibliotheque : on lit le petit JSON de l'API GitHub a la main et on confie
 * le telechargement au DownloadManager du systeme (il survit a la mise en veille de
 * l'application et fournit une URI content:// que le programme d'installation accepte).</p>
 */
public final class MiseAJour {

    /** Version de cette compilation. A garder alignee avec AndroidManifest.xml. */
    public static final String VERSION = "1.2.0";

    private static final String DEPOT = "lengyuan1/Baguette";
    private static final String API = "https://api.github.com/repos/" + DEPOT + "/releases/latest";

    public interface Ecoute {
        /** version distante, url de l'apk, taille en octets (-1 si inconnue) */
        void surNouvelleVersion(String version, String url, long taille);

        void surAJour(String version);

        void surEchec(String raison);
    }

    private MiseAJour() {
    }

    /** Verifie en arriere-plan ; le resultat revient sur le fil principal. */
    public static void verifier(final Ecoute ecoute) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Handler fil = new Handler(Looper.getMainLooper());
                String json = null;
                String raison = "未知错误";
                try {
                    HttpURLConnection lien = (HttpURLConnection) new URL(API).openConnection();
                    lien.setConnectTimeout(8000);
                    lien.setReadTimeout(8000);
                    lien.setRequestProperty("User-Agent", "Baguette/" + VERSION);
                    lien.setRequestProperty("Accept", "application/vnd.github+json");
                    int code = lien.getResponseCode();
                    if (code == 404) {
                        raison = "GitHub 上还没有发布版本";
                    } else if (code != 200) {
                        raison = "GitHub 返回 " + code;
                    } else {
                        InputStream flux = lien.getInputStream();
                        ByteArrayOutputStream tas = new ByteArrayOutputStream();
                        byte[] tampon = new byte[4096];
                        int lus;
                        while ((lus = flux.read(tampon)) > 0) {
                            tas.write(tampon, 0, lus);
                        }
                        flux.close();
                        json = new String(tas.toByteArray(), "UTF-8");
                    }
                } catch (Exception e) {
                    raison = "网络不通（" + e.getClass().getSimpleName() + "）";
                }

                if (json == null) {
                    final String motif = raison;
                    fil.post(new Runnable() {
                        @Override
                        public void run() {
                            ecoute.surEchec(motif);
                        }
                    });
                    return;
                }

                String etiquette = valeur(json, "tag_name");
                final String version = etiquette == null ? "" : etiquette.replaceFirst("^[vV]", "");
                String url = null;
                long taille = -1;
                int depuis = 0;
                while (true) {
                    int i = json.indexOf("\"browser_download_url\"", depuis);
                    if (i < 0) {
                        break;
                    }
                    String candidate = valeur(json, "browser_download_url", i);
                    depuis = i + 10;
                    if (candidate == null) {
                        continue;
                    }
                    if (candidate.toLowerCase().endsWith(".apk")) {
                        url = candidate;
                        taille = nombre(json, "size", i);
                        break;
                    }
                }

                final String urlFinale = url;
                final long tailleFinale = taille;
                if (version.length() == 0 || urlFinale == null) {
                    fil.post(new Runnable() {
                        @Override
                        public void run() {
                            ecoute.surEchec("最新版本里没有 APK 文件");
                        }
                    });
                    return;
                }
                final boolean plusRecent = comparer(version, VERSION) > 0;
                fil.post(new Runnable() {
                    @Override
                    public void run() {
                        if (plusRecent) {
                            ecoute.surNouvelleVersion(version, urlFinale, tailleFinale);
                        } else {
                            ecoute.surAJour(VERSION);
                        }
                    }
                });
            }
        }, "baguette-maj-verif").start();
    }

    /** Vrai si Android autorise cette appli a installer un paquet. */
    public static boolean peutInstaller(Context contexte) {
        if (Build.VERSION.SDK_INT < 26) {
            return true;
        }
        return contexte.getPackageManager().canRequestPackageInstalls();
    }

    /** Ecran systeme pour autoriser l'installation depuis cette appli. */
    public static void demanderAutorisation(Activity activite) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activite.getPackageName()));
            activite.startActivity(i);
        } catch (Exception ignore) {
            // certains systemes n'ont pas cet ecran : l'installation echouera, c'est tout
        }
    }

    /** Telecharge l'APK puis ouvre le programme d'installation. */
    public static void installer(final Activity activite, final String url) {
        final Handler fil = new Handler(Looper.getMainLooper());
        Toast.makeText(activite, "正在下载更新…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File cible = new File(activite.getCacheDir(), "Baguette-maj.apk");
                String motif = "?";
                // Deux essais : un Wi-Fi qui hoquette ne doit pas faire echouer la mise a jour.
                for (int essai = 0; essai < 2; essai++) {
                    try {
                        telecharger(url, cible);
                        motif = null;
                        break;
                    } catch (Exception e) {
                        motif = e.getClass().getSimpleName();
                        if (e.getMessage() != null) {
                            motif += " " + e.getMessage();
                        }
                    }
                }
                final String echec = motif;
                fil.post(new Runnable() {
                    @Override
                    public void run() {
                        if (echec == null) {
                            lancerInstallation(activite, FichierProvider.uri("Baguette-maj.apk"));
                        } else {
                            Toast.makeText(activite, "更新下载失败：" + echec,
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "baguette-maj-telechargement").start();
    }

    private static void telecharger(String url, File cible) throws Exception {
        HttpURLConnection lien = (HttpURLConnection) new URL(url).openConnection();
        lien.setConnectTimeout(10000);
        lien.setReadTimeout(15000);
        lien.setInstanceFollowRedirects(true);
        lien.setRequestProperty("User-Agent", "Baguette/" + VERSION);
        lien.connect();
        int code = lien.getResponseCode();
        if (code != 200) {
            throw new IllegalStateException("HTTP " + code);
        }
        InputStream flux = lien.getInputStream();
        File temporaire = new File(cible.getParentFile(), cible.getName() + ".partiel");
        java.io.FileOutputStream sortie = new java.io.FileOutputStream(temporaire);
        try {
            byte[] tampon = new byte[16384];
            int lus;
            long total = 0;
            while ((lus = flux.read(tampon)) > 0) {
                sortie.write(tampon, 0, lus);
                total += lus;
                if (total > 60L * 1024 * 1024) {
                    throw new IllegalStateException("fichier trop gros");
                }
            }
            sortie.flush();
            if (total < 50L * 1024) {
                throw new IllegalStateException("fichier trop petit");
            }
        } finally {
            try {
                sortie.close();
            } catch (Exception ignore) {
                // rien
            }
            try {
                flux.close();
            } catch (Exception ignore) {
                // rien
            }
        }
        // Un vrai APK est une archive zip : il commence par "PK".
        java.io.FileInputStream verif = new java.io.FileInputStream(temporaire);
        try {
            if (verif.read() != 'P' || verif.read() != 'K') {
                throw new IllegalStateException("ce n'est pas un APK");
            }
        } finally {
            verif.close();
        }
        if (cible.exists() && !cible.delete()) {
            throw new IllegalStateException("impossible de remplacer l'ancien fichier");
        }
        if (!temporaire.renameTo(cible)) {
            throw new IllegalStateException("impossible d'enregistrer le fichier");
        }
    }

    private static void lancerInstallation(Activity activite, Uri apk) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(apk, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activite.startActivity(i);
        } catch (Exception ignore) {
            // pas de programme d'installation : rien a faire de plus
        }
    }

    // ------------------------------------------------------------- JSON a la main

    private static String valeur(String json, String cle) {
        return valeur(json, cle, 0);
    }

    private static String valeur(String json, String cle, int depuis) {
        int i = json.indexOf("\"" + cle + "\"", depuis);
        if (i < 0) {
            return null;
        }
        int deuxPoints = json.indexOf(':', i);
        if (deuxPoints < 0) {
            return null;
        }
        int debut = json.indexOf('"', deuxPoints + 1);
        if (debut < 0) {
            return null;
        }
        int fin = json.indexOf('"', debut + 1);
        if (fin < 0) {
            return null;
        }
        return json.substring(debut + 1, fin);
    }

    private static long nombre(String json, String cle, int depuis) {
        int i = json.indexOf("\"" + cle + "\"", depuis);
        if (i < 0) {
            return -1;
        }
        int deuxPoints = json.indexOf(':', i);
        if (deuxPoints < 0) {
            return -1;
        }
        int fin = deuxPoints + 1;
        while (fin < json.length() && !Character.isDigit(json.charAt(fin))) {
            fin++;
        }
        int debut = fin;
        while (fin < json.length() && Character.isDigit(json.charAt(fin))) {
            fin++;
        }
        if (fin <= debut) {
            return -1;
        }
        try {
            return Long.parseLong(json.substring(debut, fin));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Compare deux versions "1.2.3" : negatif si a est plus ancienne que b. */
    public static int comparer(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int g = morceau(x, i);
            int d = morceau(y, i);
            if (g != d) {
                return g < d ? -1 : 1;
            }
        }
        return 0;
    }

    private static int morceau(String[] parties, int i) {
        if (i >= parties.length) {
            return 0;
        }
        String t = parties[i].replaceAll("[^0-9].*$", "");
        if (t.length() == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
