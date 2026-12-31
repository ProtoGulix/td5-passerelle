// SPDX-License-Identifier: GPL-3.0-or-later
//! Liste blanche des requêtes autorisées en phase 1 (docs/securite.md).
//!
//! Toute trame qui n'y figure pas est refusée avant envoi. Les trames sont
//! comparées sans leur somme de contrôle. Ajouter une trame ici passe par une
//! pull request qui documente sa source et son effet.

pub const START_COMMUNICATION: &[u8] = &[0x81, 0x13, 0xF7, 0x81];
pub const START_DIAGNOSTIC_SESSION: &[u8] = &[0x02, 0x10, 0xA0];
pub const DEMANDE_SEED: &[u8] = &[0x02, 0x27, 0x01];
/// Fermeture de session, ajoutée le 30/12/2026 (ISO 14230, docs/securite.md).
pub const STOP_DIAGNOSTIC_SESSION: &[u8] = &[0x01, 0x20];
pub const STOP_COMMUNICATION: &[u8] = &[0x01, 0x82];
pub const LECTURE_REGIME: &[u8] = &[0x02, 0x21, 0x09];
pub const LECTURE_BATTERIE: &[u8] = &[0x02, 0x21, 0x10];
pub const LECTURE_TEMPERATURES: &[u8] = &[0x02, 0x21, 0x1A];
/// Lectures de données ajoutées le 30/11/2026 (docs/donnees/mesures-td5.csv).
pub const LECTURE_VITESSE: &[u8] = &[0x02, 0x21, 0x0D];
pub const LECTURE_PEDALE: &[u8] = &[0x02, 0x21, 0x1B];
pub const LECTURE_PRESSION_DEBIT: &[u8] = &[0x02, 0x21, 0x1C];
pub const LECTURE_INJECTION: &[u8] = &[0x02, 0x21, 0x1D];
pub const LECTURE_ERREUR_REGIME: &[u8] = &[0x02, 0x21, 0x21];
pub const LECTURE_PRESSION_ATMOSPHERIQUE: &[u8] = &[0x02, 0x21, 0x23];
pub const LECTURE_EQUILIBRAGE: &[u8] = &[0x02, 0x21, 0x40];
pub const LECTURE_EGR: &[u8] = &[0x02, 0x21, 0x37];
pub const LECTURE_WASTEGATE: &[u8] = &[0x02, 0x21, 0x38];
pub const LECTURE_EGR_ADMISSION: &[u8] = &[0x02, 0x21, 0x45];
/// Lecture des défauts : ajoutée le 30/11/2026, lecture seule (docs/securite.md).
pub const LECTURE_DEFAUTS: &[u8] = &[0x02, 0x21, 0x3B];

/// Nom de la cartographie : ajoutée le 31/12/2026, lecture seule (docs/securite.md).
pub const LECTURE_CARTO: &[u8] = &[0x02, 0x21, 0x32];

/// Trames fixes autorisées et leur étiquette.
pub const TRAMES_FIXES: &[(&[u8], &str)] = &[
    (START_COMMUNICATION, "StartCommunication"),
    (START_DIAGNOSTIC_SESSION, "StartDiagnosticSession"),
    (DEMANDE_SEED, "Demande de seed"),
    (STOP_DIAGNOSTIC_SESSION, "StopDiagnosticSession"),
    (STOP_COMMUNICATION, "StopCommunication"),
    (LECTURE_REGIME, "Lecture régime"),
    (LECTURE_BATTERIE, "Lecture tension batterie"),
    (LECTURE_TEMPERATURES, "Lecture températures"),
    (LECTURE_VITESSE, "Lecture vitesse"),
    (LECTURE_PEDALE, "Lecture pédale d'accélérateur"),
    (
        LECTURE_PRESSION_DEBIT,
        "Lecture pression collecteur et débit d'air",
    ),
    (LECTURE_INJECTION, "Lecture injection"),
    (LECTURE_ERREUR_REGIME, "Lecture écart de régime"),
    (
        LECTURE_PRESSION_ATMOSPHERIQUE,
        "Lecture pression atmosphérique",
    ),
    (LECTURE_EQUILIBRAGE, "Lecture irrégularité des cylindres"),
    (LECTURE_EGR, "Lecture vanne EGR"),
    (LECTURE_WASTEGATE, "Lecture wastegate"),
    (LECTURE_EGR_ADMISSION, "Lecture volet d'admission EGR"),
    (LECTURE_DEFAUTS, "Lecture des défauts"),
    (LECTURE_CARTO, "Lecture du nom de la cartographie"),
];

/// Préfixe de l'envoi de clé : `04 27 02` suivi de 2 octets de clé.
pub const PREFIXE_ENVOI_CLE: [u8; 3] = [0x04, 0x27, 0x02];

/// Trame d'envoi de la clé, sans somme de contrôle.
pub fn trame_envoi_cle(cle: u16) -> [u8; 5] {
    let [fort, faible] = cle.to_be_bytes();
    [
        PREFIXE_ENVOI_CLE[0],
        PREFIXE_ENVOI_CLE[1],
        PREFIXE_ENVOI_CLE[2],
        fort,
        faible,
    ]
}

/// Renvoie l'étiquette de la trame si elle est autorisée, `None` sinon.
pub fn verifier(trame: &[u8]) -> Option<&'static str> {
    if let Some((_, etiquette)) = TRAMES_FIXES.iter().find(|(t, _)| *t == trame) {
        return Some(etiquette);
    }
    if trame.len() == 5 && trame.starts_with(&PREFIXE_ENVOI_CLE) {
        return Some("Envoi de la clé");
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn trames_autorisees() {
        for (trame, _) in TRAMES_FIXES {
            assert!(verifier(trame).is_some());
        }
        assert_eq!(verifier(&trame_envoi_cle(0xABCD)), Some("Envoi de la clé"));
    }

    #[test]
    fn trames_interdites() {
        let interdites: &[&[u8]] = &[
            &[0x02, 0x21, 0x02],
            &[0x02, 0x3E, 0x01],
            &[0x04, 0x27, 0x02, 0xAB],
            &[0x14, 0x31, 0xDD, 0x00],
            &[0x02, 0x21, 0x09, 0x00],
            &[],
        ];
        for trame in interdites {
            assert_eq!(verifier(trame), None, "{trame:02X?}");
        }
    }
}
