# SPDX-License-Identifier: GPL-3.0-or-later
"""Ligne de commande : ``python -m td5 <commande>``.

* ``ports``    : liste les ports série et repère les câbles FTDI.
* ``lire``     : ouvre une session en lecture seule, affiche les données et enregistre la trace.
* ``verifier`` : contrôle le format d'une ou plusieurs traces.
* ``cle``      : vérifie un générateur de clé sur le couple seed / clé connu.
* ``defauts``  : lit les défauts une fois.
* ``sauvegarder-carto`` : lit la cartographie en place et l'enregistre hors du dépôt.
* ``comparer-carto``    : compare une lecture avec des fichiers ``.map``.
* ``serveur``  : boîtier simulé, application web.
* ``csv``      : convertit une trace en tableau CSV.
* ``installer-cle`` : produit le générateur de clé, hors du dépôt.
"""

import argparse
import hashlib
import sys
import time
from datetime import datetime
from pathlib import Path

from . import __version__, carto, cle, trace
from .donnees import PAR_IDENT
from .acquisition import Acquisition
from .kline import DEBIT, ReponseNegative
from .installer_cle import DESTINATION, installer

OUTIL = "td5-outils"
#: Mesures affichées par la commande lire (toutes sont enregistrées dans la trace).
AFFICHAGE_LIRE = ("regime", "batterie", "liquide", "pression_collecteur", "vitesse")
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
    try:
        port = serial.Serial(args.port, DEBIT, timeout=0.5)
    except serial.SerialException as e:
        sys.exit(f"Erreur : ouverture de {args.port} impossible ({e}).\n"
                 "Vérifiez le numéro avec « python -m td5 ports » et fermez tout logiciel qui utilise ce port.")
    if sys.platform == "win32":
        port.impulsions = ("octet", "break")  # essayées en alternance (voir kline.py)
    return port, args.port, puce


def _conseil(e):
    """Piste de dépannage pour une erreur de liaison, ou None."""
    if isinstance(e, ReponseNegative):
        if e.service_refuse == 0x27 and e.code == 0x35:
            return "Clé refusée : vérifiez le générateur avec « python -m td5 cle --cle ... ». Ne relancez pas en boucle."
        return None
    if getattr(e, "code", None) == "echo_incorrect":
        return ("Pas d'écho : câble non branché à la prise OBD (le côté K-line est alimenté par la voiture), "
                "mauvais port, ou autre outil branché.")
    if getattr(e, "code", None) == "pas_de_reponse":
        return ("Le calculateur ne répond pas : contact mis, câble bien enfoncé, broche 7 de la prise. "
                "Coupez le contact 10 s avant de réessayer.")
    return None


def _generateur(args):
    """Charge le générateur de clé demandé, ou renvoie None après avoir affiché l'erreur."""
    if not args.cle:
        if args.simulateur:
            return lambda seed: 0
        print("Erreur : --cle est obligatoire sur un vrai calculateur (voir tools/python/README.md).", file=sys.stderr)
        return None
    try:
        return cle.charger(args.cle)
    except cle.GenerateurCleInvalide as e:
        print(f"Erreur : {e}", file=sys.stderr)
        return None


