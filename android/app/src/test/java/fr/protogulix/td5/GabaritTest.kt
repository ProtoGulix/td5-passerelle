// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class GabaritTest {
    private val contexte = Gabarit.Contexte("1.0", "marque modèle", "SIMULÉ", "2027-01-01 12:00")
    private val date = LocalDateTime.of(2027, 1, 1, 12, 0, 0)

    /**
     * Le format figé, au caractère près. S'il faut modifier ce texte, le format
     * change : augmenter Gabarit.FORMAT et mettre à jour docs/rapport.md.
     */
    @Test
    fun formatFige() {
        val rapport = Gabarit.ecrire("Essai", contexte, emptyList(), emptyList(), emptyList(), "", emptyList())
        assertEquals(
            """
            # Rapport Td5 : Essai

            Format 1 (docs/rapport.md dans github.com/ProtoGulix/td5-passerelle). Application Android
            qui dialogue avec le calculateur moteur d'un Land Rover Td5 par un câble USB.

            > Essai

            ## 1. Contexte
            Application : 1.0
            Téléphone : marque modèle
            Mode : SIMULÉ
            Date : 2027-01-01 12:00
            Calculateur : -
            Référence : -
            Année : -
            Modèle : -
            Carto : -
            USB : -
            Table des clés : -

            ## 2. Actions (200 dernières)
            -

            ### Essais d'organes et d'injecteurs
            -

            ### Dernier plantage
            -

            ## 3. Valeurs du cœur (5 derniers changements par valeur)
            -

            ### Série de tests
            -

            ## 4. Trames (300 dernières)
            -

            """.trimIndent(),
            rapport,
        )
    }

    @Test
    fun actionsBorneesEtRegroupees() {
        fun n(t: String) = Note("01/01 13:00:00", Qui.VOUS, Etat.INFO, t)
        val notes = (1..250).map { n("geste $it") } + n("geste 250")
        val rapport = Gabarit.ecrire("x", contexte, notes, emptyList(), emptyList(), "", emptyList())
        assertTrue("geste 50\n" !in rapport && "geste 51\n" in rapport)
        assertTrue("geste 250 (×2)" in rapport)
    }

    @Test
    fun releveBorneMasqueEtGarde() {
        val dossier = File.createTempFile("releve", "").apply { delete(); mkdirs() }
        Releve.ouvrir(dossier)
        repeat(Releve.TRAMES) { Releve.trame("tx", "02 21 1A 3D", "Lecture", "", date) }
        Releve.trame("tx", "04 27 02 AA BB 00", "Clé", "", date)
        Releve.trame("rx", "02 67 02 6B", "Clé acceptée", "", date)
        (1..8).forEach { Releve.valeur("regime (tr/min)", "$it", date) }
        Releve.valeur("regime (tr/min)", "8", date)
        Releve.message("options\nclim\t1")
        Releve.ouvrir(dossier)
        assertEquals(Releve.TRAMES, Releve.trames().size)
        assertTrue(Releve.trames().none { "AA BB" in it })
        assertTrue(Releve.trames().any { "04 27 02 xx xx xx" in it })
        assertTrue(Releve.valeurs().first().startsWith("options.clim : "))
        assertEquals(
            "regime (tr/min) : " + (4..8).joinToString(" | ") { "01/01 12:00:00 = $it" },
            Releve.valeurs().last(),
        )
    }
}
