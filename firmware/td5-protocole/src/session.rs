// SPDX-License-Identifier: GPL-3.0-or-later
//! Ouverture d'une session de diagnostic en lecture seule.
//!
//! Séquence (docs/protocole-td5.md) : initialisation rapide,
//! StartCommunication, StartDiagnosticSession, demande de seed, envoi de la clé.

use crate::defauts::CarteDefauts;
use crate::donnees::Lecture;
use crate::ligne_k::{Erreur, Journal, LigneK, PortK};
use crate::liste_blanche;

/// Pause entre les étapes de l'ouverture, valeur d'Ekaitza_Itzali (main.py).
pub const DELAI_ETAPES_MS: u32 = 100;

pub struct Session<P: PortK, J: Journal> {
    pub ligne: LigneK<P, J>,
    seed: Option<u16>,
}

impl<P: PortK, J: Journal> Session<P, J> {
    pub fn new(ligne: LigneK<P, J>) -> Self {
        Self { ligne, seed: None }
    }

    /// Dernier seed reçu du calculateur.
    pub fn seed(&self) -> Option<u16> {
        self.seed
    }

    /// Ouvre la session. `generer_cle` calcule la clé à partir du seed :
    /// l'algorithme n'est pas fourni par cette bibliothèque.
    pub fn ouvrir(&mut self, generer_cle: impl FnOnce(u16) -> u16) -> Result<(), Erreur> {
        self.seed = None;
        self.ligne.init_rapide();
        self.ligne.echanger(liste_blanche::START_COMMUNICATION)?;
        self.ligne.port.attendre_ms(DELAI_ETAPES_MS);
        self.ligne
            .echanger(liste_blanche::START_DIAGNOSTIC_SESSION)?;
        self.ligne.port.attendre_ms(DELAI_ETAPES_MS);
        // 04 67 01 ss ss cs
        let reponse = self.ligne.echanger(liste_blanche::DEMANDE_SEED)?;
        let o = reponse.octets();
        if o.len() < 6 {
            return Err(Erreur::ReponseInvalide);
        }
        let seed = u16::from_be_bytes([o[3], o[4]]);
        self.seed = Some(seed);
        self.ligne.port.attendre_ms(DELAI_ETAPES_MS);
        self.ligne
            .echanger(&liste_blanche::trame_envoi_cle(generer_cle(seed)))?;
        self.ligne.journal.info("session ouverte");
        Ok(())
    }

    /// Effectue une lecture de [`crate::donnees::LECTURES`] et renvoie la valeur décodée.
    pub fn lire(&mut self, lecture: &Lecture) -> Result<f32, Erreur> {
        let reponse = self.ligne.echanger(lecture.requete)?;
        (lecture.decoder)(reponse.octets()).ok_or(Erreur::ReponseInvalide)
    }

    /// Lit la carte des défauts (`02 21 3B`).
    pub fn lire_defauts(&mut self) -> Result<CarteDefauts, Erreur> {
        let reponse = self.ligne.echanger(liste_blanche::LECTURE_DEFAUTS)?;
        CarteDefauts::depuis_reponse(reponse.octets()).ok_or(Erreur::ReponseInvalide)
    }
}
