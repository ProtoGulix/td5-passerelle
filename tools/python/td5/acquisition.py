# SPDX-License-Identifier: GPL-3.0-or-later
"""Boucle d'acquisition : ouvre la session, lit en continu et publie les événements.

Utilisée par la commande ``lire`` (affichage dans le terminal) et par la
commande ``serveur`` (application web). Les événements publiés suivent le
format de docs/api.md :

* ``("etat", dict)`` à chaque changement d'état de la session ;
* ``("mesures", dict)`` à chaque cycle de lecture ;
* ``("defauts", dict)`` à chaque lecture des défauts.
"""

import threading
import time

from .donnees import MESURES, REQUETES, mesures_de
from .kline import ErreurKLine, LigneK, ReponseNegative
from .session import Session
from .trace import horodatage

FERMEE, OUVERTURE, OUVERTE, ERREUR = "fermee", "ouverture", "ouverte", "erreur"


class Acquisition:
    def __init__(self, port, generer_cle, trace=None, *, source, ecu=None, intervalle=0.5,
                 max_erreurs=5, reouvrir=False, delai_reouverture=2.0, periode_defauts=10.0, essais_ouverture=3):
        """``reouvrir`` : après une session perdue, attendre ``delai_reouverture``
        puis rouvrir la session, au lieu de s'arrêter. ``periode_defauts`` : secondes
        entre deux lectures des défauts (``None`` pour ne pas les lire)."""
        self.session = Session(LigneK(port, trace), generer_cle, ecu)
        self.essais_ouverture = essais_ouverture
        self.trace = trace
        self.intervalle = intervalle
        self.max_erreurs = max_erreurs
        self.reouvrir = reouvrir
        self.delai_reouverture = delai_reouverture
        self.periode_defauts = periode_defauts
        self.derniere_erreur = None
        self.etat = {
            "session": FERMEE,
            "erreur": None,
            "source": source,
            "ecu": ecu,
            "cycles": 0,
            "erreurs": 0,
            "depuis": horodatage(),
        }

    def _changer(self, publier, session, erreur=None):
        self.etat.update(session=session, erreur=erreur, depuis=horodatage())
        publier("etat", dict(self.etat))

    def executer(self, publier, arret=None, duree=None):
        """Tourne jusqu'à ``arret`` (threading.Event), la fin de ``duree`` (secondes)
        ou une session perdue sans réouverture. Renvoie 0, ou 1 après une erreur."""
        arret = arret or threading.Event()
        debut = time.monotonic()

        def termine():
            return arret.is_set() or (duree is not None and time.monotonic() - debut >= duree)

        while not termine():
            try:
                self._changer(publier, OUVERTURE)
                self.session.ouvrir(self.essais_ouverture)
                self._changer(publier, OUVERTE)
                self._lire_en_continu(publier, termine)
            except ErreurKLine as e:
                self.derniere_erreur = e
                if self.trace:
                    self.trace.erreur(f"session interrompue : {e}", code="session_interrompue")
                self._changer(publier, ERREUR, str(e))
                if not self.reouvrir:
                    return 1
                arret.wait(self.delai_reouverture)
        self._changer(publier, FERMEE)
        return 0

    def _lire_defauts(self, publier):
        """Lit les défauts et publie le résultat. Renvoie l'erreur éventuelle, sauf
        une réponse négative : le calculateur refuse alors la lecture, la session tient."""
        try:
            liste = self.session.lire_defauts()
        except ReponseNegative as e:
            publier("defauts", {"t": horodatage(), "disponible": False, "erreur": str(e), "defauts": []})
            return None
        except ErreurKLine as e:
            return e
        publier("defauts", {"t": horodatage(), "disponible": True, "erreur": None, "defauts": liste})
        return None

    def _lire_en_continu(self, publier, termine):
        erreurs_suivies = 0
        prochains_defauts = time.monotonic()
        while not termine():
            debut_cycle = time.monotonic()
            if self.periode_defauts is not None and debut_cycle >= prochains_defauts:
                prochains_defauts = debut_cycle + self.periode_defauts
                e = self._lire_defauts(publier)
                if e:
                    self.etat["erreurs"] += 1
                    erreurs_suivies += 1
                    if erreurs_suivies >= self.max_erreurs:
                        raise ErreurKLine(f"{erreurs_suivies} erreurs consécutives, dernière : {e}") from e
            lues = {}
            for requete in REQUETES:
                try:
                    lues.update(self.session.lire(requete))
                    erreurs_suivies = 0
                except ReponseNegative:
                    pass  # requête refusée par ce calculateur : ses mesures restent vides
                except ErreurKLine as e:
                    self.etat["erreurs"] += 1
                    erreurs_suivies += 1
                    if erreurs_suivies >= self.max_erreurs:
                        raise ErreurKLine(f"{erreurs_suivies} erreurs consécutives, dernière : {e}") from e
            valeurs = {m.ident: {"nom": m.nom, "valeur": lues.get(m.ident), "unite": m.unite} for m in MESURES}
            self.etat["cycles"] += 1
            publier("mesures", {"t": horodatage(), "cycle": self.etat["cycles"], "erreurs": self.etat["erreurs"],
                               "valeurs": valeurs})
            reste = self.intervalle - (time.monotonic() - debut_cycle)
            if reste > 0:
                time.sleep(reste)
