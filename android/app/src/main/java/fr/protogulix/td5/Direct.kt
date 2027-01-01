// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.os.SystemClock

private const val MINUTE_MS = 60_000L

/** Masses d'air par coup, en mg. */
data class Air(val regime: Int, val mesure: Float, val attendu: Float)

data class PointAir(val t: Long, val mesure: Float, val attendu: Float)

/** Issue du test du compte-tours : `envoye`, `refuse`, `moteur`, `impossible` ou `incertain`. */
data class TestTacho(val verdict: String, val motif: String)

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
    @Volatile var version = 0
        private set

    private val points = ArrayDeque<PointAir>()

    @Synchronized fun courbe(): List<PointAir> = points.toList()

    @Synchronized
    fun recevoir(texte: String, maintenant: Long = SystemClock.elapsedRealtime()) {
        val lignes = texte.lineSequence().filter { it.isNotEmpty() }.toList()
        val tete = lignes.firstOrNull()?.split('\t') ?: return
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
            }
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
    fun repondre(oui: Boolean?) {
        aBouge = oui
        if (oui == null) tacho = null
        version++
    }
}
