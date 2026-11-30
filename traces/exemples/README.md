# Traces d'exemple

Traces au format [FORMAT.md](../FORMAT.md), rejouées par les tests de la bibliothèque [firmware/td5-protocole](../../firmware/td5-protocole/) (`cargo test`). Chaque trace ajoutée ici devient un test de non-régression.

| Fichier | Origine | Contenu |
| --- | --- | --- |
| `simulateur-emulateur.jsonl` | Outil Python, simulateur, profil `emulateur` | Ouverture de session puis 2 cycles de lecture (régime, batterie, températures). **Ce n'est pas un enregistrement de véhicule** : les réponses sont celles documentées dans [docs/protocole-td5.md](../../docs/protocole-td5.md), d'après TD5EcuEmulatorMM. |

Les traces enregistrées sur la voiture viendront s'ajouter ici en phase 1. Les traces contenant des erreurs ne sont pas encore prises en charge par le rejeu.
