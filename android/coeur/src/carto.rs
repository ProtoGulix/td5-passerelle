// SPDX-License-Identifier: GPL-3.0-or-later
//! Lecture de la cartographie (lecture seule) et comparaison à un `.map` Nanocom.
//!
//! Portage de `tools/python/td5/carto.py` ; faits de format et d'adresses dans
//! docs/cartographie-nnn.md.

use td5_protocole::liste_blanche::{MEMOIRE_DEBUT, MEMOIRE_FIN};
use td5_protocole::session::donnees_memoire;
use td5_protocole::{Erreur, Journal, PortK, Session};

/// Début de la partie carburant.
pub const CARBURANT: u32 = 0x13_C000;
/// Octets d'une lecture complète et d'une lecture de la seule partie carburant.
pub const TAILLE_COMPLETE: usize = (MEMOIRE_FIN - MEMOIRE_DEBUT) as usize;
pub const TAILLE_CARBURANT: usize = (MEMOIRE_FIN - CARBURANT) as usize;

const TAILLE_MAP: usize = 118_798;
const MAP_PROGRAMME: usize = 0x9;
const MAP_CARBURANT: usize = 0x1_9010;

/// Réponses identiques successives exigées : la somme K-line, sur 8 bits, ne
/// suffit pas à garantir une sauvegarde.
const LECTURES: u32 = 2;
const ESSAIS_BLOC: u32 = 3;
const REOUVERTURES: u32 = 5;
const PAUSE_ERREUR_MS: u32 = 500;
/// Réponse négative « occupé, répétez la demande » (ISO 14230).
const OCCUPE: u8 = 0x21;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Echec {
    /// Arrêt demandé.
    Arret,
    /// Deux lectures d'un même bloc ne concordent jamais.
    Instable(u32),
    Liaison(Erreur),
}

impl std::fmt::Display for Echec {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Echec::Arret => f.write_str("arrêt demandé"),
            Echec::Instable(a) => write!(f, "lecture instable à l'adresse {a:06X}"),
            Echec::Liaison(e) => e.fmt(f),
        }
    }
}

/// (adresse, taille) des lectures : blocs de 64 octets, puis de 16 sur la dernière page.
pub fn blocs(debut: u32) -> impl Iterator<Item = (u32, u8)> {
    let mut adresse = debut;
    std::iter::from_fn(move || {
        if adresse >= MEMOIRE_FIN {
            return None;
        }
        let bloc = (adresse, if adresse < 0x13_FF00 { 0x40 } else { 0x10 });
        adresse += u32::from(bloc.1);
        Some(bloc)
    })
}

fn lire_bloc<P: PortK, J: Journal>(
    session: &mut Session<P, J>,
    adresse: u32,
    taille: u8,
) -> Result<Vec<u8>, Echec> {
    let mut precedent = Vec::new();
    let mut identiques = 0;
    for _ in 0..LECTURES + 3 {
        let reponse = session
            .lire_memoire(adresse, taille)
            .map_err(Echec::Liaison)?;
        let bloc = donnees_memoire(reponse.octets()).unwrap_or_default();
        identiques = if bloc == precedent { identiques + 1 } else { 1 };
        precedent = bloc.to_vec();
        if identiques >= LECTURES {
            return Ok(precedent);
        }
    }
    Err(Echec::Instable(adresse))
}

