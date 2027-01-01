# Outils Python (phase 1)

Outils de prototypage sur PC : dialogue **en lecture seule** avec le calculateur Td5 par un câble USB K-line FTDI, et enregistrement de traces au format décrit dans [traces/FORMAT.md](../../traces/FORMAT.md). Ils servent à explorer et à spécifier le protocole ; la logique définitive vit dans la bibliothèque Rust [firmware/td5-protocole](../../firmware/td5-protocole/).

**Premier essai sur véhicule : suivre [docs/premier-essai-windows.md](../../docs/premier-essai-windows.md).**

> **Sécurité.** L'outil n'envoie que les trames de la liste blanche de [docs/securite.md](../../docs/securite.md). Toute autre trame est refusée par le code avant envoi (`td5/liste_blanche.py`). Aucun autre outil de diagnostic ne doit être branché en même temps.

## Installation

Depuis ce dossier, dans PowerShell :

```
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -e ".[test]"
```

## Calculateur émulé à partir d'une sauvegarde

Les réponses du service 21 sortent du vrai programme d'une sauvegarde `.bin` (ou d'une carto `.map` au format Nanocom), exécuté sur PC. La table et les bits de `21 20` sont retrouvés dans le fichier ; un programme de structure inconnue est refusé.

```
pip install -e ".[emulation]"
python -m td5.emulation sauvegarde.bin 20 3D --etat rapport.txt --carto 58E=0
python -m td5.emulation autre.map --bits
```

La mémoire vive est supposée : zéro, sauf ce que donnent `--etat` (journal ou rapport avec de vraies réponses) et `--ram F72=D6`. Les capteurs, les sorties et les défauts électriques ne sont pas simulés. La sauvegarde contient le VIN : ne jamais la mettre dans le dépôt.

## Commandes

L'ouverture de session de `lire` et `defauts` est tentée trois fois, à 6 s d'intervalle ; une clé refusée n'est jamais retentée. Sur un NNN (ou sans `--ecu`), les libellés de défauts 1-x à 6-x et 24-7 sont signalés comme peu fiables.

### Vérifier le câble

```
python -m td5 ports
```

Liste les ports série avec leur identifiant USB. Le câble attendu apparaît en `0403:6001` (FTDI FT232R). Un câble CH340 (`1A86:7523`) est signalé comme à éviter.

### Lire les données moteur

```
python -m td5 lire --port COM5 --cle C:\chemin\hors\depot\generateur_cle.py --ecu NNN500250
```

L'outil ouvre la session (initialisation rapide, StartCommunication, StartDiagnosticSession, accès sécurisé), puis lit en boucle toutes les mesures de [docs/donnees/mesures-td5.csv](../../docs/donnees/mesures-td5.csv), et les défauts toutes les 10 s. Il affiche le régime, la batterie, le liquide de refroidissement, la pression collecteur et la vitesse, enregistre tout dans une trace horodatée et s'arrête par Ctrl+C.

| Option | Rôle |
| --- | --- |
| `--port` | Port série du câble, par exemple `COM5` |
| `--simulateur [libre\|emulateur]` | Calculateur simulé à la place du port (voir ci-dessous) |
| `--cle` | Générateur de clé, obligatoire sur un vrai calculateur (voir ci-dessous) |
| `--ecu` | Référence du calculateur, reportée dans la trace |
| `--sortie` | Fichier de trace ; par défaut `AAAA-MM-JJ_hhmmss_<ecu>_lecture.jsonl` dans le dossier courant |
| `--duree` | Durée en secondes ; par défaut jusqu'à Ctrl+C |
| `--intervalle` | Secondes entre deux cycles de lecture (défaut 0,5) |
| `--max-erreurs` | Erreurs consécutives avant arrêt (défaut 5) |

À la fin, l'outil affiche le nombre de cycles, d'erreurs et la durée : c'est la mesure du critère de sortie de la phase 1, une session stable de 30 minutes (`--duree 1800`).

### Essayer sans câble ni véhicule

```
python -m td5 lire --simulateur
python -m td5 lire --simulateur emulateur --cle C:\chemin\hors\depot\generateur_cle.py
```

