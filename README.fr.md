# Viseur — le téléphone qui devient un pointeur laser

Viseur transforme un téléphone Android en souris et en télécommande pour Windows.
On tient le téléphone comme un pointeur laser : le bord haut (côté écouteur) indique un
point de l'écran, et le curseur du PC va exactement là. Pas de mouvement relatif, pas de
dérive : on pointe, il pointe.

## Ce qu'il fait

- **Viser à l'absolu** : 5 points de calibration (centre, gauche, droite, haut, bas) et le
  curseur suit l'angle réel du téléphone, projeté en tangente.
- **Deux axes de visée** : bord haut (par défaut) ou dos de l'appareil, au choix.
- **Sensibilité réglable** de 0,30× à 2,00×, mémorisée.
- **Clic gauche / droit, molette, touches** : F5, ←/→, Esc, B, volume, mute, lecture,
  piste suivante, afficher le bureau (Win+D).
- **Mode pavé tactile** pour les téléphones sans capteur de rotation.
- **Mise à jour intégrée** : l'application interroge la dernière release GitHub au
  démarrage, télécharge l'APK et lance l'installation elle-même.

## Installation

1. Sur le PC : `ViseurServeur.py` (Windows, Python 3). Il affiche l'adresse du PC et un
   code à 4 chiffres, conservé dans `code.txt` d'un lancement à l'autre.
2. Sur le téléphone : installer `Viseur.apk` (télécharger la dernière release), même
   Wi-Fi que le PC.
3. Connexion : l'appli trouve le PC toute seule ; on saisit le code.
4. Calibration : viser le centre de l'écran puis ses quatre bords, en tapant le cercle.

## Compilation

Aucun Gradle : `aapt2` + `javac` + `d8` + `apksigner`.

```powershell
cd android
.\build-apk.ps1        # produit dist\Viseur.apk, signé
```

Le script attend le SDK dans `C:\AndroidSdk` et le JDK 21 ; voir les chemins en tête de
fichier pour les adapter. `JAVA_HOME` doit être défini pour que `d8` trouve Java.

## Protocole

UDP, port 48765. En-tête `0x57` + type + numéro de séquence.

| type | sens | contenu |
|-----:|------|---------|
| 1 | télé → PC | mouvement relatif (dx, dy) |
| 2 | télé → PC | position absolue (x, y sur 65535) |
| 3 | télé → PC | clic (bouton, nombre) |
| 4 | télé → PC | molette |
| 5 | télé → PC | touche (code virtuel) |
| 7 / 11 | télé ↔ PC | appairage / résultat |
| 9 / 10 | télé → PC → télé | découverte / annonce |
| 12 | télé → PC | bouton enfoncé / relâché (glisser) |

## Structure

```
ViseurServeur.py          serveur Windows (UDP + SendInput)
Viseur.bat                lanceur double-clic
android/src/.../MainActivity.java   écran, connexion, mise à jour
android/src/.../VueViseur.java    tout le dessin et les gestes
android/src/.../Air.java            capteur d'orientation → lacet/tangage
android/src/.../Reseau.java         UDP (file d'envoi, réception)
android/src/.../MiseAJour.java      vérification GitHub + installation
android/build-apk.ps1       compilation et signature
outils/                     petits scripts de test
```

## Licence

Usage personnel. Fait pour un usage privé, sans garantie.
