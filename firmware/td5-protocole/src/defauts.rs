// SPDX-License-Identifier: GPL-3.0-or-later
//! Défauts du calculateur (docs/protocole-td5.md, section Défauts).
//!
//! La réponse à `02 21 3B` est `25 61 3B` suivie d'une carte de bits de
//! 35 octets, puis de la somme de contrôle. Le défaut `ii-b` correspond au
//! bit `b - 1` (poids faible = bit 1) de l'octet de données n° `ii`.
//!
//! Les libellés viennent de `docs/donnees/defauts-td5.csv`, inclus à la
//! compilation : c'est la table unique du projet, partagée avec l'outil Python.

/// Nombre d'octets de la carte de bits.
pub const TAILLE_CARTE: usize = 35;
/// Longueur totale de la réponse, somme comprise.
pub const TAILLE_REPONSE: usize = 3 + TAILLE_CARTE + 1;

const TABLE: &str = include_str!("../../../docs/donnees/defauts-td5.csv");

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Etat {
    /// Défaut enregistré par le calculateur (« logged »).
    Memorise,
    /// Défaut présent au moment de la lecture (« current »).
    Present,
    /// Non précisé par les sources.
    Inconnu,
}

/// Description d'un défaut.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Defaut {
    /// Octet de la carte, de 1 à 35.
    pub octet: u8,
    /// Bit dans l'octet, de 1 (poids faible) à 8.
    pub bit: u8,
    pub etat: Etat,
    /// Libellé en français, `None` si le bit n'est décrit par aucune source.
    pub libelle: Option<&'static str>,
    /// Réserve sur le libellé, vide si aucune.
    pub a_verifier: &'static str,
}

/// Décrit le défaut `octet-bit` d'après la table du projet.
pub fn decrire(octet: u8, bit: u8) -> Defaut {
    for ligne in TABLE.lines().skip(1) {
        let mut champs = ligne.split(';');
        let (Some(_code), Some(o), Some(b), Some(etat), Some(libelle)) = (
            champs.next(),
            champs.next(),
            champs.next(),
            champs.next(),
            champs.next(),
        ) else {
            continue;
        };
        if o.parse() == Ok(octet) && b.parse() == Ok(bit) {
            let etat = match etat {
                "memorise" => Etat::Memorise,
                "present" => Etat::Present,
                _ => Etat::Inconnu,
            };
            return Defaut {
                octet,
                bit,
                etat,
                libelle: Some(libelle),
                a_verifier: champs.next().unwrap_or(""),
            };
        }
    }
    Defaut {
        octet,
        bit,
        etat: Etat::Inconnu,
        libelle: None,
        a_verifier: "",
    }
}

/// Carte des défauts lue dans une réponse à `02 21 3B`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CarteDefauts {
    pub octets: [u8; TAILLE_CARTE],
}

impl CarteDefauts {
    /// Extrait la carte d'une réponse complète ; `None` si la longueur ne convient pas.
    pub fn depuis_reponse(reponse: &[u8]) -> Option<Self> {
        if reponse.len() != TAILLE_REPONSE {
            return None;
        }
        let mut octets = [0; TAILLE_CARTE];
        octets.copy_from_slice(&reponse[3..3 + TAILLE_CARTE]);
        Some(Self { octets })
    }

    pub fn nombre(&self) -> u32 {
        self.octets.iter().map(|o| o.count_ones()).sum()
    }

    /// Défauts signalés, dans l'ordre des codes.
    pub fn defauts(&self) -> impl Iterator<Item = Defaut> + '_ {
        self.octets.iter().enumerate().flat_map(|(i, &o)| {
            (0..8u8)
                .filter(move |b| o & (1 << b) != 0)
                .map(move |b| decrire(i as u8 + 1, b + 1))
        })
    }
}

#[cfg(test)]
mod tests {
    extern crate std;
    use super::*;
    use std::{format, vec::Vec};

    #[test]
    fn table_complete_et_coherente() {
        let mut n = 0;
        for ligne in TABLE.lines().skip(1) {
            let champs: Vec<&str> = ligne.split(';').collect();
            assert_eq!(champs.len(), 6, "{ligne}");
            let (octet, bit): (u8, u8) = (champs[1].parse().unwrap(), champs[2].parse().unwrap());
            assert!(
                (1..=35).contains(&octet) && (1..=8).contains(&bit),
                "{ligne}"
            );
            assert_eq!(champs[0], format!("{octet:02}-{bit}"), "{ligne}");
            assert!(matches!(champs[3], "memorise" | "present" | ""), "{ligne}");
            assert!(!champs[4].is_empty(), "{ligne}");
            n += 1;
        }
        assert_eq!(n, 212);
    }

    #[test]
    fn decrire_un_defaut_connu() {
        let d = decrire(2, 4);
        assert_eq!(d.etat, Etat::Memorise);
        assert_eq!(d.libelle, Some("Tension batterie"));
        assert_eq!(d.a_verifier, "");
    }

    #[test]
    fn decrire_un_bit_non_documente() {
        let d = decrire(6, 6);
        assert_eq!((d.etat, d.libelle), (Etat::Inconnu, None));
    }

    #[test]
    fn carte_depuis_reponse() {
        let mut reponse = [0u8; TAILLE_REPONSE];
        reponse[..3].copy_from_slice(&[0x25, 0x61, 0x3B]);
        reponse[3 + 1] = 0b0000_1000; // 02-4
        reponse[3 + 30] = 0b0000_0100; // 31-3
        let carte = CarteDefauts::depuis_reponse(&reponse).unwrap();
        assert_eq!(carte.nombre(), 2);
        let codes: Vec<(u8, u8)> = carte.defauts().map(|d| (d.octet, d.bit)).collect();
        assert_eq!(codes, [(2, 4), (31, 3)]);
        assert!(CarteDefauts::depuis_reponse(&reponse[..20]).is_none());
    }
}
