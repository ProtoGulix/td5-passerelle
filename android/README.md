# Application Android

Application de test du cœur Td5 sur téléphone, **en lecture seule sauf l'effacement des défauts** : détection du câble KKL, test de compatibilité, lecture des défauts et des valeurs. Elle s'appuie sur [td5-protocole](../firmware/td5-protocole/) (Rust), et pilote le câble par les API USB hôte d'Android, sans root.

Rien n'a encore été essayé sur téléphone avec le câble ni sur le véhicule.

## Matériel

* Téléphone Android 10 ou plus, avec USB hôte (OTG).
* Câble KKL 409.1 à puce **FTDI FT232R** (`0403:6001`) et adaptateur OTG.

## Compiler

| Outil | Version |
| --- | --- |
| JDK | 17 ou plus |
| SDK Android | plateforme 35, build-tools 35.0.0 |
| NDK | 28.2.13676358 |
| Rust | stable 1.85 ou plus, cibles `aarch64-linux-android` et `armv7-linux-androideabi` |

```
sdkmanager "platforms;android-35" "build-tools;35.0.0" "ndk;28.2.13676358"
rustup target add aarch64-linux-android armv7-linux-androideabi
export ANDROID_HOME=/chemin/du/sdk
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle compile lui-même le cœur Rust avec le clang du NDK. Les tests du cœur tournent sur PC : `cargo test` dans `android/coeur` ; ceux du masquage du rapport avec `./gradlew testDebugUnitTest`.

## Table des clés

L'algorithme de clé n'est ni dans le dépôt ni dans l'APK ([LICENCES-TIERS.md](../LICENCES-TIERS.md)). L'application importe une table (seed → clé, 128 Kio) calculée sur votre PC avec votre générateur local (`python -m td5 installer-cle`) :

```
python android/table_cle.py
adb push $HOME/td5/td5_cle.bin /sdcard/Download/
```

Puis, dans l'application : « Importer la table des clés ».

## Essai

Cinq écrans, par la barre du bas : **Câble** (validation étape par étape), **Valeurs**, **Trajet** (enregistrement et repères, journal), **Défauts** et **Trajets** (partage, renommage, suppression, purge).

1. Sans câble : activer « Mode simulé » dans les paramètres, puis « Démarrer l'enregistrement » dans **Valeurs** : vérifie l'application et le cœur. Les mesures rejouent en boucle un vrai trajet de 13 min, à partir d'un peu avant le premier départ (le débitmètre figé et l'air extérieur à -50 °C viennent du véhicule relevé).
2. Désactiver le mode simulé, brancher le câble sur le téléphone et sur la prise OBD, contact mis.
3. Dans **Câble** : « Autoriser le câble », puis « Tester le câble ».
4. Dans **Défauts** : « Lire les défauts », à comparer avec `python -m td5 defauts` sur PC.

N'ayez aucun autre outil de diagnostic branché. Chaque essai et chaque enregistrement écrit une trace dans `Téléchargements/Td5/`, au [format du projet](../traces/FORMAT.md).

Le **journal** (Paramètres) dit qui a fait quoi (vous, l'application, le calculateur) et si cela a marché ; un échec s'ouvre sur ses trames et son fichier d'échanges.

Cinq onglets (Câble, Valeurs, Trajet, Défauts, Trajets), parcourus aussi d'un balayage gauche ou droite ; l'engrenage du bandeau ouvre les paramètres (seuils d'alarme, table des clés, écran allumé, mode simulé, références).

## Mode route

Icône route du bandeau, à côté de l'engrenage, sur les cinq onglets : trois ou quatre valeurs sur tout l'écran, choisies par l'engrenage (avec l'orientation et la correction de distance). L'écran reste allumé tant qu'il est affiché. Toucher une case, ici ou dans **Valeurs** et **Trajet**, ouvre la valeur en plein écran avec sa courbe.

La consommation est une **estimation** : débit injecté commandé (`02 21 1D`, mg par coup) × régime × 2,5 injections par tour, à 0,835 kg/L. La distance est intégrée d'après la vitesse du calculateur. Aucune des deux n'a été comparée à un plein. À l'arrêt, la conso instantanée s'affiche en L/h.

## Calculateur

Page **Défauts**, « Effacer… » (après confirmation) : relit les défauts, vérifie que le moteur est arrêté, garde la liste dans le journal et la trace, envoie l'effacement, relit et montre ce qui reste. Essayé en mode simulé et sur PC seulement, **jamais sur un calculateur**.

Après un test du câble, toucher la carte « Carto en place » ouvre l'écran **Calculateur**, en lecture seule : import d'un `.map` Nanocom et comparaison de la partie carburant, ou sauvegarde de toute la mémoire lisible. La copie contient le VIN et le codage antidémarrage : elle reste dans le stockage privé de l'application (hors sauvegarde Android) jusqu'à « Exporter la copie ». Durées non mesurées sur véhicule.

## Enregistrer un trajet

1. Charger le téléphone avant : l'OTG occupe la prise. Dans les réglages Android de l'application, mettre la batterie sur « Non restreint ».
2. Brancher le cordon, choisir d'ouvrir Td5 Passerelle « toujours » pour ce câble.
3. À l'arrêt, contact mis : « Tester le câble ».
4. Dans **Trajet**, « Démarrer l'enregistrement », attendre que les valeurs défilent, puis ne plus toucher le téléphone.
5. À l'arrivée : « Terminer ».

L'enregistrement continue écran éteint, lit toutes les requêtes de la liste blanche et reprend après une perte de session ou de cordon. La trace est écrite au fil de l'eau dans `Téléchargements/Td5/`. Elle contient les seeds et clés échangés : ne pas la publier telle quelle.

## Signaler un problème

Depuis l'écran **Câble** ou les paramètres. L'utilisateur décrit ce qui s'est passé, indique son calculateur (NNN ou MSB, référence, année, modèle), relit le rapport en entier puis choisit comment l'envoyer. Rien ne part tout seul.

Le rapport est un seul fichier texte, écrit dans `Téléchargements/Td5/` : version de l'application, téléphone, périphériques USB, table des clés présente ou non, étapes du dernier test, journal de l'application (gardé d'un lancement à l'autre, échecs avant le dialogue compris), dernier plantage et fichiers d'échanges choisis. Les seeds, les clés (somme de contrôle comprise) et les VIN y sont remplacés ; au-delà de 2000 lignes, seuls le début et la fin d'une trace sont joints. Le texte libre n'est filtré que pour les VIN.

Après un plantage, l'erreur est gardée et l'application propose au lancement suivant de préparer un rapport. Un plantage du code natif hors panique Rust n'est pas intercepté.

## Limites

* Une trace ne contient ni VIN ni mémoire : l'application n'envoie que la liste blanche de lecture.
* La réserve « capteur de température ambiante » des codes NNN 4-3, 6-3 et 24-7 de l'outil Python n'est pas reprise.
