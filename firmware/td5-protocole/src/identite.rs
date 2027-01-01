// SPDX-License-Identifier: GPL-3.0-or-later
//! Nom de la cartographie annoncé par le calculateur (`02 21 32`).
//!
//! Réponse (Ekaitza_Itzali `main_menu.py`, Td5-Diagnostic-App `td5_provider.cpp`) :
//! `LL 61 32`, 8 caractères de variante programme, 8 de variante carburant,
//! 4 d'homologation, somme. Les familles viennent de `td5mapVariants.cpp`
//! (Td5MapEditor, GPL-3).
//!
//! C'est un nom : un fichier modifié garde celui de sa base, et le calculateur
//! ne dit rien du moteur réellement monté.

/// Codes carburant connus et véhicule pour lequel ils sont prévus.
const FAMILLES: &[(&str, &str)] = &[
    ("sthde", "Discovery, boîte manuelle, Europe, EU2"),
    ("sthdr", "Discovery, boîte manuelle, hors Europe, EU2"),
    ("sthle", "Defender, boîte manuelle, Europe, EU2"),
    ("suhde", "Discovery, boîte automatique, Europe, EU2"),
    ("suhdr", "Discovery, boîte automatique, hors Europe, EU2"),
    ("surdk", "Discovery, boîte automatique, Corée, EU2"),
    ("svdxe", "Discovery, boîte manuelle, Europe, EU3"),
    ("svdxg", "Discovery, boîte manuelle, EU3"),
    ("svdxr", "Discovery, boîte manuelle, hors Europe, EU3"),
    ("svlne", "Defender 90, boîte manuelle, Europe, EU3"),
    ("svlnr", "Defender 90, boîte manuelle, hors Europe, EU3"),
    ("svloe", "Defender 110, boîte manuelle, Europe, EU3"),
    ("svloj", "Defender 110, boîte manuelle, Japon, EU3"),
    ("svlor", "Defender 110, boîte manuelle, hors Europe, EU3"),
    ("swdxe", "Discovery, boîte automatique, Europe, EU3"),
    ("swdxk", "Discovery, boîte automatique, Corée, EU3"),
    ("swdxr", "Discovery, boîte automatique, hors Europe, EU3"),
];

/// Les trois champs de texte de la réponse, bruts.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Identite {
    programme: [u8; 8],
    carburant: [u8; 8],
    homologation: [u8; 4],
}

/// Texte imprimable d'un champ ; le reste est ignoré.
fn texte(champ: &[u8]) -> &str {
    let n = champ
        .iter()
        .position(|o| !(0x20..0x7F).contains(o))
        .unwrap_or(champ.len());
    core::str::from_utf8(&champ[..n]).unwrap_or("").trim()
}

impl Identite {
    /// `None` si la réponse n'est pas celle de `02 21 32` ou est trop courte.
    pub fn depuis_reponse(r: &[u8]) -> Option<Self> {
        if r.get(1..3) != Some(&[0x61, 0x32]) {
            return None;
        }
        // 23 octets de texte attendus, plus la somme de contrôle.
        if r.len() < 24 {
            return None;
        }
        Some(Self {
            programme: r[3..11].try_into().ok()?,
            carburant: r[11..19].try_into().ok()?,
            homologation: r[19..23].try_into().ok()?,
        })
    }

    pub fn programme(&self) -> &str {
        texte(&self.programme)
    }

    pub fn carburant(&self) -> &str {
        texte(&self.carburant)
    }

    pub fn homologation(&self) -> &str {
        texte(&self.homologation)
    }

    /// Véhicule prévu par la carto, si son code est connu. Les deux champs sont
    /// examinés : les sources ne s'accordent pas sur leur nom.
    pub fn famille(&self) -> Option<&'static str> {
        let champs = [self.carburant(), self.programme()];
        FAMILLES
            .iter()
            .find(|(code, _)| {
                champs.iter().any(|c| {
                    c.get(..code.len())
                        .is_some_and(|d| d.eq_ignore_ascii_case(code))
                })
            })
            .map(|(_, famille)| *famille)
    }

    /// Moteur auquel la carto est destinée : `10P` (EU2) ou `15P` (EU3).
    pub fn moteur_prevu(&self) -> Option<&'static str> {
        let famille = self.famille()?;
        Some(if famille.ends_with("EU2") {
            "10P"
        } else {
            "15P"
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn reponse(texte: &[u8; 20]) -> [u8; 24] {
        let mut r = [0; 24];
        r[..3].copy_from_slice(&[0x16, 0x61, 0x32]);
        r[3..23].copy_from_slice(texte);
        r
    }

    #[test]
    fn defender_eu2() {
        let i = Identite::depuis_reponse(&reponse(b"sttlp009sthle0220000")).unwrap();
        assert_eq!((i.programme(), i.carburant()), ("sttlp009", "sthle022"));
        assert!(i.famille().unwrap().starts_with("Defender"));
        assert_eq!(i.moteur_prevu(), Some("10P"));
    }

    #[test]
    fn eu3_et_inconnu() {
        let i = Identite::depuis_reponse(&reponse(b"SVLOE002svtnp003abcd")).unwrap();
        assert_eq!(i.moteur_prevu(), Some("15P"));
        let i = Identite::depuis_reponse(&reponse(b"xxxxxxxxyyyyyyyy\0\0\0\0")).unwrap();
        assert_eq!((i.famille(), i.moteur_prevu()), (None, None));
    }

    #[test]
    fn reponses_refusees() {
        assert_eq!(Identite::depuis_reponse(&[0x03, 0x7F, 0x21, 0x11, 0]), None);
        assert_eq!(Identite::depuis_reponse(&[0x16, 0x61, 0x32, 0x41]), None);
    }
}
