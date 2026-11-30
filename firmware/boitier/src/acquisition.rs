// SPDX-License-Identifier: GPL-3.0-or-later
//! Acquisition : ouvre la session, lit en continu et met à jour l'état partagé.
//!
//! Source actuelle : le calculateur simulé de td5-protocole. Le pilote UART de
//! la K-line le remplacera quand la carte sera disponible ; il devra alors
//! fournir le générateur de clé (hors du dépôt, voir LICENCES-TIERS.md).

use alloc::string::ToString;
use alloc::vec;
use alloc::vec::Vec;

use embassy_time::{Duration, Instant, Timer};
use log::{info, warn};
use td5_protocole::simulateur::{CLE, PortSimule, SEED};
use td5_protocole::{Erreur, LigneK, Session, donnees};

use crate::horloge::maintenant_ms;
use crate::partage::{self, Evenement, LectureDefauts, Mesures, Session as EtatSession};

pub const SOURCE: &str = "simulateur (emulateur)";
const INTERVALLE: Duration = Duration::from_millis(500);
const PERIODE_DEFAUTS: Duration = Duration::from_secs(10);
const DELAI_REOUVERTURE: Duration = Duration::from_secs(2);
const MAX_ERREURS: u32 = 5;

fn changer(session: EtatSession, erreur: Option<Erreur>) {
    partage::modifier(|p| {
        p.etat.session = session;
        p.etat.erreur = erreur.map(|e| e.to_string());
        p.etat.depuis_ms = maintenant_ms();
    });
    partage::publier(Evenement::Etat);
}

#[embassy_executor::task]
pub async fn acquisition() -> ! {
    partage::modifier(|p| p.etat.source = SOURCE);
    let mut session = Session::new(LigneK::new(PortSimule::new()));
    let nombre_mesures = donnees::mesures().count();

    loop {
        changer(EtatSession::Ouverture, None);
        if let Err(e) = session.ouvrir(|seed| if seed == SEED { CLE } else { 0 }) {
            warn!("ouverture de session impossible : {e}");
            changer(EtatSession::Erreur, Some(e));
            Timer::after(DELAI_REOUVERTURE).await;
            continue;
        }
        info!("session ouverte");
        changer(EtatSession::Ouverte, None);

        let mut prochains_defauts = Instant::now();
        let mut erreurs_suivies = 0;
        'session: loop {
            let debut = Instant::now();

            if debut >= prochains_defauts {
                prochains_defauts = debut + PERIODE_DEFAUTS;
                let lecture = match session.lire_defauts() {
                    Ok(carte) => Some(LectureDefauts {
                        t_ms: maintenant_ms(),
                        disponible: true,
                        erreur: None,
                        defauts: carte.defauts().collect(),
                    }),
                    Err(e @ Erreur::ReponseNegative { .. }) => Some(LectureDefauts {
                        t_ms: maintenant_ms(),
                        disponible: false,
                        erreur: Some(e.to_string()),
                        defauts: Vec::new(),
                    }),
                    Err(e) => {
                        warn!("lecture des défauts : {e}");
                        None
                    }
                };
                if let Some(lecture) = lecture {
                    partage::modifier(|p| p.defauts = Some(lecture));
                    partage::publier(Evenement::Defauts);
                }
            }

            let mut valeurs = vec![None; nombre_mesures];
            for requete in donnees::requetes() {
                match session.lire(&requete) {
                    Ok(reponse) => {
                        erreurs_suivies = 0;
                        for (i, mesure) in donnees::mesures().enumerate() {
                            if mesure.requete == requete {
                                valeurs[i] = mesure.decoder(reponse.octets());
                            }
                        }
                    }
                    Err(Erreur::ReponseNegative { .. }) => {} // requête refusée : mesures vides
                    Err(e) => {
                        erreurs_suivies += 1;
                        partage::modifier(|p| p.etat.erreurs += 1);
                        if erreurs_suivies >= MAX_ERREURS {
                            warn!("session perdue : {e}");
                            changer(EtatSession::Erreur, Some(e));
                            Timer::after(DELAI_REOUVERTURE).await;
                            break 'session;
                        }
                    }
                }
                Timer::after(Duration::from_millis(1)).await; // laisse tourner le réseau
            }

            partage::modifier(|p| {
                p.etat.cycles += 1;
                p.mesures = Some(Mesures { t_ms: maintenant_ms(), cycle: p.etat.cycles, erreurs: p.etat.erreurs, valeurs });
            });
            partage::publier(Evenement::Mesures);

            let ecoule = debut.elapsed();
            if ecoule < INTERVALLE {
                Timer::after(INTERVALLE - ecoule).await;
            }
        }
    }
}
