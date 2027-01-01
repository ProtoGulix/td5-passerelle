// SPDX-License-Identifier: GPL-3.0-or-later
//! Construction et contrôle des trames (docs/protocole-td5.md, section Trames).

/// Taille maximale d'une trame traitée par la bibliothèque, somme comprise.
pub const TAILLE_MAX: usize = 72;

/// Somme des octets modulo 256.
pub fn somme_controle(octets: &[u8]) -> u8 {
    octets.iter().fold(0u8, |somme, &o| somme.wrapping_add(o))
}

/// Vrai si le dernier octet est la somme de contrôle des précédents.
pub fn somme_valide(trame: &[u8]) -> bool {
    match trame.split_last() {
        Some((&somme, reste)) if !reste.is_empty() => somme_controle(reste) == somme,
        _ => false,
    }
}

/// Copie `octets` dans `sortie` et ajoute la somme de contrôle.
/// Renvoie la longueur écrite, ou `None` si `sortie` est trop petite.
pub fn avec_somme(octets: &[u8], sortie: &mut [u8]) -> Option<usize> {
    let n = octets.len() + 1;
    if n > sortie.len() {
        return None;
    }
    sortie[..octets.len()].copy_from_slice(octets);
    sortie[octets.len()] = somme_controle(octets);
    Some(n)
}

/// Longueur totale d'une trame, somme comprise, d'après son premier octet.
///
/// * Format court (bit 7 à 0) : le premier octet est le nombre d'octets de
///   données. Exemple : `04 61 09 hh ll cs` fait 6 octets.
/// * Format avec adresses (bit 7 à 1) : longueur dans les 6 bits de poids
///   faible, suivie de 2 octets d'adresse.
///
/// Renvoie `None` pour une longueur nulle ou un octet de longueur séparé
/// (premier octet `00`, voir [`crate::ligne_k`]).
pub fn longueur_totale(premier: u8) -> Option<usize> {
    if premier & 0x80 != 0 {
        match (premier & 0x3F) as usize {
            0 => None,
            n => Some(1 + 2 + n + 1),
        }
    } else {
        match premier as usize {
            0 => None,
            n => Some(1 + n + 1),
        }
    }
}

/// Identifiant de service d'une trame (requête ou réponse).
pub fn service(trame: &[u8]) -> Option<u8> {
    let index = match *trame.first()? {
        // 00, longueur, service : longues réponses à la lecture mémoire.
        0 => 2,
        p if p & 0x80 != 0 => 3,
        _ => 1,
    };
    trame.get(index).copied()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn somme_start_communication() {
        assert_eq!(somme_controle(&[0x81, 0x13, 0xF7, 0x81]), 0x0C);
    }

    #[test]
    fn somme_valide_et_fausse() {
        assert!(somme_valide(&[0x01, 0x50, 0x51]));
        assert!(!somme_valide(&[0x01, 0x50, 0x52]));
        assert!(!somme_valide(&[0x51]));
    }

    #[test]
    fn longueurs() {
        assert_eq!(longueur_totale(0x01), Some(3));
        assert_eq!(longueur_totale(0x04), Some(6));
        assert_eq!(longueur_totale(0x12), Some(20));
        assert_eq!(longueur_totale(0x83), Some(7));
        assert_eq!(longueur_totale(0x00), None);
        assert_eq!(longueur_totale(0x80), None);
    }

    #[test]
    fn services() {
        assert_eq!(service(&[0x81, 0x13, 0xF7, 0x81, 0x0C]), Some(0x81));
        assert_eq!(service(&[0x02, 0x21, 0x09, 0x2C]), Some(0x21));
    }
}
