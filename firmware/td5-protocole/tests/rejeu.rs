// SPDX-License-Identifier: GPL-3.0-or-later
//! Rejeu des traces de `traces/exemples/` : la bibliothèque doit émettre
//! exactement les trames enregistrées et accepter chaque réponse.

use std::collections::VecDeque;
use std::fs;
use std::path::{Path, PathBuf};

use td5_protocole::donnees::LECTURES;
use td5_protocole::trames::somme_controle;
use td5_protocole::{Erreur, LigneK, PortK, Session};

fn depuis_hex(texte: &str) -> Vec<u8> {
    texte
        .split_whitespace()
        .map(|o| u8::from_str_radix(o, 16).expect("octet hexadécimal"))
        .collect()
}

/// Échange enregistré : requête émise et réponse reçue.
struct Echange {
    tx: Vec<u8>,
    rx: Option<Vec<u8>>,
}

fn charger(chemin: &Path) -> Vec<Echange> {
    let texte = fs::read_to_string(chemin).expect("trace lisible");
    let mut lignes = texte.lines().filter(|l| !l.trim().is_empty());
    let meta: serde_json::Value = serde_json::from_str(lignes.next().expect("ligne meta")).unwrap();
    assert_eq!(
        meta["meta"],
        true,
        "{}: la première ligne doit être meta",
        chemin.display()
    );

    let mut echanges: Vec<Echange> = Vec::new();
    for ligne in lignes {
        let objet: serde_json::Value = serde_json::from_str(ligne).unwrap();
        let hex = depuis_hex(objet["hex"].as_str().unwrap());
        match objet["sens"].as_str().unwrap() {
            "tx" => echanges.push(Echange { tx: hex, rx: None }),
            "rx" => echanges.last_mut().expect("réponse sans requête").rx = Some(hex),
            "erreur" => panic!(
                "{}: le rejeu des traces avec erreurs n'est pas encore pris en charge",
                chemin.display()
            ),
            _ => {}
        }
    }
    echanges
}

/// Port qui rejoue une trace : il vérifie chaque trame écrite et renvoie
/// l'écho puis la réponse enregistrée.
struct PortRejeu {
    attendus: VecDeque<Echange>,
    entree: VecDeque<u8>,
    ecarts: Vec<String>,
    impulsions: usize,
}

impl PortRejeu {
    fn new(echanges: Vec<Echange>) -> Self {
        Self {
            attendus: echanges.into(),
            entree: VecDeque::new(),
            ecarts: Vec::new(),
            impulsions: 0,
        }
    }
}

impl PortK for PortRejeu {
    fn ecrire(&mut self, octets: &[u8]) {
        self.entree.extend(octets); // écho
        match self.attendus.pop_front() {
            Some(echange) if echange.tx == octets => {
                if let Some(rx) = echange.rx {
                    self.entree.extend(rx);
                }
            }
            Some(echange) => self
                .ecarts
                .push(format!("émis {octets:02X?}, attendu {:02X?}", echange.tx)),
            None => self
                .ecarts
                .push(format!("émis {octets:02X?} après la fin de la trace")),
        }
    }

    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        let n = tampon.len().min(self.entree.len());
        for (case, octet) in tampon.iter_mut().zip(self.entree.drain(..n)) {
            *case = octet;
        }
        n
    }

    fn vider_entree(&mut self) {
        self.entree.clear();
    }

    fn ligne_basse(&mut self, basse: bool) {
        if basse {
            self.impulsions += 1;
        }
    }

    fn attendre_ms(&mut self, _ms: u32) {}
}

fn traces_exemples() -> Vec<PathBuf> {
    let dossier = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../traces/exemples");
    let mut traces: Vec<PathBuf> = fs::read_dir(&dossier)
        .expect("dossier traces/exemples")
        .map(|e| e.unwrap().path())
        .filter(|p| p.extension().is_some_and(|x| x == "jsonl"))
        .collect();
    traces.sort();
    traces
}

/// Rejoue une trace : ouverture de session puis chaque lecture dans l'ordre enregistré.
/// Renvoie les valeurs décodées.
fn rejouer(chemin: &Path) -> Vec<(&'static str, f32)> {
    let echanges = charger(chemin);
    let envoi_cle = echanges
        .iter()
        .find(|e| e.tx.starts_with(&[0x04, 0x27, 0x02]))
        .expect("la trace contient un envoi de clé");
    let cle = u16::from_be_bytes([envoi_cle.tx[3], envoi_cle.tx[4]]);

    let mut session = Session::new(LigneK::new(PortRejeu::new(echanges)));
    session
        .ouvrir(|_seed| cle)
        .unwrap_or_else(|e| panic!("{}: ouverture : {e}", chemin.display()));

    let mut valeurs = Vec::new();
    while let Some(suivant) = session.ligne.port.attendus.front() {
        let requete = &suivant.tx[..suivant.tx.len() - 1];
        let lecture = LECTURES
            .iter()
            .find(|l| l.requete == requete)
            .unwrap_or_else(|| {
                panic!(
                    "{}: requête {requete:02X?} non prise en charge",
                    chemin.display()
                )
            });
        let valeur = session
            .lire(lecture)
            .unwrap_or_else(|e| panic!("{}: {} : {e}", chemin.display(), lecture.nom));
        valeurs.push((lecture.nom, valeur));
    }

    let port = &session.ligne.port;
    assert!(
        port.ecarts.is_empty(),
        "{}: {:#?}",
        chemin.display(),
        port.ecarts
    );
    assert_eq!(port.impulsions, 1, "une seule initialisation rapide");
    valeurs
}

