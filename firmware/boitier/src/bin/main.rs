// SPDX-License-Identifier: GPL-3.0-or-later
//! Point d'entrée du firmware : Wi-Fi en point d'accès, réseau, tâches.

#![no_std]
#![no_main]
#![deny(
    clippy::mem_forget,
    reason = "mem::forget is generally not safe to do with esp_hal types, especially those \
    holding buffers for the duration of a data transfer."
)]
#![deny(clippy::large_stack_frames)]

use boitier::{acquisition, dhcp, http};
use embassy_executor::Spawner;
use embassy_net::{Ipv4Address, Ipv4Cidr, Runner, StackResources, StaticConfigV4};
use embassy_time::{Duration, Timer};
use esp_backtrace as _;
use esp_hal::clock::CpuClock;
use esp_hal::rng::Rng;
use esp_hal::timer::timg::TimerGroup;
use esp_radio::wifi::ap::AccessPointConfig;
use esp_radio::wifi::{AuthenticationMethodConfig, Config, Interface, WifiController};
use log::{info, warn};
use static_cell::StaticCell;

extern crate alloc;

esp_bootloader_esp_idf::esp_app_desc!();

/// Nom du réseau Wi-Fi du boîtier.
const SSID: &str = "Td5-Passerelle";
/// Mot de passe WPA2, fixé à la compilation par la variable TD5_WIFI_MDP
/// (8 caractères au moins). La valeur par défaut est à changer.
const MDP_PAR_DEFAUT: &str = "td5-passerelle";
const MDP: &str = match option_env!("TD5_WIFI_MDP") {
    Some(mdp) => mdp,
    None => MDP_PAR_DEFAUT,
};

#[embassy_executor::task]
async fn reseau(mut runner: Runner<'static, Interface>) -> ! {
    runner.run().await
}

#[allow(clippy::large_stack_frames, reason = "initialisation")]
#[esp_rtos::main]
async fn main(spawner: Spawner) -> ! {
    esp_println::logger::init_logger_from_env();

    let config = esp_hal::Config::default().with_cpu_clock(CpuClock::max());
    let peripherals = esp_hal::init(config);

    esp_alloc::heap_allocator!(#[esp_hal::ram(reclaimed)] size: 73744);
    esp_alloc::heap_allocator!(size: 64 * 1024);

    let timg0 = TimerGroup::new(peripherals.TIMG0);
    esp_rtos::start(timg0.timer0, peripherals.FROM_CPU_INTR0);

    // Wi-Fi en point d'accès WPA2.
    let mut wifi = WifiController::new(peripherals.WIFI, Default::default()).expect("contrôleur Wi-Fi");
    let interface = Interface::access_point();
    let point_acces = AccessPointConfig::default()
        .with_ssid(SSID.try_into().expect("SSID valide"))
        .with_authentication(AuthenticationMethodConfig::Wpa2Personal(MDP.try_into().expect("mot de passe valide")));
    wifi.set_config(&Config::AccessPoint(point_acces)).expect("configuration du point d'accès");
    if MDP == MDP_PAR_DEFAUT {
        warn!("mot de passe Wi-Fi par défaut : le changer avec TD5_WIFI_MDP à la compilation");
    }

    // Réseau : adresse fixe du boîtier.
    let adresse = dhcp::ADRESSE;
    let config_reseau = embassy_net::Config::ipv4_static(StaticConfigV4 {
        address: Ipv4Cidr::new(Ipv4Address::new(adresse[0], adresse[1], adresse[2], adresse[3]), 24),
        gateway: None,
        dns_servers: Default::default(),
    });
    let rng = Rng::new();
    let graine = (u64::from(rng.random()) << 32) | u64::from(rng.random());
    static RESSOURCES: StaticCell<StackResources<{ http::CONNEXIONS + 3 }>> = StaticCell::new();
    let (stack, runner) = embassy_net::new(interface, config_reseau, RESSOURCES.init(StackResources::new()), graine);

    spawner.spawn(reseau(runner).expect("tâche réseau"));
    spawner.spawn(dhcp::dhcp(stack).expect("tâche DHCP"));
    for _ in 0..http::CONNEXIONS {
        spawner.spawn(http::http(stack).expect("tâche HTTP"));
    }
    spawner.spawn(acquisition::acquisition().expect("tâche d'acquisition"));

    info!("Td5 Passerelle : réseau « {SSID} », application sur http://192.168.4.1/");
    loop {
        // `wifi` doit rester vivant : le point d'accès s'arrête s'il est libéré.
        Timer::after(Duration::from_secs(60)).await;
        let _ = &wifi;
    }
}
