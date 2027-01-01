// SPDX-License-Identifier: GPL-3.0-or-later
//! Liste blanche des requêtes autorisées en phase 1 (docs/securite.md).
//!
//! Toute trame qui n'y figure pas est refusée avant envoi. Les trames sont
//! comparées sans leur somme de contrôle. Ajouter une trame ici passe par une
//! pull request qui documente sa source et son effet.

pub const START_COMMUNICATION: &[u8] = &[0x81, 0x13, 0xF7, 0x81];
pub const START_DIAGNOSTIC_SESSION: &[u8] = &[0x02, 0x10, 0xA0];
pub const DEMANDE_SEED: &[u8] = &[0x02, 0x27, 0x01];
/// Fermeture de session, ajoutée le 30/12/2026 (ISO 14230, docs/securite.md).
pub const STOP_DIAGNOSTIC_SESSION: &[u8] = &[0x01, 0x20];
pub const STOP_COMMUNICATION: &[u8] = &[0x01, 0x82];
pub const LECTURE_REGIME: &[u8] = &[0x02, 0x21, 0x09];
pub const LECTURE_BATTERIE: &[u8] = &[0x02, 0x21, 0x10];
pub const LECTURE_TEMPERATURES: &[u8] = &[0x02, 0x21, 0x1A];
/// Lectures de données ajoutées le 30/11/2026 (docs/donnees/mesures-td5.csv).
pub const LECTURE_VITESSE: &[u8] = &[0x02, 0x21, 0x0D];
pub const LECTURE_PEDALE: &[u8] = &[0x02, 0x21, 0x1B];
pub const LECTURE_PRESSION_DEBIT: &[u8] = &[0x02, 0x21, 0x1C];
pub const LECTURE_INJECTION: &[u8] = &[0x02, 0x21, 0x1D];
pub const LECTURE_ERREUR_REGIME: &[u8] = &[0x02, 0x21, 0x21];
pub const LECTURE_PRESSION_ATMOSPHERIQUE: &[u8] = &[0x02, 0x21, 0x23];
pub const LECTURE_EQUILIBRAGE: &[u8] = &[0x02, 0x21, 0x40];
pub const LECTURE_EGR: &[u8] = &[0x02, 0x21, 0x37];
pub const LECTURE_WASTEGATE: &[u8] = &[0x02, 0x21, 0x38];
pub const LECTURE_EGR_ADMISSION: &[u8] = &[0x02, 0x21, 0x45];
/// Lecture des défauts : ajoutée le 30/11/2026, lecture seule (docs/securite.md).
pub const LECTURE_DEFAUTS: &[u8] = &[0x02, 0x21, 0x3B];

/// Nom de la cartographie : ajoutée le 31/12/2026, lecture seule (docs/securite.md).
pub const LECTURE_CARTO: &[u8] = &[0x02, 0x21, 0x32];

/// Options du calculateur, 32 bits non décodés : ajoutée le 01/01/2027,
/// lecture seule (docs/securite.md).
pub const LECTURE_OPTIONS: &[u8] = &[0x02, 0x21, 0x20];
/// Codage des injecteurs, octets bruts : ajoutée le 01/01/2027, lecture seule.
pub const LECTURE_INJECTEURS: &[u8] = &[0x02, 0x21, 0x3D];

/// Temps de charge des cinq injecteurs et secondes sous tension : deux lectures de
/// la mémoire vive (service `23`), adresse et longueur figées, ajoutées le
/// 01/01/2027 (docs/securite.md). Aucune autre adresse : `23` lit aussi le VIN.
pub const LECTURE_CHARGE_INJECTEURS: &[u8] = &[0x05, 0x23, 0x00, 0x0D, 0xAA, 0x0A];
pub const LECTURE_TEMPS_SOUS_TENSION: &[u8] = &[0x05, 0x23, 0x00, 0x0F, 0x5C, 0x04];

/// Identification (`1A 87`), dont le VIN : lecture seule, ajoutée le 01/01/2027
/// (docs/securite.md). La réponse n'entre jamais dans un journal.
pub const LECTURE_IDENTIFICATION: &[u8] = &[0x02, 0x1A, 0x87];

/// Identifiants du service 21 lus par la série de tests : ceux de la table d'un
/// programme NNN (docs/decodage.md), ajoutés le 01/01/2027. Lectures seules.
pub const LIDS_SERIE: [u8; 38] = [
    0x01, 0x03, 0x04, 0x05, 0x07, 0x09, 0x0D, 0x0E, 0x10, 0x18, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x1F,
    0x20, 0x21, 0x23, 0x24, 0x32, 0x33, 0x36, 0x37, 0x38, 0x39, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40,
    0x42, 0x43, 0x44, 0x45, 0x46, 0x61,
];

/// Effacement des défauts : routine `31 DD` et 18 octets à zéro (niveau 1,
/// docs/securite.md). Absente de [`verifier`] : seule
/// `Session::effacer_defauts` l'envoie.
#[cfg(feature = "effacement")]
pub const EFFACEMENT_DEFAUTS: [u8; 21] = {
    let mut trame = [0; 21];
    trame[0] = 0x14;
    trame[1] = 0x31;
    trame[2] = 0xDD;
    trame
};

