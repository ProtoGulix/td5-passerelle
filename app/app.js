// SPDX-License-Identifier: GPL-3.0-or-later
// Application web de Td5 Passerelle : tableau de bord en lecture seule.
// Interface du boîtier : docs/api.md.

"use strict";

const FENETRE_MS = 60_000;   // durée affichée par les courbes
const DELAI_FIGE_MS = 3_000; // sans mesure depuis ce délai, les valeurs sont figées
const LIGNES_HISTORIQUE = 20;
const COLONNES_HISTORIQUE = ["regime", "batterie", "liquide"];

// Tuiles du tableau de bord, dans l'ordre d'affichage.
const TUILES = ["batterie", "liquide", "vitesse", "air_admission", "carburant", "debit_injecte"];

// Échelles des cadrans : choix d'affichage, pas des limites du moteur.
const CADRANS = {
  regime: { min: 0, max: 5000, pas: 1000, chiffre: (v) => v / 1000, unite: "tr/min", echelle: "graduations × 1000" },
  suralimentation: { min: 0, max: 1.6, pas: 0.4, chiffre: (v) => v.toLocaleString("fr-FR"), unite: "bar" },
};

// Mesures calculées dans l'application à partir des mesures du boîtier.
const DERIVEES = {
  suralimentation: {
    ident: "suralimentation",
    nom: "Suralimentation",
    unite: "bar",
    decimales: 2,
    a_verifier: null,
    calculer: (v) => (v.pression_collecteur == null || v.pression_atmospherique == null
      ? null : (v.pression_collecteur - v.pression_atmospherique) / 100),
  },
};

const CONDUITE_DEFAUT = ["regime", "suralimentation", "liquide", "vitesse"];

// --- état de l'application ----------------------------------------------------

let definitions = {};          // ident -> définition (/api/definitions + dérivées)
let ordreMesures = [];         // idents dans l'ordre de la table
const historique = {};         // ident -> [{t, v}] sur la dernière minute
const valeurs = {};            // ident -> dernière valeur
const lignesHistorique = [];
let etatSession = null;
let derniereMesure = 0;
let boitierJoignable = false;
let nombreDefauts = null;
let verrouEcran = null;

const reglages = Object.assign(
  { theme: "dark", conduite: CONDUITE_DEFAUT },
  JSON.parse(localStorage.getItem("td5-reglages") || "{}"),
);
function enregistrerReglages() {
  localStorage.setItem("td5-reglages", JSON.stringify(reglages));
}

const formatHeure = new Intl.DateTimeFormat("fr-FR", { hour: "2-digit", minute: "2-digit", second: "2-digit" });
const $ = (id) => document.getElementById(id);

function definition(id) {
  return definitions[id] ?? DERIVEES[id];
}

function formater(id, valeur) {
  if (valeur === null || valeur === undefined) return "—";
  const decimales = definition(id)?.decimales ?? 1;
  return valeur.toLocaleString("fr-FR", { minimumFractionDigits: decimales, maximumFractionDigits: decimales });
}

// --- navigation ---------------------------------------------------------------

const VUES = ["tableau", "mesures", "defauts", "session"];

function afficherVue() {
  const demandee = location.hash.slice(1);
  const vue = VUES.includes(demandee) ? demandee : "tableau";
  for (const v of VUES) $(`vue-${v}`).hidden = v !== vue;
  document.querySelectorAll(".onglets a").forEach((a) => {
    if (a.dataset.vue === vue) a.setAttribute("aria-current", "page");
    else a.removeAttribute("aria-current");
  });
  // Les courbes d'une vue masquée n'ont pas de taille : on les redessine en l'affichant.
  if (vue === "tableau") ordreMesures.concat(Object.keys(DERIVEES)).forEach(dessinerCourbe);
}

// --- thème ---------------------------------------------------------------------

function appliquerTheme() {
  document.documentElement.dataset.theme = reglages.theme;
  $("reglage-theme").value = reglages.theme;
}

// --- état de la session ---------------------------------------------------------

const ETATS = {
  ouverte: { classe: "bon", icone: "✓", texte: "Session ouverte" },
  ouverture: { classe: "attention", icone: "◐", texte: "Ouverture de la session" },
  erreur: { classe: "critique", icone: "⚠", texte: "Session perdue, nouvel essai" },
  fermee: { classe: "neutre", icone: "■", texte: "Session fermée" },
};

