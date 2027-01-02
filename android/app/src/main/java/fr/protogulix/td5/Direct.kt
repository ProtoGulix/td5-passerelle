// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.os.SystemClock

private const val MINUTE_MS = 60_000L

/** Masses d'air par coup, en mg. */
data class Air(val regime: Int, val mesure: Float, val attendu: Float)

data class PointAir(val t: Long, val mesure: Float, val attendu: Float)

/** Issue du test du compte-tours : `envoye`, `refuse`, `moteur`, `impossible` ou `incertain`. */
data class TestTacho(val verdict: String, val motif: String)

/** Issue d'un test d'organe (`A1`) ou d'injecteur (`I3`) ; `ms` : durée commandée. */
data class TestOrgane(val id: String, val verdict: String, val motif: String, val ms: Int)

/** Temps de charge par injecteur (sans unité établie) et secondes sous tension. */
data class Charge(val temps: List<Int>, val secondes: Long)

/** Ce que le cœur a lu en clair ; il traduit, les écrans affichent. */
object Direct {
    @Volatile var options: Map<String, Boolean>? = null
        private set
    @Volatile var contacteurs: Map<String, Boolean>? = null
        private set
    /** Par place : correction de début, de fin et au ralenti, en nombres bruts. */
    @Volatile var injecteurs: List<List<Int>>? = null
        private set
    @Volatile var air: Air? = null
        private set
    @Volatile var tacho: TestTacho? = null
        private set
    /** Réponse de la personne à « L'aiguille a bougé ? ». */
    @Volatile var aBouge: Boolean? = null
    @Volatile var organes: Map<String, Boolean>? = null
        private set
    /** Tension par voie du calculateur, en volts. */
    @Volatile var capteurs: Map<Int, Float>? = null
        private set
    /** En mémoire seulement : ni relevé, ni fichier, ni rapport. */
    @Volatile var vin: String? = null
        private set
    @Volatile var antidemarrage: Int? = null
        private set
    @Volatile var charge: Charge? = null
        private set
    @Volatile var test: TestOrgane? = null
        private set
    /** Ce que la personne a constaté après un test. */
    @Volatile var constate: Boolean? = null
        private set
    @Volatile var version = 0
        private set

    private val points = ArrayDeque<PointAir>()

    @Synchronized fun courbe(): List<PointAir> = points.toList()

    @Synchronized
    fun recevoir(texte: String, maintenant: Long = SystemClock.elapsedRealtime()) {
        val lignes = texte.lineSequence().filter { it.isNotEmpty() }.toList()
        val tete = lignes.firstOrNull()?.split('\t') ?: return
        // Avant le relevé du rapport : le VIN n'y entre pas.
        if (tete[0] == "vin") {
            vin = tete.getOrNull(1)
            version++
            return
        }
        Releve.message(texte)
        when (tete[0]) {
            "options" -> options = drapeaux(lignes)
            "injecteurs" -> injecteurs = lignes.drop(1).map { l -> l.split('\t').drop(1).mapNotNull { it.toIntOrNull() } }
            "contacteurs" -> contacteurs = drapeaux(lignes)
            "air" -> {
                val a = Air(
                    tete.getOrNull(1)?.toIntOrNull() ?: return,
                    tete.getOrNull(2)?.toFloatOrNull() ?: return,
                    tete.getOrNull(3)?.toFloatOrNull() ?: return,
                )
                air = a
                if (a.regime > 0) points.addLast(PointAir(maintenant, a.mesure, a.attendu))
                while (points.isNotEmpty() && maintenant - points.first().t > MINUTE_MS) points.removeFirst()
            }
            "compte_tours" -> tacho = TestTacho(tete.getOrElse(1) { "" }, tete.getOrElse(2) { "" })
            "organes" -> organes = drapeaux(lignes)
            "capteurs" -> capteurs = lignes.drop(1).mapNotNull { l ->
                val c = l.split('\t')
                val voie = c[0].toIntOrNull() ?: return@mapNotNull null
                voie to (c.getOrNull(1)?.toFloatOrNull() ?: return@mapNotNull null)
            }.toMap()
            "antidemarrage" -> antidemarrage = tete.getOrNull(1)?.toIntOrNull() ?: return
            "charge" -> {
                val champs = lignes.drop(1).associate { val c = it.split('\t'); c[0] to c.getOrNull(1)?.toLongOrNull() }
                charge = Charge(
                    (1..5).map { champs["$it"]?.toInt() ?: return },
                    champs["compteur"] ?: return,
                )
            }
            "test" -> test = TestOrgane(
                tete.getOrElse(1) { "" },
                tete.getOrElse(2) { "" },
                tete.getOrElse(3) { "" },
                tete.getOrNull(4)?.toIntOrNull() ?: 0,
            ).also {
                // Refus moteur tournant : la liste se bloque aussi.
                if (it.verdict == "moteur") organes = organes?.plus("moteur" to true)
            }
            else -> return
        }
        version++
    }

    private fun drapeaux(lignes: List<String>) = lignes.drop(1).associate {
        val c = it.split('\t')
        c[0] to (c.getOrNull(1) == "1")
    }

    /** Avant une nouvelle lecture : rien d'ancien ne doit passer pour actuel. */
    @Synchronized
    fun oublier(mode: Int) {
        when (mode) {
            Coeur.COMPATIBILITE -> {
                options = null
                contacteurs = null
                injecteurs = null
                air = null
                points.clear()
                tacho = null
                aBouge = null
                organes = null
                capteurs = null
                charge = null
                antidemarrage = null
                vin = null
                oublierTest()
            }
            Coeur.ORGANES -> organes = null
            Coeur.CAPTEURS -> capteurs = null
            Coeur.CHARGE -> charge = null
            Coeur.ANTIDEMARRAGE -> antidemarrage = null
            in Coeur.MAINTIEN until Coeur.INJECTEUR + 256 -> oublierTest()
            Coeur.OPTIONS -> {
                options = null
                injecteurs = null
            }
            Coeur.CONTACTEURS -> contacteurs = null
            Coeur.AIR -> {
                air = null
                points.clear()
            }
            Coeur.COMPTE_TOURS -> {
                tacho = null
                aBouge = null
            }
        }
        version++
    }

    @Synchronized
    fun oublierVin() {
        vin = null
        version++
    }

    @Synchronized
    fun oublierTest() {
        test = null
        constate = null
        version++
    }

    @Synchronized
    fun constater(oui: Boolean) {
        constate = oui
        version++
    }

    @Synchronized
    fun repondre(oui: Boolean?) {
        aBouge = oui
        if (oui == null) tacho = null
        version++
    }
}
