# SPDX-License-Identifier: GPL-3.0-or-later
"""Construction et contrôle des trames K-line du calculateur Td5.

Faits de protocole utilisés : voir docs/protocole-td5.md (section Trames).
"""


class TrameInvalide(ValueError):
    """Trame reçue mal formée : longueur, somme de contrôle ou en-tête."""


def somme_controle(octets: bytes) -> int:
    """Somme des octets modulo 256."""
    return sum(octets) % 256


def avec_somme(octets: bytes) -> bytes:
    """Ajoute la somme de contrôle en dernier octet."""
    return bytes(octets) + bytes([somme_controle(octets)])


def somme_valide(trame: bytes) -> bool:
    """Vrai si le dernier octet est la somme de contrôle des précédents."""
    return len(trame) >= 2 and somme_controle(trame[:-1]) == trame[-1]


def longueur_totale(premier_octet: int) -> int:
    """Longueur totale d'une trame, somme comprise, d'après son premier octet.

    * Format court (bit 7 à 0) : le premier octet est le nombre d'octets de
      données. Exemple : ``04 61 09 hh ll cs`` fait 6 octets.
    * Format avec adresses (bit 7 à 1) : longueur dans les 6 bits de poids
      faible, suivie de 2 octets d'adresse (cible, source).
    """
    if premier_octet & 0x80:
        n = premier_octet & 0x3F
        if n == 0:
            raise TrameInvalide("octet de longueur séparé non pris en charge")
        return 1 + 2 + n + 1
    if premier_octet == 0:
        raise TrameInvalide("longueur nulle")
    return 1 + premier_octet + 1


def service(trame: bytes) -> int:
    """Identifiant de service d'une trame (requête ou réponse)."""
    if trame[0] & 0x80:
        return trame[3]
    # premier octet nul : la longueur est dans le deuxième (réponses de plus de 63 octets)
    return trame[2] if trame[0] == 0 else trame[1]


def en_hex(octets: bytes) -> str:
    """Octets en hexadécimal majuscule séparés par des espaces : ``81 13 F7 81``."""
    return " ".join(f"{o:02X}" for o in octets)


def depuis_hex(texte: str) -> bytes:
    """Inverse de :func:`en_hex`."""
    return bytes.fromhex(texte)
