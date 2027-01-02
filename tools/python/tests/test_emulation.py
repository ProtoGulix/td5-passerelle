# SPDX-License-Identifier: GPL-3.0-or-later
"""Les essais avec le programme réel demandent TD5_SAUVEGARDE=chemin\\sauvegarde.bin."""

import os

import pytest

from td5.emulation import Calculateur, PortEmule, reponses_du_texte


def test_reponses_d_un_journal():
    texte = '{"sens":"tx","hex":"02 21 20 43"}\n{"sens":"rx","hex":"06 61 20 01 02 03 04 91"}'
    assert reponses_du_texte(texte) == {0x20: bytes([1, 2, 3, 4])}


def test_programme_inconnu_refuse():
    with pytest.raises(ValueError, match="non reconnu"):
        Calculateur(bytes(0x30000))


@pytest.mark.skipif("TD5_SAUVEGARDE" not in os.environ, reason="pas de sauvegarde")
def test_dialogue_avec_le_programme_emule():
    from td5.kline import LigneK
    from td5.session import Session

    with open(os.environ["TD5_SAUVEGARDE"], "rb") as f:
        calculateur = Calculateur(f.read())
    session = Session(LigneK(PortEmule(calculateur)), lambda seed: 0)
    session.ouvrir()
    avant = int.from_bytes(calculateur.repondre(0x20)[2:], "big")
    calculateur.charger_reponses({0x20: (avant ^ 1 << 16).to_bytes(4, "big")})
    assert calculateur.repondre(0x20)[2:] == (avant ^ 1 << 16).to_bytes(4, "big")
    assert session.lire_defauts() == []
