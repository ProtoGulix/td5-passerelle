# Journal des modifications

Toutes les évolutions notables du projet sont consignées ici. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).

## [Non publié]

### Corrigé

- Application Android 0.8.2, effacement des défauts : le régime est lu après une pause et jusqu'à trois fois (sans réponse au premier essai sur véhicule) ; un refus dit le régime lu et quoi faire. Jamais d'effacement si le régime reste inconnu.
- Premier essai sous Windows, suivi sur simulateur : `.csv` exportés dans `tools/python` ignorés par Git, répétition à la maison des commandes de la voiture, ports COM étrangers au câble et refus normal de `defauts` par le profil `emulateur` expliqués.
- Lecture de la pédale sur les calculateurs qui répondent sur 8 octets (NNN) : l'alimentation 5 V est lue dans les deux derniers octets de données.

### Ajouté

- Application Android 0.16.0 : une seule session avec le calculateur, partagée par les pages et l'enregistrement ; les lectures ne la rouvrent plus. Essayé en simulé seulement.
- Application Android 0.15.5 : en mode simulé, « Connexion » coche les étapes en vert comme en réel ; le bandeau reste jaune.
- Application Android 0.15.4 : en mode simulé, le bandeau du titre passe en jaune avec « SIMULÉ » à gauche de l'engrenage ; l'ancien bandeau séparé est supprimé.
- Application Android 0.15.3 : VIN du calculateur décodé (11 caractères puis la série en BCD), « Coupe le moteur » en rouge sur « Organes », compteur affiché en « Heures calculateur ». Les écrans de Diagnostic montrent leurs valeurs en gris avant la lecture, sans écran vide.
- Application Android 0.15.2 : sur « Organes », les tests sont bloqués tant que le moteur n'est pas lu à l'arrêt. Le compteur de « Charge injecteurs » n'est plus présenté comme une durée depuis le contact (démenti sur véhicule). Quand le VIN n'est pas repéré, la carte VIN montre la réponse brute, à l'écran seulement.
- Application Android 0.15.1 : la carte « Carto en place » affiche le code du programme, avec le véhicule et 10P/15P dessous.
- Application Android 0.15.0 : profils par programme ([profils-programmes.csv](docs/donnees/profils-programmes.csv)). 28 programmes, NNN et MSB. Le nom de la carto (`21 32`) est lu à chaque session ; sans profil, la charge injecteurs n'est pas lue et les écrans affichent « Programme non vérifié ». Essayé en simulé seulement.
- Application Android 0.14.0 : VIN sur « Connexion » (`1A 87`, masqué, hors traces et rapport) et état de l'antidémarrage en lecture seule (`21 24`). Essayé en simulé seulement.
- Application Android 0.13.0 : écran « Charge injecteurs » : les cinq temps de charge comparés et le temps depuis la mise du contact, par deux lectures mémoire figées (`05 23`). Essayé en simulé seulement.
- Application Android 0.12.0 : rapport de problème au format 1, figé ([docs/rapport.md](docs/rapport.md)) : contexte, 200 dernières actions, valeurs du cœur, 300 dernières trames. Les traces `.jsonl` n'y sont plus jointes. Pas essayée sur véhicule.
- Application Android 0.9.0 : écrans « Options et contacteurs » (`21 20`, `21 1E` en direct) et « Air du moteur » (mesuré, attendu, écart), en lecture seule, et « Test compte-tours » (`30 B7 FF`), première commande d'actionneur : moteur arrêté, confirmation à chaque envoi. Décodage et garde-fous dans le cœur Rust. Essayé en simulé seulement.
- Application Android : « Série de tests », ouverte depuis Connexion. Étapes guidées (frein, embrayage, accélérateur, ralenti…) ; à chacune, les 38 identifiants du service 21 sont lus (`02 21 xx`, lecture seule) ; un refus n'arrête rien, les réponses sont gardées si la liaison tombe, et le rapport ne liste que ce qui change. Jamais essayée sur véhicule.
- Application Android : « Tester le câble » devient « Connexion », avec une étape « Options du calculateur » (`02 21 20`, lecture seule) notée en octets bruts à l'écran, au journal et au rapport, fermeture de session après une pause ; le codage des injecteurs (`02 21 3D`) y est noté aussi, brut. Décodage inconnu, jamais essayé sur véhicule.
- Application Android : effacement des défauts, la première écriture. Confirmation, moteur arrêté, liste gardée dans le journal avant l'envoi, chaque étape notée, relecture après. Validé sur un NNN (0.8.1).
- Écran Calculateur : étapes et schéma voiture / fichier, somme de contrôle détaillée (total attendu, trouvé, correction) pour le fichier dès l'import et pour la voiture, explication, textes raccourcis.
- Application Android : une sauvegarde `.bin` s'importe pour comparer ; le `.map` qu'elle contient s'exporte (sans VIN ni antidémarrage) ; différence entre les deux expliquée. Jamais essayé au flash.
- Application Android : retour au choix du fichier après un contrôle, lien « Changer de fichier » sur le résultat.
- Application Android : états vides (départ, fichier refusé, lecture impossible, traces, défauts, trajet).
- Application Android : un `.map` dont la somme Nanocom est fausse est refusé à l'import (« fichier abîmé »).
- Application Android : plantage à l'import d'un fichier servi par le réseau (Nextcloud) corrigé ; les fichiers sont lus et écrits en arrière-plan.
- Application Android, mode simulé : les mesures rejouent en temps réel un trajet relevé sur un Td5 (13 min, en boucle), au lieu de valeurs fixes. Seules les valeurs moteur sont embarquées.
- Application Android 0.6.1 : mode route (ouvert par une icône du bandeau ; 3 ou 4 valeurs au choix sur tout l'écran, portrait ou paysage), consommation instantanée et du trajet estimées d'après le débit injecté, courbe en fond de chaque case, valeur en plein écran avec courbe sur 1 min, 5 min ou le trajet. Essayé hors téléphone seulement.
- Application Android 0.5.0 : « Signaler un problème » réunit véhicule, téléphone, cordon, journal des étapes et traces dans un fichier texte relu avant envoi, seeds, clés et VIN masqués ; après un plantage, l'erreur est gardée et le rapport proposé. Essayé hors téléphone seulement.
- Application Android, écran « Calculateur » ouvert depuis la page Câble : lecture de la carto (partie carburant ou mémoire lisible en entier), comparaison à un fichier `.map` et sauvegarde dans le stockage privé, contenu lu exclu des traces. Essayé sur simulateur seulement.
- Application Android : le test du câble lit le nom de la carto (`02 21 32`, lecture seule) et affiche le véhicule et le moteur (10P ou 15P) pour lesquels elle est prévue. Essayé sur simulateur seulement.
- Application Android de test (`android/`), en lecture seule : détection du câble KKL FTDI, test de compatibilité, défauts et valeurs par le cœur `td5-protocole`. Essayée sur calculateur simulé (tests du cœur) seulement, pas sur téléphone.
- Sauvegarde de la carto par la prise OBD, en lecture seule : commandes `td5 sauvegarder-carto` et `td5 comparer-carto`, lecture mémoire `05 23` bornée dans la liste blanche, contenu lu exclu des traces. Essayée sur simulateur seulement.
- Sous Windows, l'initialisation rapide alterne entre l'octet à 360 bauds et l'état « break ».
- Premier essai sur véhicule : procédure Windows (`docs/premier-essai-windows.md`), commande `td5 installer-cle` (générateur de clé produit hors du dépôt depuis td5keygen), ouverture de session retentée trois fois, messages de dépannage, libellés de défauts douteux sur NNN signalés.
- Structure initiale du dépôt, licences GPL-3.0-or-later (logiciel) et CERN-OHL-S-2.0 (matériel).
- Sous-modules de référence vers les forks des projets sources, dans `references/`.
- Audit des licences des sources (`LICENCES-TIERS.md`) et liste des sources (`SOURCES.md`).
- Documentation de départ : cahier des charges, plan, squelette de la spécification du protocole, sécurité, format des traces.
- Outil Python de la phase 1 (`tools/python`) : liste blanche appliquée avant envoi, initialisation rapide, session en lecture seule, enregistrement et contrôle des traces, calculateur simulé et tests.
- Profil `emulateur` du simulateur (réponses relevées sur un calculateur de banc, couple seed / clé de référence, expiration de session) et commande `td5 cle` de vérification d'un générateur de clé.
- Bibliothèque Rust `no_std` `firmware/td5-protocole` : trames, liste blanche, échange sur la K-line, session et décodage, avec rejeu des traces de `traces/exemples` dans les tests. Le langage du firmware passe du C++ au Rust.
- Interface entre le boîtier et l'application (`docs/api.md`, version 1, lecture seule) : état, dernières mesures et flux Server-Sent Events.
- Boîtier simulé sur PC (`python -m td5 serveur`), avec réouverture automatique de la session, sur simulateur ou sur câble.
- Firmware Rust du boîtier (`firmware/boitier`, ESP32-S3) : point d'accès Wi-Fi WPA2, serveur DHCP, application web et interface de `docs/api.md` servies par la carte, acquisition sur le calculateur simulé de td5-protocole. Compile ; pas encore essayé sur carte.
- td5-protocole : calculateur simulé `no_std`.
- Base matérielle : le boîtier reprend le matériel de Td5-Diagnostic-App (Simon Rafferty, MIT), forké et ajouté en sous-module ; son firmware Arduino sert de référence au firmware Rust.
- Table des mesures confirmée et complétée par Td5-Diagnostic-App : réserves levées (vitesse, écart de régime au ralenti, irrégularité des cylindres en tr/min, pédale à trois pistes et alimentation), écart d'un facteur 10 documenté sur le débit d'air, lectures EGR, wastegate et volet d'admission EGR ajoutées (`02 21 37`, `38`, `45`).
- Refonte de l'application : style tableau de bord sombre par défaut, quatre vues à onglets (tableau de bord, mesures, défauts, session), cadrans du régime et de la suralimentation, tuiles compactes, mode conduite plein écran avec quatre valeurs au choix et écran maintenu allumé, réglage du thème.
- Exploitation des enregistrements : commande `td5 csv` (trace vers tableau CSV, un cycle par ligne), rejeu d'une trace dans l'application (`td5 serveur --rejeu`), téléchargement CSV des mesures de la session (`/api/enregistrement.csv`).
- Données moteur étendues : vitesse, quatre températures, pression collecteur et atmosphérique, débit d'air, pédale, injection, écart de régime, équilibrage des injecteurs. Sept lectures ajoutées à la liste blanche, table unique `docs/donnees/mesures-td5.csv` partagée par la bibliothèque Rust et l'outil Python, interface `/api/definitions`, tuiles et tableau de toutes les mesures dans l'application.
- Lecture des défauts (`02 21 3B`), ajoutée à la liste blanche : table de 212 libellés français (`docs/donnees/defauts-td5.csv`), partagée par la bibliothèque Rust et l'outil Python, commande `td5 defauts`, interface `/api/defauts` et section Défauts de l'application. Pas d'effacement.
- Rejeu des traces contenant des erreurs : champ `code` des lignes `erreur` (`traces/FORMAT.md`), trace d'exemple avec incidents, rejeu échange par échange dans les tests Rust.
- Première application web (`app/`) : état de la session, régime, batterie, liquide de refroidissement avec courbes de la dernière minute, tableau des mesures, thèmes clair et sombre.
- Base de connaissances tirée des notices publiques de Blackbox (`docs/connaissances-nanocom.md`, `docs/donnees/fonctions-nanocom.csv`, `docs/donnees/reperes-td5.csv`) et préparation d'une session de capture unique (`docs/session-capture.md`).

### Modifié

- Règle d'écriture en trois niveaux de risque (`docs/securite.md`, S-01 à S-03) : l'effacement des défauts et les tests d'actionneurs ne demandent plus de calculateur de banc ; réglages, codage des injecteurs, antidémarrage et cartographie le demandent toujours. Aucune trame ajoutée à la liste blanche.
