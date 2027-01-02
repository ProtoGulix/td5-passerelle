#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Table des identifiants du service 21, lue dans une sauvegarde `.bin`.

    python table_service21.py sauvegarde.bin [adresse_de_la_table]

La sauvegarde (application ou `python -m td5 sauvegarder-carto`) commence à
0x110000. Elle contient le VIN : ne jamais la mettre dans le dépôt.
Adresse par défaut relevée sur un programme NNN `sttlp009` (docs/decodage.md).
"""

import sys

BASE = 0x110000
TABLE = 0x12581C


def table(image, adresse=TABLE):
    """(identifiant, droits, [(adresse, banque, longueur)]) jusqu'à l'octet FF."""
    i = adresse - BASE
    while image[i] != 0xFF:
        identifiant, droits = image[i], image[i + 1]
        nombre = int.from_bytes(image[i + 2 : i + 4], "big")
        elements = []
        for j in range(i + 4, i + 4 + 4 * nombre, 4):
            elements.append((int.from_bytes(image[j : j + 2], "big"), image[j + 2], image[j + 3]))
        yield identifiant, droits, elements
        i += 4 + 4 * nombre


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    with open(sys.argv[1], "rb") as f:
        image = f.read()
    adresse = int(sys.argv[2], 0) if len(sys.argv) > 2 else TABLE
    for identifiant, droits, elements in table(image, adresse):
        detail = " ".join(f"{a:04X}/{b:02X}x{n}" for a, b, n in elements)
        longueur = sum(n for _, _, n in elements)
        print(f"21 {identifiant:02X}  droits {droits:02X}  {longueur:2d} octets  {detail}")
