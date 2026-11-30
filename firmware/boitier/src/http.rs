// SPDX-License-Identifier: GPL-3.0-or-later
//! Serveur HTTP : application web (fichiers de app/ intégrés au firmware) et
//! interface de docs/api.md, flux d'événements compris.

use alloc::string::String;
use core::fmt::Write as _;

use embassy_futures::select::{Either, select};
use embassy_net::Stack;
use embassy_net::tcp::TcpSocket;
use embassy_time::{Duration, Timer};
use embedded_io_async::Write;

use crate::horloge;
use crate::partage::{self, Evenement};

static INDEX: &[u8] = include_bytes!("../../../app/index.html");
static CSS: &[u8] = include_bytes!("../../../app/app.css");
static JS: &[u8] = include_bytes!("../../../app/app.js");

const DELAI_PING: Duration = Duration::from_secs(15);

/// Nombre de connexions HTTP servies en même temps.
pub const CONNEXIONS: usize = 4;

#[embassy_executor::task(pool_size = CONNEXIONS)]
pub async fn http(stack: Stack<'static>) -> ! {
    let mut rx = [0u8; 1024];
    let mut tx = [0u8; 2048];
    loop {
        let mut socket = TcpSocket::new(stack, &mut rx, &mut tx);
        socket.set_timeout(Some(Duration::from_secs(30)));
        if socket.accept(80).await.is_err() {
            continue;
        }
        let _ = servir(&mut socket).await;
        socket.close();
        let _ = socket.flush().await;
        Timer::after(Duration::from_millis(20)).await;
        socket.abort();
    }
}

/// Lit l'en-tête de la requête et renvoie (méthode, chemin, requête).
async fn lire_requete<'a>(socket: &mut TcpSocket<'_>, tampon: &'a mut [u8]) -> Option<(&'a str, &'a str, &'a str)> {
    let mut n = 0;
    while n < tampon.len() {
        let lus = socket.read(&mut tampon[n..]).await.ok()?;
        if lus == 0 {
            return None;
        }
        n += lus;
        if tampon[..n].windows(4).any(|f| f == b"\r\n\r\n") {
            break;
        }
    }
    let texte = core::str::from_utf8(&tampon[..n]).ok()?;
    let mut ligne = texte.lines().next()?.split(' ');
    let methode = ligne.next()?;
    let cible = ligne.next()?;
    let (chemin, requete) = cible.split_once('?').unwrap_or((cible, ""));
    Some((methode, chemin, requete))
}

async fn repondre(socket: &mut TcpSocket<'_>, statut: &str, type_contenu: &str, corps: &[u8]) -> Result<(), ()> {
    let mut entete = String::new();
    let _ = write!(
        entete,
        "HTTP/1.1 {statut}\r\nContent-Type: {type_contenu}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n",
        corps.len()
    );
    socket.write_all(entete.as_bytes()).await.map_err(|_| ())?;
    socket.write_all(corps).await.map_err(|_| ())
}

async fn json(socket: &mut TcpSocket<'_>, corps: String) -> Result<(), ()> {
    repondre(socket, "200 OK", "application/json; charset=utf-8", corps.as_bytes()).await
}

fn lire<R>(f: impl FnOnce(&partage::Partage) -> R) -> R {
    partage::PARTAGE.lock(|p| f(&p.borrow()))
}

async fn servir(socket: &mut TcpSocket<'_>) -> Result<(), ()> {
    let mut tampon = [0u8; 1024];
    let Some((methode, chemin, requete)) = lire_requete(socket, &mut tampon).await else { return Err(()) };
    if methode != "GET" {
        return repondre(socket, "405 Method Not Allowed", "text/plain; charset=utf-8", b"GET seulement").await;
    }
    match chemin {
        "/" | "/index.html" => repondre(socket, "200 OK", "text/html; charset=utf-8", INDEX).await,
        "/app.css" => repondre(socket, "200 OK", "text/css; charset=utf-8", CSS).await,
        "/app.js" => repondre(socket, "200 OK", "text/javascript; charset=utf-8", JS).await,
        "/api/etat" => json(socket, lire(partage::etat_json)).await,
        "/api/mesures" => json(socket, lire(partage::mesures_json)).await,
        "/api/defauts" => json(socket, lire(partage::defauts_json)).await,
        "/api/definitions" => json(socket, partage::definitions_json()).await,
        "/api/flux" => {
            regler_horloge(requete);
            flux(socket).await
        }
        "/api/enregistrement.csv" => {
            repondre(
                socket,
                "501 Not Implemented",
                "text/plain; charset=utf-8",
                "Export CSV pas encore disponible sur le boîtier.".as_bytes(),
            )
            .await
        }
        _ => repondre(socket, "404 Not Found", "text/plain; charset=utf-8", b"Ressource inconnue").await,
    }
}

/// Paramètre `horloge=<ms depuis 1970>` envoyé par l'application.
fn regler_horloge(requete: &str) {
    for parametre in requete.split('&') {
        if let Some(valeur) = parametre.strip_prefix("horloge=")
            && let Ok(ms) = valeur.parse::<i64>()
        {
            horloge::regler(ms);
        }
    }
}

async fn evenement(socket: &mut TcpSocket<'_>, quoi: Evenement) -> Result<(), ()> {
    let (nom, donnees) = match quoi {
        Evenement::Etat => ("etat", lire(partage::etat_json)),
        Evenement::Mesures => ("mesures", lire(partage::mesures_json)),
        Evenement::Defauts => ("defauts", lire(partage::defauts_json)),
    };
    if donnees == "null" {
        return Ok(());
    }
    let mut message = String::new();
    let _ = write!(message, "event: {nom}\ndata: {donnees}\n\n");
    socket.write_all(message.as_bytes()).await.map_err(|_| ())?;
    socket.flush().await.map_err(|_| ())
}

async fn flux(socket: &mut TcpSocket<'_>) -> Result<(), ()> {
    let Ok(mut abonne) = partage::EVENEMENTS.subscriber() else {
        return repondre(socket, "503 Service Unavailable", "text/plain; charset=utf-8", b"Trop de clients").await;
    };
    socket
        .write_all(b"HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\nCache-Control: no-store\r\nConnection: keep-alive\r\n\r\n")
        .await
        .map_err(|_| ())?;
    for quoi in [Evenement::Etat, Evenement::Mesures, Evenement::Defauts] {
        evenement(socket, quoi).await?;
    }
    loop {
        match select(abonne.next_message_pure(), Timer::after(DELAI_PING)).await {
            Either::First(quoi) => evenement(socket, quoi).await?,
            Either::Second(()) => {
                socket.write_all(b": ping\n\n").await.map_err(|_| ())?;
                socket.flush().await.map_err(|_| ())?;
            }
        }
    }
}
