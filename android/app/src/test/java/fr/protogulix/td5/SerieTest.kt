// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SerieTest {
    private fun etape(vararg lectures: String, reussie: Boolean = true) {
        Serie.demarrer()
        lectures.forEach { Serie.recevoir(it) }
        Serie.terminer(reussie)
    }

    @Test
    fun coupureRepriseEtRapport() {
        val f = File.createTempFile("serie", ".txt").apply { delete() }
        Serie.ouvrir(f)
        etape("1E\t00", "10\t01")
        etape("1E\t00", "10\t02")
        etape("1E\t04", reussie = false)
        // Étape coupée : gardée, et toujours à faire, même après relance de l'application.
        Serie.ouvrir(File.createTempFile("autre", ".txt"))
        Serie.ouvrir(f)
        assertEquals(2, Serie.courante)
        assertEquals(1, Serie.nombre(2))
        assertTrue(Serie.rapport().contains("INCOMPLÈTE"))
        etape("1E\t04", "10\t03")
        Serie.passer()
        assertEquals(4, Serie.courante)
        assertEquals(listOf("1E", "10"), Serie.changes(2, 0))
        val r = Serie.rapport()
        assertTrue(r, r.contains("21 10 : 03 (bouge aussi au repos)"))
        assertTrue(r, r.contains("4. Embrayage (passée)"))
        Serie.recommencer()
        assertEquals(0, Serie.courante)
    }
}