function etatCourant() {
  if (!boitierJoignable) return { classe: "critique", icone: "⚠", texte: "Boîtier injoignable" };
  if (etatSession?.session === "ouverte" && Date.now() - derniereMesure > DELAI_FIGE_MS) {
    return { classe: "attention", icone: "⏸", texte: "Données figées" };
  }
  return ETATS[etatSession?.session] ?? { classe: "neutre", icone: "…", texte: "En attente du boîtier" };
}

function peindreEtat(element, etat) {
  element.className = `etat etat--${etat.classe}`;
  element.querySelector(".etat__icone").textContent = etat.icone;
  element.querySelector(".etat__texte").textContent = etat.texte;
}

function afficherEtat() {
  const etat = etatCourant();
  peindreEtat($("etat"), etat);
  peindreEtat($("conduite-etat"), etat);
  const fige = etat.classe !== "bon";
  document.querySelector(".viz-root").classList.toggle("fige", fige);
  $("conduite").classList.toggle("fige", fige);
  $("session-etat").textContent = etat.texte;

  const erreur = $("erreur");
  erreur.hidden = !(boitierJoignable && etatSession?.erreur);
  erreur.textContent = etatSession?.erreur ? `Dernière erreur : ${etatSession.erreur}` : "";
}

function afficherCompteurs() {
  if (!etatSession) return;
  $("session-cycles").textContent = etatSession.cycles.toLocaleString("fr-FR");
  $("session-erreurs").textContent = etatSession.erreurs.toLocaleString("fr-FR");
}

function recevoirEtat(etat) {
  etatSession = etat;
  const simulee = etat.source.startsWith("simulateur");
  const rejouee = etat.source.startsWith("rejeu");
  $("simulation").hidden = !(simulee || rejouee);
  $("simulation-texte").textContent = rejouee
    ? "Rejeu d'une trace enregistrée : ces valeurs ne sont pas lues en direct."
    : "Données simulées : ces valeurs ne viennent pas d'un véhicule.";
  $("session-source").textContent = etat.source;
  $("session-ecu").textContent = etat.ecu ?? "référence inconnue";
  $("session-depuis").textContent = formatHeure.format(Date.parse(etat.depuis));
  afficherCompteurs();
  afficherEtat();
}

// --- mesures --------------------------------------------------------------------

function recevoirMesures(mesures) {
  const t = Date.parse(mesures.t);
  derniereMesure = Date.now();
  const brutes = {};
  for (const [id, mesure] of Object.entries(mesures.valeurs)) brutes[id] = mesure.valeur;
  for (const [id, derivee] of Object.entries(DERIVEES)) brutes[id] = derivee.calculer(brutes);

  for (const [id, valeur] of Object.entries(brutes)) {
    valeurs[id] = valeur;
    const points = (historique[id] ??= []);
    points.push({ t, v: valeur });
    while (points.length && points[0].t < t - FENETRE_MS) points.shift();
    document.querySelectorAll(`[data-valeur="${id}"]`).forEach((e) => { e.textContent = formater(id, valeur); });
    dessinerCourbe(id);
  }
  for (const id of Object.keys(CADRANS)) dessinerCadran(id);
  ajouterLigneHistorique(t);
  if (etatSession) {
    etatSession.cycles = mesures.cycle;
    etatSession.erreurs = mesures.erreurs;
    afficherCompteurs();
  }
  afficherEtat();
}

function ajouterLigneHistorique(t) {
  lignesHistorique.unshift([formatHeure.format(t), ...COLONNES_HISTORIQUE.map((id) => formater(id, valeurs[id]))]);
  lignesHistorique.length = Math.min(lignesHistorique.length, LIGNES_HISTORIQUE);
  $("historique").replaceChildren(...lignesHistorique.map((cellules) => {
    const tr = document.createElement("tr");
    for (const texte of cellules) {
      const td = document.createElement("td");
      td.textContent = texte;
      tr.append(td);
    }
    return tr;
  }));
}

// --- définitions : tuiles, table, réglages ------------------------------------

