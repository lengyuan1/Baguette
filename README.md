```markdown
# Viseur

**Transformez un téléphone Android en pointeur laser absolu pour Windows.**
Pointez le téléphone vers l'écran — le curseur se place exactement là où vous visez. Pas de
mouvement relatif, pas de dérive, plus besoin de « soulever et recentrer ».

<p align="center">
  <img src="android/v200.png" width="240" alt="Écran principal de Viseur">
  <img src="android/capture-menu.png" width="240" alt="Tiroir de touches rapides">
</p>

![version](https://img.shields.io/badge/version-2.0.0-4B84F7)
![platform](https://img.shields.io/badge/Android-7.0%2B%20%C2%B7%20Windows%2010%2F11-3DD68C)
![size](https://img.shields.io/badge/APK-577%20KB-8A93A0)

---

## Pourquoi ce projet existe

Toutes les applications de type « téléphone comme souris » que j'ai essayées traduisent la
rotation du gyroscope en un mouvement **relatif** du curseur : tournez de 10°, le curseur
parcourt N pixels. Les petites erreurs s'accumulent, si bien qu'on finit par devoir soulever
le téléphone et le recentrer toutes les quelques minutes — inutilisable en présentation ou
depuis le canapé.

Viseur inverse ce modèle. Une calibration en cinq points mesure le champ de vision angulaire
réel, et à chaque image l'orientation du téléphone est projetée directement en coordonnées
d'écran. **Pointez vers un coin, le curseur est dans ce coin** — une correspondance absolue
qui n'accumule jamais d'erreur.

## Fonctionnalités

- **Pointage absolu** — projection gnomonique (en tangente) du lacet/tangage, avec les quatre
  bords calibrés séparément, afin qu'un téléphone tenu en biais reste précis.
- **Deux axes de visée** — bord supérieur du téléphone (par défaut) ou dos de l'appareil.
- **Le clic ne déplace pas le curseur** — la visée se fige au moment de l'appui, en utilisant
  la pose du capteur enregistrée 30 ms *avant* l'impact du doigt, puis reprend en résorbant le
  décalage.
- **Appui long = glisser-déposer**, comme sur un pavé tactile d'ordinateur portable ; deux
  doigts = clic droit ; balayage à deux doigts = molette de défilement.
- **Mode pavé tactile de secours** pour les téléphones sans gyroscope.
- **Touches de présentation et multimédia** — F5, ←/→, Esc, B, volume, muet, lecture, piste
  suivante, Win+D.
- **Mise à jour automatique** — l'application interroge la dernière release GitHub, télécharge
  l'APK et le transmet à l'installateur système. Le code d'appairage et la calibration sont
  conservés après la mise à jour.
- **Un fichier par responsabilité, zéro bibliothèque tierce** — APK de 577 Ko.

## Comment ça fonctionne


```

```
    téléphone (lacet, tangage)              PC

```

┌────────────────────────────────┐        ┌──────────────────────────────┐
│ accéléromètre + magnétomètre   │ UDP 48765 │  SendInput (absolu)          │
│  → calibration en 5 points     │ ────────► │  pont curseur à 250 Hz       │
│  → projection en tangente      │           │  appairage + découverte      │
│  → coordonnées écran 0…1       │ ◄──────── │                              │
└────────────────────────────────┘  annonce  └──────────────────────────────┘