def commande_lire(args):
    generer = _generateur(args)
    if generer is None:
        return 2

    port, nom_port, puce = _ouvrir_port(args)
    chemin = Path(args.sortie) if args.sortie else Path(_nom_trace(args.ecu))
    debut = time.monotonic()
    code = 1

    def afficher(type_, donnees):
        if type_ == "etat" and donnees["session"] == "ouverte":
            print(f"Session ouverte (seed {acquisition.session.seed:04X}). Ctrl+C pour arrêter.")
        elif type_ == "mesures":
            ecoule = int(time.monotonic() - debut)
            valeurs = [
                f"{PAR_IDENT[i].nom} {PAR_IDENT[i].formater(donnees['valeurs'][i]['valeur'])} {PAR_IDENT[i].unite}"
                for i in AFFICHAGE_LIRE
            ]
            print(f"\r[{ecoule // 60:02d}:{ecoule % 60:02d}] " + " | ".join(valeurs) + "   ", end="", flush=True)

    with trace.Trace(chemin, outil=OUTIL, version_outil=__version__, port=nom_port, puce_usb=puce, ecu=args.ecu) as t:
        acquisition = Acquisition(port, generer, t, source=nom_port, ecu=args.ecu,
                                  intervalle=args.intervalle, max_erreurs=args.max_erreurs)
        print(f"Trace : {chemin}")
        try:
            code = acquisition.executer(afficher, duree=args.duree)
        except KeyboardInterrupt:
            t.info("arrêt demandé par l'utilisateur")
            code = 0
        finally:
            duree = time.monotonic() - debut
            etat = acquisition.etat
            t.info(f"fin : {etat['cycles']} cycles, {etat['erreurs']} erreurs, {duree:.0f} s")
            port.close()

    e = acquisition.derniere_erreur
    if code:
        print(f"\nSession interrompue : {e}", file=sys.stderr)
        conseil = _conseil(e)
        if conseil:
            print(conseil, file=sys.stderr)
    print(f"\nFin : {etat['cycles']} cycles, {etat['erreurs']} erreurs, {duree:.0f} s. Trace : {chemin}")
    return code


def commande_defauts(args):
    from .kline import ErreurKLine, LigneK
    from .session import Session

    generer = _generateur(args)
    if generer is None:
        return 2
    port, nom_port, puce = _ouvrir_port(args)
    chemin = Path(args.sortie) if args.sortie else Path(_nom_trace(args.ecu).replace("_lecture", "_defauts"))
    with trace.Trace(chemin, outil=OUTIL, version_outil=__version__, port=nom_port, puce_usb=puce, ecu=args.ecu) as t:
        session = Session(LigneK(port, t), generer, args.ecu)
        try:
            session.ouvrir(essais=3)
            liste = session.lire_defauts()
        except ErreurKLine as e:
            print(f"Lecture impossible : {e}", file=sys.stderr)
            if _conseil(e):
                print(_conseil(e), file=sys.stderr)
            print(f"Trace : {chemin}")
            return 1
        finally:
            port.close()
    if not liste:
        print("Aucun défaut signalé.")
    for d in liste:
        etat = {"memorise": "mémorisé", "present": "présent"}.get(d["etat"], "état inconnu")
        libelle = d["libelle"] or "défaut non décrit par les sources"
        reserve = f"  (à vérifier : {d['a_verifier']})" if d["a_verifier"] else ""
        print(f"{d['code']}  {etat:12} {libelle}{reserve}")
    print(f"Trace : {chemin}")
    return 0


def _verifier_destination(chemin):
    """Refuse d'écraser un fichier et crée le dossier : à faire avant de lire."""
    if chemin.exists():
        raise OSError(f"{chemin} existe déjà : choisissez un autre nom (--sortie)")
    chemin.parent.mkdir(parents=True, exist_ok=True)