function element(balise, classe, texte) {
  const e = document.createElement(balise);
  if (classe) e.className = classe;
  if (texte !== undefined) e.textContent = texte;
  return e;
}

function construireTuiles() {
  $("tuiles").replaceChildren(...TUILES.filter((id) => definition(id)).map((id) => {
    const d = definition(id);
    const tuile = element("article", "tuile");
    tuile.setAttribute("aria-label", d.nom);
    const valeur = element("p", "tuile__valeur");
    const nombre = element("span", null, formater(id, valeurs[id]));
    nombre.dataset.valeur = id;
    valeur.append(nombre, " ", element("span", "unite", d.unite));
    const courbe = element("div", "courbe");
    courbe.dataset.courbe = id;
    courbe.setAttribute("aria-hidden", "true");
    tuile.append(element("h2", "tuile__titre", d.nom), valeur, courbe);
    preparerCourbe(courbe);
    return tuile;
  }));
}

function construireTable() {
  const reserves = [];
  $("toutes-lignes").replaceChildren(...ordreMesures.concat(Object.keys(DERIVEES)).map((id) => {
    const d = definition(id);
    const tr = document.createElement("tr");
    const nom = element("td", null, d.nom);
    if (d.a_verifier) {
      // Une réserve partagée par plusieurs mesures garde un seul numéro.
      if (!reserves.includes(d.a_verifier)) reserves.push(d.a_verifier);
      const renvoi = element("sup", null, ` ${reserves.indexOf(d.a_verifier) + 1}`);
      renvoi.title = `À vérifier : ${d.a_verifier}`;
      nom.append(renvoi);
    }
    if (DERIVEES[id]) nom.append(element("span", "note", " (calculée)"));
    const valeur = element("td", null, formater(id, valeurs[id]));
    valeur.dataset.valeur = id;
    tr.append(nom, valeur, element("td", null, d.unite || "valeur brute"));
    return tr;
  }));
  $("toutes-reserves").replaceChildren(...reserves.map((texte) => element("li", null, `À vérifier : ${texte}`)));
}

function construireReglagesConduite() {
  const choix = ordreMesures.concat(Object.keys(DERIVEES));
  $("reglage-conduite").replaceChildren(...reglages.conduite.map((actuel, rang) => {
    const select = document.createElement("select");
    select.setAttribute("aria-label", `Case ${rang + 1}`);
    for (const id of choix) {
      const option = element("option", null, definition(id).nom);
      option.value = id;
      option.selected = id === actuel;
      select.append(option);
    }
    select.addEventListener("change", () => {
      reglages.conduite[rang] = select.value;
      enregistrerReglages();
      construireConduite();
    });
    return select;
  }));
}

async function chargerDefinitions() {
  try {
    const { mesures } = await (await fetch("api/definitions")).json();
    definitions = Object.fromEntries(mesures.map((m) => [m.ident, m]));
    ordreMesures = mesures.map((m) => m.ident);
    reglages.conduite = reglages.conduite.map((id, i) => (definition(id) ? id : CONDUITE_DEFAUT[i]));
    construireTuiles();
    construireTable();
    construireReglagesConduite();
    construireConduite();
    afficherVue();
  } catch {
    setTimeout(chargerDefinitions, 2000); // boîtier pas encore joignable : nouvel essai
  }
}

// --- cadrans ----------------------------------------------------------------------

const SVG = "http://www.w3.org/2000/svg";
const ANGLE_DEBUT = 150; // degrés, sens horaire depuis l'axe des x (y vers le bas)
const BALAYAGE = 240;
const CENTRE = { x: 100, y: 100 };
const RAYON = 80;

function point(angle, rayon) {
  const a = (angle * Math.PI) / 180;
  return { x: CENTRE.x + rayon * Math.cos(a), y: CENTRE.y + rayon * Math.sin(a) };
}

function arc(fraction) {
  const debut = point(ANGLE_DEBUT, RAYON);
  const fin = point(ANGLE_DEBUT + BALAYAGE * fraction, RAYON);
  const grand = BALAYAGE * fraction > 180 ? 1 : 0;
  return `M${debut.x.toFixed(2)},${debut.y.toFixed(2)} A${RAYON},${RAYON} 0 ${grand} 1 ${fin.x.toFixed(2)},${fin.y.toFixed(2)}`;
}

