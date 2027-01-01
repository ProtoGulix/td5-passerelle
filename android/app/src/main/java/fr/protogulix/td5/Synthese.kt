// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/**
 * Le tri du rapport de problème : la session concernée, ce que l'utilisateur y a
 * fait, ce qui a échoué et le seul fichier d'échanges utile.
 */
object Synthese {
    private const val LIGNES = 30
    private const val ETAPES = 10
    private const val ENVOI = "Envoyer un rapport"
    private val DEFAUT = Regex("^\\d\\d-\\d\\s.*")
    private val REFUS = Regex("service ([0-9A-Fa-f]{2}), code ([0-9A-Fa-f]{2})")

    private val SERVICES = mapOf(
        "10" to "ouverture de session", "14" to "effacement des défauts", "20" to "fin de session",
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

    private fun lancement(n: Note) = n.qui == Qui.APP && n.texte.startsWith("Lancement ")

    /** Le journal découpé à chaque lancement de l'application. */
    fun sessions(notes: List<Note>): List<List<Note>> {
        val sorties = mutableListOf<MutableList<Note>>()
        notes.forEach {
            if (sorties.isEmpty() || lancement(it)) sorties.add(mutableListOf())
            sorties.last().add(it)
        }
        return sorties
    }

    /**
     * La session du problème : celle en cours, ou la précédente si rien n'a été
     * demandé depuis le dernier lancement (retour après un plantage).
     */
    fun session(notes: List<Note>): List<Note> {
        val toutes = sessions(notes)
        val courante = toutes.lastOrNull() ?: return emptyList()
        val vide = courante.none { (it.qui == Qui.VOUS && it.texte != ENVOI) || it.etat == Etat.ECHEC }
        return if (vide && toutes.size > 1) toutes[toutes.size - 2] else courante
    }

    private fun bruit(n: Note) = lancement(n) || n.texte == ENVOI || n.texte == "Échanges enregistrés" ||
        n.texte.startsWith("Calculateur simulé") || n.texte.contains(", Android ") || DEFAUT.matches(n.texte)

    /** Les dernières lignes utiles, répétitions regroupées. */
    fun actions(session: List<Note>): List<String> {
        val groupes = mutableListOf<Pair<Note, Int>>()
        session.filterNot(::bruit).forEach { n ->
            val dernier = groupes.lastOrNull()
            if (dernier != null && dernier.first.qui == n.qui && dernier.first.texte == n.texte) {
                groupes[groupes.size - 1] = dernier.first to dernier.second + 1
            } else {
                groupes.add(n to 1)
            }
        }
        return groupes.takeLast(LIGNES).flatMap { (n, fois) ->
            val heure = n.date.substringAfter(' ')
            val suite = if (fois > 1) " (×$fois)" else ""
            val tete = "$heure  ${n.qui.libelle.padEnd(11)} ${n.etat.signe} ${traduire(n.texte)}$suite"
            // Le détail ne sert que pour comprendre un échec.
            val detail = if (n.etat == Etat.ECHEC) n.detail.lines().filter { it.isNotEmpty() } else emptyList()
            listOf(tete) + detail.take(8).map { "      $it" }
        }
    }

    /** Rang du dernier échec qu'aucun essai réussi n'a suivi, ou -1. */
    private fun echec(session: List<Note>): Int {
        val rang = session.indexOfLast { it.etat == Etat.ECHEC }
        val repris = rang >= 0 && session.drop(rang + 1).any { it.texte == "Essai réussi" }
        return if (repris) -1 else rang
    }

    /** Les gestes qui mènent à cet échec, ou à la fin s'il n'y en a pas. */
    fun etapes(session: List<Note>): List<String> {
        val echec = echec(session)
        val jusque = if (echec < 0) session else session.subList(0, echec)
        return jusque.filter { it.qui == Qui.VOUS && it.texte != ENVOI }.takeLast(ETAPES).map { it.texte }
    }

    fun constat(session: List<Note>) = session.getOrNull(echec(session))?.let { traduire(it.texte) }

    /**
     * Le fichier d'échanges de l'opération concernée : celui de l'échec, sinon celui
     * de l'effacement, sinon le dernier.
     */
    fun fichier(session: List<Note>): String? {
        val avec = session.filter { it.fichier.isNotEmpty() }
        return (
            avec.lastOrNull { it === session.getOrNull(echec(session)) }
                ?: avec.lastOrNull { echec(session) >= 0 && it.etat == Etat.ECHEC }
                ?: avec.lastOrNull { "_effacement" in it.fichier }
                ?: avec.lastOrNull()
            )?.fichier
    }

    /**
     * Le plantage à joindre : de cette version, et survenu pendant la session
     * concernée ou après. L'erreur et nos seules lignes de code.
     */
    fun plantage(texte: String, version: String, notes: List<Note>, session: List<Note>): List<String> {
        val lignes = texte.lines()
        val tete = lignes.firstOrNull().orEmpty()
        if (!tete.contains("application $version,")) return emptyList()
        val debut = notes.indexOfFirst { it === session.firstOrNull() }
        if (debut < 0 || notes.drop(debut).none { it.texte.startsWith("Arrêt brutal") }) return emptyList()
        val cause = lignes.lastOrNull { it.startsWith("Caused by: ") }?.removePrefix("Caused by: ")
            ?: lignes.getOrNull(1).orEmpty()
        return listOf(tete, cause.take(200)) +
            lignes.filter { "at fr.protogulix.td5." in it }.take(8).map { "  " + it.trim().removePrefix("at ") }
    }

    /** Une trace sans ses milliers de lectures mémoire, dont les données ne sont pas gardées. */
    fun condenser(lignes: List<String>): List<String> {
        val sortie = mutableListOf<String>()
        var lectures = 0
        fun vider() {
            if (lectures > 0) sortie.add("(… $lectures lectures mémoire, sans données …)")
            lectures = 0
        }
        lignes.forEach {
            when {
                "\"etiquette\":\"Lecture mémoire\"" in it -> lectures++
                "\"etiquette\":\"réponse de lecture mémoire" in it -> Unit
                else -> {
                    vider()
                    sortie.add(it)
                }
            }
        }
        vider()
        return sortie
    }
}
