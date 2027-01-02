# SPDX-License-Identifier: GPL-3.0-or-later
"""Réponses du service 21 produites par le programme d'une sauvegarde, sur PC.

    python -m td5.emulation sauvegarde.bin 20 3D --etat rapport.txt --carto 58E=0
    python -m td5.emulation autre_programme.map --bits

Le processeur est émulé (unicorn, ``pip install unicorn``) et exécute le vrai
traitement du service 21 de la sauvegarde fournie. La mémoire vive, elle, est
supposée : tout à zéro, sauf ce que donnent ``--etat`` et ``--ram``. Aucun
capteur, aucune sortie, aucun défaut électrique n'est simulé.

Entrée : une sauvegarde ``.bin`` ou une carto ``.map`` au format Nanocom. La table
du service 21, son traitement et les bits de 21 20 sont retrouvés dans le fichier ;
un programme de structure inconnue est refusé.

La sauvegarde contient le VIN : ne jamais la mettre dans le dépôt.
"""

import argparse
import re
import sys

from .simulateur import PortSimule

BASE = 0x110000
TAILLE = 0x30000
CARTO = 0x13C000          # registre a5, supposé identique d'un programme à l'autre
TAILLE_MAP = 118798
PILE, RETOUR = 0x200000, 0x210000

#: Début du traitement du service 21 : ``move.w #1,d1 ; cmpi.b #$21,(tampon+1,d1.w)``.
MOTIF_TRAITEMENT = re.compile(rb"\x32\x3c\x00\x01\x0c\x30\x00\x21\x11\xa0(..)", re.S)


class ProgrammeInconnu(ValueError):
    pass


def image_depuis(octets):
    """Image ``0x110000``-``0x13FFFF`` depuis une sauvegarde ``.bin`` ou un ``.map``."""
    if len(octets) != TAILLE_MAP:
        return bytes(octets[:TAILLE])
    image = bytearray(b"\xFF" * TAILLE)
    image[0:0x19007] = octets[0x9:0x19010]
    image[CARTO - BASE:CARTO - BASE + 0x3FFC] = octets[0x19010:0x1D00C]
    return bytes(image)


def _mot(image, i):
    return int.from_bytes(image[i:i + 2], "big")


def _table(image, adresse):
    """{identifiant: [(adresse, banque, longueur)]}, ou {} si ce n'est pas la table."""
    i, table = adresse - BASE, {}
    while 0 <= i < len(image) - 4 and image[i] != 0xFF and len(table) < 80:
        n = _mot(image, i + 2)
        if not 1 <= n <= 32:
            return {}
        table.setdefault(image[i], [(_mot(image, j), image[j + 2], image[j + 3])
                                    for j in range(i + 4, i + 4 + 4 * n, 4)])
        i += 4 + 4 * n
    return table


def _bits_options(image, adresse):
    """Origine des bits de 21 20, lue dans le code qui range le champ à ``adresse``.

    {bit: 0, 1, ("ram", adresse, rang, inversé) ou ("carto", décalage)} ; les bits
    absents valent 0. Renvoie None si le code n'a pas la forme connue.
    """
    fin = image.find(b"\x21\xC0" + adresse.to_bytes(2, "big"))      # move.l d0,adresse
    i = image.rfind(b"\x42\x80", 0, fin) + 2                          # clr.l d0
    if fin < 0 or i < 2 or fin - i > 0x200:
        return None
    bits, source, inverse = {}, None, False
    while i < fin:
        code = _mot(image, i)
        if code == 0x0838:                       # btst #n,ram
            source, i = ("ram", _mot(image, i + 4), _mot(image, i + 2)), i + 6
        elif code == 0x322D:                     # move.w d(a5),d1
            source, i = ("carto", _mot(image, i + 2)), i + 4
        elif code == 0x0C41:                     # cmpi.w #0,d1
            i += 4
        elif code >> 8 in (0x66, 0x67, 0x6F):    # bne, beq, ble
            inverse, i = code >> 8 == 0x66, i + 2
        elif code == 0x08C0:                     # bset #n,d0
            rang = _mot(image, i + 2)
            if source is None:
                bits[rang] = 1
            else:
                bits[rang] = source + (inverse,) if source[0] == "ram" else source
            source, i = None, i + 4
        elif code == 0x0880:                     # bclr #n,d0
            bits[_mot(image, i + 2)], i = 0, i + 4
        elif code == 0x0080:                     # ori.l #masque,d0
            masque = int.from_bytes(image[i + 2:i + 6], "big")
            bits.update({rang: 1 for rang in range(32) if masque >> rang & 1})
            i += 6
        else:
            return None
    return bits