| Profil | Réponses | Clé | Session |
| --- | --- | --- | --- |
| `libre` (par défaut) | Valeurs inventées qui varient dans le temps | Toute clé acceptée | Sans expiration |
| `emulateur` | Réponses relevées sur un calculateur de banc, d'après TD5EcuEmulatorMM ([docs/protocole-td5.md](../../docs/protocole-td5.md)) | Seed `45DA`, seule la clé `F88B` est acceptée | Perdue après 5 s sans requête |

Le profil `emulateur` reproduit le comportement de l'émulateur de BennehBoy sans reprendre son code : seuls les faits de protocole sont utilisés.

### Vérifier un générateur de clé

```
python -m td5 cle --cle C:\chemin\hors\depot\generateur_cle.py
```

Compare la clé produite pour le seed `45DA` à la clé attendue `F88B`.

### Lire les défauts

```
python -m td5 defauts --port COM5 --cle C:\chemin\hors\depot\generateur_cle.py
```

Ouvre la session, lit les défauts une fois (`02 21 3B`) et les affiche avec leur état et leur libellé (table [docs/donnees/defauts-td5.csv](../../docs/donnees/defauts-td5.csv)). L'effacement n'est pas disponible. Avec `--simulateur`, le profil `libre` signale deux défauts inventés ; le profil `emulateur` refuse la lecture, comme l'émulateur de référence.

### Sauvegarder la carto

```
python -m td5 sauvegarder-carto --port COM5 --cle C:\chemin\hors\depot\generateur_cle.py --ecu NNN000120
python -m td5 comparer-carto C:\chemin\sauvegarde.bin C:\chemin\carto1.map C:\chemin\carto2.map
```

Lecture seule : rien n'est écrit ni effacé dans le calculateur. Elle couvre `0x110000` à `0x13FFEF` (196 592 octets) ; le code de base, les codes injecteurs, les défauts et l'EEPROM de l'antidémarrage ne sont pas lus. **Jamais essayée sur un vrai calculateur.**

Chaque bloc de 64 octets est lu jusqu'à obtenir deux réponses identiques (`--une-lecture` pour s'en passer). Compter 10 à 15 minutes, estimation non mesurée : contact mis, moteur arrêté, batterie chargée, PC sans mise en veille. Une liaison perdue fait rouvrir la session et reprendre au même bloc ; en cas d'abandon, aucun fichier de carto n'est écrit.

Le fichier va par défaut dans `td5\sauvegardes` de votre profil. Il contient le VIN et le codage antidémarrage : **ne le publiez pas**. La trace enregistrée à côté ne contient pas les octets lus.

À la fin, l'outil affiche le nom de la partie carburant et contrôle sa somme. Une somme fausse signale une mauvaise lecture, ou une carto modifiée sans recalcul. `comparer-carto` donne les octets qui diffèrent de chaque `.map`, hors mots de vérification et de correction.

Essai sans véhicule : `python -m td5 sauvegarder-carto --simulateur` (mémoire inventée, profil `libre`).

### Boîtier simulé : l'application web sur PC

```
python -m td5 serveur --simulateur
python -m td5 serveur --port COM5 --cle C:\chemin\hors\depot\generateur_cle.py --ecu NNN500250
```

Le PC joue le rôle du boîtier : il ouvre la session, lit en continu, enregistre la trace, et sert l'[application web](../../app/) avec l'interface de [docs/api.md](../../docs/api.md). Ouvrez ensuite http://localhost:8000/ dans un navigateur. Si la session est perdue, il la rouvre après 2 s.

| Option | Rôle |
| --- | --- |
| `--port`, `--simulateur`, `--cle`, `--ecu`, `--sortie`, `--intervalle`, `--max-erreurs` | Comme pour `lire` |
| `--rejeu`, `--vitesse`, `--boucle` | Rejeu d'une trace à la place d'une source en direct (voir ci-dessous) |
| `--hote` | Adresse d'écoute ; `0.0.0.0` pour ouvrir l'application à un téléphone sur le même réseau Wi-Fi (défaut `127.0.0.1`, ce PC seulement). L'interface n'a pas de mot de passe : ne l'ouvrez que sur un réseau de confiance. |
| `--port-http` | Port HTTP (défaut 8000) |
| `--app` | Dossier de l'application (défaut : `app/` du dépôt) |