```

1. **Calibration.** L'utilisateur vise le centre de l'écran avec le bord supérieur du
   téléphone, puis chacun des quatre bords. Chaque échantillon est la moyenne des 15 dernières
   mesures du capteur, car le doigt qui touche l'écran fait bouger l'appareil d'un ou deux
   degrés.
2. **Projection.** Un angle brut est converti en `tan(angle) / tan(bord calibré)`, borné à
   ±1,6 puis ramené entre `0…1`. La tangente respecte la géométrie : le curseur correspond au
   rayon qui frapperait réellement l'écran, et non à un angle linéaire.
3. **Transport.** Les commandes sont des datagrammes UDP avec un en-tête de 4 octets : un octet
   magique, un type et un numéro de séquence. Le choix d'UDP s'explique par le fait qu'un paquet
   de mouvement perdu est invisible sur un réseau local, et attendre des accusés de réception
   ajouterait de la latence à chaque pixel.
4. **Côté serveur.** L'agent Windows valide le code d'appairage, convertit les coordonnées
   normalisées en événements `SendInput` absolus et interpole les positions entrantes à une
   fréquence stable de 250 Hz afin que le curseur glisse au lieu de sauter d'un paquet à
   l'autre.

## Notes d'ingénierie

| Problème | Solution dans le code |
| --- | --- |
| Le clic atterrit à côté du pointeur | La visée est figée à l'événement `ACTION_DOWN`, en utilisant la pose mise en tampon 30 ms plus tôt ; après le relâchement, le décalage résiduel est estompé sur ~150 ms au lieu de sauter brusquement. |
| Sauts de boussole (écarts de 180°) | Les sauts isolés de lacet/tangage > 35° sont rejetés ; trois consécutifs sont acceptés, car cela signifie que l'utilisateur s'est réellement retourné. |
| Téléphone pointé vers le sol | Le curseur est maintenu en place au lieu de partir dans un coin lorsque l'appareil est proche de l'horizontale. |
| Curseur en escalier sur un téléphone 60 Hz | Le serveur rééchantillonne les positions à 250 Hz grâce à un pont continu. |
| Batterie sur un écran toujours allumé | Le rendu ne tourne que lorsqu'une animation est en cours ; l'écran au repos ne se redessine pas. |
| Animations sans boîte à outils UI | Une couche partagée de ressorts/transitions pilote le rebond des boutons, l'ouverture échelonnée du tiroir et l'effet de brillance de la pastille d'état ; tout le rendu tient dans un seul `View.onDraw` sur `Canvas`. |
| Sans Gradle, sans Android Studio | `build-apk.ps1` enchaîne `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` et produit un APK signé en une seule commande. |

## Protocole (UDP 48765)

En-tête : `0x57` · type · séquence (little endian).

| Type | Direction | Contenu |
| ---: | --- | --- |
| 1 | téléphone → PC | mouvement relatif (dx, dy) |
| 2 | téléphone → PC | position absolue (x, y normalisés sur 65535) |
| 3 | téléphone → PC | clic (bouton, nombre) |
| 4 | téléphone → PC | molette |
| 5 | téléphone → PC | touche (code de touche virtuelle) |
| 7 / 11 | téléphone ↔ PC | demande d'appairage / résultat |
| 9 / 10 | téléphone → PC → téléphone | découverte / annonce (nom d'hôte, taille d'écran) |
| 12 | téléphone → PC | bouton enfoncé / relâché (glisser-déposer par appui long) |

## Structure du dépôt


```

ViseurServeur.py              agent Windows : serveur UDP + ctypes SendInput
Viseur.bat                    lanceur double-clic
code.txt                      code d'appairage (régénéré si supprimé)
android/src/fr/lengyuan/Viseur/
MainActivity.java         boîte de connexion, invite de mise à jour, cycle de vie
VueViseur.java            toute l'interface : rendu, gestes, calibration, animations
Air.java                  capteur d'orientation → lacet / tangage
Reseau.java               transport UDP, file d'envoi, découverte
MiseAJour.java            vérification GitHub Release + installation APK
android/build-apk.ps1         compilation et signature sans Gradle
android/dist/Viseur.apk       binaire installable

```

`VueViseur.java` est volontairement une classe unique : l'interface est dessinée une fois par
image avec `Canvas`, la détection des clics se fait sur des zones `RectF` remplies lors de la
même passe, et il n'y a ni layout XML, ni fragment, ni dépendance.

## Compilation

Prérequis : JDK 21 et Android SDK build-tools 36 (`aapt2`, `d8`, `zipalign`, `apksigner`).

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\build-apk.ps1
# → dist\Viseur.apk, signé

```

## Lancement

1. Sur le PC : lancer `Viseur.bat` — il affiche l'adresse de la machine et un code
d'appairage à 4 chiffres.
2. Sur le téléphone : installer `Viseur.apk` et se connecter au même réseau Wi-Fi.
3. Appuyer sur la pastille d'état, sélectionner le PC, puis saisir le code.
4. Calibrer une fois (5 points), puis pointer.

## Feuille de route

* Calibration multipoint pour réduire l'erreur résiduelle sur les bords de l'écran.
* Transport USB / Bluetooth en option pour les salles sans Wi-Fi.
* Interface traduite (l'interface est actuellement en chinois ; le français et l'anglais arrivent
ensuite).

## Pourquoi « Viseur » ?

Un *viseur* est le réticule à travers lequel on regarde pour ajuster son tir, et par extension
l'action même de viser. C'est tout le principe du produit : pas de glissement, pas de
mouvement relatif, on vise et le curseur est là. Le code et les commentaires sont également en
français, pour que le nom, le code source et la personne qui l'a écrit pointent tous dans la
même direction.

## Licence

Projet personnel, sans garantie. Le code est publié à titre de référence et pour la
réutilisation des techniques.

```

```
