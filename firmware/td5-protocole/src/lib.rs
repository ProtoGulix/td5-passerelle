// SPDX-License-Identifier: GPL-3.0-or-later
//! Protocole K-line du calculateur Land Rover Td5.
//!
//! Bibliothèque unique du projet pour le dialogue avec le calculateur :
//! construction et contrôle des trames, liste blanche des requêtes,
//! échange sur la K-line, ouverture de session et décodage des données.
//! Elle est `no_std` et n'alloue pas : elle tourne telle quelle sur l'ESP32
//! et se teste sur PC en rejouant des traces.
//!
//! Chaque fait de protocole utilisé est documenté, avec sa source, dans
//! `docs/protocole-td5.md`. L'algorithme de clé n'en fait pas partie : il est
//! fourni par l'appelant (voir [`session::Session::ouvrir`]).

#![no_std]

pub mod defauts;
pub mod donnees;
pub mod identite;
pub mod ligne_k;
pub mod liste_blanche;
pub mod profils;
pub mod session;
pub mod simulateur;
pub mod trames;

pub use ligne_k::{Erreur, Journal, LigneK, PortK, Reponse, SansJournal};
pub use session::Session;
