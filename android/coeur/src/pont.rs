// SPDX-License-Identifier: GPL-3.0-or-later
//! Pont JNI entre [`crate::essai`] et les classes Java `PortFtdi` et `Retour`.
//!
//! Les méthodes Java appelées ici ne lèvent pas d'exception (elles signalent
//! une perte de liaison en ne renvoyant rien).

use std::cell::RefCell;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread::sleep;
use std::time::Duration;

use jni::JNIEnv;
use jni::objects::{JByteArray, JClass, JObject, JValue};
use jni::sys::{jboolean, jint};
use td5_protocole::PortK;
use td5_protocole::simulateur::{CLE, SEED};

use crate::carto;
use crate::essai::{self, Echange, Impulsion, Mode, PortEssai, Sortie, Suite};
use crate::scenario::Rejeu;

/// Le calculateur simulé garde l'effacement jusqu'à l'arrêt de l'application.
static EFFACE: AtomicBool = AtomicBool::new(false);

type Env<'a, 'l> = &'a RefCell<JNIEnv<'l>>;

struct PortJava<'a, 'l> {
    env: Env<'a, 'l>,
    objet: &'a JObject<'l>,
}

impl PortK for PortJava<'_, '_> {
    fn ecrire(&mut self, octets: &[u8]) {
        let mut env = self.env.borrow_mut();
        let _ = env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let tableau = env.byte_array_from_slice(octets)?;
            env.call_method(self.objet, "ecrire", "([B)V", &[JValue::Object(&tableau)])?;
            Ok(())
        });
    }

    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        let mut env = self.env.borrow_mut();
        env.with_local_frame(4, |env| -> jni::errors::Result<usize> {
            let objet = env
                .call_method(
                    self.objet,
                    "lire",
                    "(I)[B",
                    &[JValue::Int(tampon.len() as jint)],
                )?
                .l()?;
            let recu = env.convert_byte_array(JByteArray::from(objet))?;
            let n = recu.len().min(tampon.len());
            tampon[..n].copy_from_slice(&recu[..n]);
            Ok(n)
        })
        .unwrap_or(0)
    }

    fn vider_entree(&mut self) {
        let _ = self
            .env
            .borrow_mut()
            .call_method(self.objet, "vider", "()V", &[]);
    }

    fn ligne_basse(&mut self, basse: bool) {
        let _ = self.env.borrow_mut().call_method(
            self.objet,
            "ligneBasse",
            "(Z)V",
            &[JValue::Bool(basse.into())],
        );
    }

    fn attendre_ms(&mut self, ms: u32) {
        sleep(Duration::from_millis(ms.into()));
    }
}

impl PortEssai for PortJava<'_, '_> {
    fn impulsion(&mut self, methode: Impulsion) {
        let _ = self.env.borrow_mut().call_method(
            self.objet,
            "impulsionParOctet",
            "(Z)V",
            &[JValue::Bool((methode == Impulsion::Octet).into())],
        );
    }
}

impl PortEssai for Rejeu {}

/// Calculateur simulé d'une session : moteur arrêté à l'atelier, tournant sinon.
struct Simule(Rejeu);

impl Simule {
    fn pour(mode: Mode) -> Rejeu {
        // Défauts, effacement et tests : à l'atelier, moteur arrêté.
        if matches!(
            mode,
            Mode::Defauts
                | Mode::Effacement
                | Mode::CompteTours
                | Mode::Organes
                | Mode::Capteurs
                | Mode::Charge
                | Mode::Antidemarrage
                | Mode::Maintien(_)
                | Mode::Injecteur(_)
        ) {
            Rejeu::atelier(0, EFFACE.load(Ordering::Relaxed))
        } else {
            Rejeu::new()
        }
    }
}

impl PortK for Simule {
    fn ecrire(&mut self, octets: &[u8]) {
        self.0.ecrire(octets);
    }
    fn lire(&mut self, tampon: &mut [u8]) -> usize {
        self.0.lire(tampon)
    }
    fn vider_entree(&mut self) {
        self.0.vider_entree();
    }
    fn ligne_basse(&mut self, basse: bool) {
        self.0.ligne_basse(basse);
    }
    fn attendre_ms(&mut self, ms: u32) {
        self.0.attendre_ms(ms);
    }
}

impl PortEssai for Simule {
    fn preparer(&mut self, mode: Mode) {
        self.0 = Self::pour(mode);
    }
}

struct SortieJava<'a, 'l> {
    env: Env<'a, 'l>,
    objet: &'a JObject<'l>,
    simule: bool,
}

impl SortieJava<'_, '_> {
    fn texte(&mut self, methode: &str, texte: &str) {
        let mut env = self.env.borrow_mut();
        let _ = env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let s = env.new_string(texte)?;
            env.call_method(
                self.objet,
                methode,
                "(Ljava/lang/String;)V",
                &[JValue::Object(&s)],
            )?;
            Ok(())
        });
    }
}

