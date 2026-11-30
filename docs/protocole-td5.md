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

## Accès sécurisé

* **Demande de seed** : `02 27 01`. Source : `Ekaitza_Itzali/main.py`.
* **Envoi de la clé** : `04 27 02 kk kk`, où `kk kk` est la clé de 2 octets calculée à partir du seed. Source : `Ekaitza_Itzali/main.py`.
* Réponses : seed `04 67 01 ss ss cs`, clé acceptée `02 67 02 6B`.
* **Couple de référence** : au seed `45 DA`, la clé attendue est `F8 8B`. Source : `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino`, qui envoie ce seed et n'accepte que cette clé. Il sert à vérifier un générateur de clé (`python -m td5 cle`).
* **Algorithme de clé** : il n'est pas décrit ici. On le trouve dans `td5keygen/keygen.c`, sous licence BSD-2-Clause (Copyright 2017 paul@discotd5.com), et dans la fonction `keyGenerate()` de `LRDuinoTD5/td5comm.cpp`, qui s'appuie sur `LRDuinoTD5/keygen.h` (BSD-2-Clause, même titulaire). Voir [LICENCES-TIERS.md](../LICENCES-TIERS.md).

## Données

| Donnée | Requête | Réponse | Conversion | Source |
| --- | --- | --- | --- | --- |
| Régime | `02 21 09` | 2 octets | valeur brute en tr/min | `Ekaitza_Itzali/main.py` |
| Tension batterie | `02 21 10` | 2 octets | valeur ÷ 1000, en V | `Ekaitza_Itzali/main.py` |
| Températures | `02 21 1A` | plusieurs valeurs de 2 octets | première valeur (liquide de refroidissement) ÷ 10 − 273,2, en °C | `Ekaitza_Itzali/main.py` |

Réponses relevées sur un calculateur de banc, d'après `TD5EcuEmulatorMM/TD5EcuEmulatorMM.ino` et son README (« sniffed from real ECU on bench ») :

| Requête | Réponse | Valeur décodée |
| --- | --- | --- |
| `02 21 09` | `04 61 09 02 ED 5D` | 749 tr/min |
| `02 21 10` | `06 61 10 36 69 36 99 E5` | 13,929 V |
| `02 21 1A` | `12 61 1A 0B CD 09 A9 0B B9 0A 0A 0B B9 0A 05 0B C9 09 C1 60` | liquide 28,9 °C |

Elles alimentent le profil `emulateur` du simulateur de `tools/python`.

## Défauts

* Les défauts sont lus sous la forme d'une **carte de bits de 35 octets** : chaque bit à 1 signale un défaut. Source : `LRDuinoTD5/td5comm.cpp` (commit `fcf94d6`), fonction `getFaultCodes()`.

## Questions ouvertes

* Ekaitza_Itzali envoie une requête `02 21 02` juste après l'envoi de la clé, sans que son rôle soit documenté. Elle est hors de la liste blanche de la phase 1 (voir [securite.md](securite.md)) tant qu'on ne sait pas ce qu'elle fait.
* La trame de lecture des défauts n'est pas encore dans la liste blanche. Elle sera documentée et ajoutée après relecture.
* Délais entre trames et temps de réponse maximal du calculateur : à mesurer sur nos traces. Valeurs de départ de l'outil Python : 10 ms avant chaque requête et 100 ms entre les étapes de l'ouverture de session, reprises d'`Ekaitza_Itzali/main.py`.
* Maintien de session : `LRDuinoTD5/td5comm.cpp` envoie périodiquement `02 3E 01` (keep alive). Cette trame est hors liste blanche ; on vérifiera d'abord si la lecture continue suffit à garder la session ouverte pendant 30 minutes.
* Différences de protocole entre calculateurs MSB et NNN : à établir.
* Signification des autres valeurs renvoyées par `02 21 1A` (air, extérieur, carburant) : à confirmer sur la voiture.
