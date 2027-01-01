// SPDX-License-Identifier: GPL-3.0-or-later
//! Échange sur la K-line : initialisation rapide et requête / réponse.
//!
//! Faits de protocole utilisés (docs/protocole-td5.md) :
//!
//! * initialisation rapide 25 ms bas puis 25 ms haut (ISO 14230) ;
//! * somme de contrôle modulo 256 en dernier octet ;
//! * l'écho de la requête est relu avant la réponse ;
//! * réponse positive : service + `40` ; réponse négative : `7F <service> <code>`.

use core::fmt;

use crate::liste_blanche;
use crate::trames::{self, TAILLE_MAX};

pub const DEBIT: u32 = 10_400;
/// Ligne au repos avant l'impulsion (ISO 14230, W5).
pub const REPOS_AVANT_INIT_MS: u32 = 300;
pub const IMPULSION_BAS_MS: u32 = 25;
pub const IMPULSION_HAUT_MS: u32 = 25;
/// Délai avant chaque requête, valeur d'Ekaitza_Itzali (main.py).
pub const DELAI_ENTRE_TRAMES_MS: u32 = 10;
pub const SERVICE_REPONSE_NEGATIVE: u8 = 0x7F;

/// Accès matériel à la K-line, fourni par la plateforme (ESP32, PC, tests).
pub trait PortK {
    /// Envoie les octets sur la ligne.
    fn ecrire(&mut self, octets: &[u8]);
    /// Lit jusqu'à remplir `tampon` ou jusqu'au délai de réponse du port.
    /// Renvoie le nombre d'octets lus.
    fn lire(&mut self, tampon: &mut [u8]) -> usize;
    /// Oublie les octets reçus et non lus.
    fn vider_entree(&mut self);
    /// Force la ligne à l'état bas (`true`) ou la relâche (`false`).
    fn ligne_basse(&mut self, basse: bool);
    fn attendre_ms(&mut self, ms: u32);
}

/// Destinataire des événements d'un échange, pour enregistrer une trace.
/// Toutes les méthodes ont une implémentation vide par défaut.
pub trait Journal {
    fn tx(&mut self, _trame: &[u8], _etiquette: &'static str) {}
    fn rx(&mut self, _trame: &[u8], _etiquette: &'static str) {}
    fn info(&mut self, _message: &'static str) {}
    fn erreur(&mut self, _erreur: &Erreur, _etiquette: &'static str, _octets: &[u8]) {}
}

/// Journal qui ignore tout.
pub struct SansJournal;
impl Journal for SansJournal {}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Erreur {
    /// Trame absente de la liste blanche : rien n'a été envoyé.
    TrameInterdite,
    EchoIncorrect,
    PasDeReponse,
    /// Premier octet de la réponse inexploitable.
    ReponseInvalide,
    ReponseIncomplete,
    SommeFausse,
    ReponseNegative {
        service: u8,
        code: u8,
    },
    ServiceInattendu,
}

impl fmt::Display for Erreur {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Erreur::TrameInterdite => f.write_str("trame hors liste blanche"),
            Erreur::EchoIncorrect => f.write_str("écho incorrect"),
            Erreur::PasDeReponse => f.write_str("pas de réponse"),
            Erreur::ReponseInvalide => f.write_str("réponse invalide"),
            Erreur::ReponseIncomplete => f.write_str("réponse incomplète"),
            Erreur::SommeFausse => f.write_str("somme de contrôle fausse"),
            Erreur::ReponseNegative { service, code } => {
                write!(
                    f,
                    "réponse négative au service {service:02X}, code {code:02X}"
                )
            }
            Erreur::ServiceInattendu => f.write_str("service inattendu dans la réponse"),
        }
    }
}

/// Réponse complète du calculateur, somme de contrôle comprise et vérifiée.
#[derive(Clone, Copy)]
pub struct Reponse {
    octets: [u8; TAILLE_MAX],
    taille: usize,
}

impl Reponse {
    pub fn octets(&self) -> &[u8] {
        &self.octets[..self.taille]
    }
}

impl fmt::Debug for Reponse {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "Reponse({:02X?})", self.octets())
    }
}

pub struct LigneK<P: PortK, J: Journal = SansJournal> {
    pub port: P,
    pub journal: J,
}

impl<P: PortK> LigneK<P, SansJournal> {
    pub fn new(port: P) -> Self {
        Self {
            port,
            journal: SansJournal,
        }
    }
}

impl<P: PortK, J: Journal> LigneK<P, J> {
    pub fn avec_journal(port: P, journal: J) -> Self {
        Self { port, journal }
    }

    /// Impulsion d'initialisation rapide : 25 ms bas, 25 ms haut.
    pub fn init_rapide(&mut self) {
        self.journal.info("initialisation rapide");
        self.port.ligne_basse(false);
        self.port.attendre_ms(REPOS_AVANT_INIT_MS);
        self.port.ligne_basse(true);
        self.port.attendre_ms(IMPULSION_BAS_MS);
        self.port.ligne_basse(false);
        self.port.attendre_ms(IMPULSION_HAUT_MS);
        self.port.vider_entree();
    }

    fn echec(&mut self, erreur: Erreur, etiquette: &'static str, octets: &[u8]) -> Erreur {
        self.journal.erreur(&erreur, etiquette, octets);
        erreur
    }

    /// Envoie une requête de la liste blanche, donnée sans somme de contrôle,
    /// et renvoie la réponse complète.
    pub fn echanger(&mut self, requete: &[u8]) -> Result<Reponse, Erreur> {
        // Contrôle avant tout envoi : une trame interdite n'atteint jamais la ligne.
        let etiquette = liste_blanche::verifier(requete).ok_or(Erreur::TrameInterdite)?;
        self.emettre(requete, etiquette, 1)
    }

