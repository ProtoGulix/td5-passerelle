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
| `21 20` | 4 | Options du calculateur, champ de bits | prouvé (détail plus bas) |
| `21 21` | 2 | Écart de régime au ralenti | prouvé |
| `21 23` | 4 | Pression atmosphérique | prouvé |
| `21 32` | 24 | Nom de la carto | prouvé |
| `21 37`, `21 38`, `21 45` | 2 | Vanne EGR, wastegate, volet d'admission (une seule source) | probable |
| `21 3B` | 35 | Défauts | prouvé |
| `21 3D` | 18 | Codage des injecteurs | prouvé |
| `21 40` | 10 | Irrégularité des cylindres | prouvé |
| `21 1E`, `21 36` | 2 | Contacteurs et relais (détail plus bas) | probable |
| `21 0E`, `21 24` | 16, 1 | Lus par d'autres outils avec les réglages | inconnu |
| `21 01`, `03`, `04`, `05`, `07`, `18`, `1F`, `23`, `33`, `39`, `3C`, `3E`, `3F`, `42`, `43`, `44`, `46`, `61` | voir le script | — | inconnu |

Les droits (`04`, `06`, `07`, `0E`) ne sont pas décodés.

## Série de tests

Application : Connexion → « Série de tests ». Chaque étape ouvre une session et lit tous les identifiants de la table ci-dessus (`LIDS_SERIE` dans `liste_blanche.rs`). Le rapport donne la première étape en entier, puis les seuls identifiants qui changent ; ceux qui bougent déjà au repos sont signalés.

Questions visées :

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

Champ de 32 bits (`0x09BC`), recalculé vers `0x123006`-`0x1230D0`. C'est un compte rendu, pas un réglage.

