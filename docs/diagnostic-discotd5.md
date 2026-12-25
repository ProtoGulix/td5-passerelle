# Diagnostic : ce qu'apporte DiscoTd5

> **État : relevé du 25/12/2026** sur la [copie archivée de discotd5.com](https://web.archive.org/web/20250324062557/https://discotd5.com/). Faits reformulés ; rien n'a été vérifié sur notre voiture. Complète, sans les reprendre, les tables issues d'autres sources.

## Codes défaut : libellés douteux sur NNN

DiscoTd5 rapporte que le passage du MSB au NNN a réordonné des entrées analogiques sans que les libellés des outils suivent : **environ un code sur quatre entre 1-x et 6-x serait mal nommé sur un NNN**. Exemple cité : 4-3, 6-3 et 24-7, affichés comme température de liquide et boîte automatique, viennent en réalité du capteur de température d'air ambiant (absent sur EU2 avec capteur 3 fils). Certains défauts ne sont pas rapportés du tout.

Conséquence : sur un NNN, ne pas changer une pièce sur le seul libellé d'un code 1-x à 6-x ; contrôler les valeurs mesurées. Concerne [donnees/defauts-td5.csv](donnees/defauts-td5.csv). ([Source](https://www.discotd5.com/nanocom-bugs))

## Codes injecteurs

* Le 5e caractère (ralenti) est un index dans une table de correction de la cartographie : environ ±0,075 ms en EU2, ±0,047 ms en EU3. C'est la carto qui l'interprète, pas le calculateur.
* Le calculateur ne garde que les bits bas : modulo 4 sur MSB, modulo 16 sur NNN ; les cartos 10P relisent modulo 4.
* Correspondance documentée pour les injecteurs de type 1 : A = 0 ou 3, B = 1, C = 2. DiscoTd5 rapporte que le Nanocom EVO programme A = 1, B = 2, C = 0, et écrit des valeurs invalides en type 3. **Ne pas prendre une lecture Nanocom comme référence pour ces codes.**

([Sources](https://www.discotd5.com/nanocom-bugs))

## Liaison K-line : repères de temps

* Réveil : le Nanocom tient la ligne basse 26,5 ms puis haute 119 ms ; le calculateur est tolérant. Avec un câble FTDI, le mode « bit bang » permet de produire l'impulsion de 25 ms. ([Source](https://www.discotd5.com/scripts-and-code))
* 25 ms entre une réponse et la requête suivante par défaut ; 5 ms entre octets (ISO 14230) stabilisent la session. ([Source](https://www.discotd5.com/logger-project))
* Sur banc, une grandeur toutes les 20 ms ; moins vite moteur tournant. Le Nanocom EVO écrit une ligne de journal toutes les 1,1 à 1,25 s.
* La vitesse véhicule arrive parfois avec une somme de contrôle fausse : ignorer la trame sans couper la session.
* Le calculateur sait aussi renvoyer une zone mémoire désignée par son adresse, ce qui permet de tracer les sorties de tables.

## Différences MSB / NNN

* Un MSB remonte deux pistes de pédale, un NNN trois.
* Certains MSB (MSB000080, MSB101360) utilisent l'entrée de température d'air ambiant comme troisième piste.
* Certains MSB embarquent plusieurs cartos sélectionnables par diagnostic.

## Requêtes de données nommées

Le format de journal du Nanocom One (`.fu1`) confirme les identifiants `09`, `0D`, `10`, `1A`, `1B`, `1C`, `21`, `23`, `37`, `38` et `40` de [protocole-td5.md](protocole-td5.md). La pression ambiante y est donnée brute et corrigée de la tension d'alimentation ; le calculateur utilise la valeur corrigée.

## Outils publiés par l'auteur

Générateur de clé ([td5keygen](https://github.com/pajacobson/td5keygen)), scripts de découpage `.map` / `.bin` pour programmation BDM (les images `.bin` / `.ori` ont souvent les octets inversés), convertisseur de journaux `.fu1`, définitions TunerPro.

## Recouper pression et débit d'air

La masse d'air par injection se calcule de deux façons, avec les valeurs brutes du calculateur (pression en kPa × 100, température en kelvins × 10, débit en kg/h × 10) :

* par la pression : `MAP × 498 × 28980 / (IAT × 8314)` ;
* par le débitmètre : `MAF × 33333 / (régime × 5)`.

Le résultat est en dixièmes de mg/coup. Tracées l'une contre l'autre, les deux valeurs doivent rester proportionnelles : une courbure ou une dispersion nette désigne un capteur en défaut. Sur les moteurs EU2 (10P), seule la première sert au dosage ; sur EU3 (15P), c'est le débitmètre, avec la pression en secours. ([Source](https://www.discotd5.com/td5-tuning/airmass))

## Pages consultées

123 pages ont été relevées, chacune à sa date de capture, en partant de l'index de l'archive (`web.archive.org/cdx/search/cdx?url=discotd5.com&matchType=domain`). Les définitions TunerPro (`.xdf`) étaient réservées aux donateurs et n'y figurent pas. Les pièces jointes (scripts BDM, calculateur d'adresses, schéma PDF « EU2 Demand Flow », convertisseur de journaux) y sont listées mais n'ont pas été téléchargées.