/// Lit de `debut` à la fin de la zone lisible dans une session ouverte. Une
/// liaison perdue fait rouvrir la session (`rouvrir`) et reprendre au même bloc.
/// `suivi(lus, total)` est appelé après chaque bloc ; `false` arrête la lecture.
pub fn lire<P: PortK, J: Journal>(
    session: &mut Session<P, J>,
    debut: u32,
    mut rouvrir: impl FnMut(&mut Session<P, J>) -> Result<(), Erreur>,
    mut suivi: impl FnMut(&mut Session<P, J>, usize, usize) -> bool,
) -> Result<Vec<u8>, Echec> {
    let total = (MEMOIRE_FIN - debut) as usize;
    let mut image = Vec::with_capacity(total);
    let mut reouvertures = 0;
    for (adresse, taille) in blocs(debut) {
        let mut echecs = 0;
        let bloc = loop {
            match lire_bloc(session, adresse, taille) {
                Ok(bloc) => break bloc,
                Err(e @ Echec::Liaison(Erreur::ReponseNegative { code, .. })) => {
                    if code != OCCUPE || echecs >= ESSAIS_BLOC {
                        return Err(e);
                    }
                    echecs += 1;
                    session.ligne.port.attendre_ms(PAUSE_ERREUR_MS);
                }
                Err(e @ Echec::Liaison(_)) => {
                    echecs += 1;
                    session.ligne.port.attendre_ms(PAUSE_ERREUR_MS);
                    if echecs >= ESSAIS_BLOC {
                        if reouvertures >= REOUVERTURES {
                            return Err(e);
                        }
                        reouvertures += 1;
                        echecs = 0;
                        // Un échec de réouverture se voit à la lecture suivante.
                        let _ = rouvrir(session);
                    }
                }
                Err(e) => return Err(e),
            }
        };
        image.extend_from_slice(&bloc);
        if !suivi(session, image.len(), total) {
            return Err(Echec::Arret);
        }
    }
    Ok(image)
}

fn mot(octets: &[u8], position: usize) -> u16 {
    octets
        .get(position..position + 2)
        .map_or(0, |m| u16::from_be_bytes([m[0], m[1]]))
}

/// Partie carburant d'une lecture, complète ou non.
fn partie_carburant(image: &[u8]) -> Option<&[u8]> {
    match image.len() {
        TAILLE_COMPLETE => image.get((CARBURANT - MEMOIRE_DEBUT) as usize..),
        TAILLE_CARBURANT => Some(image),
        _ => None,
    }
}

/// Nom inscrit dans la partie carburant (`sthle022…`), ou chaîne vide.
pub fn nom_carburant(image: &[u8]) -> String {
    partie_carburant(image)
        .and_then(|p| p.get(2..18))
        .unwrap_or_default()
        .iter()
        .take_while(|o| o.is_ascii_graphic())
        .map(|&o| char::from(o))
        .collect()
}

/// Total attendu de la partie carburant.
pub const TOTAL_ATTENDU: u16 = 0xA5A5;

/// En-tête d'un `.map` Nanocom.
const EN_TETE_MAP: &[u8; MAP_PROGRAMME] = b"TD5map\x01\x90\x10";
/// Mots de vérification, `0xFFFF` dans un `.map` (positions dans une lecture).
const VERIFICATIONS: [usize; 2] = [0x410, (CARBURANT - MEMOIRE_DEBUT) as usize + 0x12];

/// `.map` tiré d'une lecture complète : programme et carburant, sans la zone du
/// VIN et de l'antidémarrage. `None` si ce n'est pas une lecture complète dont
/// la partie carburant se reconnaît.
pub fn map_depuis_lecture(image: &[u8]) -> Option<Vec<u8>> {
    if image.len() != TAILLE_COMPLETE || nom_carburant(image).is_empty() {
        return None;
    }
    somme_lecture(image)?;
    let mut lu = image.to_vec();
    for p in VERIFICATIONS {
        lu[p..p + 2].fill(0xFF);
    }
    let mut map = EN_TETE_MAP.to_vec();
    map.extend_from_slice(&lu[..MAP_CARBURANT - MAP_PROGRAMME]);
    map.extend_from_slice(&lu[(CARBURANT - MEMOIRE_DEBUT) as usize..]);
    // La lecture s'arrête avant la fin de la partie : au-delà, mémoire vierge.
    map.resize(TAILLE_MAP - 2, 0xFF);
    let somme = map.iter().fold(0u16, |s, &o| s.wrapping_add(u16::from(o)));
    map.extend_from_slice(&somme.to_be_bytes());
    Some(map)
}

/// Somme de contrôle du calculateur sur une partie carburant.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Somme {
    /// Total recompté, le mot de vérification et tout ce qui dépasse la longueur
    /// annoncée comptant `0xFFFF`.
    pub total: u16,
    /// Mot de correction inscrit à la fin de la partie.
    pub inscrite: u16,
}

impl Somme {
    pub fn juste(&self) -> bool {
        self.total == TOTAL_ATTENDU
    }