def commande_sauvegarder_carto(args):
    from .kline import ErreurKLine, LigneK
    from .session import Session

    generer = _generateur(args)
    if generer is None:
        return 2
    horodatage = datetime.now().strftime("%Y-%m-%d_%H%M%S")
    simule = "_simulateur" if args.simulateur else ""
    nom = f"{horodatage}_{args.ecu or 'inconnu'}_carto{simule}.bin"
    chemin = Path(args.sortie) if args.sortie else DESTINATION.parent / "sauvegardes" / nom
    chemin_trace = chemin.with_suffix(".jsonl")
    try:
        _verifier_destination(chemin)
        _verifier_destination(chemin_trace)
    except OSError as e:
        print(f"Erreur : {e}", file=sys.stderr)
        return 2

    port, nom_port, puce = _ouvrir_port(args)
    debut = time.monotonic()
    affiche = [-1]

    def progres(lus, total):
        millieme = lus * 1000 // total
        if millieme != affiche[0]:
            affiche[0] = millieme
            ecoule = time.monotonic() - debut
            reste = int(ecoule * (total - lus) / lus)
            print(f"\rLecture : {millieme / 10:5.1f} %, reste environ {reste // 60} min {reste % 60:02d} s   ",
                  end="", flush=True)

    with trace.Trace(chemin_trace, outil=OUTIL, version_outil=__version__, port=nom_port, puce_usb=puce,
                     ecu=args.ecu) as t:
        session = Session(LigneK(port, t), generer, args.ecu)
        try:
            session.ouvrir(essais=3)
            image = carto.lire(session, lectures=1 if args.une_lecture else 2, progres=progres)
        except (ErreurKLine, KeyboardInterrupt) as e:
            interrompu = isinstance(e, KeyboardInterrupt)
            t.info(f"sauvegarde abandonnée : {'arrêt demandé' if interrompu else e}")
            print(f"\nSauvegarde abandonnée : {'arrêt demandé' if interrompu else e}", file=sys.stderr)
            if isinstance(e, ReponseNegative) and e.service_refuse == 0x23:
                print("Le calculateur refuse la lecture mémoire : envoyez la trace, ne relancez pas en boucle.",
                      file=sys.stderr)
            elif not interrompu and _conseil(e):
                print(_conseil(e), file=sys.stderr)
            print(f"Aucun fichier de carto écrit. Trace : {chemin_trace}")
            return 1
        finally:
            port.close()

        empreinte = hashlib.sha256(image).hexdigest()
        with open(chemin, "xb") as f:
            f.write(image)
        t.info(f"sauvegarde terminée : {len(image)} octets, sha256 {empreinte}")

    print(f"\nSauvegarde : {chemin} ({len(image)} octets, {time.monotonic() - debut:.0f} s)")
    print(f"sha256     : {empreinte}")
    print(f"Carburant  : {carto.nom_carburant(image) or 'nom illisible'}")
    if carto.somme_carburant_juste(image):
        print("Somme carburant du calculateur : juste.")
    else:
        print("Somme carburant du calculateur : FAUSSE. Soit la lecture est mauvaise, soit la carto en place a été\n"
              "modifiée sans recalcul. Comparez avec « comparer-carto » et refaites une lecture.")
    print("Ce fichier contient le VIN et le codage antidémarrage : gardez-le hors du dépôt et ne le publiez pas.")
    print(f"Trace (sans le contenu lu) : {chemin_trace}")
    return 0


def commande_comparer_carto(args):
    try:
        image = Path(args.lecture).read_bytes()
        references = [(nom, Path(nom).read_bytes()) for nom in args.map]
        resultats = [(nom, carto.comparer(image, contenu)) for nom, contenu in references]
    except (OSError, ValueError) as e:
        print(f"Erreur : {e}", file=sys.stderr)
        return 2
    identique = False
    for nom, resultat in resultats:
        print(f"{nom} :")
        for partie, adresses in resultat.items():
            if not adresses:
                print(f"  {partie:10} identique")
            else:
                debut = ", ".join(f"{a:06X}" for a in adresses[:5])
                print(f"  {partie:10} {len(adresses)} octets différents (premiers : {debut})")
        identique = identique or not any(resultat.values())
    print("Mots de vérification et de correction non comparés.")
    return 0 if identique else 1


def commande_csv(args):
    from .lecture_trace import cycles, ecrire_csv

    try:
        lignes = cycles(args.trace)
    except (OSError, ValueError) as e:
        print(f"Erreur : {e}", file=sys.stderr)
        return 1
    sortie = Path(args.sortie) if args.sortie else Path(args.trace).with_suffix(".csv")
    with open(sortie, "w", encoding="utf-8-sig", newline="") as f:
        ecrire_csv(lignes, f, virgule_decimale=not args.point)
    print(f"{len(lignes)} cycles écrits dans {sortie}")
    return 0


