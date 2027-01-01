// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.concurrent.thread

private val CALCULATEURS = listOf("NNN", "MSB", "Je ne sais pas")

/** « Signaler un problème » : la saisie, puis le rapport tel qu'il sera envoyé. */
class EcranRapport(a: Actions) : Ecran(a) {
    override val retour = true

    private var saisie = Saisie.lire(ui.context)
    private var traces: List<FichierTrace> = emptyList()
    private var jointes: Set<String> = emptySet()
    /** Le rapport affiché ; `null` pendant la saisie. */
    private var apercu: String? = null
    private var preparation = false
    private var demande = 0

    private val reference = champ("Ex. : NNN500250, MSB101040", saisie.reference, 30) { saisie = saisie.copy(reference = it) }
    private val annee = champ("Ex. : 2001", saisie.annee, 4, InputType.TYPE_CLASS_NUMBER) { saisie = saisie.copy(annee = it) }
    private val modele = champ("Ex. : Defender 110", saisie.modele, 60) { saisie = saisie.copy(modele = it) }
    private val description = champ(
        "Une phrase : ce que vous attendiez, ce qui s'est passé",
        saisie.description, 2000,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
    ) { saisie = saisie.copy(description = it) }.apply {
        minLines = 4
        gravity = Gravity.TOP
    }

