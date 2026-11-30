# Firmware

Logiciel du boîtier ESP32, écrit en Rust.

| Dossier | Contenu | Phase |
| --- | --- | --- |
| [td5-protocole/](td5-protocole/) | Bibliothèque du protocole Td5 : trames, liste blanche, échange sur la K-line, session en lecture seule, décodage. `no_std`, sans allocation. | 1 et 2 |
| [boitier/](boitier/) | Firmware ESP32-S3 (matériel de Td5-Diagnostic-App) : point d'accès Wi-Fi WPA2, serveur DHCP, application web et interface de docs/api.md, acquisition par td5-protocole. Source actuelle : calculateur simulé ; pilote UART de la K-line à venir. | 2 |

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

## Firmware du boîtier

Cible : XIAO ESP32-S3, comme la carte de [Td5-Diagnostic-App](https://github.com/SimonRafferty/Td5-Diagnostic-App). Écrit en Rust `no_std` avec esp-hal, esp-radio (Wi-Fi) et Embassy ; projet créé avec `esp-generate`.

### Ce qu'il fait aujourd'hui

* Point d'accès Wi-Fi **WPA2** `Td5-Passerelle` (mot de passe obligatoire, fixé à la compilation par `TD5_WIFI_MDP`), adresse `192.168.4.1`, serveur DHCP intégré.
* Serveur HTTP : l'application de [app/](../app/), intégrée au firmware, et l'interface de [docs/api.md](../docs/api.md) (`etat`, `mesures`, `defauts`, `definitions`, flux d'événements). L'export CSV n'est pas encore disponible sur le boîtier.
* Acquisition avec td5-protocole sur le **calculateur simulé** (réponses relevées sur banc) : l'application fonctionne de bout en bout sur la carte sans calculateur branché.
* L'heure est fournie par l'application (`api/flux?horloge=…`), le boîtier n'ayant pas d'horloge réelle.

### À venir

* Pilote UART de la K-line (L9637D, 10400 bauds, impulsion d'initialisation), puis comparaison avec le firmware de référence de Td5-Diagnostic-App sur la voiture.
* Générateur de clé pour un vrai calculateur (voir [LICENCES-TIERS.md](../LICENCES-TIERS.md)).
* Les attentes du protocole (`PortK::attendre_ms`) sont bloquantes : avec la vraie K-line, l'acquisition devra tourner sur le second cœur ou un exécuteur dédié pour ne pas bloquer le Wi-Fi.
* Veille profonde moteur coupé, sortie compte-tours, export CSV.

### Compiler

Installer l'outillage Rust d'Espressif une fois :

```
cargo install espup esp-generate espflash --locked
espup install --targets esp32s3
```

Puis, dans PowerShell :

```
. $HOME\export-esp.ps1
cd firmware/boitier
$env:TD5_WIFI_MDP = "un-mot-de-passe-solide"
cargo build --release
```

Pour flasher la carte branchée en USB-C : `cargo run --release` (avec `espflash`).
