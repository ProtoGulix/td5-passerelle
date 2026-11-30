# SPDX-License-Identifier: GPL-3.0-or-later
"""Liste blanche des requêtes autorisées en phase 1.

Toute trame qui n'y figure pas est refusée avant envoi (docs/securite.md).
Les trames sont comparées sans leur somme de contrôle. Ajouter une trame
ici passe par une pull request qui documente sa source et son effet.
"""

from .trames import en_hex

START_COMMUNICATION = bytes.fromhex("81 13 F7 81")
START_DIAGNOSTIC_SESSION = bytes.fromhex("02 10 A0")
DEMANDE_SEED = bytes.fromhex("02 27 01")
LECTURE_REGIME = bytes.fromhex("02 21 09")
LECTURE_BATTERIE = bytes.fromhex("02 21 10")
LECTURE_TEMPERATURES = bytes.fromhex("02 21 1A")
#: Lectures de données ajoutées le 30/11/2026 (docs/donnees/mesures-td5.csv).
LECTURE_VITESSE = bytes.fromhex("02 21 0D")
LECTURE_PEDALE = bytes.fromhex("02 21 1B")
LECTURE_PRESSION_DEBIT = bytes.fromhex("02 21 1C")
LECTURE_INJECTION = bytes.fromhex("02 21 1D")
LECTURE_ERREUR_REGIME = bytes.fromhex("02 21 21")
LECTURE_PRESSION_ATMOSPHERIQUE = bytes.fromhex("02 21 23")
LECTURE_EQUILIBRAGE = bytes.fromhex("02 21 40")
LECTURE_EGR = bytes.fromhex("02 21 37")
LECTURE_WASTEGATE = bytes.fromhex("02 21 38")
LECTURE_EGR_ADMISSION = bytes.fromhex("02 21 45")
#: Lecture des défauts : ajoutée le 30/11/2026, lecture seule (docs/securite.md).
LECTURE_DEFAUTS = bytes.fromhex("02 21 3B")

#: Trames fixes autorisées et leur étiquette.
TRAMES_FIXES = {
    START_COMMUNICATION: "StartCommunication",
    START_DIAGNOSTIC_SESSION: "StartDiagnosticSession",
    DEMANDE_SEED: "Demande de seed",
    LECTURE_REGIME: "Lecture régime",
    LECTURE_BATTERIE: "Lecture tension batterie",
    LECTURE_TEMPERATURES: "Lecture températures",
    LECTURE_VITESSE: "Lecture vitesse",
    LECTURE_PEDALE: "Lecture pédale d'accélérateur",
    LECTURE_PRESSION_DEBIT: "Lecture pression collecteur et débit d'air",
    LECTURE_INJECTION: "Lecture injection",
    LECTURE_ERREUR_REGIME: "Lecture écart de régime",
    LECTURE_PRESSION_ATMOSPHERIQUE: "Lecture pression atmosphérique",
    LECTURE_EQUILIBRAGE: "Lecture irrégularité des cylindres",
    LECTURE_EGR: "Lecture vanne EGR",
    LECTURE_WASTEGATE: "Lecture wastegate",
    LECTURE_EGR_ADMISSION: "Lecture volet d'admission EGR",
    LECTURE_DEFAUTS: "Lecture des défauts",
}

#: Préfixe de l'envoi de clé : 04 27 02 suivi de 2 octets de clé.
PREFIXE_ENVOI_CLE = bytes.fromhex("04 27 02")


class TrameInterdite(PermissionError):
    """Trame absente de la liste blanche : elle n'est pas envoyée."""


def trame_envoi_cle(cle: int) -> bytes:
    """Trame d'envoi de la clé, sans somme de contrôle."""
    if not 0 <= cle <= 0xFFFF:
        raise ValueError(f"clé hors plage 0 à 0xFFFF : {cle!r}")
    return PREFIXE_ENVOI_CLE + cle.to_bytes(2, "big")


def verifier(trame: bytes) -> str:
    """Renvoie l'étiquette de la trame si elle est autorisée, sinon lève TrameInterdite."""
    trame = bytes(trame)
    if trame in TRAMES_FIXES:
        return TRAMES_FIXES[trame]
    if len(trame) == 5 and trame.startswith(PREFIXE_ENVOI_CLE):
        return "Envoi de la clé"
    raise TrameInterdite(f"trame hors liste blanche : {en_hex(trame)}")
