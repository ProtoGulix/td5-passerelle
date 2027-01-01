#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Écrit la table des clés que l'application Android importe (td5_cle.bin).

La table est calculée avec votre générateur local (« python -m td5 installer-cle ») :
ni l'algorithme ni la table ne vont dans le dépôt ou dans l'APK.

    python android/table_cle.py                      # $HOME/td5/generateur_cle.py
    python android/table_cle.py GENERATEUR SORTIE
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools" / "python"))

from td5 import cle  # noqa: E402
from td5.simulateur import CLE_EMULATEUR, SEED_EMULATEUR  # noqa: E402


def main(arguments):
    base = Path.home() / "td5"
    generateur = Path(arguments[0]) if arguments else base / "generateur_cle.py"
    sortie = Path(arguments[1]) if len(arguments) > 1 else base / "td5_cle.bin"
    generer = cle.charger(generateur)
    if generer(SEED_EMULATEUR) != CLE_EMULATEUR:
        sys.exit("le générateur ne donne pas la clé attendue pour le seed connu")
    sortie.parent.mkdir(parents=True, exist_ok=True)
    sortie.write_bytes(b"".join(generer(s).to_bytes(2, "big") for s in range(0x10000)))
    print(f"Table écrite : {sortie}")


if __name__ == "__main__":
    main(sys.argv[1:])
