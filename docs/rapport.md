# Rapport de problème de l'application Android : format 1

Un fichier texte (Markdown), écrit par « Signaler un problème ». **Le format est figé** : mêmes rubriques, dans le même ordre, avec les mêmes bornes, quelle que soit la version de l'application. Une rubrique sans contenu contient `-`.

Le numéro de format est indépendant de la version de l'application. Il n'augmente que si la forme change. Ce que le cœur sait lire peut s'enrichir : de nouvelles lignes apparaissent alors dans les rubriques, sans changer le format.

Code : `Gabarit.kt` (forme), `Releve.kt` (valeurs et trames). `GabaritTest.formatFige` compare le rapport au caractère près.

## Rubriques

| Rubrique | Contenu | Borne |
| --- | --- | --- |
| En-tête | Titre, numéro de format, phrase de l'utilisateur (`>`) | |
| `## 1. Contexte` | `Application`, `Téléphone`, `Mode`, `Date`, `Calculateur`, `Référence`, `Année`, `Modèle`, `Carto`, `USB`, `Table des clés`, une ligne par champ | |
| `## 2. Actions` | `jj/MM hh:mm:ss  qui  signe texte`, répétitions regroupées `(×n)` ; détail sous les échecs | 200 dernières |
| `### Essais d'organes et d'injecteurs` | Chaque essai et la réponse donnée | tout le journal |
| `### Dernier plantage` | De la version en cours seulement | 1 |
| `## 3. Valeurs du cœur` | `nom : date = valeur \| date = valeur`, par ordre de nom, la plus récente à droite | 5 derniers changements par valeur |
| `### Série de tests` | Service 21 brut par étape (étapes en `####`) | dernière série |
| `## 4. Trames` | `jj/MM hh:mm:ss.SSS  sens  octets  étiquette [code]`, sens et codes de [traces/FORMAT.md](../traces/FORMAT.md) | 300 dernières |

* **qui** : `Vous` (utilisateur), `App` (système), `Calculateur`. **signe** : `✓` fait, `✗` échec, `·` information.
* Les actions, valeurs et trames sont gardées d'un lancement à l'autre.
* Une valeur identique à la précédente n'est pas répétée : la date est celle du changement.
* Seeds et clés sont masqués en `xx`, un VIN est réduit à ses 3 premiers caractères. Les lectures mémoire (carto) ne sont pas relevées.
* Les traces `.jsonl` complètes ne sont pas dans le rapport ; elles se partagent depuis l'écran des traces.
