# SPDX-License-Identifier: GPL-3.0-or-later
"""Ouverture d'une session de diagnostic en lecture seule.

Séquence (docs/protocole-td5.md) : initialisation rapide, StartCommunication,
StartDiagnosticSession, demande de seed, envoi de la clé.
"""

from . import defauts, donnees, liste_blanche
from .kline import ErreurKLine, LigneK, attendre

#: Pause entre les étapes de l'ouverture, valeur d'Ekaitza_Itzali (main.py).
DELAI_ETAPES = 0.100


class Session:
    def __init__(self, ligne: LigneK, generer_cle):
        self.ligne = ligne
        self.generer_cle = generer_cle
        self.seed = None

    def ouvrir(self):
        self.ligne.init_rapide()
        self.ligne.echanger(liste_blanche.START_COMMUNICATION)
        attendre(DELAI_ETAPES)
        self.ligne.echanger(liste_blanche.START_DIAGNOSTIC_SESSION)
        attendre(DELAI_ETAPES)
        reponse = self.ligne.echanger(liste_blanche.DEMANDE_SEED)
        # 04 67 01 ss ss cs
        self.seed = (reponse[3] << 8) | reponse[4]
        attendre(DELAI_ETAPES)
        cle = self.generer_cle(self.seed)
        self.ligne.echanger(liste_blanche.trame_envoi_cle(cle))
        if self.ligne.trace:
            self.ligne.trace.info("session ouverte")

    def lire(self, requete):
        """Envoie une requête de td5.donnees.REQUETES et renvoie les valeurs décodées
        de ses mesures, par identifiant."""
        reponse = self.ligne.echanger(requete)
        try:
            return donnees.decoder(requete, reponse)
        except ValueError as e:
            raise ErreurKLine(f"réponse invalide : {e}") from None

    def lire_defauts(self):
        """Lit la carte des défauts (``02 21 3B``) et renvoie la liste décodée."""
        reponse = self.ligne.echanger(liste_blanche.LECTURE_DEFAUTS)
        try:
            return defauts.decoder(reponse)
        except ValueError as e:
            raise ErreurKLine(f"réponse aux défauts invalide : {e}") from None
