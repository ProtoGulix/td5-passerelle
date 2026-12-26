# SPDX-License-Identifier: GPL-3.0-or-later
"""Ouverture d'une session de diagnostic en lecture seule.

Séquence (docs/protocole-td5.md) : initialisation rapide, StartCommunication,
StartDiagnosticSession, demande de seed, envoi de la clé.
"""

from . import defauts, donnees, liste_blanche
from .kline import ErreurKLine, LigneK, ReponseNegative, attendre

#: Pause entre les étapes de l'ouverture, valeur d'Ekaitza_Itzali (main.py).
DELAI_ETAPES = 0.100
#: Pause avant un nouvel essai d'ouverture : au-delà des 5 s après lesquelles
#: l'émulateur de référence abandonne une session.
DELAI_NOUVEL_ESSAI = 6.0


class Session:
    def __init__(self, ligne: LigneK, generer_cle, ecu=None):
        self.ecu = ecu
        self.ligne = ligne
        self.generer_cle = generer_cle
        self.seed = None

    def ouvrir(self, essais=1):
        """Ouvre la session, en ``essais`` tentatives au plus. Une réponse négative à
        l'accès sécurisé (clé refusée, par exemple) n'est jamais retentée."""
        for numero in range(1, essais + 1):
            try:
                return self._ouvrir()
            except ReponseNegative as e:
                if e.service_refuse == 0x27 or numero == essais:
                    raise
                motif = e
            except ErreurKLine as e:
                if numero == essais:
                    raise
                motif = e
            if self.ligne.trace:
                self.ligne.trace.info(f"ouverture, essai {numero} sur {essais} en échec : {motif}")
            attendre(DELAI_NOUVEL_ESSAI)

    def _ouvrir(self):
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

    def lire_memoire(self, adresse, taille):
        """Lit ``taille`` octets de la mémoire flash (``05 23``)."""
        reponse = self.ligne.echanger(liste_blanche.trame_lecture_memoire(adresse, taille))
        donnees_lues = reponse[3:-1] if reponse[0] == 0 else reponse[2:-1]
        if len(donnees_lues) != taille:
            raise ErreurKLine(f"lecture mémoire {adresse:06X} : {len(donnees_lues)} octets reçus au lieu de {taille}")
        return donnees_lues

    def lire_defauts(self):
        """Lit la carte des défauts (``02 21 3B``) et renvoie la liste décodée."""
        reponse = self.ligne.echanger(liste_blanche.LECTURE_DEFAUTS)
        try:
            return defauts.decoder(reponse, self.ecu)
        except ValueError as e:
            raise ErreurKLine(f"réponse aux défauts invalide : {e}") from None
