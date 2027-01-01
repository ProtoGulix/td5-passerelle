// SPDX-License-Identifier: GPL-3.0-or-later
//! Calculateur simulé qui rejoue un trajet relevé sur un Td5 (NNN).
//!
//! La session, la carto et la mémoire restent celles de [`PortSimule`] ; seules
//! les mesures changent au fil du temps. `trajet_simule.csv` ne contient que les
//! valeurs moteur, une ligne par seconde : ni seed, ni clé, ni VIN, ni date.
//! Chaque colonne est un mot de 16 bits, dans l'ordre de [`LECTURES`].

use std::thread::sleep;
use std::time::{Duration, Instant};

use td5_protocole::PortK;
use td5_protocole::simulateur::PortSimule;
use td5_protocole::trames::somme_controle;

const TRAJET: &str = include_str!("trajet_simule.csv");

/// Identifiant de lecture et nombre d'octets de données de sa réponse.
const LECTURES: [(u8, usize); 13] = [
    (0x09, 2),
    (0x0D, 1),
    (0x10, 4),
    (0x1A, 16),
    (0x1B, 10),
    (0x1C, 8),
    (0x1D, 18),
    (0x21, 2),
    (0x23, 4),
    (0x37, 2),
    (0x38, 2),
    (0x40, 10),
    (0x45, 2),
];

/// Seconde du trajet où la simulation commence : peu avant le premier départ,
/// pour ne pas attendre devant un ralenti.
const DEPART_S: u64 = 100;
/// Temps de réponse ajouté à chaque mesure : un cycle complet dure alors environ
/// 0,6 s, comme sur la voiture.
const REPONSE_MS: u64 = 28;

pub struct Rejeu {
    simule: PortSimule,
    lignes: Vec<Vec<u16>>,
    debut: Instant,
    /// Réponse à une mesure pas encore lue (écho compris).
    attente: Vec<u8>,
}

impl Default for Rejeu {
    fn default() -> Self {
        Self::new()
    }
}

impl Rejeu {
    pub fn new() -> Self {
        Self {
            simule: PortSimule::new(),
            lignes: TRAJET
                .lines()
                .map(|l| l.split(' ').filter_map(|m| m.parse().ok()).collect())
                .collect(),
            debut: Instant::now(),
            attente: Vec::new(),
        }
    }

    /// Réponse complète à la lecture `ident` à l'instant `ms` du trajet, qui
    /// reprend au début une fois terminé.
    fn reponse(&self, ident: u8, ms: u64) -> Option<Vec<u8>> {
        let mut colonne = 0;
        let (_, taille) = LECTURES.into_iter().find(|&(i, taille)| {
            let trouve = i == ident;
            if !trouve {
                colonne += taille.div_ceil(2);
            }
            trouve
        })?;
        let n = self.lignes.len();
        let rang = (ms / 1000) as usize % n;
        let avant = &self.lignes[rang];
        let apres = &self.lignes[(rang + 1) % n];
        let fraction = (ms % 1000) as i32;
        let mut trame = vec![taille as u8 + 2, 0x61, ident];
        for c in colonne..colonne + taille.div_ceil(2) {
            // L'écart est pris au plus court : juste pour les mots signés ou non.
            let ecart = i32::from(apres[c].wrapping_sub(avant[c]) as i16);
            let mot = avant[c].wrapping_add((ecart * fraction / 1000) as u16);
            if taille == 1 {
                trame.push(mot as u8);
            } else {
                trame.extend(mot.to_be_bytes());
            }
        }
        trame.push(somme_controle(&trame));
        Some(trame)
    }

    fn ecoule_ms(&self) -> u64 {
        DEPART_S * 1000 + self.debut.elapsed().as_millis() as u64
    }
}

impl PortK for Rejeu {
    fn ecrire(&mut self, octets: &[u8]) {
        // La ligne K-line écrit une trame entière à la fois.
        if let [0x02, 0x21, ident, _] = *octets
            && let Some(reponse) = self.reponse(ident, self.ecoule_ms())
        {
            sleep(Duration::from_millis(REPONSE_MS));
            self.attente.extend_from_slice(octets); // écho
            self.attente.extend(reponse);
            return;
        }
        self.simule.ecrire(octets);
    }

    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        if self.attente.is_empty() {
            return self.simule.lire(tampon);
        }
        let n = tampon.len().min(self.attente.len());
        tampon[..n].copy_from_slice(&self.attente[..n]);
        self.attente.drain(..n);
        n
    }

    fn vider_entree(&mut self) {
        self.attente.clear();
        self.simule.vider_entree();
    }

    fn ligne_basse(&mut self, basse: bool) {
        self.simule.ligne_basse(basse);
    }

    fn attendre_ms(&mut self, ms: u32) {
        sleep(Duration::from_millis(ms.min(300).into()));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use td5_protocole::simulateur::{CLE, SEED};
    use td5_protocole::{LigneK, Session, donnees};

    #[test]
    fn chaque_ligne_est_complete() {
        let colonnes: usize = LECTURES.iter().map(|(_, t)| t.div_ceil(2)).sum();
        let rejeu = Rejeu::new();
        assert!(rejeu.lignes.len() > 600);
        assert!(rejeu.lignes.iter().all(|l| l.len() == colonnes));
    }

    #[test]
    fn toutes_les_mesures_se_decodent() {
        let mut session = Session::new(LigneK::new(Rejeu::new()));
        session
            .ouvrir(|seed| if seed == SEED { CLE } else { 0 })
            .unwrap();
        for requete in donnees::requetes() {
            let reponse = session.lire(&requete).unwrap();
            for m in donnees::mesures_de(&requete) {
                assert!(m.decoder(reponse.octets()).is_some(), "{}", m.ident);
            }
        }
    }

    #[test]
    fn le_vehicule_roule_puis_le_trajet_reprend() {
        let rejeu = Rejeu::new();
        let vitesse = |s: u64| {
            donnees::mesure("vitesse")
                .unwrap()
                .decoder(&rejeu.reponse(0x0D, s * 1000).unwrap())
                .unwrap()
        };
        let duree = rejeu.lignes.len() as u64;
        assert!((0..duree).map(vitesse).fold(0.0, f32::max) > 80.0);
        assert!((DEPART_S..DEPART_S + 30).any(|s| vitesse(s) > 10.0));
        assert_eq!(
            rejeu.reponse(0x0D, 200_000),
            rejeu.reponse(0x0D, 200_000 + duree * 1000)
        );
    }
}
