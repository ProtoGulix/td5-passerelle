# Suivi du décodage du calculateur

Document à mettre à jour dans toute PR qui décode quelque chose. Trames : [protocole-td5.md](protocole-td5.md), conversions : [donnees/mesures-td5.csv](donnees/mesures-td5.csv).

**Dépôt public** : ni octets lus sur un véhicule, ni VIN, ni antidémarrage, ni extrait d'une sauvegarde ou du programme. Seulement des adresses, des longueurs et des rôles.

**États** : *prouvé* (réponse observée sur un NNN et rôle établi par le programme ou des sources concordantes), *probable* (indices concordants), *inconnu*.

## Refaire l'analyse

1. Sauvegarder toute la mémoire (application, « Sauvegarder toute la mémoire ») : le `.bin` commence à `0x110000`. Le code de base (`0x100000`) n'y est pas.
2. `python tools/decodage/table_service21.py sauvegarde.bin` : identifiants, longueurs, adresses.
3. Désassembler avec [capstone](https://www.capstone-engine.org/) (`CS_ARCH_M68K`, processeur MC68336, adresse `0x110000`), puis chercher qui lit ou écrit les adresses trouvées.

Relevé sur un programme `sttlp009` : les adresses changent sans doute d'une version à l'autre.

## Repères dans le programme

| Adresse | Rôle | État |
| --- | --- | --- |
| `0x12581C` | Table du service 21. Entrée : identifiant, droits, nombre (2 octets), puis par élément adresse (2), banque, longueur ; fin `FF` | prouvé (longueurs de `21 32`, `21 3B`, `21 3D` égales aux réponses) |
| vers `0x1205D0` | Traitement du service 21, recherche dans la table | prouvé |
| vers `0x120FA8` | Construction de la réponse. Banque `00` : RAM ; `40` : `0x110000` ; `80` : registre a5 ; `C0` : `0x100000` | prouvé |
| `0x13C000` | Base chargée dans a5 : partie carburant de la carto | probable |

## Service 21

Longueur en octets de données. « — » : rôle inconnu.

| Commande | Longueur | Rôle | État |
| --- | --- | --- | --- |
| `21 09` | 2 | Régime | prouvé |
| `21 0D` | 1 | Vitesse | prouvé |
| `21 10` | 4 | Tension batterie | prouvé |
| `21 1A` | 16 | Températures | prouvé |
| `21 1B` | 10 | Pédale d'accélérateur (8 octets notés auparavant sur NNN : à recontrôler) | prouvé |
| `21 1C` | 8 | Pression collecteur, débit d'air | prouvé |
| `21 1D` | 18 | Injection | prouvé |
| `21 20` | 4 | Options du calculateur, champ de bits | probable |
| `21 21` | 2 | Écart de régime au ralenti | prouvé |
| `21 23` | 4 | Pression atmosphérique | prouvé |
| `21 32` | 24 | Nom de la carto | prouvé |
| `21 37`, `21 38`, `21 45` | 2 | Vanne EGR, wastegate, volet d'admission (une seule source) | probable |
| `21 3B` | 35 | Défauts | prouvé |
| `21 3D` | 18 | Codage des injecteurs | prouvé |
| `21 40` | 10 | Irrégularité des cylindres | prouvé |
| `21 1E`, `21 36` | 2 | Contacteurs et relais (sources, non lus ici) | probable |
| `21 0E`, `21 24` | 16, 1 | Lus par d'autres outils avec les réglages | inconnu |
| `21 01`, `03`, `04`, `05`, `07`, `18`, `1F`, `23`, `33`, `39`, `3C`, `3E`, `3F`, `42`, `43`, `44`, `46`, `61` | voir le script | — | inconnu |

Les droits (`04`, `06`, `07`, `0E`) ne sont pas décodés.

## `21 3D` : codage des injecteurs

Trois blocs de 6 octets en RAM, un octet par cylindre, le sixième à 0 :

| Bloc | Adresse RAM | Rôle |
| --- | --- | --- |
| 1 | `0x091D` | Correction de début d'injection (bit 0 ignoré) |
| 2 | `0x0923` | Correction de fin d'injection (bit 0 ignoré) |
| 3 | `0x0917` | Correction au ralenti (4 bits) |

Preuves : les trois blocs entrent cylindre par cylindre dans le calcul d'injection (`0x11EBD0`, `0x11ED74`, `0x11EF3A`) ; ils sont écrits et relus en plusieurs copies avec vote (`0x116FDE`, `0x1170E4`, EEPROM déduite), avec des valeurs de secours depuis a5 (`0x116E42`). La structure correspond aux 5 caractères par injecteur de la [notice Blackbox](https://www.blackbox-solutions.com/site/support/download?id=23).

Inconnu : correspondance octet ↔ lettres des codes, et ordre des places par rapport aux cylindres.

## `21 20` : options du calculateur

Champ de 32 bits en RAM (`0x09BC`), construit vers `0x123006`–`0x1230D0` à partir de mots de la carto (a5 + `0x43A`, `0x48A`, `0x4A6`, `0x58E`, `0x60C`), de drapeaux en RAM et de bits fixes.

**Probable** que ce soient les options « montées » (compte-tours, SLABS, climatisation…) de la notice Blackbox. **Inconnu** : le nom de chaque bit. À faire : lire la valeur sur un véhicule, relier les bits aux sorties qu'ils conditionnent dans le programme. Les noms affichés par le Nanocom (liste dans `Leijoma/discovery2-diag`) ne donnent pas leur ordre.
