# Viseur

**Turn an Android phone into an absolute laser pointer for Windows.**
Point the phone at the screen — the cursor lands exactly where you point. No relative
motion, no drift, no "lift and re-centre".

<p align="center">
  <img src="android/v200.png" width="240" alt="Viseur main screen">
  <img src="android/capture-menu.png" width="240" alt="Quick keys drawer">
</p>

![version](https://img.shields.io/badge/version-2.0.0-4B84F7)
![platform](https://img.shields.io/badge/Android-7.0%2B%20%C2%B7%20Windows%2010%2F11-3DD68C)
![size](https://img.shields.io/badge/APK-577%20KB-8A93A0)

---

## Why it exists

Every "phone as a mouse" app I tried maps gyroscope rotation to **relative** cursor
movement: rotate 10°, the cursor travels N pixels. Small errors accumulate, so you end up
lifting the phone and re-centring it every few minutes — unusable for presentations or
for a couch keyboard-and-mouse setup.

Viseur inverts the model. A five-point calibration measures the real angular field of
view, and every frame the phone's orientation is projected straight onto screen
coordinates. **Point at a corner, the cursor is at that corner** — an absolute mapping that
never accumulates error.

## Features

- **Absolute pointing** — gnomonic (tangent) projection of yaw/pitch, with the four edges
  calibrated separately, so a phone held at an angle stays accurate.
- **Two pointing axes** — top edge of the phone (default) or the back of the device.
- **Click does not move the cursor** — the aim freezes on finger-down, using the sensor
  pose from 30 ms *before* the touch impact, then resumes and re-absorbs the offset.
- **Press-and-hold = drag**, like a laptop trackpad; two fingers = right click; two-finger
  swipe = scroll wheel.
- **Touchpad fallback** for phones without a gyroscope.
- **Presentation and media keys** — F5, ←/→, Esc, B, volume, mute, play, next, Win+D.
- **Self-updating** — the app queries the latest GitHub release, downloads the APK and
  hands it to the system installer. Pairing code and calibration survive the update.
- **One file per concern, zero third-party libraries** — 577 KB APK.

## How it works

```
        phone (yaw, pitch)                      PC
 ┌───────────────────────────┐        ┌───────────────────────────┐
 │ accelerometer + magnetometer │  UDP 48765  │  SendInput (absolute)  │
 │  → 5-point calibration     │ ───────────► │  250 Hz cursor bridge  │
 │  → tangent projection      │              │  pairing + discovery   │
 │  → screen 0…1 coordinates  │ ◄─────────── │                        │
 └───────────────────────────┘   announce   └───────────────────────────┘
```

1. **Calibration.** The user aims the phone's top edge at the centre of the screen, then at
   each of the four edges. Each sample is the average of the last 15 sensor readings, because
   the finger touching the screen moves the device by one or two degrees.
2. **Projection.** A raw angle is converted to `tan(angle) / tan(calibrated edge)`, clamped to
   ±1.6 and mapped to `0…1`. Tan keeps the geometry honest: the cursor corresponds to the
   ray that would actually hit the screen, not to a linear angle.
3. **Transport.** Commands are 4-byte-header UDP datagrams with a magic byte, a type and a
   sequence number. UDP because a lost mouse-move packet is invisible on a LAN, and waiting
   for acknowledgements would add latency to every pixel.
4. **Server side.** The Windows agent validates the pairing code, converts normalised
   coordinates into absolute `SendInput` events, and interpolates the incoming positions to a
   steady 250 Hz so the cursor glides instead of jumping from packet to packet.

## Engineering notes

| Problem | What the code does |
| --- | --- |
| Click lands next to the pointer | Aim is frozen on `ACTION_DOWN`, using the pose buffered 30 ms earlier; after release the residual offset is faded out over ~150 ms instead of snapping. |
| Compass glitches (180° jumps) | Isolated yaw/pitch jumps &gt; 35° are rejected; three in a row are accepted, because then the user really did turn around. |
| Phone pointing at the floor | Cursor is held instead of flying into a corner when the device is close to horizontal. |
| Staircase cursor on a 60 Hz phone | The server resamples positions to 250 Hz with a running bridge. |
| Battery on a phone screen that is always on | Drawing only runs while something is animating; the idle screen does not repaint. |
| Motion design without a UI toolkit | A shared spring/tween layer drives button press rebound, staggered drawer reveals and a state-pill shimmer; all rendering is one `View.onDraw` on `Canvas`. |
| No Gradle, no Android Studio | `build-apk.ps1` drives `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` and produces a signed APK in one command. |

## Protocol (UDP 48765)

Header: `0x57` · type · sequence (little endian).

| Type | Direction | Payload |
| ---: | --- | --- |
| 1 | phone → PC | relative move (dx, dy) |
| 2 | phone → PC | absolute position (x, y normalised to 65535) |
| 3 | phone → PC | click (button, count) |
| 4 | phone → PC | wheel |
| 5 | phone → PC | key (virtual key code) |
| 7 / 11 | phone ↔ PC | pairing request / result |
| 9 / 10 | phone → PC → phone | discovery / announcement (hostname, screen size) |
| 12 | phone → PC | button down / up (press-and-hold drag) |

## Repository layout

```
ViseurServeur.py              Windows agent: UDP server + ctypes SendInput
Viseur.bat                    double-click launcher
code.txt                        pairing code (regenerated if deleted)
android/src/fr/lengyuan/Viseur/
    MainActivity.java           connection dialog, update prompt, activity lifecycle
    VueViseur.java            the whole UI: rendering, gestures, calibration, motion
    Air.java                    orientation sensor → yaw / pitch
    Reseau.java                 UDP transport, send queue, discovery
    MiseAJour.java              GitHub release check + APK installation
android/build-apk.ps1           build and sign without Gradle
android/dist/Viseur.apk       installable build
```

`VueViseur.java` is deliberately one class: the interface is drawn once per frame with
`Canvas`, hit-testing is done on `RectF` zones filled during the same pass, and there is no
layout XML, no fragment, no dependency.

## Build

Requirements: JDK 21 and Android SDK build-tools 36 (`aapt2`, `d8`, `zipalign`, `apksigner`).

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\build-apk.ps1
# → dist\Viseur.apk, signed
```

## Run

1. On the PC: `Viseur.bat` — it prints the machine address and a 4-digit pairing code.
2. On the phone: install `Viseur.apk`, join the same Wi-Fi.
3. Tap the status pill, pick the PC, enter the code.
4. Calibrate once (5 points), then just point.

## Roadmap

- Multi-point calibration to flatten residual error at the screen edges.
- Optional USB / Bluetooth transport for Wi-Fi-less rooms.
- Localised interface (the UI ships in Chinese today; French and English next).

## Why "Viseur"?

*Viseur* is French for a sight — the reticle you look through to take aim, and by extension
the act of aiming itself. That is the whole product: no drag, no relative movement, you aim
and the cursor is there. The code and comments are in French as well, so the name, the
source and the person who wrote it are all pointing the same way.

## Licence

Personal project, no warranty. Code is published for reference and reuse of the techniques.
