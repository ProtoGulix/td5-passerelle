// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog
import android.content.res.Configuration
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout

/** Choix de l'utilisateur pour le mode route. */
data class ReglageRoute(
    val nombre: Int = 4,
    val cases: List<String> = listOf("vitesse", "conso_inst", "conso_trajet", "liquide"),
    val orientation: Int = 0,
    val correction: Float = 0f,
)

private fun Ecran.paysage(ui: Ui) = ui.context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

/** Rangée de choix exclusifs. */
private fun Ui.choix(libelles: List<String>, choisi: Int, action: (Int) -> Unit): LinearLayout {
    val rang = ligne()
    libelles.forEachIndexed { i, libelle ->
        val t = texte(libelle, 17f, if (i == choisi) Teinte.FOND else Teinte.TEXTE, gras)
        t.gravity = Gravity.CENTER
        t.background = fond(if (i == choisi) Teinte.TEXTE else Teinte.BOUTON, Teinte.TRAIT_FORT, 0, 1)
        t.setOnClickListener { action(i) }
        rang.addView(t.place(0, dp(52), 1f))
    }
    return rang
}

private fun bandeauRoute(a: Actions, titre: String): Bandeau {
    val s = a.seuils
    val alarme = listOf("liquide" to "Liquide", "batterie" to "Batterie")
        .firstOrNull { (id, _) -> s.depasse(Historique.derniere(id, maintenant())) != null }
    return when {
        alarme != null -> Bandeau("Alarme : ${alarme.second}", couleur = Teinte.ERREUR)
        !Trajet.actif -> Bandeau(titre, if (a.valeursEnDirect()) "En direct, non enregistré" else "À l'arrêt", Teinte.TEXTE)
        !Trajet.liaison() -> Bandeau("Connexion…", couleur = Teinte.ATTENTION)
        else -> Bandeau(titre, "● ${Trajet.duree()}", Teinte.TEXTE)
    }
}

/** Trois ou quatre valeurs sur tout l'écran. */
class EcranRoute(a: Actions) : Ecran(a) {
    override val retour = true
    override val reglage = Page.ROUTE_REGLAGE
    private var tuiles: List<Tuile> = emptyList()
    private var disposition: Any? = null
    private val demarrer = ui.bouton("Démarrer l'enregistrement", R.drawable.ic_play, true) { a.enregistrer() }

    init {
        commander(demarrer)
    }

    override fun contenu(): View = corps

    override fun bandeau() = bandeauRoute(a, "Route")

    override fun commandes() {
        pied.visibility = if (Trajet.actif) View.GONE else View.VISIBLE
        demarrer.actif(!a.enEssai() || a.valeursEnDirect())
    }

    override fun empreinte(): Any = listOf(Historique.version, a.route, a.seuils, paysage(ui), Trajet.duree())

    override fun dessiner() = with(ui) {
        val r = a.route
        val voulue = listOf(r.nombre, r.cases, paysage(ui))
        if (voulue != disposition) {
            disposition = voulue
            tuiles = r.cases.take(r.nombre).map { Tuile(a, it, grandeur(it).nom, 0, 0f) }
            corps.removeAllViews()
            // En paysage, deux par rangée.
            tuiles.chunked(if (paysage(ui)) 2 else 1).forEach { rangee ->
                val l = ligne()
                rangee.forEach { l.addView(it.vue.place(0, MATCH_PARENT, 1f)) }
                corps.addView(l.place(MATCH_PARENT, 0, 1f))
            }
        }
        tuiles.forEach { it.maj() }
    }
}

/** Une grandeur en plein écran, avec sa courbe. */
class EcranValeur(a: Actions) : Ecran(a) {
    override val retour = true
    private var fenetre = Fenetre.UNE
    private val chiffre = ui.texte("—", 96f, police = ui.chiffres)
    private val uniteVue = ui.texte("", 30f, Teinte.DISCRET)
    private val courbe = Courbe(ui.context, graduee = true)
    private val resume = ui.ligne()
    private val fenetres = ui.colonne()
    private var disposition: Any? = null

    override fun contenu(): View = corps

    override fun bandeau() = bandeauRoute(a, grandeur(a.valeurChoisie).nom)

    override fun empreinte(): Any =
        listOf(Historique.version, a.valeurChoisie, fenetre, a.seuils, paysage(ui), Trajet.duree())

    private fun disposer() = with(ui) {
        listOf(chiffre, uniteVue, courbe, resume, fenetres).forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        corps.removeAllViews()
        chiffre.gravity = Gravity.CENTER
        chiffre.maxLines = 1
        chiffre.setAutoSizeTextTypeUniformWithConfiguration(40, 170, 2, TypedValue.COMPLEX_UNIT_SP)
        uniteVue.gravity = Gravity.CENTER
        val valeur = colonne(chiffre.place(hauteur = dp(if (paysage(ui)) 130 else 180)), uniteVue.place())
        val graphe = colonne(courbe.place(MATCH_PARENT, 0, 1f), fenetres.place())
        if (paysage(ui)) {
            val gauche = colonne(valeur.place(), resume.place(haut = 8))
            corps.addView(
                ligne(gauche.place(0, poids = 2f), graphe.place(0, MATCH_PARENT, 3f, gauche = 10))
                    .place(MATCH_PARENT, 0, 1f),
            )
        } else {
            corps.addView(valeur.place(haut = 16))
            corps.addView(graphe.place(MATCH_PARENT, 0, 1f, haut = 12))
            corps.addView(resume.place(haut = 8))
        }
        corps.setPadding(dp(10), 0, dp(10), dp(10))
    }

