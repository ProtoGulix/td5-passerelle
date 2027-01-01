// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Test

class MasqueTest {
    // Valeurs inventées, sans rapport avec un véhicule.
    private fun l(sens: String, hex: String, code: String = "") =
        """{"t":"x","sens":"$sens","hex":"$hex","etiquette":"e"${if (code.isEmpty()) "" else ",\"code\":\"$code\""}}"""

    private fun hex(lignes: List<String>) = Masque.trace(lignes).map { Regex("\"hex\":\"([^\"]*)\"").find(it)!!.groupValues[1] }

    @Test fun seedEtCle() = assertEquals(
        listOf("02 27 01 2A", "04 67 01 xx xx xx", "04 27 02 xx xx xx", "02 67 02 xx"),
        hex(listOf(l("tx", "02 27 01 2A"), l("rx", "04 67 01 12 34 B2"), l("tx", "04 27 02 AB CD A5"), l("rx", "02 67 02 6B"))),
    )

    @Test fun refusEtAutresTramesEntiers() {
        val lignes = listOf(l("tx", "04 27 02 AB CD A5"), l("rx", "03 7F 27 35 DE"), l("tx", "02 21 0D 30"), l("rx", "03 61 0D 00 71"))
        assertEquals(listOf("04 27 02 xx xx xx", "03 7F 27 35 DE", "02 21 0D 30", "03 61 0D 00 71"), hex(lignes))
    }

    @Test fun erreursPendantLEchange() {
        val lignes = listOf(
            l("tx", "04 27 02 AB CD A5"), l("erreur", "04 27 02 AB CC A5", "echo_incorrect"),
            l("tx", "02 27 01 2A"), l("erreur", "04 67 01 12", "reponse_incomplete"),
        )
        assertEquals(listOf("04 27 02 xx xx xx", "xx xx xx xx xx xx", "02 27 01 2A", "04 67 01 xx"), hex(lignes))
    }

    @Test fun vin() {
        assertEquals("mon SAL************** ici", Masque.texte("mon SALLDHM87XA123456 ici"))
        assertEquals("NNN500250 2001", Masque.texte("NNN500250 2001"))
    }

    @Test fun ligneCoupee() = assertEquals(listOf("(ligne incomplète retirée)"), Masque.trace(listOf("{\"sens\":\"rx\",\"hex\":\"04 67")))

    @Test fun abrege() = assertEquals(6, Masque.abreger((1..100).map { "$it" }, 2, 3).size)
}
