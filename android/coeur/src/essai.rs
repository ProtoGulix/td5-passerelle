// SPDX-License-Identifier: GPL-3.0-or-later
//! Essais : ouverture de session, défauts et leur effacement, mesures.

use std::cell::RefCell;
use std::fmt::Write as _;
use std::rc::Rc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use crate::carto;
use crate::direct;
use td5_protocole::defauts::{CarteDefauts, Etat};
use td5_protocole::liste_blanche::MEMOIRE_DEBUT;
use td5_protocole::profils::{self, Profil};
use td5_protocole::{Erreur, Journal, LigneK, PortK, Session, donnees, liste_blanche};

/// Essais d'ouverture, en alternant les deux méthodes d'impulsion.
const ESSAIS_INIT: usize = 4;
const PAUSE_ENTRE_ESSAIS_MS: u32 = 2000;
/// Silence après un refus d'ouverture, au-delà des 5 s d'expiration d'une session
/// inactive (docs/protocole-td5.md).
const PAUSE_APRES_REFUS_MS: u32 = 6000;
/// Attente supplémentaire avant les lectures souvent sans réponse à 10 ms (vitesse,
/// injection, erreur de régime) : Td5-Diagnostic-App espace ses requêtes d'au moins 55 ms.
const ATTENTE_LECTURE_FRAGILE_MS: u32 = 45;
const PAUSE_ENTRE_CYCLES_MS: u32 = 50;
/// Les défauts sont lus au premier cycle puis à cette période.
const CYCLES_ENTRE_DEFAUTS: u32 = 60;
/// Réponses négatives après lesquelles une requête n'est plus envoyée.
const MAX_REFUS: u32 = 3;
const MAX_ERREURS: u32 = 5;
/// Silence au-delà duquel la session est entretenue : bien sous les 5 s au bout
/// desquelles l'émulateur la lâche (docs/protocole-td5.md).
const MAINTIEN_SESSION: Duration = Duration::from_millis(1500);
/// Attente entre l'effacement et la relecture.
const ATTENTE_APRES_EFFACEMENT_MS: u32 = 1000;
/// Lectures du régime avant de renoncer à effacer.
const ESSAIS_REGIME: u32 = 3;
/// Pause entre deux lectures de la série (P3 minimal d'ISO 14230 : 55 ms).
const ATTENTE_ENTRE_SERIE_MS: u32 = 55;
const SILENCES_MAX: u32 = 3;
/// Réponse « en cours, patientez » (ISO 14230).
const REPONSE_EN_ATTENTE: u8 = 0x78;
/// Taille de la table des clés : une clé de 2 octets par seed de 16 bits.
pub const TAILLE_TABLE_CLES: usize = 0x1_0000 * 2;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Mode {
    /// Ouvre la session puis s'arrête.
    Compatibilite,
    Defauts,
    /// Toutes les lectures autorisées, en boucle jusqu'à l'arrêt demandé.
    Mesures,
    /// Partie carburant de la mémoire : de quoi la comparer à un fichier.
    Carburant,
    /// Toute la mémoire lisible, pour la sauvegarde.
    Sauvegarde,
    /// Lit les défauts, les fait garder, les efface puis les relit.
    Effacement,
    /// Une étape de la série de tests : toutes les entrées du service 21, une fois.
    Serie,
    /// Relit les options (`21 20`).
    Options,
    /// Contacteurs (`21 1E`), en boucle jusqu'à l'arrêt demandé.
    Contacteurs,
    /// Air mesuré et attendu (`21 1D`), en boucle jusqu'à l'arrêt demandé.
    Air,
    /// Commande le compte-tours, moteur arrêté.
    CompteTours,
    /// États des sorties (`21 36`), en boucle jusqu'à l'arrêt demandé.
    Organes,
    /// Tensions des capteurs (`21 43`), en boucle jusqu'à l'arrêt demandé.
    Capteurs,
    /// Force un actionneur tant que le doigt reste, moteur arrêté.
    Maintien(u8),
    /// État de l'antidémarrage (`21 24`), en boucle. Lecture seule.
    Antidemarrage,
    /// Temps de charge des injecteurs et temps sous tension (`23`), en boucle.
    Charge,
    /// Une impulsion sur un injecteur (1 à 5), moteur arrêté.
    Injecteur(u8),
}

/// Ce que l'application demande à une session ouverte.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Suite {
    Faire(Mode),
    /// Rien pour l'instant : la session est maintenue.
    Attendre,
    Fermer,
}

/// Méthode de l'impulsion basse d'initialisation.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Impulsion {
    /// Octet 0x00 à 360 bauds : durée tenue par la puce FTDI.
    Octet,
    /// État « break » : durée tenue par le téléphone.
    Break,
}

/// Port K-line dont la méthode d'impulsion est réglable.
pub trait PortEssai: PortK {
    fn impulsion(&mut self, _methode: Impulsion) {}
    /// Avant chaque opération ; sert au calculateur simulé.
    fn preparer(&mut self, _mode: Mode) {}
}

/// Une ligne de trace (traces/FORMAT.md).
#[derive(Debug, Clone, PartialEq)]
pub struct Echange {
    pub t_ms: i64,
    pub sens: &'static str,
    pub hex: String,
    pub etiquette: String,
    pub code: &'static str,
}

/// Destinataire des résultats d'un essai.
pub trait Sortie {
    fn ligne(&mut self, texte: &str);
    /// Mesures, remplacées à chaque cycle : une ligne d'en-tête, puis
    /// `identifiant⇥nom⇥valeur⇥unité⇥réserve`.
    fn tableau(&mut self, texte: &str);
    /// Défauts, remplacés à chaque lecture : `code⇥état⇥libellé⇥réserve`.
    fn defauts(&mut self, texte: &str);
    /// Garde la liste lue avant l'effacement. `false` : rien ne sera effacé.
    fn garder(&mut self, liste: &str) -> bool;
    /// Issue d'un effacement, après la relecture éventuelle :
    /// `verdict⇥nombre avant⇥motif⇥conseil` (conseil facultatif), verdict `fait`, `refuse`, `impossible`
    /// (rien n'a été envoyé) ou `incertain` (envoyé, relecture impossible).
    fn effacement(&mut self, texte: &str);
    /// Carto annoncée : `programme⇥carburant⇥homologation⇥famille⇥moteur prévu⇥profil`,
    /// famille et moteur vides si le code est inconnu, profil à 1 si le programme en a
    /// un. Remis à chaque session ; tout est vide et profil à 0 si elle n'est pas lue.
    fn carto(&mut self, texte: &str);
    fn trace(&mut self, echange: &Echange);
    /// Avancement d'une lecture de la mémoire, en octets.
    fn progres(&mut self, lus: usize, total: usize);
    /// Mémoire lue en entier. Elle contient le VIN et le codage antidémarrage.
    fn memoire(&mut self, octets: &[u8]);
    fn continuer(&mut self) -> bool;
    /// Opération suivante sur la session ouverte ; attend au plus un court instant.
    fn suivant(&mut self) -> Suite {
        Suite::Fermer
    }
    /// Fin d'une opération demandée par [`Sortie::suivant`].
    fn fini(&mut self, _reussi: bool) {}
    /// La session s'est perdue avant que l'opération demandée commence : rien n'en a
    /// été envoyé, elle est à refaire sur une nouvelle session.
    fn rendre(&mut self) {}
    /// Doigt posé sur « Maintenir » ([`Mode::Maintien`]).
    fn appuye(&mut self) -> bool {
        true
    }
}

