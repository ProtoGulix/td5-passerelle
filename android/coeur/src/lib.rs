// SPDX-License-Identifier: GPL-3.0-or-later
//! Cœur de l'application Android : déroulé des essais au-dessus de td5-protocole.
//!
//! [`essai`] ne dépend pas d'Android et se teste sur PC avec le calculateur
//! simulé ; [`pont`] le relie à Java par JNI.

pub mod carto;
mod direct;
pub mod essai;
mod pont;
pub mod scenario;
