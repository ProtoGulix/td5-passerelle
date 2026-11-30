// SPDX-License-Identifier: GPL-3.0-or-later
//! Décodage des données moteur de la phase 1.
//!
//! Seules les conversions documentées dans docs/protocole-td5.md (section
//! Données) sont décodées. Chaque décodeur reçoit la réponse complète,
//! somme de contrôle comprise : `04 61 09 hh ll cs`.

use crate::liste_blanche;

fn mot(reponse: &[u8], index: usize) -> Option<u16> {
    Some(u16::from_be_bytes([
        *reponse.get(index)?,
        *reponse.get(index + 1)?,
    ]))
}

/// Régime en tr/min.
pub fn regime(reponse: &[u8]) -> Option<f32> {
    Some(mot(reponse, 3)? as f32)
}

/// Tension batterie en volts : première valeur ÷ 1000.
pub fn tension_batterie(reponse: &[u8]) -> Option<f32> {
    Some(mot(reponse, 3)? as f32 / 1000.0)
}

/// Température du liquide de refroidissement en °C : première valeur ÷ 10 − 273,2.
pub fn temperature_liquide(reponse: &[u8]) -> Option<f32> {
    Some(mot(reponse, 3)? as f32 / 10.0 - 273.2)
}

pub struct Lecture {
    pub nom: &'static str,
    pub requete: &'static [u8],
    pub decoder: fn(&[u8]) -> Option<f32>,
    pub unite: &'static str,
}

pub const LECTURES: [Lecture; 3] = [
    Lecture {
        nom: "Régime",
        requete: liste_blanche::LECTURE_REGIME,
        decoder: regime,
        unite: "tr/min",
    },
    Lecture {
        nom: "Batterie",
        requete: liste_blanche::LECTURE_BATTERIE,
        decoder: tension_batterie,
        unite: "V",
    },
    Lecture {
        nom: "Liquide",
        requete: liste_blanche::LECTURE_TEMPERATURES,
        decoder: temperature_liquide,
        unite: "°C",
    },
];

#[cfg(test)]
mod tests {
    use super::*;

    fn proche(a: Option<f32>, b: f32) -> bool {
        a.is_some_and(|a| (a - b).abs() < 1e-3)
    }

    #[test]
    fn conversions() {
        assert!(proche(regime(&[0x04, 0x61, 0x09, 0x02, 0xED, 0x5D]), 749.0));
        assert!(proche(
            tension_batterie(&[0x06, 0x61, 0x10, 0x36, 0x69, 0x36, 0x99, 0xE5]),
            13.929
        ));
        assert!(proche(
            temperature_liquide(&[0x12, 0x61, 0x1A, 0x0B, 0xCD]),
            28.9
        ));
    }

    #[test]
    fn reponse_trop_courte() {
        assert_eq!(regime(&[0x04, 0x61, 0x09]), None);
    }
}