    override fun dessiner() = with(ui) {
        if (disposition != paysage(ui)) {
            disposition = paysage(ui)
            disposer()
        }
        val id = a.valeurChoisie
        val alarme = a.seuils.depasse(Historique.derniere(id, maintenant()))
        chiffre.text = lisible(id)
        chiffre.setTextColor(if (alarme != null) Teinte.ERREUR else Teinte.TEXTE)
        uniteVue.text = listOfNotNull(unite(id), alarme).joinToString(" · ")
        courbe.montrer(Historique.points(id, fenetre), grandeur(id).echelle)
        resume.removeAllViews()
        Historique.resume(id, fenetre)?.takeIf { id != "duree" }?.let { r ->
            val etendue = r.max - r.min
            fun nombre(v: Float) = (if (etendue < 8) "%.1f" else "%.0f").format(v).replace('.', ',')
            listOf("min" to r.min, "moy" to r.moy, "max" to r.max).forEach { (nom, v) ->
                val t = texte("$nom ${nombre(v)}", 18f, police = gras)
                t.gravity = Gravity.CENTER
                resume.addView(t.place(0, poids = 1f))
            }
        }
        fenetres.removeAllViews()
        fenetres.addView(
            choix(Fenetre.values().map { it.libelle }, fenetre.ordinal) {
                fenetre = Fenetre.values()[it]
                actualiser()
            }.place(haut = 8),
        )
    }
}

class EcranRouteReglage(a: Actions) : Ecran(a) {
    override val retour = true

    override fun bandeau() = Bandeau("Mode route")

    override fun empreinte(): Any = a.route

    private fun demanderCorrection() = with(ui) {
        val champ = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(a.route.correction.toString())
        }
        AlertDialog.Builder(context)
            .setTitle("Correction de distance (%)")
            .setMessage("Positive si le GPS donne plus de kilomètres que le calculateur.")
            .setView(champ)
            .setPositiveButton("Valider") { _, _ ->
                val v = champ.text.toString().replace(',', '.').toFloatOrNull() ?: 0f
                a.route = a.route.copy(correction = v.coerceIn(-30f, 30f))
                actualiser()
            }
            .setNegativeButton("Annuler", null)
            .show()
        Unit
    }

    override fun dessiner() = with(ui) {
        val r = a.route
        corps.removeAllViews()
        fun rubriqueChoix(titre: String, libelles: List<String>, choisi: Int, action: (Int) -> Unit) {
            ajouter(texte(titre, 16f), 14)
            ajouter(choix(libelles, choisi) { action(it); actualiser() }, 6)
        }
        rubriqueChoix("Nombre de valeurs", listOf("3", "4"), r.nombre - 3) { a.route = a.route.copy(nombre = it + 3) }
        rubriqueChoix("Écran", listOf("Auto", "Portrait", "Paysage"), r.orientation) {
            a.route = a.route.copy(orientation = it)
        }
        r.cases.take(r.nombre).forEachIndexed { i, id ->
            ajouter(
                rang(R.drawable.ic_rpm, "Case ${i + 1}", grandeur(id).nom, Teinte.TEXTE) {
                    a.caseChoisie = i
                    a.aller(Page.ROUTE_CHOIX)
                },
                if (i == 0) 10 else 0,
            )
        }
        val pourcent = "%.1f %%".format(r.correction)
        ajouter(rang(R.drawable.ic_ruler, "Correction de distance", pourcent, Teinte.TEXTE) { demanderCorrection() })
        note("L'écran reste allumé tant que le mode route est affiché. Les consommations sont estimées d'après le débit injecté.")
    }
}

class EcranRouteChoix(a: Actions) : Ecran(a) {
    override val retour = true

    override fun bandeau() = Bandeau("Case ${a.caseChoisie + 1}")

    override fun empreinte(): Any = listOf(a.route, a.caseChoisie)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val actuel = a.route.cases[a.caseChoisie]
        GRANDEURS.forEach { g ->
            val choisi = g.id == actuel
            val couleur = if (choisi) Teinte.FOND else Teinte.TEXTE
            val l = ligne(
                texte(g.nom, 18f, couleur, gras).place(0, poids = 1f),
                texte(g.unite, 15f, couleur).place(WRAP_CONTENT),
            )
            l.minimumHeight = dp(60)
            l.setPadding(dp(10), 0, dp(10), 0)
            if (choisi) l.setBackgroundColor(Teinte.TEXTE)
            l.setOnClickListener {
                val cases = a.route.cases.toMutableList().also { it[a.caseChoisie] = g.id }
                a.route = a.route.copy(cases = cases)
                a.retour()
            }
            ajouter(colonne(l, filet()))
        }
    }
}