### Convertir une trace en CSV

```
python -m td5 csv 2026-12-05_143000_NNN500250_lecture.jsonl
```

Écrit un tableau à côté de la trace (même nom, extension `.csv`) : une ligne par cycle de lecture, une colonne par mesure avec son unité. Séparateur `;` et virgule décimale, pour un tableur réglé en français ; `--point` pour le point décimal, `--sortie` pour choisir le fichier. Une lecture en échec laisse sa case vide.

### Rejouer une trace dans l'application

```
python -m td5 serveur --rejeu 2026-12-05_143000_NNN500250_lecture.jsonl
```

Sert l'application comme le boîtier, mais avec les mesures, les défauts et les changements de session d'une trace enregistrée, au rythme d'origine. `--vitesse 4` rejoue 4 fois plus vite, `--boucle` recommence à la fin. Un bandeau signale le rejeu dans l'application.

### Contrôler une trace

```
python -m td5 verifier trace1.jsonl trace2.jsonl
```

## Générateur de clé

L'accès sécurisé exige de calculer une clé à partir du seed envoyé par le calculateur. **L'algorithme ne fait pas partie de ce dépôt** (voir [LICENCES-TIERS.md](../../LICENCES-TIERS.md), section td5keygen). Il se fournit dans un fichier Python **gardé hors du dépôt**, qui définit :

```python
def generer_cle(seed: int) -> int:
    ...  # seed sur 16 bits, renvoie la clé sur 16 bits
```

Le profil `libre` du simulateur accepte n'importe quelle clé ; le profil `emulateur` n'accepte que la bonne. `python -m td5 cle` vérifie un générateur avant de l'utiliser.

Le plus simple est de le produire sur son poste à partir de [td5keygen](https://github.com/pajacobson/td5keygen) (BSD-2-Clause), présent en sous-module :

```
git submodule update --init references/td5keygen
python -m td5 installer-cle
```

La commande lit `keytool.py`, écrit `generateur_cle.py` dans le dossier `td5` de votre profil (`--sortie` pour choisir), avec la notice de licence, et le vérifie sur le couple connu. Le dépôt ne contient toujours pas l'algorithme.

## Tests

```
python -m pytest
```

Les tests utilisent le calculateur simulé et ne demandent ni câble ni véhicule.

## Organisation

| Module | Rôle |
| --- | --- |
| `td5/trames.py` | Somme de contrôle, longueur des trames, conversion hexadécimale |
| `td5/liste_blanche.py` | Requêtes autorisées en phase 1 |
| `td5/kline.py` | Initialisation rapide (état « break » du port FTDI), échange avec écho, contrôles |
| `td5/session.py` | Ouverture de session et lectures |
| `td5/donnees.py` | Mesures et conversions, lues dans [docs/donnees/mesures-td5.csv](../../docs/donnees/mesures-td5.csv) |
| `td5/cle.py` | Chargement du générateur de clé externe |
| `td5/installer_cle.py` | Production du générateur à partir du sous-module td5keygen |
| `td5/trace.py` | Écriture et contrôle des traces |
| `td5/simulateur.py` | Calculateur simulé pour les essais et les tests |
| `td5/acquisition.py` | Boucle d'acquisition commune à `lire` et `serveur` |
| `td5/serveur.py` | Boîtier simulé : application web et interface de docs/api.md |
| `td5/defauts.py` | Décodage de la carte des défauts et libellés |
| `td5/carto.py` | Sauvegarde de la carto, somme carburant, comparaison avec un `.map` |
| `td5/lecture_trace.py` | Relecture d'une trace : cycles, défauts, export CSV |
| `td5/rejeu.py` | Rejeu d'une trace dans l'application |
| `scripts/generer_traces_exemples.py` | Régénère les traces de `traces/exemples` |
