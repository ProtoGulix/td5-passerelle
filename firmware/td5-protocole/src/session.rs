// SPDX-License-Identifier: GPL-3.0-or-later
//! Ouverture d'une session de diagnostic en lecture seule.
//!
//! Séquence (docs/protocole-td5.md) : initialisation rapide,
//! StartCommunication, StartDiagnosticSession, demande de seed, envoi de la clé.

use crate::defauts::CarteDefauts;
use crate::identite::Identite;
use crate::ligne_k::{Erreur, Journal, LigneK, PortK, Reponse};
use crate::liste_blanche;

/// Pause entre les étapes de l'ouverture, valeur d'Ekaitza_Itzali (main.py).
pub const DELAI_ETAPES_MS: u32 = 100;
/// Pause avant chaque trame de fermeture (P3 minimal d'ISO 14230 : 55 ms). Envoyé
/// 14 ms après une réponse, `01 20` est resté sans réponse sur un NNN.
pub const DELAI_FERMETURE_MS: u32 = 60;

/// Données d'une réponse à la lecture mémoire : `00 LL 63 …` ou `LL 63 …`.
pub fn donnees_memoire(reponse: &[u8]) -> Option<&[u8]> {
    let debut = if reponse.first() == Some(&0) { 3 } else { 2 };
    reponse.get(debut..reponse.len().checked_sub(1)?)
}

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

    /// Ferme la session. Un refus ou une absence de réponse sont sans conséquence
    /// (ils restent dans la trace) : rien ne dit qu'une session était ouverte.
    pub fn fermer(&mut self) {
        self.ligne.port.attendre_ms(DELAI_FERMETURE_MS);
        let _ = self.ligne.echanger(liste_blanche::STOP_DIAGNOSTIC_SESSION);
        self.ligne.port.attendre_ms(DELAI_FERMETURE_MS);
        let _ = self.ligne.echanger(liste_blanche::STOP_COMMUNICATION);
    }

    /// Envoie une requête de lecture de [`crate::donnees::requetes`] et renvoie la
    /// réponse, à décoder avec [`crate::donnees::mesures_de`].
    pub fn lire(&mut self, requete: &[u8]) -> Result<Reponse, Erreur> {
        self.ligne.echanger(requete)
    }

    /// Lit le nom de la cartographie annoncé par le calculateur (`02 21 32`).
    pub fn lire_identite(&mut self) -> Result<Identite, Erreur> {
        let reponse = self.ligne.echanger(liste_blanche::LECTURE_CARTO)?;
        Identite::depuis_reponse(reponse.octets()).ok_or(Erreur::ReponseInvalide)
    }

    /// Lit `taille` octets de la mémoire flash (`05 23`). Les données sont
    /// renvoyées par [`donnees_memoire`].
    pub fn lire_memoire(&mut self, adresse: u32, taille: u8) -> Result<Reponse, Erreur> {
        let trame =
            liste_blanche::trame_lecture_memoire(adresse, taille).ok_or(Erreur::TrameInterdite)?;
        let reponse = self.ligne.echanger(&trame)?;
        match donnees_memoire(reponse.octets()) {
            Some(d) if d.len() == usize::from(taille) => Ok(reponse),
            _ => Err(Erreur::ReponseInvalide),
        }
    }

    /// Efface les défauts mémorisés. `_lus` est la carte lue juste avant :
    /// l'appelant l'a enregistrée (S-03). Seule une relecture dit ce qui a
    /// été effacé.
    #[cfg(feature = "effacement")]
    pub fn effacer_defauts(&mut self, _lus: &CarteDefauts) -> Result<(), Erreur> {
        let reponse = self.ligne.effacer_defauts()?;
        match reponse.octets() {
            [0x02, 0x71, 0xDD, _] => Ok(()),
            _ => Err(Erreur::ReponseInvalide),
        }
    }

    /// Fait afficher environ 3 000 tr/min au compte-tours pendant environ 0,5 s
    /// (`30 B7 FF`). L'appelant a vérifié que le moteur est arrêté.
    #[cfg(feature = "actionneurs")]
    pub fn tester_compte_tours(&mut self) -> Result<(), Erreur> {
        let reponse = self.ligne.tester_compte_tours()?;
        match reponse.octets() {
            [0x02, 0x70, 0xB7, _] => Ok(()),
            _ => Err(Erreur::ReponseInvalide),
        }
    }

    /// Force un actionneur (`30 id FF`). Le calculateur le relâche seul après
    /// une courte temporisation. L'appelant a vérifié que le moteur est arrêté.
    #[cfg(feature = "actionneurs")]
    pub fn commander_organe(&mut self, id: u8) -> Result<(), Erreur> {
        let reponse = self.ligne.commander_organe(id)?;
        match reponse.octets() {
            [0x02, 0x70, r, _] if *r == id => Ok(()),
            _ => Err(Erreur::ReponseInvalide),
        }
    }

    /// Une impulsion sur l'injecteur `n` (`31 C2 n`).
    #[cfg(feature = "actionneurs")]
    pub fn impulsion_injecteur(&mut self, n: u8) -> Result<(), Erreur> {
        let reponse = self.ligne.impulsion_injecteur(n)?;
        match reponse.octets() {
            [0x02, 0x71, 0xC2, _] => Ok(()),
            _ => Err(Erreur::ReponseInvalide),
        }
    }

    /// Lit la carte des défauts (`02 21 3B`).
    pub fn lire_defauts(&mut self) -> Result<CarteDefauts, Erreur> {
        let reponse = self.ligne.echanger(liste_blanche::LECTURE_DEFAUTS)?;
        CarteDefauts::depuis_reponse(reponse.octets()).ok_or(Erreur::ReponseInvalide)
    }
}
