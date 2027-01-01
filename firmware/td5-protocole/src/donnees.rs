// SPDX-License-Identifier: GPL-3.0-or-later
//! Données moteur : décodage des réponses aux requêtes de lecture (service 21).
//!
//! Les mesures viennent de `docs/donnees/mesures-td5.csv`, inclus à la
//! compilation : c'est la table unique du projet, partagée avec l'outil Python.
//! Chaque mesure lit une valeur de 1 ou 2 octets (poids fort en premier) à une
//! position de la réponse complète, puis applique `brut × facteur + décalage`.
//! Les sources et les réserves de chaque mesure sont dans la table.

const TABLE: &str = include_str!("../../../docs/donnees/mesures-td5.csv");

/// Description d'une mesure.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Mesure {
    /// Requête de lecture, sans somme de contrôle.
    pub requete: [u8; 3],
    /// Identifiant stable, utilisé par l'interface web.
    pub ident: &'static str,
    pub nom: &'static str,
    pub unite: &'static str,
    /// Position de la valeur dans la réponse complète (3 = premier octet de données).
    /// Négative : comptée depuis la fin de la trame, somme de contrôle comprise.
    pub octet: isize,
    /// 1 ou 2 octets.
    pub taille: usize,
    pub signe: bool,
    pub facteur: f32,
    pub decalage: f32,
    /// Décimales utiles à l'affichage.
    pub decimales: u8,
    /// Réserve sur la mesure, vide si aucune.
    pub a_verifier: &'static str,
}

impl Mesure {
    /// Décode la mesure dans une réponse complète ; `None` si la réponse est trop courte.
    pub fn decoder(&self, reponse: &[u8]) -> Option<f32> {
        let debut = if self.octet < 0 {
            reponse.len().checked_sub(self.octet.unsigned_abs())?
        } else {
            self.octet as usize
        };
        if debut < 3 {
            return None;
        }
        let brut = match self.taille {
            1 => {
                let o = *reponse.get(debut)?;
                if self.signe { o as i8 as f32 } else { o as f32 }
            }
            _ => {
                let mot = [*reponse.get(debut)?, *reponse.get(debut + 1)?];
                if self.signe {
                    i16::from_be_bytes(mot) as f32
                } else {
                    u16::from_be_bytes(mot) as f32
                }
            }
        };
        Some(brut * self.facteur + self.decalage)
    }
}

fn hex3(texte: &str) -> Option<[u8; 3]> {
    let mut octets = texte.split(' ').map(|o| u8::from_str_radix(o, 16));
    let r = [
        octets.next()?.ok()?,
        octets.next()?.ok()?,
        octets.next()?.ok()?,
    ];
    octets.next().is_none().then_some(r)
}

fn analyser(ligne: &'static str) -> Option<Mesure> {
    let mut c = ligne.split(';');
    let requete = hex3(c.next()?)?;
    let ident = c.next()?;
    let nom = c.next()?;
    let unite = c.next()?;
    let octet = c.next()?.parse().ok()?;
    let taille = c.next()?.parse().ok()?;
    let signe = match c.next()? {
        "s" => true,
        "u" => false,
        _ => return None,
    };
    let facteur = c.next()?.parse().ok()?;
    let decalage = c.next()?.parse().ok()?;
    let decimales = c.next()?.parse().ok()?;
    let _sources = c.next()?;
    let a_verifier = c.next()?;
    if !(taille == 1 || taille == 2) || (-2..3).contains(&octet) {
        return None;
    }
    Some(Mesure {
        requete,
        ident,
        nom,
        unite,
        octet,
        taille,
        signe,
        facteur,
        decalage,
        decimales,
        a_verifier,
    })
}

/// Toutes les mesures, dans l'ordre de la table. Une ligne mal formée est ignorée
/// (le test `table_valide` garantit qu'il n'y en a pas).
pub fn mesures() -> impl Iterator<Item = Mesure> {
    TABLE
        .lines()
        .skip(1)
        .filter(|l| !l.is_empty())
        .filter_map(analyser)
}

/// Mesures portées par une requête.
pub fn mesures_de(requete: &[u8]) -> impl Iterator<Item = Mesure> + '_ {
    mesures().filter(move |m| m.requete == requete)
}

