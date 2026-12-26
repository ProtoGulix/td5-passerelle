# Références

Ce dossier contient uniquement des **sous-modules Git** pointant vers des forks, sur le compte ProtoGulix, des projets de la communauté Td5. Chaque sous-module est figé sur le commit de la branche par défaut de l'amont au moment du fork (30/11/2026 ; 01/12/2026 pour Td5-Diagnostic-App).

Ils servent à **consulter** : comprendre le protocole, comparer des trames, vérifier une conversion. **Seul du code sous licence MIT ou BSD peut en être repris, dans les conditions de [LICENCES-TIERS.md](../LICENCES-TIERS.md).** Le reste de notre code est écrit à partir de la connaissance du protocole, documentée dans [docs/protocole-td5.md](../docs/protocole-td5.md), avec la source de chaque fait.

Pour récupérer les sous-modules après un clonage simple :

```
git submodule update --init
```

## Contenu

| Sous-module | Amont | Ce que c'est | Ce qu'on a le droit d'en faire |
| --- | --- | --- | --- |
| `Ekaitza_Itzali` | [EA2EGA/Ekaitza_Itzali](https://github.com/EA2EGA/Ekaitza_Itzali) | Outil de diagnostic Td5 en Python : initialisation, session, seed, données, défauts, lecture de la carto NNN, renifleur | Consultation et citation de faits de protocole, avec la source. Aucun extrait de code, ni dans le code ni dans la documentation (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)). |
| `Td5OpenDiag-android` | [Td5OpenDiag/Td5OpenDiag-android](https://github.com/Td5OpenDiag/Td5OpenDiag-android) | Application Android de diagnostic Td5, suite de TD5Tester | Consultation. Licence Apache-2.0. |
| `TD5Tester` | [hairyone/TD5Tester](https://github.com/hairyone/TD5Tester) | Application Android de diagnostic Td5 (2017-2018), à l'origine de Td5OpenDiag-android | Consultation. Licence Apache-2.0. |
| `Td5MapEditor` | [Luca72/Td5MapEditor](https://github.com/Luca72/Td5MapEditor) | Éditeur de fichiers de cartographie Td5 | Consultation. Licence GPL-3.0. |
| `td5opencomstm32` | [BennehBoy/td5opencomstm32](https://github.com/BennehBoy/td5opencomstm32) | Portage STM32 de td5opencom, l'outil de diagnostic Arduino de Luca72 | Consultation. Licences mixtes (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)). |
| `LRDuinoTD5` | [BennehBoy/LRDuinoTD5](https://github.com/BennehBoy/LRDuinoTD5) | Multi-jauges STM32 + L9637D dialoguant avec l'ECU Td5 | Consultation. Licences mixtes (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)). |
| `TD5EcuEmulator` | [BennehBoy/TD5EcuEmulator](https://github.com/BennehBoy/TD5EcuEmulator) | Émulateur d'ECU Td5 sur Arduino | Consultation uniquement : aucune licence déclarée par l'auteur. |
| `TD5EcuEmulatorMM` | [BennehBoy/TD5EcuEmulatorMM](https://github.com/BennehBoy/TD5EcuEmulatorMM) | Émulateur d'ECU Td5 sur STM32, adapté de l'émulateur Arduino de Luca72 | Consultation uniquement : aucune licence déclarée par l'auteur. |
| `Td5-Diagnostic-App` | [SimonRafferty/Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App) | Boîtier de diagnostic Td5 complet : firmware ESP32-S3 (C++ Arduino), application web servie en Wi-Fi, appli Android, émulation ELM327, et matériel (schéma, routage, Gerber, nomenclature, boîtier). Base matérielle et référence fonctionnelle du projet. | Consultation. Licence MIT au niveau du dépôt ; `td5comm.*` sous LGPL-2.1-or-later et `keygen.h` sous BSD-2-Clause (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)). Le firmware du projet est réécrit en Rust à partir des faits, sans copie. |
| `td5keygen` | [pajacobson/td5keygen](https://github.com/pajacobson/td5keygen) | Générateur de clé d'accès sécurisé Td5 | Consultation. Licence BSD-2-Clause. L'algorithme n'est pas recopié dans notre documentation. |

## Règles

* Ne jamais modifier un sous-module ni committer dedans.
* Ne jamais copier un fichier, une fonction ou un extrait de ces projets dans le reste du dépôt.
* Pour citer un fait de protocole (octets d'une trame, conversion), indiquer le sous-module, le fichier et le commit.
* Pour mettre à jour un sous-module vers un nouveau commit amont : synchroniser le fork, déplacer le sous-module, puis mettre à jour [LICENCES-TIERS.md](../LICENCES-TIERS.md) après une nouvelle vérification des licences.