#[derive(Clone, Default)]
pub(crate) struct Tampon(Rc<RefCell<Vec<Echange>>>);

pub fn hexa(octets: &[u8]) -> String {
    let mut s = String::new();
    for (i, o) in octets.iter().enumerate() {
        let _ = write!(s, "{}{o:02X}", if i > 0 { " " } else { "" });
    }
    s
}

impl Tampon {
    fn ajouter(&self, sens: &'static str, octets: &[u8], etiquette: String, code: &'static str) {
        let t_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_or(0, |d| d.as_millis() as i64);
        self.0.borrow_mut().push(Echange {
            t_ms,
            sens,
            hex: hexa(octets),
            etiquette,
            code,
        });
    }

    fn oublier(&self) {
        self.0.borrow_mut().clear();
    }

    pub(crate) fn vider(&self, sortie: &mut impl Sortie) {
        for e in self.0.borrow_mut().drain(..) {
            sortie.trace(&e);
        }
    }
}

impl Journal for Tampon {
    fn tx(&mut self, trame: &[u8], etiquette: &'static str) {
        self.ajouter("tx", trame, etiquette.into(), "");
    }
    fn rx(&mut self, trame: &[u8], etiquette: &'static str) {
        self.ajouter("rx", trame, format!("Réponse : {etiquette}"), "");
    }
    fn info(&mut self, message: &'static str) {
        self.ajouter("info", &[], message.into(), "");
    }
    fn erreur(&mut self, erreur: &Erreur, etiquette: &'static str, octets: &[u8]) {
        let code = match erreur {
            Erreur::EchoIncorrect => "echo_incorrect",
            Erreur::PasDeReponse => "pas_de_reponse",
            Erreur::ReponseInvalide => "reponse_invalide",
            Erreur::ReponseIncomplete => "reponse_incomplete",
            Erreur::SommeFausse => "somme_fausse",
            Erreur::ServiceInattendu => "service_inattendu",
            Erreur::TrameInterdite | Erreur::ReponseNegative { .. } => "",
        };
        self.ajouter("erreur", octets, format!("{erreur} ({etiquette})"), code);
    }
}

/// Clé lue dans la table importée (clé du seed `s` aux octets `2s` et `2s+1`).
pub fn cle_de(table: &[u8], seed: u16) -> u16 {
    let i = usize::from(seed) * 2;
    match table.get(i..i + 2) {
        Some(o) => u16::from_be_bytes([o[0], o[1]]),
        None => 0,
    }
}

/// Ouvre une session, déroule `mode`, puis les opérations de [`Sortie::suivant`]
/// sans rouvrir. La session est maintenue entre deux, et rendue à la fermeture
/// demandée ou dès que le calculateur ne répond plus. Renvoie `true` si `mode`
/// a réussi.
pub fn executer<P: PortEssai, S: Sortie>(
    port: P,
    mode: Mode,
    generer_cle: impl Fn(u16) -> u16,
    sortie: &mut S,
) -> bool {
    let mut port = port;
    port.preparer(mode);
    let tampon = Tampon::default();
    let mut session = Session::new(LigneK::avec_journal(port, tampon.clone()));

    let mut ouverte = false;
    let mut meilleure = None;
    for essai in 0..ESSAIS_INIT {
        if !sortie.continuer() {
            return false;
        }
        if essai > 0 {
            let refus = matches!(
                meilleure,
                Some(Erreur::ReponseNegative { service: 0x81, .. })
            );
            session.ligne.port.attendre_ms(if refus {
                PAUSE_APRES_REFUS_MS
            } else {
                PAUSE_ENTRE_ESSAIS_MS
            });
        }
        let methode = if essai % 2 == 0 {
            Impulsion::Octet
        } else {
            Impulsion::Break
        };
        session.ligne.port.impulsion(methode);
        let resultat = session.ouvrir(&generer_cle);
        tampon.vider(sortie);
        match resultat {
            Ok(()) => {
                sortie.ligne(&format!("✓ Session ouverte (impulsion : {methode:?})"));
                ouverte = true;
                break;
            }
            Err(e) => {
                // Session précédente restée ouverte, ou ouverture interrompue en route.
                if matches!(e, Erreur::ReponseNegative { .. }) || session.seed().is_some() {
                    session.fermer();
                    tampon.vider(sortie);
                }
                sortie.ligne(&format!("Essai {} ({methode:?}) : {e}", essai + 1));
                meilleure = Some(e);
                // Ligne non alimentée, ou calculateur joint mais clé refusée :
                // insister ne sert à rien.
                if matches!(
                    e,
                    Erreur::EchoIncorrect | Erreur::ReponseNegative { service: 0x27, .. }
                ) {
                    break;
                }
            }
        }
    }
    if !ouverte {
        if let Some(e) = meilleure {
            sortie.ligne(conseil(e, session.seed().is_some()));
        }
        return false;
    }

    // Le programme décide de ce qui peut être lu et des bits affichés.
    let profil = carto(&mut session, &tampon, sortie);

    let reussi = operation(&mut session, mode, profil, &generer_cle, &tampon, sortie);
    sortie.fini(reussi);
    if reussi || vivante(&mut session, &tampon, sortie) {
        maintenir_session(&mut session, profil, &generer_cle, &tampon, sortie);
    }
    // Sans cela, le calculateur refuse l'ouverture suivante.
    session.fermer();
    tampon.vider(sortie);
    reussi
}

/// Attend les opérations suivantes. Revient à la fermeture demandée ou à la perte
/// de la session.
fn maintenir_session<P: PortEssai, S: Sortie>(
    session: &mut Session<P, Tampon>,
    profil: Option<Profil>,
    generer_cle: &impl Fn(u16) -> u16,
    tampon: &Tampon,
    sortie: &mut S,
) {
    let mut dernier = Instant::now();
    loop {
        match sortie.suivant() {
            Suite::Fermer => return,
            Suite::Faire(mode) => {
                // Une session restée sans échange est vérifiée avant de servir.
                if dernier.elapsed() >= MAINTIEN_SESSION && !vivante(session, tampon, sortie) {
                    sortie.rendre();
                    return;
                }
                session.ligne.port.preparer(mode);
                session.ligne.port.attendre_ms(ATTENTE_ENTRE_SERIE_MS);
                if mode == Mode::Mesures {
                    sortie.ligne("✓ Session ouverte (déjà)");
                }
                let reussi = operation(session, mode, profil, generer_cle, tampon, sortie);
                sortie.fini(reussi);
                if !reussi && !vivante(session, tampon, sortie) {
                    return;
                }
                dernier = Instant::now();
            }
            Suite::Attendre => {
                if dernier.elapsed() >= MAINTIEN_SESSION {
                    if !vivante(session, tampon, sortie) {
                        sortie.ligne("Session perdue, rouverte à la prochaine lecture.");
                        return;
                    }
                    dernier = Instant::now();
                }
            }
        }
    }
}