impl Sortie for SortieJava<'_, '_> {
    fn ligne(&mut self, texte: &str) {
        self.texte("ligne", texte);
    }

    fn tableau(&mut self, texte: &str) {
        self.texte("tableau", texte);
    }

    fn defauts(&mut self, texte: &str) {
        self.texte("defauts", texte);
    }

    fn garder(&mut self, liste: &str) -> bool {
        let mut env = self.env.borrow_mut();
        env.with_local_frame(4, |env| -> jni::errors::Result<bool> {
            let s = env.new_string(liste)?;
            env.call_method(
                self.objet,
                "garder",
                "(Ljava/lang/String;)Z",
                &[JValue::Object(&s)],
            )?
            .z()
        })
        .unwrap_or(false)
    }

    fn effacement(&mut self, texte: &str) {
        // Le calculateur simulé garde l'effacement.
        if self.simule && texte.starts_with("fait") {
            EFFACE.store(true, Ordering::Relaxed);
        }
        self.texte("effacement", texte);
    }

    fn progres(&mut self, lus: usize, total: usize) {
        let _ = self.env.borrow_mut().call_method(
            self.objet,
            "progres",
            "(II)V",
            &[JValue::Int(lus as jint), JValue::Int(total as jint)],
        );
    }

    fn memoire(&mut self, octets: &[u8]) {
        let mut env = self.env.borrow_mut();
        let _ = env.with_local_frame(4, |env| -> jni::errors::Result<()> {
            let tableau = env.byte_array_from_slice(octets)?;
            env.call_method(self.objet, "memoire", "([B)V", &[JValue::Object(&tableau)])?;
            Ok(())
        });
    }

    fn carto(&mut self, texte: &str) {
        self.texte("carto", texte);
    }

    fn trace(&mut self, e: &Echange) {
        let mut env = self.env.borrow_mut();
        let _ = env.with_local_frame(8, |env| -> jni::errors::Result<()> {
            let sens = env.new_string(e.sens)?;
            let hex = env.new_string(&e.hex)?;
            let etiquette = env.new_string(&e.etiquette)?;
            let code = env.new_string(e.code)?;
            env.call_method(
                self.objet,
                "trace",
                "(JLjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
                &[
                    JValue::Long(e.t_ms),
                    JValue::Object(&sens),
                    JValue::Object(&hex),
                    JValue::Object(&etiquette),
                    JValue::Object(&code),
                ],
            )?;
            Ok(())
        });
    }

    fn appuye(&mut self) -> bool {
        self.env
            .borrow_mut()
            .call_method(self.objet, "appuye", "()Z", &[])
            .and_then(|v| v.z())
            .unwrap_or(false)
    }

    fn suivant(&mut self) -> Suite {
        let code = self
            .env
            .borrow_mut()
            .call_method(self.objet, "suivant", "()I", &[])
            .and_then(|v| v.i())
            .unwrap_or(-2);
        match code {
            -1 => Suite::Attendre,
            c if c >= 0 => Suite::Faire(mode_de(c)),
            _ => Suite::Fermer,
        }
    }

    fn fini(&mut self, reussi: bool) {
        let _ = self.env.borrow_mut().call_method(
            self.objet,
            "fini",
            "(Z)V",
            &[JValue::Bool(reussi.into())],
        );
    }

    fn rendre(&mut self) {
        let _ = self
            .env
            .borrow_mut()
            .call_method(self.objet, "rendre", "()V", &[]);
    }

    fn continuer(&mut self) -> bool {
        self.env
            .borrow_mut()
            .call_method(self.objet, "continuer", "()Z", &[])
            .and_then(|v| v.z())
            .unwrap_or(false)
    }
}

fn mode_de(mode: jint) -> Mode {
    match mode {
        0 => Mode::Compatibilite,
        1 => Mode::Defauts,
        3 => Mode::Carburant,
        4 => Mode::Sauvegarde,
        5 => Mode::Effacement,
        6 => Mode::Serie,
        7 => Mode::Options,
        8 => Mode::Contacteurs,
        9 => Mode::Air,
        10 => Mode::CompteTours,
        11 => Mode::Organes,
        12 => Mode::Capteurs,
        13 => Mode::Charge,
        14 => Mode::Antidemarrage,
        1000..=1255 => Mode::Maintien((mode - 1000) as u8),
        2000..=2255 => Mode::Injecteur((mode - 2000) as u8),
        _ => Mode::Mesures,
    }
}

