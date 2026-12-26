# Premier essai sur le véhicule (Windows)

> **Jamais essayé sur véhicule, ni avec un vrai câble, ni sous Windows.** L'outil n'a tourné que contre son calculateur simulé. Il ne fait que des lectures ([liste blanche](securite.md)).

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

`ports` doit afficher une ligne `COMx  0403:6001 ... câble attendu`. Noter le `COMx`.

4. **Clé et simulateur** :

```
.venv\Scripts\python -m td5 installer-cle
.venv\Scripts\python -m td5 lire --simulateur emulateur --cle "$HOME\td5\generateur_cle.py" --duree 10
```

Attendu : « Générateur de clé écrit et vérifié », puis une session ouverte avec un régime de 749 tr/min.

Facultatif : Gestionnaire de périphériques, port COM du câble, Propriétés, Paramètres du port, Avancé, « Latency timer » à 1 ms.

## 2. Dans la voiture

Véhicule à l'arrêt, frein à main, point mort. **Contact mis, moteur arrêté.** Aucun autre outil sur la prise OBD. Brancher le câble sur la prise OBD et le PC, puis, dans `tools\python` (remplacer `COM5`) :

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

* Les fichiers `*.jsonl` créés dans `tools\python` (un par commande), et le `.csv` si fait (`python -m td5 csv <trace>.jsonl`) ;
* le texte affiché dans PowerShell, commande comprise, et la sortie de `ports` ;
* la référence sur l'étiquette du calculateur si elle est accessible, et l'état du véhicule (contact seul ou moteur tournant).

Les envoyer dans la conversation du projet, pas dans une issue publique : les traces contiennent le couple seed / clé de la séance (pas le VIN, que l'outil ne lit pas).
