# SPDX-License-Identifier: GPL-3.0-or-later
"""Décodage des données moteur de la phase 1.

Seules les conversions documentées dans docs/protocole-td5.md (section Données)
sont décodées. Les autres octets des réponses restent dans la trace.
"""

from dataclasses import dataclass
from typing import Callable

from . import liste_blanche


def _mot(reponse: bytes, index: int) -> int:
    """Valeur 16 bits, poids fort en premier, à partir de ``index``."""
    return (reponse[index] << 8) | reponse[index + 1]


def regime(reponse: bytes) -> float:
    """``04 61 09 hh ll cs`` : régime en tr/min."""
    return float(_mot(reponse, 3))


def tension_batterie(reponse: bytes) -> float:
    """Première valeur ÷ 1000, en volts."""
    return _mot(reponse, 3) / 1000


def temperature_liquide(reponse: bytes) -> float:
    """Première valeur ÷ 10 − 273,2, en °C (liquide de refroidissement)."""
    return _mot(reponse, 3) / 10 - 273.2


@dataclass(frozen=True)
class Lecture:
    ident: str
    nom: str
    requete: bytes
    decoder: Callable[[bytes], float]
    unite: str
    format: str


LECTURES = (
    Lecture("regime", "Régime", liste_blanche.LECTURE_REGIME, regime, "tr/min", "{:.0f}"),
    Lecture("batterie", "Batterie", liste_blanche.LECTURE_BATTERIE, tension_batterie, "V", "{:.2f}"),
    Lecture("liquide", "Liquide", liste_blanche.LECTURE_TEMPERATURES, temperature_liquide, "°C", "{:.1f}"),
)
