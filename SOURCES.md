# Sources

Sources consultées le **30/11/2026**.

Ce projet s'appuie sur le travail publié par la communauté Td5. Rien n'est copié dans ce dépôt depuis les sites et documents ci-dessous : ils sont référencés par lien uniquement. Les dépôts de code sont intégrés en sous-modules dans [references/](references/), et leurs licences sont détaillées dans [LICENCES-TIERS.md](LICENCES-TIERS.md).

## Dépôts

| Dépôt | Amont | Fork | Apport |
| --- | --- | --- | --- |
| Ekaitza_Itzali | https://github.com/EA2EGA/Ekaitza_Itzali | https://github.com/ProtoGulix/Ekaitza_Itzali | Outil de diagnostic Td5 en Python d'EA2EGA : initialisation, session, seed, lecture des données, défauts, lecture de la carto NNN, renifleur. |
| Td5OpenDiag-android | https://github.com/Td5OpenDiag/Td5OpenDiag-android | https://github.com/ProtoGulix/Td5OpenDiag-android | Application Android de diagnostic Td5 avec câble KKL FTDI, suite de TD5Tester. |
| TD5Tester | https://github.com/hairyone/TD5Tester | https://github.com/ProtoGulix/TD5Tester | Application Android de diagnostic Td5 de Hairyone (2017-2018), avec un tableau de conversions des données moteur. |
| Td5MapEditor | https://github.com/Luca72/Td5MapEditor | https://github.com/ProtoGulix/Td5MapEditor | Éditeur de fichiers de carto Td5 de Luca72 : structure des cartographies. |
| td5opencomstm32 | https://github.com/BennehBoy/td5opencomstm32 | https://github.com/ProtoGulix/td5opencomstm32 | Portage STM32, par BennehBoy, de td5opencom, l'outil de diagnostic Arduino de Luca72. |
| LRDuinoTD5 | https://github.com/BennehBoy/LRDuinoTD5 | https://github.com/ProtoGulix/LRDuinoTD5 | Multi-jauges STM32 + L9637D de BennehBoy dialoguant avec l'ECU Td5 : `td5comm.cpp`, lecture des défauts. |
| TD5EcuEmulator | https://github.com/BennehBoy/TD5EcuEmulator | https://github.com/ProtoGulix/TD5EcuEmulator | Émulateur d'ECU Td5 sur Arduino de BennehBoy, utile pour les essais de banc. |
| TD5EcuEmulatorMM | https://github.com/BennehBoy/TD5EcuEmulatorMM | https://github.com/ProtoGulix/TD5EcuEmulatorMM | Émulateur d'ECU Td5 sur STM32 (init, seed/key, régime, températures, MAP, batterie, vitesse, injection), adapté de l'émulateur de Luca72. |
| Td5-Diagnostic-App | https://github.com/SimonRafferty/Td5-Diagnostic-App | https://github.com/ProtoGulix/Td5-Diagnostic-App | Boîtier ESP32-S3 complet de Simon Rafferty (2026) : matériel prêt à fabriquer, firmware validé sur véhicule et contre la Nanocom, application web en Wi-Fi. Base matérielle et référence fonctionnelle du projet ; confirme et complète la table des mesures. |
| td5keygen | https://github.com/pajacobson/td5keygen | https://github.com/ProtoGulix/td5keygen | Générateur de clé d'accès sécurisé Td5 (DiscoTd5, Paul Jacobson) et description de l'échange seed/key. |

**Sources non retrouvées ou disparues :**

* **td5opencom** (Luca72), l'outil de diagnostic Arduino d'origine, et l'**émulateur d'ECU Arduino d'origine** de Luca72 : ils ne sont pas sur GitHub. td5opencom était publié sur http://luca72.xoom.it/td5mapsuiteweb/archive/td5opencom/ (disponibilité non vérifiée).
* **muki01/OBD2_K-line_Reader** et **muki01/obd2_kline_library** : lecteur et bibliothèque K-line ISO 9141 / 14230 pour ESP32 et Arduino. Le compte `muki01` n'existe plus sur GitHub au 30/11/2026, et aucun fork n'a pu être fait.

