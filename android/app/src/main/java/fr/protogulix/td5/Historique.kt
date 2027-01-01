// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import java.util.Locale

/** Une grandeur affichable ; `echelle` est la plus petite étendue de sa courbe. */
data class Grandeur(val id: String, val nom: String, val unite: String, val echelle: Float, val cumul: Boolean = false)

/** Valeurs proposées par le mode route ; les conso et la distance sont calculées ici. */
val GRANDEURS = listOf(
    Grandeur("vitesse", "Vitesse", "km/h", 20f),
    Grandeur("regime", "Régime", "tr/min", 500f),
    Grandeur("conso_inst", "Conso instantanée", "L/100", 4f),
    Grandeur("conso_trajet", "Conso du trajet", "L/100", 2f, true),
    Grandeur("carburant_l", "Carburant consommé", "L", 0.5f, true),
    Grandeur("distance", "Distance du trajet", "km", 1f, true),
    Grandeur("duree", "Durée", "min", 5f, true),
    Grandeur("liquide", "Liquide refroid.", "°C", 10f),
    Grandeur("pression_collecteur", "Pression turbo", "kPa", 30f),
    Grandeur("batterie", "Batterie", "V", 1f),
    Grandeur("air_admission", "Air admission", "°C", 10f),
    Grandeur("debit_air", "Débit d'air", "kg/h", 50f),
    Grandeur("carburant", "Carburant", "°C", 10f),
    Grandeur("debit_injecte", "Débit injecté", "mg/cp", 10f),
)

fun grandeur(id: String) = GRANDEURS.firstOrNull { it.id == id }
    ?: Historique.derniere(id, null).let { Grandeur(id, it?.nom ?: id, it?.unite ?: "", 0f) }

enum class Fenetre(val libelle: String, val ms: Long) {
    UNE("1 min", 60_000),
    CINQ("5 min", 300_000),
    TRAJET("Trajet", Long.MAX_VALUE),
}

data class Point(val t: Long, val v: Float)

data class Resume(val min: Float, val moy: Float, val max: Float)

private const val GARDE_MS = 300_000L
private const val SEAUX_MAX = 600
/** Au-delà, une lecture manquée n'est plus remplacée par la précédente. */
private const val PERIME_MS = 5_000L
private const val MAINTIEN_MS = 3_000L
private const val DENSITE_GAZOLE = 0.835f
private const val VITESSE_ROULAGE = 5f
private const val DISTANCE_MINIMALE_KM = 0.2
private const val CONSO_MAX = 99.9f

private class Seau(val t: Long, var min: Float, var max: Float, var somme: Double, var n: Int)

/** 5 minutes en détail, et le trajet entier en paquets dont la durée double quand il y en a trop. */
private class Serie {
    val recents = ArrayDeque<Point>()
    var seaux = ArrayList<Seau>()
    private var largeur = 1000L

    fun ajouter(t: Long, v: Float) {
        recents.addLast(Point(t, v))
        while (recents.first().t < t - GARDE_MS) recents.removeFirst()
        val dernier = seaux.lastOrNull()
        if (dernier != null && t - dernier.t < largeur) {
            dernier.min = minOf(dernier.min, v)
            dernier.max = maxOf(dernier.max, v)
            dernier.somme += v
            dernier.n++
            return
        }
        seaux.add(Seau(t, v, v, v.toDouble(), 1))
        if (seaux.size > SEAUX_MAX) {
            largeur *= 2
            seaux = ArrayList(
                seaux.chunked(2).map { p ->
                    Seau(p[0].t, p.minOf { it.min }, p.maxOf { it.max }, p.sumOf { it.somme }, p.sumOf { it.n })
                },
            )
        }
    }
}

/**
 * Mesures du trajet dans le temps, et conso estimée d'après le débit injecté
 * commandé : mg/coup × tr/min × 2,5 injections par tour (5 cylindres, 4 temps).
 */
object Historique {
    /** Correction de la distance du calculateur, en pour cent. */
    @Volatile var correction = 0f
    @Volatile var version = 0
        private set

    private val series = HashMap<String, Serie>()
    private val dernieres = LinkedHashMap<String, Pair<Long, Mesure>>()
    private var debut = -1L
    private var avant = -1L
    private var dernierT = 0L
    private var debit: Point? = null
    private var vitesse: Point? = null
    private var litres = 0.0
    private var km = 0.0

    @Synchronized fun vider() {
        series.clear()
        dernieres.clear()
        debut = -1
        avant = -1
        dernierT = 0
        debit = null
        vitesse = null
        litres = 0.0
        km = 0.0
        version++
    }

