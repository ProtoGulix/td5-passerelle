// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SerieTest {
    private fun etape(vararg lectures: String, reussie: Boolean = true) {
        SerieTests.demarrer()
        lectures.forEach { SerieTests.recevoir(it) }
        SerieTests.terminer(reussie)
    }

    @Test
    fun coupureRepriseEtRapport() {
        val f = File.createTempFile("serie", ".txt").apply { delete() }
        SerieTests.ouvrir(f)
        etape("1E\t00", "10\t01")
        etape("1E\t00", "10\t02")
        etape("1E\t04", reussie = false)
        // Étape coupée : gardée, et toujours à faire, même après relance de l'application.
        SerieTests.ouvrir(File.createTempFile("autre", ".txt"))
        SerieTests.ouvrir(f)
        assertEquals(2, SerieTests.courante)
        assertEquals(1, SerieTests.nombre(2))
        assertTrue(SerieTests.rapport().contains("INCOMPLÈTE"))
        etape("1E\t04", "10\t03")
        SerieTests.passer()
        assertEquals(4, SerieTests.courante)
        assertEquals(listOf("1E", "10"), SerieTests.changes(2, 0))
        val r = SerieTests.rapport()
        assertTrue(r, r.contains("21 10 : 03 (bouge aussi au repos)"))
        assertTrue(r, r.contains("4. Embrayage (passée)"))
        SerieTests.recommencer()
        assertEquals(0, SerieTests.courante)
    }
}
