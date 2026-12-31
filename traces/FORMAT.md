# Format des traces K-line

Une trace est un enregistrement des échanges entre un outil et le calculateur. Les traces servent à établir la spécification du protocole et à tester les outils et le firmware sans véhicule.

## Fichier

* Format **JSON Lines** : un objet JSON par ligne, encodage UTF-8, extension `.jsonl`.
* Nom conseillé : `AAAA-MM-JJ_hhmmss_<ecu>_<description>.jsonl`, par exemple `2026-12-05_143000_NNN_ralenti.jsonl`.

## Première ligne : `meta`

La première ligne du fichier décrit l'enregistrement.

| Champ | Type | Description |
| --- | --- | --- |
| `meta` | booléen | Toujours `true` : identifie la ligne d'en-tête. |
| `format` | texte | Version du format, actuellement `"1"`. |
| `outil` | texte | Nom de l'outil d'enregistrement. |
| `version_outil` | texte | Version de l'outil. |
| `port` | texte | Port série utilisé, par exemple `"COM5"`. |
| `puce_usb` | texte | Puce de l'interface et identifiant USB, par exemple `"FT232RL 0403:6001"`. |
| `ecu` | texte ou `null` | Référence du calculateur si elle est connue, par exemple `"NNN500250"`. |

## Lignes suivantes : échanges

| Champ | Type | Description |
| --- | --- | --- |
| `t` | texte | Horodatage ISO 8601 à la milliseconde, avec fuseau, par exemple `"2026-12-05T14:30:00.125+01:00"`. |
| `sens` | texte | `tx` (envoyé au calculateur), `rx` (reçu), `info` (événement de l'outil), `erreur`. |
| `hex` | texte | Octets en hexadécimal majuscule, séparés par des espaces, somme de contrôle comprise. Vide pour `info`. Pour `erreur`, les octets reçus (voir ci-dessous), éventuellement vide. |
| `etiquette` | texte | Libellé lisible : nom de la requête, ou message de l'événement. |
| `code` | texte, facultatif | Lignes `erreur` seulement : nature de l'erreur, pour le rejeu (voir ci-dessous). |

### Lignes `erreur`

Une ligne `erreur` qui suit une ligne `tx` dit ce qui a été reçu à la place d'une réponse valide. Son champ `code` permet de rejouer la trace exactement :

| `code` | Signification | Contenu de `hex` |
| --- | --- | --- |
| `echo_incorrect` | L'écho relu diffère de la requête | Octets reçus à la place de l'écho |
| `pas_de_reponse` | Aucun octet après l'écho | Vide |
| `reponse_invalide` | Premier octet de réponse inexploitable | Cet octet |
| `reponse_incomplete` | Réponse plus courte que sa longueur annoncée | Octets reçus |
| `somme_fausse` | Somme de contrôle fausse | Réponse reçue |
| `service_inattendu` | Service de la réponse sans rapport avec la requête | Réponse reçue |
| `session_interrompue` | Session abandonnée après des erreurs répétées ; ne suit pas une requête | Vide |

Une réponse négative (`7F <service> <code>`) est une réponse valide : elle est enregistrée en `rx`. Les traces sans champ `code` restent conformes, mais ne peuvent pas être rejouées si elles contiennent des erreurs.

## Exemple

Les valeurs ci-dessous illustrent le format et ne proviennent pas d'un véhicule.

```
{"meta": true, "format": "1", "outil": "td5-trace", "version_outil": "0.1.0", "port": "COM5", "puce_usb": "FT232RL 0403:6001", "ecu": null}
{"t": "2026-12-05T14:30:00.000+01:00", "sens": "info", "hex": "", "etiquette": "initialisation rapide"}
{"t": "2026-12-05T14:30:00.060+01:00", "sens": "tx", "hex": "81 13 F7 81 0C", "etiquette": "StartCommunication"}
{"t": "2026-12-05T14:30:00.120+01:00", "sens": "erreur", "hex": "", "etiquette": "pas de réponse à StartCommunication", "code": "pas_de_reponse"}
```

## Règles

* L'écho de la requête relu sur la K-line n'est pas enregistré comme `rx`. S'il diffère de la requête envoyée, l'outil écrit une ligne `erreur`.
* Dans un rapport de problème de l'application Android, les octets des seeds et des clés sont remplacés par `xx` : un tel extrait ne peut pas être rejoué tel quel.
* Une trace ne contient aucune donnée personnelle. Le VIN éventuellement lu est masqué, sauf les 3 premiers caractères.
