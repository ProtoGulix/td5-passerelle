// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheseTest {
    private fun n(q: Qui, t: String, e: Etat = Etat.INFO) = Note("01/01 13:00:00", q, e, t)
    private val lancement = n(Qui.APP, "Lancement 0.8.0, x")

    @Test
    fun chaqueEssaiDOrganeEstRepris() {
        val notes = listOf(
            lancement,
            n(Qui.VOUS, "Maintenir le ventilateur"),
            n(Qui.APP, "Test d'organe A4 : fini  (2989 ms)"),
            n(Qui.VOUS, "Ventilateur : constaté"),
            lancement,
            n(Qui.VOUS, "Confirmer l'impulsion sur l'injecteur 2"),
            n(Qui.APP, "Impulsion sur l'injecteur 2 : moteur 780 tr/min"),
        )
        assertEquals(
            listOf(
                "01/01 13:00  Ventilateur : commande acceptée après 2989 ms · réponse : oui, a réagi",
                "01/01 13:00  Injecteur 2 : moteur tournant (780 tr/min)",
            ),
            Synthese.essais(notes),
        )
    }

    @Test
    fun plantageDUneAncienneVersionOmis() {
        val texte = "01/01 12:06:31, application 0.7.0, fil « main »\nX"
        assertTrue(Synthese.plantage(texte, "0.8.0").isEmpty())
        assertEquals(2, Synthese.plantage(texte, "0.7.0").size)
    }

    @Test
    fun codesTraduits() {
        assertTrue(Synthese.traduire("réponse négative au service 21, code 11").endsWith("service non pris en charge)"))
    }
}