Les noms viennent du tableau « Feature flags » de la [référence Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App/blob/main/TD5_PROTOCOL_REFERENCE.md) (relevé dans l'outil MEMS Tools), noté `octet.bit`, octet 0 en tête de réponse. **Confirmé** : la source trouvée dans le programme colle au nom. **Publié** : nom seul, le programme met une constante. Bit 0 = poids faible du mot de 32 bits.

| Bit | `octet.bit` | Nom | Source dans le programme (`sttlp`) | État |
| --- | --- | --- | --- | --- |
| 24 | 0.0 | Compte-tours | carto a5+`0x58E` > 0 ; règle la fréquence de sortie | confirmé |
| 25 | 0.1 | Wastegate pilotée | a5+`0x60C` > 0 ; mis sur Discovery seulement | confirmé |
| 26 | 0.2 | Volet d'admission EGR | a5+`0x4A6` > 0 ; EU3 seulement | confirmé |
| 27 | 0.3 | Contacteur d'embrayage | embrayage vu actif (`0x9AD` bit 6), ou boîte auto | confirmé |
| 28 | 0.4 | Régulateur de vitesse | une entrée du régulateur vue active | confirmé |
| 29 | 0.5 | Voyant du régulateur | toujours 0 | publié |
| 30 | 0.6 | Support moteur actif | toujours 0 | publié |
| 31 | 0.7 | Pédale 3 pistes (0 = 2 pistes) | mis à 0 si le test de la piste 3 échoue (`0x123710`) | confirmé |
| 16 | 1.0 | Climatisation | interrupteur de clim vu actif (`0x9AD` bit 1) | confirmé |
| 17 | 1.1 | Ventilateur de radiateur | toujours 1 | publié |
| 18 | 1.2 | Ventilateur auxiliaire | toujours 0 | publié |
| 19 | 1.3 | Vitesse véhicule | mot a5+`0x434` nul | probable |
| 20 | 1.4 | Modulateur EGR | a5+`0x48A` > 0 | probable |
| 21 | 1.5 | Sonde d'air extérieur | toujours 1 | publié |
| 22 | 1.6 | « Fuel used » | toujours 0 | publié |
| 23 | 1.7 | Jauge de température | toujours 1 | publié |
| 11 | 2.3 | Sonde de carburant | toujours 1 | publié |
| 0 | 3.0 | Bus CAN | contrôleur CAN présent, testé à `0x110B16` | confirmé |
| 1 | 3.1 | SLABS | a5+`0x43A` > 0 ; Discovery seulement | confirmé |
| 2 | 3.2 | Voyant MIL | toujours 1 | publié |
| 3 | 3.3 | Boîte automatique | a5+`0x59A` = 1 (`0x123732`) | confirmé |
| 7, 10 | 3.7, 2.2 | absents du tableau | toujours 1 | inconnu |

Vérifications sur les [49 cartos de base](https://github.com/Luca72/Td5MapEditor), rangées d'après ses libellés :

* bits 1 et 25 : tous les Discovery, aucun Defender ; bit 26 : toutes les EU3 et elles seules ; bits 20 et 24 : les 49. Avec l'émulateur (PR 28), changer le mot de carto ne change que son bit.
* a5+`0x59A` (`0x59C` sur les autres EU2) : 1 sur les 6 EU2 automatiques, 0 sur les 6 manuelles. Non vérifié en EU3.

**Les bits 16, 27 et 28 ne sont pas des réglages** (probable) : le drapeau (`0xF72`) est posé à la première fois que l'entrée est vue active, et rien ne l'efface avant la réinitialisation de la mémoire vive. Juste après la mise du contact il peut valoir 0, puis passer à 1 en actionnant l'organe.

Les autres bits « confirmés » ou « publiés » sont fixés par le programme ou sa carto : les changer revient à modifier la carto. Ce que fait l'écriture « options montées » d'un Nanocom reste inconnu.

## Contacteurs (`21 1E`) et sorties (`21 36`)

Le programme recopie des entrées anti-rebond dans `0x0C38`-`0x0C39` ; les noms publiés (même référence) suivent les mêmes groupes. Octet 0 = premier octet de données.

| `21 1E` | Nom | État |
| --- | --- | --- |
| 0.0 | Second contact de frein | probable |
| 0.1 | Embrayage (0 = enfoncé) | confirmé : entrée à polarité réglée par la carto, et relevé publié sur Defender 1999 |
| 0.2, 0.3, 0.4 | Régulateur : marche, réglage, reprise | confirmé : ce sont les entrées du bit 28 de `21 20` |
| 1.1 | Contact | probable |
| 1.2 | Demande de ventilateur de clim | probable |
| 1.3 | Interrupteur de clim | confirmé : entrée du bit 16 |
| 1.5 | Liaison antidémarrage | probable |
| 1.6 | Boîte de transfert en gamme courte | probable |
| 1.7 | Frein (0 = enfoncé) | probable (relevé publié) |
| 1.0, 1.4 | — | inconnu |

### Régulateur : ce qui coche le bit 28

Trois entrées, chacune vue active à l'état bas, après anti-rebond : marche (port `$FA19` bit 2, ECM C0658 broche 15), réglage (`$FA19` bit 5, broche 11), reprise (`$FA19` bit 6, broche 17). Broches : [relevé Ekaitza_Itzali](https://github.com/EA2EGA/Ekaitza_Itzali/tree/master/Sniffing) sur un calculateur MSB, concordant avec les bits du programme. Une seule suffit (`0x113666`), et rien n'efface le drapeau avant la réinitialisation de la mémoire vive (probablement à la coupure du contact, non vérifié). Sur le schéma Defender 2002, les broches 11, 15 et 17 du C0658 ne sont pas câblées : sur un Defender sans régulateur, un bit 28 à 1 indique une activation parasite, par exemple à la mise sous tension (hypothèse). `21 1E` au repos départage : bits 0.2 à 0.4 tous à 0, activation passée ; un bit à 1, entrée active en permanence.

`21 36` (publié, non vérifié) : 0.1 ventilateur ; 1.0 relais principal, 1.2 pompe, 1.3 compresseur de clim, 1.4 voyant MIL, 1.5 voyant de préchauffage, 1.6 relais de préchauffage.

## Défauts et options

* **Sorties (octets 9, 10, 13, 14 : ventilateur, pompe, compte-tours, boîte / ABS, clim, MIL, préchauffage)** : le mot présent `0x0622` vient directement de la lecture des étages (`0x117E14`), le mot mémorisé `0x0F6A` en est la copie confirmée. **Aucun mot de carto ni bit d'option n'est lu sur ce chemin** (probable : un filtrage ailleurs n'est pas exclu). Mettre une option à zéro ne ferait donc pas taire le défaut.
* **`0x1267B6`** est le masque de l'effacement des défauts, pas un réglage.
* **Octet 26 (régulateur)**, mot `0x0C35` : 26-1 vitesse absente, 26-2 défaut système, 26-3 accélération, 26-7 et 26-8 boutons (libellés connus, emplacements concordants).
* **26-4 et 26-6**, non décrits ailleurs (probable) : régime hors de la plage du régulateur (a5+`0x300`-`0x302`) et vitesse hors de sa plage (a5+`0x312`-`0x314`), `0x11B38E`. À l'arrêt ce sont des états normaux, pas des pannes ; ils ne sont mémorisés que régulateur engagé.

## Autres identifiants

Noms publiés par la même référence, non vérifiés ici : `21 1A` températures, `21 1C` pression et débit d'air, `21 1D` débit injecté et limites, `21 21` écart de ralenti, `21 23` pression atmosphérique, `21 37`, `38`, `45` EGR, wastegate, volet, `21 40` irrégularité par cylindre.

### Compte-tours

* **Réglage** (probable) : a5+`0x58E`, dans la partie carburant de la carto. La fréquence de sortie vaut régime × cette valeur / 600 Hz (`0x117C5C`), remplacée par 3000 tr/min en test d'actionneur, d'où l'identification. Nul : pas de signal.
* **Défaut présent 14-3 / 14-4** (prouvé pour la mécanique) : bits 2 et 3 du mot RAM `0x622`, rempli par la lecture QSPI des étages de sortie (`0x117E14`). C'est une **mesure en direct** du circuit. La carto ne la masque pas à cet endroit.
* **Défaut mémorisé 10-3 / 10-4** : mot `0xF6A`, copie du précédent après confirmation (`0x118414`). L'effacement le remet à zéro ; il revient tant que le présent reste.
* La sortie boîte / ABS n'a pas de bit d'option dans `21 20`.

## Ce que seule la voiture peut trancher

* La polarité et le comportement de chaque contacteur (`21 1E`, `1F`, `39`) : série de tests.
* Que les bits 16, 27, 28 de `21 20` passent à 1 en actionnant clim, embrayage, régulateur après une mise du contact.
* Les sorties `21 36` moteur tournant.
* La cause réelle de 14-3 / 14-4 (câblage, instrument) : mesure sur le circuit.

Étapes utiles de la série : Repos ×2, Frein, Embrayage, Accélérateur, Ralenti ; Climatisation et Régulateur si montés. Les autres sont facultatives.
