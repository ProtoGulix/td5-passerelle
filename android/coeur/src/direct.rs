// SPDX-License-Identifier: GPL-3.0-or-later
//! Lectures en clair (options, contacteurs, air) et test du compte-tours.
//! Noms et niveaux de preuve : docs/decodage.md.

use std::fmt::Write as _;
use std::time::{Duration, Instant};

use td5_protocole::profils::{Ligne, Profil};
use td5_protocole::{Erreur, PortK, Session, liste_blanche};

use crate::essai::{Sortie, Tampon, hexa, regime};

const PAUSE_ENTRE_LECTURES_MS: u32 = 200;
/// Attente devant `21 1D`, souvent sans réponse à 10 ms.
const ATTENTE_LECTURE_FRAGILE_MS: u32 = 45;
const MAX_ERREURS: u32 = 5;
/// L'impulsion dure environ 0,5 s et une demande de fermeture l'interrompt :
/// rien n'est envoyé avant la fin.
const ATTENTE_IMPULSION_MS: u32 = 700;

/// Données d'une réponse `LL 61 id …`, d'au moins `n` octets.
fn donnees(reponse: &[u8], identifiant: u8, n: usize) -> Option<&[u8]> {
    match reponse {
        [_, 0x61, id, d @ .., _] if *id == identifiant && d.len() >= n => Some(d),
        _ => None,
    }
}

/// `nom⇥0|1` par bit `octet.bit` du profil, dans les deux octets de données.
fn bits(mut t: String, d: &[u8], lignes: impl Iterator<Item = Ligne>) -> Option<String> {
    for l in lignes {
        let (octet, bit) = l.position.split_once('.')?;
        let (octet, bit): (usize, u8) = (octet.parse().ok()?, bit.parse().ok()?);
        let actionne = (d.get(octet)? >> bit & 1 == 1) == l.actif_a_un;
        let _ = writeln!(t, "{}\t{}", l.nom, u8::from(actionne));
    }
    Some(t)
}

/// `options`, puis `nom⇥0|1` par ligne.
pub(crate) fn options(reponse: &[u8], profil: Profil) -> Option<String> {
    let d = donnees(reponse, 0x20, 4)?;
    let mot = u32::from_be_bytes([d[0], d[1], d[2], d[3]]);
    let mut t = "options\n".to_string();
    for l in profil.lignes("option") {
        let bit: u8 = l.position.parse().ok()?;
        let _ = writeln!(t, "{}\t{}", l.nom, mot >> bit & 1);
    }
    Some(t)
}

/// `injecteurs`, puis `place⇥début⇥fin⇥ralenti` en nombres bruts, cinq places.
pub(crate) fn injecteurs(reponse: &[u8]) -> Option<String> {
    let d = donnees(reponse, 0x3D, 18)?;
    let mut t = "injecteurs\n".to_string();
    for i in 0..5 {
        let _ = writeln!(t, "{}\t{}\t{}\t{}", i + 1, d[i], d[6 + i], d[12 + i]);
    }
    Some(t)
}

/// `contacteurs`, puis `nom⇥0|1` par ligne (1 : actionné).
fn lire_contacteurs(reponse: &[u8], profil: Profil) -> Option<String> {
    let d = donnees(reponse, 0x1E, 2)?;
    bits("contacteurs\n".to_string(), d, profil.lignes("contacteur"))
}

/// Lit `requete` en boucle et remet ce que `traduire` en tire.
fn en_direct<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    mut lire: impl FnMut(&mut Session<P, Tampon>, &Tampon, &mut S) -> Result<Option<String>, Erreur>,
) -> bool {
    let mut erreurs = 0;
    while sortie.continuer() {
        match lire(session, tampon, sortie) {
            Ok(Some(t)) => {
                erreurs = 0;
                sortie.tableau(&t);
            }
            resultat => {
                erreurs += 1;
                if let Err(e) = resultat {
                    sortie.ligne(&format!("Lecture : {e}"));
                }
                if erreurs >= MAX_ERREURS {
                    sortie.ligne("✗ Session perdue.");
                    return false;
                }
            }
        }
        session.ligne.port.attendre_ms(PAUSE_ENTRE_LECTURES_MS);
    }
    true
}

pub(crate) fn contacteurs<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    profil: Profil,
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let reponse = session.lire(&[0x02, 0x21, 0x1E]);
        tampon.vider(sortie);
        Ok(lire_contacteurs(reponse?.octets(), profil))
    })
}