    fun litresParHeure(mgParCoup: Float, trMin: Float) = mgParCoup.coerceAtLeast(0f) * trMin * 150f / 1e6f / DENSITE_GAZOLE

    @Synchronized fun recevoir(t: Long, mesures: Map<String, Mesure>) {
        if (debut < 0) debut = t
        dernierT = t
        mesures.values.forEach { m ->
            val v = m.valeur.toFloatOrNull()
            dernieres[m.id] = t to m
            if (v != null) serie(m.id).ajouter(t, v)
        }
        val injection = mesures["debit_injecte"]?.valeur?.toFloatOrNull()
        val regime = mesures["regime"]?.valeur?.toFloatOrNull()
        if (injection != null && regime != null) debit = Point(t, litresParHeure(injection, regime))
        mesures["vitesse"]?.valeur?.toFloatOrNull()?.let { vitesse = Point(t, it) }
        val d = debit?.takeIf { t - it.t <= MAINTIEN_MS }?.v
        val v = vitesse?.takeIf { t - it.t <= MAINTIEN_MS }?.v
        // Sans les deux, on n'ajoute rien : le carburant et la distance restent comparables.
        if (avant >= 0 && t - avant in 1..PERIME_MS && d != null && v != null) {
            val heures = (t - avant) / 3_600_000.0
            litres += d * heures
            km += v * heures
        }
        avant = t
        if (d != null) {
            calculee(t, "conso_h", "L/h", d, 1)
            if (v != null && v >= VITESSE_ROULAGE) calculee(t, "conso_100", "L/100", (d / v * 100).coerceAtMost(CONSO_MAX), 1)
            calculee(t, "carburant_l", "L", litres.toFloat(), 2)
            calculee(t, "distance", "km", km.toFloat(), 1)
            if (km >= DISTANCE_MINIMALE_KM) {
                calculee(t, "conso_trajet", "L/100", (litres / km * 100).toFloat().coerceAtMost(CONSO_MAX), 1)
            }
        }
        calculee(t, "duree", "min", (t - debut) / 60_000f, 0)
        version++
    }

    private fun serie(id: String) = series.getOrPut(id) { Serie() }

    private fun calculee(t: Long, id: String, unite: String, v: Float, decimales: Int) {
        serie(id).ajouter(t, v)
        dernieres[id] = t to Mesure(id, id, "%.${decimales}f".format(Locale.ROOT, v), unite, "")
    }

    private fun facteur(id: String) = when (id) {
        "distance" -> 1 + correction / 100
        "conso_100", "conso_trajet" -> 1 / (1 + correction / 100)
        else -> 1f
    }

    /** La conso instantanée se lit en L/h à l'arrêt, en L/100 en roulant. */
    @Synchronized fun source(id: String): String {
        if (id != "conso_inst") return id
        val v = vitesse
        return if (v != null && v.v >= VITESSE_ROULAGE) "conso_100" else "conso_h"
    }

    /** Dernière valeur ; `maintenant` à `null` pour la garder quel que soit son âge. */
    @Synchronized fun derniere(id: String, maintenant: Long?): Mesure? {
        val cle = source(id)
        val (t, m) = dernieres[cle] ?: return null
        if (maintenant != null && maintenant - t > PERIME_MS) return null
        val f = facteur(cle)
        if (f == 1f) return m
        val decimales = m.valeur.substringAfter('.', "").length
        return m.copy(valeur = "%.${decimales}f".format(Locale.ROOT, m.valeur.toFloat() * f))
    }

    @Synchronized fun connue(id: String) = id in dernieres

    @Synchronized fun points(id: String, fenetre: Fenetre): List<Point> {
        val cle = source(id)
        val s = series[cle] ?: return emptyList()
        val f = facteur(cle)
        return if (fenetre == Fenetre.TRAJET) {
            s.seaux.map { Point(it.t, (it.somme / it.n).toFloat() * f) }
        } else {
            s.recents.filter { it.t >= dernierT - fenetre.ms }.map { Point(it.t, it.v * f) }
        }
    }

    @Synchronized fun resume(id: String, fenetre: Fenetre): Resume? {
        val cle = source(id)
        val f = facteur(cle)
        if (fenetre == Fenetre.TRAJET) {
            val seaux = series[cle]?.seaux?.takeIf { it.isNotEmpty() } ?: return null
            val moy = seaux.sumOf { it.somme } / seaux.sumOf { it.n }
            return Resume(seaux.minOf { it.min } * f, moy.toFloat() * f, seaux.maxOf { it.max } * f)
        }
        val p = points(id, fenetre).takeIf { it.isNotEmpty() } ?: return null
        return Resume(p.minOf { it.v }, p.map { it.v }.average().toFloat(), p.maxOf { it.v })
    }
}
