# SPDX-License-Identifier: GPL-3.0-or-later
import csv
import json

import pytest

from td5 import carto, cle, defauts, installer_cle, kline, liste_blanche, trace
from td5.__main__ import main
from td5 import donnees
from td5.donnees import PAR_IDENT, REQUETES
from td5.kline import ErreurKLine, LigneK, ReponseNegative
from td5.session import Session
from td5.simulateur import SEED_LIBRE, PortSimule
from td5.trames import avec_somme, en_hex, longueur_totale, somme_valide


@pytest.fixture(autouse=True)
def sans_attente(monkeypatch):
    """Les délais du protocole n'ont pas d'intérêt contre le simulateur."""
    monkeypatch.setattr(kline, "attendre", lambda duree: None)
    monkeypatch.setattr("td5.session.attendre", lambda duree: None)
    monkeypatch.setattr("td5.carto.attendre", lambda duree: None)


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

@pytest.mark.parametrize("trame", ["81 13 F7 81", "02 10 A0", "02 27 01", "02 21 09", "02 21 10", "02 21 1A", "02 21 3B", "04 27 02 AB CD"])
def test_trames_autorisees(trame):
    assert liste_blanche.verifier(bytes.fromhex(trame))


@pytest.mark.parametrize("trame", ["02 21 02", "02 3E 01", "04 27 02 AB", "14 31 DD 00", "02 21 09 00"])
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
    assert PAR_IDENT["regime"].decoder(avec_somme(bytes.fromhex("04 61 09 03 20"))) == 800
    assert PAR_IDENT["batterie"].decoder(avec_somme(bytes.fromhex("06 61 10 36 4C 36 4C"))) == pytest.approx(13.9)
    assert PAR_IDENT["liquide"].decoder(avec_somme(bytes.fromhex("04 61 1A 0E 76"))) == pytest.approx(97.0)
    assert PAR_IDENT["equilibrage_1"].decoder(bytes.fromhex("0C 61 40 FF 9C")) == -100
    with pytest.raises(ValueError):
        PAR_IDENT["regime"].decoder(bytes.fromhex("04 61 09"))


def test_table_des_mesures():
    idents = [m.ident for m in donnees.MESURES]
    assert len(idents) == len(set(idents))
    for requete in REQUETES:
        assert liste_blanche.verifier(requete)
    # les mesures d'une même requête sont contiguës dans la table
    ordre = [m.requete for m in donnees.MESURES]
    assert [r for i, r in enumerate(ordre) if i == 0 or ordre[i - 1] != r] == list(REQUETES)


# --- session contre le simulateur --------------------------------------------

def _session(tmp_path, port=None, generer=lambda seed: 0x4321):
    t = trace.Trace(tmp_path / "t.jsonl", outil="test", version_outil="0", port="simulateur", puce_usb="aucune")
    return Session(LigneK(port or PortSimule(), t), generer), t


def test_session_complete(tmp_path):
    seeds = []
    session, t = _session(tmp_path, generer=lambda seed: seeds.append(seed) or 0x4321)
    session.ouvrir()
    valeurs = {}
    for requete in REQUETES:
        valeurs.update(session.lire(requete))
    t.fermer()

    assert seeds == [SEED_LIBRE]
    assert set(valeurs) == set(PAR_IDENT)
    assert 600 <= valeurs["regime"] <= 1000
    assert 13 < valeurs["batterie"] < 15
    assert 19 < valeurs["liquide"] < 86
    assert 95 < valeurs["pression_collecteur"] < 110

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


# --- profil emulateur --------------------------------------------------------

from td5.simulateur import CLE_EMULATEUR, SEED_EMULATEUR


def test_emulateur_valeurs_relevees(tmp_path):
    session, t = _session(tmp_path, port=PortSimule("emulateur"), generer=lambda seed: CLE_EMULATEUR)
    session.ouvrir()
    valeurs = {}
    for requete in REQUETES:
        try:
            valeurs.update(session.lire(requete))
        except ReponseNegative:
            pass
    t.fermer()
    assert session.seed == SEED_EMULATEUR
    assert valeurs == {
        "regime": 749, "batterie": 13.929, "liquide": 28.9, "air_admission": 26.9, "air_exterieur": 26.9,
        "carburant": 28.5, "vitesse": 39, "pression_collecteur": 100.56, "debit_air": 60.9,
        "pression_atmospherique": 100.96, "demande_conducteur": -5.0, "debit_injecte": 205.6,
    }