function svg(balise, attributs, texte) {
  const e = document.createElementNS(SVG, balise);
  for (const [k, v] of Object.entries(attributs)) e.setAttribute(k, v);
  if (texte !== undefined) e.textContent = texte;
  return e;
}

function preparerCadran(figure) {
  const id = figure.dataset.cadran;
  const c = CADRANS[id];
  const dessin = figure.querySelector("svg");
  dessin.append(svg("path", { class: "piste", d: arc(1) }));
  const valeurArc = svg("path", { class: "arc", d: "" });
  dessin.append(valeurArc);
  for (let v = c.min; v <= c.max + 1e-9; v += c.pas) {
    const angle = ANGLE_DEBUT + (BALAYAGE * (v - c.min)) / (c.max - c.min);
    const a = point(angle, RAYON - 9);
    const b = point(angle, RAYON - 15);
    dessin.append(svg("line", { class: "graduation", x1: a.x, y1: a.y, x2: b.x, y2: b.y }));
    const p = point(angle, RAYON - 26);
    dessin.append(svg("text", { class: "chiffre", x: p.x, y: p.y + 4 }, c.chiffre(Math.round(v * 100) / 100)));
  }
  const texteValeur = svg("text", { class: "valeur", x: 100, y: 112 }, "—");
  dessin.append(texteValeur, svg("text", { class: "unite", x: 100, y: 132 }, c.unite));
  if (c.echelle) dessin.append(svg("text", { class: "echelle", x: 100, y: 162 }, c.echelle));
  figure._elements = { dessin, valeurArc, texteValeur };
}

function dessinerCadran(id) {
  const figure = document.querySelector(`[data-cadran="${id}"]`);
  const { dessin, valeurArc, texteValeur } = figure._elements;
  const c = CADRANS[id];
  const v = valeurs[id];
  texteValeur.textContent = formater(id, v);
  if (v === null || v === undefined) {
    valeurArc.setAttribute("d", "");
  } else {
    const fraction = Math.min(1, Math.max(0, (v - c.min) / (c.max - c.min)));
    valeurArc.setAttribute("d", fraction > 0.002 ? arc(fraction) : "");
  }
  dessin.setAttribute("aria-label", `${definition(id)?.nom ?? id} : ${formater(id, v)} ${c.unite}`);
}

// --- courbes de la dernière minute ---------------------------------------------------

function preparerCourbe(conteneur) {
  const dessin = svg("svg", { preserveAspectRatio: "none" });
  const ligne = svg("path", { class: "ligne", "vector-effect": "non-scaling-stroke" });
  const repere = svg("line", { class: "repere", "vector-effect": "non-scaling-stroke" });
  repere.style.display = "none";
  const pointFinal = svg("circle", { class: "point", r: 3.5 });
  pointFinal.style.display = "none"; // affiché à la première mesure
  dessin.append(ligne, repere, pointFinal);
  const bulle = element("span", "bulle");
  bulle.hidden = true;
  conteneur.append(dessin, bulle);
  conteneur._elements = { dessin, ligne, repere, pointFinal, bulle };
  conteneur.addEventListener("pointermove", (e) => survoler(conteneur, e));
  conteneur.addEventListener("pointerdown", (e) => survoler(conteneur, e));
  conteneur.addEventListener("pointerleave", () => quitter(conteneur));
  dessinerCourbe(conteneur.dataset.courbe);
}

function echelles(id, largeur, hauteur) {
  const points = historique[id] ?? [];
  const nombres = points.map((p) => p.v).filter((v) => v !== null);
  if (!nombres.length) return null;
  let min = Math.min(...nombres);
  let max = Math.max(...nombres);
  const marge = Math.max((max - min) * 0.1, Math.abs(max) * 0.01, 1e-3);
  min -= marge;
  max += marge;
  const fin = points[points.length - 1].t;
  const debut = fin - FENETRE_MS;
  return {
    x: (t) => ((t - debut) / FENETRE_MS) * largeur,
    y: (v) => hauteur - ((v - min) / (max - min)) * hauteur,
    t: (x) => debut + (x / largeur) * FENETRE_MS,
  };
}