class Calculateur:
    def __init__(self, octets):
        image = image_depuis(octets)
        traitement = MOTIF_TRAITEMENT.search(image)
        if not traitement:
            raise ProgrammeInconnu("programme non reconnu : traitement du service 21 introuvable")
        self.traitement = BASE + traitement.start()
        self.tampon = int.from_bytes(traitement[1], "big")       # longueur, service, identifiant, données
        tables = (_table(image, int.from_bytes(m[1], "big"))
                  for m in re.finditer(rb"\x47\xF9\x00([\x11-\x13]..)", image, re.S))  # lea table,a3
        self.table = next((t for t in tables if {0x09, 0x20, 0x32} <= t.keys()), None)
        if self.table is None:
            raise ProgrammeInconnu("programme non reconnu : table du service 21 introuvable")
        # and.w masque_des_droits,d1
        droits = image.find(b"\xC2\x78", traitement.start(), traitement.start() + 0x100)
        if droits < 0:
            raise ProgrammeInconnu("programme non reconnu : contrôle des droits introuvable")
        self.droits = _mot(image, droits + 2)
        self.bits = _bits_options(image, self.table[0x20][0][0])

        from unicorn import UC_ARCH_M68K, UC_MODE_BIG_ENDIAN, Uc
        from unicorn.m68k_const import UC_CPU_M68K_M68020

        self.uc = Uc(UC_ARCH_M68K, UC_MODE_BIG_ENDIAN)
        self.uc.ctl_set_cpu_model(UC_CPU_M68K_M68020)
        self.uc.mem_map(0, 0x10000)                 # mémoire vive
        self.uc.mem_map(BASE, TAILLE)               # programme et carto
        self.uc.mem_map(PILE - 0x10000, 0x10000)
        self.uc.mem_map(RETOUR, 0x1000)
        self.uc.mem_map(0xFFFF0000, 0x10000)        # registres du MC68336, lus à zéro
        self.uc.mem_write(BASE, image)

    def ecrire(self, adresse, octets):
        self.uc.mem_write(adresse, bytes(octets))

    def lire(self, adresse, n):
        return bytes(self.uc.mem_read(adresse, n))

    def regler_carto(self, decalage, valeur):
        """Change en mémoire un mot de la carto (a5 + décalage)."""
        self.ecrire(CARTO + decalage, valeur.to_bytes(2, "big", signed=valeur < 0))

    def repondre(self, identifiant):
        """Réponse utile (``61 id …`` ou ``7F 21 code``) à ``21 identifiant``."""
        from unicorn import UcError
        from unicorn.m68k_const import UC_M68K_REG_A5, UC_M68K_REG_A7, UC_M68K_REG_PC

        self.ecrire(self.tampon, [2, 0x21, identifiant, (2 + 0x21 + identifiant) & 0xFF])
        self.ecrire(self.droits, b"\xFF\xFF")         # tous les droits ouverts
        self.uc.reg_write(UC_M68K_REG_A5, CARTO)
        self.uc.reg_write(UC_M68K_REG_A7, PILE - 0x100)
        self.ecrire(PILE - 0x100, RETOUR.to_bytes(4, "big"))
        try:
            self.uc.emu_start(self.traitement, RETOUR, count=100_000)
        except UcError as erreur:
            pc = self.uc.reg_read(UC_M68K_REG_PC)
            raise RuntimeError(f"21 {identifiant:02X} : arrêt à 0x{pc:06X} ({erreur})") from erreur
        if self.uc.reg_read(UC_M68K_REG_PC) != RETOUR:
            raise RuntimeError(f"21 {identifiant:02X} : traitement non terminé")
        n = self.lire(self.tampon, 1)[0]
        return self.lire(self.tampon + 1, n)

    def charger_reponses(self, reponses):
        """Reporte en mémoire vive des réponses réelles {identifiant: données}.

        Les données rangées en mémoire vive d'après la table sont recopiées. Pour
        21 20, les drapeaux sont déduits de la réponse : ces bits-là sont alors
        recopiés, pas vérifiés.
        """
        for identifiant, donnees in reponses.items():
            if identifiant == 0x20:
                continue
            position = 0
            for adresse, banque, n in self.table.get(identifiant, []):
                if banque == 0 and position + n <= len(donnees):
                    self.ecrire(adresse, donnees[position:position + n])
                position += n
        if 0x20 in reponses and self.bits:
            champ = int.from_bytes(reponses[0x20][:4], "big")
            for bit, source in self.bits.items():
                if not isinstance(source, tuple) or source[0] != "ram":
                    continue
                _, adresse, rang, inverse = source
                octet = self.lire(adresse, 1)[0] & ~(1 << rang)
                if bool(champ >> bit & 1) != inverse:
                    octet |= 1 << rang
                self.ecrire(adresse, [octet])


