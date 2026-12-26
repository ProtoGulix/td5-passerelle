# Cahier des charges

> **État : version 0.1, à valider.** Les exigences tirées du [README](../README.md), du [plan](plan.md) et des règles de [sécurité](securite.md) sont acquises. Les valeurs marquées **(proposition)** sont des points de départ à confirmer ; la liste des décisions à prendre est en fin de document.

## 1. Objet

Td5 Passerelle remplace une console de diagnostic propriétaire (type Nanocom) pour l'entretien courant d'un moteur Land Rover Td5. Un boîtier ESP32 branché sur la prise OBD dialogue seul avec le calculateur par la K-line, et sert une application web à un téléphone ou un PC en Wi-Fi.

## 2. Périmètre

| Élément | Dans le périmètre | Remarque |
| --- | --- | --- |
| Véhicule de développement | Defender Td5 de 1999, calculateur NNN | Référence exacte à relever (issue #5) |
| Calculateurs | NNN en priorité ; MSB en lecture, compatibilité documentée au fil des essais | La reprogrammation MSB (changement de puce) est hors périmètre |
| Véhicules | Defender et Discovery 2 Td5 | Autres calculateurs : phase 6 seulement |
| Clients | Navigateur web récent sur téléphone (Android, iOS) ou PC | Aucune installation |

**Hors périmètre** : toute modification des fonctions de dépollution ; tout accès Internet ou service en ligne ; le diagnostic des autres calculateurs du véhicule (ABS, airbag, boîte automatique) avant la phase 6.

## 3. Exigences fonctionnelles

| Id | Exigence | Phase |
| --- | --- | --- |
| F-01 | Établir une session de diagnostic avec le calculateur : initialisation rapide, ouverture de session, accès sécurisé seed/key. | 1 |
| F-02 | Lire en continu le régime, les températures, la pression turbo, la tension batterie et les données d'injection. | 1 et 2 |
| F-03 | Lire les défauts mémorisés et les afficher avec un libellé en français. | 1 à 4 |
| F-04 | Effacer les défauts, après confirmation explicite de l'utilisateur. | 4 |
| F-05 | Enregistrer chaque session au format de trace du projet ([traces/FORMAT.md](../traces/FORMAT.md)). | 1 |
| F-06 | Générer un signal de régime pour piloter un compte-tours, à partir du régime lu ou de la broche 19 du calculateur selon les résultats de la phase 0. | 2 |
| F-07 | Servir l'application web en Wi-Fi depuis le boîtier. | 2 à 4 |
| F-08 | Tableau de bord des données moteur en temps réel. | 4 |
| F-09 | Enregistrer les données moteur et les exporter en CSV. | 4 |
| F-10 | Carnet d'entretien : interventions, défauts relevés, réglages du véhicule, stockés dans le boîtier et exportables. | 4 |
| F-11 | Tests d'actionneurs (niveau 1 de [securite.md](securite.md#niveaux-décriture)) et codage des injecteurs (niveau 2, après validation sur calculateur de banc). | 4 |
| F-12 | Lire, éditer et écrire les cartographies des calculateurs NNN, avec sauvegarde et récupération testées. | 5 |
| F-13 | Se retirer de la K-line si un autre testeur est détecté sur la prise. | 2 |

## 4. Exigences de sécurité

Elles reprennent [securite.md](securite.md) et priment sur toutes les autres.

| Id | Exigence |
| --- | --- |
| S-01 | Seules les trames de la liste blanche sont envoyées ; toute autre trame est refusée par le code avant envoi. Chaque niveau d'écriture a sa propre liste, désactivée par défaut. |
| S-02 | Les écritures suivent trois niveaux de risque ([securite.md](securite.md#niveaux-décriture)). Niveau 1 (effacement des défauts, actionneurs) : autorisé sur le véhicule, avec confirmation. Niveaux 2 (réglages, codage des injecteurs) et 3 (antidémarrage, cartographie) : jamais sur le véhicule avant validation répétée sur un calculateur de banc. |
| S-03 | Sauvegarde complète et vérifiée du calculateur avant toute écriture de niveau 2 ou 3. Avant un effacement, les défauts lus sont enregistrés. |
| S-04 | Aucune fonction ne modifie la dépollution. |
| S-05 | Une perte de communication ou une coupure d'alimentation pendant une lecture ne laisse jamais le calculateur dans un état anormal. |
| S-06 | L'application ne demande aucune manipulation pendant la conduite au conducteur ; les essais en roulant se font avec un passager. |

## 5. Exigences matérielles

| Id | Exigence | Phase |
| --- | --- | --- |
| M-01 | Prototype PC : câble KKL 409.1 à puce FTDI FT232RL (identifiant USB `0403:6001`). | 1 |
| M-02 | Interface K-line par transceiver dédié (L9637D), conforme ISO 9141 / 14230, 10400 bauds, sur la base du matériel de Td5-Diagnostic-App (XIAO ESP32-S3). | 2 |
| M-03 | Alimentation depuis la prise OBD (12 V nominal), protégée : suppresseur de transitoires, protection contre l'inversion de polarité, régulateur abaisseur tolérant 40 V en entrée. | 3 |
| M-04 | Coupure automatique au contact coupé ; consommation au repos inférieure à 1 mA **(proposition)**. | 3 |
| M-05 | Carte au format d'une fiche OBD, dans un boîtier étanche. | 3 |
| M-06 | Fonctionnement de −20 °C à +70 °C dans l'habitacle **(proposition)**. | 3 |
| M-07 | Schémas et circuit imprimé sous KiCad, licence CERN-OHL-S-2.0. | 3 |

## 6. Exigences logicielles

| Id | Exigence | Phase |
| --- | --- | --- |
| L-01 | Les outils Python servent à explorer ; la logique du protocole vit dans une seule bibliothèque Rust `no_std` (`firmware/td5-protocole`) utilisée par le firmware. | 1 et 2 |
| L-02 | Les traces de la phase 1 servent de tests de non-régression de la bibliothèque Rust, rejouées par `cargo test`, sans véhicule. | 2 |
| L-03 | Rafraîchissement des données affichées au moins 2 fois par seconde **(proposition)**. | 2 |
| L-04 | Plusieurs clients peuvent afficher l'application en même temps ; un seul peut lancer une action. | 4 |
| L-05 | Point d'accès Wi-Fi protégé par mot de passe, modifiable par l'utilisateur. | 2 |
| L-06 | Interface en français ; textes prévus pour être traduits. | 4 |
| L-07 | Logiciel sous GPL-3.0-or-later ; reprise de code tiers limitée aux licences MIT et BSD, avec leurs notices ([LICENCES-TIERS.md](../LICENCES-TIERS.md)). | toutes |

## 7. Critères de validation

Ce sont les critères de sortie des phases du [plan](plan.md) :

| Phase | Critère |
| --- | --- |
| 0 | Signal régime connu |
| 1 | Session stable de 30 min |
| 2 | Traces de la phase 1 reproduites, compte-tours fonctionnel |
| 3 | 3 mois sans incident ni décharge batterie |
| 4 | Nanocom inutile pour l'entretien courant |
| 5 | Écriture et restauration validées sur banc |
| 6 | Un autre utilisateur a monté le boîtier |

## 8. Décisions à prendre

* Consommation au repos maximale (M-04) et plage de température (M-06).
* Fréquence de rafraîchissement minimale (L-03).
* Source du signal compte-tours : régime lu par la K-line ou broche 19 du calculateur (F-06), selon le relevé à l'oscilloscope (issue #4).
* Choix et tension du compte-tours (issue #3).
* Stockage du carnet d'entretien : dans le boîtier seulement, ou aussi exporté vers le client (F-10).
* Acquisition d'un calculateur de banc, et à quelle phase (prérequis de S-02).
