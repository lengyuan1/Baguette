# -*- coding: utf-8 -*-
"""Baguette — serveur PC.

Transforme un telephone Android en souris / telecommande pour ce PC.
Aucune dependance : socket UDP + user32.SendInput via ctypes.

Usage :
    python BaguetteServeur.py            (port 48765 par defaut)
    python BaguetteServeur.py --port 50000

Ce que le telephone peut faire :
    - deplacer le curseur (relatif, ou absolu "je vise cet endroit de l'ecran")
    - clic gauche / droit / milieu, double clic
    - molette verticale et horizontale
    - touches : diaporama, fleches, Echap, volume, media, Win+D
"""

import argparse
import ctypes
import ctypes.wintypes as wt
import os
import random
import socket
import struct
import sys
import threading
import time

# ------------------------------------------------------------------ paquets
MAGIC = 0x57
TRACE = bool(os.environ.get("BAGUETTE_TRACE"))
T_MOVE_REL = 1
T_MOVE_ABS = 2
T_CLICK = 3
T_SCROLL = 4
T_BOUTON = 12
T_KEY = 5
T_BYE = 6
T_PAIR = 7
T_PING = 8
T_DISCOVER = 9
T_ANNOUNCE = 10
T_PAIRED = 11

# ------------------------------------------------------------------ SendInput
user32 = ctypes.WinDLL("user32", use_last_error=True)

INPUT_MOUSE = 0
INPUT_KEYBOARD = 1

MOUSEEVENTF_MOVE = 0x0001
MOUSEEVENTF_LEFTDOWN = 0x0002
MOUSEEVENTF_LEFTUP = 0x0004
MOUSEEVENTF_RIGHTDOWN = 0x0008
MOUSEEVENTF_RIGHTUP = 0x0010
MOUSEEVENTF_MIDDLEDOWN = 0x0020
MOUSEEVENTF_MIDDLEUP = 0x0040
MOUSEEVENTF_WHEEL = 0x0800
MOUSEEVENTF_HWHEEL = 0x1000
MOUSEEVENTF_ABSOLUTE = 0x8000
MOUSEEVENTF_VIRTUALDESK = 0x4000

BOUTONS = {1: (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP),
           2: (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP),
           3: (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP)}

KEYEVENTF_KEYUP = 0x0002
KEYEVENTF_EXTENDEDKEY = 0x0001


class MOUSEINPUT(ctypes.Structure):
    _fields_ = [("dx", wt.LONG), ("dy", wt.LONG), ("mouseData", wt.DWORD),
                ("dwFlags", wt.DWORD), ("time", wt.DWORD),
                ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong))]


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [("wVk", wt.WORD), ("wScan", wt.WORD), ("dwFlags", wt.DWORD),
                ("time", wt.DWORD), ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong))]


class HARDWAREINPUT(ctypes.Structure):
    _fields_ = [("uMsg", wt.DWORD), ("wParamL", wt.WORD), ("wParamH", wt.WORD)]


class _INPUTunion(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT), ("hi", HARDWAREINPUT)]


class INPUT(ctypes.Structure):
    _fields_ = [("type", wt.DWORD), ("union", _INPUTunion)]


def _mouse(dx=0, dy=0, data=0, flags=0):
    inp = INPUT(type=INPUT_MOUSE)
    inp.union.mi = MOUSEINPUT(dx, dy, data, flags, 0, None)
    user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))


def _key(vk, up=False):
    inp = INPUT(type=INPUT_KEYBOARD)
    flags = KEYEVENTF_KEYUP if up else 0
    if vk in (0x25, 0x26, 0x27, 0x28, 0x21, 0x22, 0x24, 0x23):
        flags |= KEYEVENTF_EXTENDEDKEY
    inp.union.ki = KEYBDINPUT(vk, 0, flags, 0, None)
    user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))


def tap(vk):
    _key(vk, False)
    time.sleep(0.02)
    _key(vk, True)


def type_combo(*vks):
    for vk in vks:
        _key(vk, False)
        time.sleep(0.01)
    for vk in reversed(vks):
        _key(vk, True)
        time.sleep(0.01)


