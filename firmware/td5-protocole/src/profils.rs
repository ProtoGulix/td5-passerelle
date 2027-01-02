// SPDX-License-Identifier: GPL-3.0-or-later
//! Profils par programme du calculateur : ce qui change d'un programme à l'autre
//! (adresses en mémoire vive, bits des options, contacteurs et sorties).
//!
//! La table `docs/donnees/profils-programmes.csv` est incluse à la compilation :
//! ajouter un programme, c'est y ajouter ses lignes après analyse d'une sauvegarde.
//! Le programme est celui annoncé par `02 21 32`.

const TABLE: &str = include_str!("../../../docs/donnees/profils-programmes.csv");

/// Lectures mémoire connues : nom et nombre d'octets. La longueur vient d'ici,
/// jamais de la table.
const MEMOIRE: [(&str, u8); 2] = [("charge", 0x0A), ("compteur", 0x04)];

/// Une ligne de la table.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Ligne {
    pub programme: &'static str,
    pub genre: &'static str,
    pub nom: &'static str,
    pub position: &'static str,
    /// Bit à 1 quand l'organe est actionné ; `false` : à 0.
    pub actif_a_un: bool,
}

fn lignes() -> impl Iterator<Item = Ligne> {
    TABLE.lines().skip(1).filter_map(|l| {
        let mut c = l.split(';');
        Some(Ligne {
            programme: c.next()?,
            genre: c.next()?,
            nom: c.next()?,
            position: c.next()?,
            actif_a_un: c.next()? != "0",
        })
    })
}

/// Adresse en mémoire vive : 16 bits, ce qui exclut la flash (VIN compris).
fn adresse(texte: &str) -> Option<u16> {
    u16::from_str_radix(texte.strip_prefix("0x")?, 16).ok()
}

fn trame(l: &Ligne) -> Option<[u8; 6]> {
    let (_, taille) = MEMOIRE.iter().find(|(nom, _)| *nom == l.nom)?;
    let [a, b] = adresse(l.position)?.to_be_bytes();
    Some([0x05, 0x23, 0x00, a, b, *taille])
}

/// Programme dont la table a des lignes.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Profil {
    pub programme: &'static str,
}

/// Profil du programme annoncé. Les deux champs de `21 32` sont examinés : les
/// sources ne s'accordent pas sur leur nom.
pub fn profil(champs: [&str; 2]) -> Option<Profil> {
    lignes()
        .find(|l| champs.iter().any(|c| c.eq_ignore_ascii_case(l.programme)))
        .map(|l| Profil {
            programme: l.programme,
        })
}

/// Premier profil de la table : sert à afficher les bits d'un programme inconnu,
/// signalés comme non vérifiés.
pub fn reference() -> Profil {
    Profil {
        programme: lignes().next().map_or("", |l| l.programme),
    }
}

impl Profil {
    /// Lignes d'un genre (`option`, `contacteur`, `sortie`, `memoire`).
    pub fn lignes(self, genre: &'static str) -> impl Iterator<Item = Ligne> {
        lignes().filter(move |l| l.programme == self.programme && l.genre == genre)
    }

    /// Trame de lecture mémoire nommée, sans somme de contrôle.
    pub fn trame_memoire(self, nom: &'static str) -> Option<[u8; 6]> {
        self.lignes("memoire")
            .find(|l| l.nom == nom)
            .and_then(|l| trame(&l))
    }
}

/// Étiquette d'une trame de lecture mémoire portée par un profil.
pub fn etiquette(octets: &[u8]) -> Option<&'static str> {
    let l = lignes()
        .filter(|l| l.genre == "memoire")
        .find(|l| trame(l).is_some_and(|t| t == octets))?;
    Some(if l.nom == "charge" {
        "Lecture temps de charge des injecteurs"
    } else {
        "Lecture temps sous tension"
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn table_valide() {
        for ligne in TABLE.lines().skip(1) {
            assert_eq!(ligne.split(';').count(), 5, "{ligne}");
        }
        for l in lignes() {
            match l.genre {
                "memoire" => assert!(trame(&l).is_some(), "{l:?}"),
                "option" => assert!(l.position.parse::<u8>().is_ok_and(|b| b < 32), "{l:?}"),
                "contacteur" | "sortie" => {
                    let (o, b) = l.position.split_once('.').unwrap();
                    assert!(o.parse::<u8>().unwrap() < 2 && b.parse::<u8>().unwrap() < 8);
                }
                autre => panic!("genre inconnu : {autre}"),
            }
        }
    }

    #[test]
    fn profil_par_l_un_ou_l_autre_champ() {
        let p = profil(["sthle022", "STTLP009"]).unwrap();
        assert_eq!(p.programme, "sttlp009");
        assert_eq!(
            p.trame_memoire("charge"),
            Some([0x05, 0x23, 0x00, 0x0D, 0xAA, 0x0A])
        );
        assert_eq!(
            p.trame_memoire("compteur"),
            Some([0x05, 0x23, 0x00, 0x0F, 0x5C, 0x04])
        );
        let p = profil(["svtnp006", ""]).unwrap();
        assert_eq!(
            p.trame_memoire("charge"),
            Some([0x05, 0x23, 0x00, 0x0D, 0xB6, 0x0A])
        );
        assert_eq!(p.lignes("contacteur").count(), 8);
        // MSB.
        let p = profil(["sttlp007", ""]).unwrap();
        assert_eq!(
            p.trame_memoire("compteur"),
            Some([0x05, 0x23, 0x00, 0x0A, 0x08, 0x04])
        );
        assert_eq!(profil(["sttlp011", "sthle022"]), None);
        assert_eq!(profil(["", ""]), None);
    }
}
