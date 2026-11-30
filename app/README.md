# Application web

Application servie par le boîtier en Wi-Fi, affichée dans le navigateur d'un téléphone ou d'un PC, sans installation. Elle ne fait que lire : elle consomme l'interface décrite dans [docs/api.md](../docs/api.md) et n'envoie jamais rien au calculateur.

## Contenu actuel (phase 1 et 2)

* État de la session, avec icône et libellé, et signalement d'un boîtier injoignable ou de données figées.
* Régime en grand chiffre ; batterie, liquide de refroidissement, pression collecteur et vitesse en tuiles, chacun avec la courbe de la dernière minute ; valeur et âge au survol ou au toucher.
* Tableau de toutes les mesures, avec renvoi vers les réserves des mesures à vérifier.
* Défauts signalés par le calculateur, avec leur état (mémorisé ou présent) et les réserves sur les libellés. Pas d'effacement.
* Tableau des 20 dernières mesures, et téléchargement de toutes les mesures de la session en CSV.
* Bandeau « Données simulées » quand la source est le simulateur, ou « Rejeu » quand elle est une trace enregistrée.
* Thème clair ou sombre selon le réglage de l'appareil.

## Contraintes

* HTML, CSS et JavaScript sans dépendance ni étape de construction : les fichiers doivent tenir dans la mémoire flash de l'ESP32.
* Chemins relatifs (`api/flux`), pour fonctionner à l'identique derrière le boîtier et derrière le boîtier simulé.

## Essayer sur PC

```
cd tools/python
python -m td5 serveur --simulateur
```

puis ouvrir http://localhost:8000/. Voir [tools/python](../tools/python/README.md).

La phase 4 ajoutera l'effacement des défauts (après validation sur banc), l'enregistrement sur le boîtier, le carnet d'entretien et les réglages.