/// Requêtes de lecture distinctes, dans l'ordre de la table (les mesures d'une
/// même requête y sont contiguës).
pub fn requetes() -> impl Iterator<Item = [u8; 3]> {
    let mut precedente = None;
    mesures().filter_map(move |m| {
        let nouvelle = precedente != Some(m.requete);
        precedente = Some(m.requete);
        nouvelle.then_some(m.requete)
    })
}

/// Mesure d'identifiant donné.
pub fn mesure(ident: &str) -> Option<Mesure> {
    mesures().find(|m| m.ident == ident)
}

#[cfg(test)]
mod tests {
    extern crate std;
    use super::*;
    use crate::liste_blanche;
    use std::vec::Vec;

    fn proche(a: Option<f32>, b: f32) -> bool {
        a.is_some_and(|a| (a - b).abs() < 1e-3)
    }

    #[test]
    fn table_valide() {
        let lignes = TABLE.lines().skip(1).filter(|l| !l.is_empty()).count();
        assert_eq!(
            mesures().count(),
            lignes,
            "une ligne de la table est mal formée"
        );
        let idents: Vec<_> = mesures().map(|m| m.ident).collect();
        for (i, ident) in idents.iter().enumerate() {
            assert!(
                !idents[..i].contains(ident),
                "identifiant en double : {ident}"
            );
        }
    }

    #[test]
    fn requetes_contigues_et_autorisees() {
        let distinctes: Vec<_> = requetes().collect();
        for (i, r) in distinctes.iter().enumerate() {
            assert!(
                !distinctes[..i].contains(r),
                "mesures de {r:02X?} non contiguës"
            );
            assert!(
                liste_blanche::verifier(r).is_some(),
                "{r:02X?} hors liste blanche"
            );
        }
    }

    #[test]
    fn conversions() {
        let regime = mesure("regime").unwrap();
        assert!(proche(
            regime.decoder(&[0x04, 0x61, 0x09, 0x02, 0xED, 0x5D]),
            749.0
        ));
        let batterie = mesure("batterie").unwrap();
        assert!(proche(
            batterie.decoder(&[0x06, 0x61, 0x10, 0x36, 0x69, 0x36, 0x99, 0xE5]),
            13.929
        ));
        let temperatures = [
            0x12, 0x61, 0x1A, 0x0B, 0xCD, 0x09, 0xA9, 0x0B, 0xB9, 0x0A, 0x0A, 0x0B, 0xB9, 0x0A,
            0x05, 0x0B, 0xC9, 0x09, 0xC1, 0x60,
        ];
        assert!(proche(
            mesure("liquide").unwrap().decoder(&temperatures),
            28.9
        ));
        assert!(proche(
            mesure("air_admission").unwrap().decoder(&temperatures),
            26.9
        ));
        assert!(proche(
            mesure("carburant").unwrap().decoder(&temperatures),
            28.5
        ));
        assert!(proche(
            mesure("vitesse")
                .unwrap()
                .decoder(&[0x03, 0x61, 0x0D, 0x27, 0x98]),
            39.0
        ));
        assert!(proche(
            mesure("pression_collecteur")
                .unwrap()
                .decoder(&[0x0A, 0x61, 0x1C, 0x27, 0x48]),
            100.56
        ));
    }

    #[test]
    fn alimentation_pedale_selon_longueur() {
        let m = mesure("pedale_alimentation").unwrap();
        let nnn = [
            0x0A, 0x61, 0x1B, 0x02, 0x86, 0x11, 0x21, 0, 0, 0x13, 0x92, 0,
        ];
        let msb = [
            0x0C, 0x61, 0x1B, 0x03, 0x63, 0x10, 0x50, 0x13, 0x88, 0, 0, 0x13, 0xA3, 0,
        ];
        assert!(proche(m.decoder(&nnn), 5.01));
        assert!(proche(m.decoder(&msb), 5.027));
    }

    #[test]
    fn valeur_signee() {
        let m = mesure("equilibrage_1").unwrap();
        assert!(proche(m.decoder(&[0x0C, 0x61, 0x40, 0xFF, 0x9C]), -100.0));
    }

    #[test]
    fn reponse_trop_courte() {
        assert_eq!(mesure("regime").unwrap().decoder(&[0x04, 0x61, 0x09]), None);
    }
}
