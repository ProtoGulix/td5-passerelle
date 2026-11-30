// SPDX-License-Identifier: GPL-3.0-or-later
//! État partagé entre l'acquisition et le serveur HTTP, et son JSON (docs/api.md).

use alloc::string::String;
use alloc::vec::Vec;
use core::cell::RefCell;
use core::fmt::Write;

use embassy_sync::blocking_mutex::Mutex;
use embassy_sync::blocking_mutex::raw::CriticalSectionRawMutex;
use embassy_sync::pubsub::PubSubChannel;
use td5_protocole::defauts::{Defaut, Etat as EtatDefaut};
use td5_protocole::donnees;

use crate::horloge;

pub const VERSION_API: &str = "1";
/// Nombre maximal de clients du flux d'événements en même temps.
pub const ABONNES: usize = 4;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Session {
    Fermee,
    Ouverture,
    Ouverte,
    Erreur,
}

impl Session {
    fn texte(self) -> &'static str {
        match self {
            Session::Fermee => "fermee",
            Session::Ouverture => "ouverture",
            Session::Ouverte => "ouverte",
            Session::Erreur => "erreur",
        }
    }
}

pub struct Etat {
    pub session: Session,
    pub erreur: Option<String>,
    pub source: &'static str,
    pub cycles: u32,
    pub erreurs: u32,
    pub depuis_ms: u64,
}

pub struct Mesures {
    pub t_ms: u64,
    pub cycle: u32,
    pub erreurs: u32,
    /// Une valeur par mesure de `donnees::mesures()`, dans le même ordre.
    pub valeurs: Vec<Option<f32>>,
}

pub struct LectureDefauts {
    pub t_ms: u64,
    pub disponible: bool,
    pub erreur: Option<String>,
    pub defauts: Vec<Defaut>,
}

pub struct Partage {
    pub etat: Etat,
    pub mesures: Option<Mesures>,
    pub defauts: Option<LectureDefauts>,
}

pub static PARTAGE: Mutex<CriticalSectionRawMutex, RefCell<Partage>> = Mutex::new(RefCell::new(Partage {
    etat: Etat { session: Session::Fermee, erreur: None, source: "", cycles: 0, erreurs: 0, depuis_ms: 0 },
    mesures: None,
    defauts: None,
}));

/// Événements diffusés aux clients du flux ; le contenu est relu dans `PARTAGE`.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Evenement {
    Etat,
    Mesures,
    Defauts,
}

pub static EVENEMENTS: PubSubChannel<CriticalSectionRawMutex, Evenement, 8, ABONNES, 1> = PubSubChannel::new();

pub fn modifier<R>(f: impl FnOnce(&mut Partage) -> R) -> R {
    PARTAGE.lock(|p| f(&mut p.borrow_mut()))
}

pub fn publier(evenement: Evenement) {
    EVENEMENTS.immediate_publisher().publish_immediate(evenement);
}

// --- JSON ------------------------------------------------------------------

fn chaine(sortie: &mut String, texte: &str) {
    sortie.push('"');
    for c in texte.chars() {
        match c {
            '"' => sortie.push_str("\\\""),
            '\\' => sortie.push_str("\\\\"),
            c if (c as u32) < 0x20 => {
                let _ = write!(sortie, "\\u{:04x}", c as u32);
            }
            c => sortie.push(c),
        }
    }
    sortie.push('"');
}

fn chaine_ou_null(sortie: &mut String, texte: Option<&str>) {
    match texte {
        Some(t) if !t.is_empty() => chaine(sortie, t),
        _ => sortie.push_str("null"),
    }
}

/// Nombre arrondi à 3 décimales, sans zéros inutiles, ou `null`.
fn nombre(sortie: &mut String, valeur: Option<f32>) {
    match valeur {
        Some(v) if v.is_finite() => {
            let mut texte = String::new();
            let _ = write!(texte, "{v:.3}");
            let texte = texte.trim_end_matches('0').trim_end_matches('.');
            sortie.push_str(if texte == "-0" { "0" } else { texte });
        }
        _ => sortie.push_str("null"),
    }
}

pub fn etat_json(p: &Partage) -> String {
    let e = &p.etat;
    let mut s = String::new();
    let _ = write!(s, "{{\"version\": \"{VERSION_API}\", \"session\": \"{}\", \"erreur\": ", e.session.texte());
    chaine_ou_null(&mut s, e.erreur.as_deref());
    s.push_str(", \"source\": ");
    chaine(&mut s, e.source);
    let _ = write!(s, ", \"ecu\": null, \"cycles\": {}, \"erreurs\": {}, \"depuis\": \"{}\"}}", e.cycles, e.erreurs, horloge::iso(e.depuis_ms));
    s
}

pub fn mesures_json(p: &Partage) -> String {
    let Some(m) = &p.mesures else { return String::from("null") };
    let mut s = String::new();
    let _ = write!(s, "{{\"t\": \"{}\", \"cycle\": {}, \"erreurs\": {}, \"valeurs\": {{", horloge::iso(m.t_ms), m.cycle, m.erreurs);
    for (i, (mesure, valeur)) in donnees::mesures().zip(m.valeurs.iter()).enumerate() {
        if i > 0 {
            s.push_str(", ");
        }
        chaine(&mut s, mesure.ident);
        s.push_str(": {\"nom\": ");
        chaine(&mut s, mesure.nom);
        s.push_str(", \"valeur\": ");
        nombre(&mut s, *valeur);
        s.push_str(", \"unite\": ");
        chaine(&mut s, mesure.unite);
        s.push('}');
    }
    s.push_str("}}");
    s
}

pub fn defauts_json(p: &Partage) -> String {
    let Some(d) = &p.defauts else { return String::from("null") };
    let mut s = String::new();
    let _ = write!(s, "{{\"t\": \"{}\", \"disponible\": {}, \"erreur\": ", horloge::iso(d.t_ms), d.disponible);
    chaine_ou_null(&mut s, d.erreur.as_deref());
    s.push_str(", \"defauts\": [");
    for (i, defaut) in d.defauts.iter().enumerate() {
        if i > 0 {
            s.push_str(", ");
        }
        let etat = match defaut.etat {
            EtatDefaut::Memorise => "memorise",
            EtatDefaut::Present => "present",
            EtatDefaut::Inconnu => "inconnu",
        };
        let _ = write!(s, "{{\"code\": \"{:02}-{}\", \"etat\": \"{etat}\", \"libelle\": ", defaut.octet, defaut.bit);
        chaine_ou_null(&mut s, defaut.libelle);
        s.push_str(", \"a_verifier\": ");
        chaine_ou_null(&mut s, Some(defaut.a_verifier));
        s.push('}');
    }
    s.push_str("]}");
    s
}

pub fn definitions_json() -> String {
    let mut s = String::new();
    let _ = write!(s, "{{\"version\": \"{VERSION_API}\", \"mesures\": [");
    for (i, m) in donnees::mesures().enumerate() {
        if i > 0 {
            s.push_str(", ");
        }
        s.push_str("{\"ident\": ");
        chaine(&mut s, m.ident);
        s.push_str(", \"nom\": ");
        chaine(&mut s, m.nom);
        s.push_str(", \"unite\": ");
        chaine(&mut s, m.unite);
        let _ = write!(s, ", \"decimales\": {}, \"a_verifier\": ", m.decimales);
        chaine_ou_null(&mut s, Some(m.a_verifier));
        s.push('}');
    }
    s.push_str("]}");
    s
}