function dessinerCourbe(id) {
  const conteneur = document.querySelector(`[data-courbe="${id}"]`);
  if (!conteneur?._elements) return;
  const { dessin, ligne, pointFinal } = conteneur._elements;
  const largeur = conteneur.clientWidth;
  const hauteur = conteneur.clientHeight;
  if (!largeur) return; // vue masquée : redessinée quand elle s'affiche
  dessin.setAttribute("viewBox", `0 0 ${largeur} ${hauteur}`);
  const e = echelles(id, largeur, hauteur);
  if (!e) {
    ligne.setAttribute("d", "");
    pointFinal.style.display = "none";
    return;
  }
  // Une lecture en échec (valeur null) coupe la courbe au lieu de l'interpoler.
  let d = "";
  let enCours = false;
  for (const p of historique[id]) {
    if (p.v === null) {
      enCours = false;
      continue;
    }
    d += `${enCours ? "L" : "M"}${e.x(p.t).toFixed(1)},${e.y(p.v).toFixed(1)}`;
    enCours = true;
  }
  ligne.setAttribute("d", d);
  const dernier = historique[id][historique[id].length - 1];
  pointFinal.style.display = dernier.v === null ? "none" : "";
  if (dernier.v !== null) {
    pointFinal.setAttribute("cx", e.x(dernier.t));
    pointFinal.setAttribute("cy", e.y(dernier.v));
  }
  if (conteneur._survol !== undefined) survoler(conteneur, null);
}

function survoler(conteneur, evenement) {
  const id = conteneur.dataset.courbe;
  const { repere, bulle } = conteneur._elements;
  const rect = conteneur.getBoundingClientRect();
  if (evenement) conteneur._survol = evenement.clientX - rect.left;
  const e = echelles(id, rect.width, rect.height);
  if (!e) return;
  const tVise = e.t(conteneur._survol);
  const proche = historique[id].reduce((a, b) => (Math.abs(b.t - tVise) < Math.abs(a.t - tVise) ? b : a));
  const x = e.x(proche.t);
  repere.setAttribute("x1", x);
  repere.setAttribute("x2", x);
  repere.setAttribute("y1", 0);
  repere.setAttribute("y2", rect.height);
  repere.style.display = "";
  const age = Math.round((Date.now() - proche.t) / 1000);
  bulle.textContent = `${formater(id, proche.v)} ${definition(id)?.unite ?? ""} · ${age <= 0 ? "maintenant" : `il y a ${age} s`}`;
  bulle.style.left = `${Math.min(Math.max(x, 50), rect.width - 50)}px`;
  bulle.hidden = false;
}

function quitter(conteneur) {
  delete conteneur._survol;
  conteneur._elements.repere.style.display = "none";
  conteneur._elements.bulle.hidden = true;
}

// --- défauts --------------------------------------------------------------------------

const ETATS_DEFAUT = {
  present: { classe: "critique", icone: "⚠", texte: "Présent" },
  memorise: { classe: "attention", icone: "●", texte: "Mémorisé" },
  inconnu: { classe: "neutre", icone: "?", texte: "État inconnu" },
};

function recevoirDefauts(lecture) {
  const heure = formatHeure.format(Date.parse(lecture.t));
  const liste = $("defauts-liste");
  if (!lecture.disponible) {
    nombreDefauts = null;
    $("defauts-resume").textContent = `Lecture des défauts non disponible sur ce calculateur (${heure}).`;
    liste.replaceChildren();
  } else {
    const n = lecture.defauts.length;
    nombreDefauts = n;
    $("defauts-resume").textContent = n === 0
      ? `Aucun défaut signalé (lu à ${heure}).`
      : `${n} défaut${n > 1 ? "s" : ""} signalé${n > 1 ? "s" : ""} (lu à ${heure}).`;
    liste.replaceChildren(...lecture.defauts.map((d) => {
      const etat = ETATS_DEFAUT[d.etat] ?? ETATS_DEFAUT.inconnu;
      const li = element("li", "defaut");
      const details = element("span", "defaut__details");
      details.append(element("span", `etiquette etiquette--${etat.classe}`, `${etat.icone} ${etat.texte}`));
      if (d.a_verifier) details.append(element("span", "defaut__reserve", `Libellé à vérifier : ${d.a_verifier}`));
      li.append(element("span", "defaut__code", d.code),
        element("span", null, d.libelle ?? "Défaut non décrit par les sources"), details);
      return li;
    }));
  }
  afficherRappelDefauts(lecture);
}

