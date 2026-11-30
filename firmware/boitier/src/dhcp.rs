// SPDX-License-Identifier: GPL-3.0-or-later
//! Serveur DHCP minimal du point d'accès : donne une adresse à chaque client.
//!
//! Répond à DISCOVER (OFFER) et REQUEST (ACK) ; une adresse par adresse MAC,
//! de .10 à .10 + BAUX - 1, gardée tant que le boîtier tourne.

use embassy_net::udp::{PacketMetadata, UdpSocket};
use embassy_net::{IpEndpoint, Ipv4Address, Stack};
use log::{info, warn};

pub const ADRESSE: [u8; 4] = [192, 168, 4, 1];
const BAUX: usize = 16;
const PREMIER_HOTE: u8 = 10;
const MAGIQUE: [u8; 4] = [99, 130, 83, 99];
const DUREE_BAIL_S: u32 = 86_400;

/// Adresse attribuée à une adresse MAC, en en réservant une nouvelle si besoin.
fn bail(baux: &mut [[u8; 6]; BAUX], occupes: &mut usize, mac: [u8; 6]) -> Option<u8> {
    if let Some(i) = baux[..*occupes].iter().position(|m| *m == mac) {
        return Some(PREMIER_HOTE + i as u8);
    }
    if *occupes == BAUX {
        return None;
    }
    baux[*occupes] = mac;
    *occupes += 1;
    Some(PREMIER_HOTE + (*occupes - 1) as u8)
}

/// Type de message DHCP (option 53) d'une requête, s'il est présent.
fn type_message(options: &[u8]) -> Option<u8> {
    let mut i = 0;
    while i < options.len() {
        match options[i] {
            0 => i += 1,
            255 => break,
            code => {
                let longueur = *options.get(i + 1)? as usize;
                if code == 53 && longueur == 1 {
                    return options.get(i + 2).copied();
                }
                i += 2 + longueur;
            }
        }
    }
    None
}

/// Construit la réponse dans `sortie` ; renvoie sa longueur.
fn reponse(requete: &[u8], type_reponse: u8, hote: u8, sortie: &mut [u8; 300]) -> usize {
    sortie.fill(0);
    sortie[0] = 2; // BOOTREPLY
    sortie[1] = 1; // Ethernet
    sortie[2] = 6;
    sortie[4..8].copy_from_slice(&requete[4..8]); // xid
    sortie[10..12].copy_from_slice(&requete[10..12]); // drapeaux
    sortie[16..20].copy_from_slice(&[ADRESSE[0], ADRESSE[1], ADRESSE[2], hote]); // yiaddr
    sortie[20..24].copy_from_slice(&ADRESSE); // siaddr
    sortie[28..44].copy_from_slice(&requete[28..44]); // chaddr
    sortie[236..240].copy_from_slice(&MAGIQUE);
    let mut i = 240;
    let mut option = |code: u8, valeur: &[u8]| {
        sortie[i] = code;
        sortie[i + 1] = valeur.len() as u8;
        sortie[i + 2..i + 2 + valeur.len()].copy_from_slice(valeur);
        i += 2 + valeur.len();
    };
    option(53, &[type_reponse]);
    option(54, &ADRESSE);
    option(51, &DUREE_BAIL_S.to_be_bytes());
    option(1, &[255, 255, 255, 0]);
    option(3, &ADRESSE);
    option(6, &ADRESSE);
    sortie[i] = 255;
    i + 1
}

#[embassy_executor::task]
pub async fn dhcp(stack: Stack<'static>) -> ! {
    let mut rx_meta = [PacketMetadata::EMPTY; 4];
    let mut tx_meta = [PacketMetadata::EMPTY; 4];
    let mut rx = [0u8; 1024];
    let mut tx = [0u8; 1024];
    let mut socket = UdpSocket::new(stack, &mut rx_meta, &mut rx, &mut tx_meta, &mut tx);
    if let Err(e) = socket.bind(67) {
        panic!("DHCP : port 67 indisponible : {e:?}");
    }

    let mut baux = [[0u8; 6]; BAUX];
    let mut occupes = 0;
    let mut requete = [0u8; 600];
    let mut sortie = [0u8; 300];
    loop {
        let Ok((n, _)) = socket.recv_from(&mut requete).await else { continue };
        let requete = &requete[..n];
        if n < 240 || requete[0] != 1 || requete[236..240] != MAGIQUE {
            continue;
        }
        let type_reponse = match type_message(&requete[240..]) {
            Some(1) => 2, // DISCOVER -> OFFER
            Some(3) => 5, // REQUEST -> ACK
            _ => continue,
        };
        let mut mac = [0u8; 6];
        mac.copy_from_slice(&requete[28..34]);
        let Some(hote) = bail(&mut baux, &mut occupes, mac) else {
            warn!("DHCP : plus d'adresse libre");
            continue;
        };
        let longueur = reponse(requete, type_reponse, hote, &mut sortie);
        let diffusion = IpEndpoint::new(Ipv4Address::BROADCAST.into(), 68);
        if socket.send_to(&sortie[..longueur], diffusion).await.is_ok() && type_reponse == 5 {
            info!("DHCP : 192.168.4.{hote} attribuée");
        }
    }
}
