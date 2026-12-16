package fr.lengyuan.baguette;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Sert les fichiers du cache (l'APK telecharge) au programme d'installation.
 *
 * <p>Depuis Android 7, on ne peut plus passer un chemin file:// a une autre application.
 * Ce tout petit fournisseur donne une URI content:// que le programme d'installation
 * d'Android accepte, sans embarquer AndroidX.</p>
 */
public class FichierProvider extends ContentProvider {

    public static final String AUTORITE = "fr.lengyuan.baguette.fichiers";

    public static Uri uri(String nom) {
        return Uri.parse("content://" + AUTORITE + "/" + nom);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        String nom = u.getLastPathSegment();
        if (nom == null || nom.contains("/") || nom.contains("..")) {
            throw new FileNotFoundException("nom refuse");
        }
        File fichier = new File(getContext().getCacheDir(), nom);
        return ParcelFileDescriptor.open(fichier, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri u) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri u, String[] projection, String selection, String[] args,
                        String tri) {
        return null;
    }

    @Override
    public Uri insert(Uri u, ContentValues valeurs) {
        return null;
    }

    @Override
    public int delete(Uri u, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues valeurs, String selection, String[] args) {
        return 0;
    }
}
