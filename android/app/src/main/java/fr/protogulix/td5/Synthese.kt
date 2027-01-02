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
    private const val LIRE = "Lire les erreurs"
    private const val EFFACER = "Effacer les erreurs"
    private const val BILAN = "Bilan du trajet"
    /** Début des notes de changement d'écran. */
    const val ECRAN = "Écran "
    private val OPERATIONS = setOf(
        "Connexion", "Série de tests", "Lire les options", "Lire les contacteurs", "Lire l'air",
        "Tester le compte-tours", LIRE, EFFACER, "Démarrer l'enregistrement", "Lire la carto", "Copier la mémoire",
        "Choisir un fichier de carto", "Importer la table des clés",
    )
    private val RANGEMENT = listOf("Partager", "Supprimer", "Renommer")
    private val DEFAUT = Regex("^\\d\\d-\\d\\s.*")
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
        val vide = courante.none { (geste(it) && it.texte != ENVOI) || it.etat == Etat.ECHEC }
        return if (vide && toutes.size > 1) toutes[toutes.size - 2] else courante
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

    private fun operation(n: Note) = geste(n) && (n.texte in OPERATIONS || n.texte.startsWith("Exporter"))

    private fun rangement(n: Note) = geste(n) &&
        (n.texte == ENVOI || RANGEMENT.any { n.texte.startsWith(it) })

    /**
     * Rang où commence la dernière opération. Une relecture des défauts juste après
     * un effacement en fait partie.
     */
    private fun debut(session: List<Note>): Int {
        val rangs = session.indices.filter { operation(session[it]) }
        var i = rangs.size - 1
        if (i < 0) return 0
        while (i > 0 && session[rangs[i]].texte == LIRE) i--
        return if (session[rangs[i]].texte == EFFACER) rangs[i] else rangs.last()
    }

    /** La dernière opération et ce qui l'a suivie. */
    private fun concernee(session: List<Note>) = session.drop(debut(session))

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

    /** Rang, dans l'opération, du dernier échec qu'aucun essai réussi n'a suivi, ou -1. */
    private fun echec(operation: List<Note>): Int {
        val rang = operation.indexOfLast { it.etat == Etat.ECHEC }
        val repris = rang >= 0 && operation.drop(rang + 1).any { it.texte == "Essai réussi" }
        return if (repris) -1 else rang
    }

    /** De quoi refaire la dernière opération : ce qu'il faut avant, puis ses gestes. */
    fun etapes(session: List<Note>): List<String> {
        val depart = debut(session)
        val avant = session.take(depart)
        val operation = concernee(session)
        val echec = echec(operation)
        val gestes = (if (echec < 0) operation else operation.take(echec))
            .takeWhile { !rangement(it) }
            .filter { it.qui == Qui.VOUS }
            .map { it.texte }
        val prealables = listOfNotNull(
            avant.lastOrNull { it.texte.endsWith("le mode simulé") }?.texte?.takeIf { it.startsWith("Activer") },
            LIRE.takeIf { gestes.firstOrNull() == EFFACER && avant.any { it.texte == LIRE } },
        )
        return (prealables + gestes).fold(emptyList<String>()) { l, e -> if (l.lastOrNull() == e) l else l + e }
            .takeLast(ETAPES)
    }

    fun constat(session: List<Note>): String? {
        val operation = concernee(session)
        return operation.getOrNull(echec(operation))?.let { traduire(it.texte) }
    }

    /**
     * Le fichier d'échanges de la dernière opération : celui de l'échec, sinon celui
     * de l'effacement, sinon le dernier. Jamais celui d'une autre opération.
     */
    fun fichier(session: List<Note>): String? {
        val operation = concernee(session)
        val avec = operation.filter { it.fichier.isNotEmpty() }
        val echec = operation.getOrNull(echec(operation))
        return (
            avec.lastOrNull { it === echec }
                ?: avec.lastOrNull { "_effacement" in it.fichier }
                ?: avec.lastOrNull()
            )?.fichier
    }

    /** Le bilan du trajet, si la dernière opération en est un. */
    fun bilan(session: List<Note>) = concernee(session).lastOrNull { it.texte.startsWith(BILAN) }?.texte

    fun duree(secondes: Long) =
        if (secondes < 60) "$secondes s" else "${secondes / 60} min ${"%02d".format(secondes % 60)} s"

    fun bilanTrajet(secondes: Long, cycles: Int, manquees: Int, sessions: Int) =
        "$BILAN : ${duree(secondes)}, cycles de mesures lus : $cycles, lectures manquées : $manquees, " +
            if (sessions == 0) "aucune session ouverte" else "coupures : ${sessions - 1}"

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
