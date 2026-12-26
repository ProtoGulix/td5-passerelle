# SPDX-License-Identifier: GPL-3.0-or-later
"""Calculateur Td5 simulé, pour essayer les outils et les tester sans véhicule.

Il imite un port série pyserial relié à la K-line : chaque octet écrit revient
en écho, suivi de la réponse du calculateur. Il ne contient aucun algorithme
de clé. Deux profils :

* ``libre`` : valeurs inventées qui varient dans le temps, n'importe quelle
  clé est acceptée. Pour essayer l'outil sans générateur de clé.
* ``emulateur`` : réponses fixes, seed / clé, et expiration de session telles
  que documentées dans docs/protocole-td5.md, d'après TD5EcuEmulatorMM
  (BennehBoy, commit e79d8db), dont les réponses ont été relevées sur un
  calculateur de banc. Seule la clé correspondant au seed est acceptée.
"""

import math
import time

from .trames import avec_somme, longueur_totale

PROFILS = ("libre", "emulateur")

SEED_LIBRE = 0x1234

#: Défauts signalés par le profil libre (inventés) : 02-4 tension batterie et
#: 20-1 suralimentation insuffisante, tous deux mémorisés.
DEFAUTS_LIBRE = ((2, 4), (20, 1))

#: Couple seed / clé valide (TD5EcuEmulatorMM.ino, réponse à la demande de seed
#: et seule clé acceptée). Sert de vecteur de test au générateur de clé.
SEED_EMULATEUR = 0x45DA
CLE_EMULATEUR = 0xF88B

#: Réponses du profil emulateur, sans octet de longueur ni somme de contrôle,
#: indexées par la requête utile (service et paramètre).
REPONSES_EMULATEUR = {
    bytes.fromhex("81"): bytes.fromhex("C1 57 8F"),
    bytes.fromhex("10 A0"): bytes.fromhex("50"),
    bytes.fromhex("21 09"): bytes.fromhex("61 09 02 ED"),
    bytes.fromhex("21 10"): bytes.fromhex("61 10 36 69 36 99"),
    bytes.fromhex("21 1A"): bytes.fromhex("61 1A 0B CD 09 A9 0B B9 0A 0A 0B B9 0A 05 0B C9 09 C1"),
    bytes.fromhex("21 0D"): bytes.fromhex("61 0D 27"),
    bytes.fromhex("21 1C"): bytes.fromhex("61 1C 27 48 27 1C 02 61 07 E9"),
    bytes.fromhex("21 1D"): bytes.fromhex("61 1D FE 0C 75 30 11 3E 50 50 00 00 0F A0 00 00 15 7C 00 28"),
    bytes.fromhex("21 23"): bytes.fromhex("61 23 27 70 27 45"),
}

def memoire_simulee():
    """Mémoire ``0x110000`` à ``0x13FFFF`` du profil libre : contenu inventé, avec une
    partie carburant dont la somme de contrôle est juste."""
    memoire = bytearray((i * 7 + (i >> 8)) & 0xFF for i in range(0x2C000))
    carburant = bytearray(b"\xFF" * 0x4000)
    longueur = 0x3000
    carburant[:longueur] = bytes((i * 13) & 0xFF for i in range(longueur))
    carburant[0:2] = longueur.to_bytes(2, "big")
    carburant[2:14] = b"simulation\x00\x00"
    carburant[0x12:0x14] = b"\x5A\xA5"
    carburant[longueur - 2:longueur] = b"\xFF\xFF"
    mots = bytearray(carburant)
    mots[0x12:0x14] = b"\xFF\xFF"
    total = sum(int.from_bytes(mots[i:i + 2], "big") for i in range(0, len(mots), 2))
    carburant[longueur - 2:longueur] = ((0xA5A5 - total + 0xFFFF) & 0xFFFF).to_bytes(2, "big")
    return bytes(memoire + carburant)


def _mot(valeur, signe=False):
    return int(valeur).to_bytes(2, "big", signed=signe)


#: Réponses inventées du profil libre pour les autres lectures, en fonction du temps t.
#: Les positions suivent docs/donnees/mesures-td5.csv.
REPONSES_LIBRE = {
    bytes.fromhex("21 0D"): lambda t: b"\x61\x0D" + bytes([0]),
    bytes.fromhex("21 1B"): lambda t: b"\x61\x1B" + _mot(750) + _mot(4250) + _mot(0) + _mot(0) + _mot(5000),
    bytes.fromhex("21 37"): lambda t: b"\x61\x37" + _mot(3500),
    bytes.fromhex("21 38"): lambda t: b"\x61\x38" + _mot(1200 + 300 * math.sin(t / 3)),
    bytes.fromhex("21 45"): lambda t: b"\x61\x45" + _mot(0),
    bytes.fromhex("21 1C"): lambda t: b"\x61\x1C" + _mot(10200 + 300 * math.sin(t / 3)) + _mot(10120)
    + _mot(250 + 40 * math.sin(t / 3)) + _mot(0),
    bytes.fromhex("21 1D"): lambda t: b"\x61\x1D" + _mot(0, True) * 3 + _mot(820 + 60 * math.sin(t / 3), True)
    + _mot(0, True) * 5,
    bytes.fromhex("21 21"): lambda t: b"\x61\x21" + _mot(15 * math.sin(t / 2), True),
    bytes.fromhex("21 23"): lambda t: b"\x61\x23" + _mot(10120) + _mot(10120),
    bytes.fromhex("21 40"): lambda t: b"\x61\x40" + b"".join(_mot(v, True) for v in (-12, 8, 3, -5, 6)),
}

