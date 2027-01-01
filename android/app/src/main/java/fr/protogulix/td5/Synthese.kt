// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/** Traductions et relevés tirés du journal, repris par le rapport ([Gabarit]). */
object Synthese {
    private const val BILAN = "Bilan du trajet"
    /** Début des notes de changement d'écran. */
    const val ECRAN = "Écran "
    private val REFUS = Regex("service ([0-9A-Fa-f]{2}), code ([0-9A-Fa-f]{2})")

    private val SERVICES = mapOf(
        "10" to "ouverture de session", "14" to "effacement des erreurs", "20" to "fin de session",
        "21" to "lecture d'une donnée", "23" to "lecture mémoire", "27" to "accès sécurisé",
    )

    /** Codes de refus KWP2000 (ISO 14230-3). */
    private val CODES = mapOf(
        "10" to "refus général", "11" to "service non pris en charge", "12" to "sous-fonction non prise en charge",
        "21" to "calculateur occupé", "22" to "conditions non réunies", "31" to "valeur hors limites",
        "33" to "accès sécurisé requis", "35" to "clé refusée", "36" to "trop d'essais de clé",
        "37" to "attente imposée", "78" to "réponse différée",
    )

    fun traduire(texte: String) = REFUS.replace(texte) {
        val (service, code) = it.destructured
        val quoi = listOfNotNull(SERVICES[service], CODES[code.uppercase()]).joinToString(" : ")
        if (quoi.isEmpty()) it.value else "${it.value} ($quoi)"
    }

    /** Une action demandée, pas un simple changement d'écran. */
    private fun geste(n: Note) = n.qui == Qui.VOUS && !n.texte.startsWith(ECRAN)

    private val ORGANE = Regex("Test d'organe ([0-9A-F]{2}) : (\\w+) *(.*?) *\\((\\d+) ms\\)")
    private val INJECTEUR = Regex("Impulsion sur l'injecteur (\\d) : (\\w+) *(.*)")
    private val REPONSE = Regex(".* : (a réagi|n'a pas réagi|constaté|rien constaté)")
    private val ISSUES = mapOf(
        "fini" to "commande acceptée",
        "limite" to "arrêt automatique",
        "moteur" to "moteur tournant",
        "refuse" to "refusé",
        "impossible" to "rien envoyé",
        "incertain" to "pas de réponse claire",
    )

    /** Tous les essais d'organes et d'injecteurs encore au journal, avec la réponse donnée. */
    fun essais(notes: List<Note>): List<String> {
        val essais = mutableListOf<String>()
        var simule = false
        var attendReponse = false
        notes.forEach { n ->
            if (geste(n) && !REPONSE.matches(n.texte)) simule = false
            if (n.texte.startsWith("Calculateur simulé")) simule = true
            val organe = ORGANE.matchEntire(n.texte)
            val injecteur = INJECTEUR.matchEntire(n.texte)
            val essai = when {
                organe != null -> {
                    val (id, verdict, motif, ms) = organe.destructured
                    val nom = ORGANES.firstOrNull { "%02X".format(it.id) == id }?.nom ?: id
                    val duree = if (ms == "0") "" else " après $ms ms"
                    "$nom : ${ISSUES[verdict] ?: verdict}$duree" to motif
                }
                injecteur != null -> {
                    val (numero, verdict, motif) = injecteur.destructured
                    "Injecteur $numero : ${ISSUES[verdict] ?: verdict}" to motif
                }
                else -> null
            }
            if (essai != null) {
                val motif = if (essai.second.isEmpty()) "" else " (${essai.second})"
                essais.add("${n.date.substringBeforeLast(':')}  ${essai.first}$motif${if (simule) " [simulé]" else ""}")
                attendReponse = true
            } else if (attendReponse && n.qui == Qui.VOUS && REPONSE.matches(n.texte)) {
                val oui = n.texte.endsWith(": a réagi") || n.texte.endsWith(": constaté")
                essais[essais.lastIndex] = essais.last() + " · réponse : ${if (oui) "oui, a réagi" else "non, rien"}"
                attendReponse = false
            }
        }
        return essais
    }

    fun duree(secondes: Long) =
        if (secondes < 60) "$secondes s" else "${secondes / 60} min ${"%02d".format(secondes % 60)} s"

    fun bilanTrajet(secondes: Long, cycles: Int, manquees: Int, sessions: Int) =
        "$BILAN : ${duree(secondes)}, cycles de mesures lus : $cycles, lectures manquées : $manquees, " +
            if (sessions == 0) "aucune session ouverte" else "coupures : ${sessions - 1}"

    /** Le dernier plantage, s'il est de cette version : l'erreur et nos seules lignes de code. */
    fun plantage(texte: String, version: String): List<String> {
        val lignes = texte.lines()
        val tete = lignes.firstOrNull().orEmpty()
        if (!tete.contains("application $version,")) return emptyList()
        val cause = lignes.lastOrNull { it.startsWith("Caused by: ") }?.removePrefix("Caused by: ")
            ?: lignes.getOrNull(1).orEmpty()
        return listOf(tete, cause.take(200)) +
            lignes.filter { "at fr.protogulix.td5." in it }.take(8).map { "  " + it.trim().removePrefix("at ") }
    }
}