/// `air⇥régime⇥mesuré⇥attendu`, masses en mg par coup.
pub(crate) fn air<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let regime = session.lire(liste_blanche::LECTURE_REGIME);
        tampon.vider(sortie);
        let regime = regime?;
        let Some(r) = donnees(regime.octets(), 0x09, 2) else {
            return Ok(None);
        };
        let regime = u16::from_be_bytes([r[0], r[1]]);
        session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
        let injection = session.lire(liste_blanche::LECTURE_INJECTION);
        tampon.vider(sortie);
        let injection = injection?;
        Ok(donnees(injection.octets(), 0x1D, 6).map(|d| {
            let mg = |i: usize| f32::from(u16::from_be_bytes([d[i], d[i + 1]])) / 10.0;
            format!("air\t{regime}\t{:.1}\t{:.1}", mg(2), mg(4))
        }))
    })
}

/// `organes`, puis `nom⇥0|1` par ligne.
fn lire_sorties(reponse: &[u8], profil: Profil) -> Option<String> {
    let d = donnees(reponse, 0x36, 2)?;
    bits("organes\n".to_string(), d, profil.lignes("sortie"))
}

/// `capteurs`, puis `voie⇥volts` : 16 mots, 0 à 1023 pour 0 à 5 V (échelle probable).
fn lire_tensions(reponse: &[u8]) -> Option<String> {
    let d = donnees(reponse, 0x43, 32)?;
    let mut t = "capteurs\n".to_string();
    for (voie, mot) in d.chunks_exact(2).take(16).enumerate() {
        let volts = f32::from(u16::from_be_bytes([mot[0], mot[1]])) * 5.0 / 1023.0;
        let _ = writeln!(t, "{voie}\t{volts:.2}");
    }
    Some(t)
}

/// `charge`, `n⇥valeur` par injecteur (sans unité établie), puis `compteur⇥secondes`.
fn lire_charge(temps: &[u8], compteur: &[u8]) -> Option<String> {
    // `longueur 63 données somme`.
    let [0x0B, 0x63, d @ .., _] = temps else {
        return None;
    };
    let [0x05, 0x63, a, b, c, e, _] = *compteur else {
        return None;
    };
    if d.len() != 10 {
        return None;
    }
    let mut t = "charge\n".to_string();
    for (i, mot) in d.chunks_exact(2).enumerate() {
        let _ = writeln!(t, "{}\t{}", i + 1, u16::from_be_bytes([mot[0], mot[1]]));
    }
    let _ = writeln!(t, "compteur\t{}", u32::from_be_bytes([a, b, c, e]));
    Some(t)
}

pub(crate) fn charge<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    profil: Option<Profil>,
) -> bool {
    // Sur un programme sans profil, ces adresses pourraient contenir autre chose.
    let trames =
        profil.and_then(|p| Some((p.trame_memoire("charge")?, p.trame_memoire("compteur")?)));
    let Some((charge, sous_tension)) = trames else {
        sortie.ligne("✗ Charge injecteurs : programme sans profil, mémoire non lue.");
        return false;
    };
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let temps = session.lire(&charge);
        tampon.vider(sortie);
        let temps = temps?;
        session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
        let compteur = session.lire(&sous_tension);
        tampon.vider(sortie);
        Ok(lire_charge(temps.octets(), compteur?.octets()))
    })
}

/// `antidemarrage⇥n` (`21 24`, un octet).
pub(crate) fn antidemarrage<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let reponse = session.lire(&[0x02, 0x21, 0x24]);
        tampon.vider(sortie);
        Ok(donnees(reponse?.octets(), 0x24, 1).map(|d| format!("antidemarrage\t{}\n", d[0])))
    })
}

pub(crate) fn organes<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    profil: Profil,
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let reponse = session.lire(&[0x02, 0x21, 0x36]);
        tampon.vider(sortie);
        let Some(mut table) = lire_sorties(reponse?.octets(), profil) else {
            return Ok(None);
        };
        // Moteur tournant : l'écran bloque les tests. Régime non lu : pas de ligne.
        if let Some(v) = regime(session, tampon, sortie) {
            table.push_str(&format!("moteur\t{}\n", u8::from(v != 0.0)));
        }
        Ok(Some(table))
    })
}

