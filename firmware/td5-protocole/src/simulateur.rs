// SPDX-License-Identifier: GPL-3.0-or-later
//! Calculateur Td5 simulé, implémentant [`PortK`], sans allocation.
//!
//! Il renvoie l'écho de chaque trame puis la réponse documentée dans
//! docs/protocole-td5.md, d'après les relevés sur banc de TD5EcuEmulatorMM :
//! même comportement que le profil `emulateur` de l'outil Python. Il n'accepte
//! que la clé correspondant à son seed et ne contient aucun algorithme de clé.
//!
//! Sert aux tests sur PC et à faire tourner le firmware sur la carte sans
//! calculateur branché.

use crate::ligne_k::PortK;
use crate::trames::{TAILLE_MAX, longueur_totale, somme_controle};

/// Seed envoyé et seule clé acceptée (TD5EcuEmulatorMM).
pub const SEED: u16 = 0x45DA;
pub const CLE: u16 = 0xF88B;

/// Réponses utiles (sans octet de longueur ni somme), indexées par la requête utile.
const REPONSES: &[(&[u8], &[u8])] = &[
    (&[0x81], &[0xC1, 0x57, 0x8F]),
    (&[0x20], &[0x60]),
    (&[0x82], &[0xC2]),
    (&[0x10, 0xA0], &[0x50]),
    (&[0x27, 0x01], &[0x67, 0x01, 0x45, 0xDA]),
    (&[0x27, 0x02, 0xF8, 0x8B], &[0x67, 0x02]),
    (&[0x21, 0x09], &[0x61, 0x09, 0x02, 0xED]),
    (&[0x21, 0x10], &[0x61, 0x10, 0x36, 0x69, 0x36, 0x99]),
    (
        &[0x21, 0x1A],
        &[
            0x61, 0x1A, 0x0B, 0xCD, 0x09, 0xA9, 0x0B, 0xB9, 0x0A, 0x0A, 0x0B, 0xB9, 0x0A, 0x05,
            0x0B, 0xC9, 0x09, 0xC1,
        ],
    ),
    (&[0x21, 0x0D], &[0x61, 0x0D, 0x27]),
    (
        &[0x21, 0x1C],
        &[0x61, 0x1C, 0x27, 0x48, 0x27, 0x1C, 0x02, 0x61, 0x07, 0xE9],
    ),
    (
        &[0x21, 0x1D],
        &[
            0x61, 0x1D, 0xFE, 0x0C, 0x75, 0x30, 0x11, 0x3E, 0x50, 0x50, 0x00, 0x00, 0x0F, 0xA0,
            0x00, 0x00, 0x15, 0x7C, 0x00, 0x28,
        ],
    ),
    (&[0x21, 0x23], &[0x61, 0x23, 0x27, 0x70, 0x27, 0x45]),
    // Réponse composée d'après le format des sources, pas relevée sur un calculateur.
    (&[0x21, 0x32], b"\x61\x32sttlp009sthle0220000"),
    // Contenu inventé : seule la longueur (4 octets) est établie.
    (&[0x21, 0x20], &[0x61, 0x20, 0, 0, 0, 0]),
    (
        &[0x21, 0x3D],
        &[
            0x61, 0x3D, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        ],
    ),
];

const CARBURANT: u32 = 0x13_C000;
const LONGUEUR_CARBURANT: u32 = 0x3000;
/// En-tête inventé de la partie carburant simulée.
const NOM_SIMULE: &[u8; 16] = b"simulation\0\0\0\0\0\0";

/// Octet de la mémoire simulée, hors mot de correction : contenu inventé.
const fn octet_brut(adresse: u32) -> u8 {
    if adresse < CARBURANT {
        let i = adresse - 0x11_0000;
        return (i * 7 + (i >> 8)) as u8;
    }
    let i = adresse - CARBURANT;
    match i {
        0 => (LONGUEUR_CARBURANT >> 8) as u8,
        1 => LONGUEUR_CARBURANT as u8,
        2..=17 => NOM_SIMULE[(i - 2) as usize],
        18 => 0x5A,
        19 => 0xA5,
        _ if i < LONGUEUR_CARBURANT => (i * 13) as u8,
        _ => 0xFF,
    }
}

/// Mot de correction qui rend juste la somme de la partie carburant simulée.
const fn correction_simulee() -> u16 {
    let mut total: u16 = 0;
    let mut i = 0;
    while i < 0x4000 {
        // Le mot de vérification et le mot de correction comptent ici pour FFFF.
        let mot = if i == 0x12 || i == LONGUEUR_CARBURANT - 2 {
            0xFFFF
        } else {
            u16::from_be_bytes([octet_brut(CARBURANT + i), octet_brut(CARBURANT + i + 1)])
        };
        total = total.wrapping_add(mot);
        i += 2;
    }
    0xA5A5u16.wrapping_sub(total).wrapping_add(0xFFFF)
}

/// Mémoire du calculateur simulé.
pub const fn octet_simule(adresse: u32) -> u8 {
    const CORRECTION: [u8; 2] = correction_simulee().to_be_bytes();
    let fin = CARBURANT + LONGUEUR_CARBURANT;
    if adresse == fin - 2 {
        CORRECTION[0]
    } else if adresse == fin - 1 {
        CORRECTION[1]
    } else {
        octet_brut(adresse)
    }
}

const TAILLE_ENTREE: usize = 2 * TAILLE_MAX;

