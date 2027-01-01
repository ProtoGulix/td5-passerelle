# Td5 Passerelle

**Diagnostic open source des calculateurs moteur Land Rover Td5, par une passerelle ESP32 et une application web.**

[![Licence logiciel : GPL v3](https://img.shields.io/badge/logiciel-GPL--3.0--or--later-blue)](LICENSE)
[![Licence matériel : CERN OHL S v2](https://img.shields.io/badge/mat%C3%A9riel-CERN--OHL--S--2.0-green)](hardware/LICENSE)
[![État : en conception](https://img.shields.io/badge/%C3%A9tat-en%20conception-orange)](#état-davancement)

> **English summary.** Td5 Passerelle is an open source replacement for proprietary diagnostic consoles on Land Rover Td5 engines (Defender, Discovery 2). A small ESP32 box plugs into the OBD socket, talks to the engine ECU over the K-line, and serves a web app to any phone or laptop: live data, fault codes, maintenance log, and a tachometer output. The project is at the design stage; nothing here is ready to use on a vehicle yet. Documentation is written in French; issues and contributions in English are welcome.

---

## Pourquoi ce projet

Le moteur Td5 équipe les Land Rover Defender et Discovery 2. Son calculateur ne parle pas l'OBD standard : un lecteur OBD du commerce ne voit presque rien. Pour lire les défauts, suivre les paramètres moteur ou coder des injecteurs, il faut aujourd'hui une console propriétaire comme la Nanocom.

Td5 Passerelle vise à rendre ce diagnostic **ouvert, documenté et accessible** : un matériel simple à fabriquer, un logiciel libre, et une documentation du protocole que chacun peut vérifier et améliorer.

Le projet s'appuie sur le travail de la communauté Td5, notamment Ekaitza_Itzali, LRDuinoTD5, Td5MapEditor, DiscoTd5 et les travaux d'Andrew Revill sur les calculateurs MEMS3. La liste complète figure dans [SOURCES.md](SOURCES.md).

## Ce que fera la passerelle

| Fonction | Description | Phase |
| --- | --- | --- |
| Lecture des données moteur | Régime, températures, pression turbo, tension batterie, injection | 1 et 2 |
| Défauts | Lecture avec description, puis effacement | 1 à 4 |
| Sortie compte-tours | Signal pour piloter un compte-tours, généré à partir du régime lu | 2 |
| Application web | Servie par le boîtier en Wi-Fi, sans installation, sur téléphone ou PC | 2 à 4 |
| Enregistrement | Journal des données exportable en CSV | 4 |
| Carnet d'entretien | Historique des interventions, défauts relevés et réglages du véhicule | 4 |
| Tests d'actionneurs et réglages | Tests de composants, codage des injecteurs | 4 |
| Cartographie | Lecture, édition et écriture des cartographies (calculateurs NNN) | 5 |

## Comment ça marche

```mermaid
flowchart LR
    A["Téléphone ou PC<br/>navigateur web"] -- Wi-Fi --> B["Boîtier ESP32<br/>prise OBD"]
    B -- "K-line, 10400 bauds" --> C["Calculateur moteur Td5"]
    B -- "signal régime" --> D["Compte-tours"]
```

Le boîtier se branche sur la prise diagnostic du véhicule. Il est le seul à dialoguer avec le calculateur : téléphone et PC ne font qu'afficher l'application web qu'il héberge. Le dialogue avec le calculateur suit le protocole Td5, documenté dans [docs/protocole-td5.md](docs/protocole-td5.md).

Avant le boîtier, une phase de prototypage se fait sur PC, avec un simple câble USB K-line et des outils en Python. Elle sert à établir la spécification du protocole et à constituer des enregistrements de référence.

## État d'avancement

**Le projet est en phase 0 : le dépôt, les sources et la documentation se mettent en place. Aucun outil n'est encore utilisable sur un véhicule.**

| Phase | Contenu | État |
| --- | --- | --- |
| 0 Cadrage | Dépôt, sources, licences, cahier des charges | En cours |
| 1 Préproto PC | Lecture seule depuis un PC, spécification du protocole | À venir |
| 2 Proto ESP32 | Passerelle sur carte de développement, compte-tours | À venir |
| 3 Carte dédiée | Circuit imprimé au format prise OBD, boîtier | À venir |
| 4 Application | Application web complète, carnet d'entretien, réglages | À venir |
| 5 Cartographie | Lecture et écriture des cartographies, sur banc d'abord | À venir |
| 6 Ouverture | Documentation de montage, autres calculateurs | À venir |

Le détail des phases et de leurs critères de validation est dans [docs/plan.md](docs/plan.md). Le suivi se fait dans les [issues](../../issues) et les [jalons](../../milestones).

## Véhicules concernés

Les Land Rover Defender et Discovery 2 à moteur Td5. Deux familles de calculateurs existent :

| Famille | Particularité |
| --- | --- |
| MSB | Premiers calculateurs. Diagnostic par la K-line ; la cartographie ne se modifie qu'en changeant la puce mémoire. |
| NNN | Calculateurs plus récents. Diagnostic et reprogrammation par la K-line. |

Le développement se fait sur un Defender Td5 de 1999 équipé d'un calculateur NNN. La compatibilité avec chaque référence de calculateur sera documentée au fil des essais.

## Matériel

Pour la phase de prototypage sur PC :

* un câble USB K-line de type « KKL 409.1 » **à puce FTDI FT232RL** (les câbles à puce CH340 posent des problèmes de synchronisation sur la K-line) ;
* un PC sous Windows avec Python 3.

Le matériel du boîtier reprend la carte de [Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App) de Simon Rafferty (XIAO ESP32-S3, interface K-line L9637D, veille profonde moteur coupé). Ses adaptations éventuelles seront dans [hardware/](hardware/).

## Sécurité et responsabilité

Un calculateur moteur pilote l'injection : une erreur d'écriture peut immobiliser le véhicule. Le projet applique des règles strictes, détaillées dans [docs/securite.md](docs/securite.md) :

* **lecture d'abord**, puis écriture selon [trois niveaux de risque](docs/securite.md#niveaux-décriture) : effacement des défauts et actionneurs sur le véhicule avec confirmation, le reste validé d'abord sur un calculateur de banc ;
* **sauvegarde complète** du calculateur avant toute écriture ;
* **aucune modification des fonctions de dépollution**, que le projet n'acceptera pas ;
* aucun autre outil de diagnostic branché en même temps.

En France, une modification des caractéristiques du véhicule peut nécessiter une nouvelle homologation (articles R321-16 et R322-8 du Code de la route). **Chaque utilisateur reste responsable de son véhicule et de l'usage qu'il fait de ces outils.** Le logiciel est fourni sans aucune garantie, conformément à sa licence.

## Organisation du dépôt

```
td5-passerelle/
├── docs/          plan, spécification du protocole, sécurité
├── traces/        format et exemples d'enregistrements K-line
├── tools/python/  outils de prototypage sur PC
├── firmware/      logiciel du boîtier ESP32
├── app/           application web
├── android/       application Android de test (lecture seule)
├── hardware/      schémas et circuit imprimé (KiCad)
└── references/    projets sources, en sous-modules Git (consultation seule)
```

Le dossier `references/` contient les projets de la communauté sous forme de sous-modules, pour consultation. Seul du code sous licence MIT ou BSD peut en être repris, avec ses notices. Leurs licences sont détaillées dans [LICENCES-TIERS.md](LICENCES-TIERS.md).

Pour cloner le dépôt avec ses références :

```
git clone --recurse-submodules https://github.com/ProtoGulix/td5-passerelle.git
```

## Captures d'écran

À venir.

## Contribuer

Les contributions sont bienvenues, en français ou en anglais :

* **Enregistrements K-line** : des traces issues d'autres véhicules et d'autres références de calculateur aident beaucoup. Le format est décrit dans [traces/FORMAT.md](traces/FORMAT.md).
* **Signalements et questions** : par les [issues](../../issues).
* **Code et documentation** : par pull request, en précisant ce qui a été testé et sur quel calculateur.

## Remerciements

Ce projet n'existerait pas sans ceux qui ont étudié le Td5 avant lui : Simon Rafferty (Td5-Diagnostic-App, dont le matériel sert de base au boîtier), EA2EGA (Ekaitza_Itzali), Luca72 (Td5MapEditor, émulateur Td5), BennehBoy (LRDuinoTD5, émulateur Td5), Paul de DiscoTd5 (TD5 Technics), Andrew Revill (outils MEMS3), ainsi que les membres des forums defender2.net, LandyZone et AULRO. Le détail de chaque contribution est dans [SOURCES.md](SOURCES.md).

## Licence

* Logiciel : [GPL-3.0-or-later](LICENSE)
* Matériel : [CERN-OHL-S-2.0](hardware/LICENSE)
* Projets tiers dans `references/` : leurs licences propres, voir [LICENCES-TIERS.md](LICENCES-TIERS.md)

Land Rover, Defender, Discovery et Nanocom sont des marques de leurs propriétaires respectifs. Ce projet est indépendant et n'est affilié à aucun d'eux.
