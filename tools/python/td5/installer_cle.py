# SPDX-License-Identifier: GPL-3.0-or-later
"""Production du générateur de clé, hors du dépôt, à partir de td5keygen.

Ce module ne contient pas l'algorithme de clé. Il le lit dans ``keytool.py`` du
sous-module ``references/td5keygen`` (BSD-2-Clause, voir LICENCES-TIERS.md), un
script Python 2, et écrit sur ce poste un fichier Python 3 qui le reprend avec
sa notice de licence. Ce fichier ne doit pas être déposé dans le dépôt.
"""

import hashlib
import textwrap
from pathlib import Path

from . import cle
from .simulateur import CLE_EMULATEUR, SEED_EMULATEUR

RACINE = Path(__file__).resolve().parents[3]
SOURCE = RACINE / "references" / "td5keygen" / "keytool.py"
DESTINATION = Path.home() / "td5" / "generateur_cle.py"
#: keytool.py au commit figé du sous-module (dcaa338), fins de ligne LF.
EMPREINTE = "7b457082458df7ef999b73277f6b52a986dff544e6a257b9399366e3c154f777"


def construire(source: bytes) -> str:
    """Texte du générateur à partir du contenu de keytool.py."""
    source = source.replace(b"\r\n", b"\n")
    if hashlib.sha256(source).hexdigest() != EMPREINTE:
        raise ValueError("keytool.py n'est pas la version attendue (commit dcaa338 de td5keygen)")
    lignes = source.decode("utf-8").splitlines()
    notice = []
    for ligne in lignes:
        if ligne and not ligne.startswith("#"):
            break
        notice.append(ligne)
    debut = next(i for i, l in enumerate(lignes) if l.strip().startswith("count = "))
    fin = next(i for i, l in enumerate(lignes) if l.strip().startswith("#Calculate high and low"))
    calcul = textwrap.indent(textwrap.dedent("\n".join(lignes[debut:fin])).rstrip(), "    ")
    return ("\n".join(notice).rstrip()
            + "\n\n# Extrait de keytool.py (td5keygen) par « python -m td5 installer-cle ».\n"
            + "# Fichier local : ne pas le déposer dans un dépôt public.\n\n"
            + "def generer_cle(seed):\n" + calcul + "\n    return seed\n")


def installer(destination=DESTINATION, source=SOURCE) -> Path:
    """Écrit le générateur, le vérifie sur le couple connu et renvoie son chemin."""
    destination, source = Path(destination).expanduser().resolve(), Path(source)
    if destination.is_relative_to(RACINE):
        raise ValueError("choisissez un chemin hors du dépôt")
    if not source.is_file():
        raise ValueError("td5keygen absent. Depuis le dépôt cloné avec Git, lancez :\n"
                         "  git submodule update --init references/td5keygen")
    texte = construire(source.read_bytes())
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(texte, encoding="utf-8")
    if cle.charger(destination)(SEED_EMULATEUR) != CLE_EMULATEUR:
        raise ValueError(f"le générateur écrit dans {destination} ne donne pas la clé attendue")
    return destination
