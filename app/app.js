// SPDX-License-Identifier: GPL-3.0-or-later
// Application web de Td5 Passerelle : tableau de bord en lecture seule.
// Interface du boîtier : docs/api.md.

"use strict";

// Mesures affichées en tuile avec une courbe.
const MESURES = {
  regime: { decimales: 0 },
  batterie: { decimales: 2 },
  liquide: { decimales: 1 },
  pression_collecteur: { decimales: 1 },
  vitesse: { decimales: 0 },
};
// Colonnes du tableau des dernières mesures.
const COLONNES_TABLEAU = ["regime", "batterie", "liquide"];
const FENETRE_MS = 60_000;   // durée affichée par les courbes
const DELAI_FIGE_MS = 3_000; // sans mesure depuis ce délai, les valeurs sont figées
const LIGNES_TABLEAU = 20;

const historique = Object.fromEntries(Object.keys(MESURES).map((id) => [id, []]));
const lignesTableau = [];
let etatSession = null;
let derniereMesure = 0;
let boitierJoignable = false;
let definitions = {}; // ident -> définition publiée par /api/definitions

const formatHeure = new Intl.DateTimeFormat("fr-FR", { hour: "2-digit", minute: "2-digit", second: "2-digit" });

function formater(id, valeur) {
  if (valeur === null || valeur === undefined) return "—";
  const decimales = MESURES[id]?.decimales ?? definitions[id]?.decimales ?? 1;
  return valeur.toLocaleString("fr-FR", { minimumFractionDigits: decimales, maximumFractionDigits: decimales });
}

// --- état -------------------------------------------------------------------

const ETATS = {
  ouverte: { classe: "bon", icone: "✓", texte: "Session ouverte" },
  ouverture: { classe: "attention", icone: "◐", texte: "Ouverture de la session" },
  erreur: { classe: "critique", icone: "⚠", texte: "Session perdue, nouvel essai" },
  fermee: { classe: "neutre", icone: "■", texte: "Session fermée" },
};

function afficherEtat() {
  let etat;
  if (!boitierJoignable) {
    etat = { classe: "critique", icone: "⚠", texte: "Boîtier injoignable" };
  } else if (etatSession?.session === "ouverte" && Date.now() - derniereMesure > DELAI_FIGE_MS) {
    etat = { classe: "attention", icone: "⏸", texte: "Données figées" };
  } else {
    etat = ETATS[etatSession?.session] ?? { classe: "neutre", icone: "…", texte: "En attente du boîtier" };
  }
  const element = document.getElementById("etat");
  element.className = `etat etat--${etat.classe}`;
  element.querySelector(".etat__icone").textContent = etat.icone;
  element.querySelector(".etat__texte").textContent = etat.texte;
  document.querySelector(".viz-root").classList.toggle("fige", etat.classe !== "bon");

  const erreur = document.getElementById("erreur");
  erreur.hidden = !(boitierJoignable && etatSession?.erreur);
  erreur.textContent = etatSession?.erreur ? `Dernière erreur : ${etatSession.erreur}` : "";
}

function recevoirEtat(etat) {
  etatSession = etat;
  document.getElementById("source").textContent =
    `Source : ${etat.source} · ECU : ${etat.ecu ?? "inconnu"}`;
  const simulee = etat.source.startsWith("simulateur");
  const rejouee = etat.source.startsWith("rejeu");
  document.getElementById("simulation").hidden = !(simulee || rejouee);
  document.getElementById("simulation-texte").textContent = rejouee
    ? "Rejeu d'une trace enregistrée : ces valeurs ne sont pas lues en direct."
    : "Données simulées : ces valeurs ne viennent pas d'un véhicule.";
  document.getElementById("compteurs").textContent = `${etat.cycles} cycles · ${etat.erreurs} erreurs`;
  afficherEtat();
}

// --- mesures ----------------------------------------------------------------

