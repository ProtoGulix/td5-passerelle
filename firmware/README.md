# Firmware

Logiciel du boîtier ESP32, écrit en Rust.

| Dossier | Contenu | Phase |
| --- | --- | --- |
| [td5-protocole/](td5-protocole/) | Bibliothèque du protocole Td5 : trames, liste blanche, échange sur la K-line, session en lecture seule, décodage. `no_std`, sans allocation. | 1 et 2 |
| à venir | Application ESP32 : pilote UART de la K-line, sortie compte-tours, serveur de l'application web | 2 |

## Bibliothèque td5-protocole

La bibliothèque ne dépend d'aucun matériel : la plateforme fournit l'accès à la ligne par le trait `PortK` (écrire, lire, forcer la ligne à l'état bas, attendre) et peut enregistrer les échanges par le trait `Journal`. Elle reprend la logique de l'outil Python de [tools/python](../tools/python/), qui sert à explorer ; c'est elle qui fait foi.

L'algorithme de clé n'en fait pas partie : `Session::ouvrir` reçoit une fonction `seed -> clé` fournie par l'appelant (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)).

### Tests

Il faut [Rust](https://rustup.rs/) (chaîne stable). Sous Windows, la chaîne MSVC utilise les Build Tools de Visual Studio.

```
cd firmware/td5-protocole
cargo test
```

Les tests comprennent le **rejeu de toutes les traces de [traces/exemples](../traces/exemples/)** : la bibliothèque doit émettre exactement les trames enregistrées et accepter chaque réponse. Ajouter une trace dans ce dossier l'ajoute aux tests.

Pour vérifier que la bibliothèque reste utilisable sans bibliothèque standard :

```
rustup target add riscv32imc-unknown-none-elf
cargo build --release --target riscv32imc-unknown-none-elf
```

La cible exacte de l'ESP32 (Xtensa ou RISC-V selon le modèle) sera choisie en phase 2.