#: L'émulateur revient au repos après 5 s sans requête.
EXPIRATION_EMULATEUR = 5.0

# Codes de réponse négative ISO 14230
NON_PRIS_EN_CHARGE = 0x11
CLE_INVALIDE = 0x35


class PortSimule:
    def __init__(self, profil="libre", *, muet_pour=(), refuse=(), horloge=time.monotonic):
        """``muet_pour`` : services auxquels il ne répond pas.
        ``refuse`` : services auxquels il répond par une réponse négative.
        ``horloge`` : fonction renvoyant le temps en secondes (remplaçable en test)."""
        if profil not in PROFILS:
            raise ValueError(f"profil inconnu : {profil!r}")
        self.profil = profil
        self.muet_pour = set(muet_pour)
        self.refuse = set(refuse)
        self._horloge = horloge
        self._debut = horloge()
        self._entree = bytearray()   # octets à lire par l'outil
        self._requete = bytearray()  # requête en cours de réception
        self._break_vu = False
        self._en_session = False
        self._derniere_requete = None
        self.memoire = memoire_simulee() if profil == "libre" else None
        self.break_condition = False
        self.port = f"simulateur ({profil})"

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
            self._recevoir(trame)
        return len(octets)

    def read(self, n=1):
        lus, self._entree = bytes(self._entree[:n]), self._entree[n:]
        return lus

    def close(self):
        pass

    # --- calculateur ---------------------------------------------------------

    def _recevoir(self, trame):
        maintenant = self._horloge()
        if (self.profil == "emulateur" and self._en_session
                and maintenant - self._derniere_requete > EXPIRATION_EMULATEUR):
            self._en_session = False
            self._break_vu = False
        self._derniere_requete = maintenant

        utile = trame[3:-1] if trame[0] & 0x80 else trame[1:-1]
        sid = utile[0]
        if sid == 0x81:
            if not self._break_vu:
                return  # pas d'initialisation rapide : le calculateur reste muet
            self._en_session = True
        elif not self._en_session:
            return
        if sid in self.muet_pour:
            return
        if sid in self.refuse:
            self._negative(sid, 0x22)
            return
        reponse = self._reponse(bytes(utile))
        if reponse is None:
            self._negative(sid, NON_PRIS_EN_CHARGE)
        elif isinstance(reponse, int):
            self._negative(sid, reponse)
        else:
            self._emettre(reponse)

    def _negative(self, sid, code):
        self._emettre(bytes([0x7F, sid, code]))

    def _emettre(self, utile):
        entete = [0, len(utile)] if len(utile) > 63 else [len(utile)]
        self._entree += avec_somme(bytes(entete) + utile)

    def _reponse(self, utile):
        """Renvoie la réponse utile, un code de réponse négative, ou None."""
        if utile[:2] == b"\x27\x01":
            seed = SEED_EMULATEUR if self.profil == "emulateur" else SEED_LIBRE
            return b"\x67\x01" + seed.to_bytes(2, "big")
        if utile[:2] == b"\x27\x02":
            if self.profil == "emulateur" and utile[2:] != CLE_EMULATEUR.to_bytes(2, "big"):
                return CLE_INVALIDE
            return b"\x67\x02"
        if self.profil == "emulateur":
            return REPONSES_EMULATEUR.get(utile)
        if utile[:1] == b"\x23":
            debut = int.from_bytes(utile[1:4], "big") - 0x110000
            return b"\x63" + self.memoire[debut:debut + utile[4]]
        return self._reponse_libre(utile)

    def _reponse_libre(self, utile):
        t = self._horloge() - self._debut
        if utile == b"\x81":
            return bytes.fromhex("C1 57 8F")
        if utile == b"\x10\xA0":
            return b"\x50"
        if utile == b"\x21\x09":
            tr_min = int(800 + 150 * math.sin(t / 3))
            return b"\x61\x09" + tr_min.to_bytes(2, "big")
        if utile == b"\x21\x10":
            mv = int(13900 + 100 * math.sin(t / 7)).to_bytes(2, "big")
            return b"\x61\x10" + mv + mv
        if utile in REPONSES_LIBRE:
            return REPONSES_LIBRE[utile](t)
        if utile == b"\x21\x3B":
            carte = bytearray(35)
            for octet, bit in DEFAUTS_LIBRE:
                carte[octet - 1] |= 1 << (bit - 1)
            return b"\x61\x3B" + bytes(carte)
        if utile == b"\x21\x1A":
            liquide = int((273.2 + min(85.0, 20 + t)) * 10).to_bytes(2, "big")
            return b"\x61\x1A" + (liquide + b"\x00\x00") * 4
        return None