function afficherRappelDefauts(lecture) {
  const n = nombreDefauts;
  const presents = lecture.defauts.filter((d) => d.etat === "present").length;
  const pastille = $("onglet-defauts-nombre");
  pastille.hidden = !n;
  pastille.textContent = n ?? "";
  const rappel = $("rappel-defauts");
  rappel.hidden = n === null;
  rappel.textContent = n === 0 ? "✓ Aucun défaut signalé"
    : `⚠ ${n} défaut${n > 1 ? "s" : ""}${presents ? `, dont ${presents} présent${presents > 1 ? "s" : ""}` : ""}`;
  const indicateur = $("conduite-defauts");
  indicateur.hidden = !n;
  indicateur.textContent = `⚠ ${n} défaut${n > 1 ? "s" : ""}`;
}

// --- mode conduite ----------------------------------------------------------------------

function construireConduite() {
  $("conduite-cases").replaceChildren(...reglages.conduite.map((id) => {
    const d = definition(id);
    const caseConduite = element("div", "case");
    const valeur = element("span", "case__valeur", formater(id, valeurs[id]));
    valeur.dataset.valeur = id;
    caseConduite.append(element("span", "case__nom", d?.nom ?? id), valeur, element("span", "case__unite", d?.unite ?? ""));
    return caseConduite;
  }));
}

async function garderEcranAllume() {
  try {
    verrouEcran = await navigator.wakeLock?.request("screen");
  } catch {
    verrouEcran = null; // refusé (batterie faible, navigateur) : le mode reste utilisable
  }
}

async function ouvrirConduite() {
  $("conduite").hidden = false;
  try {
    await document.documentElement.requestFullscreen?.({ navigationUI: "hide" });
    await screen.orientation?.lock?.("landscape");
  } catch {
    // plein écran ou orientation refusés : affichage dans la page
  }
  garderEcranAllume();
}

async function fermerConduite() {
  $("conduite").hidden = true;
  verrouEcran?.release();
  verrouEcran = null;
  if (document.fullscreenElement) await document.exitFullscreen().catch(() => {});
}

document.addEventListener("visibilitychange", () => {
  // Le verrou tombe quand la page passe en arrière-plan : on le reprend au retour.
  if (document.visibilityState === "visible" && !$("conduite").hidden) garderEcranAllume();
});
document.addEventListener("fullscreenchange", () => {
  if (!document.fullscreenElement && !$("conduite").hidden) fermerConduite();
});

// --- connexion au boîtier --------------------------------------------------------------

function connecter() {
  // L'heure du téléphone sert d'horloge au boîtier, qui n'en a pas (docs/api.md).
  const flux = new EventSource(`api/flux?horloge=${Date.now()}`);
  flux.addEventListener("open", () => {
    boitierJoignable = true;
    afficherEtat();
  });
  flux.addEventListener("etat", (e) => recevoirEtat(JSON.parse(e.data)));
  flux.addEventListener("mesures", (e) => recevoirMesures(JSON.parse(e.data)));
  flux.addEventListener("defauts", (e) => recevoirDefauts(JSON.parse(e.data)));
  flux.addEventListener("error", () => {
    // EventSource se reconnecte seul ; on signale la coupure en attendant.
    boitierJoignable = false;
    afficherEtat();
  });
}

// --- démarrage ---------------------------------------------------------------------------

appliquerTheme();
$("reglage-theme").addEventListener("change", (e) => {
  reglages.theme = e.target.value;
  enregistrerReglages();
  appliquerTheme();
});
$("ouvrir-conduite").addEventListener("click", ouvrirConduite);
$("fermer-conduite").addEventListener("click", fermerConduite);
document.querySelectorAll("[data-cadran]").forEach(preparerCadran);
window.addEventListener("hashchange", afficherVue);
window.addEventListener("resize", () => Object.keys(historique).forEach(dessinerCourbe));
afficherVue();
setInterval(afficherEtat, 1000);
chargerDefinitions();
connecter();
