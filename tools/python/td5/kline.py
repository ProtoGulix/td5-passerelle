# SPDX-License-Identifier: GPL-3.0-or-later
"""Dialogue sur la K-line : initialisation rapide et échange requête / réponse.

Faits de protocole utilisés (docs/protocole-td5.md) :

* 10400 bauds, initialisation rapide 25 ms bas puis 25 ms haut (ISO 14230) ;
* somme de contrôle modulo 256 en dernier octet ;
* l'écho de la requête est relu avant la réponse.

L'impulsion basse est produite de deux façons :

* ``break`` : état « break » du port série ;
* ``octet`` : un octet 0x00 émis à 360 bauds (9 bits bas, soit 25 ms).

Le projet discovery2-diag rapporte que sous Windows, avec un FT232R, la seconde
a réveillé un Td5 (essai « break » non concluant), et que sous Linux le pilote
FTDI ne descend pas à 360 bauds. Le port porte la liste ``impulsions`` des
méthodes à essayer tour à tour ; sans elle, seul ``break`` est utilisé.

Le port est un objet compatible pyserial : ``write``, ``read``, ``flush``,
``baudrate``, ``reset_input_buffer`` et ``break_condition``.
"""

import time

from . import liste_blanche
from .trames import TrameInvalide, avec_somme, longueur_totale, service, somme_valide

DEBIT = 10400
REPOS_AVANT_INIT = 0.300    # ligne au repos avant l'impulsion (ISO 14230, W5)
IMPULSION_BAS = 0.025
IMPULSION_HAUT = 0.025
DEBIT_IMPULSION = 360
#: Marge après l'octet d'impulsion : sous Windows, flush() rend la main avant son émission.
MARGE_IMPULSION = 0.004
DELAI_ENTRE_TRAMES = 0.010  # délai avant chaque requête, valeur d'Ekaitza_Itzali (main.py)
SERVICE_REPONSE_NEGATIVE = 0x7F


class ErreurKLine(IOError):
    """Échec d'un échange : pas de réponse, écho faux, trame invalide.

    ``code`` : nature de l'erreur (traces/FORMAT.md), s'il est connu."""

    code = None


class ReponseNegative(ErreurKLine):
    """Le calculateur a répondu ``7F <service> <code>``."""

    def __init__(self, service_refuse, code, trame):
        super().__init__(f"réponse négative au service {service_refuse:02X}, code {code:02X}")
        self.service_refuse = service_refuse
        self.code = code
        self.trame = trame


def attendre(duree: float):
    """Attente précise à la milliseconde : time.sleep seul est trop grossier sous Windows."""
    fin = time.perf_counter() + duree
    while True:
        reste = fin - time.perf_counter()
        if reste <= 0:
            return
        if reste > 0.003:
            time.sleep(reste - 0.002)


class LigneK:
    def __init__(self, port, trace=None):
        self.port = port
        self.trace = trace
        self._essais_init = 0

    def _erreur(self, code, message, octets=b""):
        if self.trace:
            self.trace.erreur(message, octets, code)
        erreur = ErreurKLine(message)
        erreur.code = code
        return erreur

    def init_rapide(self):
        """Impulsion d'initialisation rapide : 25 ms bas, 25 ms haut. Chaque appel
        passe à la méthode suivante de ``port.impulsions``."""
        methodes = getattr(self.port, "impulsions", ("break",))
        methode = methodes[self._essais_init % len(methodes)]
        self._essais_init += 1
        if self.trace:
            self.trace.info(f"initialisation rapide (impulsion : {methode})")
        self.port.break_condition = False
        attendre(REPOS_AVANT_INIT)
        if methode == "octet":
            self._impulsion_octet()
        else:
            self.port.break_condition = True
            attendre(IMPULSION_BAS)
            self.port.break_condition = False
            attendre(IMPULSION_HAUT)
        self.port.reset_input_buffer()

    def _impulsion_octet(self):
        debit = self.port.baudrate
        try:
            self.port.baudrate = DEBIT_IMPULSION
            self.port.write(b"\x00")
            self.port.flush()
            attendre(10 / DEBIT_IMPULSION + MARGE_IMPULSION)
        finally:
            self.port.baudrate = debit
        self.port.reset_input_buffer()  # écho de l'octet d'impulsion
        # La ligne est déjà haute depuis la marge.
        attendre(IMPULSION_HAUT - MARGE_IMPULSION)

    def echanger(self, requete: bytes) -> bytes:
        """Envoie une requête de la liste blanche et renvoie la réponse complète.

        ``requete`` est donnée sans somme de contrôle. La réponse renvoyée
        contient sa somme de contrôle, déjà vérifiée.
        """
        etiquette = liste_blanche.verifier(requete)  # lève TrameInterdite avant tout envoi
        trame = avec_somme(requete)
        # Le contenu de la mémoire (VIN, antidémarrage) n'entre jamais dans la trace.
        memoire = liste_blanche.est_lecture_memoire(bytes(requete))
        visibles = 3 if memoire else None

        attendre(DELAI_ENTRE_TRAMES)
        self.port.reset_input_buffer()
        self.port.write(trame)
        if self.trace:
            self.trace.tx(trame, etiquette)

        echo = self.port.read(len(trame))
        if echo != trame:
            raise self._erreur("echo_incorrect", f"écho incorrect pour {etiquette}", echo[:visibles])

        entete = self.port.read(1)
        if not entete:
            raise self._erreur("pas_de_reponse", f"pas de réponse à {etiquette}")
        if entete == b"\x00":
            # 00, longueur, données, somme : réponses longues à la lecture mémoire
            entete += self.port.read(1)
            if len(entete) != 2 or entete[1] == 0:
                raise self._erreur("reponse_invalide", f"réponse à {etiquette} : longueur nulle", entete)
            total = entete[1] + 3
        else:
            try:
                total = longueur_totale(entete[0])
            except TrameInvalide as e:
                raise self._erreur("reponse_invalide", f"réponse à {etiquette} : {e}", entete) from None
        reponse = entete + self.port.read(total - len(entete))
        if len(reponse) != total:
            raise self._erreur("reponse_incomplete", f"réponse incomplète à {etiquette}", reponse[:visibles])
        if not somme_valide(reponse):
            raise self._erreur("somme_fausse", f"somme de contrôle fausse dans la réponse à {etiquette}",
                               reponse[:visibles])
        if self.trace:
            if memoire and service(reponse) != SERVICE_REPONSE_NEGATIVE:
                entete_hex = reponse[:3].hex(" ").upper()
                self.trace.info(f"réponse de {total} octets ({entete_hex} ...), données non enregistrées")
            else:
                self.trace.rx(reponse, f"Réponse : {etiquette}")

        if service(reponse) == SERVICE_REPONSE_NEGATIVE:
            raise ReponseNegative(reponse[-3], reponse[-2], reponse)
        if service(reponse) != service(trame) + 0x40:
            raise self._erreur("service_inattendu", f"service inattendu dans la réponse à {etiquette}", reponse[:visibles])
        return reponse