class POINT(ctypes.Structure):
    _fields_ = [("x", wt.LONG), ("y", wt.LONG)]


def ecran():
    """Zone couverte par le bureau virtuel (multi-ecrans)."""
    left = user32.GetSystemMetrics(76)    # SM_XVIRTUALSCREEN
    top = user32.GetSystemMetrics(77)     # SM_YVIRTUALSCREEN
    largeur = user32.GetSystemMetrics(78)  # SM_CXVIRTUALSCREEN
    hauteur = user32.GetSystemMetrics(79)  # SM_CYVIRTUALSCREEN
    if largeur <= 0 or hauteur <= 0:
        largeur = user32.GetSystemMetrics(0)
        hauteur = user32.GetSystemMetrics(1)
        left = top = 0
    return left, top, largeur, hauteur


def position():
    p = POINT()
    user32.GetCursorPos(ctypes.byref(p))
    return p.x, p.y


def placer(x, y):
    """Positionnement absolu dans le bureau virtuel, sans acceleration."""
    left, top, largeur, hauteur = ecran()
    nx = int(round((x - left) * 65535.0 / max(1, largeur - 1)))
    ny = int(round((y - top) * 65535.0 / max(1, hauteur - 1)))
    nx = max(0, min(65535, nx))
    ny = max(0, min(65535, ny))
    _mouse(nx, ny, 0, MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK)


def deplacer(dx, dy):
    x, y = position()
    left, top, largeur, hauteur = ecran()
    placer(max(left, min(left + largeur - 1, x + dx)),
           max(top, min(top + hauteur - 1, y + dy)))


def clic(bouton=1, fois=1):
    bas, haut = BOUTONS.get(bouton, (0, 0))
    if not bas:
        return
    for i in range(max(1, min(3, fois))):
        _mouse(0, 0, 0, bas)
        time.sleep(0.012)
        _mouse(0, 0, 0, haut)
        if i + 1 < fois:
            time.sleep(0.03)


def molette(dy, dx=0):
    if dy:
        _mouse(0, 0, int(dy), MOUSEEVENTF_WHEEL)
    if dx:
        _mouse(0, 0, int(dx), MOUSEEVENTF_HWHEEL)