def _servir(args, dossier_app, executer, diffuseur, arret, trace_ouverte=None):
    """Lance l'acquisition (ou le rejeu) dans un fil et sert l'application jusqu'à Ctrl+C."""
    import threading

    from .serveur import creer_serveur

    fil = threading.Thread(target=executer, args=(diffuseur.publier, arret), daemon=True)
    serveur = creer_serveur(args.hote, args.port_http, dossier_app, diffuseur)
    fil.start()
    print(f"Application : http://{'localhost' if args.hote in ('127.0.0.1', 'localhost') else args.hote}:{args.port_http}/")
    try:
        serveur.serve_forever()
    except KeyboardInterrupt:
        if trace_ouverte:
            trace_ouverte.info("arrêt demandé par l'utilisateur")
    finally:
        arret.set()
        fil.join(timeout=5)
        serveur.server_close()


def commande_serveur(args):
    import threading

    from .serveur import Diffuseur

    dossier_app = Path(args.app) if args.app else Path(__file__).resolve().parents[3] / "app"
    if not (dossier_app / "index.html").is_file():
        print(f"Erreur : application introuvable dans {dossier_app} (option --app).", file=sys.stderr)
        return 2

    if args.rejeu:
        from .rejeu import Rejeu
        try:
            rejeu = Rejeu(args.rejeu, vitesse=args.vitesse, boucle=args.boucle)
        except (OSError, ValueError) as e:
            print(f"Erreur : {e}", file=sys.stderr)
            return 2
        print(f"Rejeu de {args.rejeu} : {sum(1 for e in rejeu.evenements if e[1] == 'mesures')} cycles. Ctrl+C pour arrêter.")
        _servir(args, dossier_app, rejeu.executer, Diffuseur(), threading.Event())
        return 0

    generer = _generateur(args)
    if generer is None:
        return 2

    port, nom_port, puce = _ouvrir_port(args)
    chemin = Path(args.sortie) if args.sortie else Path(_nom_trace(args.ecu))
    diffuseur = Diffuseur()
    arret = threading.Event()
    with trace.Trace(chemin, outil=OUTIL, version_outil=__version__, port=nom_port, puce_usb=puce, ecu=args.ecu) as t:
        acquisition = Acquisition(port, generer, t, source=nom_port, ecu=args.ecu, intervalle=args.intervalle,
                                  max_erreurs=args.max_erreurs, reouvrir=True)
        print(f"Source : {nom_port}. Trace : {chemin}. Ctrl+C pour arrêter.")
        try:
            _servir(args, dossier_app, acquisition.executer, diffuseur, arret, t)
        finally:
            port.close()
    return 0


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


