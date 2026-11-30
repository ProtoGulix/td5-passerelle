# SPDX-License-Identifier: GPL-3.0-or-later
"""Ligne de commande : ``python -m td5 <commande>``.

* ``ports``    : liste les ports série et repère les câbles FTDI.
* ``lire``     : ouvre une session en lecture seule, affiche les données et enregistre la trace.
* ``verifier`` : contrôle le format d'une ou plusieurs traces.
* ``cle``      : vérifie un générateur de clé sur le couple seed / clé connu.
"""

import argparse
import sys
import time
from datetime import datetime
from pathlib import Path

from . import __version__, cle, trace
from .donnees import LECTURES
from .kline import DEBIT, ErreurKLine, LigneK, ReponseNegative
from .session import Session

OUTIL = "td5-outils"
ID_FTDI_FT232R = (0x0403, 0x6001)
IDS_CH340 = {(0x1A86, 0x7523), (0x1A86, 0x5523)}


def _ports_serie():
    from serial.tools import list_ports
    return list(list_ports.comports())


def _identifiant(p):
    return f"{p.vid:04X}:{p.pid:04X}" if p.vid is not None else "inconnu"


def commande_ports(args):
    ports = _ports_serie()
    if not ports:
        print("Aucun port série détecté.")
        return 1
    for p in ports:
        remarque = ""
        if (p.vid, p.pid) == ID_FTDI_FT232R:
            remarque = "  <- FTDI FT232R : câble attendu"
        elif (p.vid, p.pid) in IDS_CH340:
            remarque = "  <- CH340 : à éviter sur la K-line"
        print(f"{p.device:8} {_identifiant(p):10} {p.description}{remarque}")
    return 0


def _nom_trace(ecu):
    horodatage = datetime.now().strftime("%Y-%m-%d_%H%M%S")
    return f"{horodatage}_{ecu or 'inconnu'}_lecture.jsonl"


def _ouvrir_port(args):
    """Renvoie (port, nom du port, puce USB)."""
    if args.simulateur:
        from .simulateur import PortSimule
        port = PortSimule(args.simulateur)
        return port, port.port, "aucune (simulateur)"
    import serial
    puce = "inconnue"
    for p in _ports_serie():
        if p.device.upper() == args.port.upper():
            puce = f"{p.description} {_identifiant(p)}"
    port = serial.Serial(args.port, DEBIT, timeout=0.5)
    return port, args.port, puce


def commande_lire(args):
    if args.simulateur:
        generer = cle.charger(args.cle) if args.cle else (lambda seed: 0)
    else:
        if not args.cle:
            print("Erreur : --cle est obligatoire sur un vrai calculateur (voir tools/python/README.md).", file=sys.stderr)
            return 2
        try:
            generer = cle.charger(args.cle)
        except cle.GenerateurCleInvalide as e:
            print(f"Erreur : {e}", file=sys.stderr)
            return 2

    port, nom_port, puce = _ouvrir_port(args)
    chemin = Path(args.sortie) if args.sortie else Path(_nom_trace(args.ecu))
    stats = {"cycles": 0, "erreurs": 0}
    debut = time.monotonic()
    code = 0

    with trace.Trace(chemin, outil=OUTIL, version_outil=__version__, port=nom_port, puce_usb=puce, ecu=args.ecu) as t:
        ligne = LigneK(port, t)
        session = Session(ligne, generer)
        print(f"Trace : {chemin}")
        try:
            session.ouvrir()
            print(f"Session ouverte (seed {session.seed:04X}). Ctrl+C pour arrêter.")
            erreurs_suivies = 0
            while args.duree is None or time.monotonic() - debut < args.duree:
                debut_cycle = time.monotonic()
                valeurs = []
                for lecture in LECTURES:
                    try:
                        valeur = session.lire(lecture)
                        valeurs.append(f"{lecture.nom} {lecture.format.format(valeur)} {lecture.unite}")
                        erreurs_suivies = 0
                    except ErreurKLine as e:
                        stats["erreurs"] += 1
                        erreurs_suivies += 1
                        valeurs.append(f"{lecture.nom} ?")
                        if erreurs_suivies >= args.max_erreurs:
                            raise ErreurKLine(f"{erreurs_suivies} erreurs consécutives, dernière : {e}") from e
                stats["cycles"] += 1
                ecoule = int(time.monotonic() - debut)
                print(f"\r[{ecoule // 60:02d}:{ecoule % 60:02d}] " + " | ".join(valeurs) + "   ", end="", flush=True)
                reste = args.intervalle - (time.monotonic() - debut_cycle)
                if reste > 0:
                    time.sleep(reste)
        except KeyboardInterrupt:
            t.info("arrêt demandé par l'utilisateur")
        except ErreurKLine as e:
            t.erreur(f"session interrompue : {e}")
            print(f"\nSession interrompue : {e}", file=sys.stderr)
            if isinstance(e, ReponseNegative) and e.service_refuse == 0x27 and e.code == 0x35:
                print("Clé refusée : vérifiez le générateur avec « python -m td5 cle --cle ... ».", file=sys.stderr)
            code = 1
        finally:
            duree = time.monotonic() - debut
            t.info(f"fin : {stats['cycles']} cycles, {stats['erreurs']} erreurs, {duree:.0f} s")
            port.close()

    print(f"\nFin : {stats['cycles']} cycles, {stats['erreurs']} erreurs, {duree:.0f} s. Trace : {chemin}")
    return code


