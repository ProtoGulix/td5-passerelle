# SPDX-License-Identifier: GPL-3.0-or-later
"""Boîtier simulé sur PC : sert l'application web et l'interface de docs/api.md.

L'acquisition tourne dans un fil d'exécution séparé ; chaque client du flux
reçoit les événements par sa propre file. Bibliothèque standard uniquement.
"""

import json
import queue
import threading
from collections import deque
from datetime import datetime
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

from .donnees import MESURES
from .lecture_trace import csv_texte

VERSION_API = "1"
DELAI_PING = 15.0
#: Cycles gardés pour l'export CSV : 4 h à 0,5 s par cycle.
CYCLES_ENREGISTRES = 28_800


class Diffuseur:
    """Garde le dernier état et les dernières mesures, et les diffuse aux abonnés."""

    def __init__(self):
        self._verrou = threading.Lock()
        self._abonnes = set()
        self.derniers = {"etat": None, "mesures": None, "defauts": None}
        #: Cycles de mesures depuis le démarrage, pour /api/enregistrement.csv.
        self.enregistrement = deque(maxlen=CYCLES_ENREGISTRES)

    def publier(self, type_, donnees):
        if type_ == "etat":
            donnees = {"version": VERSION_API, **donnees}
        with self._verrou:
            self.derniers[type_] = donnees
            if type_ == "mesures":
                self.enregistrement.append((datetime.fromisoformat(donnees.get("t_trace", donnees["t"])),
                                            {i: v["valeur"] for i, v in donnees["valeurs"].items()}))
            if type_ == "mesures" and self.derniers["etat"] is not None:
                # garde les compteurs de /api/etat à jour entre deux changements d'état
                self.derniers["etat"] = {**self.derniers["etat"], "cycles": donnees["cycle"],
                                         "erreurs": donnees["erreurs"]}
            for file in self._abonnes:
                try:
                    file.put_nowait((type_, donnees))
                except queue.Full:
                    pass  # client trop lent : il perd des cycles, pas la connexion

    def abonner(self):
        file = queue.Queue(maxsize=100)
        with self._verrou:
            for type_ in ("etat", "mesures", "defauts"):
                if self.derniers[type_] is not None:
                    file.put_nowait((type_, self.derniers[type_]))
            self._abonnes.add(file)
        return file

    def desabonner(self, file):
        with self._verrou:
            self._abonnes.discard(file)


class Gestionnaire(SimpleHTTPRequestHandler):
    diffuseur: Diffuseur = None

    def log_message(self, format, *args):
        pass

    def _json(self, objet):
        corps = json.dumps(objet, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(corps)))
        self.end_headers()
        self.wfile.write(corps)

    def do_GET(self):
        chemin = self.path.split("?", 1)[0]
        if chemin == "/api/etat":
            self._json(self.diffuseur.derniers["etat"])
        elif chemin == "/api/mesures":
            self._json(self.diffuseur.derniers["mesures"])
        elif chemin == "/api/definitions":
            self._json({"version": VERSION_API, "mesures": [m.definition() for m in MESURES]})
        elif chemin == "/api/enregistrement.csv":
            with self.diffuseur._verrou:
                lignes = list(self.diffuseur.enregistrement)
            corps = ("\ufeff" + csv_texte(lignes)).encode("utf-8")  # BOM : accents lus correctement par Excel
            self.send_response(200)
            self.send_header("Content-Type", "text/csv; charset=utf-8")
            self.send_header("Content-Disposition", 'attachment; filename="td5-mesures.csv"')
            self.send_header("Content-Length", str(len(corps)))
            self.end_headers()
            self.wfile.write(corps)
        elif chemin == "/api/defauts":
            self._json(self.diffuseur.derniers["defauts"])
        elif chemin == "/api/flux":
            self._flux()
        elif chemin.startswith("/api/"):
            self.send_error(404, "Ressource inconnue")
        else:
            super().do_GET()

    def _flux(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        file = self.diffuseur.abonner()
        try:
            while True:
                try:
                    type_, donnees = file.get(timeout=DELAI_PING)
                    message = f"event: {type_}\ndata: {json.dumps(donnees, ensure_ascii=False)}\n\n"
                except queue.Empty:
                    message = ": ping\n\n"
                self.wfile.write(message.encode("utf-8"))
                self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass
        finally:
            self.diffuseur.desabonner(file)


def creer_serveur(hote, port, dossier_app, diffuseur):
    gestionnaire = partial(type("GestionnaireTd5", (Gestionnaire,), {"diffuseur": diffuseur}),
                           directory=str(dossier_app))
    serveur = ThreadingHTTPServer((hote, port), gestionnaire)
    serveur.daemon_threads = True
    return serveur