pub struct PortSimule {
    entree: [u8; TAILLE_ENTREE],
    debut: usize,
    fin: usize,
    requete: [u8; TAILLE_MAX],
    n_requete: usize,
    impulsion_vue: bool,
    en_session: bool,
}

impl Default for PortSimule {
    fn default() -> Self {
        Self::new()
    }
}

impl PortSimule {
    pub const fn new() -> Self {
        Self {
            entree: [0; TAILLE_ENTREE],
            debut: 0,
            fin: 0,
            requete: [0; TAILLE_MAX],
            n_requete: 0,
            impulsion_vue: false,
            en_session: false,
        }
    }

    fn pousser(&mut self, octets: &[u8]) {
        for &o in octets {
            if self.fin < TAILLE_ENTREE {
                self.entree[self.fin] = o;
                self.fin += 1;
            }
        }
    }

    fn emettre(&mut self, utile: &[u8]) {
        let mut trame = [0u8; TAILLE_MAX];
        let n = utile.len();
        trame[0] = n as u8;
        trame[1..=n].copy_from_slice(utile);
        trame[n + 1] = somme_controle(&trame[..=n]);
        self.pousser(&trame[..n + 2]);
    }

    fn repondre(&mut self, trame: &[u8]) {
        let utile = if trame[0] & 0x80 != 0 {
            &trame[3..trame.len() - 1]
        } else {
            &trame[1..trame.len() - 1]
        };
        let service = utile[0];
        if service == 0x81 {
            if !self.impulsion_vue {
                return; // pas d'initialisation rapide : le calculateur reste muet
            }
            self.en_session = true;
        } else if !self.en_session {
            return;
        }
        if let [0x23, a, b, c, taille] = *utile {
            // Réponse au format long du calculateur : 00, longueur, 63, données.
            let debut = u32::from_be_bytes([0, a, b, c]);
            let n = usize::from(taille).min(0x40);
            let mut trame = [0u8; TAILLE_MAX];
            trame[1] = n as u8 + 1;
            trame[2] = 0x63;
            for (i, o) in trame[3..3 + n].iter_mut().enumerate() {
                *o = octet_simule(debut + i as u32);
            }
            trame[3 + n] = somme_controle(&trame[..3 + n]);
            self.pousser(&trame[..4 + n]);
            return;
        }
        match REPONSES.iter().find(|(requete, _)| *requete == utile) {
            Some((_, reponse)) => {
                let mut copie = [0u8; TAILLE_MAX];
                copie[..reponse.len()].copy_from_slice(reponse);
                self.emettre(&copie[..reponse.len()]);
            }
            None if service == 0x27 && utile.get(1) == Some(&0x02) => {
                self.emettre(&[0x7F, 0x27, 0x35])
            } // clé invalide
            None => self.emettre(&[0x7F, service, 0x11]), // service non pris en charge
        }
    }
}

impl PortK for PortSimule {
    fn ecrire(&mut self, octets: &[u8]) {
        self.pousser(octets); // écho de la K-line
        for &o in octets {
            if self.n_requete < TAILLE_MAX {
                self.requete[self.n_requete] = o;
                self.n_requete += 1;
            }
            match longueur_totale(self.requete[0]) {
                Some(total) if self.n_requete == total => {
                    let trame = self.requete;
                    self.n_requete = 0;
                    self.repondre(&trame[..total]);
                }
                None => self.n_requete = 0,
                _ => {}
            }
        }
    }

    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        let n = tampon.len().min(self.fin - self.debut);
        tampon[..n].copy_from_slice(&self.entree[self.debut..self.debut + n]);
        self.debut += n;
        if self.debut == self.fin {
            self.debut = 0;
            self.fin = 0;
        }
        n
    }

    fn vider_entree(&mut self) {
        self.debut = 0;
        self.fin = 0;
    }

    fn ligne_basse(&mut self, basse: bool) {
        if basse {
            self.impulsion_vue = true;
        }
    }

    fn attendre_ms(&mut self, _ms: u32) {}
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::donnees;
    use crate::{Erreur, LigneK, Session};

    #[test]
    fn session_complete_sur_le_simulateur() {
        let mut session = Session::new(LigneK::new(PortSimule::new()));
        session
            .ouvrir(|seed| if seed == SEED { CLE } else { 0 })
            .unwrap();
        let reponse = session.lire(&[0x02, 0x21, 0x09]).unwrap();
        let regime = donnees::mesure("regime")
            .unwrap()
            .decoder(reponse.octets())
            .unwrap();
        assert!((regime - 749.0).abs() < 1e-3);
        assert!(matches!(
            session.lire(&[0x02, 0x21, 0x40]),
            Err(Erreur::ReponseNegative { code: 0x11, .. })
        ));
    }

    #[test]
    fn mauvaise_cle_refusee() {
        let mut session = Session::new(LigneK::new(PortSimule::new()));
        assert_eq!(
            session.ouvrir(|_| 0x1234),
            Err(Erreur::ReponseNegative {
                service: 0x27,
                code: 0x35
            })
        );
    }

    #[test]
    fn muet_sans_initialisation_rapide() {
        let mut ligne = LigneK::new(PortSimule::new());
        assert_eq!(
            ligne.echanger(&[0x81, 0x13, 0xF7, 0x81]).unwrap_err(),
            Erreur::PasDeReponse
        );
    }
}
