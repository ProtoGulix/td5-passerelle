# Protocole Td5 : spécification

> **État : squelette.** Cette spécification sera complétée pendant la phase 1, à partir des traces enregistrées sur la voiture. Chaque fait porte sa source. Un fait non confirmé par une trace de notre propre véhicule reste marqué « à vérifier ».

Les octets sont notés en hexadécimal. Pour les sources issues des sous-modules, le chemin est relatif à [references/](../references/) et le commit est celui figé dans le dépôt (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)).

## Couche physique

* K-line à **10400 bauds**. Source : norme ISO 14230 ; `Ekaitza_Itzali/main.py` (commit `d48e586`).

## Initialisation

* **Initialisation rapide** : ligne tenue à l'état bas pendant 25 ms, puis à l'état haut pendant 25 ms, avant le premier message. Source : norme ISO 14230.
* Dans Ekaitza_Itzali, l'impulsion basse est obtenue en envoyant l'octet `00` à 300 bauds, sur un convertisseur CP2102 reprogrammé pour que « 300 bauds » donnent en réalité 360 bauds. Source : `Ekaitza_Itzali/main.py`, README d'Ekaitza_Itzali.
* **StartCommunication** : `81 13 F7 81`. Source : `Ekaitza_Itzali/main.py`.
* Réponse : `03 C1 57 8F AA`. Source : `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino` (commit `e79d8db`).
* L'émulateur revient au repos après 5 s sans requête : une session inactive doit être rouverte. Source : `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino`. À vérifier sur le calculateur.

## Trames

* La **somme de contrôle** est la somme des octets de la trame, modulo 256, ajoutée en dernier octet. Source : `Ekaitza_Itzali/main.py`.
* La K-line étant une ligne unique, **l'écho de la requête est relu** avant la réponse du calculateur. Source : `Ekaitza_Itzali/main.py`.

## Services

* **StartDiagnosticSession** : `02 10 A0`, réponse `01 50 51`. Sources : `Ekaitza_Itzali/main.py`, `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino`.
* Une réponse positive porte le service de la requête + `40` ; une réponse négative est `03 7F <service> <code> cs` (norme ISO 14230).

## Fin de session

* **StopDiagnosticSession** `01 20` puis **StopCommunication** `01 82` (norme ISO 14230 ; discovery2-diag les envoie en fin de session). Elles ne modifient rien dans le calculateur. Envoyées par l'application Android seulement ; réponse du Td5 NNN à vérifier.
* 60 ms de pause avant chacune : le 01/01/2027 sur NNN, `01 20` envoyé 14 ms après une réponse est resté sans réponse, puis `01 82` a été refusé (`7F 82 10`). Effet de la pause non encore vérifié sur véhicule.
* Observé le 30/12/2026 sur NNN (application Android, sans ces trames) : 15 `StartCommunication` de suite refusés (`03 7F 81 10 13`) pendant 46 s, essais espacés de 2 à 6 s ; la session ne s'est rouverte qu'après une coupure du contact (confirmée par le conducteur). Cause probable, non démontrée : session précédente restée ouverte, entretenue par les relances.

## Accès sécurisé

* **Demande de seed** : `02 27 01`. Source : `Ekaitza_Itzali/main.py`.
* **Envoi de la clé** : `04 27 02 kk kk`, où `kk kk` est la clé de 2 octets calculée à partir du seed. Source : `Ekaitza_Itzali/main.py`.
* Réponses : seed `04 67 01 ss ss cs`, clé acceptée `02 67 02 6B`.
* **Couple de référence** : au seed `45 DA`, la clé attendue est `F8 8B`. Source : `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino`, qui envoie ce seed et n'accepte que cette clé. Il sert à vérifier un générateur de clé (`python -m td5 cle`).
* **Algorithme de clé** : il n'est pas décrit ici. On le trouve dans `td5keygen/keygen.c`, sous licence BSD-2-Clause (Copyright 2017 paul@discotd5.com), et dans la fonction `keyGenerate()` de `LRDuinoTD5/td5comm.cpp`, qui s'appuie sur `LRDuinoTD5/keygen.h` (BSD-2-Clause, même titulaire). Voir [LICENCES-TIERS.md](../LICENCES-TIERS.md).