/// Lecture du régime, qui garde la session ouverte. Seuls ses échecs sont tracés.
fn vivante<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    for _ in 0..ESSAIS_REGIME {
        session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
        if session.lire(liste_blanche::LECTURE_REGIME).is_ok() {
            tampon.oublier();
            return true;
        }
        tampon.vider(sortie);
    }
    false
}

fn operation<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    mode: Mode,
    profil: Option<Profil>,
    generer_cle: &impl Fn(u16) -> u16,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let bits = profil.unwrap_or_else(profils::reference);
    match mode {
        Mode::Compatibilite => {
            injecteurs(session, tampon, sortie);
            options(session, tampon, sortie, bits);
            identification(session, tampon, sortie);
            true
        }
        Mode::Defauts => defauts(session, tampon, sortie),
        Mode::Mesures => mesures(session, tampon, sortie),
        Mode::Carburant => memoire(session, carto::CARBURANT, generer_cle, tampon, sortie),
        Mode::Sauvegarde => memoire(session, MEMOIRE_DEBUT, generer_cle, tampon, sortie),
        Mode::Effacement => effacement(session, tampon, sortie),
        Mode::Serie => serie(session, generer_cle, tampon, sortie),
        Mode::Options => {
            injecteurs(session, tampon, sortie);
            options(session, tampon, sortie, bits)
        }
        Mode::Contacteurs => direct::contacteurs(session, tampon, sortie, bits),
        Mode::Air => direct::air(session, tampon, sortie),
        Mode::CompteTours => direct::compte_tours(session, tampon, sortie),
        Mode::Organes => direct::organes(session, tampon, sortie, bits),
        Mode::Capteurs => direct::capteurs(session, tampon, sortie),
        Mode::Charge => direct::charge(session, tampon, sortie, profil),
        Mode::Antidemarrage => direct::antidemarrage(session, tampon, sortie),
        Mode::Maintien(id) => {
            let max = direct::duree_max(id);
            direct::maintenir(session, tampon, sortie, id, max)
        }
        Mode::Injecteur(n) => direct::injecteur(session, tampon, sortie, n),
    }
}

fn conseil(erreur: Erreur, seed_recu: bool) -> &'static str {
    match erreur {
        Erreur::EchoIncorrect => {
            "Pas d'écho K-line. C'est normal hors de la voiture : le cordon a besoin du 12 V \
             de la prise OBD. Ce résultat ne dit pas que le cordon est incompatible."
        }
        Erreur::ReponseNegative { service: 0x27, .. } => {
            "✗ Clé refusée : réimportez la table des clés."
        }
        Erreur::ReponseNegative { service: 0x81, .. } => {
            "✗ Le calculateur refuse l'ouverture, sans doute une session encore ouverte. \
             Si cela persiste, coupez le contact 10 s."
        }
        _ if seed_recu => "✗ Le calculateur répond mais la session échoue après le seed.",
        _ => {
            "✗ Écho correct mais pas de session : contact mis ? Sinon, coupez-le 10 s et recommencez."
        }
    }
}

fn memoire<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    debut: u32,
    generer_cle: &impl Fn(u16) -> u16,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let resultat = carto::lire(
        session,
        debut,
        |s| {
            s.fermer();
            s.ouvrir(generer_cle)
        },
        |_, lus, total| {
            tampon.vider(sortie);
            sortie.progres(lus, total);
            sortie.continuer()
        },
    );
    tampon.vider(sortie);
    match resultat {
        Ok(image) => {
            sortie.ligne(if carto::somme_carburant_juste(&image) {
                "✓ Lecture terminée, somme de la partie carburant juste"
            } else {
                "Lecture terminée, somme de la partie carburant fausse"
            });
            sortie.memoire(&image);
            true
        }
        Err(e) => {
            sortie.ligne(&format!("✗ Lecture de la carto : {e}"));
            false
        }
    }
}

/// Lit les identifiants de [`liste_blanche::LIDS_SERIE`] et remet chacun aussitôt
/// (`sortie.tableau` : `identifiant⇥réponse ou motif`) : ce qui est lu reste si la
/// liaison tombe. Un refus n'arrête rien ; après 3 silences, la session est rouverte
/// une fois.
fn serie<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    generer_cle: &impl Fn(u16) -> u16,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let total = liste_blanche::LIDS_SERIE.len();
    let mut silences = 0;
    let mut rouverte = false;
    for (rang, &identifiant) in liste_blanche::LIDS_SERIE.iter().enumerate() {
        if !sortie.continuer() {
            return false;
        }
        session.ligne.port.attendre_ms(ATTENTE_ENTRE_SERIE_MS);
        let resultat = session.lire(&[0x02, 0x21, identifiant]);
        tampon.vider(sortie);
        let valeur = match resultat {
            Ok(r) => {
                silences = 0;
                hexa(&sans_vin(r.octets()))
            }
            Err(e @ Erreur::ReponseNegative { .. }) => {
                silences = 0;
                e.to_string()
            }
            Err(e) => {
                silences += 1;
                e.to_string()
            }
        };
        sortie.tableau(&format!("{identifiant:02X}\t{valeur}"));
        sortie.progres(rang + 1, total);
        if silences >= SILENCES_MAX {
            if rouverte {
                sortie.ligne("✗ Série : liaison perdue");
                return false;
            }
            rouverte = true;
            silences = 0;
            session.fermer();
            let resultat = session.ouvrir(generer_cle);
            tampon.vider(sortie);
            if let Err(e) = resultat {
                sortie.ligne(&format!("✗ Série : liaison perdue ({e})"));
                return false;
            }
        }
    }
    sortie.ligne("✓ Série : étape lue");
    true
}

/// Masque en `FF` une suite de 17 caractères qui ressemble à un VIN.
fn sans_vin(octets: &[u8]) -> Vec<u8> {
    let mut copie = octets.to_vec();
    let vin = |o: &u8| o.is_ascii_digit() || (o.is_ascii_uppercase() && !b"IOQ".contains(o));
    let mut debut = 0;
    while debut < octets.len() {
        let n = octets[debut..].iter().take_while(|o| vin(o)).count();
        if n >= 17 {
            copie[debut + 3..debut + n].fill(0xFF);
        }
        debut += n.max(1);
    }
    copie
}