#[test]
fn toutes_les_traces_exemples_sont_reproduites() {
    let traces = traces_exemples();
    assert!(!traces.is_empty());
    for trace in traces {
        rejouer(&trace);
    }
}

#[test]
fn trace_emulateur_valeurs_decodees() {
    let chemin = Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../traces/exemples/simulateur-emulateur.jsonl");
    let valeurs = rejouer(&chemin);
    assert_eq!(valeurs.len(), 6);
    for (nom, valeur) in valeurs {
        let attendu = match nom {
            "Régime" => 749.0,
            "Batterie" => 13.929,
            "Liquide" => 28.9,
            _ => unreachable!(),
        };
        assert!((valeur - attendu).abs() < 1e-3, "{nom} : {valeur}");
    }
}

// --- cas d'erreur, avec un port scripté -------------------------------------

/// Port qui renvoie l'écho (éventuellement faussé) puis une réponse fixe.
struct PortScript {
    reponse: Vec<u8>,
    fausser_echo: bool,
    ecrit: Vec<u8>,
    entree: VecDeque<u8>,
}

impl PortScript {
    fn new(reponse: &[u8]) -> Self {
        Self {
            reponse: reponse.to_vec(),
            fausser_echo: false,
            ecrit: Vec::new(),
            entree: VecDeque::new(),
        }
    }
}

impl PortK for PortScript {
    fn ecrire(&mut self, octets: &[u8]) {
        self.ecrit.extend(octets);
        self.entree.extend(octets);
        if self.fausser_echo {
            *self.entree.front_mut().unwrap() ^= 0xFF;
        }
        self.entree.extend(&self.reponse);
    }
    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        let n = tampon.len().min(self.entree.len());
        for (case, octet) in tampon.iter_mut().zip(self.entree.drain(..n)) {
            *case = octet;
        }
        n
    }
    fn vider_entree(&mut self) {
        self.entree.clear();
    }
    fn ligne_basse(&mut self, _basse: bool) {}
    fn attendre_ms(&mut self, _ms: u32) {}
}

fn avec_somme(octets: &[u8]) -> Vec<u8> {
    let mut v = octets.to_vec();
    v.push(somme_controle(octets));
    v
}

#[test]
fn trame_interdite_jamais_ecrite() {
    let mut ligne = LigneK::new(PortScript::new(&[]));
    assert_eq!(
        ligne.echanger(&[0x02, 0x21, 0x02]).unwrap_err(),
        Erreur::TrameInterdite
    );
    assert!(ligne.port.ecrit.is_empty());
}

#[test]
fn reponse_negative() {
    let mut ligne = LigneK::new(PortScript::new(&avec_somme(&[0x03, 0x7F, 0x27, 0x35])));
    assert_eq!(
        ligne.echanger(&[0x02, 0x27, 0x01]).unwrap_err(),
        Erreur::ReponseNegative {
            service: 0x27,
            code: 0x35
        }
    );
}

#[test]
fn echo_incorrect() {
    let mut port = PortScript::new(&avec_somme(&[0x04, 0x61, 0x09, 0x02, 0xED]));
    port.fausser_echo = true;
    assert_eq!(
        LigneK::new(port).echanger(&[0x02, 0x21, 0x09]).unwrap_err(),
        Erreur::EchoIncorrect
    );
}

#[test]
fn pas_de_reponse() {
    assert_eq!(
        LigneK::new(PortScript::new(&[]))
            .echanger(&[0x02, 0x21, 0x09])
            .unwrap_err(),
        Erreur::PasDeReponse
    );
}

#[test]
fn reponse_incomplete() {
    let port = PortScript::new(&[0x04, 0x61, 0x09]);
    assert_eq!(
        LigneK::new(port).echanger(&[0x02, 0x21, 0x09]).unwrap_err(),
        Erreur::ReponseIncomplete
    );
}

#[test]
fn somme_fausse() {
    let port = PortScript::new(&[0x04, 0x61, 0x09, 0x02, 0xED, 0x00]);
    assert_eq!(
        LigneK::new(port).echanger(&[0x02, 0x21, 0x09]).unwrap_err(),
        Erreur::SommeFausse
    );
}

#[test]
fn service_inattendu() {
    let port = PortScript::new(&avec_somme(&[0x04, 0x61, 0x10, 0x36, 0x69]));
    assert_eq!(
        LigneK::new(port).echanger(&[0x02, 0x27, 0x01]).unwrap_err(),
        Erreur::ServiceInattendu
    );
}

#[test]
fn reponse_valide() {
    let attendu = avec_somme(&[0x04, 0x61, 0x09, 0x02, 0xED]);
    let mut ligne = LigneK::new(PortScript::new(&attendu));
    assert_eq!(
        ligne.echanger(&[0x02, 0x21, 0x09]).unwrap().octets(),
        attendu.as_slice()
    );
}
