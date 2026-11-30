// SPDX-License-Identifier: GPL-3.0-or-later
//! Rejeu des traces de `traces/exemples/`.
//!
//! Chaque échange enregistré est rejoué : la bibliothèque doit émettre la même
//! trame et aboutir au même résultat, réponse acceptée ou erreur de même nature.
//! Les lignes `erreur` portent un `code` (traces/FORMAT.md) qui dit ce qui a été
//! reçu et quelle erreur est attendue.

use std::collections::VecDeque;
use std::fs;
use std::path::{Path, PathBuf};

use td5_protocole::defauts::CarteDefauts;
use td5_protocole::donnees;
use td5_protocole::liste_blanche;
use td5_protocole::trames::somme_controle;
use td5_protocole::{Erreur, LigneK, PortK, Session};

fn depuis_hex(texte: &str) -> Vec<u8> {
    texte
        .split_whitespace()
        .map(|o| u8::from_str_radix(o, 16).expect("octet hexadécimal"))
        .collect()
}

/// Ce que la trace a enregistré après une requête.
#[derive(Debug, Clone)]
enum Issue {
    /// Réponse complète acceptée par l'outil (y compris une réponse négative).
    Reponse(Vec<u8>),
    /// Erreur enregistrée : code et octets reçus.
    Erreur(String, Vec<u8>),
}

#[derive(Debug, Clone)]
struct Echange {
    tx: Vec<u8>,
    issue: Issue,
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
    let mut en_attente: Option<Vec<u8>> = None;
    for ligne in lignes {
        let objet: serde_json::Value = serde_json::from_str(ligne).unwrap();
        let hex = depuis_hex(objet["hex"].as_str().unwrap());
        match objet["sens"].as_str().unwrap() {
            "tx" => {
                assert!(
                    en_attente.is_none(),
                    "{}: requête sans issue",
                    chemin.display()
                );
                en_attente = Some(hex);
            }
            "rx" => {
                let tx = en_attente.take().expect("réponse sans requête");
                echanges.push(Echange {
                    tx,
                    issue: Issue::Reponse(hex),
                });
            }
            "erreur" => {
                let code = objet["code"].as_str().unwrap_or("").to_string();
                if code == "session_interrompue" {
                    continue; // conséquence d'erreurs déjà enregistrées, pas un échange
                }
                assert!(
                    !code.is_empty(),
                    "{}: ligne erreur sans code : {ligne}",
                    chemin.display()
                );
                let tx = en_attente.take().expect("erreur sans requête");
                echanges.push(Echange {
                    tx,
                    issue: Issue::Erreur(code, hex),
                });
            }
            _ => {}
        }
    }
    assert!(
        en_attente.is_none(),
        "{}: la trace finit sur une requête sans issue",
        chemin.display()
    );
    echanges
}