/// Nom de la carto et profil du programme. Un échec n'invalide pas la connexion.
fn carto<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> Option<Profil> {
    session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
    let resultat = session.lire_identite();
    tampon.vider(sortie);
    // La requête suivante part sinon aussitôt après la réponse.
    session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
    match resultat {
        Ok(i) => {
            let profil = profils::profil([i.programme(), i.carburant()]);
            sortie.carto(&format!(
                "{}\t{}\t{}\t{}\t{}\t{}",
                i.programme(),
                i.carburant(),
                i.homologation(),
                i.famille().unwrap_or(""),
                i.moteur_prevu().unwrap_or(""),
                u8::from(profil.is_some()),
            ));
            profil
        }
        Err(e) => {
            sortie.ligne(&format!("Nom de la carto non lu : {e}"));
            sortie.carto("\t\t\t\t\t0");
            None
        }
    }
}

/// Codage des injecteurs, brut : noté au journal pour garder une copie.
fn injecteurs<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) {
    session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
    let resultat = session.lire(liste_blanche::LECTURE_INJECTEURS);
    tampon.vider(sortie);
    match resultat {
        Ok(r) => {
            sortie.ligne(&format!(
                "✓ Codage des injecteurs (21 3D, brut) : {}",
                hexa(r.octets())
            ));
            if let Some(t) = direct::injecteurs(r.octets()) {
                sortie.tableau(&t);
            }
        }
        Err(e) => sortie.ligne(&format!("✗ Codage des injecteurs non lu : {e}")),
    }
}

/// VIN (`1A 87`), pour l'écran seulement : il n'entre ni dans les lignes ni dans les
/// traces. Un échec n'invalide pas la connexion.
fn identification<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) {
    session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
    let resultat = session.lire(liste_blanche::LECTURE_IDENTIFICATION);
    tampon.vider(sortie);
    match resultat {
        Ok(r) => match vin(r.octets()) {
            Some(v) => {
                sortie.ligne("✓ VIN lu");
                sortie.tableau(&format!("vin\t{v}\n"));
            }
            // La forme seule, pour établir le format sans rien divulguer.
            None => {
                sortie.ligne(&format!("VIN non reconnu, forme : {}", forme(r.octets())));
                // Le contenu va à l'écran seulement, pour repérer le VIN à l'œil.
                sortie.tableau(&format!("vin\t{}\n", brut(r.octets())));
            }
        },
        Err(e) => sortie.ligne(&format!("VIN non lu : {e}")),
    }
}

/// VIN de la réponse : 11 caractères en ASCII qui commencent par `SAL` (Land Rover),
/// puis les 6 chiffres du numéro de série en BCD sur 3 octets.
fn vin(octets: &[u8]) -> Option<String> {
    let admis = |o: &u8| (o.is_ascii_digit() || o.is_ascii_uppercase()) && !b"IOQ".contains(o);
    octets.windows(14).find_map(|f| {
        let (tete, serie) = f.split_at(11);
        let bcd = |o: &u8| o >> 4 <= 9 && o & 0x0F <= 9;
        (tete.starts_with(b"SAL") && tete.iter().all(admis) && serie.iter().all(bcd)).then(|| {
            let mut v: String = tete.iter().map(|&o| char::from(o)).collect();
            v.extend(serie.iter().map(|o| format!("{o:02X}")));
            v
        })
    })
}

/// `?texte|hexa` des données de la réponse, sans longueur, service ni somme.
fn brut(octets: &[u8]) -> String {
    let fin = octets.len().saturating_sub(1);
    let donnees = octets.get(3..fin).unwrap_or(&[]);
    let texte: String = donnees
        .iter()
        .map(|&o| {
            if o.is_ascii_graphic() && o != b'|' {
                char::from(o)
            } else {
                '·'
            }
        })
        .collect();
    let hexa: Vec<String> = donnees.iter().map(|o| format!("{o:02X}")).collect();
    format!("?{texte}|{}", hexa.join(" "))
}

/// `x` pour un caractère imprimable, `.` pour le reste.
fn forme(octets: &[u8]) -> String {
    octets
        .iter()
        .map(|o| if o.is_ascii_graphic() { 'x' } else { '.' })
        .collect()
}

/// Options (`21 20`). Un échec n'invalide pas la connexion.
fn options<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
    profil: Profil,
) -> bool {
    session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
    let resultat = session.lire(liste_blanche::LECTURE_OPTIONS);
    tampon.vider(sortie);
    match resultat {
        Ok(r) => {
            sortie.ligne(&format!(
                "✓ Options du calculateur (21 20) : {}",
                hexa(r.octets())
            ));
            match direct::options(r.octets(), profil) {
                Some(t) => sortie.tableau(&t),
                None => return false,
            }
            true
        }
        Err(e) => {
            sortie.ligne(&format!("✗ Options du calculateur non lues : {e}"));
            false
        }
    }
}

fn defauts<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let resultat = session.lire_defauts();
    tampon.vider(sortie);
    let carte = match resultat {
        Ok(c) => c,
        Err(e) => {
            sortie.ligne(&format!("✗ Lecture des défauts : {e}"));
            return false;
        }
    };
    sortie.ligne(&format!("{} défaut(s) signalé(s)", carte.nombre()));
    sortie.defauts(&liste_defauts(&carte));
    for d in carte.defauts() {
        let etat = match d.etat {
            Etat::Memorise => "mémorisé",
            Etat::Present => "présent",
            Etat::Inconnu => "état inconnu",
        };
        let libelle = d.libelle.unwrap_or("défaut non décrit par les sources");
        let mut ligne = format!("{:02}-{}  {etat}  {libelle}", d.octet, d.bit);
        if !d.a_verifier.is_empty() {
            let _ = write!(ligne, "  (à vérifier : {})", d.a_verifier);
        }
        if d.octet <= 6 {
            ligne.push_str("  (NNN : libellé 1-x à 6-x peu fiable)");
        }
        sortie.ligne(&ligne);
    }
    true
}

