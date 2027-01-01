// SPDX-License-Identifier: GPL-3.0-or-later
//! Lectures en clair (options, contacteurs, air) et test du compte-tours.
//! Noms et niveaux de preuve : docs/decodage.md.

use std::fmt::Write as _;

use td5_protocole::{Erreur, PortK, Session, liste_blanche};

use crate::essai::{Sortie, Tampon, hexa, regime};

const PAUSE_ENTRE_LECTURES_MS: u32 = 200;
/// Attente devant `21 1D`, souvent sans réponse à 10 ms.
const ATTENTE_LECTURE_FRAGILE_MS: u32 = 45;
const MAX_ERREURS: u32 = 5;
/// L'impulsion dure environ 0,5 s et une demande de fermeture l'interrompt :
/// rien n'est envoyé avant la fin.
const ATTENTE_IMPULSION_MS: u32 = 700;

/// Bits de `21 20` montrés à l'écran.
const OPTIONS: [(&str, u32); 7] = [
    ("compte_tours", 24),
    ("boite_auto", 3),
    ("wastegate", 25),
    ("volet_egr", 26),
    ("embrayage", 27),
    ("climatisation", 16),
    ("regulateur", 28),
];

/// Contacteurs de `21 1E` : octet de données, bit, vrai à 0.
const CONTACTEURS: [(&str, usize, u8, bool); 8] = [
    ("frein", 1, 7, true),
    ("frein_2", 0, 0, true),
    ("embrayage", 0, 1, true),
    ("climatisation", 1, 3, false),
    ("regulateur_marche", 0, 2, false),
    ("regulateur_reglage", 0, 3, false),
    ("regulateur_reprise", 0, 4, false),
    ("gamme_courte", 1, 6, false),
];

/// Données d'une réponse `LL 61 id …`, d'au moins `n` octets.
fn donnees(reponse: &[u8], identifiant: u8, n: usize) -> Option<&[u8]> {
    match reponse {
        [_, 0x61, id, d @ .., _] if *id == identifiant && d.len() >= n => Some(d),
        _ => None,
    }
}

/// `options`, puis `nom⇥0|1` par ligne.
pub(crate) fn options(reponse: &[u8]) -> Option<String> {
    let d = donnees(reponse, 0x20, 4)?;
    let mot = u32::from_be_bytes([d[0], d[1], d[2], d[3]]);
    let mut t = "options\n".to_string();
    for (nom, bit) in OPTIONS {
        let _ = writeln!(t, "{nom}\t{}", mot >> bit & 1);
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
fn lire_contacteurs(reponse: &[u8]) -> Option<String> {
    let d = donnees(reponse, 0x1E, 2)?;
    let mut t = "contacteurs\n".to_string();
    for (nom, octet, bit, a_zero) in CONTACTEURS {
        let actionne = (d[octet] >> bit & 1 == 1) != a_zero;
        let _ = writeln!(t, "{nom}\t{}", u8::from(actionne));
    }
    Some(t)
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
) -> bool {
    en_direct(session, tampon, sortie, |session, tampon, sortie| {
        let reponse = session.lire(&[0x02, 0x21, 0x1E]);
        tampon.vider(sortie);
        Ok(lire_contacteurs(reponse?.octets()))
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
        /// Arrêt demandé après ce nombre de tableaux.
        arret_apres: Option<usize>,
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
            }
        }
        fn progres(&mut self, _: usize, _: usize) {}
        fn memoire(&mut self, _: &[u8]) {}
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
        let t = lire_contacteurs(&[0x04, 0x61, 0x1E, 0x01, 0x02, 0]).unwrap();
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
