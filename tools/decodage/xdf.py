#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Génère des définitions TunerPro (.xdf) pour une carto sthle022 / sttlp009.

Source : docs/donnees/reglages-a5.csv (adresses, tailles, rôles). Aucune valeur
de carto n'est écrite : TunerPro les lit dans le fichier ouvert. Facteurs des
tables reconnues et noms des réglages 78 à 117 : Td5MapEditor (GPL-3).

    python tools/decodage/xdf.py [dossier_de_sortie]
"""

import csv
import sys
from pathlib import Path
from xml.sax.saxutils import escape, quoteattr

CSV = Path(__file__).resolve().parents[2] / "docs" / "donnees" / "reglages-a5.csv"

#: nom de sortie -> (position de la partie carburant, taille du fichier, description)
CIBLES = {
    "sthle022-sttlp009_sauvegarde-bin": (0x2C000, 196592, "Sauvegarde .bin de toute la mémoire"),
    "sthle022-sttlp009_nanocom-map": (0x19010, 118798, "Fichier .map Nanocom"),
}

CATEGORIES = ("Tables sûres", "Tables à rôle probable", "Tables sans rôle",
              "Réglages avec rôle", "Réglages Td5MapEditor", "Réglages sans rôle")
ETATS = {"prouvé": "sûr", "probable": "probable", "inconnu": "inconnu"}

# Équations (brut X -> unité) et unité affichée.
BRUT = ("X", "")
TEMPERATURE = ("X*0.1-273.2", "°C")
PRESSION = ("X*0.01", "kPa")
DEBIT = ("X*0.01", "mg/coup")
AIR = ("X*0.1", "mg/coup")

#: Unité d'un axe d'après l'entrée notée dans le CSV (docs/decodage.md).
ENTREES = {
    "régime": ("X", "tr/min"),
    "vitesse": ("X", "km/h"),
    "température de liquide": TEMPERATURE,
    "température d'air": TEMPERATURE,
    "température de carburant": TEMPERATURE,
    "tension batterie": ("X", "mV"),
    "tension sonde 4F6": ("X", "mV"),
    "tension sonde 4EE": ("X", "mV"),
    "tension sonde carburant": ("X", "mV"),
    "tension sonde d'air": ("X", "mV"),
    "tension débitmètre": ("X", "mV"),
    "pression atmosphérique": PRESSION,
    "pression de collecteur": PRESSION,
    "débit de carburant (probable)": ("X*0.01", "mg/coup (probable)"),
    "masse d'air (probable)": ("X*0.1", "mg/coup (probable)"),
    "demande pédale (probable)": ("X*0.01", "% (probable)"),
}

#: Facteurs (x, y, valeurs) des tables que Td5MapEditor nomme ; None = d'après l'entrée.
TD5MAPEDITOR = {
    9: (None, None, DEBIT),
    24: (None, None, ("X", "tr/min")),
    26: (None, None, ("X", "tr/min")),
    41: (AIR, None, DEBIT),
    52: (("X*0.01", "%"), None, DEBIT),
    53: (("X*0.01", "%"), None, DEBIT),
    55: (DEBIT, None, AIR),
    61: (DEBIT, None, DEBIT),
    62: (DEBIT, None, DEBIT),
    63: (DEBIT, None, ("X", "µs")),
    64: (DEBIT, None, ("X", "µs")),
    65: (DEBIT, None, ("X", "µs")),
    72: (PRESSION, None, ("X*0.01", "%")),
    74: (None, ("X*0.001", "V"), ("X*0.01", "%")),
    77: (DEBIT, None, PRESSION),
}

#: Réglages 78 à 117 : adresse -> (numéro, nom dans Td5MapEditor).
REGLAGES_TD5MAPEDITOR = {
    adresse: (78 + i, nom) for i, (adresse, nom) in enumerate((
        (0x05F2, "tb_intgl_deriv_rate"), (0x05F4, "tb_error_filt_const"),
        (0x05F6, "tb_intgl_enbl"), (0x05F8, "tb_clamp_intgl_hi"),
        (0x05FA, "tb_clamp_intgl_lo"), (0x05FC, "tb_deriv_enbi"),
        (0x05FE, "tb_clamp_deriv_hi"), (0x0600, "tb_clamp_deriv_lo"),
        (0x0602, "tb_gain_deriv_hi"), (0x0604, "tb_gain_deriv_lo"),
        (0x0606, "tb_max_err_intgl"), (0x0608, "tb_max_duty_ratio"),
        (0x060A, "tb_min_duty_ratio"), (0x060C, "tb_turbo_pwm_freq"),
        (0x0638, "tb_under_rev_enbl"), (0x063A, "tb_under_pres_disbl"),
        (0x063C, "tb_under_pres_enbl"), (0x063E, "tb_over_pres_enbl"),
        (0x0640, "tb_over_pres_disbl"), (0x0642, "tb_over_rev_enbl"),
        (0x0644, "tb_engine_speed_disbl"), (0x0646, "tb_fuel_mass_disbl"),
        (0x0648, "tb_engine_speed_enbl"), (0x064A, "tb_fuel_mass_enbl"),
        (0x064C, "tb_pwm_default"), (0x065C, "ai_limit_min_aap"),
        (0x0666, "ai_limit_min_map"), (0x066A, "ai_limit_min_maf"),
        (0x067C, "ai_limit_max_aap"), (0x0686, "ai_limit_max_map"),
        (0x068A, "ai_limit_max_maf"), (0x069C, "ai_anlg_multip_aap"),
        (0x06A6, "ai_anlg_multip_map"), (0x06AA, "ai_anlg_multip_maf"),
        (0x06BC, "ai_anlg_divisor_aap"), (0x06C6, "ai_anlg_divisor_map"),
        (0x06CA, "ai_anlg_divisor_maf"), (0x06DC, "ai_anlg_offset_aap"),
        (0x06E6, "ai_anlg_offset_map"), (0x06EA, "ai_anlg_offset_maf")))
}
#: Facteurs de Td5MapEditor sur des réglages isolés.
FACTEURS_REGLAGES = {0x063E: PRESSION, 0x0640: PRESSION}


def lire_csv():
    """(tables, réglages) ; les réglages Td5MapEditor absents du CSV sont ajoutés."""
    with CSV.open(encoding="utf-8") as f:
        lignes = list(csv.DictReader(f, delimiter=";"))
    tables = [x for x in lignes if x["type"].startswith("table ")]
    reglages = {int(x["adresse_a5"], 16): x for x in lignes if x["type"] == "scalaire"}
    for adresse in REGLAGES_TD5MAPEDITOR:
        reglages.setdefault(adresse, {"role": "", "etat": "inconnu", "lu_a": ""})
    return tables, dict(sorted(reglages.items()))


def donnees(adresse, colonnes, lignes=1):
    return (f'<EMBEDDEDDATA mmedtypeflags="0x01" mmedaddress="0x{adresse:X}" '
            f'mmedelementsizebits="16" mmedrowcount="{lignes}" mmedcolcount="{colonnes}" '
            'mmedmajorstridebits="0" mmedminorstridebits="0" />')


def formule(equation):
    decimales = {"X*0.01": 2, "X*0.001": 3, "X*0.1": 1, "X*0.1-273.2": 1}.get(equation, 0)
    return (f'<decimalpl>{decimales}</decimalpl><outputtype>{1 if decimales else 2}</outputtype>'
            f'<MATH equation="{equation}"><VAR id="X" /></MATH>')


def axe(nom, adresse, nombre, unite):
    equation, libelle = unite
    corps = [f'<XDFAXIS id="{nom}" uniqueid="0x0">']
    if adresse is None:
        corps.append('<indexcount>1</indexcount><LABEL index="0" value="" />')
        equation = "X"
    else:
        corps += [donnees(adresse, nombre), f"<units>{escape(libelle)}</units>",
                  f"<indexcount>{nombre}</indexcount>"]
    corps.append(formule(equation) + "</XDFAXIS>")
    return "".join(corps)


def table(ligne, base, identifiant):
    numero = int(ligne["type"].split()[1])
    colonnes, rangs = (int(v) for v in ligne["taille"].split("x"))
    debut = base + int(ligne["adresse_a5"], 16)
    entrees = ligne["entrees"].split(" × ")
    entrees += [""] * (2 - len(entrees))
    facteurs = TD5MAPEDITOR.get(numero, (None, None, BRUT))
    x = facteurs[0] or ENTREES.get(entrees[0], BRUT)
    y = facteurs[1] or ENTREES.get(entrees[1], BRUT)
    z = facteurs[2]
    etat = ETATS[ligne["etat"]]
    role = ligne["role"] or "rôle inconnu"
    # Une table commence par ses dimensions (2 mots), puis les axes, puis les valeurs.
    axe_x = debut + 4
    axe_y = axe_x + 2 * colonnes if rangs > 1 else None
    valeurs = axe_x + 2 * (colonnes + (rangs if rangs > 1 else 0))
    description = (f"{role}. État : {etat}. Entrées : {ligne['entrees']}. "
                   f"a5+{ligne['adresse_a5']}, lu à {ligne['lu_a']}, sortie {ligne['sortie'] or '?'}."
                   + ("" if z[1] else " Valeurs brutes, unité non établie."))
    categorie = {"sûr": 0, "probable": 1, "inconnu": 2}[etat]
    return "\n".join((
        f'<XDFTABLE uniqueid="0x{identifiant:X}" flags="0x0">',
        f"<title>{escape(f'T{numero:02d} [{etat}] {role}')}</title>",
        f"<description>{escape(description)}</description>",
        f'<CATEGORYMEM index="0" category="{categorie + 1}" />',
        axe("x", axe_x, colonnes, x),
        axe("y", axe_y, rangs, y),
        '<XDFAXIS id="z">' + donnees(valeurs, colonnes, rangs)
        + f"<units>{escape(z[1])}</units>" + formule(z[0]) + "</XDFAXIS>",
        "</XDFTABLE>"))


def reglage(adresse, ligne, base, identifiant):
    nom = REGLAGES_TD5MAPEDITOR.get(adresse)
    etat = ETATS[ligne["etat"]]
    role = ligne["role"]
    if nom:
        titre = f"R{nom[0]:03d} {nom[1]}" + (f" [{etat}] {role}" if role else "")
        categorie = 4
    else:
        titre = f"a5+0x{adresse:04X} [{etat}] {role or 'rôle inconnu'}"
        categorie = 3 if role else 5
    equation, unite = FACTEURS_REGLAGES.get(adresse, BRUT)
    octets = 1 if adresse & 1 else 2
    description = f"a5+0x{adresse:04X}" + (f", lu à {ligne['lu_a']}" if ligne["lu_a"] else "") + "."
    if not unite:
        description += " Valeur brute, unité non établie. Largeur de 16 bits supposée."
    donnee = (f'<EMBEDDEDDATA mmedtypeflags="0x01" mmedaddress="0x{base + adresse:X}" '
              f'mmedelementsizebits="{octets * 8}" mmedmajorstridebits="0" mmedminorstridebits="0" />')
    return "\n".join((
        f'<XDFCONSTANT uniqueid="0x{identifiant:X}" flags="0x0">',
        f"<title>{escape(titre)}</title>",
        f"<description>{escape(description)}</description>",
        f'<CATEGORYMEM index="0" category="{categorie + 1}" />',
        donnee, f"<units>{escape(unite)}</units>", formule(equation),
        "</XDFCONSTANT>"))


def xdf(base, taille, description):
    tables, reglages = lire_csv()
    categories = "\n".join(f'<CATEGORY index="0x{i:X}" name={quoteattr(n)} />'
                           for i, n in enumerate(CATEGORIES))
    parties = [
        '<XDFFORMAT version="1.60">',
        "<XDFHEADER>",
        "<flags>0x1</flags>",
        "<deftitle>Td5 sthle022 / sttlp009 (NNN)</deftitle>",
        f"<description>{escape(description)}. Généré par tools/decodage/xdf.py. "
        "Aucune somme de contrôle : ne pas flasher un fichier modifié.</description>",
        '<BASEOFFSET offset="0" subtract="0" />',
        '<DEFAULTS datasizeinbits="16" sigdigits="2" outputtype="1" signed="1" lsbfirst="0" float="0" />',
        f'<REGION type="0xFFFFFFFF" startaddress="0x0" size="0x{taille:X}" regionflags="0x0" '
        'name="Fichier" desc="" />',
        categories,
        "</XDFHEADER>",
    ]
    parties += [table(x, base, i) for i, x in enumerate(tables, 1)]
    parties += [reglage(a, x, base, 0x1000 + a) for a, x in reglages.items()]
    parties.append("</XDFFORMAT>")
    return "\n".join(parties) + "\n"


def main():
    sortie = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    sortie.mkdir(parents=True, exist_ok=True)
    for nom, cible in CIBLES.items():
        chemin = sortie / f"{nom}.xdf"
        chemin.write_text(xdf(*cible), encoding="utf-8")
        print(chemin)


if __name__ == "__main__":
    main()
