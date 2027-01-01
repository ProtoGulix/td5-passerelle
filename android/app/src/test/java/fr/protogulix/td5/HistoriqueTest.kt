// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class HistoriqueTest {
    private fun mesures(vararg valeurs: Pair<String, String>) =
        valeurs.associate { (id, v) -> id to Mesure(id, id, v, "", "") }

    private fun roule(t: Long, vitesse: String = "90", injection: String = "22.27") =
        Historique.recevoir(t, mesures("vitesse" to vitesse, "regime" to "2000", "debit_injecte" to injection))

    private fun valeur(id: String) = Historique.derniere(id, null)?.valeur?.toFloat()

    @Before fun vider() {
        Historique.vider()
        Historique.correction = 0f
    }

    @Test fun debitHoraire() {
        // 10 mg/coup à 760 tr/min au ralenti : 1,14 kg/h.
        assertEquals(1.365f, Historique.litresParHeure(10f, 760f), 0.001f)
    }

    @Test fun consoSurUnTrajet() {
        // Une heure à 90 km/h et 22,27 mg/coup à 2000 tr/min : 8,0 L, 8,9 L/100.
        for (i in 0..3600) roule(i * 1000L)
        assertEquals(90f, valeur("distance")!!, 0.1f)
        assertEquals(8.0f, valeur("carburant_l")!!, 0.01f)
        assertEquals(8.9f, valeur("conso_trajet")!!, 0.05f)
        assertEquals(8.9f, valeur("conso_inst")!!, 0.05f)
    }

    @Test fun correctionDeDistance() {
        for (i in 0..3600) roule(i * 1000L)
        Historique.correction = 10f
        assertEquals(99f, valeur("distance")!!, 0.1f)
        assertEquals(8.1f, valeur("conso_trajet")!!, 0.05f)
    }

    @Test fun aLArretEnLitresParHeure() {
        roule(0, vitesse = "0")
        roule(1000, vitesse = "0")
        assertEquals("L/h", Historique.derniere("conso_inst", null)!!.unite)
        assertNull(valeur("conso_trajet"))
    }

    @Test fun lectureManqueeEtCoupure() {
        roule(0)
        Historique.recevoir(1000, mesures("vitesse" to "90", "regime" to "2000"))
        assertEquals(0.025f, valeur("distance")!!, 0.051f)
        // Une coupure d'une minute ne compte pas.
        roule(61_000)
        assertEquals(0.025f, valeur("distance")!!, 0.051f)
        assertNull(Historique.derniere("vitesse", 70_000))
    }

    @Test fun longTrajetBorne() {
        for (i in 0..20_000) roule(i * 600L)
        assert(Historique.points("vitesse", Fenetre.TRAJET).size <= 600)
        assert(Historique.points("vitesse", Fenetre.UNE).size <= 101)
        assertEquals(90f, Historique.resume("vitesse", Fenetre.TRAJET)!!.moy, 0.01f)
    }
}