**Autres projets Td5 consultés (non forkés) :**

* https://github.com/k0sci3j/BinOwl_Td5Gauge : firmware ESP32 BinOwl (GPL-3.0), affichage des paramètres moteur dans le navigateur.
* https://github.com/1FiniUm/TD5-GIGA-Diagnostics : outil de diagnostic sur Arduino GIGA, interface K-line isolée galvaniquement.

## Andrew Revill

C'est la source principale pour le calculateur et la cartographie. Ses outils sont en shareware, sans code publié, et ne sont référencés ici que par lien.

* https://andrewrevill.co.uk/ : point d'entrée.
* https://andrewrevill.co.uk/MEMSToolsIndex.htm : MEMS Mapper, MEMS Flasher, MEMS3 Terminal, utilitaire de récupération d'ECU.
* https://andrewrevill.co.uk/MEMS3InternalsIndex.htm : rétro-ingénierie des calculs internes.
* https://andrewrevill.co.uk/MapFirmwareLibrary : cartos et firmwares d'origine, dont Td5.
* https://andrewrevill.co.uk/EngineManagementIndex.htm : clonage d'ECU, banc de test, connecteur antidémarrage Lucas 5AS.
* https://andrewrevill.co.uk/GaugeMagic1.htm : pilotage de jauges à cadre mobile.
* https://www.caterhamlotus7.club/forum/techtalk/ot-mems3-td5-emulation-%E2%80%93-emulating-td5-ecu-petrol-ecu-hardware : parenté entre MEMS3 et Td5, émulation.

## DiscoTd5.com (TD5 Technics)

* https://discotd5.com/ : définitions TunerPro des cartos NNN. Paul, de DiscoTd5 (paul@discotd5.com), est l'auteur du keygen Td5 ([td5keygen](https://github.com/pajacobson/td5keygen)). Référencé par lien uniquement.
* [Copie archivée du 24/03/2025](https://web.archive.org/web/20250324062557/https://discotd5.com/) : le site n'est plus disponible selon son utilisateur. Voir [docs/diagnostic-discotd5.md](docs/diagnostic-discotd5.md).
* https://andrewrevill.co.uk/MEMS3ChecksumCalculations.htm : sommes de contrôle et mots de vérification.

## Documentation technique

* https://rovermems.com/ : calculateurs MEMS Rover, réglages K-line, recommandation des puces FTDI.
* https://rimmerbros.com/ItemFiles/Manuals/LR1200.pdf : kit compte-tours Td5, signal régime sur C0658 broche 19, 2 impulsions par tour.
* https://www.defender2.net/forum/post724680.html : résistance de rappel du signal régime.
* https://www.aulro.com/afvb/archive/index.php/t-279754.html : broche 19 non câblée sur les premiers ECU.
* https://vdo-webshop.nl/download_pdf/instrumenten/toerentellers/2010_vdo_product_information_de_cockpit_international_100mm_drehzahlmesser_12volt.pdf : références des compte-tours VDO 12 V et 24 V.
* https://www.aulro.com/afvb/electronic-diagnostic-systems/179185-nanocom-uploading-map-problem-3-print.html : cas d'ECU bloqués lors d'une écriture de carto.

## Notices Blackbox Solutions

Consultées le **25/12/2026**, référencées par lien uniquement ; les faits retenus sont reformulés dans [docs/connaissances-nanocom.md](docs/connaissances-nanocom.md).

* https://www.blackbox-solutions.com/site/support : notices publiques du Nanocom (Td5, cartographie, ABS Wabco, alarme 10AS, manuels).

## Forums

* https://www.defender2.net/ : forum Defender, nombreux fils sur le Td5.
* https://www.landyzone.co.uk/ : forum LandyZone.
* https://www.aulro.com/ : forum AULRO (Australian Land Rover Owners).