    /// Envoie la trame d'effacement, la seule écriture. Sa réponse peut tarder
    /// (environ 300 ms relevées) : le port est relu jusqu'à 5 fois.
    #[cfg(feature = "effacement")]
    pub(crate) fn effacer_defauts(&mut self) -> Result<Reponse, Erreur> {
        self.emettre(
            &liste_blanche::EFFACEMENT_DEFAUTS,
            "Effacement des défauts",
            5,
        )
    }

    /// Envoie la commande du test du compte-tours, une seule fois.
    #[cfg(feature = "actionneurs")]
    pub(crate) fn tester_compte_tours(&mut self) -> Result<Reponse, Erreur> {
        self.emettre(&liste_blanche::TEST_COMPTE_TOURS, "Test du compte-tours", 5)
    }

    /// `30 id FF` pour un actionneur admis, une fois.
    #[cfg(feature = "actionneurs")]
    pub(crate) fn commander_organe(&mut self, id: u8) -> Result<Reponse, Erreur> {
        let trame = liste_blanche::trame_organe(id).ok_or(Erreur::TrameInterdite)?;
        self.emettre(&trame, "Test d'organe", 5)
    }

    /// `31 C2 n`, une fois.
    #[cfg(feature = "actionneurs")]
    pub(crate) fn impulsion_injecteur(&mut self, n: u8) -> Result<Reponse, Erreur> {
        let trame = liste_blanche::trame_injecteur(n).ok_or(Erreur::TrameInterdite)?;
        self.emettre(&trame, "Impulsion sur un injecteur", 5)
    }

    fn emettre(
        &mut self,
        requete: &[u8],
        etiquette: &'static str,
        attentes: u32,
    ) -> Result<Reponse, Erreur> {
        let mut trame = [0u8; TAILLE_MAX];
        let n = trames::avec_somme(requete, &mut trame).ok_or(Erreur::TrameInterdite)?;
        let trame = &trame[..n];

        self.port.attendre_ms(DELAI_ENTRE_TRAMES_MS);
        self.port.vider_entree();
        self.port.ecrire(trame);
        self.journal.tx(trame, etiquette);

        let mut echo = [0u8; TAILLE_MAX];
        let lus = self.port.read_exact(&mut echo[..n]);
        if echo[..lus] != *trame {
            return Err(self.echec(Erreur::EchoIncorrect, etiquette, &echo[..lus]));
        }

        let mut reponse = Reponse {
            octets: [0; TAILLE_MAX],
            taille: 0,
        };
        // Le contenu de la mémoire (VIN, antidémarrage) n'entre jamais dans le
        // journal : au plus les 3 premiers octets d'une réponse à sa lecture.
        let memoire = liste_blanche::est_lecture_memoire(requete);
        // De même pour l'identification, qui porte le VIN.
        let identification = requete == liste_blanche::LECTURE_IDENTIFICATION;
        let secret = memoire || identification;
        let visibles = |n: usize| if secret { n.min(3) } else { n };

        if !(0..attentes).any(|_| self.port.read_exact(&mut reponse.octets[..1]) == 1) {
            return Err(self.echec(Erreur::PasDeReponse, etiquette, &[]));
        }
        let mut entete = 1;
        let total = if reponse.octets[0] == 0 {
            // 00, longueur, données, somme.
            entete += self.port.read_exact(&mut reponse.octets[1..2]);
            match reponse.octets[1] {
                0 => None,
                l => Some(usize::from(l) + 3),
            }
        } else {
            trames::longueur_totale(reponse.octets[0])
        };
        let total = match total {
            Some(t) if t <= TAILLE_MAX && t > entete => t,
            _ => {
                return Err(self.echec(
                    Erreur::ReponseInvalide,
                    etiquette,
                    &reponse.octets[..entete],
                ));
            }
        };
        reponse.taille = entete + self.port.read_exact(&mut reponse.octets[entete..total]);
        if reponse.taille != total {
            return Err(self.echec(
                Erreur::ReponseIncomplete,
                etiquette,
                &reponse.octets[..visibles(reponse.taille)],
            ));
        }
        if !trames::somme_valide(reponse.octets()) {
            return Err(self.echec(
                Erreur::SommeFausse,
                etiquette,
                &reponse.octets[..visibles(total)],
            ));
        }
        if secret && trames::service(reponse.octets()) != Some(SERVICE_REPONSE_NEGATIVE) {
            self.journal.info(if identification {
                "réponse d'identification, données non enregistrées"
            } else {
                "réponse de lecture mémoire, données non enregistrées"
            });
        } else {
            self.journal.rx(reponse.octets(), etiquette);
        }

        let octets = reponse.octets();
        match trames::service(octets) {
            Some(SERVICE_REPONSE_NEGATIVE) if total >= 4 => Err(Erreur::ReponseNegative {
                service: octets[total - 3],
                code: octets[total - 2],
            }),
            Some(s) if Some(s) == trames::service(trame).map(|t| t.wrapping_add(0x40)) => {
                Ok(reponse)
            }
            _ => Err(self.echec(
                Erreur::ServiceInattendu,
                etiquette,
                &reponse.octets[..visibles(total)],
            )),
        }
    }
}

/// Lecture répétée jusqu'à remplir le tampon ou ne plus rien recevoir.
trait LectureComplete {
    fn read_exact(&mut self, tampon: &mut [u8]) -> usize;
}

impl<P: PortK> LectureComplete for P {
    fn read_exact(&mut self, tampon: &mut [u8]) -> usize {
        let mut total = 0;
        while total < tampon.len() {
            let lus = self.lire(&mut tampon[total..]);
            if lus == 0 {
                break;
            }
            total += lus;
        }
        total
    }
}
