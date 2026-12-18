# Viseur

**Transformez un téléphone Android en pointeur laser pour Windows.**
Pointez le téléphone vers l’écran et le curseur se place à l’endroit visé. Aucun mouvement relatif, aucune dérive, plus besoin de soulever le téléphone pour le recentrer.

<p align="center">
  <img src="android/v200.png" width="240" alt="Écran principal de Viseur">
  <img src="android/capture-menu.png" width="240" alt="Menu des touches rapides">
</p>

![version](https://img.shields.io/badge/version-2.0.0-4B84F7)
![plateforme](https://img.shields.io/badge/Android-7.0%2B%20%C2%B7%20Windows%2010%2F11-3DD68C)
![taille](https://img.shields.io/badge/APK-577%20KB-8A93A0)

---

## Pourquoi ce projet ?

Les applications de souris sur téléphone que j’ai essayées convertissent la rotation du gyroscope en déplacement **relatif** du curseur. Une rotation de 10° déplace le curseur d’un certain nombre de pixels. Les petites erreurs s’accumulent et obligent à soulever puis à recentrer le téléphone toutes les quelques minutes. Cela devient peu pratique pour les présentations ou pour utiliser la souris depuis un canapé.

Viseur utilise un autre principe. Une calibration en cinq points mesure le champ angulaire réel. À chaque image, l’orientation du téléphone est projetée directement sur les coordonnées de l’écran. **Pointez un coin et le curseur se place dans ce coin.** Cette correspondance absolue évite l’accumulation des erreurs.

## Fonctionnalités

- **Pointage absolu** — projection gnomonique (tangente) du lacet et du tangage. Les quatre bords sont calibrés séparément pour conserver la précision lorsque le téléphone est tenu de biais.
- **Deux axes de visée** — le bord supérieur du téléphone par défaut, ou son dos.
- **Le clic ne déplace pas le curseur** — la visée est figée au contact du doigt à partir de la mesure prise 30 ms *avant* le toucher. Elle reprend ensuite progressivement en absorbant le décalage.
- **Appui prolongé pour glisser** comme sur un pavé tactile, toucher à deux doigts pour le clic droit et balayage à deux doigts pour la molette.
- **Mode pavé tactile** pour les téléphones sans gyroscope.
- **Touches de présentation et multimédias** — F5, ←/→, Échap, B, volume, sourdine, lecture, piste suivante et Win+D.
- **Mise à jour intégrée** — l’application consulte la dernière version GitHub, télécharge l’APK et le transmet à l’installateur du système. Le code d’appairage et la calibration sont conservés.
- **Un fichier par responsabilité, aucune bibliothèque tierce** — APK de 577 Ko.

## Fonctionnement

```
        téléphone (lacet, tangage)               PC
 ┌───────────────────────────┐        ┌───────────────────────────┐
 │ accéléromètre + magnétomètre │ UDP 48765 │ SendInput (absolu)        │
 │ → calibration en 5 points │ ─────► │ curseur à 250 Hz          │
 │ → projection tangente     │        │ appairage + découverte   │
 │ → coordonnées 0…1         │ ◄───── │                           │
 └───────────────────────────┘ annonce└───────────────────────────┘
```

1. **Calibration.** L’utilisateur vise le centre de l’écran avec le bord supérieur du téléphone, puis chacun des quatre bords. Chaque échantillon correspond à la moyenne des 15 dernières mesures des capteurs, car le contact du doigt déplace le téléphone d’un ou deux degrés.
2. **Projection.** Un angle brut est converti en `tan(angle) / tan(bord calibré)`, limité à ±1,6 puis ramené à l’intervalle `0…1`. La tangente permet au curseur de correspondre au rayon qui toucherait réellement l’écran.
3. **Transport.** Les commandes sont envoyées sous forme de datagrammes UDP avec un en-tête de 4 octets comprenant un octet magique, un type et un numéro de séquence. Sur un réseau local, la perte d’un paquet de déplacement passe inaperçue, tandis que des accusés de réception ajouteraient de la latence.
4. **Côté serveur.** L’agent Windows vérifie le code d’appairage, convertit les coordonnées normalisées en événements absolus `SendInput` et interpole les positions reçues à 250 Hz pour fluidifier le déplacement du curseur.

## Détails techniques

| Problème | Traitement |
| --- | --- |
| Clic à côté du curseur | La visée est figée à `ACTION_DOWN` avec la mesure enregistrée 30 ms plus tôt. Après le relâchement, le décalage s’estompe en environ 150 ms. |
| Sauts de la boussole (180°) | Les sauts isolés de lacet ou de tangage supérieurs à 35° sont rejetés. Trois sauts consécutifs sont acceptés pour permettre un vrai changement de direction. |
| Téléphone dirigé vers le sol | Le curseur reste immobile lorsque l’appareil est presque horizontal, évitant un déplacement brusque vers un coin. |
| Curseur saccadé sur un téléphone à 60 Hz | Le serveur rééchantillonne les positions à 250 Hz par interpolation continue. |
| Batterie avec écran toujours allumé | Le dessin ne s’exécute que pendant une animation. Au repos, l’écran n’est pas redessiné. |
| Animation sans bibliothèque d’interface | Un système commun de ressorts et d’interpolations anime les boutons, l’apparition du tiroir et le témoin d’état. Tout est dessiné dans un seul `View.onDraw` sur `Canvas`. |
| Compilation sans Gradle ni Android Studio | `build-apk.ps1` exécute `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` et produit un APK signé en une commande. |

## Protocole (UDP 48765)

En-tête : `0x57` · type · séquence (petit-boutiste).

| Type | Sens | Contenu |
| ---: | --- | --- |
| 1 | téléphone → PC | déplacement relatif (dx, dy) |
| 2 | téléphone → PC | position absolue (x, y normalisés sur 65535) |
| 3 | téléphone → PC | clic (bouton, nombre) |
| 4 | téléphone → PC | molette |
| 5 | téléphone → PC | touche (code virtuel) |
| 7 / 11 | téléphone ↔ PC | demande / résultat d’appairage |
| 9 / 10 | téléphone → PC → téléphone | découverte / annonce (nom d’hôte, dimensions de l’écran) |
| 12 | téléphone → PC | bouton enfoncé / relâché (glisser par appui prolongé) |

## Organisation du dépôt

```
ViseurServeur.py                 agent Windows : serveur UDP + ctypes SendInput
Viseur.bat                       lanceur par double-clic
code.txt                         code d’appairage (régénéré si supprimé)
android/src/fr/lengyuan/Viseur/
    MainActivity.java            connexion, mise à jour, cycle de vie de l’activité
    VueViseur.java               interface : dessin, gestes, calibration, animations
    Air.java                     capteur d’orientation → lacet / tangage
    Reseau.java                  transport UDP, file d’envoi, découverte
    MiseAJour.java               vérification des versions GitHub + installation APK
android/build-apk.ps1            compilation et signature sans Gradle
android/dist/Viseur.apk          version installable
```

`VueViseur.java` tient volontairement dans une seule classe. L’interface est dessinée une fois par image avec `Canvas`. Les zones tactiles sont des `RectF` remplis pendant le même passage. Aucun fichier de mise en page XML, fragment ou dépendance supplémentaire n’est nécessaire.

## Compilation

Prérequis : JDK 21 et Android SDK Build Tools 36 (`aapt2`, `d8`, `zipalign`, `apksigner`).

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\build-apk.ps1
# → dist\Viseur.apk, signé
```

## Utilisation

1. Sur le PC, lancez `Viseur.bat`. Il affiche l’adresse de la machine et un code d’appairage à 4 chiffres.
2. Sur le téléphone, installez `Viseur.apk` et connectez-le au même réseau Wi-Fi.
3. Touchez l’indicateur d’état, choisissez le PC et saisissez le code.
4. Calibrez le pointage une fois en visant les 5 points, puis utilisez le téléphone comme pointeur.

## Évolutions prévues

- Calibration multipoint pour réduire les erreurs résiduelles près des bords de l’écran.
- Transport USB ou Bluetooth en option pour les salles sans Wi-Fi.
- Interface localisée en français et en anglais, actuellement disponible en chinois.

## Pourquoi « Viseur » ?

Le nom évoque le dispositif qui sert à prendre la visée. Le principe du projet est simple : on pointe et le curseur se place au même endroit, sans déplacement relatif. Le code et les commentaires sont également en français.

## Licence

Projet personnel, sans garantie. Le code est publié à titre de référence et pour permettre la réutilisation des techniques.
