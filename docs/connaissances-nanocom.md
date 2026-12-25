# Base de connaissances : ce que fait un Nanocom sur un Defender Td5

> **État : relevé documentaire du 25/12/2026.** Rien ici n'a été vérifié sur la voiture. Les faits viennent des notices publiques de Blackbox Solutions, lues par extraction automatique du texte et reformulées ; leurs textes ne sont pas recopiés. Un chiffre qui sert à une décision de sécurité est à relire dans la notice.

Cette base décrit le comportement visible de l'outil : fonctions, conditions, ordre des étapes, valeurs attendues. Elle ne vient ni du firmware ni des logiciels de Blackbox, que le projet n'extrait pas et ne décompile pas. Les notices ne donnent aucune trame : celles de la table des fonctions viennent d'autres projets.

| Fichier | Contenu |
| --- | --- |
| [donnees/fonctions-nanocom.csv](donnees/fonctions-nanocom.csv) | Chaque fonction : conditions, particularités, trame publiée si elle existe, [niveau d'écriture](securite.md#niveaux-décriture) |
| [donnees/reperes-td5.csv](donnees/reperes-td5.csv) | Valeurs normales, valeur de repli et effet d'un capteur en défaut |
| [session-capture.md](session-capture.md) | Ce qu'il faut capter le jour où un appareil est prêté |

Une trame présente dans la table n'est **pas** autorisée pour autant : seule la liste blanche de [securite.md](securite.md) fait foi.

## Sources

| Repère | Notice |
| --- | --- |
| `td5` | [Lucas Td5 Diagnostic](https://www.blackbox-solutions.com/site/support/download?id=23) |
| `map` | [Td5 Map Function](https://www.blackbox-solutions.com/site/support/download?id=21) |
| `abs` | [Wabco D Type, Defender](https://www.blackbox-solutions.com/site/support/download?id=20) |
| `10as` | [Lucas 10AS Alarm](https://www.blackbox-solutions.com/site/support/download?id=24) |
| `evo` | [Manuel Nanocom Evolution](https://www.blackbox-solutions.com/site/support/download?id=36) |
| `n1` | [Guide Nanocom One](https://www.blackbox-solutions.com/site/support/download?id=46), l'ancien modèle |

## Ce que leur façon de faire nous apprend

* **Sauvegarder avant d'écrire.** Les réglages se lisent, s'enregistrent dans un fichier, se modifient, puis s'écrivent. L'intégrité du fichier est contrôlée au chargement (`n1`).
* **Relire après un effacement.** L'outil lit la mémoire, l'efface, puis la contrôle de nouveau (`abs`). Un défaut qui revient tout de suite n'est pas réparé.
* **Croiser les deux mémoires.** Présent et mémorisé : défaut actuel qui s'est répété. Mémorisé seul : passé ou intermittent. Présent seul : nouveau (`td5`).
* **Ignorer les options non montées.** Climatisation et régulateur absents laissent des défauts sans gravité, qui n'allument pas le voyant (`td5`). L'application devrait les ranger à part.
* **Repartir proprement après une erreur.** Contact coupé plus de 15 s, puis nouvel essai ; si l'erreur persiste, débrancher l'outil quelques secondes (`n1`).
* **Charger tout le fichier avant de flasher.** L'appareil copie la cartographie dans sa propre mémoire avant l'écriture, pour ne pas dépendre de la carte SD (`evo`, `map`).

## Moteur : points à retenir

* **Pédale.** La piste 1 monte et la piste 2 descend quand on appuie. Leur somme doit égaler l'alimentation à ±10 %. La piste 3 apparaît sur Defender au VIN 1A605426 (`td5`).
* **Codage des injecteurs.** Cinq caractères : 1 et 2 pour le début d'injection, 3 et 4 pour la fin, 5 pour le ralenti (`td5`). La notice donne deux correspondances entre lettres et chiffres selon l'âge du calculateur, non reprises ici. DiscoTd5 rapporte que le Nanocom Evolution code mal certaines lettres ([PR 8](https://github.com/ProtoGulix/td5-passerelle/pull/8), `diagnostic-discotd5.md`) : ses lectures et écritures de codes ne font pas référence.
* **Antidémarrage.** Un calculateur neuf attend un premier apprentissage avant de démarrer. En mode « robuste », il exige ensuite un code valide de l'alarme (`td5`).
* **Calculateurs.** Références MSB : non reprogrammables par l'OBD. Références NNN : reprogrammables, introduites fin 2002 (`td5`).
* **Débit d'air.** La notice `td5` l'indique en g/h, ce qui ne colle pas avec l'ordre de grandeur mesuré ailleurs (55 à 65 kg/h au ralenti). Nous gardons kg/h.

## Écriture d'une cartographie : enchaînement

Relevé pour comprendre la procédure (`map`, `n1`). C'est une fonction de niveau 3, absente du projet aujourd'hui.

1. Stabiliser l'alimentation, fermer les portes et couper les consommateurs. Sur Defender, l'alarme peut perturber l'opération : voir la notice.
2. Brancher contact coupé, puis choisir le fichier.
3. Mettre le contact sans démarrer, puis confirmer.
4. Couper le contact et attendre 15 s.
5. Remettre le contact : l'écriture commence et dure environ 20 min.

Sur le Nanocom One, le transfert marque une pause à 102 400 octets sur 118 796, puis reprend seul. Une coupure après l'effacement de la mémoire peut rendre le calculateur inutilisable.

## Alarme 10AS : points à retenir

* L'alarme garde les cinq derniers déclenchements, utile pour trouver un capteur qui déclenche à tort.
* Une entrée indique si le code du moteur est appris : à contrôler si le moteur est immobilisé.
* Le type de moteur réglé dans l'alarme doit être le bon, sinon le moteur peut ne pas démarrer.
* Charger les réglages d'un pays peut modifier le verrouillage : sauvegarder avant.

Les codes d'accès de secours et les données de codage ne doivent jamais entrer dans ce dépôt public.

## Défauts moteur : comparaison avec notre table

Comparaison avec l'annexe du guide `n1` et [donnees/defauts-td5.csv](donnees/defauts-td5.csv). La table n'est pas modifiée.

**Sur un NNN, les libellés 1-x à 6-x sont à prendre avec réserve**, ceux de l'outil comme les nôtres : DiscoTd5 rapporte qu'environ un sur quatre serait mal nommé ([PR 8](https://github.com/ProtoGulix/td5-passerelle/pull/8), `diagnostic-discotd5.md`). Une concordance avec Blackbox ne les confirme donc pas.

| Position | Constat |
| --- | --- |
| 09, 10, 20 et 22 à 35 | Pas de contradiction relevée sur les codes présents dans les deux listes |
| 12 et 14 | Libellés identiques aussi chez Blackbox : la répétition ne vient pas de nos sources |
| 32-3 | Confirmé : injecteur 3, court-circuit, mémorisé. Il n'est plus fondé sur une seule source |
| 01 et 11 | Le guide place en 01 les libellés que nous avons en 11, et n'a pas de ligne 11. Erreur probable du guide, à trancher sur la voiture |
| 03 et 04 | Le guide les dit présents, nos sources les disent mémorisés |
| 17 et 19 | Le guide donne 17-3 et 19-7 là où nous avons 17-2 et 19-6 |

## Ce qui manque

* Aucune liste des 47 défauts ABS dans la notice.
* Aucune trame ni aucun débit pour l'alarme.
* Aucune trame d'écriture pour le codage des injecteurs, l'antidémarrage et la cartographie.
