# Plan du projet

## Principes

* **L'ESP32 est toujours la passerelle.** Il est le seul à dialoguer avec le calculateur. Les clients (PC, téléphone) passent par lui et ne parlent jamais directement à la K-line.
* **Le Python sert à explorer, la logique vit dans une bibliothèque Rust unique.** Les outils Python de la phase 1 établissent la spécification du protocole. Le code définitif, qui connaît le protocole, est une seule bibliothèque Rust `no_std` ([firmware/td5-protocole](../firmware/td5-protocole/)), utilisée par le firmware et testée sur PC en rejouant les traces.
* **Lecture seule d'abord.** Les écritures viennent ensuite, selon trois niveaux de risque : l'effacement des défauts et les tests d'actionneurs sont permis sur le véhicule avec confirmation, le reste passe d'abord par un calculateur de banc (voir [securite.md](securite.md#niveaux-décriture)).
* **Les traces sont le socle des tests.** Chaque échange enregistré sur la voiture, au format décrit dans [traces/FORMAT.md](../traces/FORMAT.md), sert ensuite à tester les outils et le firmware sans véhicule.

* **Sans Nanocom, on avance sur les trames déjà publiées.** Ce qui exige une capture est regroupé en une seule séance, décrite dans [session-capture.md](session-capture.md). Fonctions et valeurs de référence : [connaissances-nanocom.md](connaissances-nanocom.md).

## Base matérielle

Depuis le 01/12/2026, le boîtier repose sur le matériel de [Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App) de Simon Rafferty (licence MIT) : XIAO ESP32-S3, interface K-line L9637D, régulateur 5 V, veille profonde moteur coupé, boîtier imprimable. Son firmware Arduino, validé sur véhicule, sert de **référence** : le firmware Rust du projet doit reproduire ses échanges, vérifiés par traces. Le projet apporte les tests reproductibles, la liste blanche, l'interface documentée, l'application en français, puis la sortie compte-tours, le carnet d'entretien et, à terme, le codage des injecteurs et la cartographie, qui n'existent dans aucun outil libre.

## Phases

| Phase | Contenu | Critère de sortie |
| --- | --- | --- |
| 0 Cadrage | Cahier des charges, licences, dépôt, format des traces, tension du compte-tours VDO (la 333-045-002C est en 24 V), broche 19 à l'oscilloscope | Signal régime connu |
| 1 Préproto PC | Câble KKL FTDI, Python en lecture seule sur la voiture (ECU NNN), spec du protocole, traces | Session stable de 30 min |
| 2 Proto ESP32 | Matériel de Td5-Diagnostic-App (XIAO ESP32-S3, L9637D), firmware Rust sur la bibliothèque td5-protocole comparé au firmware de référence, sortie compte-tours, interface web minimale, retrait si un autre testeur est présent | Traces de la phase 1 reproduites, compte-tours fonctionnel |
| 3 Carte dédiée | Carte de Td5-Diagnostic-App, adaptée si besoin (KiCad) au format OBD, alimentation automobile (TVS, anti-inversion, abaisseur 40 V, coupure au contact), boîtier étanche | 3 mois sans incident ni décharge batterie |
| 4 Application | Tableau de bord, défauts, enregistrement CSV, tests d'actionneurs, carnet d'entretien, écriture des réglages après validation sur calculateur de banc | Nanocom inutile pour l'entretien courant |
| 5 Cartographie | Lecture, identification des tables, éditeur, récupération testée, écriture sur banc puis voiture | Écriture et restauration validées sur banc |
| 6 Ouverture | Documentation, publication, extension à d'autres calculateurs | Un autre utilisateur a monté le boîtier |

Le suivi de chaque phase se fait dans les jalons et les issues du dépôt GitHub.
