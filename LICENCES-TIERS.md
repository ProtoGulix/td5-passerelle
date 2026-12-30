# Licences des projets tiers

Audit des licences des projets placés en sous-modules dans [references/](references/), réalisé le 30/11/2026 sur les commits figés ci-dessous. Pour chaque projet, on a examiné le fichier LICENSE, le README et les en-têtes de tous les fichiers source.

**Règle du projet, depuis le 26/12/2026 : le code sous licence MIT ou BSD peut être repris** dans Td5 Passerelle, en gardant ses notices. Jusque-là, aucun code n'était repris.

Conditions :

* le fichier repris porte lui-même une licence MIT ou BSD, ou relève de celle de son dépôt. Un en-tête différent l'emporte : `td5comm.*` (LGPL) reste exclu ;
* son origine, son commit et sa notice de droit d'auteur sont notés dans le fichier et dans ce document ;
* le code AGPL, GPL, LGPL ou sans licence n'est pas repris ;
* l'algorithme de clé reste hors du dépôt, comme avant ;
* Ekaitza_Itzali reste en référence uniquement (voir plus bas).

[discovery2-diag](https://github.com/Leijoma/discovery2-diag), hors sous-modules, est reprenable **jusqu'au commit `701a08e` inclus** (MIT) ; les versions suivantes sont en AGPL.

Cette matrice indique ce qui est possible, et dans quelles conditions. Les faits de protocole (octets de trames, conversions) ne sont pas protégés en tant que tels et peuvent être cités avec leur source.

Ce document n'est pas un avis juridique.

## Synthèse

| Projet | Amont | Fork | Commit figé | Licence déclarée (dépôt) | Licences trouvées dans les fichiers | Ce que ça nous autorise |
| --- | --- | --- | --- | --- | --- | --- |
| Ekaitza_Itzali | [EA2EGA/Ekaitza_Itzali](https://github.com/EA2EGA/Ekaitza_Itzali) | [ProtoGulix/Ekaitza_Itzali](https://github.com/ProtoGulix/Ekaitza_Itzali) | `d48e58656b3aeb1329fc5ea4131661e81585d3f8` | Aucune (ni fichier LICENSE, ni mention dans le README) | BSD-2-Clause dans les en-têtes des 6 fichiers Python, Copyright (c) 2017 Xabier Garmendia | **Référence uniquement, aucun code repris** (règle du projet). Citation de faits de protocole avec la source. |
| Td5OpenDiag-android | [Td5OpenDiag/Td5OpenDiag-android](https://github.com/Td5OpenDiag/Td5OpenDiag-android) | [ProtoGulix/Td5OpenDiag-android](https://github.com/ProtoGulix/Td5OpenDiag-android) | `7ab31e76b2890430babaf963be7bfcd5747585cf` | Apache-2.0 | Aucun en-tête de licence dans les sources | Réutilisation possible dans un projet GPL-3.0, avec conservation des mentions et de la notice Apache. |
| TD5Tester | [hairyone/TD5Tester](https://github.com/hairyone/TD5Tester) | [ProtoGulix/TD5Tester](https://github.com/ProtoGulix/TD5Tester) | `cc79c5e9f447604f9b01f59280d0e4a67596fa95` | Apache-2.0 | Aucun en-tête de licence dans les sources | Idem Td5OpenDiag-android. |
| Td5MapEditor | [Luca72/Td5MapEditor](https://github.com/Luca72/Td5MapEditor) | [ProtoGulix/Td5MapEditor](https://github.com/ProtoGulix/Td5MapEditor) | `1b6017df26f0107432136a82dd97800ba247fcae` | GPL-3.0 (fichier LICENSE ; le README dit « GNU license » sans version) | En-têtes « Copyright: Luca Veronesi » sans texte de licence ; `src/tinyxml/` sous licence zlib (Lee Thomason) | Réutilisation possible, mais l'ensemble deviendrait GPL-3.0 seule (pas « or later »). |
| td5opencomstm32 | [BennehBoy/td5opencomstm32](https://github.com/BennehBoy/td5opencomstm32) | [ProtoGulix/td5opencomstm32](https://github.com/ProtoGulix/td5opencomstm32) | `a8a78e168ace1c163268cc9ae58fbee2a355ad18` | Aucune | LGPL-2.1-or-later (sans titulaire nommé) ; « public domain » (Luca Veronesi) ; BSD-2-Clause (`keygen.h`) | Juridiquement compatible, mais titulaires des droits incertains : pas de reprise, réécriture. |
| LRDuinoTD5 | [BennehBoy/LRDuinoTD5](https://github.com/BennehBoy/LRDuinoTD5) | [ProtoGulix/LRDuinoTD5](https://github.com/ProtoGulix/LRDuinoTD5) | `fcf94d6bb664e4274af311da42e20115a3722f37` | Beerware (README) | LGPL-2.1-or-later (`td5comm.cpp`, `td5comm.h`, sans titulaire nommé) ; BSD-2-Clause (`keygen.h`, paul@discotd5.com) | Juridiquement compatible, mais licences contradictoires et titulaires incertains : pas de reprise, réécriture. |
| TD5EcuEmulator | [BennehBoy/TD5EcuEmulator](https://github.com/BennehBoy/TD5EcuEmulator) | [ProtoGulix/TD5EcuEmulator](https://github.com/ProtoGulix/TD5EcuEmulator) | `0b6ebc9c04fdb110841065decd7eec335845c242` | Aucune | « public domain » hérité d'un exemple Arduino (`TD5EcuEmulator.ino`) ; LGPL-2.1-or-later (`SoftwareSerialEx/`) | Consultation uniquement. |
| TD5EcuEmulatorMM | [BennehBoy/TD5EcuEmulatorMM](https://github.com/BennehBoy/TD5EcuEmulatorMM) | [ProtoGulix/TD5EcuEmulatorMM](https://github.com/ProtoGulix/TD5EcuEmulatorMM) | `e79d8dbbe9200c717e35d585b87949ac027fb588` | Aucune | « public domain » hérité d'un exemple Arduino (`TD5EcuEmulatorMM.ino`) | Consultation uniquement. |
| Td5-Diagnostic-App | [SimonRafferty/Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App) | [ProtoGulix/Td5-Diagnostic-App](https://github.com/ProtoGulix/Td5-Diagnostic-App) | `1233bd56d955fe74ee2cfbf3d7fcf6922888eeec` | MIT, Copyright (c) 2026 Simon Rafferty | `Firmware/Td5_Diagnostic/td5comm.cpp`, `td5comm.h` : LGPL-2.1-or-later (sans titulaire nommé, code issu de LRDuinoTD5 et td5opencom) ; `keygen.h` : BSD-2-Clause (paul@discotd5.com) ; matériel (`Hardware/`) sous la licence MIT du dépôt | Réutilisation possible dans un projet GPL-3.0 : MIT et BSD avec conservation des notices ; pour `td5comm.*`, mêmes réserves que LRDuinoTD5. Le projet réécrit le firmware en Rust à partir des faits ; le matériel peut être repris en citant l'auteur. |
| td5keygen | [pajacobson/td5keygen](https://github.com/pajacobson/td5keygen) | [ProtoGulix/td5keygen](https://github.com/ProtoGulix/td5keygen) | `dcaa338e5bf56accc9ba4a312cc160d3019aa498` | BSD-2-Clause, Copyright (c) 2017 paul@discotd5.com | BSD-2-Clause dans tous les fichiers ; `keytool.py` et `table_generator.c` mentionnent aussi Xabier Garmendia | Réutilisation possible dans un projet GPL-3.0, avec conservation de la notice BSD. |

## Détail par projet

### Ekaitza_Itzali

* **Pas de fichier LICENSE**, aucune mention de licence dans le README.
* **Les en-têtes des six fichiers Python portent pourtant la licence BSD 2 clauses**, Copyright (c) 2017 Xabier Garmendia : `main.py`, `main_menu.py`, `fuelling_to_json.py`, `read_NNN_Flash.py`, `read_NNN_RAM.py`, `sniffer.py`.
* Le dépôt embarque aussi des bibliothèques tierces (`SteelSeries-Canvas-master/`, jQuery) et des fichiers générés (`build/`, `dist/`, `__pycache__/`), qui ont leurs propres licences.
* **Décision du projet : référence uniquement, aucun code repris**, ni dans le code ni dans la documentation. Seuls des faits de protocole sont cités, avec leur source. Les en-têtes BSD rendraient une reprise juridiquement possible, mais leur portée n'est pas confirmée par l'auteur au niveau du dépôt. Les auteurs ne seront pas sollicités.

### LRDuinoTD5

| Fichier | Licence | Titulaire |
| --- | --- | --- |
| `README.md` | « THE BEER-WARE » license, pour l'ensemble du code | BennehBoy (Ben Anderson) |
| `td5comm.cpp`, `td5comm.h` | LGPL-2.1-or-later (en-tête) | Non nommé. Code issu de td5opencom (Luca72), voir td5opencomstm32 |
| `keygen.h` | BSD-2-Clause | Copyright (c) 2017 paul@discotd5.com |
| Autres fichiers | Pas d'en-tête : Beerware selon le README | BennehBoy |

La Beerware est permissive, mais elle n'a pas de texte normalisé. La LGPL-2.1-or-later peut être reprise sous GPL-3.0. Le point bloquant est que le titulaire des droits sur `td5comm.*` n'est pas identifié.

### td5opencomstm32

| Fichier | Licence | Titulaire |
| --- | --- | --- |
| `td5opencomstm32.ino` | « This code is in the public domain. » | Luca Veronesi (2013) |
| `td5comm.*`, `td5defs.*`, `td5hmi.*`, `td5menu.*`, `td5remote.*`, `td5strings.*`, `Buttons/*` | LGPL-2.1-or-later | Non nommé |
| `keygen.h` | BSD-2-Clause | Copyright (c) 2017 paul@discotd5.com |
| `td5ecuemu/td5ecuemu.ino` | « public domain », hérité de l'exemple SoftwareSerial d'Arduino | Non nommé |

L'original, td5opencom de Luca72, n'est pas sur GitHub. Il était publié sur http://luca72.xoom.it/td5mapsuiteweb/archive/td5opencom/.

### TD5EcuEmulator et TD5EcuEmulatorMM

* Aucune licence déclarée dans le dépôt ni dans le README.
* La mention « This example code is in the public domain » de l'en-tête vient de l'exemple Arduino SoftwareSerial (Tom Igoe, Mikal Hart), modifié par Ben Anderson en mars 2017. Elle ne vaut pas déclaration de l'auteur pour son propre code.
* D'après son README, TD5EcuEmulatorMM est « Adapted from Luca72's Arduino based TD5 ECU Emulator » : il y a donc un second titulaire possible.
* `TD5EcuEmulator/SoftwareSerialEx/` est sous LGPL-2.1-or-later (bibliothèque SoftwareSerial modifiée).

### Td5OpenDiag-android et TD5Tester

Td5OpenDiag-android partage l'historique Git de TD5Tester (premier commit de Hairyone le 19/10/2017) et le poursuit avec d'autres contributeurs. Les deux sont sous Apache-2.0.

### Td5MapEditor

Le fichier LICENSE est la GPL-3.0. Aucun en-tête ne précise « or later ». Par prudence, on considère donc la GPL-3.0 seule.

### Td5-Diagnostic-App

* Le fichier LICENSE du dépôt est la licence MIT (Copyright (c) 2026 Simon Rafferty). Elle couvre l'application, les outils et le matériel (`Hardware/` : schéma, routage Altium, Gerber, nomenclature, boîtier).
* Le cœur du dialogue K-line, `Firmware/Td5_Diagnostic/td5comm.cpp` et `td5comm.h`, garde l'en-tête LGPL-2.1-or-later de LRDuinoTD5 et td5opencom ; un commentaire mentionne la correction d'un bug du code de Luca72. `keygen.h` garde l'en-tête BSD-2-Clause de DiscoTd5. La mention MIT ne s'applique donc pas à ces fichiers.
* Le README du dépôt ne cite pas ces sources ; elles apparaissent seulement dans le code.
* **Usage par le projet** : référence fonctionnelle et base matérielle. Le firmware de Td5 Passerelle est écrit en Rust ; aucun fichier n'est copié à ce jour, les parties sous MIT peuvent l'être. Les décodages qu'il confirme sont cités dans [docs/donnees/mesures-td5.csv](docs/donnees/mesures-td5.csv).

### td5keygen

Tout le dépôt est sous BSD-2-Clause, Copyright (c) 2017 paul@discotd5.com. `keytool.py` et `table_generator.c` mentionnent aussi Xabier Garmendia (EA2EGA). L'algorithme est le résultat d'un désassemblage du code de l'ECU, réalisé par OffTrack selon le README d'Ekaitza_Itzali. Par choix, **l'algorithme de clé n'est recopié ni dans notre documentation ni dans notre code** tant que la question n'est pas tranchée. La commande `python -m td5 installer-cle` le lit dans le sous-module et l'écrit, avec la notice BSD, dans un fichier local hors du dépôt.

## Compatibilité avec la GPL-3.0-or-later, en cas de reprise de code

| Cas | Problème | Voie retenue |
| --- | --- | --- |
| Ekaitza_Itzali | Pas de licence au niveau du dépôt ; les en-têtes BSD-2 ne sont pas confirmés | **Réécriture** à partir des faits de protocole. |
| LRDuinoTD5 et td5opencomstm32 (`td5comm.*`, etc.) | Licences contradictoires (Beerware, LGPL, domaine public), titulaires non nommés, code issu de td5opencom | **Réécriture**. |
| TD5EcuEmulator, TD5EcuEmulatorMM | Aucune licence : tous droits réservés | **Réécriture** de notre propre émulateur de banc. |
| td5keygen et `keygen.h` | Compatible (BSD-2). Reste une question de prudence sur la publication de l'algorithme | **Isolement** dans un module séparé conservant la notice BSD, ou réécriture. |
| Td5-Diagnostic-App | Compatible (MIT, BSD-2) ; `td5comm.*` comme LRDuinoTD5 | **Reprise possible** des parties MIT et BSD, hors algorithme de clé ; **réécriture** pour `td5comm.*`. Matériel repris avec citation de l'auteur. |
| Td5MapEditor | Compatible, mais l'ensemble deviendrait GPL-3.0 seule | **Isolement** dans un outil séparé. |
| TD5Tester, Td5OpenDiag-android | Compatible (Apache-2.0 vers GPL-3.0) | Aucune démarche nécessaire : conserver la notice. |

**Aucune licence rencontrée n'est strictement incompatible avec la GPL-3.0-or-later.** Les obstacles viennent de l'absence de licence ou de titulaires mal identifiés. Le projet ne sollicite pas les auteurs : en cas de besoin, la voie retenue est la réécriture à partir des faits de protocole, ou l'isolement.

## Données dérivées des sources

| Fichier du projet | Origine | Ce qui est repris |
| --- | --- | --- |
| [docs/donnees/defauts-td5.csv](docs/donnees/defauts-td5.csv) | Position et nature des défauts d'après `Td5OpenDiag-android` (`FaultCodes.java`, Apache-2.0) et `Ekaitza_Itzali` (`main_menu.py`), concordants | Des faits : quel bit de la carte correspond à quel défaut, et s'il est mémorisé ou présent. Les libellés français sont rédigés pour le projet ; aucun libellé source n'est recopié. |
| [docs/donnees/mesures-td5.csv](docs/donnees/mesures-td5.csv) | Requêtes, positions et conversions d'après `Ekaitza_Itzali` (`main.py`), `Td5OpenDiag-android` (`ConnectFragment.java`, Apache-2.0), le README de `TD5Tester` (Apache-2.0) et `TD5EcuEmulatorMM` | Des faits de protocole : quelle requête, quel octet, quelle conversion. Noms et réserves rédigés pour le projet. |
| [docs/donnees/fonctions-nanocom.csv](docs/donnees/fonctions-nanocom.csv), [docs/donnees/reperes-td5.csv](docs/donnees/reperes-td5.csv) | Notices publiques de Blackbox Solutions ; trames d'après `Ekaitza_Itzali` et `discovery2-diag` (code AGPL-3.0, non repris) | Des faits : fonctions, conditions, valeurs numériques, octets. Formulations rédigées pour le projet ; aucun texte de notice ni code recopié. |
| [traces/exemples/](traces/exemples/) | Simulateur du projet ; profil `emulateur` d'après les réponses de `TD5EcuEmulatorMM` | Des octets de réponse relevés sur un calculateur de banc, cités comme faits de protocole dans [docs/protocole-td5.md](docs/protocole-td5.md). |

## Police de l'application Android

[Barlow](https://github.com/jpt/barlow) et Barlow Semi Condensed, Copyright 2017 The Barlow Project Authors, SIL Open Font License 1.1. Fichiers TTF de Google Fonts, non modifiés, dans `android/app/src/main/res/font/` ; texte de la licence dans `android/app/src/main/assets/OFL-Barlow.txt`, embarqué dans l'APK.
