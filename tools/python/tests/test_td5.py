# SPDX-License-Identifier: GPL-3.0-or-later
import json

import pytest

from td5 import cle, kline, liste_blanche, trace
from td5.__main__ import main
from td5.donnees import LECTURES, regime, temperature_liquide, tension_batterie
from td5.kline import ErreurKLine, LigneK, ReponseNegative
from td5.session import Session
from td5.simulateur import SEED_SIMULE, PortSimule
from td5.trames import avec_somme, en_hex, longueur_totale, somme_valide


@pytest.fixture(autouse=True)
def sans_attente(monkeypatch):
    """Les délais du protocole n'ont pas d'intérêt contre le simulateur."""
    monkeypatch.setattr(kline, "attendre", lambda duree: None)
    monkeypatch.setattr("td5.session.attendre", lambda duree: None)


# --- trames ------------------------------------------------------------------

def test_somme_de_controle_start_communication():
    assert en_hex(avec_somme(bytes.fromhex("81 13 F7 81"))) == "81 13 F7 81 0C"


def test_somme_valide():
    assert somme_valide(bytes.fromhex("01 50 51"))
    assert not somme_valide(bytes.fromhex("01 50 52"))


@pytest.mark.parametrize("premier, total", [(0x01, 3), (0x04, 6), (0x12, 20), (0x83, 7)])
def test_longueur_totale(premier, total):
    assert longueur_totale(premier) == total


# --- liste blanche -----------------------------------------------------------

@pytest.mark.parametrize("trame", ["81 13 F7 81", "02 10 A0", "02 27 01", "02 21 09", "02 21 10", "02 21 1A", "04 27 02 AB CD"])
def test_trames_autorisees(trame):
    assert liste_blanche.verifier(bytes.fromhex(trame))


@pytest.mark.parametrize("trame", ["02 21 02", "02 21 3B", "02 3E 01", "04 27 02 AB", "14 31 DD 00", "02 21 09 00"])
def test_trames_interdites(trame):
    with pytest.raises(liste_blanche.TrameInterdite):
        liste_blanche.verifier(bytes.fromhex(trame))


def test_trame_interdite_jamais_envoyee():
    port = PortSimule()
    with pytest.raises(liste_blanche.TrameInterdite):
        LigneK(port).echanger(bytes.fromhex("02 21 02"))
    assert port.read(100) == b""


# --- décodage ----------------------------------------------------------------

def test_conversions():
    assert regime(avec_somme(bytes.fromhex("04 61 09 03 20"))) == 800
    assert tension_batterie(avec_somme(bytes.fromhex("06 61 10 36 4C 36 4C"))) == pytest.approx(13.9)
    assert temperature_liquide(avec_somme(bytes.fromhex("04 61 1A 0E 76"))) == pytest.approx(97.0)


# --- session contre le simulateur --------------------------------------------

def _session(tmp_path, port=None, generer=lambda seed: 0x4321):
    t = trace.Trace(tmp_path / "t.jsonl", outil="test", version_outil="0", port="simulateur", puce_usb="aucune")
    return Session(LigneK(port or PortSimule(), t), generer), t


def test_session_complete(tmp_path):
    seeds = []
    session, t = _session(tmp_path, generer=lambda seed: seeds.append(seed) or 0x4321)
    session.ouvrir()
    valeurs = {l.nom: session.lire(l) for l in LECTURES}
    t.fermer()

    assert seeds == [SEED_SIMULE]
    assert 600 <= valeurs["Régime"] <= 1000
    assert 13 < valeurs["Batterie"] < 15
    assert 19 < valeurs["Liquide"] < 86

    meta, echanges = trace.lire(tmp_path / "t.jsonl")
    envoyees = [e["hex"] for e in echanges if e["sens"] == "tx"]
    assert envoyees[:4] == ["81 13 F7 81 0C", "02 10 A0 B2", "02 27 01 2A", "04 27 02 43 21 91"]
    assert all(e["sens"] != "erreur" for e in echanges)


def test_pas_de_reponse_sans_init_rapide(tmp_path):
    session, t = _session(tmp_path)
    with pytest.raises(ErreurKLine, match="pas de réponse"):
        session.ligne.echanger(liste_blanche.START_COMMUNICATION)
    t.fermer()
    _, echanges = trace.lire(tmp_path / "t.jsonl")
    assert echanges[-1]["sens"] == "erreur"


def test_reponse_negative(tmp_path):
    session, t = _session(tmp_path, port=PortSimule(refuse={0x27}))
    with pytest.raises(ReponseNegative) as e:
        session.ouvrir()
    assert e.value.service_refuse == 0x27
    t.fermer()


def test_echo_incorrect(tmp_path):
    class PortSansEcho(PortSimule):
        def read(self, n=1):
            return bytes(n)

    session, t = _session(tmp_path, port=PortSansEcho())
    with pytest.raises(ErreurKLine, match="écho incorrect"):
        session.ouvrir()
    t.fermer()


# --- générateur de clé -------------------------------------------------------

def test_charger_generateur(tmp_path):
    fichier = tmp_path / "ma_cle.py"
    fichier.write_text("def generer_cle(seed):\n    return seed ^ 0xFFFF\n", encoding="utf-8")
    assert cle.charger(fichier)(0x1234) == 0xEDCB


def test_generateur_hors_plage(tmp_path):
    fichier = tmp_path / "ma_cle.py"
    fichier.write_text("def generer_cle(seed):\n    return 0x10000\n", encoding="utf-8")
    with pytest.raises(cle.GenerateurCleInvalide):
        cle.charger(fichier)(1)


def test_generateur_absent(tmp_path):
    fichier = tmp_path / "vide.py"
    fichier.write_text("", encoding="utf-8")
    with pytest.raises(cle.GenerateurCleInvalide):
        cle.charger(fichier)


# --- traces et ligne de commande ---------------------------------------------

def test_trace_meta_et_horodatage(tmp_path):
    with trace.Trace(tmp_path / "t.jsonl", outil="o", version_outil="1", port="COM5", puce_usb="FT232RL 0403:6001", ecu="NNN") as t:
        t.tx(bytes.fromhex("02 21 09 2C"), "Lecture régime")
    lignes = (tmp_path / "t.jsonl").read_text(encoding="utf-8").splitlines()
    assert json.loads(lignes[0])["meta"] is True
    echange = json.loads(lignes[1])
    assert echange["hex"] == "02 21 09 2C"
    assert len(echange["t"].split(".")[1]) >= 3 + 6  # millisecondes puis fuseau +hh:mm


def test_trace_non_conforme(tmp_path):
    fichier = tmp_path / "mauvaise.jsonl"
    fichier.write_text('{"t": "x"}\n', encoding="utf-8")
    with pytest.raises(ValueError, match="meta"):
        trace.lire(fichier)


def test_commande_lire_simulateur(tmp_path, capsys):
    sortie = tmp_path / "sim.jsonl"
    assert main(["lire", "--simulateur", "--duree", "0.3", "--intervalle", "0.05", "--sortie", str(sortie)]) == 0
    assert main(["verifier", str(sortie)]) == 0
    assert "conforme" in capsys.readouterr().out


def test_commande_lire_exige_une_cle_sur_un_vrai_port(capsys):
    assert main(["lire", "--port", "COM99"]) == 2
