"""Mesure le lissage du serveur : envoie une cible loin, echantillonne le curseur reel.

Usage : runtime\\python\\python.exe outils\\test_lissage.py
Le serveur Baguette doit tourner (code lu dans code.txt).
"""
import ctypes
import ctypes.wintypes as wt
import pathlib
import socket
import struct
import sys
import threading
import time

BASE = pathlib.Path(__file__).resolve().parent.parent
PORT = 48765
MAGIC = 0x57
T_MOVE_ABS = 2
T_PAIR = 7
T_PAIRED = 11
T_BYE = 6

user32 = ctypes.windll.user32


class POINT(ctypes.Structure):
    _fields_ = [("x", wt.LONG), ("y", wt.LONG)]


def position():
    p = POINT()
    user32.GetCursorPos(ctypes.byref(p))
    return p.x, p.y


def ecran():
    return (user32.GetSystemMetrics(78), user32.GetSystemMetrics(79))


code = (BASE / "code.txt").read_text().strip()[:4].encode()
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
s.bind(("", 0))
s.settimeout(2.0)
s.sendto(struct.pack("<BBB", MAGIC, T_PAIR, 0) + code, ("127.0.0.1", PORT))
data, _ = s.recvfrom(64)
if len(data) < 4 or data[1] != T_PAIRED or data[3] != 1:
    print("appariement refuse :", data.hex())
    sys.exit(1)
print("apparie, code", code.decode())

L, H = ecran()
print("ecran", L, "x", H)

# Un premier saut vers la gauche, puis un saut vers la droite : on mesure la trainee.
def envoyer(x, y):
    nx = max(0, min(65535, int(round(x * 65535.0 / max(1, L - 1)))))
    ny = max(0, min(65535, int(round(y * 65535.0 / max(1, H - 1)))))
    # En-tete de 3 octets (magic, type, sequence) puis la charge utile.
    s.sendto(struct.pack("<BBBB", MAGIC, T_MOVE_ABS, 0, 0)[:3]
             + struct.pack("<HH", nx, ny), ("127.0.0.1", PORT))


def mesurer(cible):
    """Envoie la cible et echantillonne le curseur toutes les 2 ms pendant 80 ms."""
    avant = position()
    envoyer(*cible)
    echantillons = []
    debut = time.perf_counter()
    while time.perf_counter() - debut < 0.080:
        echantillons.append((round((time.perf_counter() - debut) * 1000, 1), position()))
        time.sleep(0.002)
    return avant, echantillons


for cible in [(int(L * 0.15), int(H * 0.2)), (int(L * 0.85), int(H * 0.8))]:
    avant, ech = mesurer(cible)
    vus = []
    for t, p in ech:
        if not vus or p != vus[-1]:
            vus.append(p)
    distances = [abs(p[0] - cible[0]) + abs(p[1] - cible[1]) for _, p in ech]
    arrive = next((t for (t, p) in ech if abs(p[0] - cible[0]) <= 1 and abs(p[1] - cible[1]) <= 1), None)
    fin = ech[-1][1]
    print("---")
    print("depart %s -> cible %s" % (avant, cible))
    print("positions distinctes vues : %d" % len(vus))
    print("premieres etapes : %s" % (vus[:6],))
    print("dernieres etapes : %s" % (vus[-3:],))
    print("distance finale : %d px" % (abs(fin[0] - cible[0]) + abs(fin[1] - cible[1])))
    print("atteinte a %.0f ms" % (arrive if arrive is not None else -1))

s.sendto(struct.pack("<BBB", MAGIC, T_BYE, 0), ("127.0.0.1", PORT))
print("fin")