function recevoirMesures(mesures) {
  const t = Date.parse(mesures.t);
  derniereMesure = Date.now();
  for (const [id, mesure] of Object.entries(mesures.valeurs)) {
    if (!(id in MESURES)) continue;
    document.querySelector(`[data-valeur="${id}"]`).textContent = formater(id, mesure.valeur);
    const points = historique[id];
    points.push({ t, v: mesure.valeur });
    while (points.length && points[0].t < t - FENETRE_MS) points.shift();
    dessinerCourbe(id);
  }
  ajouterLigne(t, mesures.valeurs);
  for (const [id, mesure] of Object.entries(mesures.valeurs)) {
    const cellule = document.querySelector(`[data-toutes="${id}"]`);
    if (cellule) cellule.textContent = formater(id, mesure.valeur);
  }
  if (etatSession) {
    etatSession.cycles = mesures.cycle;
    etatSession.erreurs = mesures.erreurs;
    document.getElementById("compteurs").textContent = `${etatSession.cycles} cycles · ${etatSession.erreurs} erreurs`;
  }
  afficherEtat();
}

function ajouterLigne(t, valeurs) {
  lignesTableau.unshift([formatHeure.format(t), ...COLONNES_TABLEAU.map((id) => formater(id, valeurs[id]?.valeur))]);
  lignesTableau.length = Math.min(lignesTableau.length, LIGNES_TABLEAU);
  const corps = document.getElementById("lignes");
  corps.replaceChildren(...lignesTableau.map((cellules) => {
    const tr = document.createElement("tr");
    for (const texte of cellules) {
      const td = document.createElement("td");
      td.textContent = texte;
      tr.append(td);
    }
    return tr;
  }));
}

// --- toutes les mesures -----------------------------------------------------

async function chargerDefinitions() {
  try {
    const reponse = await fetch("api/definitions");
    const { mesures } = await reponse.json();
    definitions = Object.fromEntries(mesures.map((m) => [m.ident, m]));
    const reserves = [];
    document.getElementById("toutes-lignes").replaceChildren(...mesures.map((m) => {
      const tr = document.createElement("tr");
      const nom = document.createElement("td");
      nom.textContent = m.nom;
      if (m.a_verifier) {
        // Une réserve partagée par plusieurs mesures garde un seul numéro.
        if (!reserves.includes(m.a_verifier)) reserves.push(m.a_verifier);
        const renvoi = document.createElement("sup");
        renvoi.textContent = ` ${reserves.indexOf(m.a_verifier) + 1}`;
        renvoi.title = `À vérifier : ${m.a_verifier}`;
        nom.append(renvoi);
      }
      const valeur = document.createElement("td");
      valeur.dataset.toutes = m.ident;
      valeur.textContent = "—";
      const unite = document.createElement("td");
      unite.textContent = m.unite || "valeur brute";
      tr.append(nom, valeur, unite);
      return tr;
    }));
    document.getElementById("toutes-reserves").replaceChildren(...reserves.map((texte) => {
      const li = document.createElement("li");
      li.textContent = `À vérifier : ${texte}`;
      return li;
    }));
  } catch {
    setTimeout(chargerDefinitions, 2000); // boîtier pas encore joignable : nouvel essai
  }
}

// --- défauts ----------------------------------------------------------------

const ETATS_DEFAUT = {
  present: { classe: "critique", icone: "⚠", texte: "Présent" },
  memorise: { classe: "attention", icone: "●", texte: "Mémorisé" },
  inconnu: { classe: "neutre", icone: "?", texte: "État inconnu" },
};