def commande_installer_cle(args):
    try:
        chemin = installer(args.sortie)
    except (OSError, ValueError) as e:
        print(f"Erreur : {e}", file=sys.stderr)
        return 1
    print(f"Générateur de clé écrit et vérifié : {chemin}")
    return 0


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

    lire_defauts = sous.add_parser("defauts", help="ouvrir une session et lire les défauts une fois")
    source = lire_defauts.add_mutually_exclusive_group(required=True)
    source.add_argument("--port", help="port série du câble K-line, par exemple COM5")
    source.add_argument("--simulateur", nargs="?", const="libre", choices=("libre", "emulateur"),
                        help="calculateur simulé : libre (par défaut) ou emulateur")
    lire_defauts.add_argument("--cle", help="fichier Python définissant generer_cle(seed), hors du dépôt")
    lire_defauts.add_argument("--ecu", help="référence du calculateur, reportée dans la trace")
    lire_defauts.add_argument("--sortie", help="chemin du fichier de trace")
    lire_defauts.set_defaults(fonction=commande_defauts)

    sauver = sous.add_parser("sauvegarder-carto", help="lire la cartographie en place et l'enregistrer (lecture seule)")
    source = sauver.add_mutually_exclusive_group(required=True)
    source.add_argument("--port", help="port série du câble K-line, par exemple COM5")
    source.add_argument("--simulateur", nargs="?", const="libre", choices=("libre",), help="calculateur simulé")
    sauver.add_argument("--cle", help="fichier Python définissant generer_cle(seed), hors du dépôt")
    sauver.add_argument("--ecu", help="référence du calculateur, reportée dans la trace et le nom du fichier")
    sauver.add_argument("--sortie", help=f"fichier à écrire (défaut : {DESTINATION.parent / 'sauvegardes'})")
    sauver.add_argument("--une-lecture", action="store_true",
                        help="ne lire chaque bloc qu'une fois : deux fois plus rapide, sans recoupement")
    sauver.set_defaults(fonction=commande_sauvegarder_carto)

    comparer = sous.add_parser("comparer-carto", help="comparer une sauvegarde avec des fichiers .map")
    comparer.add_argument("lecture", help="fichier .bin produit par sauvegarder-carto")
    comparer.add_argument("map", nargs="+", help="fichiers .map Nanocom")
    comparer.set_defaults(fonction=commande_comparer_carto)

    serveur = sous.add_parser("serveur", help="boîtier simulé : servir l'application web et l'interface de docs/api.md")
    source = serveur.add_mutually_exclusive_group(required=True)
    source.add_argument("--port", help="port série du câble K-line, par exemple COM5")
    source.add_argument("--simulateur", nargs="?", const="libre", choices=("libre", "emulateur"),
                        help="calculateur simulé : libre (par défaut) ou emulateur")
    source.add_argument("--rejeu", help="rejouer une trace enregistrée dans l'application")
    serveur.add_argument("--vitesse", type=float, default=1.0, help="rejeu : facteur de vitesse (défaut 1)")
    serveur.add_argument("--boucle", action="store_true", help="rejeu : recommencer à la fin de la trace")
    serveur.add_argument("--cle", help="fichier Python définissant generer_cle(seed), hors du dépôt")
    serveur.add_argument("--ecu", help="référence du calculateur, reportée dans la trace")
    serveur.add_argument("--sortie", help="chemin du fichier de trace (par défaut : nom horodaté dans le dossier courant)")
    serveur.add_argument("--intervalle", type=float, default=0.5, help="secondes entre deux cycles de lecture (défaut 0,5)")
    serveur.add_argument("--max-erreurs", type=int, default=5, help="erreurs consécutives avant réouverture (défaut 5)")
    serveur.add_argument("--hote", default="127.0.0.1",
                         help="adresse d'écoute ; 0.0.0.0 pour l'ouvrir aux autres appareils du réseau (défaut 127.0.0.1)")
    serveur.add_argument("--port-http", type=int, default=8000, help="port HTTP (défaut 8000)")
    serveur.add_argument("--app", help="dossier de l'application web (défaut : app/ du dépôt)")
    serveur.set_defaults(fonction=commande_serveur)

    vers_csv = sous.add_parser("csv", help="convertir une trace en tableau CSV (un cycle par ligne)")
    vers_csv.add_argument("trace")
    vers_csv.add_argument("--sortie", help="fichier CSV (défaut : la trace avec l'extension .csv)")
    vers_csv.add_argument("--point", action="store_true", help="point décimal au lieu de la virgule")
    vers_csv.set_defaults(fonction=commande_csv)

    verifier = sous.add_parser("verifier", help="contrôler le format de traces")
    verifier.add_argument("traces", nargs="+")
    verifier.set_defaults(fonction=commande_verifier)

    verif_cle = sous.add_parser("cle", help="vérifier un générateur de clé sur le couple seed / clé connu")
    verif_cle.add_argument("--cle", required=True, help="fichier Python définissant generer_cle(seed)")
    verif_cle.set_defaults(fonction=commande_cle)

    installer_cle = sous.add_parser("installer-cle",
                                    help="produire le générateur de clé, hors du dépôt, à partir de td5keygen")
    installer_cle.add_argument("--sortie", default=str(DESTINATION), help=f"fichier à écrire (défaut : {DESTINATION})")
    installer_cle.set_defaults(fonction=commande_installer_cle)

    args = analyseur.parse_args(argv)
    return args.fonction(args)


if __name__ == "__main__":
    sys.exit(main())
