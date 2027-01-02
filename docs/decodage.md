# Suivi du décodage du calculateur

Document à mettre à jour dans toute PR qui décode quelque chose. Trames : [protocole-td5.md](protocole-td5.md), conversions : [donnees/mesures-td5.csv](donnees/mesures-td5.csv).

**Dépôt public** : ni octets lus sur un véhicule, ni VIN, ni antidémarrage, ni extrait d'une sauvegarde ou du programme. Seulement des adresses, des longueurs et des rôles.

**États** : *prouvé* (réponse observée sur un NNN et rôle établi par le programme ou des sources concordantes), *probable* (indices concordants), *inconnu*.

## Profils par programme

Ce qui dépend du programme est dans [donnees/profils-programmes.csv](donnees/profils-programmes.csv), compilé dans l'application : adresses en mémoire vive, bits de `21 20`, `21 1E` et `21 36`. L'état de preuve des sections ci-dessous vaut pour `sttlp009`.

Les autres profils (12 NNN et 15 MSB) viennent d'une analyse **statique** des binaires TestBook publiés sur [andrewrevill.co.uk](https://www.andrewrevill.co.uk/) (MapFirmwareLibrary, non déposés ici). Rien n'a été émulé ni essayé sur véhicule. Les 13 NNN ont les mêmes 38 identifiants du service 21, de mêmes longueurs.

| Programmes | Charge | Compteur |
| --- | --- | --- |
| `sttlp009` `sttlp010` `sttdp010` `sutdp014` `sutzp005` | `0x0DAA` | `0x0F5C` |
| `sttdp009` `sutdp012` `sutzp004` | `0x0DA8` | `0x0F58` |
| `svtnp003` `svtnp005` `svtnp006` | `0x0DB6` | `0x0F78` |
| `swtnp004` `swtnp006` | `0x0DB8` | `0x0F7C` |

* Adresses : motifs d'instructions dans les 13 binaires ; compteur recoupé avec la table de corrélation de MEMS Tools, charge avec la seconde entrée `42` de la table 21.
* `21 20`, `21 36` et `21 1E` (les deux octets) : mêmes positions d'écriture que sur `sttlp009` dans les 48 binaires. Le sens des bits en est déduit, les sources des entrées n'ont pas été comparées.

### MSB

15 programmes, même méthode et mêmes réserves (statique, aucun véhicule). Charge : seconde entrée `42`, confirmée dans chaque désassemblage.

| Programmes | Charge | Compteur |
| --- | --- | --- |
| `sttdp005` `sttlp003` `sutdp006` | `0x083A` | `0x09E8` |
| `sttdp006` `sttlp005` `sutdp007` `sutzp001` | `0x0844` | `0x09F0` |
| `sttdp007` `sutdp008` `sutzp002` | `0x084C` | `0x09F4` |
| `sttdp008` `sutdp009` `sutzp003` | `0x085C` | `0x0A04` |
| `sttlp006` | `0x0854` | `0x0A00` |
| `sttlp007` | `0x085E` | `0x0A08` |

* Service 21 : identifiants du NNN sauf `44` et `61`. `21 32` a la même forme.
* `21 1B` : 8 octets, contre 10 sur NNN. Les sources de [protocole-td5.md](protocole-td5.md) disent l'inverse : à trancher sur véhicule, la piste 3 est douteuse d'ici là.
* Effacement : la routine `31 DD` existe ; le service `14` est absent.
* **Non vérifié** : ouverture de session, clé, plage acceptée par `23`. La lecture et la sauvegarde de la carto restent écrites pour le NNN.