def test_emulateur_refuse_une_mauvaise_cle(tmp_path):
    session, t = _session(tmp_path, port=PortSimule("emulateur"), generer=lambda seed: 0x0000)
    with pytest.raises(ReponseNegative) as e:
        session.ouvrir()
    assert (e.value.service_refuse, e.value.code) == (0x27, 0x35)
    t.fermer()


def test_emulateur_expiration_de_session(tmp_path):
    temps = [0.0]
    port = PortSimule("emulateur", horloge=lambda: temps[0])
    session, t = _session(tmp_path, port=port, generer=lambda seed: CLE_EMULATEUR)
    session.ouvrir()
    temps[0] += 4.0
    session.lire(REQUETES[0])          # moins de 5 s : la session tient
    temps[0] += 6.0
    with pytest.raises(ErreurKLine, match="pas de réponse"):
        session.lire(REQUETES[0])      # plus de 5 s sans requête : session perdue
    session.ouvrir()                   # une nouvelle ouverture la rétablit
    assert session.lire(REQUETES[0]) == {"regime": 749}
    t.fermer()


def test_commande_cle(tmp_path, capsys):
    bonne = tmp_path / "bonne.py"
    bonne.write_text(f"def generer_cle(seed):\n    return {CLE_EMULATEUR} if seed == {SEED_EMULATEUR} else 0\n", encoding="utf-8")
    mauvaise = tmp_path / "mauvaise.py"
    mauvaise.write_text("def generer_cle(seed):\n    return 0\n", encoding="utf-8")
    assert main(["cle", "--cle", str(bonne)]) == 0
    assert main(["cle", "--cle", str(mauvaise)]) == 1
    assert "attendu F88B" in capsys.readouterr().out


def test_commande_lire_emulateur_sans_cle_echoue(tmp_path):
    assert main(["lire", "--simulateur", "emulateur", "--duree", "0.2", "--sortie", str(tmp_path / "e.jsonl")]) == 1


# --- boîtier simulé : acquisition et serveur ---------------------------------

import threading
import urllib.error
import urllib.request
from pathlib import Path

from td5.acquisition import Acquisition
from td5.serveur import Diffuseur, creer_serveur

DOSSIER_APP = Path(__file__).resolve().parents[3] / "app"


def test_acquisition_publie_etats_et_mesures():
    evenements = []
    acquisition = Acquisition(PortSimule("emulateur"), lambda seed: CLE_EMULATEUR, source="test", intervalle=0)
    assert acquisition.executer(lambda t, d: evenements.append((t, d)), duree=0.05) == 0
    etats = [d["session"] for t, d in evenements if t == "etat"]
    assert etats[:2] == ["ouverture", "ouverte"] and etats[-1] == "fermee"
    mesures = [d for t, d in evenements if t == "mesures"]
    assert mesures and mesures[0]["valeurs"]["liquide"]["valeur"] == 28.9


def test_acquisition_reouvre_apres_une_session_perdue():
    port = PortSimule("emulateur", muet_pour={0x21})
    evenements = []
    arret = threading.Event()
    acquisition = Acquisition(port, lambda seed: CLE_EMULATEUR, source="test", intervalle=0, max_erreurs=2,
                              reouvrir=True, delai_reouverture=0)

    def publier(type_, donnees):
        evenements.append((type_, donnees))
        if sum(1 for t, d in evenements if t == "etat" and d["session"] == "erreur") >= 2:
            arret.set()

    assert acquisition.executer(publier, arret) == 0
    sessions = [d["session"] for t, d in evenements if t == "etat"]
    assert sessions[:5] == ["ouverture", "ouverte", "erreur", "ouverture", "ouverte"]


