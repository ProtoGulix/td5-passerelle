# Session de capture avec un Nanocom prêté

Le projet n'a pas de Nanocom. Tout ce qui demande une capture est regroupé ici pour tenir en une seule séance, le jour où un appareil est prêté. Le reste du projet avance sans l'attendre, à partir des trames déjà publiées.

## Avant le jour J

- [ ] Vérifier que l'appareil prêté est déverrouillé pour le moteur Td5 **et** pour les systèmes Defender : les licences sont liées à l'appareil ([Blackbox](https://www.blackbox-solutions.com/site/support/article?id=155&collection=1)).
- [ ] Outil d'écoute écrit et essayé : réception seule, traces horodatées, repères saisis à la main. **Il n'existe pas encore.**
- [ ] Doubleur OBD, avec les pins 7 et 8 passantes. Récepteur sans émission possible et sans résistance de rappel ajoutée sur la ligne.
- [ ] Un second récepteur pour la pin 8 (alarme), dont le débit est inconnu : prévoir un oscilloscope ou un analyseur logique.
- [ ] Carte SD vide dans le Nanocom, pour enregistrer les valeurs décodées en CSV en même temps que nos octets.
- [ ] Alimentation stabilisée sur la batterie.
- [ ] Exception à la règle « aucun autre outil branché » validée dans [securite.md](securite.md), pour un récepteur qui ne peut pas émettre.

## Déroulé

Pour chaque écran : poser un repère, attendre 30 s sans rien toucher, puis ne changer qu'une chose à la fois. Noter les valeurs affichées si l'enregistrement SD n'est pas possible.

| Ordre | Calculateur | À capter | Pourquoi |
| --- | --- | --- | --- |
| 1 | Moteur | Lecture de la cartographie, enregistrée sur SD | Sauvegarde de l'état actuel : l'original n'a pas été gardé |
| 2 | Moteur | Lecture et enregistrement des réglages | Identifier les champs : injecteurs, pédale, options |
| 3 | Moteur | Mesures, contacteurs, défauts | Contrôler nos conversions, surtout EGR et wastegate |
| 4 | Moteur | État antidémarrage, historique de programmation | Compléter les lectures |
| 5 | ABS, si monté | Défauts, puis toutes les entrées | Libellés des défauts et tensions non décodées |
| 6 | Alarme | Déclenchements, entrées, réglages | Aucun protocole publié |
| 7 | Moteur | Effacement et actionneurs | Confirmer les trames publiées |
| 8 | ABS et alarme | Voyants, sirène, serrures | Trames d'actionneurs manquantes |

**L'appareil prêté n'est pas une référence partout.** Pour les codes d'injecteurs, noter aussi les lettres gravées si le cache-culbuteurs est déposé. Pour les défauts 1-x à 6-x, se fier aux valeurs mesurées plutôt qu'au libellé affiché.

## Facultatif, à décider sur place

Réécrire dans le calculateur des réglages identiques à ceux qui viennent d'être lus donnerait la trame d'écriture du codage des injecteurs. Attention : si l'appareil traduit mal les lettres, cette réécriture peut ne pas être identique. Comparer une relecture brute avant et après. C'est une vraie écriture sur le véhicule : seulement après les étapes 1 et 2, sauvegardes vérifiées.

## À ne pas faire pendant la séance

* Écriture de cartographie, apprentissage antidémarrage, retour aux valeurs d'usine de l'alarme.
* Vannes, pompe et purge ABS, sauf si une purge est réellement nécessaire.

## Après

Les traces brutes contiennent le VIN et peut-être des codes de l'alarme. Elles restent hors du dépôt public : seuls les faits de protocole y entrent.