function recevoirDefauts(lecture) {
  const resume = document.getElementById("defauts-resume");
  const liste = document.getElementById("defauts-liste");
  const heure = formatHeure.format(Date.parse(lecture.t));
  if (!lecture.disponible) {
    resume.textContent = `Lecture des défauts non disponible sur ce calculateur (${heure}).`;
    liste.replaceChildren();
    return;
  }
  const n = lecture.defauts.length;
  resume.textContent = n === 0
    ? `Aucun défaut signalé (lu à ${heure}).`
    : `${n} défaut${n > 1 ? "s" : ""} signalé${n > 1 ? "s" : ""} (lu à ${heure}).`;
  liste.replaceChildren(...lecture.defauts.map((d) => {
    const etat = ETATS_DEFAUT[d.etat] ?? ETATS_DEFAUT.inconnu;
    const li = document.createElement("li");
    li.className = "defaut";
    const code = document.createElement("span");
    code.className = "defaut__code";
    code.textContent = d.code;
    const libelle = document.createElement("span");
    libelle.className = "defaut__libelle";
    libelle.textContent = d.libelle ?? "Défaut non décrit par les sources";
    const details = document.createElement("span");
    details.className = "defaut__details";
    const etiquette = document.createElement("span");
    etiquette.className = `etiquette etiquette--${etat.classe}`;
    etiquette.textContent = `${etat.icone} ${etat.texte}`;
    details.append(etiquette);
    if (d.a_verifier) {
      const reserve = document.createElement("span");
      reserve.className = "defaut__reserve";
      reserve.textContent = `Libellé à vérifier : ${d.a_verifier}`;
      details.append(reserve);
    }
    li.append(code, libelle, details);
    return li;
  }));
}

// --- courbes ----------------------------------------------------------------

const SVG = "http://www.w3.org/2000/svg";

function preparerCourbe(conteneur) {
  const svg = document.createElementNS(SVG, "svg");
  svg.setAttribute("preserveAspectRatio", "none");
  const ligne = document.createElementNS(SVG, "path");
  ligne.setAttribute("class", "ligne");
  ligne.setAttribute("vector-effect", "non-scaling-stroke");
  const repere = document.createElementNS(SVG, "line");
  repere.setAttribute("class", "repere");
  repere.setAttribute("vector-effect", "non-scaling-stroke");
  repere.style.display = "none";
  const point = document.createElementNS(SVG, "circle");
  point.setAttribute("class", "point");
  point.setAttribute("r", 4);
  point.style.display = "none"; // affiché à la première mesure
  svg.append(ligne, repere, point);
  const bulle = document.createElement("span");
  bulle.className = "bulle";
  bulle.hidden = true;
  conteneur.append(svg, bulle);
  conteneur._elements = { svg, ligne, repere, point, bulle };
  conteneur.addEventListener("pointermove", (e) => survoler(conteneur, e));
  conteneur.addEventListener("pointerdown", (e) => survoler(conteneur, e));
  conteneur.addEventListener("pointerleave", () => quitter(conteneur));
}

function echelles(id, largeur, hauteur) {
  const points = historique[id];
  const valeurs = points.map((p) => p.v).filter((v) => v !== null);
  if (!valeurs.length) return null;
  let min = Math.min(...valeurs);
  let max = Math.max(...valeurs);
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
  const { svg, ligne, point } = conteneur._elements;
  const largeur = conteneur.clientWidth || 300;
  const hauteur = conteneur.clientHeight || 56;
  svg.setAttribute("viewBox", `0 0 ${largeur} ${hauteur}`);
  const e = echelles(id, largeur, hauteur);
  if (!e) {
    ligne.setAttribute("d", "");
    point.style.display = "none";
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
  // Point sur la dernière mesure, absent si elle a échoué.
  const dernier = historique[id][historique[id].length - 1];
  point.style.display = dernier.v === null ? "none" : "";
  if (dernier.v !== null) {
    point.setAttribute("cx", e.x(dernier.t));
    point.setAttribute("cy", e.y(dernier.v));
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
  const unite = conteneur.closest("section, article").querySelector(".unite").textContent;
  bulle.textContent = `${formater(id, proche.v)} ${unite} · ${age <= 0 ? "maintenant" : `il y a ${age} s`}`;
  bulle.style.left = `${x}px`;
  bulle.hidden = false;
}

function quitter(conteneur) {
  delete conteneur._survol;
  conteneur._elements.repere.style.display = "none";
  conteneur._elements.bulle.hidden = true;
}

// --- connexion au boîtier ---------------------------------------------------

function connecter() {
  const flux = new EventSource("api/flux");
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

document.querySelectorAll("[data-courbe]").forEach(preparerCourbe);
window.addEventListener("resize", () => Object.keys(MESURES).forEach(dessinerCourbe));
setInterval(afficherEtat, 1000);
chargerDefinitions();
connecter();