def commande_verifier(args):
    code = 0
    for chemin in args.traces:
        try:
            meta, echanges = trace.lire(chemin)
        except (OSError, ValueError) as e:
            print(f"{chemin} : NON CONFORME, {e}")
            code = 1
            continue
        compte = {s: sum(1 for e in echanges if e["sens"] == s) for s in trace.SENS}
        detail = ", ".join(f"{n} {s}" for s, n in compte.items())
        print(f"{chemin} : conforme (format {meta['format']}, {meta['outil']} {meta['version_outil']}, ECU {meta['ecu'] or 'inconnu'}) : {detail}")
    return code


def commande_cle(args):
    from .simulateur import CLE_EMULATEUR, SEED_EMULATEUR
    try:
        obtenue = cle.charger(args.cle)(SEED_EMULATEUR)
    except Exception as e:  # fichier fourni par l'utilisateur : toute erreur est rapportée
        print(f"Générateur inutilisable : {e}")
        return 1
    if obtenue == CLE_EMULATEUR:
        print(f"Correct : seed {SEED_EMULATEUR:04X} -> clé {obtenue:04X}.")
        return 0
    print(f"Incorrect : seed {SEED_EMULATEUR:04X} -> clé {obtenue:04X}, attendu {CLE_EMULATEUR:04X}.")
    return 1


def main(argv=None):
    analyseur = argparse.ArgumentParser(prog="td5", description="Outils de prototypage Td5 Passerelle (lecture seule).")
    analyseur.add_argument("--version", action="version", version=f"%(prog)s {__version__}")
    sous = analyseur.add_subparsers(dest="commande", required=True)

    sous.add_parser("ports", help="lister les ports série et repérer les câbles FTDI").set_defaults(fonction=commande_ports)

    lire = sous.add_parser("lire", help="ouvrir une session en lecture seule et enregistrer la trace")
    source = lire.add_mutually_exclusive_group(required=True)
    source.add_argument("--port", help="port série du câble K-line, par exemple COM5")
    source.add_argument("--simulateur", nargs="?", const="libre", choices=("libre", "emulateur"),
                        help="calculateur simulé : libre (valeurs inventées, toute clé acceptée, par défaut) "
                             "ou emulateur (réponses relevées sur un calculateur de banc, clé vérifiée)")
    lire.add_argument("--cle", help="fichier Python définissant generer_cle(seed), hors du dépôt")
    lire.add_argument("--ecu", help="référence du calculateur, reportée dans la trace")
    lire.add_argument("--sortie", help="chemin du fichier de trace (par défaut : nom horodaté dans le dossier courant)")
    lire.add_argument("--duree", type=float, help="durée en secondes (par défaut : jusqu'à Ctrl+C)")
    lire.add_argument("--intervalle", type=float, default=0.5, help="secondes entre deux cycles de lecture (défaut 0,5)")
    lire.add_argument("--max-erreurs", type=int, default=5, help="erreurs consécutives avant arrêt (défaut 5)")
    lire.set_defaults(fonction=commande_lire)

    verifier = sous.add_parser("verifier", help="contrôler le format de traces")
    verifier.add_argument("traces", nargs="+")
    verifier.set_defaults(fonction=commande_verifier)

    verif_cle = sous.add_parser("cle", help="vérifier un générateur de clé sur le couple seed / clé connu")
    verif_cle.add_argument("--cle", required=True, help="fichier Python définissant generer_cle(seed)")
    verif_cle.set_defaults(fonction=commande_cle)

    args = analyseur.parse_args(argv)
    return args.fonction(args)


if __name__ == "__main__":
    sys.exit(main())