    private val lignes = ArrayList<String>()
    private val adaptateur = object : ArrayAdapter<String>(ui.context, 0, lignes) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val vue = convertView as? TextView ?: ui.texte("", 12f, police = ui.console).apply {
                setPadding(ui.dp(10), ui.dp(1), ui.dp(10), ui.dp(1))
            }
            val l = lignes[position]
            vue.text = l.removePrefix("## ").removePrefix("# ")
            vue.typeface = if (l.startsWith("#")) ui.gras else ui.console
            vue.textSize = if (l.startsWith("#")) 16f else 12f
            return vue
        }
    }
    private val liste = ListView(ui.context).apply {
        adapter = adaptateur
        divider = null
        visibility = View.GONE
    }
    private lateinit var defilement: View

    private val relire = ui.bouton("Relire le rapport", R.drawable.ic_file, true) { preparer() }
    private val modifier = ui.bouton("Modifier", R.drawable.ic_edit) { fermerApercu() }
    private val envoyer = ui.bouton("Envoyer…", R.drawable.ic_share, true) { apercu?.let { a.envoyerRapport(it) } }

    init {
        commander(relire, modifier, envoyer)
    }

    override fun contenu(): View {
        defilement = super.contenu()
        return FrameLayout(ui.context).apply {
            addView(defilement, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(liste, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    private fun champ(
        indication: String,
        valeur: String,
        longueur: Int,
        type: Int = InputType.TYPE_CLASS_TEXT,
        changer: (String) -> Unit,
    ) = EditText(ui.context).apply {
        hint = indication
        inputType = type
        filters = arrayOf<InputFilter>(InputFilter.LengthFilter(longueur))
        textSize = 17f
        setTextColor(Teinte.TEXTE)
        setHintTextColor(Teinte.INACTIF)
        setText(valeur)
        background = ui.fond(Teinte.FOND, Teinte.TRAIT_FORT)
        setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, debut: Int, avant: Int, apres: Int) = Unit
            override fun onTextChanged(s: CharSequence?, debut: Int, avant: Int, apres: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                changer(s.toString())
                saisie.enregistrer(context)
            }
        })
    }

    fun oublierDescription() = description.setText("")

    /** À chaque ouverture : traces relues, et retour à la saisie. */
    fun ouvrir() {
        traces = a.traces()
        jointes = Rapport.tracesProposees(traces).map { it.nom }.toSet()
        oublierApercu()
    }

    /** Revient à la saisie ; `false` si on y était déjà. */
    fun fermerApercu(): Boolean {
        val ouvert = apercu != null || preparation
        oublierApercu()
        a.actualiser()
        return ouvert
    }

    private fun oublierApercu() {
        apercu = null
        preparation = false
        demande++
    }

    private fun preparer() {
        preparation = true
        val numero = ++demande
        val choisies = traces.filter { it.nom in jointes }
        val contexte = ui.context.applicationContext
        val (s, simule) = saisie to a.simule
        a.actualiser()
        thread(name = "rapport") {
            val texte = Rapport.composer(contexte, s, choisies, simule)
            liste.post {
                if (numero != demande) return@post
                preparation = false
                apercu = texte
                lignes.clear()
                lignes.addAll(texte.lines())
                adaptateur.notifyDataSetChanged()
                liste.setSelection(0)
                a.actualiser()
            }
        }
    }

    override fun bandeau() = when {
        apercu != null -> Bandeau("Votre rapport", "Voici tout ce qui sera envoyé")
        preparation -> Bandeau("Préparation…")
        else -> Bandeau("Signaler un problème", "Rien ne part sans votre accord")
    }

    override fun commandes() {
        val relecture = apercu != null
        relire.visible(!relecture)
        relire.actif(!preparation && saisie.description.isNotBlank())
        modifier.visible(relecture)
        envoyer.visible(relecture)
        liste.visibility = if (relecture) View.VISIBLE else View.GONE
        defilement.visibility = if (relecture) View.GONE else View.VISIBLE
    }

    override fun empreinte(): Any =
        listOf(saisie.calculateur, saisie.description.isBlank(), jointes, traces.size, JournalApp.datePlantage())

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        ajouter(rubrique("Le problème"))
        ajouter(description, 10)
        if (saisie.description.isBlank()) note("Écrivez une phrase pour continuer.", 6)
        ajouter(rubrique("Le véhicule"))
        note("Calculateur (écrit sur son étiquette, sous le siège droit)")
        val choix = ligne()
        CALCULATEURS.forEach { c ->
            val choisi = c == saisie.calculateur
            val t = texte(c, 16f, if (choisi) Teinte.FOND else Teinte.TEXTE, gras)
            t.gravity = Gravity.CENTER
            t.background = fond(if (choisi) Teinte.TEXTE else Teinte.BOUTON, Teinte.TRAIT_FORT, 0, 1)
            t.setOnClickListener {
                saisie = saisie.copy(calculateur = c)
                saisie.enregistrer(context)
                actualiser()
            }
            choix.addView(t.place(0, dp(52), 1f))
        }
        ajouter(choix, 8)
        note("Référence de l'étiquette")
        ajouter(reference, 6)
        note("Année du véhicule")
        ajouter(annee, 6)
        note("Modèle")
        ajouter(modele, 6)

        ajouter(rubrique("Joint au rapport"))
        ajouter(rang(R.drawable.ic_phone, "Application et téléphone", "Joint", Teinte.BON))
        ajouter(rang(R.drawable.ic_plug, "Vos dernières actions", "Joint", Teinte.BON))
        ajouter(
            rang(
                R.drawable.ic_file, "Fichiers d'échanges",
                if (traces.isEmpty()) "Aucune" else "${jointes.size} sur ${traces.size}",
                action = if (traces.isEmpty()) null else ({ choisirTraces() }),
            ),
        )
        note(
            "Le rapport contient le modèle du téléphone, les codes d'erreur et le nom de la carto. " +
                "Les seeds, les clés et le VIN sont masqués. N'écrivez pas de nom, d'adresse ni de code " +
                "antidémarrage.",
        )
        note("Un ticket GitHub est public : tout le monde peut lire ce qu'on y dépose.", 6)
    }

    private fun choisirTraces() {
        val recentes = traces.take(20)
        val coches = BooleanArray(recentes.size) { recentes[it].nom in jointes }
        AlertDialog.Builder(ui.context)
            .setTitle("Fichiers à joindre")
            .setMultiChoiceItems(
                recentes.map { "${it.titre} · ${taille(it.octets)}" }.toTypedArray(), coches,
            ) { _, i, coche -> coches[i] = coche }
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Valider") { _, _ ->
                jointes = recentes.filterIndexed { i, _ -> coches[i] }.map { it.nom }.toSet()
                a.actualiser()
            }
            .show()
    }
}
