# Premier essai sur le véhicule (Windows)

> **Jamais essayé sur véhicule ni avec un vrai câble.** Sous Windows 10, seules les parties 1.3 et 1.4 ont été suivies, contre le calculateur simulé (26/12/2026). Il ne fait que des lectures ([liste blanche](securite.md)).

## 1. À la réception du câble, à la maison

1. **Broches 7 et 8**, câble débranché des deux côtés, multimètre en continuité sur la fiche OBD : **pas de continuité** entre 7 (K-line moteur) et 8 (ligne de l'alarme sur Defender). Si elles sont pontées, ne pas brancher.
2. **Pilote** : installer le pilote VCP depuis [ftdichip.com](https://ftdichip.com/drivers/vcp-drivers/) (« setup executable »), pas celui du CD fourni. Puis brancher le câble en USB.
3. **Python** 3.9 ou plus ([python.org](https://www.python.org/downloads/windows/), cocher « Add python.exe to PATH ») et **Git** ([git-scm.com](https://git-scm.com/download/win)).

Dans PowerShell :

```
git clone https://github.com/ProtoGulix/td5-passerelle.git
cd td5-passerelle
git submodule update --init references/td5keygen
cd tools\python
python -m venv .venv
.venv\Scripts\python -m pip install -e .
.venv\Scripts\python -m td5 ports
```

Si le dépôt est déjà cloné, remplacer les deux premières lignes par `cd` vers le dossier `td5-passerelle`, puis `git pull`. La ligne `git submodule update` reste nécessaire.

`ports` doit afficher une ligne `COMx  0403:6001 ... câble attendu`. Noter le `COMx`. D'autres lignes peuvent apparaître : ce sont d'autres périphériques du PC, par exemple `8087:…` (Intel). Câble débranché, aucune ligne `0403:6001` n'apparaît.

4. **Clé et simulateur** :

```
.venv\Scripts\python -m td5 installer-cle
$cle = "$HOME\td5\generateur_cle.py"
.venv\Scripts\python -m td5 lire --simulateur emulateur --cle $cle --duree 10
```

Attendu : « Générateur de clé écrit et vérifié », puis une session ouverte avec un régime de 749 tr/min.

Pour répéter à la maison les commandes de la voiture, sans câble :

```
.venv\Scripts\python -m td5 defauts --simulateur --ecu NNN
.venv\Scripts\python -m td5 serveur --simulateur emulateur --cle $cle
```

Attendu : deux défauts inventés, `02-4` et `20-1`, puis l'application sur http://localhost:8000/ (Ctrl+C pour arrêter). Pour `defauts`, prendre `--simulateur` seul : avec `--simulateur emulateur`, la réponse « réponse négative au service 21, code 11 » est normale, car l'émulateur de référence ne connaît pas cette lecture.

Facultatif : Gestionnaire de périphériques, port COM du câble, Propriétés, Paramètres du port, Avancé, « Latency timer » à 1 ms.

## 2. Dans la voiture

Véhicule à l'arrêt, frein à main, point mort. **Contact mis, moteur arrêté.** Aucun autre outil sur la prise OBD. Brancher le câble sur la prise OBD et le PC, puis, dans `tools\python` (remplacer `COM5`). Dans une nouvelle fenêtre PowerShell, faire d'abord `cd` vers `td5-passerelle\tools\python` :

```
$cle = "$HOME\td5\generateur_cle.py"
.venv\Scripts\python -m td5 defauts --port COM5 --cle $cle --ecu NNN
.venv\Scripts\python -m td5 lire --port COM5 --cle $cle --ecu NNN --duree 120
```

Si la référence de l'étiquette du calculateur est connue (par exemple `NNN000120`), la donner à la place de `NNN`.

Quand ces deux commandes marchent, pour voir toutes les valeurs :

```
.venv\Scripts\python -m td5 serveur --port COM5 --cle $cle --ecu NNN
```

puis ouvrir http://localhost:8000/ sur le PC. Arrêt par Ctrl+C. On peut ensuite démarrer le moteur, véhicule toujours à l'arrêt et dehors, et relancer.

Une fois ces commandes passées sans erreur, sauvegarder la carto en place, contact mis et moteur arrêté ([détails](../tools/python/README.md#sauvegarder-la-carto), 10 à 15 minutes estimées) :

```
.venv\Scripts\python -m td5 sauvegarder-carto --port COM5 --cle $cle --ecu NNN
```

Le fichier `.bin` contient le VIN : le garder chez soi, et n'envoyer que le texte affiché et la trace.

**Défauts sur NNN** : les libellés 1-x à 6-x et 24-7 sont marqués « à vérifier » ([pourquoi](diagnostic-discotd5.md)). Ne pas changer une pièce sur leur seule foi. L'effacement n'existe pas dans l'outil.

## 3. Erreurs probables

| Message ou symptôme | À vérifier |
| --- | --- |
| `ports` ne montre aucun port, ou pas `0403:6001` | Pilote FTDI, autre prise USB. `1A86:…` : puce CH340, ce n'est pas le câble prévu. Un autre identifiant `0403:…` ou `0000` : m'envoyer la ligne |
| `ouverture de COMx impossible` | Mauvais numéro, ou port pris par un autre logiciel |
| `écho incorrect` | Câble non enfoncé dans la prise OBD (il est alimenté par la voiture), fusible de la prise, mauvais port |
| `pas de réponse à StartCommunication` | Contact mis ? Broche 7 ? Couper le contact 10 s, remettre, relancer |
| `réponse négative au service 81, code 10` | Session précédente encore ouverte : couper le contact 10 s, remettre, relancer |
| `réponse négative au service 27, code 35` | Clé refusée : **ne pas relancer en boucle**, m'envoyer la trace |
| `réponse négative au service 21` sur les défauts | Le calculateur refuse cette lecture : m'envoyer la trace |
| `somme de contrôle fausse` de temps en temps | Sans gravité si la session continue (connu sur la vitesse) |
| `python` introuvable | Réinstaller Python avec « Add to PATH », ou essayer `py` à la place de `python` |

## 4. Quoi m'envoyer, en cas d'échec comme de réussite

* Les fichiers `*.jsonl` créés dans `tools\python` (un par commande), et le `.csv` si fait (`.venv\Scripts\python -m td5 csv <trace>.jsonl`). Git ignore ces fichiers dans `tools\python` : les y laisser plutôt que de les ranger ailleurs dans le dépôt ;
* le texte affiché dans PowerShell, commande comprise, et la sortie de `ports` ;
* la référence sur l'étiquette du calculateur si elle est accessible, et l'état du véhicule (contact seul ou moteur tournant).

Les envoyer dans la conversation du projet, pas dans une issue publique : les traces contiennent le couple seed / clé de la séance (pas le VIN, que l'outil ne lit pas).
