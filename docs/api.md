# Interface entre le boîtier et l'application web

> **État : version 1, phase 1 et 2, lecture seule.** Cette interface est servie aujourd'hui par le boîtier simulé sur PC (`python -m td5 serveur`, voir [tools/python](../tools/python/README.md)). Le firmware ESP32 la servira à l'identique en phase 2. Toute évolution incrémente `version` et met à jour ce document.

Le boîtier sert l'application web (fichiers de [app/](../app/)) et l'interface ci-dessous, en HTTP, sur le même hôte. Toutes les réponses sont en JSON UTF-8, sauf le flux, qui utilise les *Server-Sent Events*. Les horodatages sont au format ISO 8601 à la milliseconde, avec fuseau, comme dans les traces.

L'interface est **en lecture seule** : aucune requête de l'application ne déclenche d'envoi vers le calculateur. Le boîtier reste seul maître du dialogue sur la K-line (voir [securite.md](securite.md)).

## `GET /api/etat`

État courant de la session.

```json
{
  "version": "1",
  "session": "ouverte",
  "erreur": null,
  "source": "COM5",
  "ecu": "NNN500250",
  "cycles": 1204,
  "erreurs": 3,
  "depuis": "2026-12-05T14:30:00.125+01:00"
}
```

| Champ | Type | Description |
| --- | --- | --- |
| `version` | texte | Version de l'interface, actuellement `"1"`. |
| `session` | texte | `fermee`, `ouverture` (ouverture en cours), `ouverte`, `erreur` (session perdue ; le boîtier retente l'ouverture). |
| `erreur` | texte ou `null` | Message de la dernière erreur quand `session` vaut `erreur`. |
| `source` | texte | Origine des données : port série, ou `simulateur (libre)` / `simulateur (emulateur)`. |
| `ecu` | texte ou `null` | Référence du calculateur si elle est connue. |
| `cycles` | entier | Cycles de lecture effectués depuis le démarrage. |
| `erreurs` | entier | Lectures en échec depuis le démarrage. |
| `depuis` | texte | Horodatage du dernier changement de `session`. |

## `GET /api/mesures`

Dernier cycle de mesures, ou `null` si aucun cycle n'a encore abouti.

```json
{
  "t": "2026-12-05T14:30:12.500+01:00",
  "cycle": 25,
  "erreurs": 3,
  "valeurs": {
    "regime":   { "nom": "Régime",   "valeur": 749,    "unite": "tr/min" },
    "batterie": { "nom": "Batterie", "valeur": 13.929, "unite": "V" },
    "liquide":  { "nom": "Liquide",  "valeur": 28.9,   "unite": "°C" }
  }
}
```

`cycle` et `erreurs` sont les compteurs de `GET /api/etat` à l'instant du cycle. Lors du rejeu d'une trace, `t` est l'heure du rejeu et un champ `t_trace` donne l'heure d'origine ; `source` vaut alors `rejeu : <fichier>`. `valeur` est arrondie à 3 décimales et vaut `null` quand la lecture a échoué pendant ce cycle. `valeurs` contient toutes les mesures de `GET /api/definitions` ; une mesure dont la requête est refusée par le calculateur vaut `null`. Les identifiants sont stables ; de nouvelles mesures s'ajouteront avec de nouveaux identifiants, sans changer les existants.

## `GET /api/definitions`

Description des mesures, pour construire l'affichage. Elle ne change pas pendant le fonctionnement du boîtier.

```json
{
  "version": "1",
  "mesures": [
    { "ident": "regime", "nom": "Régime", "unite": "tr/min", "decimales": 0, "a_verifier": null },
    { "ident": "vitesse", "nom": "Vitesse", "unite": "km/h", "decimales": 0, "a_verifier": "unité : km/h selon TD5Tester, mph selon un commentaire de TD5EcuEmulatorMM" }
  ]
}
```

Les mesures suivent l'ordre de [docs/donnees/mesures-td5.csv](donnees/mesures-td5.csv). `unite` est vide pour une valeur brute sans unité connue.

## `GET /api/defauts`

Dernière lecture des défauts, ou `null` si aucune lecture n'a encore eu lieu. Le boîtier lit les défauts à l'ouverture de la session puis toutes les 10 s.

```json
{
  "t": "2026-12-05T14:30:10.250+01:00",
  "disponible": true,
  "erreur": null,
  "defauts": [
    { "code": "02-4", "etat": "memorise", "libelle": "Tension batterie", "a_verifier": null }
  ]
}
```

| Champ | Description |
| --- | --- |
| `disponible` | `false` si le calculateur refuse la lecture (réponse négative) ; `erreur` en donne alors le motif et `defauts` est vide. |
| `defauts[].code` | Code `ii-b` (octet, bit), voir [protocole-td5.md](protocole-td5.md#défauts). |
| `defauts[].etat` | `memorise`, `present` ou `inconnu`. |
| `defauts[].libelle` | Libellé de [docs/donnees/defauts-td5.csv](donnees/defauts-td5.csv), ou `null` pour un bit non décrit. |
| `defauts[].a_verifier` | Réserve sur le libellé, ou `null`. |

L'interface ne permet pas d'effacer les défauts.

## `GET /api/enregistrement.csv`

Mesures de la session depuis le démarrage du boîtier, en CSV (`text/csv`, UTF-8 avec BOM) : une ligne par cycle, colonne `heure` puis une colonne par mesure de `GET /api/definitions`, séparateur `;` et virgule décimale. Une lecture en échec laisse sa case vide. Le boîtier simulé garde les 28 800 derniers cycles (4 h à 0,5 s par cycle) ; la capacité du boîtier ESP32 sera fixée en phase 2.

## `GET /api/flux`

Flux *Server-Sent Events* (`text/event-stream`). À la connexion, le boîtier envoie l'état courant, le dernier cycle de mesures et la dernière lecture des défauts connus, puis chaque nouvel événement :

```
event: etat
data: {"version": "1", "session": "ouverte", ...}

event: mesures
data: {"t": "...", "cycle": 26, "valeurs": {...}}
```

| Événement | Contenu | Quand |
| --- | --- | --- |
| `etat` | Même objet que `GET /api/etat` | À chaque changement de `session` ; entre deux, les compteurs suivent les événements `mesures` |
| `mesures` | Même objet que `GET /api/mesures` | À chaque cycle de lecture (toutes les 0,5 s par défaut) |
| `defauts` | Même objet que `GET /api/defauts` | À chaque lecture des défauts |

Paramètre facultatif `horloge=<millisecondes depuis le 1er janvier 1970>` : l'heure de l'appareil client. Le boîtier ESP32 n'a pas d'horloge réelle ; il s'en sert pour horodater les événements (en UTC, suffixe `Z`). Le boîtier simulé sur PC l'ignore.

Un commentaire `: ping` est envoyé après 15 s sans événement, pour garder la connexion ouverte. L'application considère les données comme figées si aucun événement `mesures` n'arrive pendant 3 s alors que la session est ouverte.
