# Traces d'exemple

Traces au format [FORMAT.md](../FORMAT.md), rejouées par les tests de la bibliothèque [firmware/td5-protocole](../../firmware/td5-protocole/) (`cargo test`). Chaque trace ajoutée ici devient un test de non-régression.

| Fichier | Origine | Contenu |
| --- | --- | --- |
| `simulateur-emulateur.jsonl` | Outil Python, simulateur, profil `emulateur` | Ouverture de session puis 2 cycles de lecture (régime, batterie, températures). **Ce n'est pas un enregistrement de véhicule** : les réponses sont celles documentées dans [docs/protocole-td5.md](../../docs/protocole-td5.md), d'après TD5EcuEmulatorMM. |

| `simulateur-incidents.jsonl` | Outil Python, simulateur, profil `libre` avec incidents injectés | Lecture des défauts, somme fausse, réponse tronquée, écho faussé, trois silences, session perdue puis rouverte. **Ce n'est pas un enregistrement de véhicule.** |

Les deux traces sont produites par [tools/python/scripts/generer_traces_exemples.py](../../tools/python/scripts/generer_traces_exemples.py). Les traces enregistrées sur la voiture viendront s'ajouter ici en phase 1 ; leurs erreurs sont rejouées grâce au champ `code` des lignes `erreur` ([FORMAT.md](../FORMAT.md)).