def reponses_du_texte(texte):
    """Réponses ``61 id …`` d'un journal JSONL ou d'un rapport de l'application."""
    reponses = {}
    for trame in re.findall(r'"rx","hex":"([0-9A-F ]+)"', texte):
        octets = bytes.fromhex(trame)
        if len(octets) > 3 and octets[0] == len(octets) - 2 and octets[1] == 0x61:
            reponses[octets[2]] = octets[3:-1]
    return reponses


class PortEmule(PortSimule):
    """Port K-line simulé dont le service 21 vient du programme émulé."""

    def __init__(self, calculateur, **options):
        super().__init__("libre", **options)
        self.calculateur = calculateur
        self.port = "simulateur (programme émulé)"

    def _reponse(self, utile):
        if utile[:1] == b"\x21" and len(utile) == 2:
            reponse = self.calculateur.repondre(utile[1])
            return reponse[2] if reponse[:1] == b"\x7F" else reponse
        return super()._reponse(utile)


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("sauvegarde")
    p.add_argument("identifiants", nargs="*", help="en hexadécimal ; tous ceux de la table par défaut")
    p.add_argument("--etat", help="journal ou rapport dont les réponses préremplissent la mémoire vive")
    p.add_argument("--ram", action="append", default=[], metavar="ADR=OCTETS", help="hexadécimal : F72=D6")
    p.add_argument("--bits", action="store_true", help="origine des bits de 21 20")
    p.add_argument("--carto", action="append", default=[], metavar="DEC=VALEUR",
                   help="mot à a5+DEC (hexadécimal), valeur décimale : 58E=0")
    args = p.parse_args(argv)
    with open(args.sauvegarde, "rb") as f:
        try:
            calculateur = Calculateur(f.read())
        except ProgrammeInconnu as erreur:
            p.exit(1, f"{erreur}\n")
    if args.bits:
        if calculateur.bits is None:
            p.exit(1, "21 20 : construction non reconnue\n")
        for bit in range(32):
            source = calculateur.bits.get(bit, 0)
            if not isinstance(source, tuple):
                texte = f"toujours {source}"
            elif source[0] == "carto":
                texte = f"1 si le mot de carto a5+0x{source[1]:X} > 0"
            else:
                texte = f"RAM 0x{source[1]:X} bit {source[2]}" + (", inversé" if source[3] else "")
            print(f"bit {bit:2d}  {texte}")
        return 0
    if args.etat:
        with open(args.etat, encoding="utf-8") as f:
            calculateur.charger_reponses(reponses_du_texte(f.read()))
    for reglage in args.ram:
        adresse, octets = reglage.split("=")
        calculateur.ecrire(int(adresse, 16), bytes.fromhex(octets))
    for reglage in args.carto:
        decalage, valeur = reglage.split("=")
        calculateur.regler_carto(int(decalage, 16), int(valeur))
    identifiants = [int(i, 16) for i in args.identifiants] or list(calculateur.table)
    echec = 0
    for identifiant in identifiants:
        try:
            print(f"21 {identifiant:02X}  {calculateur.repondre(identifiant).hex(' ').upper()}")
        except RuntimeError as erreur:
            print(erreur)
            echec = 1
    return echec


if __name__ == "__main__":
    sys.exit(main())