pub(crate) fn capteurs<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let reponse = session.lire(&[0x02, 0x21, 0x43]);
        tampon.vider(sortie);
        Ok(lire_tensions(reponse?.octets()))
    })
}

/// Pause entre deux renvois : bien sous la temporisation du calculateur (environ
/// 0,5 s, non mesurée).
const PAUSE_MAINTIEN_MS: u32 = 60;
const RELAIS_PRECHAUFFAGE: u8 = 0xB3;

/// Durée maximale d'un maintien. Le calculateur n'en impose aucune.
pub(crate) fn duree_max(id: u8) -> Duration {
    Duration::from_secs(if id == RELAIS_PRECHAUFFAGE { 5 } else { 10 })
}

/// Moteur arrêté, sinon l'issue à rendre (`verdict`, `motif`).
fn arrete<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> Result<(), (&'static str, String)> {
    // Un régime inconnu n'autorise jamais la commande.
    match regime(session, tampon, sortie) {
        Some(0.0) => Ok(()),
        Some(v) => Err(("moteur", format!("{v:.0} tr/min"))),
        None => Err(("impossible", "Régime non lu".into())),
    }
}

/// Session ouverte d'avance (l'ouverture peut demander plusieurs secondes) : signale
/// `pret`, la garde en vie, puis renvoie `30 id FF` tant que le doigt est posé
/// ([`Sortie::appuye`]), au plus `max`, moteur arrêté vérifié à chaque tour. Issue remise par
/// `test⇥id⇥verdict⇥motif⇥ms`, verdict `tenu` (en cours), `fini`, `limite`,
/// `moteur`, `refuse`, `impossible` (rien envoyé) ou `incertain`.
pub(crate) fn maintenir<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    id: u8,
    max: Duration,
) -> bool {
    let issue = |sortie: &mut S, verdict: &str, motif: &str, ms: u128| {
        sortie.tableau(&format!("test\t{id:02X}\t{verdict}\t{motif}\t{ms}"));
    };
    let mut debut: Option<Instant> = None;
    let mut pret = false;
    let mut silences = 0;
    let (verdict, motif) = loop {
        if !sortie.continuer() {
            break ("fini", String::new());
        }
        if !sortie.appuye() {
            if debut.is_some() {
                break ("fini", String::new());
            }
            // En attente du doigt : une lecture garde la session ouverte.
            match regime(session, tampon, sortie) {
                Some(_) => silences = 0,
                None => silences += 1,
            }
            if silences >= MAX_ERREURS {
                break ("impossible", "Liaison perdue".into());
            }
            if !pret {
                issue(sortie, "pret", "", 0);
                pret = true;
            }
            session.ligne.port.attendre_ms(PAUSE_ENTRE_LECTURES_MS);
            continue;
        }
        if debut.is_some_and(|d| d.elapsed() >= max) {
            break ("limite", String::new());
        }
        if let Err(e) = arrete(session, tampon, sortie) {
            break e;
        }
        // Le doigt a pu se lever pendant la lecture du régime.
        if !sortie.continuer() {
            break ("fini", String::new());
        }
        if !sortie.appuye() {
            continue;
        }
        let reponse = session.commander_organe(id);
        tampon.vider(sortie);
        match reponse {
            Ok(()) => {}
            Err(Erreur::ReponseNegative { code, .. }) => {
                break ("refuse", hexa(&[0x7F, 0x30, code]));
            }
            Err(e) => break ("incertain", e.to_string()),
        }
        let d = *debut.get_or_insert_with(Instant::now);
        issue(sortie, "tenu", "", d.elapsed().as_millis());
        session.ligne.port.attendre_ms(PAUSE_MAINTIEN_MS);
    };
    // Écran quitté sans avoir appuyé : rien à dire.
    if debut.is_none() && verdict == "fini" {
        return false;
    }
    let ms = debut.map_or(0, |d| d.elapsed().as_millis());
    sortie.ligne(&format!(
        "Test d'organe {id:02X} : {verdict} {motif} ({ms} ms)"
    ));
    issue(sortie, verdict, &motif, ms);
    debut.is_some()
}