    /// `None` si la longueur annoncée en tête ne tient pas dans `partie`.
    fn de(partie: &[u8]) -> Option<Somme> {
        let longueur = usize::from(mot(partie, 0)) & !1;
        if longueur < 0x14 || longueur > partie.len().min(0x4000) {
            return None;
        }
        let total = (0..0x4000).step_by(2).fold(0u16, |somme, i| {
            somme.wrapping_add(if i == 0x12 || i >= longueur {
                0xFFFF
            } else {
                mot(partie, i)
            })
        });
        Some(Somme {
            total,
            inscrite: mot(partie, longueur - 2),
        })
    }
}

/// Somme de la partie carburant d'une lecture.
pub fn somme_lecture(image: &[u8]) -> Option<Somme> {
    Somme::de(partie_carburant(image)?)
}

/// Taille et signature d'un `.map` Nanocom.
pub fn forme_map(map: &[u8]) -> bool {
    map.len() == TAILLE_MAP && map.starts_with(b"TD5map")
}

/// Somme Nanocom : les deux derniers octets valent la somme, sur 16 bits, de
/// tous les précédents. Fausse, le fichier est abîmé.
pub fn map_intact(map: &[u8]) -> bool {
    forme_map(map) && {
        let (corps, fin) = map.split_at(map.len() - 2);
        let somme = corps
            .iter()
            .fold(0u16, |s, &o| s.wrapping_add(u16::from(o)));
        somme == mot(fin, 0)
    }
}

/// Somme de la partie carburant d'un `.map` ; `None` si ce n'en est pas un ou
/// s'il est abîmé.
pub fn somme_map(map: &[u8]) -> Option<Somme> {
    if !map_intact(map) {
        return None;
    }
    Somme::de(&map[MAP_CARBURANT..TAILLE_MAP - 2])
}

pub fn somme_carburant_juste(image: &[u8]) -> bool {
    somme_lecture(image).is_some_and(|s| s.juste())
}

/// Octets différents entre une lecture et un `.map`, mots de vérification et de
/// correction exclus.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Ecarts {
    /// `None` si la lecture ne couvre que la partie carburant.
    pub programme: Option<usize>,
    pub carburant: usize,
}

