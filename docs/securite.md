# Sécurité

Un calculateur moteur pilote l'injection : une requête mal formée ou une écriture interrompue peut immobiliser le véhicule. Les règles ci-dessous s'imposent à tous les outils du projet, du prototype Python au firmware.

## Liste blanche de la phase 1

En phase 1, les outils n'envoient **que** les trames suivantes au calculateur. Toute autre trame est refusée par le code avant envoi.

| Trame | Rôle | Source |
| --- | --- | --- |
| `81 13 F7 81` | StartCommunication | [protocole-td5.md](protocole-td5.md#initialisation) |
| `02 10 A0` | StartDiagnosticSession | [protocole-td5.md](protocole-td5.md#services) |
| `02 27 01` | Demande de seed | [protocole-td5.md](protocole-td5.md#accès-sécurisé) |
| `04 27 02 kk kk` | Envoi de la clé | [protocole-td5.md](protocole-td5.md#accès-sécurisé) |
| `01 20` | StopDiagnosticSession, fin de session (ajoutée le 30/12/2026) | [protocole-td5.md](protocole-td5.md#fin-de-session) |
| `01 82` | StopCommunication, ferme la liaison (ajoutée le 30/12/2026) | [protocole-td5.md](protocole-td5.md#fin-de-session) |
| `02 21 09` | Lecture du régime | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 10` | Lecture de la tension batterie | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 1A` | Lecture des températures | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 0D` | Lecture de la vitesse (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 1B` | Lecture de la pédale d'accélérateur (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 1C` | Lecture de la pression collecteur et du débit d'air (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 1D` | Lecture de l'injection (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 21` | Lecture de l'écart de régime (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 23` | Lecture de la pression atmosphérique (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 40` | Lecture de l'irrégularité des cylindres (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 37` | Lecture de la vanne EGR (ajoutée le 01/12/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 38` | Lecture de la wastegate (ajoutée le 01/12/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 45` | Lecture du volet d'admission EGR (ajoutée le 01/12/2026) | [protocole-td5.md](protocole-td5.md#données) |
| `02 21 3B` | Lecture des défauts (ajoutée le 30/11/2026) | [protocole-td5.md](protocole-td5.md#défauts) |
| `02 21 32` | Nom de la cartographie, bibliothèque Rust et application (ajoutée le 31/12/2026) | [protocole-td5.md](protocole-td5.md#nom-de-la-cartographie) |
| `02 21 20` | Options en octets bruts, bibliothèque Rust et application, lus pendant la connexion (ajoutée le 01/01/2027) | [protocole-td5.md](protocole-td5.md#options-et-codage-des-injecteurs) |
| `02 21 xx` | 38 identifiants de la table du service 21 du programme, lus par la série de tests de l'application, réponses brutes, VIN masqué (ajoutée le 01/01/2027) | [decodage.md](decodage.md#série-de-tests) |
| `02 21 36`, `02 21 43` | États des sorties et tensions des capteurs, lus en direct par l'application (ajoutée le 01/01/2027) | [decodage.md](decodage.md#21-43--tensions-brutes-des-capteurs) |
| `05 23 00 0D AA 0A`, `05 23 00 0F 5C 04` | Lecture de la mémoire vive : temps de charge des cinq injecteurs et secondes depuis la mise sous tension, application (ajoutée le 01/01/2027). Adresses tirées du profil du programme ([profils-programmes.csv](donnees/profils-programmes.csv)), longueurs figées dans le code, mémoire vive seulement : le service `23` lit aussi le VIN | [decodage.md](decodage.md#lecture-de-la-mémoire-service-23) |
| `02 1A 87` | Identification, dont le VIN, lue pendant la connexion de l'application (ajoutée le 01/01/2027). La réponse n'entre ni dans les traces ni dans le rapport ; le VIN reste en mémoire, masqué à l'écran | [decodage.md](decodage.md#vin) |
| `02 21 3D` | Codage des injecteurs en octets bruts, bibliothèque Rust et application (ajoutée le 01/01/2027) | [protocole-td5.md](protocole-td5.md#options-et-codage-des-injecteurs) |
| `05 23 a2 a1 a0 nn` | Lecture mémoire, outil Python (ajoutée le 26/12/2026) et bibliothèque Rust pour l'application (31/12/2026) : adresses `0x110000` à `0x13FFEF`, 64 ou 16 octets | [cartographie-nnn.md](cartographie-nnn.md#lire-et-sauvegarder-la-carto-en-place) |

Toutes celles de ce tableau sont des lectures ou des ouvertures et fermetures de session. La mémoire lue contient le VIN et le codage antidémarrage : elle n'est jamais écrite dans les traces. Les trames sont données sans leur somme de contrôle. L'ajout d'une trame à cette liste passe par une pull request qui documente sa source et son effet.

## Écriture autorisée

| Trame | Niveau | Effet | Source |
| --- | --- | --- | --- |
| `14 31 DD` + 18 octets à zéro | 1 | Efface les défauts mémorisés (ajoutée le 01/01/2027) | [protocole-td5.md](protocole-td5.md#défauts) |
| `03 30 B7 FF` | 1 | Test du compte-tours : environ 3 000 tr/min pendant environ 0,5 s (ajoutée le 01/01/2027), réponse `02 70 B7` | [decodage.md](decodage.md#test-du-compte-tours) |
| `03 30 id FF`, `id` = `A1` pompe, `A2` voyant moteur, `A3` compresseur de clim, `A4` ventilateur, `AB` voyant de préchauffage, `B3` relais de préchauffage | 1 | Force l'actionneur tant que la trame est renvoyée ; relâché par le calculateur peu après (ajoutées le 01/01/2027), réponse `02 70 id` | [decodage.md](decodage.md#commandes-de-test-des-organes) |
| `03 31 C2 n`, `n` = 1 à 5 | 1 | Une impulsion sur l'injecteur `n` (ajoutée le 01/01/2027), réponse `02 71 C2` | [decodage.md](decodage.md#commandes-de-test-des-organes) |

Le test du compte-tours n'est compilé qu'avec l'option `actionneurs` (application Android seulement) et seule sa fonction l'envoie, une fois. Conditions : confirmation à chaque envoi, régime relu juste avant, refus si le moteur tourne ou si le régime est inconnu.

Organes et injecteurs : même option `actionneurs`. Confirmation à l'écran, moteur arrêté vérifié avant chaque envoi, refus si le régime est inconnu. Un organe n'est commandé que tant que le doigt reste sur le bouton, au plus 10 s (5 s pour le relais de préchauffage) ; quitter l'écran arrête les renvois. Ces durées sont un choix du projet, pas des valeurs constructeur. Injecteurs : une seule impulsion par confirmation. `A0` (relais principal, coupe le calculateur), `BD` et `BE` (EGR, wastegate) sont refusés. Aucun autre actionneur n'est admis. Premier essai sur véhicule le 01/01/2027 : voyant moteur, pompe, préchauffage, compresseur de clim, ventilateur et injecteurs ont réagi ; voyant de préchauffage aussi ; compte-tours non confirmé.

L'effacement ne figure pas dans la liste blanche ci-dessus : la bibliothèque Rust ne la compile qu'avec l'option `effacement` (application Android, ni le boîtier ni l'outil Python) et seule la fonction d'effacement l'envoie. Conditions : confirmation, moteur arrêté, défauts relus et enregistrés avant, relecture après.

## Niveaux d'écriture

Règle décidée le 25/12/2026. Elle fixe les conditions ; hors les trames ci-dessus, rien n'est autorisé tant qu'une pull request n'ajoute pas les trames d'un niveau, avec leur source et leur effet.

| Niveau | Fonctions | Conditions |
| --- | --- | --- |
| 1 | Effacement des défauts, tests d'actionneurs moteur | Autorisé sur le véhicule, une action à la fois, après confirmation explicite. Actionneurs : véhicule à l'arrêt, moteur arrêté. Effacement : défauts lus et enregistrés avant. |
| 2 | Réglages, codage des injecteurs | Validation répétée sur un **calculateur de banc**, sauvegarde complète, relecture après écriture, puis véhicule. |
| 3 | Apprentissage antidémarrage, cartographie | Conditions du niveau 2, et récupération après échec testée sur banc. |

* Le test des injecteurs est de niveau 1, mais il peut projeter du carburant à haute pression : jamais avec un injecteur déposé ou un raccord ouvert.
* Les fonctions qui agissent sur les freins (pompe, vannes, purge ABS) et celles de l'alarme ne sont pas encore classées, donc interdites.
* Chaque niveau s'active séparément et reste désactivé par défaut.

## Règles permanentes

* **Les écritures suivent les [niveaux](#niveaux-décriture) ci-dessus.** Une fonction qui n'est classée dans aucun niveau est interdite.
* **Sauvegarde complète** du calculateur avant toute écriture de niveau 2 ou 3, vérifiée par relecture.
* **Aucun autre outil de diagnostic branché en même temps** sur la prise OBD. À partir de la phase 2, le boîtier se retire du bus s'il détecte un autre testeur.
* **Pas de test en roulant sans un passager au volant** : la personne qui conduit ne manipule ni le PC ni le téléphone.
* **Aucune modification des fonctions de dépollution.** Le projet n'acceptera aucune contribution en ce sens.