/// Test du compte-tours (`30 B7 FF`), seule commande d'actionneur (niveau 1,
/// docs/securite.md). Absente de [`verifier`] : seule
/// `Session::tester_compte_tours` l'envoie.
#[cfg(feature = "actionneurs")]
pub const TEST_COMPTE_TOURS: [u8; 4] = [0x03, 0x30, 0xB7, 0xFF];

/// Actionneurs de `30 xx FF` admis (niveau 1, docs/securite.md, ajoutés le
/// 01/01/2027) : voyant moteur, pompe, compresseur de clim, ventilateur, voyant
/// et relais de préchauffage. `A0` (relais principal) coupe le calculateur : jamais.
#[cfg(feature = "actionneurs")]
pub const ORGANES: [u8; 6] = [0xA1, 0xA2, 0xA3, 0xA4, 0xAB, 0xB3];

/// `30 id FF`, sans somme ; `None` hors de [`ORGANES`]. Absente de [`verifier`] :
/// seule `Session::commander_organe` l'envoie.
#[cfg(feature = "actionneurs")]
pub fn trame_organe(id: u8) -> Option<[u8; 4]> {
    ORGANES.contains(&id).then_some([0x03, 0x30, id, 0xFF])
}

/// Impulsion `31 C2 n` sur l'injecteur 1 à 5. Absente de [`verifier`] : seule
/// `Session::impulsion_injecteur` l'envoie.
#[cfg(feature = "actionneurs")]
pub fn trame_injecteur(n: u8) -> Option<[u8; 4]> {
    (1..=5).contains(&n).then_some([0x03, 0x31, 0xC2, n])
}

/// Lecture de la mémoire flash (`05 23`, adresse sur 3 octets, nombre d'octets),
/// lecture seule (docs/securite.md). Plages de `read_NNN_Flash.py` (Ekaitza_Itzali).
pub const PREFIXE_LECTURE_MEMOIRE: [u8; 2] = [0x05, 0x23];
pub const MEMOIRE_DEBUT: u32 = 0x11_0000;
/// Exclue.
pub const MEMOIRE_FIN: u32 = 0x13_FFF0;
pub const BLOCS_MEMOIRE: [u8; 2] = [0x40, 0x10];

fn plage_admise(adresse: u32, taille: u8) -> bool {
    BLOCS_MEMOIRE.contains(&taille)
        && adresse >= MEMOIRE_DEBUT
        && adresse <= MEMOIRE_FIN - u32::from(taille)
}

/// Trame de lecture mémoire, sans somme de contrôle ; `None` hors plage.
pub fn trame_lecture_memoire(adresse: u32, taille: u8) -> Option<[u8; 6]> {
    let [_, a, b, c] = adresse.to_be_bytes();
    plage_admise(adresse, taille).then_some([
        PREFIXE_LECTURE_MEMOIRE[0],
        PREFIXE_LECTURE_MEMOIRE[1],
        a,
        b,
        c,
        taille,
    ])
}

/// Vrai pour une trame de lecture mémoire admise.
pub fn est_lecture_memoire(trame: &[u8]) -> bool {
    matches!(
        *trame,
        [0x05, 0x23, a, b, c, taille] if plage_admise(u32::from_be_bytes([0, a, b, c]), taille)
    )
}

/// Trames fixes autorisées et leur étiquette.
pub const TRAMES_FIXES: &[(&[u8], &str)] = &[
    (START_COMMUNICATION, "StartCommunication"),
    (START_DIAGNOSTIC_SESSION, "StartDiagnosticSession"),
    (DEMANDE_SEED, "Demande de seed"),
    (STOP_DIAGNOSTIC_SESSION, "StopDiagnosticSession"),
    (STOP_COMMUNICATION, "StopCommunication"),
    (LECTURE_REGIME, "Lecture régime"),
    (LECTURE_IDENTIFICATION, "Lecture identification"),
    (
        LECTURE_CHARGE_INJECTEURS,
        "Lecture temps de charge des injecteurs",
    ),
    (LECTURE_TEMPS_SOUS_TENSION, "Lecture temps sous tension"),
    (LECTURE_BATTERIE, "Lecture tension batterie"),
    (LECTURE_TEMPERATURES, "Lecture températures"),
    (LECTURE_VITESSE, "Lecture vitesse"),
    (LECTURE_PEDALE, "Lecture pédale d'accélérateur"),
    (
        LECTURE_PRESSION_DEBIT,
        "Lecture pression collecteur et débit d'air",
    ),
    (LECTURE_INJECTION, "Lecture injection"),
    (LECTURE_ERREUR_REGIME, "Lecture écart de régime"),
    (
        LECTURE_PRESSION_ATMOSPHERIQUE,
        "Lecture pression atmosphérique",
    ),
    (LECTURE_EQUILIBRAGE, "Lecture irrégularité des cylindres"),
    (LECTURE_EGR, "Lecture vanne EGR"),
    (LECTURE_WASTEGATE, "Lecture wastegate"),
    (LECTURE_EGR_ADMISSION, "Lecture volet d'admission EGR"),
    (LECTURE_DEFAUTS, "Lecture des défauts"),
    (LECTURE_CARTO, "Lecture du nom de la cartographie"),
    (LECTURE_OPTIONS, "Lecture des options"),
    (LECTURE_INJECTEURS, "Lecture du codage des injecteurs"),
];

