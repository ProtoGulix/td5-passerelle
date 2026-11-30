// SPDX-License-Identifier: GPL-3.0-or-later
//! Heure du boîtier.
//!
//! L'ESP32 n'a pas d'horloge réelle : l'application lui transmet l'heure du
//! téléphone (`api/flux?horloge=<ms depuis 1970>`, docs/api.md). Avant cela, les
//! horodatages partent du 1er janvier 1970 + temps écoulé depuis le démarrage.

use alloc::string::String;
use core::cell::Cell;
use core::fmt::Write;

use embassy_sync::blocking_mutex::Mutex;
use embassy_sync::blocking_mutex::raw::CriticalSectionRawMutex;
use embassy_time::Instant;

/// Écart entre l'heure du téléphone et le temps écoulé depuis le démarrage, en ms.
static DECALAGE_MS: Mutex<CriticalSectionRawMutex, Cell<Option<i64>>> = Mutex::new(Cell::new(None));

/// Temps écoulé depuis le démarrage, en ms.
pub fn maintenant_ms() -> u64 {
    Instant::now().as_millis()
}

/// Règle l'heure à partir de l'heure du téléphone, en ms depuis 1970 (UTC).
pub fn regler(epoch_ms: i64) {
    DECALAGE_MS.lock(|d| d.set(Some(epoch_ms - maintenant_ms() as i64)));
}

/// Horodatage ISO 8601 à la milliseconde, en UTC, d'un instant mesuré en temps
/// écoulé depuis le démarrage.
pub fn iso(uptime_ms: u64) -> String {
    let decalage = DECALAGE_MS.lock(|d| d.get()).unwrap_or(0);
    let epoch_ms = (uptime_ms as i64 + decalage).max(0);
    let (jours, ms_du_jour) = (epoch_ms / 86_400_000, epoch_ms % 86_400_000);
    let (a, m, j) = date_civile(jours);
    let mut texte = String::new();
    let _ = write!(
        texte,
        "{a:04}-{m:02}-{j:02}T{:02}:{:02}:{:02}.{:03}Z",
        ms_du_jour / 3_600_000,
        ms_du_jour / 60_000 % 60,
        ms_du_jour / 1000 % 60,
        ms_du_jour % 1000
    );
    texte
}

/// Date (année, mois, jour) d'un nombre de jours depuis le 1er janvier 1970
/// (algorithme « days from civil » inversé de H. Hinnant).
fn date_civile(jours: i64) -> (i64, u32, u32) {
    let z = jours + 719_468;
    let ere = z.div_euclid(146_097);
    let jour_ere = z.rem_euclid(146_097);
    let annee_ere = (jour_ere - jour_ere / 1460 + jour_ere / 36_524 - jour_ere / 146_096) / 365;
    let jour_annee = jour_ere - (365 * annee_ere + annee_ere / 4 - annee_ere / 100);
    let mp = (5 * jour_annee + 2) / 153;
    let jour = (jour_annee - (153 * mp + 2) / 5 + 1) as u32;
    let mois = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    let annee = annee_ere + ere * 400 + i64::from(mois <= 2);
    (annee, mois, jour)
}
