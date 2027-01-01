// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheseTest {
    private fun n(q: Qui, t: String, e: Etat = Etat.INFO, f: String = "") = Note("01/01 13:00:00", q, e, t, fichier = f)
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
    fun apresUnPlantageOnRevientALaSessionPrecedente() {
        val notes = listOf(lancement, n(Qui.VOUS, "Lire la carto"), lancement, n(Qui.VOUS, "Envoyer un rapport"))
        assertEquals("Lire la carto", Synthese.session(notes)[1].texte)
    }

    @Test
    fun leFichierEstCeluiDeLEffacementPasDeLaRelecture() {
        val session = listOf(
            n(Qui.APP, "Échanges enregistrés", f = "a_android_effacement.jsonl"),
            n(Qui.APP, "Échanges enregistrés", f = "b_android_defauts.jsonl"),
        )
        assertEquals("a_android_effacement.jsonl", Synthese.fichier(session))
    }

    @Test
    fun lesDefautsNeSontPasRepetes() {
        val a = Synthese.actions(listOf(lancement, n(Qui.APP, "22-1  mémorisé  Signal"), n(Qui.VOUS, "Lire les erreurs")))
        assertEquals(1, a.size)
    }

    @Test
    fun plantageDUneAncienneVersionOmis() {
        val notes = listOf(lancement, n(Qui.APP, "Arrêt brutal", Etat.ECHEC))
        val texte = "01/01 12:06:31, application 0.7.0, fil « main »\nX"
        assertTrue(Synthese.plantage(texte, "0.8.0", notes, notes).isEmpty())
        assertEquals(2, Synthese.plantage(texte, "0.7.0", notes, notes).size)
    }

    @Test
    fun codesTraduits() {
        assertTrue(Synthese.traduire("réponse négative au service 21, code 11").endsWith("service non pris en charge)"))
    }

    @Test
    fun lecturesMemoireRegroupees() {
        val l = "{\"etiquette\":\"Lecture mémoire\"}"
        assertEquals(listOf("(… 2 lectures mémoire, sans données …)", "fin"), Synthese.condenser(listOf(l, l, "fin")))
    }

    @Test
    fun unEchecSuiviDUnEssaiReussiNEstPasLeConstat() {
        val s = listOf(n(Qui.APP, "Aucun câble", Etat.ECHEC), n(Qui.VOUS, "Lire"), n(Qui.APP, "Essai réussi", Etat.FAIT))
        assertEquals(null, Synthese.constat(s))
        assertEquals(listOf("Lire"), Synthese.etapes(s))
    }

    private val trajetApresEffacement = listOf(
        lancement, n(Qui.VOUS, "Activer le mode simulé"), n(Qui.VOUS, "Lire les erreurs"),
        n(Qui.VOUS, "Effacer les erreurs"), n(Qui.APP, "Échanges enregistrés", f = "a_android_effacement.jsonl"),
        n(Qui.VOUS, "Démarrer l'enregistrement"), n(Qui.APP, "Échanges enregistrés", f = "b_android_trajet.jsonl"),
        n(Qui.VOUS, "Écran mode route"), n(Qui.VOUS, "Arrêter l'enregistrement"),
        n(Qui.VOUS, "Partager 1 trace(s)"), n(Qui.VOUS, "Supprimer 1 trace(s)"),
    )

    @Test
    fun seuleLaDerniereOperationCompte() {
        assertEquals("b_android_trajet.jsonl", Synthese.fichier(trajetApresEffacement))
        assertEquals(
            listOf("Activer le mode simulé", "Démarrer l'enregistrement", "Écran mode route", "Arrêter l'enregistrement"),
            Synthese.etapes(trajetApresEffacement),
        )
    }

    @Test
    fun uneRelectureApresEffacementEnFaitPartie() {
        val s = trajetApresEffacement.take(5) +
            listOf(n(Qui.VOUS, "Lire les erreurs"), n(Qui.APP, "Échanges enregistrés", f = "c_android_defauts.jsonl"))
        assertEquals("a_android_effacement.jsonl", Synthese.fichier(s))
        assertEquals(
            listOf("Activer le mode simulé", "Lire les erreurs", "Effacer les erreurs", "Lire les erreurs"),
            Synthese.etapes(s),
        )
    }
}
