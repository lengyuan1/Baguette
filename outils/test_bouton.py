"""Verifie qu'un appui maintenu enfonce vraiment le bouton gauche de Windows
pendant que le curseur bouge (c'est ce qui permet de glisser une fenetre)."""
import ctypes
import time

u = ctypes.windll.user32


class POINT(ctypes.Structure):
    _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]


debut = time.time()
dernier = None
while time.time() - debut < 5.0:
    p = POINT()
    u.GetCursorPos(ctypes.byref(p))
    gauche = bool(u.GetAsyncKeyState(0x01) & 0x8000)
    etat = (gauche, p.x, p.y)
    if etat != dernier:
        print(f"{time.time() - debut:5.2f}s  bouton_gauche={'ENFONCE' if gauche else 'libre  '}  ({p.x},{p.y})", flush=True)
        dernier = etat
    time.sleep(0.015)