/// Efface les défauts, moteur arrêté et liste gardée. Renvoie `true` si la
/// relecture a abouti après un effacement non refusé.
fn effacement<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let lue = session.lire_defauts();
    tampon.vider(sortie);
    let avant = match lue {
        Ok(c) => c,
        Err(e) => return impossible(sortie, &format!("Défauts non lus : {e}")),
    };
    sortie.defauts(&liste_defauts(&avant));
    if avant.nombre() == 0 {
        return impossible(sortie, "Aucun défaut à effacer");
    }
    // Un régime inconnu n'autorise jamais l'effacement.
    match regime(session, tampon, sortie) {
        Some(0.0) => {}
        Some(v) => {
            return conseiller(
                sortie,
                &format!("Moteur tournant : {v:.0} tr/min"),
                "Coupe le moteur, remets le contact, recommence.",
            );
        }
        None => {
            return conseiller(
                sortie,
                "Régime non lu",
                "Moteur arrêté, contact mis, recommence.",
            );
        }
    }
    if !sortie.garder(&liste_defauts(&avant)) {
        return impossible(sortie, "Liste non gardée");
    }
    if !sortie.continuer() {
        return impossible(sortie, "Arrêt demandé");
    }
    let reponse = session.effacer_defauts(&avant);
    tampon.vider(sortie);
    session.ligne.port.attendre_ms(ATTENTE_APRES_EFFACEMENT_MS);
    let relue = session.lire_defauts();
    tampon.vider(sortie);
    let n = avant.nombre();
    let motif = match &reponse {
        Ok(()) => String::new(),
        Err(e) => e.to_string(),
    };
    let apres = match relue {
        Ok(c) => c,
        Err(e) => {
            sortie.ligne(&format!("✗ Effacement envoyé, relecture impossible : {e}"));
            sortie.effacement(&format!("incertain\t{n}\t{motif}"));
            return false;
        }
    };
    sortie.defauts(&liste_defauts(&apres));
    // Sans réponse franche, seule une carte changée prouve l'effacement.
    let refuse = match reponse {
        Ok(()) => false,
        Err(Erreur::ReponseNegative { code, .. }) if code != REPONSE_EN_ATTENTE => true,
        Err(_) => apres == avant,
    };
    if refuse {
        sortie.ligne(&format!("✗ Défauts non effacés : {motif}"));
        sortie.effacement(&format!("refuse\t{n}\t{motif}"));
    } else {
        sortie.ligne(&format!(
            "✓ Effacement : {n} défaut(s) avant, {} après",
            apres.nombre()
        ));
        sortie.effacement(&format!("fait\t{n}\t{motif}"));
    }
    !refuse
}

/// Régime en tr/min, relu jusqu'à [`ESSAIS_REGIME`] fois : demandé trop tôt après
/// les défauts, le calculateur ne répond pas toujours.
pub(crate) fn regime<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> Option<f32> {
    for _ in 0..ESSAIS_REGIME {
        session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
        let reponse = session.lire(liste_blanche::LECTURE_REGIME);
        tampon.vider(sortie);
        let lu = reponse.ok().and_then(|r| {
            donnees::mesures_de(liste_blanche::LECTURE_REGIME).find_map(|m| m.decoder(r.octets()))
        });
        if lu.is_some() {
            return lu;
        }
    }
    None
}

fn impossible<S: Sortie>(sortie: &mut S, motif: &str) -> bool {
    conseiller(sortie, motif, "")
}

/// Rien n'a été envoyé : le motif, et ce qu'il faut faire s'il y a quelque chose à faire.
fn conseiller<S: Sortie>(sortie: &mut S, motif: &str, conseil: &str) -> bool {
    let suite = if conseil.is_empty() {
        String::new()
    } else {
        format!(". {conseil}")
    };
    sortie.ligne(&format!("✗ Défauts non effacés : {motif}{suite}"));
    sortie.effacement(&format!("impossible\t0\t{motif}\t{conseil}"));
    false
}

/// Carte des défauts sous la forme attendue par [`Sortie::defauts`].
fn liste_defauts(carte: &CarteDefauts) -> String {
    let mut liste = String::new();
    for d in carte.defauts() {
        let etat = match d.etat {
            Etat::Memorise => "memorise",
            Etat::Present => "present",
            Etat::Inconnu => "inconnu",
        };
        let mut reserve = d.a_verifier.to_string();
        if d.octet <= 6 {
            if !reserve.is_empty() {
                reserve.push_str(" ; ");
            }
            reserve.push_str("libellé peu fiable sur NNN");
        }
        let _ = writeln!(
            liste,
            "{:02}-{}\t{etat}\t{}\t{reserve}",
            d.octet,
            d.bit,
            d.libelle.unwrap_or("Aucune source ne décrit ce défaut"),
        );
    }
    liste
}

/// Requêtes de mesure de la liste blanche (service 21) : ni défauts ni nom de carto.
pub fn lectures() -> impl Iterator<Item = &'static [u8]> {
    liste_blanche::TRAMES_FIXES
        .iter()
        .map(|(trame, _)| *trame)
        .filter(|t| {
            t.len() == 3
                && t[1] == 0x21
                && *t != liste_blanche::LECTURE_DEFAUTS
                && *t != liste_blanche::LECTURE_CARTO
                && *t != liste_blanche::LECTURE_OPTIONS
                && *t != liste_blanche::LECTURE_INJECTEURS
        })
}

