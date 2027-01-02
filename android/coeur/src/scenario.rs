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
use td5_protocole::defauts::TAILLE_CARTE;
use td5_protocole::liste_blanche::EFFACEMENT_DEFAUTS;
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

/// Défauts simulés, `(octet, bit)` : 23, dont les 3 derniers reviennent après
/// un effacement.
const DEFAUTS: [(usize, u8); 23] = [
    (1, 7),
    (2, 8),
    (3, 7),
    (4, 3),
    (10, 3),
    (10, 4),
    (10, 6),
    (10, 7),
    (16, 1),
    (16, 7),
    (19, 7),
    (20, 5),
    (21, 2),
    (24, 8),
    (31, 1),
    (31, 2),
    (31, 3),
    (31, 4),
    (31, 5),
    (26, 6),
    (14, 3),
    (14, 4),
    (22, 1),
];
const REVIENNENT: usize = 3;

pub struct Rejeu {
    simule: PortSimule,
    lignes: Vec<Vec<u16>>,
    debut: Instant,
    /// Réponse à une mesure pas encore lue (écho compris).
    attente: Vec<u8>,
    /// Moteur arrêté, à ce régime, au lieu du trajet rejoué.
    regime_fige: Option<u8>,
    efface: bool,
    refuse: bool,
    /// Lectures du régime à laisser sans réponse.
    silences: u32,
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
            regime_fige: None,
            efface: false,
            refuse: false,
            silences: 0,
        }
    }

    /// Calculateur à l'atelier, pour les défauts : moteur arrêté (`regime` à 0),
    /// `efface` après un premier effacement.
    pub fn atelier(regime: u8, efface: bool) -> Self {
        Self {
            regime_fige: Some(regime),
            efface,
            ..Self::new()
        }
    }

    pub fn refuser_effacement(&mut self) {
        self.refuse = true;
    }

    pub fn taire_regime(&mut self, fois: u32) {
        self.silences = fois;
    }

    /// Options, contacteurs au repos et test du compte-tours. Valeurs inventées.
    fn direct_repond(trame: &[u8]) -> Option<Vec<u8>> {
        let mut reponse = match *trame {
            // Compte-tours et embrayage (bits 24, 27), climatisation (bit 16).
            [0x02, 0x21, 0x20, _] => vec![0x06, 0x61, 0x20, 0x09, 0x01, 0x00, 0x00],
            [0x02, 0x21, 0x1E, _] => vec![0x04, 0x61, 0x1E, 0x03, 0x82],
            [0x03, 0x30, 0xB7, 0xFF, _] => vec![0x02, 0x70, 0xB7],
            [0x03, 0x30, id, 0xFF, _] => vec![0x02, 0x70, id],
            [0x03, 0x31, 0xC2, _, _] => vec![0x02, 0x71, 0xC2],
            // VIN inventé, et antidémarrage à l'état stable.
            [0x02, 0x1A, 0x87, _] => {
                let mut r = vec![0x10, 0x5A, 0x87];
                r.extend(b"SALEXEMPLE0\x00\x00\x00");
                r
            }
            [0x02, 0x21, 0x24, _] => vec![0x03, 0x61, 0x24, 0x02],
            // Temps de charge (l'injecteur 4 « trop long ») et secondes depuis le contact.
            [0x05, 0x23, 0x00, 0x0D, 0xAA, 0x0A, _] => {
                let mut r = vec![0x0B, 0x63];
                for v in [342u16, 338, 351, 461, 340] {
                    r.extend(v.to_be_bytes());
                }
                r
            }
            [0x05, 0x23, 0x00, 0x0F, 0x5C, 0x04, _] => {
                let mut r = vec![0x05, 0x63];
                r.extend(754u32.to_be_bytes());
                r
            }
            // Relais principal et pompe alimentés, contact mis.
            [0x02, 0x21, 0x36, _] => vec![0x04, 0x61, 0x36, 0x00, 0x05],
            [0x02, 0x21, 0x43, _] => {
                let mut r = vec![0x22, 0x61, 0x43];
                for voie in 0u16..16 {
                    r.extend((200 + voie * 40).to_be_bytes());
                }
                r
            }
            _ => return None,
        };
        reponse.push(somme_controle(&reponse));
        Some(reponse)
    }

    /// Réponse aux requêtes de défauts et au régime figé.
    fn atelier_repond(&mut self, trame: &[u8]) -> Option<Vec<u8>> {
        let mut reponse = match *trame {
            [0x02, 0x21, 0x3B, _] => {
                let mut r = vec![TAILLE_CARTE as u8 + 2, 0x61, 0x3B];
                r.resize(3 + TAILLE_CARTE, 0);
                let depuis = if self.efface {
                    DEFAUTS.len() - REVIENNENT
                } else {
                    0
                };
                for (octet, bit) in &DEFAUTS[depuis..] {
                    r[2 + octet] |= 1 << (bit - 1);
                }
                r
            }
            [0x02, 0x21, 0x09, _] => vec![0x04, 0x61, 0x09, 0x00, self.regime_fige?],
            [ref t @ .., _] if t == EFFACEMENT_DEFAUTS => {
                if self.refuse {
                    vec![0x03, 0x7F, 0x31, 0x22]
                } else {
                    self.efface = true;
                    vec![0x02, 0x71, 0xDD]
                }
            }
            _ => return None,
        };
        reponse.push(somme_controle(&reponse));
        Some(reponse)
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
        if self.silences > 0 && matches!(octets, [0x02, 0x21, 0x09, _]) {
            self.silences -= 1;
            self.attente.extend_from_slice(octets); // écho seul
            return;
        }
        if let Some(reponse) = Self::direct_repond(octets).or_else(|| self.atelier_repond(octets)) {
            self.attente.extend_from_slice(octets); // écho
            self.attente.extend(reponse);
            return;
        }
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
