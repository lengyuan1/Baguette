"""Serveur de test : accepte n'importe quel code et journalise chaque paquet recu.

Sert uniquement a verifier que l'application Android envoie bien les bonnes commandes.
"""
import socket
import struct
import sys
import time

PORT = 48765
MAGIC = 0x57
NOMS = {
    1: "MOVE_REL", 2: "MOVE_ABS", 3: "CLICK", 4: "SCROLL", 5: "KEY",
    6: "BYE", 7: "PAIR", 8: "PING", 9: "DISCOVER", 10: "ANNOUNCE", 11: "PAIRED",
}

sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
sock.bind(("0.0.0.0", PORT))
print("test pret sur", PORT, flush=True)

fin = time.time() + 120
while time.time() < fin:
    sock.settimeout(1.0)
    try:
        data, addr = sock.recvfrom(2048)
    except socket.timeout:
        continue
    if len(data) < 3 or data[0] != MAGIC:
        print("inconnu", data[:8].hex(), "de", addr[0], flush=True)
        continue
    type_p = data[1]
    charge = data[3:]
    detail = ""
    if type_p == 1 and len(charge) >= 4:
        dx, dy = struct.unpack("<hh", charge[:4])
        detail = f" dx={dx} dy={dy}"
    elif type_p == 2 and len(charge) >= 4:
        nx, ny = struct.unpack("<HH", charge[:4])
        detail = f" nx={nx} ny={ny}"
    elif type_p == 3:
        detail = f" bouton={charge[0]} fois={charge[1]}"
    elif type_p == 4 and len(charge) >= 4:
        dy, dx = struct.unpack("<hh", charge[:4])
        detail = f" dy={dy} dx={dx}"
    elif type_p == 5 and len(charge) >= 2:
        vk = struct.unpack("<H", charge[:2])[0]
        detail = f" vk=0x{vk:02X}"
    elif type_p == 7:
        detail = " code=" + charge[:4].decode("ascii", "replace")
    print(f"{NOMS.get(type_p, type_p)}{detail} de {addr[0]}", flush=True)
    if type_p in (7, 8):
        sock.sendto(bytes([MAGIC, 11, 0, 1]) + struct.pack("<HH", 1920, 1080), addr)
    elif type_p == 9:
        charge_r = "PC-TEST".encode() + b"\x00" + struct.pack("<HH", 1920, 1080)
        sock.sendto(bytes([MAGIC, 10, 0]) + charge_r, addr)