/// Préfixe de l'envoi de clé : `04 27 02` suivi de 2 octets de clé.
pub const PREFIXE_ENVOI_CLE: [u8; 3] = [0x04, 0x27, 0x02];

/// Trame d'envoi de la clé, sans somme de contrôle.
pub fn trame_envoi_cle(cle: u16) -> [u8; 5] {
    let [fort, faible] = cle.to_be_bytes();
    [
        PREFIXE_ENVOI_CLE[0],
        PREFIXE_ENVOI_CLE[1],
        PREFIXE_ENVOI_CLE[2],
        fort,
        faible,
    ]
}

/// Renvoie l'étiquette de la trame si elle est autorisée, `None` sinon.
pub fn verifier(trame: &[u8]) -> Option<&'static str> {
    if let Some((_, etiquette)) = TRAMES_FIXES.iter().find(|(t, _)| *t == trame) {
        return Some(etiquette);
    }
    if trame.len() == 5 && trame.starts_with(&PREFIXE_ENVOI_CLE) {
        return Some("Envoi de la clé");
    }
    if let [0x02, 0x21, identifiant] = *trame
        && LIDS_SERIE.contains(&identifiant)
    {
        return Some("Lecture (série)");
    }
    if est_lecture_memoire(trame) {
        return Some("Lecture mémoire");
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn trames_autorisees() {
        for (trame, _) in TRAMES_FIXES {
            assert!(verifier(trame).is_some());
        }
        assert_eq!(verifier(&trame_envoi_cle(0xABCD)), Some("Envoi de la clé"));
    }

    #[test]
    fn lecture_memoire_bornee() {
        let trame = trame_lecture_memoire(0x13_C000, 0x40).unwrap();
        assert_eq!(trame, [0x05, 0x23, 0x13, 0xC0, 0x00, 0x40]);
        assert_eq!(verifier(&trame), Some("Lecture mémoire"));
        assert!(trame_lecture_memoire(0x13_FFE0, 0x10).is_some());
        for (adresse, taille) in [(0x10_FFC0, 0x40), (0x13_FFC0, 0x40), (0x11_0000, 0x41)] {
            assert_eq!(trame_lecture_memoire(adresse, taille), None);
        }
        // Une écriture mémoire (3D) ou un téléchargement (34) restent interdits.
        for trame in [
            [0x05, 0x3D, 0x13, 0xC0, 0x00, 0x40],
            [0x05, 0x34, 0x13, 0xC0, 0x00, 0x40],
        ] {
            assert_eq!(verifier(&trame), None);
        }
    }

    #[cfg(feature = "actionneurs")]
    #[test]
    fn actionneurs_bornes() {
        for id in [0xA0, 0xB7, 0xBD, 0xBE, 0x00] {
            assert_eq!(trame_organe(id), None, "{id:02X}");
        }
        assert_eq!(trame_organe(0xA1), Some([0x03, 0x30, 0xA1, 0xFF]));
        assert_eq!(trame_injecteur(0), None);
        assert_eq!(trame_injecteur(6), None);
        // La liste générale ne les laisse pas passer.
        assert_eq!(verifier(&[0x03, 0x30, 0xA1, 0xFF]), None);
        assert_eq!(verifier(&[0x03, 0x31, 0xC2, 0x01]), None);
    }

    #[test]
    fn lectures_de_memoire_vive_figees() {
        assert!(verifier(LECTURE_CHARGE_INJECTEURS).is_some());
        assert!(verifier(LECTURE_TEMPS_SOUS_TENSION).is_some());
        // Adresse voisine, longueur différente, écriture `3D` : refusées.
        assert_eq!(verifier(&[0x05, 0x23, 0x00, 0x0D, 0xAA, 0x0C]), None);
        assert_eq!(verifier(&[0x05, 0x23, 0x00, 0x0D, 0xAB, 0x0A]), None);
        assert_eq!(verifier(&[0x05, 0x23, 0x00, 0x0F, 0x5C, 0x40]), None);
        assert_eq!(verifier(&[0x05, 0x3D, 0x00, 0x0F, 0x5C, 0x04]), None);
    }

    #[test]
    fn trames_interdites() {
        let interdites: &[&[u8]] = &[
            &[0x02, 0x21, 0x02],
            &[0x02, 0x3E, 0x01],
            &[0x03, 0x30, 0xB7, 0xFF],
            &[0x04, 0x27, 0x02, 0xAB],
            &[0x14, 0x31, 0xDD, 0x00],
            &[0x02, 0x21, 0x09, 0x00],
            &[],
        ];
        for trame in interdites {
            assert_eq!(verifier(trame), None, "{trame:02X?}");
        }
    }
}
