// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NoteTest {
    @Test
    fun ecriteEtRelue() {
        val n = Note("01/01 14:40:00", Qui.CALCULATEUR, Etat.ECHEC, "Refus", "TX 02\nRX 03", "f.jsonl")
        assertFalse(n.ligne().contains('\n'))
        assertEquals(n, Note.lire(n.ligne()))
    }

    @Test
    fun ancienneLigne() {
        assertEquals(Note("31/12 18:03:00", Qui.APP, Etat.INFO, "Lancement"), Note.lire("31/12 18:03:00  Lancement"))
    }

    @Test
    fun avantRemonteAuDernierGeste() {
        fun n(q: Qui, t: String) = Note("01/01 10:00:00", q, Etat.INFO, t)
        val notes = listOf(n(Qui.APP, "a"), n(Qui.VOUS, "b"), n(Qui.APP, "c"), n(Qui.APP, "d"))
        assertEquals(listOf("b", "c", "d"), Note.avant(notes, 3).map { it.texte })
    }

    @Test
    fun cleMasquee() {
        val t = Note.trames("04 27 02 12 34 73", "02 67 02 6B")
        assertFalse(t, t.contains("12 34"))
    }
}