[MEMSTools](https://www.andrewrevill.co.uk/) contient des noms de tables (`MemsMapper.LandRoverTd5.def`), non recoupés ici : table 23 « Idle - Integral Gain » (rôle inconnu chez nous), table 5 « Torque Limiter Low Range » (contredit notre « linéarisation débitmètre », à vérifier). Les positions des mesures (`mesures-td5.csv`) et le codage `21 3D` restent communs, ce qui n'est **pas vérifié** sur d'autres programmes.

Pour un autre programme : sauvegarder sa mémoire, refaire l'analyse, ajouter ses lignes. Sans profil, aucune lecture mémoire vive ; les bits sont ceux de `sttlp009`, signalés « non vérifiés ».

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
| autres | voir le script | Voir « Autres identifiants » | |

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

Écriture : routine `31 DF`, voir plus bas. Inconnu : correspondance octet ↔ lettres des codes, et ordre des places par rapport aux cylindres.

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
| 31 | 0.7 | Pédale 3 pistes (0 = 2 pistes) | drapeau posé par la commande `30 C1` (`0x123768`) ; sa mémorisation n'est pas retrouvée | probable |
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
| 0.0 | Second contact de frein | probable : entrée `$FA11` bit 2, lue avec le frein par la logique du régulateur (`0x113666`) ; inchangée pédale enfoncée sur un Defender sans régulateur, sans doute non câblée |
| 0.1 | Embrayage (0 = enfoncé) | confirmé sur véhicule |
| 0.2, 0.3, 0.4 | Régulateur : marche, réglage, reprise | confirmé : ce sont les entrées du bit 28 de `21 20` |
| 1.1 | Contact | confirmé : entrée `$FA11` bit 0, qui conditionne une grande partie du programme ; à 1 sur véhicule contact mis |
| 1.2 | Demande de ventilateur de clim | probable : se combine à deux seuils de température (`0x123606`) pour commander `0x0F51` bit 1 (`0x11F1DE`) |
| 1.3 | Interrupteur de clim | confirmé : entrée du bit 16 |
| 1.5 | Liaison antidémarrage | probable : change sans action sur une commande |
| 1.6 | Boîte de transfert en gamme courte | probable : à 1, le programme ne détecte plus le rapport engagé (`0x11F264`) |
| 1.7 | Frein (0 = enfoncé) | confirmé sur véhicule |
| 1.0, 1.4 | — | inconnu |

### Régulateur : ce qui coche le bit 28

Trois entrées, chacune vue active à l'état bas, après anti-rebond : marche (port `$FA19` bit 2, ECM C0658 broche 15), réglage (`$FA19` bit 5, broche 11), reprise (`$FA19` bit 6, broche 17). Broches : [relevé Ekaitza_Itzali](https://github.com/EA2EGA/Ekaitza_Itzali/tree/master/Sniffing) sur un calculateur MSB, concordant avec les bits du programme. Une seule suffit (`0x113666`), et rien n'efface le drapeau avant la réinitialisation de la mémoire vive (probablement à la coupure du contact, non vérifié). Sur le schéma Defender 2002, les broches 11, 15 et 17 du C0658 ne sont pas câblées : sur un Defender sans régulateur, un bit 28 à 1 indique une activation parasite, par exemple à la mise sous tension (hypothèse). `21 1E` au repos départage : bits 0.2 à 0.4 tous à 0, activation passée ; un bit à 1, entrée active en permanence.

`21 36` (publié, non vérifié) : 0.1 ventilateur ; 1.0 relais principal, 1.2 pompe, 1.3 compresseur de clim, 1.4 voyant MIL, 1.5 voyant de préchauffage, 1.6 relais de préchauffage.

## Défauts et options

* **Sorties (octets 9, 10, 13, 14 : ventilateur, pompe, compte-tours, boîte / ABS, clim, MIL, préchauffage)** : le mot présent `0x0622` vient directement de la lecture des étages (`0x117E14`), le mot mémorisé `0x0F6A` en est la copie confirmée. **Aucun mot de carto ni bit d'option n'est lu sur ce chemin** (probable : un filtrage ailleurs n'est pas exclu). Mettre une option à zéro ne ferait donc pas taire le défaut.
* **`0x1267B6`** est le masque de l'effacement des défauts, pas un réglage.
* **Octet 26 (régulateur)**, mot `0x0C35` : 26-1 vitesse absente, 26-2 défaut système, 26-3 accélération, 26-7 et 26-8 boutons (libellés connus, emplacements concordants).
* **26-4 et 26-6**, non décrits ailleurs (probable) : régime hors de la plage du régulateur (a5+`0x300`-`0x302`) et vitesse hors de sa plage (a5+`0x312`-`0x314`), `0x11B38E`. À l'arrêt ce sont des états normaux, pas des pannes ; ils ne sont mémorisés que régulateur engagé. Sur véhicule, 26-4 disparaît au ralenti et 26-6 reste à l'arrêt.

## Air mesuré, air attendu, surveillance EGR

**Air attendu** (`21 1D` @4, `0x11CC8A`), en 0,1 mg par coup : pression collecteur (0,01 kPa) × 1736 / température d'admission (K × 10). C'est la loi des gaz parfaits à 100 % de remplissage pour 498 cm³ : ni table de remplissage, ni correction à ce stade. Vérifié sur trois traces du 31/12 (rapport médian 0,9999, 1 % - 99 % : 0,97 - 1,03).

**Air mesuré** (`21 1D` @2, `0x11A5C8`) : débit du débitmètre (0,1 kg/h) × 33 333 / (régime × 5), plafonné à 3 000 mg. Vérifié sur les mêmes traces. Sur ce véhicule le débitmètre rend environ 4 kg/h figés : 13 à 36 mg mesurés pour 550 à 890 mg attendus. Débitmètre ou son circuit hors service.

**Seuil jugé anormal** (`0x11E22C`-`0x11E39C`) : le programme ne compare pas le mesuré à l'air attendu ci-dessus, mais à une **consigne d'air** (`0x0B52`, issue de cartographies). L'écart mesuré − consigne (`0x0B74`) n'est surveillé que si la consigne est entre a5+`0x498` et a5+`0x49A` (300 à 600 mg) :

| Écart, pendant a5+`0x4A0` (10 s) | Défauts (présent / mémorisé) |
| --- | --- |
| sous a5+`0x49C` (−150 mg) | 24-4 / 20-4, « EGR bloquée ouverte » |
| au-dessus de a5+`0x49E` (+150 mg) | 24-5 / 20-5, « EGR bloquée fermée » |

Seuils et bits confirmés à l'émulateur, libellés concordants avec [donnees/defauts-td5.csv](donnees/defauts-td5.csv). Valeurs de la carto 160 ch étudiée. La surveillance a en plus des conditions d'activation (températures, autres défauts, une entrée non identifiée `0xFA11` bit 5) non détaillées. Aucun autre test de vraisemblance du débitmètre n'a été trouvé parmi les lecteurs de la valeur mesurée (probable) : en dehors de l'EGR, son autre lecteur est la boucle de correction EGR.

## `24-8` : bus CAN

Contrepartie présente de `19-8` (`0x1109C6` lève les deux ensemble quand la puce CAN ne devient pas prête). Levé seul (`0x1109FC`) quand le test mémoire de la puce échoue (`0x110B16`), ce qui arrive aussi quand il n'y en a pas : c'est le même test que le bit 0 de `21 20`. Rejoué à l'émulateur. Sur un calculateur sans CAN, `24-8` revient donc à chaque remise sous tension : **sans conséquence** (probable), et l'effacer ne le fait pas disparaître durablement.

## `21 43` : tensions brutes des capteurs

16 mots (`0x0680`), un par voie, 0 à 1023 pour 0 à 5 V à l'entrée du convertisseur (échelle probable). Voie n aux octets 2n et 2n+1. La routine `0x1105D6` les compare à des seuils de la carto et lève les défauts des octets 1 à 6 : l'ordre des voies colle bit pour bit à [donnees/defauts-td5.csv](donnees/defauts-td5.csv).

| Voie | Signal | Voie | Signal |
| --- | --- | --- | --- |
| 0 | Température d'air d'admission | 8 | Diagnostic volet EGR |
| 1 | Température de carburant | 9 | Diagnostic wastegate |
| 2 | Température de liquide | 10 | Diagnostic dépression EGR |
| 3 | Tension batterie | 11 | Diagnostic jauge de température |
| 4 | Référence des capteurs | 12 | Pression de collecteur |
| 5 | Température d'air extérieur | 13 | Pédale, piste 2 |
| 6 | Alimentation de la pédale | 14 | Débitmètre |
| 7 | Pression atmosphérique | 15 | Pédale, piste 1 |

* Voie c de 0 à 7 : défaut `02-(c+1)` (trop haut) ou `06-(c+1)` présent, `04-(c+1)` (trop bas) ; voies 8 à 15 : octets `01`, `03`, `05`. Hors plage = défaut immédiat dans l'octet présent, mémorisé après un anti-rebond (a5+`0x1E`, `0x20`, `0x22`).
* Réglages : seuils bas a5+`0x64E`, hauts a5+`0x66E`, conversion `brut × a5+0x68E / a5+0x6AE + a5+0x6CE`. Un seuil haut ≥ 1023 ou un seuil bas ≤ 0 désactive la surveillance de la voie par cette routine, ce que fait la carto pour la plupart des voies.
* Lue sur véhicule par la « série de tests » de l'app. Recoupements : voies 3, 4, 6, 7 converties avec les réglages de la carto (tensions et pression attendues, identiques à `21 23`), voie 12 identique à `21 1C`, voies 15 et 13 identiques aux deux pistes de `21 1B`, au repos comme pédale enfoncée.
* La table des défauts donne « pédale 1 » aux bits 5 et « pression de collecteur » aux bits 8 des octets 1, 3, 5 : d'après le programme et ces recoupements, c'est l'inverse.
* La voie 11 (jauge de température) change fortement d'une lecture à l'autre : sortie modulée échantillonnée à un instant quelconque (probable).
* Non expliqué : la voie 2 reste au maximum, la voie 1 ne suit pas une seule des températures de `21 1A`.

## Rapport engagé

`0x11F24A` compare `vitesse × 100000 / régime` à six valeurs (a5+`0x720`), tolérance a5+`0x512` / `0x514`. Rien si l'entrée de gamme de transfert (`0x09A7` bit 4) est au repos.

## Commandes `31` restantes

Lu dans le programme (probable), aucune n'a été envoyée. **Plusieurs écrivent la mémoire du calculateur.**

| Routine | Rôle |
| --- | --- |
| `00`, `01` | Copient du code en mémoire vive et l'exécutent : effacement ou programmation de la flash |
| `E0`, `E1`, `E6` | Liées au même chargement |
| `04` | Lit des enregistrements de 46 octets dans le secteur d'identification (`0x13A000`, celui du VIN) ; non étudiée davantage |
| `C3` | Pose un drapeau (`0x0F49` bit 2) dont aucun lecteur n'a été trouvé |
| `C8` | Moteur arrêté : somme des mots de `0x110000` à `0x13FFFF`, attendue `0xAA55` |
| `C9`, `D6`, `E2` | Rechargement ou remise à zéro : `C9` recharge les valeurs apprises depuis la table `0x127488`, `D6` recharge la carto |
| `CC`, `CD`, `D2`, `D4`, `D9`, `DA` | Lecture et écriture de mots de mémoire non volatile par adresse (0 à 255) |
| `DC` | Écrit deux valeurs internes (`0x0648`, `0x064A`), rôle inconnu |
| `C0`, `D0`, `D1`, `D7` | Antidémarrage, non étudiées |

## Table des services

La table `0x125A9C` contient : `10`, `11`, `14`, `17`, `18`, `1A`, `20`, `21`, `23`, `27`, `2C`, `30`, `31`, `32`, `33`, `34`, `36`, `37`, `3B`, `3D`, `3E`, `82`, `83`, `A0`. Les droits de session se lisent dans cette table ; le balayage à l'émulateur ne permet pas de les vérifier (le banc fabrique une réponse positive même quand la demande est ignorée).

Lu dans le code, non exécuté : un sous-code de `10` (`0x85`) fait sauter le programme dans le code de base (`0x100000`), probablement l'entrée en reprogrammation. À ne jamais envoyer.

## Sorties et voyants

Le programme construit le masque des sorties actives (`0x119320`) dans l'ordre des octets de défaut de sortie, dont les noms sont [publiés](https://github.com/Leijoma/discovery2-diag). L'attribution concorde sur les six sorties déjà connues (ventilateur de clim, pompe, compresseur, MIL, voyant et relais de préchauffage) ; les autres en sont déduites.

| Sortie | Commande | `21 36` | État |
| --- | --- | --- | --- |
| Voyant de préchauffage | `30 AB` | 1.5 | broche activée à l'émulateur, jamais essayé sur véhicule |
| Voyant de régulateur de vitesse | aucune trouvée | 0.0 | déduit ; piloté par la logique du régulateur |
| Ventilateur de radiateur | `30 A5` | 1.1 | déduit ; jamais activé par le programme |
| Support moteur actif | `30 AC` | 0.2 | déduit ; jamais activé par le programme |
| Consommation de carburant (impulsions) | aucune trouvée | 1.7 | déduit |
| Compte-tours, boîte de vitesses / ABS | `30 B7`, inconnue | — | sorties à impulsions |
| Interne : aiguillage des sondes de température | `30 AE` | — | déduit ; **ne pas commander** |

La pression d'huile ne passe pas par le calculateur : sur le schéma Defender 2002, le manocontact `C0187` allume directement le témoin du combiné (fil WN). Le témoin de charge vient de l'alternateur.

### `AE` : aiguillage des sondes

Les sondes de liquide et de carburant partagent une voie de mesure (`0x04F4`). La sortie `AE` choisit laquelle : le programme la bascule, attend environ 50 ms, puis lit (`0x123560`-`0x123700`). La forcer fausserait les deux températures (déduit).

## Temporisations

L'interruption périodique (`0x117BC4`, vecteur `0x52`, période réglée à 8) décrémente les temporisations par groupes : chaque appel, tous les 10, tous les 1024, puis par 60 et 3600. Avec une horloge de référence de 32,768 kHz (déduit, cohérent avec les 1024 appels par seconde), un appel vaut 0,977 ms et le groupe suivant 9,77 ms. Le compteur `0x0F5C` avance d'une unité tous les 1024 appels : **des secondes sous tension**.

## Tables sans rôle : comparaison aux 49 cartos de base

Numérotation concordante avec [Td5MapEditor](https://github.com/Luca72/Td5MapEditor) sur les Defender EU2, qui ne nomme aucune des 16 (il nomme la 74 : jauge de température). Là où elles sont retrouvées avec les mêmes axes, leur contenu est identique d'une carto à l'autre, sauf 27 et 69 : les cartos ne permettent pas de les nommer.

* `7`, `10`, `11`, `12`, `33`, `40`, `43`, `75`, `76` : neutres (100 % ou zéro), donc sans effet (probable).
* `8`, `20` : constantes.
* `13`, `15`, `23`, `27`, `69` : variables, rôle toujours inconnu.

## Temps de charge des injecteurs

Lecture `05 23 00 0D AA 0A E9`, réponse `0B 63` + 10 octets + somme : cinq mots, injecteurs 1 à 5 (l'ordre suit les bits des défauts `27`/`28`). Seuils de la carto d'origine : défaut « trop long » à partir de 450, « trop court » jusqu'à 250, court-circuit jusqu'à 2 ; `0x8000` : pas de mesure. Unité non établie. Mesure faite moteur tournant. Exécuté à l'émulateur, jamais sur véhicule.

Compteur : `05 23 00 0F 5C 04 97`, réponse `05 63` + 4 octets + somme.

## Identification et antidémarrage (lecture seule, compréhension uniquement)

Pas de routine écrite ni essayée : ce qui suit vient seulement de la lecture du programme.

### VIN

Stocké dans une liste circulaire à `0x13A000` (secteur d'identification), enregistrements de 46 octets, 80 emplacements (`0x115444`, `0x1154BC`). Le programme cherche le premier `0xFF` pour trouver la fin, donc le dernier enregistrement valide juste avant ; chaque écriture ajoute un enregistrement plutôt que d'effacer (ménage la flash). `21 1A 87` (et `3B 87` pour l'écriture) lisent/écrivent ce secteur : réponse standard « ReadEcuIdentification ». Sur véhicule (02/01/2027, `1A 87`) : le VIN est en tête, **11 caractères ASCII puis les 6 chiffres de série en BCD sur 3 octets** ; le sens des octets suivants n'est pas établi. Ce VIN est celui enregistré dans le calculateur, pas forcément celui du véhicule (calculateur d'échange). Rien dans le programme ne compare le VIN ailleurs (pas de contrôle croisé trouvé) : **probable**, il sert à l'identification seule, pas à l'autorisation de démarrer.

### Antidémarrage

Deux éléments distincts, tous deux en lecture par `21` :

* **`21 18`** : état d'un dialogue à plusieurs étapes avec le boîtier d'alarme (`0x121D00`-`0x121EA2`), 0 à 6. Correspond au déroulé d'un échange de code, pas à un verdict.
* **`21 24`** : résultat, sur un octet distinct (`0x1240B0`) : 0 = pas encore vérifié, 1 = autorisé, 2 = refusé.

Le dialogue s'appuie sur un second secteur de flash à `0x13B000`, même mécanique que le VIN mais enregistrements de 20 octets sur 200 emplacements (`0x1169E0`-`0x116B12`) : une mémoire à part, probablement les données partagées avec le boîtier d'alarme. Leur contenu n'a pas été regardé plus avant (hors du périmètre demandé).

### Structure des deux mémoires

Même mécanique pour les deux (`0x115444`/`0x1154BC`/`0x1155AC` pour le VIN, `0x1169FC`/`0x116A88`/`0x116B0E` pour l'antidémarrage) : une liste circulaire en flash, chaque écriture ajoute un nouvel enregistrement (jamais de ré-écriture sur place), le programme trouve le dernier valide en cherchant le premier `0xFF`.

| | VIN (`0x13A000`) | Antidémarrage (`0x13B000`) |
| --- | --- | --- |
| Taille d'un enregistrement | 46 octets | 20 octets |
| Emplacements | 80 | 200 |
| Lu/écrit par | `21`/`3B` `87` | `21`/`3B` `8A` |

Un enregistrement est exactement la donnée envoyée par `3B 87`/`3B 8A` (sans l'en-tête de trame) ; rien d'autre n'a été regardé dans l'enregistrement de l'antidémarrage (hors périmètre, pour ne pas s'approcher d'une routine d'apprentissage).

Une lecture directe par le service `23` (déjà documenté plus haut) atteindrait ces deux zones comme le reste de `0x110000`-`0x13FFFE` : `23 13 A0 00` pour le VIN, `23 13 B0 00` pour l'antidémarrage, longueur selon le nombre d'octets voulus. Non essayé.

## Tables restantes, lues pour comprendre sans certitude

Les 5 dernières tables sans rôle confirmé, devinées par leurs entrées et leur emplacement dans le code (**probable seulement**, non vérifié à la voiture ni par une source externe) :

| Table | Entrées | Rôle probable |
| --- | --- | --- |
| 13 | Régime | Limite de variation du régulateur de vitesse selon le régime |
| 15 | Température de liquide | État thermique (rôle précis non élucidé) |
| 23 | Écart de pression (−75 à 70) | Correction liée à une pression (EGR ou suralimentation) |
| 27 | Température de liquide | Durée de préchauffage selon la température au démarrage |
| 69 | Température d'air, pression atmosphérique | Limite liée à l'altitude et à la température (dérating) |

## Ce qu'il reste en mémoire non volatile

Recherché : tout appel à la routine d'écriture flash (`0x1E00`), pour trouver les zones écrites ailleurs que le VIN et l'antidémarrage.

* **VIN et antidémarrage** : déjà vus plus haut.
* **Mémoire des défauts** : persiste après coupure du contact (observé : l'effacement reste acquis), mécanisme d'écriture non retrouvé aujourd'hui.
* **Codes injecteurs** (`21 3D`) : mémoire à part (EEPROM série), pas la même flash ; déjà documenté.
* **Une routine d'effacement complet de la flash**, programme et cartographie compris, appelée par le même mécanisme que le VIN/l'antidémarrage (`SID 33`, identifiants `00`/`01`) : c'est le pendant du mode de reprogrammation déjà signalé et mis de côté. Pas étudiée davantage, à ne jamais déclencher.
* **Un petit compteur RAM** (`0x0812`/`0x0600`, indices `0x046C`/`0x0470`) à côté de ces routines : rôle inconnu, pas creusé.

Rien d'autre d'utilisable en lecture n'est apparu. La mémoire des défauts reste la seule zone non volatile intéressante pour l'app, déjà accessible par `17`/`18`/`14`.

## Conditions des défauts

Lu dans le programme (probable), seuils en carto, voir [donnees/reglages-a5.csv](donnees/reglages-a5.csv). « Repli » : le calculateur remplace la mesure par la valeur de carto indiquée.

| Défauts | Condition | Code |
| --- | --- | --- |
| `01`-`06` | Tension de capteur hors des seuils (détail plus haut) | `0x1105D6` |
| `01-7`, `03-7`, `05-7` | Débitmètre hors de a5+`0x29E`/`0x2A0` sous le régime a5+`0x29A`, `0x2A2`/`0x2A4` au-dessus ; minimum 0 = pas de contrôle bas | `0x11A6A8` |
| `16-n` mémorisé, `18-n` présent | Repli après un défaut de capteur : 1 atmosphère, 2 liquide, 3 air, 4 carburant, 5 batterie, 6 alimentation de pédale, 7 débitmètre, 8 collecteur | `0x11A06C`-`0x11A480` |
| `25-3`, `24-7` | Même mécanisme pour la voie 2 (libellé « boîte automatique » de `24-7` douteux) | `0x11A3B6` |
| `15-2` | Survitesse moteur (a5+`0x168`) | `0x111FF4` |
| `17-1`, `15-3`, `15-5` / `17-2`, `15-4`, `15-6` | Température de liquide / de carburant au-dessus (a5+`0x5A4`) ou en dessous (a5+`0x5A6`) d'un seuil | `0x1235F0` |
| `19-7`, `23-7` | Moteur arrêté, pression de collecteur et atmosphérique écartées de plus de a5+`0x2B6` | `0x11A78C` |
| `19-6`, `23-6` | Signal vilebrequin parasité au-delà de a5+`0x286` | `0x11A8A0` |
| `20-1`, `24-1`, `23-5` | Pression sous la consigne (table 77) de plus de a5+`0x63C` pendant a5+`0x638` ; contrôle actif au-delà d'un régime et d'un débit (a5+`0x644`-`0x64A`) | `0x125440`-`0x125550` |
| `20-2`, `24-2`, `24-3` | Pression de collecteur − atmosphère au-dessus de a5+`0x63E` pendant a5+`0x642` | `0x125350` |
| `21-2`, `25-2`, `27`-`35` | Temps de charge de chaque injecteur : plus long que a5+`0x56E`, plus court que a5+`0x570`, court-circuit sous a5+`0x572`, absent = circuit ouvert ; commutateur haut après 5 défauts | `0x11776C`-`0x1178E0` |
| `21-4`/`25-4`, `21-5`/`25-5` | Piste 1 / 2 de pédale hors de a5+`0x374`-`0x376` / `0x37A`-`0x37C` | `0x11C500`-`0x11C620` |
| `25-7` | Pistes de pédale incohérentes (a5+`0x36E`, variante à trois pistes) | `0x11C3B0` |
| `16-6`, `18-6`, `21-6`, `25-6` | Alimentation de pédale hors plage ; défaut de pédale combiné | `0x11C750` |
| `22-1`, `26-1` | Signal de vitesse absent (a5+`0x436`, `0x44C`) | `0x1141F0` |
| `22-3`/`26-3`, `22-7`/`26-7`, `22-8`/`26-8`, `26-2` | Régulateur : accélération trop forte, bouton bloqué (durées a5+`0x2FA`, `0x2FC`) ; `26-2` résume | `0x11B000`-`0x11B590` |
| `25-8`, `21-8` | Codage injecteurs illisible cinq fois de suite | `0x117180` |

* **Aucune condition étudiée** : bus CAN `19-1` à `19-3`, `23-1` à `23-4` ; `21-1`, `25-1` (lié à la vitesse, sens inconnu) ; `16-1`/`16-2` de la table publiée (« relais de pompe », « vilebrequin ») ne collent pas au programme.

## Réglages de la carto

[donnees/reglages-a5.csv](donnees/reglages-a5.csv) : les 77 tables de l'index (`0x13E8E2`, numéros identiques à ceux de [Td5MapEditor](https://github.com/Luca72/Td5MapEditor)) avec taille et entrées, et les scalaires lus à travers a5. Adresses et rôles seulement, aucune valeur. Tables : 19 prouvées (rôle connu de Td5MapEditor ou linéarisation de capteur, entrées concordantes), 42 probables, 16 inconnues.

Les rôles « probables » viennent du seul suivi des sorties dans le programme, jusqu'à une lecture du service 21 ou un bloc de fonctions reconnu. Les rôles n'ont pas été vérifiés sur véhicule.

**À l'émulateur** (colonne `emulateur`) : chaque table remplie de valeurs témoins, entrées posées sur les points des axes, puis recherche de la valeur en sortie. Entrées et sortie établies pour 75 tables sur 77 (`fonction` : la fonction d'origine, sur des états tirés au hasard ; `appel isolé` : à partir de l'appel seul, sans les conditions qui y mènent). Les tables 36 et 42 sont pondérées avant d'être écrites.

Unités des axes, d'après l'entrée : régime en tr/min, vitesse en km/h, températures en 0,1 K, tension batterie et tensions de sonde en mV, pressions en 0,01 kPa ; débit en 0,01 mg/coup et masse d'air en 0,1 mg (probable). Les unités des valeurs de sortie restent à établir. Les tables 40, 43 et 44 sont lues mais aucun effet n'a été trouvé.

## Commandes de test des organes

Programme (`0x12676C`).

**Constaté sur véhicule** (01/01/2027, application 0.11.0) : voyant moteur (`A2`), pompe (`A1`), voyant de préchauffage (`AB`), préchauffage (`B3`), clim (`A3`) et ventilateur (`A4`), effet constaté par le conducteur. Injecteurs (`31 C2`) : on les entend claquer ; l'ordre n → cylindre reste à vérifier. Compte-tours (`30 B7`) : non testé.

L'application (0.11.x) permet `30` sur `A1`-`A4`, `AB`, `B3`, `B7` et `31 C2`, moteur arrêté, après confirmation ([sécurité](securite.md#écriture-autorisée)) ; elle renvoie la trame environ toutes les 0,2 à 0,3 s tant que le doigt reste posé.

**Exécuté à l'émulateur** (demande passée à l'aiguillage `0x1215DE` puis à la réponse `0x120232`) : réponses et refus de `30` et `31 C2`, refus de `C2` moteur tournant, acceptation de `30` moteur tournant, commande ignorée sans accès sécurisé, broche forcée `A0`-`AE`, drapeaux de `21 36` inchangés, relâchement à échéance (compteur avancé à la main) et à la fin de session, paramètres de `30 BD`. **Déduit du code** : noms des organes, durée réelle de la temporisation, impulsion d'injecteur, sorties `B3`, `B7`, `B9`-`C0` au-delà de l'armement.

* Trame : `03 30 id xx` + somme. `FF` force la sortie, `F0` la coupe, `00` rend la main. Réponse `02 70 id` + somme ; autre valeur ou identifiant inconnu : `03 7F 30 10` + somme. Sans accès sécurisé, la commande n'est pas exécutée (la réponse du calculateur dans ce cas n'est pas établie).
* **Relâchement automatique** : chaque `FF` ou `F0` arme une temporisation de a5+`0x54C` unités (réglage de carto, 50) ; à échéance toutes les commandes sont rendues. Une unité vaut environ 9,77 ms (voir « Temporisations »), soit 0,49 s. La fin de session les rend aussi. Liaison coupée pendant un test : la temporisation suffit.
* **Maintien** (exécuté, `A1`, `A4`, `B3`) : renvoyée avant l'échéance, la sortie reste forcée sans creux et aucune limite globale n'est apparue (essayé sur 120 fois la temporisation) ; au-delà de l'échéance elle retombe entre deux envois. `3E` et les lectures `21` ne prolongent pas. Les protections matérielles des étages de sortie ne sont pas simulées.
* **Aucun contrôle du régime** : acceptées moteur tournant.
* `21 36` et `21 1E` montrent ce que le calculateur décide, pas la broche forcée : **le bit ne bouge pas pendant un test**.

| id | Organe | Bit `21 36` au repos | Risque |
| --- | --- | --- | --- |
| `A0` | Relais principal | 1.0 | **`F0` coupe l'alimentation du calculateur : à proscrire** |
| `A1` | Pompe à carburant | 1.2 | `F0` moteur tournant : calage |
| `A2` | Voyant moteur | 1.4 | aucun |
| `A3` | Compresseur de clim | 1.3 | faible |
| `A4` | Ventilateur | 0.1 | pales en rotation |
| `A5` | ventilateur de radiateur (déduit) | 1.1 | inconnu |
| `AB` | Voyant de préchauffage | 1.5 | aucun |
| `AC` | support moteur actif (déduit) | 0.2 | inconnu |
| `AE` | aiguillage des sondes de température (déduit) | aucun | fausse les températures : ne pas commander |
| `B3` | Relais de préchauffage | 1.6 | bougies sous tension tant que la commande est répétée, sans limite dans le programme |
| `B7` | Compte-tours | aucun | aucun moteur arrêté |
| `B9`, `BA`, `BF`, `C0` | non identifiés ou jauge (`BA` force la valeur affichée) | aucun | inconnu |

Les bits 1.0, 1.2, 1.3, 1.4, 1.5, 1.6 et 0.1 publiés pour `21 36` concordent avec le programme.

**Sorties modulées** `B4`, `BB`, `BC`, `BD`, `BE` : `07 30 id FF f f d d` + somme, fréquence (`7FFF` : valeur courante) puis rapport cyclique de 0 à 10 000 ; tout autre premier octet que `FF` rend la main. Publiés : `BD` volet EGR, `BE` wastegate. Elles déplacent des actionneurs d'air : à ne pas proposer moteur tournant.

**Injecteurs** `31 C2 n` (n de 1 à 6 dans le programme, 1 à 5 dans l'application : cinq cylindres) : `03 31 C2 n` + somme. Moteur tournant ou n hors plage : `03 7F 31 10` + somme. Une impulsion sur l'injecteur n (durée interne 3000, sans doute en µs), pas de maintien : rien à relâcher si la liaison coupe. Réponse `02 71 C2` + somme.

**Ordre** (probable) : n = numéro de cylindre, 1 à l'avant. Les angles d'injection par indice (a5+`0x778`) donnent la séquence 1, 2, 4, 5, 3, qui est l'[ordre d'allumage du Td5](https://workshop-manuals.com/landrover/defendertd5/general_specification_data/). Le n = 6 ne correspond à aucun cylindre.

## Lecture de la mémoire (service `23`)

Exécuté à l'émulateur (`0x1210E4`), **jamais sur véhicule**, absent de la liste blanche. Trame : `05 23 a2 a1 a0 n` + somme (adresse sur 3 octets, n octets). Réponse `n+1 63 …` ; adresse refusée : `03 7F 23 10`. Accès sécurisé requis d'après la table des services (probable).

| Plage | Lecture |
| --- | --- |
| `0x000000`-`0x001DFF` (mémoire vive) | acceptée |
| `0x001E00`-`0x00FFFF` | acceptée si le test de mémoire étendue a réussi (`0x0F4A` bit 3) |
| `0x110000`-`0x13FFFE` (programme, carto, identification) | acceptée |
| `0x100000` (code de base), registres | refusée |

Le secteur d'identification (VIN, antidémarrage) est dans la plage acceptée : une lecture large l'emporte.

Valeurs sans lecture `21`, accessibles ainsi (rôle probable) :

| Adresse | Longueur | Contenu |
| --- | --- | --- |
| `0x0DAA` | 10 | Temps de charge mesuré de chaque injecteur, cylindres 1 à 5 (comparé aux seuils des défauts d'injecteur) |
| `0x0F5C` | 4 | Secondes sous tension ; **en mémoire vive seulement** (aucune écriture en flash trouvée), perdu à la coupure du contact (probable, corrige une note précédente) |
| `0x0408`, `0x0410` | 4 | Période vilebrequin, et la plus courte mémorisée (surrégime) |
| `0x0BD8` | 2 | Rapport engagé déduit (0 = aucun) |

`0x3D` écrit en mémoire avec le même adressage (non étudié) : à ne jamais envoyer.

## Compléments sur les commandes et lectures

Déduit du code.

* `30 BB` et `30 BE` remplacent les 3e et 4e sorties d'un groupe de quatre sorties modulées ; `21 3C` donne les réglages des deux premières, non identifiées. `30 BC` : modulateur EGR (probable).
* `21 3F` : deux compteurs d'événements saturant à `0x8000` ; le second est lié au bus CAN (probable).
* `21 42` : rend la période mesurée `0x09C8`. La table a une seconde entrée `42` (temps d'injecteurs), jamais atteinte.
* `21 39` bit 4 : moteur en marche (probable).
* `21 1E` bit 1.0 : jamais posé par le programme.
* Unités de sortie de table (probable) : débits et limiteurs en 0,01 mg/coup, pressions en 0,01 kPa, rapports cycliques en 0,01 %.

## Test du compte-tours

Lu dans le programme et rejoué à l'émulateur. Implémenté dans l'application (moteur arrêté, confirmation), **jamais envoyé à un véhicule** par ce projet. La trame et sa réponse `02 70 B7 29` figurent dans un [relevé sur MSB](https://github.com/EA2EGA/Ekaitza_Itzali/tree/master/Sniffing).

* Trame : `03 30 B7 xx` + somme (`E9` pour `FF`). L'application n'envoie que `FF`, puis attend 0,7 s avant de fermer la session.
* `FF` : sortie forcée à 3 000 tr/min, soit 100 Hz avec 20 impulsions par 600 tr (2 par tour). `F0` : sortie forcée à 0. `00` : rend la main au calculateur.
* Durée : environ **0,5 s** (50 pas de 9,77 ms, a5+`0x54C`), puis relâchement automatique. Renvoyer la trame relance la temporisation. Une demande de session ou d'accès l'interrompt.
* Conditions : aucun contrôle du régime dans ce chemin, donc accepté moteur tournant ou arrêté. La session doit avoir passé l'accès sécurisé (probable).
* Refus : identifiant ou état inconnu, probablement `7F 30 10`. Hors de la bonne session, la commande n'est pas exécutée.

Un tachymètre à aiguille n'a pas forcément le temps de monter en 0,5 s : c'est à un multimètre en fréquence, sur la broche 19, que la mesure est fiable.

## Autres identifiants du service 21

Octet 0 = premier octet de données. « Calculé » : établi par la formule ou la copie lue dans le programme ; « publié » : [référence Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App/blob/main/TD5_PROTOCOL_REFERENCE.md) ou [donnees/mesures-td5.csv](donnees/mesures-td5.csv).

| Commande | Contenu | État |
| --- | --- | --- |
| `21 01`, `03`, `04`, `05` | Températures seules, mêmes variables que `21 1A` : liquide, air d'admission, air extérieur, carburant (K × 10) | calculé |
| `21 07` | Pression collecteur seule, comme `21 1C` (0,01 kPa) | calculé |
| `21 23` | Pression atmosphérique (0,01 kPa), puis valeur brute du capteur | publié |
| `21 1D` @2 | Masse d'air par coup mesurée au débitmètre : débit / (régime × 5), en 0,1 mg (`0x11A5C8`) | calculé |
| `21 1D` @4 | Masse d'air par coup calculée par pression et température d'admission (gaz parfaits, 2 490 cm³, 5 cylindres), 0,1 mg (`0x11CC8A`) | calculé |
| `21 1D` @0, 6, 10, 12, 14 | Demande conducteur, débit injecté, limite de fumée, limite de couple, ralenti | publié |
| `21 1D` @8, 16 | — | inconnu |
| `21 21` | Régime moins consigne de ralenti | calculé (signe opposé dans une autre source) |
| `21 37`, `38`, `45` | Rapports cycliques EGR, wastegate, volet (0,01 %) | publié |
| `21 3C` | Deux couples rapport cyclique / fréquence de sorties modulées, valeurs par défaut en carto a5+`0x55A`-`0x560` ; les rapports cycliques sont réglables par `31 DE` (0 à 10 000). Sorties non identifiées | probable |
| `21 3F`, `42` | Compteurs liés à la synchronisation vilebrequin | probable |
| `21 46` | Période d'un signal à impulsions (bit 1 de `21 20`, SLABS) | probable |
| `21 61` | Résultat de la vérification lancée par `31 02` | probable |
| `21 0E`, `33`, `3E`, `44` | Chaînes d'identification du programme et de la carto | calculé (adresses en mémoire programme) |
| `21 43` | 16 tensions analogiques brutes, 10 bits (détail ci-dessous) | confirmé sur véhicule pour les voies recoupées |
| `21 1F` | Octet d'états internes, puis position en degrés vilebrequin (modulo 720°) | probable |
| `21 39` | Bits d'états moteur internes | inconnu |
| `21 18`, `24` | Machines à états, sans doute antidémarrage, non étudiées | inconnu |

## Autres services acceptés par le programme

Lu dans le programme, **jamais envoyé à un véhicule et absent de la liste blanche**. La table `0x125A9C` donne, par service, les sessions qui l'acceptent.

| Service | Rôle |
| --- | --- |
| `10`, `20`, `82`, `3E`, `83` | Session, arrêt, maintien, cadences |
| `27` | Accès sécurisé (graine / clé) |
| `1A`, `21` | Identification, lecture |
| `17`, `18`, `14` | Lecture et effacement de défauts normalisés ; leur table est vide sur ce programme |
| `30` | Commande d'un actionneur (`FF` : actionner) |
| `31`, `32`, `33` | Lancer, arrêter, lire une routine |
| `3B` | Écriture d'identification (`87`, `8A`) |
| `23`, `3D`, `2C` | Lecture, écriture, définition d'identifiants en mémoire |
| `34`, `36`, `37`, `A0` | Reprogrammation (session dédiée) |

**`30 xx`** (noms publiés : [Ekaitza_Itzali](https://github.com/EA2EGA/Ekaitza_Itzali), [discovery2-diag](https://github.com/Leijoma/discovery2-diag)) : `A1` pompe, `A2` voyant MIL, `A3` compresseur de clim, `A4` ventilateur, `B3` préchauffage, `B7` compte-tours (détail plus haut), `BA` jauge de température, `BD` volet EGR, `BE` wastegate. `C1` : type de pédale. Non nommés : `A0`, `A5`, `AB`, `AC`, `AE`, `B4`, `B9`, `BB`, `BC`, `BF`, `C0`.

**`31 xx`** (table `0x125B64`) :

| Routine | Rôle | Condition | État |
| --- | --- | --- | --- |
| `DD` + 18 octets | Effacement des défauts (les octets sont un masque) | | prouvé (véhicule) |
| `C2 n` | Impulsion sur l'injecteur n | moteur arrêté | publié, programme concordant |
| `DF` + 18 octets | **Écriture des codes injecteurs**, même disposition que `21 3D` : 6 début, 6 fin, 6 ralenti (`0x1268DE`) | un drapeau d'état non identifié | probable |
| `DE` + 4 octets | Deux valeurs de 0 à 10 000 (`7FFF` : valeur de la carto), relues par `21 3C` | | rôle inconnu |
| `02` | Vérification interne, résultat en `21 61` | | probable |
| `00 08`, `01 08`, `E0`, `E1`, `E6` | Effacement et écriture du flash | session de reprogrammation | non détaillé |
| autres | Voir « Commandes `31` restantes » plus bas | | |

L'écriture des « options montées » n'apparaît sous aucun nom. Les bits de `21 20` fixés par la carto ne changent qu'avec elle.

## Lettres du codage injecteurs

Le calculateur reçoit et rend des **nombres** (`31 DF`, `21 3D`) : la conversion depuis les 5 caractères gravés est faite par l'outil de diagnostic et n'est donc pas dans le programme (probable). Aucune table publiée vérifiée n'a été trouvée. Des paires (codes lus sur les injecteurs, réponse `21 3D` du même moteur) permettraient de la chercher.

## Ce que la série sur véhicule a confirmé (01/01/2027)

* `21 1E` : frein (1.7) et embrayage (0.1), actifs à 0. Les trois entrées du régulateur à 0 au repos : aucune n'est active en permanence.
* `21 36` : relais principal (1.0), pompe (1.2, active juste après le contact puis arrêtée), relais de préchauffage (1.6) cohérent moteur froid au ralenti.
* `21 1B` : deux pistes de pédale en sens opposés, et la demande en millièmes de pour cent.
* `21 21` : régime moins consigne de ralenti (nul au ralenti, opposé de la consigne moteur arrêté).
* `21 1C` : débit d'air identique moteur arrêté et au ralenti, débitmètre figé.

Non faits : climatisation, régulateur, 2500 tr/min, test compte-tours.

## Ce que seule la voiture peut trancher

* Le comportement de la climatisation, de la gamme courte, de `21 1F` et `21 39`.
* Que les bits 16, 27, 28 de `21 20` passent à 1 en actionnant clim, embrayage, régulateur après une mise du contact.
* Les autres sorties `21 36` (ventilateur, clim, voyants).
* La fréquence réelle en broche 19 pendant un test compte-tours (jamais envoyé).
* La cause réelle de 14-3 / 14-4 (câblage, instrument) : mesure sur le circuit.

Étapes utiles de la série : Repos ×2, Frein, Embrayage, Accélérateur, Ralenti ; Climatisation et Régulateur si montés. Les autres sont facultatives.