pub fn comparer(image: &[u8], map: &[u8]) -> Result<Ecarts, &'static str> {
    let carburant = partie_carburant(image).ok_or("lecture incomplète")?;
    if !forme_map(map) {
        return Err("ce n'est pas un fichier .map Nanocom");
    }
    if !map_intact(map) {
        return Err("fichier .map abîmé");
    }
    // Sans la somme Nanocom en fin de fichier.
    let carburant_map = &map[MAP_CARBURANT..TAILLE_MAP - 2];
    let longueur = usize::from(mot(carburant_map, 0)).min(carburant_map.len());
    let correction = CARBURANT + (longueur as u32).saturating_sub(2);
    let ignorees = [0x11_0410, 0x11_0412, 0x13_C012, correction];

    let differences = |debut: u32, lus: &[u8], reference: &[u8]| {
        (debut..)
            .zip(lus.iter().zip(reference))
            .filter(|(a, (lu, voulu))| {
                lu != voulu && !ignorees.iter().any(|&i| *a == i || *a == i + 1)
            })
            .count()
    };
    Ok(Ecarts {
        programme: (image.len() == TAILLE_COMPLETE)
            .then(|| differences(MEMOIRE_DEBUT, image, &map[MAP_PROGRAMME..MAP_CARBURANT])),
        carburant: differences(CARBURANT, carburant, &carburant_map[..longueur]),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use td5_protocole::simulateur::{CLE, PortSimule, SEED, octet_simule};
    use td5_protocole::{LigneK, SansJournal};

    fn session() -> Session<PortSimule, SansJournal> {
        let mut s = Session::new(LigneK::new(PortSimule::new()));
        s.ouvrir(|seed| if seed == SEED { CLE } else { 0 }).unwrap();
        s
    }

    /// `.map` construit sur la mémoire simulée.
    fn map_simule() -> Vec<u8> {
        let mut map = vec![0; TAILLE_MAP];
        map[..6].copy_from_slice(b"TD5map");
        for (i, o) in map[MAP_PROGRAMME..MAP_CARBURANT].iter_mut().enumerate() {
            *o = octet_simule(MEMOIRE_DEBUT + i as u32);
        }
        for (i, o) in map[MAP_CARBURANT..MAP_CARBURANT + 0x3000]
            .iter_mut()
            .enumerate()
        {
            *o = octet_simule(CARBURANT + i as u32);
        }
        sceller(&mut map);
        map
    }

    /// Recalcule la somme Nanocom.
    fn sceller(map: &mut [u8]) {
        let somme = map[..TAILLE_MAP - 2]
            .iter()
            .fold(0u16, |s, &o| s.wrapping_add(u16::from(o)));
        map[TAILLE_MAP - 2..].copy_from_slice(&somme.to_be_bytes());
    }

    #[test]
    fn carburant_lu_et_compare() {
        let mut s = session();
        let image = lire(&mut s, CARBURANT, |_| Ok(()), |_, _, _| true).unwrap();
        assert_eq!(image.len(), TAILLE_CARBURANT);
        assert_eq!(nom_carburant(&image), "simulation");
        assert!(somme_carburant_juste(&image));

        let mut map = map_simule();
        let ecarts = comparer(&image, &map).unwrap();
        assert_eq!((ecarts.programme, ecarts.carburant), (None, 0));
        map[MAP_CARBURANT + 0x100] ^= 1;
        assert!(comparer(&image, &map).is_err(), "fichier abîmé");
        sceller(&mut map);
        assert_eq!(comparer(&image, &map).unwrap().carburant, 1);
        assert!(comparer(&image, &map[1..]).is_err());
    }

    #[test]
    fn lecture_complete() {
        let mut s = session();
        let image = lire(&mut s, MEMOIRE_DEBUT, |_| Ok(()), |_, _, _| true).unwrap();
        assert_eq!(image.len(), TAILLE_COMPLETE);
        assert!(somme_carburant_juste(&image));
        let ecarts = comparer(&image, &map_simule()).unwrap();
        assert_eq!((ecarts.programme, ecarts.carburant), (Some(0), 0));
    }

    #[test]
    fn somme_de_la_lecture_et_du_fichier() {
        let mut s = session();
        let image = lire(&mut s, CARBURANT, |_| Ok(()), |_, _, _| true).unwrap();
        let mut map = map_simule();
        let voiture = somme_lecture(&image).unwrap();
        assert!(voiture.juste());
        assert_eq!(somme_map(&map), Some(voiture));
        // Un réglage changé sans recalcul : la valeur inscrite ne bouge pas.
        map[MAP_CARBURANT + 0x101] ^= 1;
        assert_eq!(somme_map(&map), None, "somme Nanocom fausse");
        sceller(&mut map);
        let fichier = somme_map(&map).unwrap();
        assert!(!fichier.juste());
        assert_eq!(fichier.inscrite, voiture.inscrite);
        assert_eq!(somme_map(&map[1..]), None);
    }

    #[test]
    fn map_tire_d_une_lecture() {
        let mut s = session();
        let image = lire(&mut s, MEMOIRE_DEBUT, |_| Ok(()), |_, _, _| true).unwrap();
        let map = map_depuis_lecture(&image).unwrap();
        assert!(map_intact(&map));
        assert_eq!(somme_map(&map), somme_lecture(&image));
        let ecarts = comparer(&image, &map).unwrap();
        assert_eq!((ecarts.programme, ecarts.carburant), (Some(0), 0));
        // La zone du VIN n'y est pas : la changer ne change rien au fichier.
        let mut autre = image.clone();
        autre[(0x13_A000 - MEMOIRE_DEBUT) as usize] ^= 1;
        assert_eq!(map_depuis_lecture(&autre), Some(map));
        assert_eq!(map_depuis_lecture(&image[1..]), None);
        assert_eq!(map_depuis_lecture(&vec![0; TAILLE_COMPLETE]), None);
    }

    #[test]
    fn arret_demande() {
        let mut s = session();
        let r = lire(&mut s, CARBURANT, |_| Ok(()), |_, lus, _| lus < 128);
        assert_eq!(r, Err(Echec::Arret));
    }
}
