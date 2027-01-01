// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectTest {
    @Test fun recoitCeQueLeCoeurTraduit() {
        Direct.oublier(Coeur.COMPATIBILITE)
        Direct.recevoir("options\ncompte_tours\t1\nboite_auto\t0\n", 0)
        assertEquals(true, Direct.options?.get("compte_tours"))
        assertEquals(false, Direct.options?.get("boite_auto"))
        Direct.recevoir("air\t800\t13.0\t560.5", 1_000)
        assertEquals(Air(800, 13f, 560.5f), Direct.air)
        // Moteur arrêté : rien sur la courbe ; au-delà d'une minute, le point sort.
        Direct.recevoir("air\t0\t0.0\t0.0", 2_000)
        assertEquals(1, Direct.courbe().size)
        Direct.recevoir("air\t900\t14.0\t570.0", 70_000)
        assertEquals(1, Direct.courbe().size)
        Direct.recevoir("compte_tours\trefuse\t7F 30 10", 0)
        assertEquals(TestTacho("refuse", "7F 30 10"), Direct.tacho)
        Direct.oublier(Coeur.COMPTE_TOURS)
        assertNull(Direct.tacho)
        Direct.oublier(Coeur.AIR)
        assertNull(Direct.air)
    }
}