/// Port qui rejoue une trace : il vérifie chaque trame écrite et renvoie
/// ce que l'outil avait reçu.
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
        let Some(echange) = self.attendus.pop_front() else {
            self.ecarts
                .push(format!("émis {octets:02X?} après la fin de la trace"));
            return;
        };
        if echange.tx != octets {
            self.ecarts
                .push(format!("émis {octets:02X?}, attendu {:02X?}", echange.tx));
        }
        match echange.issue {
            // L'octet reçu à la place de l'écho est enregistré tel quel.
            Issue::Erreur(code, recu) if code == "echo_incorrect" => self.entree.extend(recu),
            Issue::Erreur(_, recu) | Issue::Reponse(recu) => {
                self.entree.extend(octets);
                self.entree.extend(recu);
            }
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

fn erreur_attendue(code: &str) -> Erreur {
    match code {
        "echo_incorrect" => Erreur::EchoIncorrect,
        "pas_de_reponse" => Erreur::PasDeReponse,
        "reponse_invalide" => Erreur::ReponseInvalide,
        "reponse_incomplete" => Erreur::ReponseIncomplete,
        "somme_fausse" => Erreur::SommeFausse,
        "service_inattendu" => Erreur::ServiceInattendu,
        autre => panic!("code d'erreur inconnu : {autre}"),
    }
}

/// Bilan d'un rejeu.
#[derive(Debug, Default)]
struct Bilan {
    echanges: usize,
    erreurs: usize,
    ouvertures: usize,
    valeurs: Vec<(&'static str, f32)>,
    defauts: Vec<(u8, u8)>,
}

/// Rejoue chaque échange d'une trace, un par un, et compare le résultat.
fn rejouer(chemin: &Path) -> Bilan {
    let echanges = charger(chemin);
    let mut ligne = LigneK::new(PortRejeu::new(echanges.clone()));
    let mut bilan = Bilan::default();

    for echange in &echanges {
        let requete = &echange.tx[..echange.tx.len() - 1];
        if requete == liste_blanche::START_COMMUNICATION {
            ligne.init_rapide();
            bilan.ouvertures += 1;
        }
        let resultat = ligne.echanger(requete);
        let contexte = format!("{}: requête {requete:02X?}", chemin.display());
        match (&echange.issue, &resultat) {
            (Issue::Reponse(rx), Ok(reponse)) => {
                assert_eq!(reponse.octets(), rx.as_slice(), "{contexte}");
                for mesure in donnees::mesures_de(requete) {
                    let valeur = mesure.decoder(reponse.octets()).expect(&contexte);
                    bilan.valeurs.push((mesure.ident, valeur));
                }
                if requete == liste_blanche::LECTURE_DEFAUTS {
                    let carte = CarteDefauts::depuis_reponse(reponse.octets()).expect(&contexte);
                    bilan
                        .defauts
                        .extend(carte.defauts().map(|d| (d.octet, d.bit)));
                }
            }
            (Issue::Reponse(rx), Err(Erreur::ReponseNegative { service, code })) => {
                assert_eq!(rx[1], 0x7F, "{contexte}: réponse négative inattendue");
                assert_eq!((rx[2], rx[3]), (*service, *code), "{contexte}");
                bilan.erreurs += 1;
            }
            (Issue::Erreur(code, _), Err(erreur)) => {
                assert_eq!(*erreur, erreur_attendue(code), "{contexte}");
                bilan.erreurs += 1;
            }
            (attendu, obtenu) => panic!("{contexte}: attendu {attendu:?}, obtenu {obtenu:?}"),
        }
        bilan.echanges += 1;
    }

    let port = &ligne.port;
    assert!(
        port.ecarts.is_empty(),
        "{}: {:#?}",
        chemin.display(),
        port.ecarts
    );
    assert!(
        port.attendus.is_empty(),
        "{}: échanges non rejoués",
        chemin.display()
    );
    assert_eq!(
        port.impulsions, bilan.ouvertures,
        "une initialisation rapide par ouverture"
    );
    bilan
}

fn dossier_exemples() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../../traces/exemples")
}

#[test]
fn toutes_les_traces_exemples_sont_reproduites() {
    let mut traces: Vec<PathBuf> = fs::read_dir(dossier_exemples())
        .expect("dossier traces/exemples")
        .map(|e| e.unwrap().path())
        .filter(|p| p.extension().is_some_and(|x| x == "jsonl"))
        .collect();
    traces.sort();
    assert!(traces.len() >= 2);
    for trace in traces {
        let bilan = rejouer(&trace);
        assert!(bilan.echanges > 0, "{}", trace.display());
    }
}

#[test]
fn trace_emulateur_valeurs_decodees() {
    let bilan = rejouer(&dossier_exemples().join("simulateur-emulateur.jsonl"));
    assert_eq!((bilan.ouvertures, bilan.erreurs), (1, 0));
    // Réponses relevées sur un calculateur de banc (TD5EcuEmulatorMM), 2 cycles.
    let attendus = [
        ("regime", 749.0),
        ("batterie", 13.929),
        ("liquide", 28.9),
        ("air_admission", 26.9),
        ("air_exterieur", 26.9),
        ("carburant", 28.5),
        ("vitesse", 39.0),
        ("pression_collecteur", 100.56),
        ("debit_air", 60.9),
        ("pression_atmospherique", 100.96),
        ("demande_conducteur", -5.0),
        ("debit_injecte", 205.6),
    ];
    assert_eq!(bilan.valeurs.len(), 2 * attendus.len());
    for (ident, valeur) in bilan.valeurs {
        let (_, attendu) = attendus.iter().find(|(i, _)| *i == ident).expect(ident);
        assert!((valeur - attendu).abs() < 1e-3, "{ident} : {valeur}");
    }
}

#[test]
fn trace_emulateur_rejouee_par_la_session() {
    // Même trace, mais par l'API de haut niveau : ouverture puis lectures.
    let echanges = charger(&dossier_exemples().join("simulateur-emulateur.jsonl"));
    let lectures: Vec<Vec<u8>> = echanges[4..]
        .iter()
        .map(|e| e.tx[..e.tx.len() - 1].to_vec())
        .collect();
    let mut session = Session::new(LigneK::new(PortRejeu::new(echanges)));
    session
        .ouvrir(|seed| {
            assert_eq!(seed, 0x45DA);
            0xF88B
        })
        .unwrap();
    for requete in &lectures {
        let reponse = session.lire(requete).unwrap();
        assert!(donnees::mesures_de(requete).all(|m| m.decoder(reponse.octets()).is_some()));
    }
    assert!(session.ligne.port.ecarts.is_empty() && session.ligne.port.attendus.is_empty());
}

#[test]
fn trace_avec_incidents() {
    let bilan = rejouer(&dossier_exemples().join("simulateur-incidents.jsonl"));
    assert_eq!(bilan.ouvertures, 2, "session perdue puis rouverte");
    assert_eq!(bilan.erreurs, 6, "somme, tronquée, écho et trois silences");
    assert_eq!(
        bilan.defauts,
        [(2, 4), (20, 1), (2, 4), (20, 1)],
        "défauts lus à chaque ouverture"
    );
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

#[test]
fn lecture_des_defauts_par_la_session() {
    let mut reponse = vec![0x25, 0x61, 0x3B];
    reponse.extend([0u8; 35]);
    reponse[3 + 19] = 0b0000_0001; // 20-1
    let mut session = Session::new(LigneK::new(PortScript::new(&avec_somme(&reponse))));
    let carte = session.lire_defauts().unwrap();
    let defauts: Vec<_> = carte.defauts().collect();
    assert_eq!(defauts.len(), 1);
    assert_eq!((defauts[0].octet, defauts[0].bit), (20, 1));
    assert_eq!(
        defauts[0].libelle,
        Some("Turbo : pression de suralimentation insuffisante")
    );
}
