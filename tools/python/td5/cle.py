# SPDX-License-Identifier: GPL-3.0-or-later
"""Chargement du générateur de clé d'accès sécurisé.

L'algorithme de clé ne fait pas partie de ce dépôt (voir LICENCES-TIERS.md,
section td5keygen). Il est fourni par l'utilisateur sous la forme d'un fichier
Python qui définit :

    def generer_cle(seed: int) -> int:
        '''Reçoit le seed de 16 bits, renvoie la clé de 16 bits.'''

Ce fichier reste hors du dépôt.
"""

import importlib.util
from pathlib import Path


class GenerateurCleInvalide(ValueError):
    pass


def charger(chemin):
    """Charge ``generer_cle`` depuis un fichier et renvoie une fonction vérifiée."""
    chemin = Path(chemin)
    if not chemin.is_file():
        raise GenerateurCleInvalide(f"fichier introuvable : {chemin}")
    spec = importlib.util.spec_from_file_location("td5_generateur_cle", chemin)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    fonction = getattr(module, "generer_cle", None)
    if not callable(fonction):
        raise GenerateurCleInvalide(f"{chemin} ne définit pas de fonction generer_cle(seed)")

    def generer(seed: int) -> int:
        cle = fonction(seed)
        if not isinstance(cle, int) or not 0 <= cle <= 0xFFFF:
            raise GenerateurCleInvalide(f"generer_cle({seed:#06x}) a renvoyé {cle!r}, attendu un entier sur 16 bits")
        return cle

    return generer