## Données

Les lectures de données utilisent le service `21` (lecture par identifiant local) : requête `02 21 pp`, réponse `LL 61 pp` suivie des valeurs, puis la somme de contrôle. Les valeurs sur 2 octets sont en poids fort d'abord. Td5OpenDiag-android les lit toutes comme des entiers signés.

**La table de référence est [docs/donnees/mesures-td5.csv](donnees/mesures-td5.csv)** : pour chaque mesure, la requête, la position et la taille de la valeur dans la réponse, le signe, la conversion `brut × facteur + décalage`, les sources et les réserves. La bibliothèque Rust et l'outil Python la lisent tous deux.

| Requête | Mesures | Sources concordantes | Réserves |
| --- | --- | --- | --- |
| `02 21 09` | Régime (tr/min) | Ekaitza, Td5OpenDiag, TD5EcuEmulatorMM, Td5-Diagnostic-App | |
| `02 21 10` | Tension batterie (÷ 1000, V) | Ekaitza, Td5OpenDiag, Td5-Diagnostic-App | |
| `02 21 1A` | Températures liquide, air d'admission, air extérieur, carburant (÷ 10 − 273,2, °C), octets 3, 7, 11 et 15 | Ekaitza, Td5OpenDiag, Td5-Diagnostic-App (sauf air extérieur) | Air extérieur : seulement sur les modèles EU3 selon Td5OpenDiag. Td5-Diagnostic-App lit aux octets 5, 9 et 17 la tension des sondes (÷ 1000, V) |
| `02 21 0D` | Vitesse (1 octet, km/h) | Ekaitza, Td5OpenDiag, TD5Tester, Td5-Diagnostic-App | Un commentaire de l'émulateur parle de mph, contredit par les autres sources |
| `02 21 1C` | Pression collecteur absolue (÷ 100, kPa), débit d'air | Pression : Ekaitza (÷ 10 000 en bar), Td5OpenDiag, Td5-Diagnostic-App | Débit : brut ÷ 10 kg/h (TD5Tester, confirmé sur Discovery 2 par discovery2-diag) ; Td5-Diagnostic-App donnait ÷ 100 |
| `02 21 23` | Pression atmosphérique (÷ 100, kPa) | Ekaitza (÷ 10 000 en bar), Td5OpenDiag, Td5-Diagnostic-App | |
| `02 21 1B` | Pédale d'accélérateur : pistes 1, 2 et 3 (÷ 1000, V) aux octets 3, 5 et 7, alimentation 5 V dans les deux derniers octets de données (réponse de 8 octets sur NNN, 10 sur MSB, d'après discovery2-diag) | Ekaitza, Td5-Diagnostic-App | Td5OpenDiag lit la piste 3 en % et l'alimentation aux octets 9-10 |
| `02 21 1D` | Demande conducteur (signée), débit injecté (÷ 100, mg/coup) | Td5OpenDiag, TD5Tester, Td5-Diagnostic-App | Limites de fumée et de couple (octets 13 et 15) : ordre inversé entre TD5Tester et Td5-Diagnostic-App, non décodées |
| `02 21 21` | Écart de régime au ralenti (signé, tr/min) | Ekaitza, Td5-Diagnostic-App | |
| `02 21 40` | Irrégularité des 5 cylindres (signée, tr/min) | Ekaitza, Td5OpenDiag, Td5-Diagnostic-App | |
| `02 21 37` | Vanne EGR (÷ 100, %) | Td5-Diagnostic-App | Une seule source, marquée à vérifier par son auteur |
| `02 21 38` | Wastegate (÷ 100, %) | Td5-Diagnostic-App | Une seule source, marquée à vérifier par son auteur |
| `02 21 45` | Volet d'admission EGR (÷ 100, %) | Td5-Diagnostic-App | Une seule source |

Réponses relevées sur un calculateur de banc, d'après `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino` et son README (« sniffed from real ECU on bench ») :

