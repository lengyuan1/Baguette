"""Verifie que le curseur ne bouge pas pendant l'appui, et repart vite apres.

Usage : runtime\\python\\python.exe outils\\test_degela.py
Le serveur Baguette doit tourner, et l'application doit etre calibree sur l'emulateur.
"""
import ctypes
import ctypes.wintypes as wt
import pathlib
import subprocess
import time

ADB = r"C:\AndroidSdk\platform-tools\adb.exe"
BASE = pathlib.Path(__file__).resolve().parent
user32 = ctypes.windll.user32


class POINT(ctypes.Structure):
    _fields_ = [("x", wt.LONG), ("y", wt.LONG)]


def position():
    p = POINT()
    user32.GetCursorPos(ctypes.byref(p))
    return p.x, p.y


def adb(*args):
    subprocess.run([ADB] + list(args), check=False,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def accel(v):
    adb("emu", "sensor", "set", "acceleration", v)


# 1) on place le telephone sur une pose connue, on laisse le curseur se poser
accel("0:0:9.81")
time.sleep(0.6)
depart = position()
print("curseur au repos :", depart)

# 2) appui long de 1,2 s ; a mi-appui on change l'orientation (comme la secousse du doigt)
debut = time.perf_counter()
proc = subprocess.Popen([ADB, "shell", "input", "swipe", "540", "1500", "540", "1500", "1200"],
                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(0.45)
accel("-9.81:0:0")
instant_choc = time.perf_counter()

pose_pendant = [position()]
while time.perf_counter() - instant_choc < 0.45:      # toujours doigt pose
    pose_pendant.append(position())
    time.sleep(0.004)
proc.wait()
fin_appui = time.perf_counter()
print("appui relache a %.0f ms" % ((fin_appui - debut) * 1000))
print("positions pendant l'appui (uniques) : %s" % sorted(set(pose_pendant)))

# 3) apres relachement, on attend le premier mouvement
premier = None
while time.perf_counter() - fin_appui < 1.2:
    p = position()
    if p != pose_pendant[-1]:
        premier = (time.perf_counter() - fin_appui) * 1000
        print("reprise apres %.0f ms, position %s" % (premier, p))
        break
    time.sleep(0.003)

bouge_pendant = len(set(pose_pendant)) > 1
print("---")
print("curseur immobile pendant l'appui : %s" % ("OUI" if not bouge_pendant else "NON"))
print("reprise : %s" % ("%.0f ms" % premier if premier is not None else "aucune"))
