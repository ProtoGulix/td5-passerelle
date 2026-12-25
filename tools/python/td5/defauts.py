# SPDX-License-Identifier: GPL-3.0-or-later
"""Défauts du calculateur (docs/protocole-td5.md, section Défauts).

La réponse à ``02 21 3B`` est ``25 61 3B`` suivie d'une carte de bits de
35 octets, puis de la somme de contrôle. Le défaut ``ii-b`` correspond au
bit ``b - 1`` (poids faible = bit 1) de l'octet de données n° ``ii``.

Les libellés viennent de docs/donnees/defauts-td5.csv, table unique du
projet partagée avec la bibliothèque Rust.
"""

import csv
from functools import lru_cache
from pathlib import Path

TAILLE_CARTE = 35
TAILLE_REPONSE = 3 + TAILLE_CARTE + 1
TABLE = Path(__file__).resolve().parents[3] / "docs" / "donnees" / "defauts-td5.csv"


@lru_cache(maxsize=1)
def table():
    """Table des défauts connus, indexée par (octet, bit)."""
    with open(TABLE, encoding="utf-8", newline="") as f:
        return {(int(l["octet"]), int(l["bit"])): l for l in csv.DictReader(f, delimiter=";")}


#: DiscoTd5 (docs/diagnostic-discotd5.md) : sur NNN, une partie des libellés de 1-x à 6-x
#: est fausse, et 4-3, 6-3 et 24-7 viennent du capteur de température d'air ambiant.
RESERVE_NNN = "sur NNN, libellé 1-x à 6-x peu fiable (DiscoTd5) : contrôler les valeurs avant de changer une pièce"
RESERVE_NNN_AMBIANT = "sur NNN, viendrait du capteur de température d'air ambiant et non de cet organe (DiscoTd5)"
CODES_AMBIANT = {(4, 3), (6, 3), (24, 7)}


def reserve_nnn(octet: int, bit: int, ecu=None):
    """Réserve propre aux NNN. Sans référence ``MSB…``, le calculateur est traité comme un NNN."""
    if ecu and ecu.upper().startswith("MSB"):
        return None
    if (octet, bit) in CODES_AMBIANT:
        return RESERVE_NNN_AMBIANT
    return RESERVE_NNN if octet <= 6 else None


def decrire(octet: int, bit: int, ecu=None) -> dict:
    ligne = table().get((octet, bit))
    reserves = [r for r in ((ligne["a_verifier"] if ligne else ""), reserve_nnn(octet, bit, ecu)) if r]
    return {
        "code": f"{octet:02d}-{bit}",
        "etat": (ligne["etat"] if ligne else "") or "inconnu",
        "libelle": ligne["libelle"] if ligne else None,
        "a_verifier": " ; ".join(reserves) or None,
    }


def carte(reponse: bytes) -> bytes:
    """Carte de bits de 35 octets extraite d'une réponse complète."""
    if len(reponse) != TAILLE_REPONSE:
        raise ValueError(f"réponse de {len(reponse)} octets, {TAILLE_REPONSE} attendus")
    return bytes(reponse[3:3 + TAILLE_CARTE])


def decoder(reponse: bytes, ecu=None) -> list:
    """Liste des défauts signalés, dans l'ordre des codes."""
    return [decrire(i + 1, b + 1, ecu) for i, o in enumerate(carte(reponse)) for b in range(8) if o & (1 << b)]
