# Cartographie des calculateurs NNN : format, sommes de contrôle, lecture

> **État : analyse de fichiers et recherche documentaire du 25/12/2026.** Rien n'a encore été lu ni écrit sur un calculateur par ce projet. Chaque fait porte sa source ; « observé » désigne un calcul fait sur des fichiers, « à vérifier » un point ouvert.

**Aucune cartographie, aucun extrait et aucune lecture de calculateur ne doit entrer dans ce dépôt** : il est public, et une lecture complète contient le VIN et les données de codage.

## Sources

| Repère | Source |
| --- | --- |
| `TME` | [Td5MapEditor](https://github.com/Luca72/Td5MapEditor) (GPL-3) : `src/functions.cpp`, `src/td5mapVariants.cpp`, `src/td5mapTableInfo.cpp`, cartos de base de `src/baseMaps.cpp` |
| `Revill` | [MEMS3 Checksum Calculations](https://andrewrevill.co.uk/MEMS3ChecksumCalculations.htm), routines d'un NNN000120 |
| `Disco` | [DiscoTd5, copie archivée](https://web.archive.org/web/20250324062557/https://discotd5.com/) |
| `EI` | `Ekaitza_Itzali/read_NNN_Flash.py` (voir [references/](../references/)) |
| `observé` | Calculs sur les 49 cartos de base de `TME` et sur quelques fichiers modifiés |

## Plan de la mémoire flash

| Adresses | Contenu | Dans un `.map` | Source |
| --- | --- | --- | --- |
| `0x100000`–`0x10FFFF` | Code de base (gestion et programmation), identifiants `thbtp00x` | Non | Disco, Revill |
| `0x110000`–`0x139FFF` | Programme moteur (« variante ») | Début seulement, jusqu'à `0x129006` | Revill, observé |
| `0x13A000`–`0x13AFFF` | Codage VIN | Non | Revill |
| `0x13B000`–`0x13BFFF` | Codage antidémarrage (ZCS) | Non | Revill |
| `0x13C000`–`0x13FFFF` | Carburant (« fuel map ») | Oui, sur la longueur écrite en tête | Revill, TME |

Flash AMD AM29F200BT, processeur MC68336, quartz 4,0768 MHz pour une horloge à 16,3072 MHz (Disco).

## Fichier `.map` Nanocom

118 798 octets, octets de poids fort d'abord.

| Position | Contenu |
| --- | --- |
| `0x00000` | Signature `TD5map` |
| `0x00006` (3 octets) | Position de la partie carburant : `0x19010` |
| `0x00009`–`0x1900F` | Programme, chargé à `0x110000` |
| `0x19010` | Partie carburant, chargée à `0x13C000` ; premier mot : sa longueur |
| `0x19012` | Nom de la carto (`sthle022…`) |
| `0x1D00C` (2 octets) | Somme Nanocom : somme de tous les octets précédents, sur 16 bits |

Source : TME, confirmé par observation. La somme Nanocom protège le fichier, pas le calculateur.

## Identifier une carto

Le nom combine le code carburant et le code programme. Correspondances utiles au Defender, d'après `td5mapVariants.cpp` (TME) :

| Fichier | Véhicule | Calculateur |
| --- | --- | --- |
| `sthle022sttlp009` | Defender, boîte manuelle, Europe, EU2 (10P) | NNN000120 |
| `sthle022sttlp010` | Defender, boîte manuelle, Europe, EU2 (10P) | NNN500020 |
| `svloe002svtnp003`, `svloe005svtnp005` | Defender 110, EU3 (15P) | NNN000120 |
| `svdxe003svtnp003`, `svdxe008svtnp005` | Discovery, boîte manuelle, EU3 | NNN000120 |

Le nom d'un fichier n'est pas une preuve : comparer son contenu à la base de même nom. Deux fichiers `sthle022` portant un nom « d'origine » ou « 10P » se sont révélés modifiés (observé). Une carto EU3 sur un moteur EU2 attend un capteur de pression ambiante à 4 fils au lieu de 3 (voir [diagnostic-discotd5.md](diagnostic-discotd5.md)).

Références matérielles (Disco) : NNN000120 `thbtp001`, NNN000130 `thbtp002`, NNN500020 `thbtp003`, NNN500030 `thbtp004`, NNN500250 `thbtp005`. Les NNN000xxx et NNN500xxx n'utilisent pas le même circuit de commande (HIP0060 ou TLE6220GP) : écrire une image complète d'une famille sur l'autre fausse les défauts d'injecteurs.

## Tables

La partie carburant contient un index d'adresses (mots de 16 bits, relatives au début de la partie), suivi des réglages scalaires. Une table commence par le nombre de colonnes, le nombre de lignes, les axes, puis les valeurs. Position de l'index : `0x1B8F2` pour `sthle022`, `0x1B988` pour les Discovery EU2, `0x1CEFE` pour les EU3 (TME).

Numéros de table pour `sthle022` (TME, `td5mapTableInfo.cpp`) : 9 limiteur de couple, 24 et 26 ralenti, 41 limiteur de fumée, 52 et 53 demande conducteur, 55 EGR, 61 et 62 densité carburant, 63 à 65 durées d'injection, 72 rapport cyclique wastegate, 77 consigne de suralimentation.

Capteurs, sur une base `sthle022` (Disco, positions relevées par observation, relatives au début de la partie carburant) :

| Réglage | Position | Valeurs |
| --- | --- | --- |
| Multiplicateur du débitmètre | `0x6AA` | 5388 d'origine ; 5000 (diviseur 1000) dans le « MAF patch » |
| Multiplicateur et décalage pression ambiante | `0x69C`, `0x6DC` | capteur 3 fils : 10410 et 1227 ; capteur 4 fils : 13171 et 267 |
| Plafond du capteur de pression collecteur | `0x686` | 836 d'origine, environ 242 kPa |
| Coupure de surpression (activation, retour) | `0x63E`, `0x640` | environ 1,42 bar d'origine |

Les numéros donnés par DiscoTd5 pour ses définitions TunerPro sont parfois décalés d'une unité par rapport à ceux de `TME` (limiteur de couple 8/9, durées 64 à 66) : identifier une table par son contenu.

## Réglages liés aux capteurs et à la boîte

(Disco)

* **Pression collecteur.** Entrée du calculateur : pont diviseur à 90,7 % puis conversion 10 bits sur 5 V. Capteur d'origine Bosch `0 281 002 205` : 400 mV à 20 kPa, 4650 mV à 250 kPa. Multiplicateur 29163, diviseur 1000, décalage −165, bornes brutes 93 à 836.
* **Au-delà de la borne haute**, le calculateur enregistre un défaut et remplace la mesure par une valeur par défaut : la chute brutale de débit (à-coups) vient de là, pas de la coupure de surpression.
* **Coupure de surpression** : elle porte sur la pression collecteur moins la pression ambiante. Elle ne joue que si ce seuil, ajouté à la pression ambiante, reste sous la borne haute du capteur. Relever le seuil sans vérifier ce point la rend inopérante.
* **Capteur ambiant et carto** : une carto EU2 avec un capteur 4 fils, ou l'inverse, fausse la lecture d'environ 10 kPa, donc la suralimentation autorisée.
* **Rapports de boîte** (réglages « Valid Gear Ratio ») : le calculateur déduit le rapport engagé du régime et de la vitesse. Sur les cartos à boîte manuelle, un écart de plus de 12 % désactive le régulateur de vitesse, ce qui arrive après un changement de rapport de transfert ou de taille de pneus.
* **EU3 seulement** : deux limiteurs supplémentaires (température d'échappement, survitesse du turbo) et une temporisation au démarrage quand le débitmètre est débranché.

([Sources](https://www.discotd5.com/td5-tuning/tech-note-no1-map-sensor-recalibration-and-replacement))

## Sommes de contrôle du calculateur

Deux blocs sont contrôlés, en additionnant tous les mots de 16 bits du bloc (Revill) :

| Bloc | Plage | Total attendu | Mot de vérification | Mot de correction |
| --- | --- | --- | --- | --- |
| Programme | `0x110000`–`0x139FFF` | `0xAA55` | `0x110410` | voir ci-dessous |
| Carburant | `0x13C000`–`0x13FFFF` | `0xA5A5` | `0x13C012` | dernier mot de la partie : `0x13C000 + longueur − 2` |

Le mot de vérification compte pour `0xFFFF` dans la somme. Tout ce qui dépasse la longueur de la partie carburant compte pour `0xFFFF`.

**Carburant : formule vérifiée** sur les 49 cartos de base (observé). Un fichier modifié sans recalcul garde la correction d'origine et devient faux.

**Piège dans Td5MapEditor** : `ComputeTablesCorrectionFromMapFile` additionne aussi le mot situé juste après la longueur annoncée (`rawOff <= tablesSize`). Ce mot n'est pas vierge dans les `.map` de base, et le résultat diffère de la bonne valeur de « ce mot + 1 » (`0x0601` pour `sthle022sttlp009`). Avec cette condition, aucune des 49 bases ne retombe sur sa correction (observé). Des fichiers modifiés portant exactement cet écart ont été rencontrés. Dans la version lue, l'écriture des corrections à l'enregistrement est mise en commentaire.

**Programme : point ouvert.** En complétant à `0xFFFF` la zone absente du `.map`, les bases publiques ne totalisent pas `0xAA55`. Revill situe la correction « par convention » à `0x139FFC`, hors du fichier. TME l'écrit à `0x110412` : pour `sthle022sttlp009`, la valeur d'origine `E695` y devient `DA94` pour que le total tombe juste. DiscoTd5 indique retrouver avec son plugin la somme d'usine du programme d'une carto neuve : il existe donc une plage ou une convention que nous n'avons pas. Ne pas écrire de programme tant que ce point n'est pas tranché.

## Vérification après écriture, et blocage

(Revill, Disco)

* Après l'écriture, l'outil lance la routine KWP2000 `31 02`. Le calculateur recalcule les deux sommes et, si elles sont justes, remplace les mots de vérification par `0x5AA5`.
* Au démarrage, il n'exécute le programme que si les deux mots valent `0x5AA5`. Sinon il reste en mode programmation, d'où l'on peut recommencer.
* Un fichier « à l'épreuve du blocage » a des sommes justes et les deux mots à `0xFFFF`.
* Un fichier dont les mots valent déjà `0x5AA5` (cas des `.map` courants) supprime cette protection : une écriture interrompue ou corrompue est prise pour valide, et le calculateur peut rester bloqué.
* Le plugin « Td5 MEMS Checksum » pour TunerPro recalcule les corrections et remet les mots à `0xFFFF` à l'enregistrement. Modifier ensuite le fichier avec un autre logiciel les rend fausses.

Règle pour ce projet, le jour où l'écriture sera abordée (niveau 3, banc d'abord) : recalculer les deux corrections, mettre les deux mots à `0xFFFF`, refuser tout fichier qui ne passe pas le contrôle.

## Comment le moteur utilise les tables

(Disco)

* **Dosage.** La demande conducteur (pédale et régime) fixe le débit demandé ; le limiteur de fumée (masse d'air et régime) puis le limiteur de couple (régime) ne peuvent que le réduire. Viennent ensuite les corrections d'altitude et de température, puis les tables de durée d'injection.
* **Interpolation** linéaire entre les points ; hors des axes, la valeur du bord est reprise.
* **Unités brutes** : masse d'air en 0,1 mg/coup, débit en 0,01 mg/coup.
* **Durées d'injection** : une table par avance (0, 5, 10° en EU2 ; 25° en plus en EU3), avec interpolation entre elles. Elles servent d'étalonnage des injecteurs.
* **Masse d'air** : calculée par la pression et la température en EU2, par le débitmètre en EU3. Modifier le multiplicateur du débitmètre n'agit donc pas sur le dosage d'un 10P.
* **Empilement d'origine** : le plafond du limiteur de couple est sous celui du limiteur de fumée, lui-même sous celui de la demande conducteur.

## Autres moyens de lecture et de récupération

(Disco)

* **MEMS3 Flasher** d'Andrew Revill lit et écrit un Td5 par la K-line avec un câble simple. Il n'est pas conçu pour ce calculateur : ne pas effacer les adaptations, et ne pas reflasher son fichier « EEPROM complète » par BDM, car le chargeur d'amorçage qu'il y met est celui d'un moteur essence.
* **Le code de base ne se lit pas par la prise OBD.** Seul le port BDM du calculateur, ou le dessoudage de la mémoire, donne une image complète.
* **Récupération par BDM** d'un calculateur bloqué : réécrire le programme et la partie carburant suffit et conserve le VIN. Secteurs de l'AM29F200BT : trois de 64 Ko, un de 32 Ko, deux de 8 Ko, un de 16 Ko.
* Les images `.bin` ont les octets inversés par rapport au `.map`.
* Le Nanocom efface et reprogramme les deux parties à chaque envoi. Les `.map` peuvent être liés à un appareil ou à un VIN, et porter un attribut interdisant la relecture par le Nanocom ; son effet sur une lecture par un autre outil est à vérifier.

## Lire et sauvegarder la carto en place

`python -m td5 sauvegarder-carto` lit la flash par `ReadMemoryByAddress` après l'accès sécurisé, puis `comparer-carto` la compare à des fichiers `.map` ([mode d'emploi](../tools/python/README.md#sauvegarder-la-carto)). **Essayé sur simulateur seulement.** Les faits viennent de `EI` et de sa capture d'un Nanocom lisant un NNN500030 (`Sniffing/MSB101181_with_NNN500030_Flash/READ_Memory.txt`) ; aucun code n'est repris.

| Élément | Trame, sans somme | Source |
| --- | --- | --- |
| Requête | `05 23 a2 a1 a0 40` : adresse sur 3 octets, 64 octets demandés | `EI`, capture |
| Réponse | `00 41 63` puis 64 octets : un premier octet nul, la longueur dans le deuxième | capture |
| Dernière page (`0x13FF00` à `0x13FFEF`) | blocs de 16 octets ; format exact de la réponse non observé, les deux sont acceptés | `EI` |

`EI` ne lit pas `0x13FFF0` à `0x13FFFF` : l'outil non plus. Il n'a pas été vérifié qu'un NNN000120 accepte ces lectures.

Pour contrôler une lecture avec un `.map` :

| Adresses lues | Position dans le `.map` |
| --- | --- |
| `0x110000`–`0x129006` | `0x00009`–`0x1900F` |
| `0x13C000`–`0x13FFFB` | `0x19010`–`0x1D00B` |

* Tolérer les mots de vérification (`0x110410`, `0x13C012`) et de correction (`0x110412`, `0x13C000 + longueur − 2`, peut-être `0x139FFC`).
* Comparer le carburant sur la longueur annoncée seulement.
* Programme identique mais carburant différent : la lecture est bonne, c'est une autre carto qui est en place.
* Conserver la lecture hors du dépôt, avant toute écriture.
