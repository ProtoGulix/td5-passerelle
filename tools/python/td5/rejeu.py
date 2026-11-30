# SPDX-License-Identifier: GPL-3.0-or-later
"""Rejeu d'une trace dans l'application web, au rythme où elle a été enregistrée.

Remplace l'acquisition pour ``td5 serveur --rejeu`` : les événements publiés
suivent le format de docs/api.md, comme ceux d'une session en direct.
Les horodatages publiés sont ceux du rejeu ; l'heure d'origine est donnée
dans ``t_trace``.
"""

import threading
from pathlib import Path

from .donnees import PAR_IDENT
from .lecture_trace import evenements
from .trace import horodatage


class Rejeu:
    def __init__(self, chemin, *, vitesse=1.0, boucle=False):
        self.chemin = Path(chemin)
        self.vitesse = vitesse
        self.boucle = boucle
        self.meta, self.evenements = evenements(self.chemin)
        self.etat = {
            "session": "fermee",
            "erreur": None,
            "source": f"rejeu : {self.chemin.name}",
            "ecu": self.meta.get("ecu"),
            "cycles": 0,
            "erreurs": 0,
            "depuis": horodatage(),
        }

    def _changer(self, publier, session, erreur=None):
        self.etat.update(session=session, erreur=erreur, depuis=horodatage())
        publier("etat", dict(self.etat))

    def executer(self, publier, arret=None):
        arret = arret or threading.Event()
        self._changer(publier, "fermee")
        while not arret.is_set():
            precedent = None
            for t, type_, donnees in self.evenements:
                if precedent is not None and arret.wait(max(0.0, (t - precedent).total_seconds()) / self.vitesse):
                    return
                precedent = t
                if type_ == "ouverture":
                    self._changer(publier, "ouverte")
                elif type_ == "erreur":
                    self.etat["erreurs"] += 1
                    self._changer(publier, "erreur", donnees)
                elif type_ == "mesures":
                    self.etat["cycles"] += 1
                    publier("mesures", {
                        "t": horodatage(), "t_trace": t.isoformat(timespec="milliseconds"),
                        "cycle": self.etat["cycles"], "erreurs": self.etat["erreurs"],
                        "valeurs": {i: {"nom": PAR_IDENT[i].nom, "valeur": v, "unite": PAR_IDENT[i].unite}
                                    for i, v in donnees.items()},
                    })
                elif type_ == "defauts":
                    publier("defauts", {"t": horodatage(), "disponible": True, "erreur": None, "defauts": donnees})
            self._changer(publier, "fermee")
            if not self.boucle:
                return