fn mesures<P: PortK, S: Sortie>(
    session: &mut Session<P, Tampon>,
    tampon: &Tampon,
    sortie: &mut S,
) -> bool {
    let requetes: Vec<&[u8]> = lectures().collect();
    let mut refus = vec![0u32; requetes.len()];
    let mut erreurs = 0;
    let mut cycles = 0u32;
    let mut reponses = 0u32;
    let mut carte_connue = None;
    while sortie.continuer() {
        if cycles.is_multiple_of(CYCLES_ENTRE_DEFAUTS) {
            let resultat = session.lire_defauts();
            tampon.vider(sortie);
            match resultat {
                Ok(carte) if carte_connue != Some(carte) => {
                    sortie.ligne(&format!("{} défaut(s) signalé(s)", carte.nombre()));
                    sortie.defauts(&liste_defauts(&carte));
                    carte_connue = Some(carte);
                }
                Ok(_) => {}
                Err(e) => sortie.ligne(&format!("Lecture des défauts : {e}")),
            }
        }
        let mut tableau = String::new();
        for (i, requete) in requetes.iter().enumerate() {
            // Arrêt demandé : un cycle coupé ne doit pas remplacer le dernier complet.
            if !sortie.continuer() {
                return true;
            }
            if refus[i] >= MAX_REFUS {
                continue;
            }
            if [
                liste_blanche::LECTURE_VITESSE,
                liste_blanche::LECTURE_INJECTION,
                liste_blanche::LECTURE_ERREUR_REGIME,
                // Restées sans réponse une fois sur la voiture (01/01, 0.11.0).
                liste_blanche::LECTURE_TEMPERATURES,
                liste_blanche::LECTURE_EQUILIBRAGE,
            ]
            .contains(requete)
            {
                session.ligne.port.attendre_ms(ATTENTE_LECTURE_FRAGILE_MS);
            }
            let resultat = session.lire(requete);
            tampon.vider(sortie);
            match resultat {
                Ok(reponse) => {
                    erreurs = 0;
                    refus[i] = 0;
                    reponses += 1;
                    for m in donnees::mesures_de(requete) {
                        if let Some(v) = m.decoder(reponse.octets()) {
                            // Un capteur d'air extérieur absent se lit -50 °C (NNN de Defender).
                            if m.ident == "air_exterieur" && v < -45.0 {
                                let _ = writeln!(
                                    tableau,
                                    "{}\t{}\tabsent\t\t{}",
                                    m.ident, m.nom, m.a_verifier
                                );
                                continue;
                            }
                            let _ = writeln!(
                                tableau,
                                "{}\t{}\t{v:.*}\t{}\t{}",
                                m.ident,
                                m.nom,
                                usize::from(m.decimales),
                                m.unite,
                                m.a_verifier
                            );
                        }
                    }
                }
                Err(e @ Erreur::ReponseNegative { .. }) => {
                    refus[i] += 1;
                    if refus[i] == MAX_REFUS {
                        sortie.ligne(&format!("Requête {} abandonnée : {e}", hexa(requete)));
                    }
                }
                Err(e) => {
                    erreurs += 1;
                    sortie.ligne(&format!("{} : {e}", hexa(requete)));
                    if erreurs >= MAX_ERREURS {
                        sortie.ligne("✗ Session perdue.");
                        return false;
                    }
                }
            }
        }
        if refus.iter().all(|&n| n >= MAX_REFUS) {
            sortie.ligne("✗ Toutes les lectures sont refusées.");
            return false;
        }
        cycles += 1;
        sortie.tableau(&format!("Cycle {cycles}, {reponses} réponses\n{tableau}"));
        session.ligne.port.attendre_ms(PAUSE_ENTRE_CYCLES_MS);
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::scenario::Rejeu;
    use td5_protocole::simulateur::{CLE, PortSimule, SEED};

    impl PortEssai for PortSimule {}

    #[derive(Default)]
    struct Recueil {
        lignes: Vec<String>,
        tableaux: Vec<String>,
        cartos: Vec<String>,
        image: Vec<u8>,
        sans_limite: bool,
        trace: Vec<Echange>,
        appels: u32,
        listes: Vec<String>,
        issues: Vec<String>,
        refuse_de_garder: bool,
        trace_au_garde: Option<usize>,
    }

    impl Sortie for Recueil {
        fn ligne(&mut self, texte: &str) {
            self.lignes.push(texte.into());
        }
        fn tableau(&mut self, texte: &str) {
            self.tableaux.push(texte.into());
        }
        fn trace(&mut self, echange: &Echange) {
            self.trace.push(echange.clone());
        }
        fn defauts(&mut self, texte: &str) {
            self.listes.push(texte.into());
        }
        fn garder(&mut self, _: &str) -> bool {
            self.trace_au_garde = Some(self.trace.len());
            !self.refuse_de_garder
        }
        fn effacement(&mut self, texte: &str) {
            self.issues.push(texte.into());
        }
        fn progres(&mut self, _: usize, _: usize) {}
        fn memoire(&mut self, octets: &[u8]) {
            self.image = octets.to_vec();
        }
        fn carto(&mut self, texte: &str) {
            self.cartos.push(texte.into());
        }
        fn continuer(&mut self) -> bool {
            self.appels += 1;
            self.sans_limite || self.appels < 200
        }
    }

    fn cle(seed: u16) -> u16 {
        if seed == SEED { CLE } else { 0 }
    }

    #[test]
    fn compatibilite() {
        let mut r = Recueil::default();
        assert!(
            executer(PortSimule::new(), Mode::Compatibilite, cle, &mut r),
            "{:?}",
            r.lignes
        );
        assert!(
            r.trace
                .iter()
                .any(|e| e.sens == "tx" && e.hex == "81 13 F7 81 0C")
        );
        assert_eq!(
            r.cartos,
            ["sttlp009\tsthle022\t0000\tDefender, boîte manuelle, Europe, EU2\t10P\t1"]
        );
    }

    /// Le simulateur ne répond pas à la lecture des défauts : l'essai doit le dire.
    #[test]
    fn defauts_refuses() {
        let mut r = Recueil::default();
        assert!(!executer(PortSimule::new(), Mode::Defauts, cle, &mut r));
        assert!(
            r.lignes.last().unwrap().contains("code 11"),
            "{:?}",
            r.lignes
        );
    }

    #[test]
    fn lectures_autorisees() {
        let l: Vec<_> = lectures().collect();
        assert_eq!(l.len(), 13);
        assert!(donnees::requetes().all(|r| l.contains(&&r[..])));
    }

    #[test]
    fn vin_ascii_puis_serie_en_bcd() {
        let mut r = vec![0x16, 0x5A, 0x87, 0x01];
        r.extend(b"AB1SALEXEMPLE0\x12\x34\x56\x00");
        assert_eq!(vin(&r).as_deref(), Some("SALEXEMPLE0123456"));
        // Série qui n'est pas du BCD : rien d'inventé.
        assert_eq!(vin(b"SALEXEMPLE0\xFF\xFF\xFF"), None);
        assert_eq!(vin(b"\x01ABC"), None);
        assert_eq!(brut(&[5, 0x5A, 0x87, b'A', 0, 0x12, 9]), "?A··|41 00 12");
    }

    #[test]
    fn mesures_en_boucle() {
        let mut r = Recueil::default();
        assert!(
            executer(PortSimule::new(), Mode::Mesures, cle, &mut r),
            "{:?}",
            r.lignes
        );
        assert!(r.tableaux[0].contains("749"), "{}", r.tableaux[0]);
        // Format relu par l'application : cinq champs par mesure.
        for ligne in r.tableaux[0].lines().skip(1) {
            assert_eq!(ligne.split('\t').count(), 5, "{ligne}");
        }
    }

    #[test]
    fn liste_des_defauts() {
        let mut octets = [0; td5_protocole::defauts::TAILLE_CARTE];
        octets[0] = 0x40; // 01-7
        let liste = liste_defauts(&CarteDefauts { octets });
        let champs: Vec<_> = liste.trim_end_matches('\n').split('\t').collect();
        assert_eq!(champs.len(), 4, "{liste}");
        assert_eq!((champs[0], champs[1]), ("01-7", "memorise"));
        assert!(champs[3].contains("NNN"), "{liste}");
    }

    #[test]
    fn cle_refusee() {
        let mut r = Recueil::default();
        assert!(!executer(
            PortSimule::new(),
            Mode::Compatibilite,
            |_| 0,
            &mut r
        ));
        assert!(r.lignes.last().unwrap().contains("✗"));
    }

    /// Port muet : un cordon sans 12 V ne renvoie pas d'écho.
    struct Muet;

    impl PortK for Muet {
        fn ecrire(&mut self, _: &[u8]) {}
        fn lire(&mut self, _: &mut [u8]) -> usize {
            0
        }
        fn vider_entree(&mut self) {}
        fn ligne_basse(&mut self, _: bool) {}
        fn attendre_ms(&mut self, _: u32) {}
    }

    impl PortEssai for Muet {}

    #[test]
    fn sans_12v() {
        let mut r = Recueil::default();
        assert!(!executer(Muet, Mode::Compatibilite, cle, &mut r));
        assert_eq!(r.lignes.len(), 2, "un seul essai : {:?}", r.lignes);
        assert!(r.lignes[1].contains("hors de la voiture"));
    }

    /// Calculateur dont la session est restée ouverte : il refuse StartCommunication
    /// tant qu'il n'a pas reçu StopCommunication.
    struct DejaOuvert {
        simule: PortSimule,
        ferme: bool,
        refus: Vec<u8>,
    }

    impl PortK for DejaOuvert {
        fn ecrire(&mut self, octets: &[u8]) {
            if octets == [0x01, 0x82, 0x83] {
                self.ferme = true;
            }
            if !self.ferme && octets.first() == Some(&0x81) {
                self.refus = [octets, &[0x03, 0x7F, 0x81, 0x10, 0x13]].concat();
            } else {
                self.simule.ecrire(octets);
            }
        }
        fn lire(&mut self, tampon: &mut [u8]) -> usize {
            if self.refus.is_empty() {
                return self.simule.lire(tampon);
            }
            let n = tampon.len().min(self.refus.len());
            tampon[..n].copy_from_slice(&self.refus[..n]);
            self.refus.drain(..n);
            n
        }
        fn vider_entree(&mut self) {
            self.simule.vider_entree();
        }
        fn ligne_basse(&mut self, basse: bool) {
            self.simule.ligne_basse(basse);
        }
        fn attendre_ms(&mut self, _: u32) {}
    }

    impl PortEssai for DejaOuvert {}

    /// Calculateur qui se tait à partir de la lecture `muet_a`, `muets` fois.
    struct Coupe {
        simule: PortSimule,
        lectures: u32,
        muet_a: u32,
        muets: u32,
        echo: Vec<u8>,
    }

    impl PortK for Coupe {
        fn ecrire(&mut self, octets: &[u8]) {
            if matches!(octets, [0x02, 0x21, ..]) {
                self.lectures += 1;
                if self.lectures >= self.muet_a && self.muets > 0 {
                    self.muets -= 1;
                    self.echo = octets.to_vec();
                    return;
                }
            }
            self.simule.ecrire(octets);
        }
        fn lire(&mut self, tampon: &mut [u8]) -> usize {
            if self.echo.is_empty() {
                return self.simule.lire(tampon);
            }
            let n = tampon.len().min(self.echo.len());
            tampon[..n].copy_from_slice(&self.echo[..n]);
            self.echo.drain(..n);
            n
        }
        fn vider_entree(&mut self) {
            self.echo.clear();
            self.simule.vider_entree();
        }
        fn ligne_basse(&mut self, basse: bool) {
            self.simule.ligne_basse(basse);
        }
        fn attendre_ms(&mut self, _: u32) {}
    }

    impl PortEssai for Coupe {}

    fn serie_avec(muet_a: u32, muets: u32) -> (bool, Recueil) {
        let mut r = Recueil {
            sans_limite: true,
            ..Recueil::default()
        };
        let port = Coupe {
            simule: PortSimule::new(),
            lectures: 0,
            muet_a,
            muets,
            echo: Vec::new(),
        };
        (executer(port, Mode::Serie, cle, &mut r), r)
    }

    #[test]
    fn serie_complete_avec_refus() {
        let (reussi, r) = serie_avec(1, 0);
        assert!(reussi, "{:?}", r.lignes);
        assert_eq!(r.tableaux.len(), liste_blanche::LIDS_SERIE.len());
        assert!(r.tableaux.iter().any(|l| l.contains("code 11")));
        assert!(r.tableaux.iter().any(|l| l.starts_with("20\t06 61 20")));
    }

    #[test]
    fn serie_reprend_apres_une_coupure() {
        let (reussi, r) = serie_avec(5, 3);
        assert!(reussi, "{:?}", r.lignes);
        assert_eq!(r.tableaux.len(), liste_blanche::LIDS_SERIE.len());
    }

    #[test]
    fn serie_garde_ce_qui_est_lu_si_la_liaison_tombe() {
        // La lecture du nom de la carto, à l'ouverture, compte pour la première.
        let (reussi, r) = serie_avec(6, u32::MAX);
        assert!(!reussi);
        // 4 réponses, 3 silences, réouverture, 3 silences.
        assert_eq!(r.tableaux.len(), 10, "{:?}", r.tableaux);
        assert!(r.lignes.iter().any(|l| l.contains("liaison perdue")));
    }

    #[test]
    fn vin_masque_dans_la_serie() {
        let mut reponse = vec![0x13, 0x61, 0x90];
        reponse.extend_from_slice(b"SALLDHMF8XA123456");
        let masquee = sans_vin(&reponse);
        assert_eq!(&masquee[3..6], b"SAL");
        assert!(masquee[6..].iter().all(|&o| o == 0xFF));
        assert_eq!(sans_vin(b"sttlp009sthle022"), b"sttlp009sthle022");
    }

    #[test]
    fn session_restee_ouverte() {
        let port = DejaOuvert {
            simule: PortSimule::new(),
            ferme: false,
            refus: Vec::new(),
        };
        let mut r = Recueil::default();
        assert!(
            executer(port, Mode::Compatibilite, cle, &mut r),
            "{:?}",
            r.lignes
        );
        assert!(r.lignes[0].contains("code 10"), "{:?}", r.lignes);
        // La session est refermée à la fin.
        assert_eq!(r.trace.iter().filter(|e| e.hex == "01 82 83").count(), 2);
    }

    /// La mémoire lue est remise à l'application, jamais à la trace.
    #[test]
    fn lecture_sans_contenu_dans_la_trace() {
        let mut r = Recueil {
            sans_limite: true,
            ..Recueil::default()
        };
        assert!(
            executer(PortSimule::new(), Mode::Carburant, cle, &mut r),
            "{:?}",
            r.lignes
        );
        assert_eq!(r.image.len(), carto::TAILLE_CARBURANT);
        assert!(
            r.trace
                .iter()
                .any(|e| e.hex.starts_with("05 23 13 C0 00 40"))
        );
        assert!(
            !r.trace
                .iter()
                .any(|e| e.sens == "rx" && e.hex.starts_with("00 "))
        );
    }

    const EFFACEMENT: &str = "14 31 DD 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 22";

    fn effacer(regime: u8, refuse_de_garder: bool) -> (bool, Recueil) {
        let mut r = Recueil {
            sans_limite: true,
            refuse_de_garder,
            ..Recueil::default()
        };
        let port = Rejeu::atelier(regime, false);
        (executer(port, Mode::Effacement, cle, &mut r), r)
    }

    fn envoye(r: &Recueil) -> Option<usize> {
        r.trace
            .iter()
            .position(|e| e.sens == "tx" && e.hex == EFFACEMENT)
    }

    #[test]
    fn effacement_puis_relecture() {
        let (reussi, r) = effacer(0, false);
        assert!(reussi, "{:?}", r.lignes);
        assert_eq!(r.issues, ["fait\t23\t"]);
        assert_eq!(r.listes.len(), 2);
        assert_eq!(r.listes[1].lines().count(), 3, "{}", r.listes[1]);
        // La liste est gardée avant tout envoi de la trame d'effacement.
        assert!(r.trace_au_garde.unwrap() <= envoye(&r).unwrap());
    }

    #[test]
    fn pas_d_effacement_moteur_tournant_ou_liste_perdue() {
        let moteur = "Moteur tournant : 1 tr/min\tCoupe le moteur, remets le contact, recommence.";
        for (regime, refuse, motif) in [(1, false, moteur), (0, true, "Liste non gardée\t")] {
            let (reussi, r) = effacer(regime, refuse);
            assert!(!reussi);
            assert_eq!(r.issues, [format!("impossible\t0\t{motif}")]);
            assert_eq!(envoye(&r), None);
        }
    }

    #[test]
    fn regime_relu_puis_abandon_sans_effacer() {
        // (lectures du régime restées sans réponse, effacement attendu)
        for (silences, efface) in [(1, true), (2, true), (3, false)] {
            let mut r = Recueil {
                sans_limite: true,
                ..Recueil::default()
            };
            let mut port = Rejeu::atelier(0, false);
            port.taire_regime(silences);
            assert_eq!(executer(port, Mode::Effacement, cle, &mut r), efface);
            assert_eq!(envoye(&r).is_some(), efface, "{silences}");
            if !efface {
                assert!(r.issues[0].contains("Régime non lu"), "{:?}", r.issues);
            }
        }
    }

    #[test]
    fn effacement_refuse() {
        let mut r = Recueil {
            sans_limite: true,
            ..Recueil::default()
        };
        // Le simulateur de base lit ses défauts mais refuse la routine.
        let mut port = Rejeu::atelier(0, false);
        port.refuser_effacement();
        assert!(!executer(port, Mode::Effacement, cle, &mut r));
        assert!(r.issues[0].starts_with("refuse\t23\t"), "{:?}", r.issues);
    }

    #[test]
    fn table_de_cles() {
        let mut table = vec![0u8; TAILLE_TABLE_CLES];
        table[usize::from(SEED) * 2..][..2].copy_from_slice(&CLE.to_be_bytes());
        assert_eq!(cle_de(&table, SEED), CLE);
        assert_eq!(cle_de(&[], SEED), 0);
    }

    /// Sortie qui demande d'autres opérations sur la même session.
    struct Enchaine {
        r: Recueil,
        suites: Vec<Suite>,
        issues: Vec<bool>,
    }

    impl Sortie for Enchaine {
        fn ligne(&mut self, t: &str) {
            self.r.ligne(t);
        }
        fn tableau(&mut self, t: &str) {
            self.r.tableau(t);
        }
        fn trace(&mut self, e: &Echange) {
            self.r.trace(e);
        }
        fn defauts(&mut self, t: &str) {
            self.r.defauts(t);
        }
        fn garder(&mut self, t: &str) -> bool {
            self.r.garder(t)
        }
        fn effacement(&mut self, t: &str) {
            self.r.effacement(t);
        }
        fn progres(&mut self, _: usize, _: usize) {}
        fn memoire(&mut self, _: &[u8]) {}
        fn carto(&mut self, t: &str) {
            self.r.carto(t);
        }
        fn continuer(&mut self) -> bool {
            self.r.continuer()
        }
        fn suivant(&mut self) -> Suite {
            let s = self.suites.pop().unwrap_or(Suite::Fermer);
            if s == Suite::Attendre {
                std::thread::sleep(MAINTIEN_SESSION);
            }
            s
        }
        fn fini(&mut self, reussi: bool) {
            self.issues.push(reussi);
        }
    }

    #[test]
    fn une_seule_session_pour_plusieurs_operations() {
        let mut s = Enchaine {
            r: Recueil::default(),
            suites: vec![
                Suite::Faire(Mode::Options),
                Suite::Attendre,
                Suite::Faire(Mode::Options),
            ],
            issues: Vec::new(),
        };
        assert!(executer(
            PortSimule::new(),
            Mode::Compatibilite,
            cle,
            &mut s
        ));
        assert_eq!(s.issues, [true, true, true], "{:?}", s.r.lignes);
        let envois = |hex: &str| {
            s.r.trace
                .iter()
                .filter(|e| e.sens == "tx" && e.hex == hex)
                .count()
        };
        assert_eq!(envois("81 13 F7 81 0C"), 1, "une seule ouverture");
        assert_eq!(envois("01 82 83"), 1, "une seule fermeture, à la fin");
    }

    /// Calculateur simulé que l'on peut rendre muet.
    struct Coupable(PortSimule, Rc<std::cell::Cell<bool>>);

    impl PortK for Coupable {
        fn ecrire(&mut self, o: &[u8]) {
            self.0.ecrire(o);
        }
        fn lire(&mut self, t: &mut [u8]) -> usize {
            if self.1.get() { 0 } else { self.0.lire(t) }
        }
        fn vider_entree(&mut self) {
            self.0.vider_entree();
        }
        fn ligne_basse(&mut self, b: bool) {
            self.0.ligne_basse(b);
        }
        fn attendre_ms(&mut self, ms: u32) {
            self.0.attendre_ms(ms);
        }
    }

    impl PortEssai for Coupable {}

    #[test]
    fn session_perdue_rendue() {
        let muet = Rc::new(std::cell::Cell::new(false));
        struct Coupe(Enchaine, Rc<std::cell::Cell<bool>>);
        impl Sortie for Coupe {
            fn ligne(&mut self, t: &str) {
                self.0.ligne(t);
            }
            fn tableau(&mut self, _: &str) {}
            fn trace(&mut self, _: &Echange) {}
            fn defauts(&mut self, _: &str) {}
            fn garder(&mut self, _: &str) -> bool {
                false
            }
            fn effacement(&mut self, _: &str) {}
            fn progres(&mut self, _: usize, _: usize) {}
            fn memoire(&mut self, _: &[u8]) {}
            fn carto(&mut self, _: &str) {}
            fn continuer(&mut self) -> bool {
                true
            }
            fn suivant(&mut self) -> Suite {
                self.1.set(true);
                self.0.suivant()
            }
        }
        let mut s = Coupe(
            Enchaine {
                r: Recueil::default(),
                suites: vec![Suite::Faire(Mode::Options), Suite::Attendre],
                issues: Vec::new(),
            },
            muet.clone(),
        );
        executer(
            Coupable(PortSimule::new(), muet),
            Mode::Compatibilite,
            cle,
            &mut s,
        );
        assert!(
            s.0.r.lignes.last().unwrap().contains("Session perdue"),
            "{:?}",
            s.0.r.lignes
        );
        // Rendue sans exécuter l'opération en attente.
        assert_eq!(s.0.suites.len(), 1);
    }
}
