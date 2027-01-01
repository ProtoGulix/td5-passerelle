// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout

/** Enregistrements : partage, renommage, suppression et purge. */
class EcranTraces(a: Actions) : Ecran(a) {
    override val retour = true
    private var traces: List<FichierTrace> = emptyList()
    /** Avec les échanges des tests et lectures, qu'on ouvre depuis le journal. */
    private var toutes: List<FichierTrace> = emptyList()
    private var choix: Set<String>? = null
    private var version = 0

    private val purger = ui.bouton("Purger…", R.drawable.ic_trash) { demanderPurge() }
    private val renommer = ui.bouton("Renommer", R.drawable.ic_edit, taille = 15f) { demanderNom() }
    private val partager = ui.bouton("Partager", R.drawable.ic_share, taille = 15f) { a.partager(choisies()) }
    private val supprimer = ui.bouton("Supprimer", R.drawable.ic_trash, couleur = Teinte.ERREUR, taille = 15f) {
        confirmer(choisies())
    }

    init {
        commander(purger, renommer, partager, supprimer)
    }

    /** La liste est relue à chaque ouverture de l'écran et après un changement. */
    fun relire() {
        toutes = a.traces()
        traces = toutes.filter { it.genre == "trajet" }
        choix = null
        version++
    }

    /** Quitte la sélection ; `false` s'il n'y en avait pas. */
    fun annuler(): Boolean {
        if (choix == null) return false
        choix = null
        a.actualiser()
        return true
    }

    private fun choisies() = traces.filter { choix?.contains(it.nom) == true }

    override fun bandeau(): Bandeau {
        if (traces.isEmpty()) return Bandeau("Enregistrements", "Aucun")
        val n = choix?.size ?: return Bandeau("Enregistrements", "${traces.size} fichiers · ${taille(traces.sumOf { it.octets })}")
        return Bandeau("Enregistrements", "$n sélectionné${if (n > 1) "s" else ""}")
    }

    override fun commandes() {
        val selection = choix != null
        purger.visible(!selection)
        listOf(renommer, partager, supprimer).forEach { it.visible(selection) }
        val n = choix?.size ?: 0
        renommer.actif(n == 1)
        partager.actif(n > 0)
        supprimer.actif(n > 0)
        purger.actif(toutes.isNotEmpty())
    }

    override fun empreinte(): Any = listOf(version, choix ?: "aucun")

    private fun basculer(t: FichierTrace) {
        val actuel = choix.orEmpty()
        choix = if (t.nom in actuel) actuel - t.nom else actuel + t.nom
        a.actualiser()
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (traces.isEmpty()) {
            vide(R.drawable.ic_file, "Aucun enregistrement", "Lance-en un depuis Valeurs.")
            return
        }
        val bascule = texte(if (choix == null) "Sélectionner" else "Annuler", 17f, police = gras)
        bascule.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        bascule.minHeight = dp(56)
        bascule.setOnClickListener {
            choix = if (choix == null) emptySet() else null
            a.actualiser()
        }
        ajouter(colonne(bascule.place(), filet(Teinte.TRAIT_FORT, 2)))
        traces.forEach { t ->
            val (icone, couleur) = when (t.genre) {
                "trajet" -> R.drawable.ic_trip to Teinte.REPERE
                "defauts" -> R.drawable.ic_warn to Teinte.ATTENTION
                else -> R.drawable.ic_plug to Teinte.TRAIT_FORT
            }
            val rang = ligne().apply { minimumHeight = dp(68) }
            choix?.let { c ->
                val coche = t.nom in c
                val case = FrameLayout(context)
                case.background = fond(if (coche) Teinte.TEXTE else Teinte.FOND, Teinte.TEXTE, 3)
                if (coche) case.addView(icone(R.drawable.ic_ok, Teinte.FOND), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                rang.addView(case.place(dp(28), dp(28)))
            }
            rang.addView(pastille(icone, couleur, 40).apply {
                (layoutParams as android.widget.LinearLayout.LayoutParams).leftMargin = if (choix != null) dp(12) else 0
            })
            rang.addView(
                colonne(texte(t.titre, 18f), texte(t.detail, 14f, Teinte.DISCRET, console).place(haut = 5))
                    .place(0, poids = 1f, gauche = 14),
            )
            rang.setOnClickListener { if (choix == null) a.partager(listOf(t)) else basculer(t) }
            rang.setOnLongClickListener {
                basculer(t)
                true
            }
            ajouter(colonne(rang, filet()))
        }
        note("Toucher : partager. Appui long : sélectionner.")
        note("Les fichiers contiennent les seeds et clés échangés : ne pas les publier telles quelles.", 6)
    }

    private fun demanderNom() {
        val t = choisies().singleOrNull() ?: return
        val champ = EditText(ui.context).apply {
            setText(t.surnom)
            hint = "Nom de l'enregistrement"
            setSingleLine()
            filters = arrayOf<InputFilter>(InputFilter.LengthFilter(60))
        }
        val cadre = FrameLayout(ui.context).apply {
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
            addView(champ)
        }
        AlertDialog.Builder(ui.context)
            .setTitle("Renommer")
            .setMessage("La date et le type restent dans le nom du fichier.")
            .setView(cadre)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Renommer") { _, _ -> a.renommer(t, champ.text.toString()) }
            .show()
    }

    private fun confirmer(liste: List<FichierTrace>) {
        if (liste.isEmpty()) return
        val quoi = liste.singleOrNull()?.let { "« ${it.titre} »" } ?: "${liste.size} fichiers"
        AlertDialog.Builder(ui.context)
            .setTitle("Supprimer $quoi ?")
            .setMessage("Les fichiers sont effacés du téléphone. C'est définitif.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Supprimer") { _, _ -> a.supprimer(liste) }
            .show()
    }

    private fun demanderPurge() {
        val limite = java.time.LocalDateTime.now().minusDays(30)
        val lots = listOf(
            "Les échanges (connexions, lectures)" to toutes.filter { it.genre != "trajet" },
            "Plus de 30 jours" to toutes.filter { it.date?.isBefore(limite) == true },
            "Tous les enregistrements" to traces,
        )
        AlertDialog.Builder(ui.context)
            .setTitle("Purger")
            .setItems(lots.map { "${it.first} (${it.second.size})" }.toTypedArray()) { _, i -> confirmer(lots[i].second) }
            .setNegativeButton("Annuler", null)
            .show()
    }
}

/** Taille lisible d'un fichier. */
fun taille(octets: Long) = if (octets < 1_000_000) "${(octets + 999) / 1000} ko" else "%.1f Mo".format(octets / 1e6)
