# Application web

Application servie par le boîtier en Wi-Fi, affichée dans le navigateur d'un téléphone ou d'un PC, sans installation. Elle ne fait que lire : elle consomme l'interface décrite dans [docs/api.md](../docs/api.md) et n'envoie jamais rien au calculateur.

## Contenu actuel (phase 1 et 2)

Style tableau de bord, sombre par défaut ; thème clair ou réglage de l'appareil au choix. Quatre vues, par une barre d'onglets en bas sur téléphone et en haut sur PC :

* **Tableau de bord** : cadrans du régime et de la suralimentation (pression collecteur moins pression atmosphérique, calculée dans l'application), rappel du nombre de défauts, tuiles compactes (batterie, liquide de refroidissement, vitesse, air d'admission, carburant, débit injecté) avec la courbe de la dernière minute ; valeur et âge au survol ou au toucher. Les graduations des cadrans sont un choix d'affichage, pas des limites du moteur.
* **Mesures** : toutes les mesures avec renvoi vers les réserves des mesures à vérifier, les 20 derniers cycles, et le téléchargement CSV de la session.
* **Défauts** : défauts signalés avec leur état (mémorisé ou présent) et les réserves sur les libellés. Pas d'effacement.
* **Session** : état, source, calculateur, compteurs, export CSV ; réglages du thème et des valeurs du mode conduite, gardés dans le navigateur.

**Mode conduite** : plein écran, de préférence en paysage, quatre valeurs en très grand (régime, suralimentation, liquide, vitesse par défaut), état de la session et nombre de défauts ; l'écran est maintenu allumé quand le navigateur le permet. À n'utiliser que par un passager ou véhicule à l'arrêt (docs/securite.md).

Partout : état de la session avec icône et libellé, signalement d'un boîtier injoignable ou de données figées, bandeau « Données simulées » ou « Rejeu ».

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
