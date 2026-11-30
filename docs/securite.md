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

Toutes sont des lectures. Les trames sont données sans leur somme de contrôle. L'ajout d'une trame à cette liste passe par une pull request qui documente sa source et son effet.

## Règles permanentes

* **Aucune écriture sur la voiture** (réglages, codage des injecteurs, effacement des défauts, cartographie) avant que la fonction ait été validée à plusieurs reprises sur un **calculateur de banc**.
* **Sauvegarde complète** du calculateur avant toute écriture, vérifiée par relecture.
* **Aucun autre outil de diagnostic branché en même temps** sur la prise OBD. À partir de la phase 2, le boîtier se retire du bus s'il détecte un autre testeur.
* **Pas de test en roulant sans un passager au volant** : la personne qui conduit ne manipule ni le PC ni le téléphone.
* **Aucune modification des fonctions de dépollution.** Le projet n'acceptera aucune contribution en ce sens.