| Requête | Réponse | Valeurs décodées |
| --- | --- | --- |
| `02 21 09` | `04 61 09 02 ED 5D` | 749 tr/min |
| `02 21 10` | `06 61 10 36 69 36 99 E5` | 13,929 V |
| `02 21 1A` | `12 61 1A 0B CD 09 A9 0B B9 0A 0A 0B B9 0A 05 0B C9 09 C1 60` | liquide 28,9 °C, air d'admission 26,9 °C, air extérieur 26,9 °C, carburant 28,5 °C |
| `02 21 0D` | `03 61 0D 27 98` | 39 |
| `02 21 1C` | `0A 61 1C 27 48 27 1C 02 61 07 E9 8C` | 100,56 kPa, 60,9 kg/h |
| `02 21 23` | `06 61 23 27 70 27 45 8D` | 100,96 kPa |
| `02 21 1D` | `14 61 1D FE 0C 75 30 11 3E 50 50 00 00 0F A0 00 00 15 7C 00 28 98` | demande −5,00, débit 205,6 mg/coup ; l'auteur de l'émulateur indique avoir réglé lui-même le débit injecté, et ces valeurs ne décrivent pas un moteur en marche |

L'émulateur ne répond pas à `02 21 1B`, `02 21 21`, `02 21 40`, `02 21 37`, `02 21 38` ni `02 21 45`. Ces réponses alimentent le profil `emulateur` du simulateur de `tools/python`.

Hors liste blanche, connues des sources mais non utilisées : `02 21 20` (envoyée par l'émulateur et LRDuinoTD5 avant les lectures d'injection, rôle inconnu), `02 21 1E` (contacteurs : frein, embrayage, régulateur, contact ; carte de bits décodée par Td5-Diagnostic-App), `02 21 36` (relais : pompe, préchauffage, ventilateur, voyant moteur ; idem), `02 1A 87` (VIN), `02 1A 9A` (type d'ECU), et les commandes `03 30 …` / `03 31 …` (tests d'actionneurs). Td5-Diagnostic-App espace ses requêtes d'au moins 55 ms et envoie `02 3E 01` pour maintenir la session.

## Nom de la cartographie

Requête `02 21 32`, lecture dans la session ouverte, sans autre changement. Réponse attendue : `16 61 32`, puis 8 caractères de variante programme, 8 de variante carburant, 4 d'homologation et la somme. Sources : `Ekaitza_Itzali/main_menu.py` (`get_setting`), `Td5-Diagnostic-App/Firmware/Td5_Diagnostic/td5_provider.cpp` (`readEcuIdentity`) ; `TD5Tester` et `Td5OpenDiag-android` envoient la même requête. **Pas encore observée par ce projet sur un calculateur.**

