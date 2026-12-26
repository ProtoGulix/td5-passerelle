# SPDX-License-Identifier: GPL-3.0-or-later
"""Données moteur : décodage des réponses aux requêtes de lecture (service 21).

Les mesures viennent de docs/donnees/mesures-td5.csv, table unique du projet
partagée avec la bibliothèque Rust. Chaque mesure lit une valeur de 1 ou 2
octets (poids fort en premier) à une position de la réponse complète, puis
applique ``brut × facteur + décalage``. Une position négative se compte depuis
la fin de la trame (somme de contrôle comprise), pour les réponses dont la
longueur dépend du calculateur.
"""

import csv
from dataclasses import dataclass
from pathlib import Path

TABLE = Path(__file__).resolve().parents[3] / "docs" / "donnees" / "mesures-td5.csv"


@dataclass(frozen=True)
class Mesure:
    requete: bytes
    ident: str
    nom: str
    unite: str
    octet: int
    taille: int
    signe: bool
    facteur: float
    decalage: float
    decimales: int
    sources: str
    a_verifier: str

    def decoder(self, reponse: bytes) -> float:
        """Valeur de la mesure dans une réponse complète. Lève ValueError si elle est trop courte."""
        debut = self.octet if self.octet >= 0 else len(reponse) + self.octet
        brut = reponse[debut:debut + self.taille]
        if debut < 3 or len(brut) != self.taille:
            raise ValueError(f"réponse trop courte pour {self.ident}")
        return int.from_bytes(brut, "big", signed=self.signe) * self.facteur + self.decalage

    def formater(self, valeur) -> str:
        return "—" if valeur is None else f"{valeur:.{self.decimales}f}"

    def definition(self) -> dict:
        """Description publiée par l'interface web (docs/api.md)."""
        return {"ident": self.ident, "nom": self.nom, "unite": self.unite, "decimales": self.decimales,
                "a_verifier": self.a_verifier or None}


def _charger():
    with open(TABLE, encoding="utf-8", newline="") as f:
        return tuple(
            Mesure(
                requete=bytes.fromhex(l["requete"]), ident=l["ident"], nom=l["nom"], unite=l["unite"],
                octet=int(l["octet"]), taille=int(l["taille"]), signe=l["signe"] == "s",
                facteur=float(l["facteur"]), decalage=float(l["decalage"]), decimales=int(l["decimales"]),
                sources=l["sources"], a_verifier=l["a_verifier"],
            )
            for l in csv.DictReader(f, delimiter=";")
        )


#: Toutes les mesures, dans l'ordre de la table.
MESURES = _charger()
#: Requêtes de lecture distinctes, dans l'ordre de la table.
REQUETES = tuple(dict.fromkeys(m.requete for m in MESURES))
PAR_IDENT = {m.ident: m for m in MESURES}


def mesures_de(requete: bytes):
    return [m for m in MESURES if m.requete == bytes(requete)]


def decoder(requete: bytes, reponse: bytes) -> dict:
    """Valeurs de toutes les mesures d'une requête, arrondies à 3 décimales."""
    return {m.ident: round(m.decoder(reponse), 3) for m in mesures_de(requete)}