/// Une impulsion sur l'injecteur `n`, moteur arrêté. Issue : `test⇥In⇥verdict⇥motif⇥0`.
pub(crate) fn injecteur<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    n: u8,
) -> bool {
    let (verdict, motif) = match arrete(session, tampon, sortie) {
        Err(e) => e,
        Ok(()) if !sortie.continuer() => ("impossible", "Arrêt demandé".into()),
        Ok(()) => {
            let reponse = session.impulsion_injecteur(n);
            tampon.vider(sortie);
            match reponse {
                Ok(()) => ("fini", String::new()),
                Err(Erreur::ReponseNegative { code, .. }) => ("refuse", hexa(&[0x7F, 0x31, code])),
                Err(e) => ("incertain", e.to_string()),
            }
        }
    };
    sortie.ligne(&format!(
        "Impulsion sur l'injecteur {n} : {verdict} {motif}"
    ));
    sortie.tableau(&format!("test\tI{n}\t{verdict}\t{motif}\t0"));
    verdict == "fini"
}

/// Commande le compte-tours si le moteur est arrêté. Issue remise par
/// `compte_tours⇥verdict⇥motif`, verdict `envoye`, `refuse`, `moteur`,
/// `impossible` (rien n'a été envoyé) ou `incertain`.
pub(crate) fn compte_tours<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let issue = |sortie: &mut S, verdict: &str, motif: &str, ligne: String| {
        sortie.ligne(&ligne);
        sortie.tableau(&format!("compte_tours\t{verdict}\t{motif}"));
        verdict == "envoye"
    };
    // Un régime inconnu n'autorise jamais la commande.
    match regime(session, tampon, sortie) {
        Some(0.0) => {}
        Some(v) => {
            let motif = format!("{v:.0} tr/min");
            let ligne = format!("✗ Compte-tours non testé : moteur tournant, {motif}");
            return issue(sortie, "moteur", &motif, ligne);
        }
        None => {
            let ligne = "✗ Compte-tours non testé : régime non lu".into();
            return issue(sortie, "impossible", "Régime non lu", ligne);
        }
    }
    if !sortie.continuer() {
        let ligne = "✗ Compte-tours non testé : arrêt demandé".into();
        return issue(sortie, "impossible", "Arrêt demandé", ligne);
    }
    let reponse = session.tester_compte_tours();
    tampon.vider(sortie);
    match reponse {
        Ok(()) => {
            session.ligne.port.attendre_ms(ATTENTE_IMPULSION_MS);
            issue(
                sortie,
                "envoye",
                "",
                "✓ Compte-tours : commande acceptée".into(),
            )
        }
        Err(e @ Erreur::ReponseNegative { code, .. }) => {
            let motif = hexa(&[0x7F, 0x30, code]);
            issue(sortie, "refuse", &motif, format!("✗ Compte-tours : {e}"))
        }
        Err(e) => {
            session.ligne.port.attendre_ms(ATTENTE_IMPULSION_MS);
            let motif = e.to_string();
            let ligne = format!("✗ Compte-tours : commande envoyée, {motif}");
            issue(sortie, "incertain", &motif, ligne)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::essai::{Echange, Mode, PortEssai, executer};
    use crate::scenario::Rejeu;
    use td5_protocole::simulateur::{CLE, SEED};
    use td5_protocole::{LigneK, profils};

    /// Rejeu dont une requête reçoit une autre réponse (vide : silence).
    struct Detourne {
        rejeu: Rejeu,
        service: u8,
        reponse: Vec<u8>,
        attente: Vec<u8>,
    }

    impl PortK for Detourne {
        fn ecrire(&mut self, octets: &[u8]) {
            if octets.get(1) == Some(&self.service) {
                self.attente.extend_from_slice(octets);
                self.attente.extend_from_slice(&self.reponse);
            } else {
                self.rejeu.ecrire(octets);
            }
        }
        fn lire(&mut self, tampon: &mut [u8]) -> usize {
            if self.attente.is_empty() {
                return self.rejeu.lire(tampon);
            }
            let n = tampon.len().min(self.attente.len());
            tampon[..n].copy_from_slice(&self.attente[..n]);
            self.attente.drain(..n);
            n
        }
        fn vider_entree(&mut self) {
            self.attente.clear();
            self.rejeu.vider_entree();
        }
        fn ligne_basse(&mut self, basse: bool) {
            self.rejeu.ligne_basse(basse);
        }
        fn attendre_ms(&mut self, _ms: u32) {}
    }

    impl PortEssai for Detourne {}

    /// Rejeu d'un calculateur qui annonce un autre programme.
    struct AutreProgramme(Detourne);

    impl PortK for AutreProgramme {
        fn ecrire(&mut self, octets: &[u8]) {
            if octets.get(1..3) == Some(&[0x21, 0x32]) {
                self.0.ecrire(octets);
            } else {
                self.0.rejeu.ecrire(octets);
            }
        }
        fn lire(&mut self, tampon: &mut [u8]) -> usize {
            self.0.lire(tampon)
        }
        fn vider_entree(&mut self) {
            self.0.vider_entree();
        }
        fn ligne_basse(&mut self, basse: bool) {
            self.0.ligne_basse(basse);
        }
        fn attendre_ms(&mut self, _ms: u32) {}
    }

    impl PortEssai for AutreProgramme {}

    fn detourne(regime: u8, service: u8, reponse: &[u8]) -> Detourne {
        Detourne {
            rejeu: Rejeu::atelier(regime, false),
            service,
            reponse: reponse.to_vec(),
            attente: Vec::new(),
        }
    }

    #[derive(Default)]
    struct Recueil {
        tableaux: Vec<String>,
        envois: Vec<String>,
        recus: Vec<String>,
        /// Arrêt demandé après ce nombre de tableaux.
        arret_apres: Option<usize>,
        /// Réponses successives de `appuye`.
        doigt: Option<Vec<bool>>,
        arret: bool,
    }

    impl Sortie for Recueil {
        fn ligne(&mut self, _: &str) {}
        fn tableau(&mut self, texte: &str) {
            self.tableaux.push(texte.into());
        }
        fn defauts(&mut self, _: &str) {}
        fn garder(&mut self, _: &str) -> bool {
            false
        }
        fn effacement(&mut self, _: &str) {}
        fn carto(&mut self, _: &str) {}
        fn trace(&mut self, e: &Echange) {
            if e.sens == "tx" {
                self.envois.push(e.hex.clone());
            } else {
                self.recus.push(e.hex.clone());
            }
        }
        fn progres(&mut self, _: usize, _: usize) {}
        fn memoire(&mut self, _: &[u8]) {}
        fn appuye(&mut self) -> bool {
            match &mut self.doigt {
                Some(d) if !d.is_empty() => d.remove(0),
                Some(_) => false,
                None => true,
            }
        }
        fn continuer(&mut self) -> bool {
            !self.arret && self.arret_apres.is_none_or(|n| self.tableaux.len() < n)
        }
    }

    fn lancer(port: impl PortEssai, mode: Mode, sortie: &mut Recueil) -> bool {
        executer(port, mode, |s| if s == SEED { CLE } else { 0 }, sortie)
    }

    fn commandes(r: &Recueil) -> usize {
        r.envois.iter().filter(|h| h.starts_with("03 30")).count()
    }

    #[test]
    fn compte_tours_moteur_arrete() {
        let mut r = Recueil::default();
        assert!(lancer(Rejeu::atelier(0, false), Mode::CompteTours, &mut r));
        assert_eq!(r.tableaux, ["compte_tours\tenvoye\t"]);
        assert_eq!(commandes(&r), 1);
        assert!(r.envois.contains(&"03 30 B7 FF E9".to_string()));
    }

    #[test]
    fn compte_tours_rien_envoye() {
        // Moteur tournant, régime sans réponse, arrêt demandé après la session.
        let mut r = Recueil::default();
        assert!(!lancer(Rejeu::atelier(3, false), Mode::CompteTours, &mut r));
        assert!(r.tableaux[0].starts_with("compte_tours\tmoteur\t"));
        assert_eq!(commandes(&r), 0);

        let mut muet = Rejeu::atelier(0, false);
        muet.taire_regime(3);
        let mut r = Recueil::default();
        assert!(!lancer(muet, Mode::CompteTours, &mut r));
        assert!(r.tableaux[0].starts_with("compte_tours\timpossible\t"));
        assert_eq!(commandes(&r), 0);

        let mut r = Recueil {
            arret: true,
            ..Default::default()
        };
        assert!(!lancer(Rejeu::atelier(0, false), Mode::CompteTours, &mut r));
        assert_eq!(commandes(&r), 0);
    }

    #[test]
    fn compte_tours_refus_et_silence() {
        let mut r = Recueil::default();
        let port = detourne(0, 0x30, &[0x03, 0x7F, 0x30, 0x10, 0xC2]);
        assert!(!lancer(port, Mode::CompteTours, &mut r));
        assert_eq!(r.tableaux, ["compte_tours\trefuse\t7F 30 10"]);

        let mut r = Recueil::default();
        assert!(!lancer(detourne(0, 0x30, &[]), Mode::CompteTours, &mut r));
        assert!(r.tableaux[0].starts_with("compte_tours\tincertain\t"));
        // Jamais renvoyée d'elle-même.
        assert_eq!(commandes(&r), 1);
    }

    #[test]
    fn maintien_renvoie_tant_que_le_doigt_reste() {
        let mut r = Recueil {
            arret_apres: Some(3),
            ..Recueil::default()
        };
        assert!(lancer(
            Rejeu::atelier(0, false),
            Mode::Maintien(0xA1),
            &mut r
        ));
        assert_eq!(commandes(&r), 3);
        assert!(r.tableaux.last().unwrap().starts_with("test\tA1\tfini\t"));
    }

    #[test]
    fn maintien_refuse_moteur_tournant_ou_organe_interdit() {
        let mut r = Recueil::default();
        assert!(!lancer(
            Rejeu::atelier(25, false),
            Mode::Maintien(0xA1),
            &mut r
        ));
        assert_eq!(commandes(&r), 0);
        assert!(r.tableaux[0].starts_with("test\tA1\tmoteur\t"));
        // Relais principal : hors liste, rien ne part.
        let mut r = Recueil::default();
        assert!(!lancer(
            Rejeu::atelier(0, false),
            Mode::Maintien(0xA0),
            &mut r
        ));
        assert_eq!(commandes(&r), 0);
    }

    #[test]
    fn maintien_attend_le_doigt() {
        // Deux tours d'attente, puis l'appui, puis le doigt levé.
        let mut r = Recueil {
            doigt: Some(vec![false, false, true, true, true, true, false]),
            ..Recueil::default()
        };
        assert!(lancer(
            Rejeu::atelier(0, false),
            Mode::Maintien(0xA4),
            &mut r
        ));
        assert_eq!(commandes(&r), 2);
        assert!(r.tableaux[0].starts_with("test\tA4\tpret\t"));
        assert!(r.tableaux.last().unwrap().starts_with("test\tA4\tfini\t"));
    }

    #[test]
    fn maintien_borne_dans_le_temps() {
        assert_eq!(duree_max(0xB3).as_secs(), 5);
        assert_eq!(duree_max(0xA1).as_secs(), 10);
        let tampon = Tampon::default();
        let port = Rejeu::atelier(0, false);
        let mut session = Session::new(LigneK::avec_journal(port, tampon.clone()));
        session.ouvrir(|_| CLE).unwrap();
        let mut r = Recueil::default();
        let max = Duration::from_millis(400);
        assert!(maintenir(&mut session, &tampon, &mut r, 0xA4, max));
        assert!(r.tableaux.last().unwrap().starts_with("test\tA4\tlimite\t"));
    }

    #[test]
    fn injecteur_une_seule_impulsion() {
        let impulsions = |r: &Recueil| {
            r.envois
                .iter()
                .filter(|h| h.starts_with("03 31 C2"))
                .count()
        };
        let mut r = Recueil::default();
        assert!(lancer(Rejeu::atelier(0, false), Mode::Injecteur(3), &mut r));
        assert_eq!(impulsions(&r), 1);
        assert_eq!(r.tableaux, ["test\tI3\tfini\t\t0"]);
        let mut r = Recueil::default();
        assert!(!lancer(
            Rejeu::atelier(25, false),
            Mode::Injecteur(3),
            &mut r
        ));
        assert_eq!(impulsions(&r), 0);
    }

    #[test]
    fn antidemarrage_lu() {
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Recueil::default()
        };
        assert!(lancer(
            Rejeu::atelier(0, false),
            Mode::Antidemarrage,
            &mut r
        ));
        assert_eq!(r.tableaux[0], "antidemarrage\t2\n");
    }

    #[test]
    fn le_vin_n_entre_pas_dans_les_traces() {
        let mut r = Recueil::default();
        assert!(lancer(
            Rejeu::atelier(0, false),
            Mode::Compatibilite,
            &mut r
        ));
        assert!(r.tableaux.iter().any(|t| t == "vin\tSALEXEMPLE0000000\n"));
        let hex = "53 41 4C 45 58";
        assert!(r.envois.iter().any(|e| e.starts_with("02 1A 87")));
        assert!(r.recus.iter().all(|e| !e.contains(hex)), "{:?}", r.recus);
    }

    #[test]
    fn charge_et_compteur() {
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Recueil::default()
        };
        assert!(lancer(Rejeu::atelier(0, false), Mode::Charge, &mut r));
        assert_eq!(
            r.tableaux[0],
            "charge\n1\t342\n2\t338\n3\t351\n4\t461\n5\t340\ncompteur\t754\n"
        );
    }

    #[test]
    fn programme_inconnu_rien_lu_en_memoire() {
        let mut reponse = vec![0x16, 0x61, 0x32];
        reponse.extend(b"xxxxx001yyyyy0010000");
        reponse.push(td5_protocole::trames::somme_controle(&reponse));
        let mut r = Recueil::default();
        let port = AutreProgramme(detourne(0, 0x21, &reponse));
        assert!(!lancer(port, Mode::Charge, &mut r));
        assert!(r.tableaux.is_empty());
        assert!(!r.envois.iter().any(|h| h.starts_with("05 23")));
    }

    #[test]
    fn organes_et_capteurs() {
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Recueil::default()
        };
        assert!(lancer(Rejeu::atelier(0, false), Mode::Organes, &mut r));
        assert!(r.tableaux[0].contains("pompe\t1\n"), "{}", r.tableaux[0]);
        assert!(r.tableaux[0].contains("moteur\t0\n"), "{}", r.tableaux[0]);
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Recueil::default()
        };
        assert!(lancer(Rejeu::atelier(200, false), Mode::Organes, &mut r));
        assert!(r.tableaux[0].contains("moteur\t1\n"), "{}", r.tableaux[0]);
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Recueil::default()
        };
        assert!(lancer(Rejeu::atelier(0, false), Mode::Capteurs, &mut r));
        assert!(
            r.tableaux[0].starts_with("capteurs\n0\t"),
            "{}",
            r.tableaux[0]
        );
        assert_eq!(r.tableaux[0].lines().count(), 17);
    }

    #[test]
    fn injecteurs_ranges_par_place() {
        let mut reponse = vec![0x14, 0x61, 0x3D];
        reponse.extend(1..=18);
        reponse.push(0);
        let t = injecteurs(&reponse).unwrap();
        assert!(t.starts_with("injecteurs\n1\t1\t7\t13\n"), "{t}");
        assert!(t.ends_with("5\t5\t11\t17\n"), "{t}");
    }

    #[test]
    fn options_et_contacteurs() {
        let mut r = Recueil::default();
        assert!(lancer(Rejeu::new(), Mode::Options, &mut r));
        // Le simulateur rend un codage à zéro ; il vient avant les options.
        assert!(r.tableaux.remove(0).starts_with("injecteurs\n1\t0\t0\t0\n"));
        assert_eq!(
            r.tableaux,
            [
                "options\ncompte_tours\t1\nboite_auto\t0\nwastegate\t0\nvolet_egr\t0\n\
              embrayage\t1\nclimatisation\t1\nregulateur\t0\n"
            ]
        );

        let mut r = Recueil {
            arret_apres: Some(2),
            ..Default::default()
        };
        assert!(lancer(Rejeu::new(), Mode::Contacteurs, &mut r));
        assert_eq!(r.tableaux.len(), 2);
        assert!(r.tableaux[0].lines().skip(1).all(|l| l.ends_with("\t0")));
        // Embrayage et frein enfoncés : bits à 0.
        let t = lire_contacteurs(&[0x04, 0x61, 0x1E, 0x01, 0x02, 0], profils::reference()).unwrap();
        assert!(t.contains("frein\t1\n") && t.contains("embrayage\t1\n"));
        assert!(t.contains("frein_2\t0\n"));
    }

    #[test]
    fn air_en_direct_et_coupure() {
        let mut r = Recueil {
            arret_apres: Some(1),
            ..Default::default()
        };
        assert!(lancer(Rejeu::new(), Mode::Air, &mut r));
        let champs: Vec<&str> = r.tableaux[0].split('\t').collect();
        assert_eq!(champs[0], "air");
        assert!(champs[3].parse::<f32>().unwrap() > 100.0);

        // Liaison coupée après la session : abandon, puis fermeture tentée.
        let mut r = Recueil::default();
        assert!(!lancer(detourne(0, 0x21, &[]), Mode::Air, &mut r));
        assert!(r.tableaux.is_empty());
        assert!(r.envois.iter().any(|h| h.starts_with("01 82")));
    }
}