/// `Coeur.executer(mode, port, tableCles, retour)` ; `port` nul = calculateur simulé.
/// Ne revient qu'à la fin de la session ([`essai::executer`]).
#[unsafe(no_mangle)]
pub extern "system" fn Java_fr_protogulix_td5_Coeur_executer<'l>(
    env: JNIEnv<'l>,
    _classe: JClass<'l>,
    mode: jint,
    port: JObject<'l>,
    table: JByteArray<'l>,
    retour: JObject<'l>,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let mode = mode_de(mode);
        let simule = port.is_null();
        let table = if simule {
            Vec::new()
        } else {
            env.convert_byte_array(&table).unwrap_or_default()
        };
        let env = RefCell::new(env);
        let mut sortie = SortieJava {
            env: &env,
            objet: &retour,
            simule,
        };
        if simule {
            let cle = |seed| if seed == SEED { CLE } else { 0 };
            essai::executer(Simule(Simule::pour(mode)), mode, cle, &mut sortie)
        } else {
            let port = PortJava {
                env: &env,
                objet: &port,
            };
            // Une erreur interne doit laisser son message dans le journal du rapport.
            catch_unwind(AssertUnwindSafe(|| {
                essai::executer(port, mode, |seed| essai::cle_de(&table, seed), &mut sortie)
            }))
            .unwrap_or_else(|panique| {
                let motif = panique
                    .downcast_ref::<&str>()
                    .map(|s| (*s).to_string())
                    .or_else(|| panique.downcast_ref::<String>().cloned())
                    .unwrap_or_default();
                SortieJava {
                    env: &env,
                    objet: &retour,
                    simule,
                }
                .ligne(&format!("✗ Erreur interne du cœur : {motif}"));
                false
            })
        }
    }))
    .unwrap_or(false)
    .into()
}

/// Champs `total⇥correction inscrite` en hexadécimal, vides sans somme.
fn champs(somme: Option<carto::Somme>) -> String {
    somme.map_or_else(
        || "\t".into(),
        |s| format!("{:04X}\t{:04X}", s.total, s.inscrite),
    )
}

/// `Coeur.comparer(lecture, map)` : `ok⇥écarts programme⇥écarts carburant⇥nom lu⇥total⇥inscrite`,
/// écarts programme vides si seule la partie carburant a été lue, les deux écarts
/// vides si `map` est vide ; sinon `erreur⇥message`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_fr_protogulix_td5_Coeur_comparer<'l>(
    env: JNIEnv<'l>,
    _classe: JClass<'l>,
    lecture: JByteArray<'l>,
    map: JByteArray<'l>,
) -> jni::sys::jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let image = env.convert_byte_array(&lecture).unwrap_or_default();
        let map = env.convert_byte_array(&map).unwrap_or_default();
        let controle = format!(
            "{}\t{}",
            carto::nom_carburant(&image),
            champs(carto::somme_lecture(&image)),
        );
        let texte = if map.is_empty() {
            format!("ok\t\t\t{controle}")
        } else {
            match carto::comparer(&image, &map) {
                Ok(e) => format!(
                    "ok\t{}\t{}\t{controle}",
                    e.programme.map_or(String::new(), |n| n.to_string()),
                    e.carburant,
                ),
                Err(m) => format!("erreur\t{m}"),
            }
        };
        env.new_string(texte)
            .map_or(std::ptr::null_mut(), |s| s.into_raw())
    }))
    .unwrap_or(std::ptr::null_mut())
}

/// `Coeur.extraire(lecture)` : le `.map` tiré d'une sauvegarde complète, `null`
/// si ce n'en est pas une.
#[unsafe(no_mangle)]
pub extern "system" fn Java_fr_protogulix_td5_Coeur_extraire<'l>(
    env: JNIEnv<'l>,
    _classe: JClass<'l>,
    lecture: JByteArray<'l>,
) -> jni::sys::jbyteArray {
    catch_unwind(AssertUnwindSafe(|| {
        let lecture = env.convert_byte_array(&lecture).unwrap_or_default();
        carto::map_depuis_lecture(&lecture)
            .and_then(|map| env.byte_array_from_slice(&map).ok())
            .map_or(std::ptr::null_mut(), |t| t.into_raw())
    }))
    .unwrap_or(std::ptr::null_mut())
}

/// `Coeur.controler(map)` : `total⇥inscrite` de la partie carburant d'un `.map`,
/// `abime` si sa somme Nanocom est fausse, `null` si ce n'en est pas un.
#[unsafe(no_mangle)]
pub extern "system" fn Java_fr_protogulix_td5_Coeur_controler<'l>(
    env: JNIEnv<'l>,
    _classe: JClass<'l>,
    map: JByteArray<'l>,
) -> jni::sys::jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let map = env.convert_byte_array(&map).unwrap_or_default();
        let texte = match carto::somme_map(&map) {
            Some(somme) => champs(Some(somme)),
            None if carto::forme_map(&map) && !carto::map_intact(&map) => "abime".into(),
            None => return std::ptr::null_mut(),
        };
        env.new_string(texte)
            .map_or(std::ptr::null_mut(), |s| s.into_raw())
    }))
    .unwrap_or(std::ptr::null_mut())
}
