# SPDX-License-Identifier: GPL-3.0-or-later
"""Écriture et lecture des traces K-line au format JSON Lines (traces/FORMAT.md)."""

import json
from datetime import datetime
from pathlib import Path

from .trames import en_hex

VERSION_FORMAT = "1"
SENS = ("tx", "rx", "info", "erreur")
CHAMPS_META = ("format", "outil", "version_outil", "port", "puce_usb", "ecu")
CHAMPS_ECHANGE = ("t", "sens", "hex", "etiquette")
#: Valeurs du champ optionnel ``code`` des lignes ``erreur`` (traces/FORMAT.md).
CODES_ERREUR = ("echo_incorrect", "pas_de_reponse", "reponse_invalide", "reponse_incomplete",
                "somme_fausse", "service_inattendu", "session_interrompue")


def horodatage() -> str:
    """Heure locale ISO 8601 à la milliseconde, avec fuseau."""
    return datetime.now().astimezone().isoformat(timespec="milliseconds")


class Trace:
    """Enregistreur de trace. S'utilise comme gestionnaire de contexte."""

    def __init__(self, chemin, *, outil, version_outil, port, puce_usb, ecu=None):
        self.chemin = Path(chemin)
        self.chemin.parent.mkdir(parents=True, exist_ok=True)
        self._f = open(self.chemin, "w", encoding="utf-8", newline="\n")
        self._ecrire({
            "meta": True,
            "format": VERSION_FORMAT,
            "outil": outil,
            "version_outil": version_outil,
            "port": port,
            "puce_usb": puce_usb,
            "ecu": ecu,
        })

    def _ecrire(self, objet):
        self._f.write(json.dumps(objet, ensure_ascii=False) + "\n")
        self._f.flush()

    def _echange(self, sens, octets, etiquette, code=None):
        objet = {"t": horodatage(), "sens": sens, "hex": en_hex(octets), "etiquette": etiquette}
        if code:
            objet["code"] = code
        self._ecrire(objet)

    def tx(self, octets: bytes, etiquette: str):
        self._echange("tx", octets, etiquette)

    def rx(self, octets: bytes, etiquette: str):
        self._echange("rx", octets, etiquette)

    def info(self, message: str):
        self._echange("info", b"", message)

    def erreur(self, message: str, octets: bytes = b"", code: str = None):
        """``code`` : nature de l'erreur (CODES_ERREUR), pour le rejeu."""
        self._echange("erreur", octets, message, code)

    def fermer(self):
        if not self._f.closed:
            self._f.close()

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        self.fermer()


def lire(chemin):
    """Lit une trace et vérifie son format.

    Renvoie ``(meta, echanges)``. Lève ValueError à la première ligne non conforme.
    """
    meta, echanges = None, []
    with open(chemin, encoding="utf-8") as f:
        for numero, ligne in enumerate(f, 1):
            if not ligne.strip():
                continue
            try:
                objet = json.loads(ligne)
            except json.JSONDecodeError as e:
                raise ValueError(f"ligne {numero} : JSON invalide ({e})") from None
            if meta is None:
                if objet.get("meta") is not True:
                    raise ValueError(f"ligne {numero} : la ligne meta doit venir en premier")
                manquants = [c for c in CHAMPS_META if c not in objet]
                if manquants:
                    raise ValueError(f"ligne {numero} : champs meta manquants : {', '.join(manquants)}")
                meta = objet
                continue
            manquants = [c for c in CHAMPS_ECHANGE if c not in objet]
            if manquants:
                raise ValueError(f"ligne {numero} : champs manquants : {', '.join(manquants)}")
            if objet["sens"] not in SENS:
                raise ValueError(f"ligne {numero} : sens inconnu {objet['sens']!r}")
            if "code" in objet and (objet["sens"] != "erreur" or objet["code"] not in CODES_ERREUR):
                raise ValueError(f"ligne {numero} : code d'erreur inconnu {objet['code']!r}")
            try:
                datetime.fromisoformat(objet["t"])
                if objet["hex"]:
                    bytes.fromhex(objet["hex"])
            except ValueError as e:
                raise ValueError(f"ligne {numero} : {e}") from None
            echanges.append(objet)
    if meta is None:
        raise ValueError("trace vide")
    return meta, echanges
