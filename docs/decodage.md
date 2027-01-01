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
| `21 20` | 4 | Options du calculateur, champ de bits | prouvé (noms des bits presque tous inconnus) |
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

## Série de tests

Application : Connexion → « Série de tests ». Chaque étape ouvre une session et lit tous les identifiants de la table ci-dessus (`LIDS_SERIE` dans `liste_blanche.rs`). Le rapport donne la première étape en entier, puis les seuls identifiants qui changent ; ceux qui bougent déjà au repos sont signalés.

Questions visées (noms des bits inconnus à ce jour) :

| Étape | Ce qu'elle doit trancher |
|---|---|
| Repos ×2 | Quels identifiants bougent sans action |
| Frein, embrayage, accélérateur | Quels bits de `21 1E`, `21 1F`, `21 36`, `21 39` suivent chaque contacteur |
| Climatisation, régulateur | Idem pour ces entrées, si montées |
| Ralenti, ralenti + phares + clim, 2500 tr/min | Mesures et états qui dépendent du moteur et de la charge |
| Après arrêt | Ce qui reste mémorisé |

D'après le programme (probable) : `21 1E` et `21 36` assemblent des drapeaux RAM un à un (`0x122E22`-`0x123000`) ; `21 1F` et `21 39` aussi. La table ne pointe ni sur le secteur du VIN ni sur celui de l'antidémarrage.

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

Champ de 32 bits en RAM (`0x09BC`), **recalculé** vers `0x123006`–`0x1230D0` et écrit nulle part ailleurs ; aucune autre lecture dans la partie du programme analysée. C'est un compte rendu, pas un réglage : les réglages sont les mots de la carto et les drapeaux qu'il reflète. Lu sur un NNN ; les bits fixes correspondent au désassemblage (prouvé).

| Bit | Source | Nom |
| --- | --- | --- |
| 2, 7, 10, 11, 17, 21, 23 | toujours à 1 | inconnu |
| 18, 22, 29, 30 | toujours à 0 | inconnu |
| 0 | RAM `0x9A8` bit 6 | inconnu |
| 1 | carto a5+`0x43A` > 0 | inconnu |
| 3 | RAM `0xF57` bit 4 | inconnu |
| 16, 19, 27, 28 | RAM `0xF72` bits 6, 7, 2, 1 | inconnu |
| 31 | RAM `0xF72` bit 4 à 0 | inconnu |
| 20 | carto a5+`0x48A` > 0 | inconnu |
| 24 | carto a5+`0x58E` > 0 | compte-tours (probable) |
| 25 | carto a5+`0x60C` > 0 | inconnu |
| 26 | carto a5+`0x4A6` > 0 | inconnu |

Bit 0 = poids faible du mot de 32 bits (dernier octet de la réponse). Les drapeaux `0xF72` sont eux-mêmes posés à partir d'autres drapeaux en RAM : origine non remontée.

### Compte-tours

* **Réglage** (probable) : a5+`0x58E`, dans la partie carburant de la carto. La fréquence de sortie vaut régime × cette valeur / 600 Hz (`0x117C5C`), remplacée par 3000 tr/min en test d'actionneur, d'où l'identification. Nul : pas de signal.
* **Défaut présent 14-3 / 14-4** (prouvé pour la mécanique) : bits 2 et 3 du mot RAM `0x622`, rempli par la lecture QSPI des étages de sortie (`0x117E14`). C'est une **mesure en direct** du circuit. La carto ne la masque pas à cet endroit.
* **Défaut mémorisé 10-3 / 10-4** : mot `0xF6A`, copie du précédent après confirmation (`0x118414`). L'effacement le remet à zéro ; il revient tant que le présent reste.
* **Inconnu** : mettre a5+`0x58E` à zéro ferait-il disparaître 14-3 ? Quel bit de `21 20` commande la sortie boîte / ABS ?

## Bits de `21 20` venant de la carto : comparaison des 49 cartos de base

Cartos de [Td5MapEditor](https://github.com/Luca72/Td5MapEditor), rangées d'après ses libellés, programme exécuté avec l'émulateur (PR 28), mémoire vive à zéro.

**Prouvé** (sur le programme émulé) : chacun des bits 1, 20, 24, 25, 26 suit un seul mot de carto (1 s'il est > 0) ; changer ce mot ne change que ce bit. Les bits fixes et les sources en mémoire vive sont les mêmes dans les 49 cartos.

| Bit | Mot (sttlp) | Mis sur | Ce que c'est |
|---|---|---|---|
| 1 | a5+`0x43A` (8) | tous les Discovery, aucun Defender | inconnu ; le mot sert au traitement d'un signal à impulsions (`0x113FA4`-`0x1142E6`) |
| 20 | a5+`0x48A` (250) | les 49 | inconnu |
| 24 | a5+`0x58E` (20) | les 49 | compte-tours (probable, voir plus haut) |
| 25 | a5+`0x60C` (16) | tous les Discovery, aucun Defender | inconnu |
| 26 | a5+`0x4A6` (250) | toutes les EU3 (Defender compris), aucune EU2 | équipement EU3 (probable), lequel : inconnu |

Boîte manuelle ou automatique, Europe, reste du monde ou Corée : aucun de ces cinq bits ne change. La valeur des mots varie aussi d'une carto à l'autre par leur adresse (`--bits` la donne).

### Conséquence pour la série sur voiture

`21 20` est une configuration : les étapes ne sont pas attendues la faire bouger, et ne nommeront pas ses bits. Elles restent utiles pour les contacteurs (`21 1E`, `1F`, `36`, `39`), que l'émulateur ne peut pas deviner.

* Utiles : Repos ×2, Frein, Embrayage, Accélérateur, Ralenti.
* Si monté : Climatisation.
* Facultatives : Régulateur, Ralenti + clim et phares, 2500 tr/min, Après arrêt.