Le code carburant désigne le véhicule et la norme (`sthle` : Defender manuel Europe EU2), d'après `td5mapVariants.cpp` de Td5MapEditor. Ce nom ne dit ni si le contenu a été modifié, ni quel moteur est monté. Le numéro du moteur, frappé sur le bloc côté échappement ([manuel d'atelier](https://workshop-manuals.com/landrover/defendertd5/introduction/location_of_identification_numbers/)), commence par 10P à 14P en EU2 et 15P à 19P en EU3 ([td5inside](https://www.td5inside.pt/en/tech-info)).

## Options et codage des injecteurs

Suivi et preuves : [decodage.md](decodage.md).

Requête `02 21 20`, lue après le nom de la carto : 4 octets, champ de bits construit par le programme, en partie depuis des mots de la partie carburant. Établi par désassemblage d'un programme NNN `sttlp009` (table des identifiants du service 21). **Nom de chaque bit inconnu ; jamais observée sur véhicule.**

`02 21 3D`, lue pendant la connexion et notée brute au journal, renvoie 18 octets : trois réglages par cylindre (6 places, la sixième à 0) utilisés dans le calcul d'injection, c'est-à-dire le codage des injecteurs, et non les options. Même source, plus une réponse observée sur un NNN.

## Défauts

* **Lecture des défauts** : `02 21 3B`. Sources concordantes : `LRDuinoTD5/td5comm.cpp`, `td5opencomstm32/td5comm.cpp`, `TD5Tester` et `Td5OpenDiag-android` (`Requests.java`), `Ekaitza_Itzali/main_menu.py`. TD5EcuEmulatorMM déclare la trame mais n'y répond pas.
* **Réponse** : 39 octets, `25 61 3B`, puis une **carte de bits de 35 octets**, puis la somme de contrôle. Chaque bit à 1 signale un défaut. Sources : longueur 39 dans `TD5Tester` / `Td5OpenDiag-android` et `td5opencomstm32` ; carte de 35 octets dans `LRDuinoTD5/td5comm.cpp`, fonction `getFaultCodes()`.
* **Numérotation** : le défaut `ii-b` est le bit `b − 1` (poids faible = bit 1) de l'octet de données n° `ii`, le premier octet de données étant le 4e de la réponse. Sources concordantes : `Td5OpenDiag-android` (`ConnectFragment.java`, `FaultCodes.java`) et `Ekaitza_Itzali/main_menu.py`.
* **Libellés** : table du projet [docs/donnees/defauts-td5.csv](donnees/defauts-td5.csv), 212 défauts décrits. Les libellés français sont rédigés pour le projet à partir des deux sources ci-dessus, qui concordent sur 211 positions. Le suffixe des sources « (L) » / « (C) » est rendu par l'état `memorise` / `present`. Les incohérences des sources sont signalées dans la colonne `a_verifier` (39 lignes), pas corrigées : octets 11 et 13 identiques, octets 12 et 14 identiques, 25-4 et 25-5 marqués mémorisés dans un groupe de défauts présents, 16-1 et 32-3 décrits par une seule source, traduction de « high speed crank » à confirmer. Le bit 06-6 n'est décrit par aucune source.
* **Effacement** : `14 31 DD` suivi de 18 octets à zéro (somme `22`), réponse `02 71 DD 50`. C'est une écriture ([securite.md](securite.md#écriture-autorisée)). Sources : `LRDuinoTD5`, `td5opencomstm32` et `Td5OpenDiag-android` envoient la même trame ; les écoutes d'un appareil sur un MSB, `Ekaitza_Itzali/Sniffing/…/Read_Faults_and_clear.log` et `TD5Tester/docs/sniffing.log` (probablement la même capture), montrent la réponse. `Td5-Diagnostic-App` note une réponse tardive (environ 300 ms). **Validée par ce projet sur un NNN le 01/01/2027** (moteur arrêté) : réponse `02 71 DD 50` en 32 ms, et moins de défauts à la relecture. Sur le même véhicule, `02 21 09` demandé juste après `02 21 3B` est resté une fois sans réponse : l'application attend 45 ms et réessaie.

## Cartographie

Lecture mémoire, routine de vérification `31 02` et sommes de contrôle : voir [cartographie-nnn.md](cartographie-nnn.md). Compléments sur la liaison et les codes : [diagnostic-discotd5.md](diagnostic-discotd5.md).

## Questions ouvertes

* Ekaitza_Itzali envoie une requête `02 21 02` juste après l'envoi de la clé, sans que son rôle soit documenté. Elle est hors de la liste blanche de la phase 1 (voir [securite.md](securite.md)) tant qu'on ne sait pas ce qu'elle fait.
* Lecture des défauts : à confirmer sur la voiture (longueur de réponse, état mémorisé ou présent, libellés marqués à vérifier). Comparer avec une lecture Nanocom serait le meilleur contrôle.
* Délais entre trames et temps de réponse maximal du calculateur : à mesurer sur nos traces. Valeurs de départ de l'outil Python : 10 ms avant chaque requête et 100 ms entre les étapes de l'ouverture de session, reprises d'`Ekaitza_Itzali/main.py`.
* Maintien de session : `LRDuinoTD5/td5comm.cpp` envoie périodiquement `02 3E 01` (keep alive). Cette trame est hors liste blanche ; on vérifiera d'abord si la lecture continue suffit à garder la session ouverte pendant 30 minutes. L'application Android (0.16.0) entretient sa session par `02 21 09` après 1,5 s sans échange ; non essayé sur la voiture.
* Différences de protocole entre calculateurs MSB et NNN : à établir.
* Mesures marquées à vérifier dans [docs/donnees/mesures-td5.csv](donnees/mesures-td5.csv) : facteur du débit d'air, EGR, wastegate, volet d'admission EGR, air extérieur. À confirmer sur la voiture, idéalement en comparant avec la Nanocom.
* Délai entre requêtes : 10 ms dans l'outil Python (d'après Ekaitza), au moins 55 ms dans Td5-Diagnostic-App. À mesurer sur la voiture.
