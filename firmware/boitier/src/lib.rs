// SPDX-License-Identifier: GPL-3.0-or-later
//! Firmware du boîtier Td5 Passerelle (ESP32-S3).
//!
//! Point d'accès Wi-Fi, serveur de l'application web et de l'interface de
//! docs/api.md, acquisition par la bibliothèque td5-protocole.

#![no_std]

extern crate alloc;

pub mod acquisition;
pub mod dhcp;
pub mod horloge;
pub mod http;
pub mod partage;
