# SPDX-License-Identifier: GPL-3.0-or-later
"""Relecture d'une trace : cycles de mesures et lectures de défauts décodés.

Sert à l'export CSV (``td5 csv``), au rejeu dans l'application
(``td5 serveur --rejeu``) et à l'export CSV de la session en cours.
"""

import csv
import io
from datetime import datetime

from . import defauts, donnees, liste_blanche, trace
from .trames import depuis_hex


def _requete(trame: bytes) -> bytes:
    """Requête sans sa somme de contrôle."""
    return bytes(trame[:-1])


def evenements(chemin):
    """Événements décodés d'une trace, dans l'ordre : ``(t, type, données)``.

    * ``("ouverture", None)`` à chaque StartCommunication ;
    * ``("mesures", {ident: valeur ou None})`` à chaque cycle de lecture ;
    * ``("defauts", liste)`` à chaque lecture des défauts réussie ;
    * ``("erreur", message)`` à chaque session interrompue.

    Un cycle commence quand une requête de lecture déjà vue dans le cycle en
    cours revient. Une lecture en échec laisse ses mesures à None.
    """
    meta, lignes = trace.lire(chemin)
    sortie = []
    cycle, vues, t_cycle = {}, set(), None
    en_attente = None  # (t, requête) d'une ligne tx sans issue encore

    def clore_cycle():
        nonlocal cycle, vues, t_cycle
        if vues:
            sortie.append((t_cycle, "mesures", {m.ident: cycle.get(m.ident) for m in donnees.MESURES}))
        cycle, vues, t_cycle = {}, set(), None

    for ligne in lignes:
        t = datetime.fromisoformat(ligne["t"])
        octets = depuis_hex(ligne["hex"]) if ligne["hex"] else b""
        if ligne["sens"] == "tx":
            requete = _requete(octets)
            if requete == liste_blanche.START_COMMUNICATION:
                clore_cycle()
                sortie.append((t, "ouverture", None))
            elif requete in donnees.REQUETES:
                if requete in vues:
                    clore_cycle()
                vues.add(requete)
                t_cycle = t_cycle or t
            en_attente = (t, requete)
        elif ligne["sens"] == "rx" and en_attente:
            _, requete = en_attente
            en_attente = None
            if requete in donnees.REQUETES:
                try:
                    cycle.update(donnees.decoder(requete, octets))
                except ValueError:
                    pass
            elif requete == liste_blanche.LECTURE_DEFAUTS:
                try:
                    sortie.append((t, "defauts", defauts.decoder(octets)))
                except ValueError:
                    pass
        elif ligne["sens"] == "erreur":
            if ligne.get("code") == "session_interrompue":
                clore_cycle()
                sortie.append((t, "erreur", ligne["etiquette"]))
            else:
                en_attente = None
    clore_cycle()
    return meta, sortie


def cycles(chemin):
    """Cycles de mesures d'une trace : liste de ``(t, {ident: valeur})``."""
    _, liste = evenements(chemin)
    return [(t, valeurs) for t, type_, valeurs in liste if type_ == "mesures"]


def ecrire_csv(lignes, sortie, *, virgule_decimale=True):
    """Écrit des cycles ``(t, {ident: valeur})`` en CSV.

    Séparateur ``;``, une colonne par mesure de docs/donnees/mesures-td5.csv,
    unité dans l'en-tête. Avec ``virgule_decimale``, les nombres utilisent la
    virgule, pour un tableur réglé en français.
    """
    ecrivain = csv.writer(sortie, delimiter=";", lineterminator="\n")
    ecrivain.writerow(["heure"] + [f"{m.nom} ({m.unite})" if m.unite else m.nom for m in donnees.MESURES])
    for t, valeurs in lignes:
        cellules = [t.isoformat(timespec="milliseconds")]
        for m in donnees.MESURES:
            texte = "" if valeurs.get(m.ident) is None else m.formater(valeurs[m.ident])
            cellules.append(texte.replace(".", ",") if virgule_decimale else texte)
        ecrivain.writerow(cellules)


def csv_texte(lignes, **options) -> str:
    tampon = io.StringIO()
    ecrire_csv(lignes, tampon, **options)
    return tampon.getvalue()