def test_serveur_interface(tmp_path):
    diffuseur = Diffuseur()
    arret = threading.Event()
    acquisition = Acquisition(PortSimule("emulateur"), lambda seed: CLE_EMULATEUR, source="simulateur (emulateur)",
                              intervalle=0.01)
    fil = threading.Thread(target=acquisition.executer, args=(diffuseur.publier, arret), daemon=True)
    serveur = creer_serveur("127.0.0.1", 0, DOSSIER_APP, diffuseur)
    threading.Thread(target=serveur.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{serveur.server_address[1]}"
    fil.start()
    try:
        for _ in range(100):
            if diffuseur.derniers["mesures"]:
                break
            arret.wait(0.02)
        etat = json.load(urllib.request.urlopen(f"{base}/api/etat"))
        assert etat["version"] == "1" and etat["session"] == "ouverte" and etat["cycles"] >= 1
        mesures = json.load(urllib.request.urlopen(f"{base}/api/mesures"))
        assert mesures["valeurs"]["regime"]["valeur"] == 749
        lus = json.load(urllib.request.urlopen(f"{base}/api/defauts"))
        assert lus["disponible"] is False  # l'émulateur ne répond pas à la lecture des défauts

        with urllib.request.urlopen(f"{base}/api/flux", timeout=5) as flux:
            assert flux.headers["Content-Type"].startswith("text/event-stream")
            types = []
            while len(types) < 3:
                ligne = flux.readline().decode("utf-8").strip()
                if ligne.startswith("event: "):
                    types.append(ligne[7:])
        assert types == ["etat", "mesures", "defauts"]

        assert b"Td5 Passerelle" in urllib.request.urlopen(f"{base}/").read()
        with pytest.raises(urllib.error.HTTPError) as e:
            urllib.request.urlopen(f"{base}/api/inconnue")
        assert e.value.code == 404
    finally:
        arret.set()
        serveur.shutdown()
        serveur.server_close()
        fil.join(timeout=5)


# --- défauts -----------------------------------------------------------------

from td5 import defauts


def test_table_des_defauts_partagee():
    t = defauts.table()
    assert len(t) == 212
    assert t[(2, 4)]["libelle"] == "Tension batterie"


def test_decoder_carte_des_defauts():
    reponse = bytearray(defauts.TAILLE_REPONSE)
    reponse[:3] = b"\x25\x61\x3B"
    reponse[3 + 1] = 0b0000_1000   # 02-4
    reponse[3 + 5] = 0b0010_0000   # 06-6 : non décrit par les sources
    liste = defauts.decoder(bytes(reponse))
    assert [d["code"] for d in liste] == ["02-4", "06-6"]
    assert liste[0]["etat"] == "memorise" and liste[1]["libelle"] is None
    with pytest.raises(ValueError):
        defauts.decoder(bytes(reponse[:20]))


def test_session_lit_les_defauts_du_simulateur(tmp_path):
    session, t = _session(tmp_path)
    session.ouvrir()
    assert [d["code"] for d in session.lire_defauts()] == ["02-4", "20-1"]
    t.fermer()


def test_emulateur_refuse_la_lecture_des_defauts(tmp_path):
    session, t = _session(tmp_path, port=PortSimule("emulateur"), generer=lambda seed: CLE_EMULATEUR)
    session.ouvrir()
    with pytest.raises(ReponseNegative):
        session.lire_defauts()
    t.fermer()


def test_acquisition_publie_les_defauts():
    for profil, disponible in (("libre", True), ("emulateur", False)):
        evenements = []
        acquisition = Acquisition(PortSimule(profil), lambda seed: CLE_EMULATEUR, source="test", intervalle=0)
        assert acquisition.executer(lambda t, d: evenements.append((t, d)), duree=0.05) == 0
        lus = [d for t, d in evenements if t == "defauts"]
        assert lus and lus[0]["disponible"] is disponible
        assert acquisition.etat["erreurs"] == 0


def test_commande_defauts(tmp_path, capsys):
    assert main(["defauts", "--simulateur", "--sortie", str(tmp_path / "d.jsonl")]) == 0
    sortie = capsys.readouterr().out
    assert "02-4" in sortie and "Tension batterie" in sortie


# --- relecture de trace, CSV et rejeu ----------------------------------------

from td5 import lecture_trace
from td5.rejeu import Rejeu

TRACES = Path(__file__).resolve().parents[3] / "traces" / "exemples"


def test_evenements_de_la_trace_avec_incidents():
    _, evts = lecture_trace.evenements(TRACES / "simulateur-incidents.jsonl")
    types = [e[1] for e in evts]
    assert types.count("ouverture") == 2 and types.count("erreur") == 1
    lus = [d for _, t, d in evts if t == "defauts"]
    assert [[x["code"] for x in l] for l in lus] == [["02-4", "20-1"]] * 2
    cycles = [d for _, t, d in evts if t == "mesures"]
    assert cycles[0]["regime"] is None            # somme fausse au 1er régime
    assert cycles[0]["debit_air"] is None         # réponse tronquée
    assert cycles[0]["batterie"] is not None
    assert all(set(c) == set(PAR_IDENT) for c in cycles)


def test_cycles_de_la_trace_emulateur():
    cycles = lecture_trace.cycles(TRACES / "simulateur-emulateur.jsonl")
    assert len(cycles) == 2
    assert cycles[0][1]["regime"] == 749 and cycles[0][1]["pedale_piste1"] is None


def test_commande_csv(tmp_path, capsys):
    sortie = tmp_path / "e.csv"
    assert main(["csv", str(TRACES / "simulateur-emulateur.jsonl"), "--sortie", str(sortie)]) == 0
    lignes = sortie.read_text(encoding="utf-8-sig").splitlines()
    assert len(lignes) == 3
    entete = lignes[0].split(";")
    assert entete[:3] == ["heure", "Régime (tr/min)", "Batterie (V)"]
    valeurs = dict(zip(entete, lignes[1].split(";")))
    assert valeurs["Batterie (V)"] == "13,93" and valeurs["Régime (tr/min)"] == "749"
    assert valeurs["Pédale d'accélérateur, piste 1 (V)"] == ""
    assert main(["csv", str(TRACES / "simulateur-emulateur.jsonl"), "--sortie", str(sortie), "--point"]) == 0
    assert "13.93" in sortie.read_text(encoding="utf-8-sig")


def test_rejeu_publie_la_session():
    evenements = []
    Rejeu(TRACES / "simulateur-incidents.jsonl", vitesse=1e6).executer(lambda t, d: evenements.append((t, d)))
    sessions = [d["session"] for t, d in evenements if t == "etat"]
    assert sessions == ["fermee", "ouverte", "erreur", "ouverte", "fermee"]
    mesures = [d for t, d in evenements if t == "mesures"]
    assert mesures and "t_trace" in mesures[0] and mesures[0]["valeurs"]["batterie"]["unite"] == "V"
    assert sum(1 for t, _ in evenements if t == "defauts") == 2


def test_serveur_export_csv():
    diffuseur = Diffuseur()
    Rejeu(TRACES / "simulateur-emulateur.jsonl", vitesse=1e6).executer(diffuseur.publier)
    serveur = creer_serveur("127.0.0.1", 0, DOSSIER_APP, diffuseur)
    threading.Thread(target=serveur.serve_forever, daemon=True).start()
    try:
        r = urllib.request.urlopen(f"http://127.0.0.1:{serveur.server_address[1]}/api/enregistrement.csv")
        assert r.headers["Content-Type"].startswith("text/csv")
        texte = r.read().decode("utf-8-sig")
        assert len(texte.splitlines()) == 3 and "749" in texte
        assert texte.splitlines()[1].startswith(lecture_trace.cycles(TRACES / "simulateur-emulateur.jsonl")[0][0]
                                                .isoformat(timespec="milliseconds"))
    finally:
        serveur.shutdown()
        serveur.server_close()


# --- Base de connaissances (docs/connaissances-nanocom.md) ---

DONNEES = Path(__file__).resolve().parents[3] / "docs" / "donnees"


def _table(nom):
    with open(DONNEES / nom, encoding="utf-8", newline="") as f:
        lignes = list(csv.DictReader(f, delimiter=";"))
    assert lignes and all(None not in l and None not in l.values() for l in lignes), "nombre de colonnes"
    return lignes


def test_reperes_coherents():
    for l in _table("reperes-td5.csv"):
        if l["ident"]:
            assert l["ident"] in PAR_IDENT
        if l["min"] and l["max"]:
            assert float(l["min"]) <= float(l["max"])
        assert l["source"]


def test_fonctions_nanocom_classees():
    for l in _table("fonctions-nanocom.csv"):
        assert l["niveau"] in {"lecture", "1", "2", "3", "non classé"}
        assert bool(l["trame_connue"]) == bool(l["origine_trame"])
        assert l["source"]


# --- premier essai : réserves NNN, nouveaux essais, générateur de clé -----------

@pytest.mark.parametrize("ecu", [None, "NNN500250", "nnn000120"])
def test_reserve_nnn_sur_les_codes_1_a_6(ecu):
    assert "NNN" in defauts.decrire(1, 1, ecu)["a_verifier"]
    assert "ambiant" in defauts.decrire(24, 7, ecu)["a_verifier"]
    assert "NNN" not in (defauts.decrire(20, 1, ecu)["a_verifier"] or "")


def test_pas_de_reserve_nnn_sur_msb():
    assert "NNN" not in (defauts.decrire(1, 1, "MSB101360")["a_verifier"] or "")


def test_ouverture_retentee_apres_silence():
    class MuetUneFois(PortSimule):
        inits = 0

        def _recevoir(self, trame):
            if trame[3:4] == b"\x81":
                self.inits += 1
                if self.inits == 1:
                    return
            super()._recevoir(trame)

    port = MuetUneFois()
    Session(LigneK(port), lambda seed: 0).ouvrir(essais=3)
    assert port.inits == 2


def test_cle_refusee_jamais_retentee():
    envois = []
    session = Session(LigneK(PortSimule("emulateur")), lambda seed: envois.append(seed) or 0)
    with pytest.raises(ReponseNegative):
        session.ouvrir(essais=3)
    assert len(envois) == 1


def test_installation_du_generateur(tmp_path):
    if not installer_cle.SOURCE.is_file():
        pytest.skip("sous-module references/td5keygen absent")
    chemin = installer_cle.installer(tmp_path / "generateur_cle.py")
    assert cle.charger(chemin)(0x45DA) == 0xF88B


def test_installation_refuse_une_source_inattendue():
    with pytest.raises(ValueError):
        installer_cle.construire(b"print('autre chose')\n")


def test_installation_refuse_un_chemin_dans_le_depot():
    with pytest.raises(ValueError):
        installer_cle.installer(installer_cle.RACINE / "generateur_cle.py")


@pytest.mark.parametrize("donnees_hex, alimentation", [
    ("02 86 11 21 00 00 13 92", 5.01),            # NNN, 8 octets (relevé discovery2-diag)
    ("03 63 10 50 13 88 00 00 13 A3", 5.027),     # MSB, 10 octets
])
def test_pedale_selon_longueur_de_reponse(donnees_hex, alimentation):
    corps = b"\x61\x1B" + bytes.fromhex(donnees_hex)
    reponse = avec_somme(bytes([len(corps)]) + corps)
    assert donnees.decoder(bytes.fromhex("02 21 1B"), reponse)["pedale_alimentation"] == alimentation


def test_impulsions_alternees(monkeypatch):
    class Port:
        impulsions = ("octet", "break")
        baudrate = 10400

        def __init__(self):
            self.journal = []

        def __setattr__(self, nom, valeur):
            if nom in ("baudrate", "break_condition"):
                self.journal.append((nom, valeur))
            object.__setattr__(self, nom, valeur)

        def write(self, octets):
            self.journal.append(("write", octets))

        def flush(self):
            pass

        def reset_input_buffer(self):
            pass

    port = Port()
    ligne = LigneK(port)
    port.journal = []
    ligne.init_rapide()
    assert port.journal == [("break_condition", False), ("baudrate", 360), ("write", b"\x00"), ("baudrate", 10400)]
    port.journal = []
    ligne.init_rapide()
    assert ("break_condition", True) in port.journal and ("write", b"\x00") not in port.journal


# --- sauvegarde de la carto ---------------------------------------------------

def _map_de(memoire):
    """Fabrique un fichier .map correspondant à une mémoire simulée."""
    contenu = bytearray(carto.TAILLE_MAP)
    contenu[:6] = carto.SIGNATURE_MAP
    contenu[carto.MAP_PROGRAMME:carto.MAP_CARBURANT] = memoire[:carto.TAILLE_PROGRAMME_MAP]
    contenu[carto.MAP_CARBURANT:-2] = memoire[carto.CARBURANT:carto.CARBURANT + 0x3FFC]
    return bytes(contenu)


def _session_carto(port, tmp_path):
    t = trace.Trace(tmp_path / "t.jsonl", outil="t", version_outil="0", port="sim", puce_usb="aucune")
    session = Session(LigneK(port, t), lambda seed: 0)
    session.ouvrir()
    return session


def test_trame_de_lecture_memoire():
    trame = liste_blanche.trame_lecture_memoire(0x110000, 0x40)
    assert en_hex(avec_somme(trame)) == "05 23 11 00 00 40 79"  # capture Nanocom
    assert liste_blanche.verifier(trame) == "Lecture mémoire 110000"


@pytest.mark.parametrize("trame", [
    "05 23 10 FF C0 40",  # code de base
    "05 23 13 FF C1 40",  # déborde de la fin
    "05 23 11 00 00 80",  # taille inconnue
    "05 34 11 00 00 40",  # demande de téléchargement (écriture)
    "05 3D 11 00 00 40",  # écriture mémoire
])
def test_lecture_memoire_bornee(trame):
    with pytest.raises(liste_blanche.TrameInterdite):
        liste_blanche.verifier(bytes.fromhex(trame))


def test_blocs_contigus():
    blocs = list(carto.blocs())
    assert blocs[0] == (0x110000, 0x40) and blocs[-1] == (0x13FFE0, 0x10)
    assert all(a + n == b for (a, n), (b, _) in zip(blocs, blocs[1:]))
    assert sum(n for _, n in blocs) == carto.TAILLE_LECTURE


def test_lecture_complete_et_comparaison(tmp_path):
    port = PortSimule()
    image = carto.lire(_session_carto(port, tmp_path))
    assert image == port.memoire[:carto.TAILLE_LECTURE]
    assert carto.nom_carburant(image) == "simulation"
    assert carto.somme_carburant_juste(image)
    reference = _map_de(port.memoire)
    assert carto.comparer(image, reference) == {"programme": [], "carburant": []}
    autre = bytearray(reference)
    autre[carto.MAP_CARBURANT + 0x100] ^= 1
    assert carto.comparer(image, bytes(autre))["carburant"] == [0x13C100]


def test_la_trace_ne_contient_pas_la_memoire(tmp_path):
    session = _session_carto(PortSimule(), tmp_path)
    lu = session.lire_memoire(0x13A000, 0x40)
    session.ligne.trace.fermer()
    texte = (tmp_path / "t.jsonl").read_text(encoding="utf-8")
    assert en_hex(lu[:8]) not in texte
    assert "données non enregistrées" in texte
    trace.lire(tmp_path / "t.jsonl")


class PortCapricieux(PortSimule):
    """Une réponse corrompue (somme juste) et une coupure de session."""

    def __init__(self):
        super().__init__()
        self.lectures = 0

    def _reponse(self, utile):
        reponse = super()._reponse(utile)
        if utile[:1] == b"\x23":
            self.lectures += 1
            if self.lectures == 3:
                return reponse[:-1] + bytes([reponse[-1] ^ 1])
            if self.lectures == 10:
                self._en_session = False
                self._break_vu = False
        return reponse


def test_lecture_recoupee_et_reprise_apres_coupure(tmp_path, monkeypatch):
    monkeypatch.setattr(carto, "MEMOIRE_FIN", 0x110400)
    monkeypatch.setattr(carto, "TAILLE_LECTURE", 0x400)
    port = PortCapricieux()
    image = carto.lire(_session_carto(port, tmp_path))
    assert image == port.memoire[:0x400]


def test_lecture_refusee(tmp_path):
    session = _session_carto(PortSimule(refuse={0x23}), tmp_path)
    with pytest.raises(ReponseNegative):
        carto.lire(session)


def test_commandes_sauvegarder_et_comparer(tmp_path, capsys, monkeypatch):
    monkeypatch.chdir(tmp_path)
    sortie = tmp_path / "s" / "lecture.bin"
    assert main(["sauvegarder-carto", "--simulateur", "--sortie", str(sortie), "--une-lecture"]) == 0
    assert sortie.stat().st_size == carto.TAILLE_LECTURE
    assert "Somme carburant du calculateur : juste" in capsys.readouterr().out
    assert main(["sauvegarder-carto", "--simulateur", "--sortie", str(sortie)]) == 2  # pas d'écrasement
    reference = tmp_path / "ref.map"
    reference.write_bytes(_map_de(PortSimule().memoire))
    assert main(["comparer-carto", str(sortie), str(reference)]) == 0
    assert "identique" in capsys.readouterr().out
