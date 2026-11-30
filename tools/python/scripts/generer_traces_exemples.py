# SPDX-License-Identifier: GPL-3.0-or-later
"""Régénère les traces de traces/exemples à partir du simulateur.

    python scripts/generer_traces_exemples.py

Ces traces ne viennent pas d'un véhicule : elles servent de tests de
non-régression à la bibliothèque Rust (firmware/td5-protocole, cargo test).
"""

import threading
from pathlib import Path

from td5 import __version__, trace
from td5.acquisition import Acquisition
from td5.donnees import REQUETES
from td5.kline import LigneK
from td5.session import Session
from td5.simulateur import CLE_EMULATEUR, REPONSES_EMULATEUR, PortSimule

DOSSIER = Path(__file__).resolve().parents[3] / "traces" / "exemples"


def ouvrir_trace(nom, source):
    return trace.Trace(DOSSIER / nom, outil="td5-outils", version_outil=__version__,
                       port=source, puce_usb="aucune (simulateur)", ecu=None)


def emulateur():
    """Session sans incident sur le profil emulateur : 2 cycles des lectures auxquelles
    l'émulateur répond."""
    with ouvrir_trace("simulateur-emulateur.jsonl", "simulateur (emulateur)") as t:
        session = Session(LigneK(PortSimule("emulateur"), t), lambda seed: CLE_EMULATEUR)
        session.ouvrir()
        lectures = [r for r in REQUETES if r[1:] in REPONSES_EMULATEUR]
        for _ in range(2):
            for requete in lectures:
                session.lire(requete)
        t.info("fin : 2 cycles")


class PortPerturbe(PortSimule):
    """Profil libre dont certaines réponses sont altérées, dans l'ordre des écritures.

    ``incidents`` associe le numéro d'écriture (à partir de 1) à une altération :
    ``muet`` (pas de réponse), ``somme`` (somme de contrôle fausse), ``tronque``
    (réponse incomplète), ``echo`` (écho faussé).
    """

    def __init__(self, incidents):
        super().__init__("libre", horloge=lambda: 0.0)
        self.incidents = incidents
        self.ecritures = 0

    def write(self, octets):
        avant = len(self._entree)
        n = super().write(octets)
        self.ecritures += 1
        incident = self.incidents.get(self.ecritures)
        debut_reponse = avant + len(octets)
        if incident == "muet":
            del self._entree[debut_reponse:]
        elif incident == "somme":
            self._entree[-1] ^= 0xFF
        elif incident == "tronque":
            del self._entree[-2:]
        elif incident == "echo":
            self._entree[avant] ^= 0xFF
        return n


def trace_incidents():
    """Session sur le profil libre avec incidents, perte de session et réouverture.

    Écritures 1 à 4 : ouverture ; 5 : défauts ; puis un cycle de 10 lectures
    dans l'ordre de td5.donnees.REQUETES (6 à 15, 16 à 25...).
    """
    perturbations = {
        6: "somme",      # régime, 1er cycle
        10: "tronque",   # pression collecteur et débit d'air, 1er cycle
        12: "echo",      # pédale d'accélérateur, 1er cycle
        14: "muet", 15: "muet", 16: "muet",  # écart de régime, équilibrage, régime : session perdue, puis rouverte
    }
    port = PortPerturbe(perturbations)
    arret = threading.Event()
    with ouvrir_trace("simulateur-incidents.jsonl", "simulateur (libre, incidents)") as t:
        acquisition = Acquisition(port, lambda seed: 0, t, source="simulateur", intervalle=0, max_erreurs=3,
                                  reouvrir=True, delai_reouverture=0, periode_defauts=60.0)

        def publier(type_, _donnees):
            if type_ == "mesures" and port.ecritures >= 30:
                arret.set()

        acquisition.executer(publier, arret)
        t.info("fin")


if __name__ == "__main__":
    emulateur()
    trace_incidents()
    for chemin in sorted(DOSSIER.glob("*.jsonl")):
        _, echanges = trace.lire(chemin)
        erreurs = sum(1 for e in echanges if e["sens"] == "erreur")
        print(f"{chemin.name} : {len(echanges)} lignes, {erreurs} erreurs")