# ------------------------------------------------------------------ serveur
class Serveur:

    def __init__(self, port):
        self.port = port
        self.code = self.code_stable()
        self.autorise = None          # ip du telephone apparie
        self.derniere = 0.0
        self.verrou = threading.Lock()
        # Cible envoyee par le telephone. Le telephone n'emet qu'a 50-100 Hz et le Wi-Fi
        # livre par paquets irreguliers : si on posait le curseur directement a chaque
        # paquet, la souris avancerait par bonds. On garde donc la cible et un fil de
        # poursuite la rejoint a 250 Hz (voir _poursuivre).
        self.cible = None
        self.enfonce = None           # bouton garde enfonce par le telephone
        self.dernier_paquet = time.time()
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        self.sock.bind(("", port))
        self.sock.settimeout(1.0)

    # Le code est garde d'un lancement a l'autre : le telephone n'a donc a le saisir
    # qu'une seule fois. Pour en changer, lancer avec --nouveau-code.
    def code_stable(self):
        dossier = os.path.dirname(os.path.abspath(__file__))
        fichier = os.path.join(dossier, "code.txt")
        if "--nouveau-code" in sys.argv and os.path.exists(fichier):
            try:
                os.remove(fichier)
            except OSError:
                pass
        if os.path.exists(fichier):
            try:
                with open(fichier, "r", encoding="utf-8") as flux:
                    code = flux.read().strip()
                if len(code) == 4 and code.isdigit():
                    return code
            except OSError:
                pass
        code = "%04d" % random.randint(1000, 9999)
        try:
            with open(fichier, "w", encoding="utf-8") as flux:
                flux.write(code)
        except OSError:
            pass
        return code

    # -------------------------------------------------- affichage
    def accueil(self):
        adresses = []
        try:
            for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
                ip = info[4][0]
                if not ip.startswith("127.") and ip not in adresses:
                    adresses.append(ip)
        except OSError:
            pass
        if not adresses:
            probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            try:
                probe.connect(("8.8.8.8", 80))
                adresses.append(probe.getsockname()[0])
            except OSError:
                adresses.append("127.0.0.1")
            finally:
                probe.close()
        print("")
        print("  Baguette — serveur pret")
        print("  ----------------------------------------")
        print("  Port          : %d" % self.port)
        for ip in adresses:
            print("  Adresse       : %s" % ip)
        print("  Code d'appariement : %s" % self.code)
        print("  ----------------------------------------")
        print("  Sur le telephone : ouvrir Baguette, choisir ce PC,")
        print("  saisir le code ci-dessus. Ctrl+C pour arreter.")
        print("")

    # Le telephone peut disparaitre (Wi-Fi, batterie) pendant un glisser : sans ce
    # garde-fou, le bouton gauche resterait enfonce et le bureau deviendrait fou.
    def _surveiller_bouton(self):
        while True:
            time.sleep(0.25)
            with self.verrou:
                enfonce = self.enfonce
                vieux = time.time() - self.dernier_paquet
            if enfonce is not None and vieux > 3.0:
                bas, haut = BOUTONS.get(enfonce, (0, 0))
                if haut:
                    _mouse(0, 0, 0, haut)
                with self.verrou:
                    self.enfonce = None
                print("  bouton relache d'office (telephone muet)")

    # -------------------------------------------------- boucle
    def _poursuivre(self):
        """Fil de lissage : rejoint la cible en ~4 tranches de 4 ms (16 ms au total).

        Le telephone envoie sa visee vers 50-100 Hz, avec la gigue du Wi-Fi. Poser le
        curseur d'un coup a chaque paquet donne une souris qui avance par a-coups. Ici le
        curseur avance de 63 % du reste toutes les 4 ms : le mouvement est continu, et la
        cible est atteinte en 16 ms, donc l'allonge ressentie reste nulle.
        """
        while True:
            cible = self.cible
            if cible is None:
                time.sleep(0.004)
                continue
            x, y = position()
            dx = cible[0] - x
            dy = cible[1] - y
            if abs(dx) <= 1 and abs(dy) <= 1:
                # Arrive : on lache, sinon le fil ramenerait le curseur si l'utilisateur
                # prend la vraie souris.
                with self.verrou:
                    self.cible = None
                continue
            pas = 0.63
            nx = x + dx * pas
            ny = y + dy * pas
            if abs(dx) < 3:
                nx = cible[0]
            if abs(dy) < 3:
                ny = cible[1]
            placer(int(round(nx)), int(round(ny)))
            if TRACE:
                print("  trace cible=%s pos=(%d,%d) -> (%d,%d)" % (cible, x, y, round(nx), round(ny)))
            time.sleep(0.004)

    def servir(self):
        fil = threading.Thread(target=self._poursuivre)
        fil.daemon = True
        fil.start()
        garde = threading.Thread(target=self._surveiller_bouton)
        garde.daemon = True
        garde.start()
        while True:
            try:
                data, addr = self.sock.recvfrom(256)
            except socket.timeout:
                continue
            except OSError:
                break
            if len(data) < 3 or data[0] != MAGIC:
                continue
            self.traiter(data, addr)

    def traiter(self, data, addr):
        ip = addr[0]
        kind = data[1]
        charge = data[3:]
        self.dernier_paquet = time.time()
        if TRACE and kind in (T_CLICK, T_SCROLL, T_BOUTON):
            print("  <- type %d : %s" % (kind, charge[:4].hex()))

        if kind == T_DISCOVER:
            nom = socket.gethostname()
            largeur, hauteur = ecran()[2:]
            charge = (nom.encode("utf-8", "replace")[:32] + b"\x00"
                      + struct.pack("<HH", largeur, hauteur))
            self.sock.sendto(struct.pack("<BBB", MAGIC, T_ANNOUNCE, 0) + charge, addr)
            print("  decouverte : %s" % ip)
            return

        if kind == T_PAIR:
            code = charge[:4].decode("ascii", "replace")
            if code == self.code:
                with self.verrou:
                    self.autorise = ip
                self.sock.sendto(struct.pack("<BBBBHH", MAGIC, T_PAIRED, 0, 1,
                                             *ecran()[2:]), addr)
                print("  apparie avec %s" % ip)
            else:
                self.sock.sendto(struct.pack("<BBBBHH", MAGIC, T_PAIRED, 0, 0, 0, 0), addr)
                print("  code refuse pour %s" % ip)
            return

        if kind == T_PING:
            self.sock.sendto(struct.pack("<BBB", MAGIC, T_PING, 0), addr)
            return

        with self.verrou:
            autorise = self.autorise is not None and ip == self.autorise
        if not autorise:
            return

        try:
            if kind == T_MOVE_REL and len(charge) >= 4:
                dx, dy = struct.unpack("<hh", charge[:4])
                with self.verrou:
                    self.cible = None      # mode relatif : pas de cible a poursuivre
                deplacer(int(dx), int(dy))
            elif kind == T_MOVE_ABS and len(charge) >= 4:
                nx, ny = struct.unpack("<HH", charge[:4])
                left, top, largeur, hauteur = ecran()
                with self.verrou:
                    self.cible = (left + int(nx / 65535.0 * (largeur - 1)),
                                  top + int(ny / 65535.0 * (hauteur - 1)))
            elif kind == T_CLICK and len(charge) >= 2:
                # Le clic doit tomber la ou le telephone visait : on rejoint la cible
                # d'abord, sinon on cliquerait pendant que le curseur rattrape son retard.
                with self.verrou:
                    cible = self.cible
                    self.cible = None
                if cible is not None:
                    placer(cible[0], cible[1])
                clic(charge[0], charge[1])
            elif kind == T_BOUTON and len(charge) >= 2:
                # Bouton garde enfonce (glisser un fichier, deplacer une fenetre).
                bouton, enfonce = charge[0], charge[1]
                bas, haut = BOUTONS.get(bouton, (0, 0))
                if not bas:
                    pass
                elif enfonce:
                    with self.verrou:
                        cible = self.cible
                        self.cible = None
                    if cible is not None:
                        placer(cible[0], cible[1])
                    _mouse(0, 0, 0, bas)
                    with self.verrou:
                        self.enfonce = bouton
                else:
                    with self.verrou:
                        cible = self.cible
                        self.cible = None
                        self.enfonce = None
                    if cible is not None:
                        placer(cible[0], cible[1])
                    _mouse(0, 0, 0, haut)
            elif kind == T_SCROLL and len(charge) >= 4:
                dy, dx = struct.unpack("<hh", charge[:4])
                molette(dy, dx)
            elif kind == T_KEY and len(charge) >= 2:
                vk = struct.unpack("<H", charge[:2])[0]
                if vk == 0xFFFF:
                    type_combo(0x5B, 0x44)   # Win+D : bureau
                else:
                    tap(vk)
            elif kind == T_BYE:
                with self.verrou:
                    self.autorise = None
                    enfonce = self.enfonce
                    self.enfonce = None
                if enfonce is not None:
                    bas, haut = BOUTONS.get(enfonce, (0, 0))
                    if haut:
                        _mouse(0, 0, 0, haut)
                print("  deconnecte (%s)" % ip)
        except Exception as err:                      # noqa: BLE001
            print("  erreur paquet %d : %s" % (kind, err))


def main():
    parseur = argparse.ArgumentParser(description="Baguette — serveur PC")
    parseur.add_argument("--port", type=int, default=48765)
    args = parseur.parse_args()
    if sys.platform != "win32":
        print("Ce serveur utilise user32.SendInput : Windows uniquement.")
        return
    serveur = Serveur(args.port)
    serveur.accueil()
    try:
        serveur.servir()
    except KeyboardInterrupt:
        print("\n  arret.")


if __name__ == "__main__":
    main()
