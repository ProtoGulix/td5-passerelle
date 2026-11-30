# SPDX-License-Identifier: GPL-3.0-or-later
"""Calculateur Td5 simulé, pour essayer les outils et les tester sans véhicule.

Il imite un port série pyserial relié à la K-line : chaque octet écrit revient
en écho, suivi de la réponse du calculateur. **Les valeurs renvoyées sont
inventées** et ne décrivent pas un véritable calculateur. Le simulateur
accepte n'importe quelle clé : il ne contient aucun algorithme de clé.
"""

import math
import time

from .trames import avec_somme, longueur_totale

SEED_SIMULE = 0x1234


class PortSimule:
    def __init__(self, *, muet_pour=(), refuse=()):
        """``muet_pour`` : services (2e octet utile) auxquels il ne répond pas.
        ``refuse`` : services auxquels il répond par une réponse négative."""
        self._entree = bytearray()   # octets à lire par l'outil
        self._requete = bytearray()  # requête en cours de réception
        self._break_vu = False
        self._debut = time.monotonic()
        self.muet_pour = set(muet_pour)
        self.refuse = set(refuse)
        self.break_condition = False
        self.port = "simulateur"

    # --- interface pyserial -------------------------------------------------

    def __setattr__(self, nom, valeur):
        if nom == "break_condition" and valeur:
            self._break_vu = True
        object.__setattr__(self, nom, valeur)

    def reset_input_buffer(self):
        self._entree.clear()

    def write(self, octets):
        self._entree += octets  # écho de la K-line
        self._requete += octets
        while self._requete:
            total = longueur_totale(self._requete[0])
            if len(self._requete) < total:
                break
            trame, self._requete = bytes(self._requete[:total]), self._requete[total:]
            self._repondre(trame)
        return len(octets)

    def read(self, n=1):
        lus, self._entree = bytes(self._entree[:n]), self._entree[n:]
        return lus

    def close(self):
        pass

    # --- calculateur ---------------------------------------------------------

    def _repondre(self, trame):
        if trame[0] & 0x80:
            sid, donnees = trame[3], trame[4:-1]
        else:
            sid, donnees = trame[1], trame[2:-1]
        if sid == 0x81 and not self._break_vu:
            return  # pas d'initialisation rapide : le calculateur reste muet
        if sid in self.muet_pour:
            return
        if sid in self.refuse:
            self._emettre(bytes([0x7F, sid, 0x22]))
            return
        utile = self._donnees(sid, bytes(donnees))
        if utile is None:
            self._emettre(bytes([0x7F, sid, 0x11]))  # service non pris en charge
        else:
            self._emettre(bytes([sid + 0x40]) + utile)

    def _emettre(self, utile):
        self._entree += avec_somme(bytes([len(utile)]) + utile)

    def _donnees(self, sid, donnees):
        t = time.monotonic() - self._debut
        if sid == 0x81:
            return bytes([0x57, 0x8F])
        if sid == 0x10:
            return b""
        if sid == 0x27 and donnees[:1] == b"\x01":
            return b"\x01" + SEED_SIMULE.to_bytes(2, "big")
        if sid == 0x27 and donnees[:1] == b"\x02":
            return b"\x02"
        if sid == 0x21 and donnees == b"\x09":
            tr_min = int(800 + 150 * math.sin(t / 3))
            return b"\x09" + tr_min.to_bytes(2, "big")
        if sid == 0x21 and donnees == b"\x10":
            mv = int(13900 + 100 * math.sin(t / 7))
            return b"\x10" + mv.to_bytes(2, "big") + mv.to_bytes(2, "big")
        if sid == 0x21 and donnees == b"\x1A":
            liquide = int((273.2 + min(85.0, 20 + t)) * 10)
            valeur = liquide.to_bytes(2, "big") + b"\x00\x00"
            return b"\x1A" + valeur * 4
        return None
