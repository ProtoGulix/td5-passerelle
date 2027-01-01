// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import java.io.File

/** Une étape de la série : ce qu'il faut faire avant de lire. */
data class EtapeSerie(val titre: String, val consigne: String)

/**
 * Série de tests guidée : à chaque étape, le cœur lit tout le service 21. Chaque
 * réponse est écrite aussitôt dans un fichier, qui survit à une coupure.
 */
object SerieTests {
    val ETAPES = listOf(
        EtapeSerie("Repos", "Contact mis, moteur arrêté, frein à main serré, point mort. Ne rien toucher."),
        EtapeSerie("Repos, encore", "Ne toucher à rien : repère ce qui bouge tout seul."),
        EtapeSerie("Frein", "Enfoncer la pédale de frein et la tenir jusqu'à la fin."),
        EtapeSerie("Embrayage", "Enfoncer l'embrayage à fond et le tenir."),
        EtapeSerie("Accélérateur", "Moteur arrêté : accélérateur à fond, tenu."),
        EtapeSerie("Climatisation", "Allumer la climatisation. Passer si absente."),
        EtapeSerie("Régulateur", "Tenir un bouton du régulateur. Passer si absent."),
        EtapeSerie("Ralenti", "Point mort : démarrer, laisser au ralenti, ne rien toucher."),
        EtapeSerie("Ralenti, clim et phares", "Moteur au ralenti : allumer phares et climatisation."),
        EtapeSerie("2500 tr/min", "Point mort : tenir environ 2500 tr/min."),
        EtapeSerie("Après arrêt", "Couper le moteur, remettre le contact, ne rien toucher."),
    )

    /** Étape → identifiant → réponse (ou motif du refus). */
    private val lues = sortedMapOf<Int, LinkedHashMap<String, String>>()
    private val finies = mutableSetOf<Int>()
    private val passees = mutableSetOf<Int>()
    private var fichier: File? = null

    @Volatile var enCours = -1
    @Volatile var lus = 0
    @Volatile var total = 0
    @Volatile var version = 0
        private set

    /** Première étape ni lue ni passée ; `ETAPES.size` quand la série est finie. */
    val courante: Int @Synchronized get() = ETAPES.indices.firstOrNull { it !in finies && it !in passees } ?: ETAPES.size

    @Synchronized fun commencee() = lues.isNotEmpty() || passees.isNotEmpty()

    @Synchronized
    fun ouvrir(f: File) {
        if (fichier == f) return
        fichier = f
        vider()
        if (f.exists()) f.readLines().forEach { appliquer(it) }
        version++
    }

    @Synchronized
    private fun vider() {
        lues.clear()
        finies.clear()
        passees.clear()
    }

    /** `étape⇥identifiant⇥réponse`, ou `étape⇥début|fin|passée`. */
    private fun appliquer(ligne: String) {
        val c = ligne.split('\t')
        val etape = c.firstOrNull()?.toIntOrNull() ?: return
        when {
            c.size == 3 -> lues.getOrPut(etape) { LinkedHashMap() }[c[1]] = c[2]
            c.size != 2 -> return
            c[1] == "début" -> { lues.remove(etape); finies.remove(etape); passees.remove(etape) }
            c[1] == "fin" -> finies.add(etape)
            c[1] == "passée" -> passees.add(etape)
        }
    }

    @Synchronized
    private fun noter(ligne: String) {
        appliquer(ligne)
        fichier?.appendText(ligne + "\n")
        version++
    }

    fun demarrer() {
        enCours = courante.coerceAtMost(ETAPES.size - 1)
        lus = 0
        total = 0
        noter("$enCours\tdébut")
    }

    /** `identifiant⇥réponse`, remis par le cœur. */
    fun recevoir(texte: String) {
        if (enCours >= 0) noter("$enCours\t$texte")
    }

    fun terminer(reussi: Boolean) {
        if (enCours >= 0 && reussi) noter("$enCours\tfin")
        enCours = -1
    }

    fun passer() {
        if (courante < ETAPES.size) noter("$courante\tpassée")
    }

    @Synchronized
    fun recommencer() {
        vider()
        fichier?.delete()
        version++
    }

    /** Identifiants dont la réponse diffère entre les deux étapes. */
    @Synchronized
    fun changes(etape: Int, reference: Int): List<String> {
        val a = lues[reference] ?: return emptyList()
        return lues[etape].orEmpty().filter { (id, v) -> a[id] != null && a[id] != v }.keys.toList()
    }

    @Synchronized fun nombre(etape: Int) = lues[etape]?.size ?: 0

    /** Dernière étape lue avant `avant`. */
    @Synchronized fun derniereLue(avant: Int) = lues.keys.lastOrNull { it < avant }

    /** Date de la dernière écriture de la série, pour ne pas la prendre pour du jour. */
    @Synchronized
    fun date(): String? = fichier?.lastModified()?.takeIf { it > 0 }
        ?.let { java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date(it)) }

    /** Le compte rendu : la référence en entier, puis seulement ce qui change. */
    @Synchronized
    fun rapport(): String {
        val t = StringBuilder()
        val reference = lues.keys.firstOrNull()
        val repos = if (lues.containsKey(1)) changes(1, 0) else emptyList()
        ETAPES.forEachIndexed { i, e ->
            val valeurs = lues[i]
            val etat = when {
                i in passees -> "passée"
                valeurs == null -> return@forEachIndexed
                i !in finies -> "INCOMPLÈTE, ${valeurs.size} lectures"
                else -> "${valeurs.size} lectures"
            }
            t.append("\n#### ${i + 1}. ${e.titre} ($etat)\n")
            if (valeurs == null || i in passees) return@forEachIndexed
            if (i == reference) {
                valeurs.forEach { (id, v) -> t.append("21 $id : $v\n") }
            } else {
                val diff = changes(i, reference!!)
                if (diff.isEmpty()) t.append("Rien ne change.\n")
                diff.forEach { id ->
                    val bruit = if (i != 1 && id in repos) " (bouge aussi au repos)" else ""
                    t.append("21 $id : ${valeurs[id]}$bruit\n")
                }
            }
        }
        return t.toString().trim()
    }
}
