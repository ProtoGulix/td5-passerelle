# SPDX-License-Identifier: GPL-3.0-or-later
"""Sauvegarde de la cartographie par la prise OBD (lecture seule) et contrôles.

La lecture couvre ``0x110000`` à ``0x13FFEF`` : programme, secteurs de codage
(VIN, antidémarrage) et partie carburant. Le code de base n'est pas lisible par
la prise OBD. Faits de protocole et de format : docs/cartographie-nnn.md.
"""

from .kline import ErreurKLine, ReponseNegative, attendre
from .liste_blanche import MEMOIRE_DEBUT, MEMOIRE_FIN

TAILLE_LECTURE = MEMOIRE_FIN - MEMOIRE_DEBUT  # 196 592 octets
CARBURANT = 0x13C000 - MEMOIRE_DEBUT
TAILLE_CARBURANT = 0x4000

TAILLE_MAP = 118798
SIGNATURE_MAP = b"TD5map"
MAP_PROGRAMME = 0x9
MAP_CARBURANT = 0x19010
TAILLE_PROGRAMME_MAP = MAP_CARBURANT - MAP_PROGRAMME  # 0x110000 à 0x129006

#: Essais d'un bloc avant de rouvrir la session.
ESSAIS_BLOC = 3
#: Réouvertures de session admises sur toute la lecture.
REOUVERTURES = 5
#: Pause après une erreur : laisse finir une réponse tardive avant de vider le tampon.
PAUSE_ERREUR = 0.5
#: Réponse négative « occupé, répétez la demande » (ISO 14230).
OCCUPE = 0x21


def blocs():
    """(adresse, taille) des lectures : blocs de 64 octets, puis de 16 sur la dernière page."""
    adresse = MEMOIRE_DEBUT
    while adresse < MEMOIRE_FIN:
        taille = 0x40 if adresse < 0x13FF00 else 0x10
        yield adresse, taille
        adresse += taille


def _lire_bloc(session, adresse, taille, lectures):
    """Lit un bloc jusqu'à obtenir ``lectures`` réponses successives identiques."""
    precedent, identiques = None, 0
    for _ in range(lectures + 3):
        bloc = session.lire_memoire(adresse, taille)
        identiques = identiques + 1 if bloc == precedent else 1
        precedent = bloc
        if identiques >= lectures:
            return bloc
    raise ErreurKLine(f"lecture instable à l'adresse {adresse:06X}")


def lire(session, *, lectures=2, progres=None):
    """Lit la mémoire dans une session ouverte et renvoie ``TAILLE_LECTURE`` octets.

    ``lectures`` : nombre de réponses identiques exigées par bloc (la somme de
    contrôle K-line, sur 8 bits, ne suffit pas à garantir une sauvegarde).
    ``progres(octets_lus, total)`` est appelée après chaque bloc.
    Une liaison perdue fait rouvrir la session et reprendre au même bloc."""
    image = bytearray()
    reouvertures = 0
    for adresse, taille in blocs():
        echecs = 0
        while True:
            try:
                bloc = _lire_bloc(session, adresse, taille, lectures)
                break
            except ReponseNegative as e:
                if e.code != OCCUPE or echecs >= ESSAIS_BLOC:
                    raise
                echecs += 1
                attendre(PAUSE_ERREUR)
            except ErreurKLine:
                echecs += 1
                attendre(PAUSE_ERREUR)
                if echecs >= ESSAIS_BLOC:
                    if reouvertures >= REOUVERTURES:
                        raise
                    reouvertures += 1
                    echecs = 0
                    session.ouvrir(essais=3)
        image += bloc
        if progres:
            progres(len(image), TAILLE_LECTURE)
    return bytes(image)


def _mot(octets, position):
    return int.from_bytes(octets[position:position + 2], "big")


def nom_carburant(image):
    """Nom inscrit dans la partie carburant (``sthle022...``), ou chaîne vide."""
    nom = ""
    for octet in image[CARBURANT + 2:CARBURANT + 18]:
        if not 0x21 <= octet <= 0x7E:
            break
        nom += chr(octet)
    return nom


def somme_carburant_juste(image):
    """Somme de contrôle du calculateur sur la partie carburant : total ``0xA5A5``,
    le mot de vérification et tout ce qui dépasse la longueur annoncée en tête
    comptant ``0xFFFF`` (docs/cartographie-nnn.md)."""
    longueur = min(_mot(image, CARBURANT), TAILLE_LECTURE - CARBURANT) & ~1
    partie = bytearray(image[CARBURANT:CARBURANT + longueur])
    partie += b"\xFF" * (TAILLE_CARBURANT - len(partie))
    partie[0x12:0x14] = b"\xFF\xFF"
    return sum(_mot(partie, i) for i in range(0, TAILLE_CARBURANT, 2)) & 0xFFFF == 0xA5A5


def comparer(image, contenu_map):
    """Compare une lecture avec un fichier ``.map`` Nanocom.

    Renvoie un dictionnaire ``{"programme": [...], "carburant": [...]}`` des
    adresses qui diffèrent, mots de vérification et de correction exclus."""
    if len(image) != TAILLE_LECTURE:
        raise ValueError(f"lecture de {len(image)} octets, {TAILLE_LECTURE} attendus")
    if len(contenu_map) != TAILLE_MAP or not contenu_map.startswith(SIGNATURE_MAP):
        raise ValueError(f"ce n'est pas un fichier .map Nanocom de {TAILLE_MAP} octets")
    carburant_map = contenu_map[MAP_CARBURANT:TAILLE_MAP - 2]  # sans la somme Nanocom
    longueur = min(_mot(carburant_map, 0), len(carburant_map))
    correction = 0x13C000 + longueur - 2
    ignorees = {a + i for a in (0x110410, 0x110412, 0x13C012, correction) for i in (0, 1)}

    def differences(debut, reference):
        lus = image[debut - MEMOIRE_DEBUT:][:len(reference)]
        return [debut + i for i, (a, b) in enumerate(zip(lus, reference))
                if a != b and debut + i not in ignorees]

    return {
        "programme": differences(0x110000, contenu_map[MAP_PROGRAMME:MAP_CARBURANT]),
        "carburant": differences(0x13C000, carburant_map[:longueur]),
    }
