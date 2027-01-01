// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val JOUR = DateTimeFormatter.ofPattern("dd/MM")

/** Journal de l'app : la liste, puis le détail de la ligne touchée. */
class EcranJournal(a: Actions) : Ecran(a) {
    override val retour = true

    private var echecs = false
    private var notes: List<Note> = emptyList()
    private var lues = -1
    private var ouverte: Note? = null
    /** Les lignes qui mènent à celle qui est ouverte. */
    private var avant: List<Note> = emptyList()

    /** Un titre de jour, ou le rang d'une note dans [notes]. */
    private var rangees: List<Any> = emptyList()

    private val adaptateur = object : BaseAdapter() {
        override fun getCount() = rangees.size
        override fun getItem(position: Int) = rangees[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val r = rangees[position]
            if (r is String) return ui.rubrique(r).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }
            val note = notes[r as Int]
            return rangee(note, note.ouvrable).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }
        }
    }

    private val liste = ListView(ui.context).apply {
        adapter = adaptateur
        divider = null
        transcriptMode = ListView.TRANSCRIPT_MODE_NORMAL
        isStackFromBottom = true
        setOnItemClickListener { _, _, position, _ ->
            val rang = rangees.getOrNull(position) as? Int ?: return@setOnItemClickListener
            ouvrirNote(rang)
        }
    }
    private val filtres = ui.ligne()
    private val tout = ui.colonne()
    private lateinit var defilement: View

    private val signaler = ui.bouton("Signaler un problème", R.drawable.ic_warn, true) { a.aller(Page.RAPPORT) }
    private val partager = ui.bouton("Partager les échanges", R.drawable.ic_share) { joint?.let { a.partager(listOf(it)) } }
    private var joint: FichierTrace? = null

    init {
        commander(partager, signaler)
    }

    override fun contenu(): View {
        defilement = super.contenu()
        return FrameLayout(ui.context).apply {
            addView(defilement, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(
                tout.apply {
                    addView(filtres.apply { setPadding(ui.dp(12), ui.dp(10), ui.dp(12), 0) })
                    addView(liste, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                },
                FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
            )
        }
    }

    /** À chaque arrivée sur la page ; le détail reste ouvert au retour d'un rapport. */
    fun ouvrir() {
        lues = -1
        if (ouverte == null) liste.post { liste.setSelection(adaptateur.count - 1) }
    }

    /** Revient à la liste ; `false` si on y était déjà. */
    fun fermerDetail(): Boolean {
        if (ouverte == null) return false
        ouverte = null
        joint = null
        a.actualiser()
        return true
    }

    private fun ouvrirNote(rang: Int) {
        val note = notes[rang]
        if (!note.ouvrable) return
        ouverte = note
        avant = Note.avant(notes, rang)
        joint = note.fichier.takeIf { it.isNotEmpty() }?.let { nom -> a.traces().firstOrNull { it.nom == nom } }
        a.actualiser()
    }

    private fun relire() {
        val version = JournalApp.version
        if (version == lues) return
        lues = version
        notes = JournalApp.notes()
        ranger()
    }

    private fun ranger() {
        val aujourdhui = LocalDate.now()
        val sortie = ArrayList<Any>()
        var jour = ""
        notes.forEachIndexed { i, n ->
            if (echecs && n.etat != Etat.ECHEC) return@forEachIndexed
            if (n.jour != jour) {
                jour = n.jour
                sortie.add(
                    when (jour) {
                        aujourdhui.format(JOUR) -> "Aujourd'hui"
                        aujourdhui.minusDays(1).format(JOUR) -> "Hier"
                        else -> jour
                    },
                )
            }
            sortie.add(i)
        }
        rangees = sortie
        adaptateur.notifyDataSetChanged()
    }

    private fun rangee(n: Note, chevron: Boolean): View = with(ui) {
        val couleur = when (n.etat) {
            Etat.FAIT -> Teinte.BON
            Etat.ECHEC -> Teinte.ERREUR
            Etat.INFO -> Teinte.DISCRET
        }
        val rang = ligne(
            texte(n.heure, 13f, Teinte.DISCRET, console).place(WRAP_CONTENT),
            texte(n.etat.signe, 18f, couleur, gras).apply { gravity = Gravity.CENTER }.place(dp(18), gauche = 8),
            colonne(
                texte(n.qui.libelle.uppercase(), 12f, Teinte.DISCRET, gras),
                texte(n.texte, 16f),
            ).place(0, poids = 1f, gauche = 8),
        ).apply { minimumHeight = dp(56) }
        rang.setPadding(0, dp(6), 0, dp(6))
        if (chevron) rang.addView(texte("›", 22f, Teinte.DISCRET).place(WRAP_CONTENT, gauche = 8))
        if (n.etat == Etat.ECHEC) rang.setBackgroundColor(Teinte.FOND_ERREUR)
        colonne(rang, filet())
    }

    override fun bandeau(): Bandeau {
        val n = ouverte
        if (n != null) {
            val titre = if (n.etat == Etat.ECHEC) "Échec" else "Détail"
            return Bandeau(titre, "${n.texte}, ${n.heure}")
        }
        if (!echecs) return Bandeau("Journal", "Les derniers en bas")
        val total = notes.count { it.etat == Etat.ECHEC }
        return Bandeau("Journal", "$total échec${if (total > 1) "s" else ""}")
    }

    override fun commandes() {
        relire()
        val detail = ouverte != null
        partager.visible(detail && joint != null)
        signaler.visible(true)
        tout.visibility = if (detail || notes.isEmpty()) View.GONE else View.VISIBLE
        defilement.visibility = if (tout.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    override fun empreinte(): Any = listOf(lues, echecs, ouverte ?: "liste")

    private fun choisirFiltre(seulementEchecs: Boolean) {
        echecs = seulementEchecs
        ranger()
        a.actualiser()
        liste.setSelection(adaptateur.count - 1)
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        filtres.removeAllViews()
        listOf(false to "Tout", true to "Échecs").forEachIndexed { i, (valeur, nom) ->
            val choisi = valeur == echecs
            val t = texte(nom, 16f, if (choisi) Teinte.FOND else Teinte.TEXTE, gras)
            t.gravity = Gravity.CENTER
            t.background = fond(if (choisi) Teinte.TEXTE else Teinte.BOUTON, Teinte.TRAIT_FORT, 0, 1)
            t.setOnClickListener { choisirFiltre(valeur) }
            filtres.addView(t.place(0, dp(52), 1f, gauche = if (i > 0) 8 else 0))
        }
        val n = ouverte
        if (n == null) {
            if (notes.isEmpty()) vide(R.drawable.ic_list, "Journal vide", "Tes actions s'y inscriront.")
            return
        }
        ajouter(rubrique(if (n.etat == Etat.ECHEC) "Ce qui s'est passé" else "Juste avant"))
        avant.forEach { ajouter(rangee(it, false)) }
        if (n.detail.isNotEmpty()) {
            ajouter(rubrique("Détail technique"))
            ajouter(
                texte(n.detail, 13f, police = console).apply {
                    setBackgroundColor(Teinte.CASE)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setTextIsSelectable(true)
                },
                8,
            )
        }
        if (n.fichier.isNotEmpty() && joint == null) note("Le fichier des échanges a été supprimé.")
    }
}
