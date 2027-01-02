// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Heure de référence pour juger une valeur périmée ; aucune après l'arrêt. */
fun maintenant(): Long? = if (Trajet.actif) SystemClock.elapsedRealtime() else null

/** Valeur affichée d'une grandeur, ou un tiret. */
fun lisible(id: String): String = when {
    id == "duree" -> if (Historique.connue(id)) Trajet.duree() else "—"
    else -> Historique.derniere(id, maintenant())?.lisible ?: "—"
}

fun unite(id: String): String = when (id) {
    "duree" -> ""
    else -> (Historique.derniere(id, maintenant())?.unite ?: grandeur(id).unite).replace("mg/coup", "mg/cp")
}

/**
 * Case d'une grandeur avec sa courbe en fond ; la toucher l'ouvre en plein écran.
 * Elle est mise à jour sur place, pour qu'un appui ne soit jamais coupé.
 * `taille` à 0 : case du mode route, chiffres aussi grands que la place le permet.
 */
class Tuile(
    private val a: Actions,
    private val id: String,
    libelle: String,
    icone: Int,
    private val taille: Float,
) {
    private val ui = a.ui
    private val route = taille == 0f
    private val courbe = Courbe(ui.context)
    private val image = if (icone != 0) ui.icone(icone, Teinte.REPERE) else null
    private val titre = ui.texte(libelle, if (route) 22f else 16f, police = if (route) ui.gras else ui.moyen)
    private val reserve = ui.texte("?", 16f, Teinte.ATTENTION, ui.gras)
    private val uniteVue = ui.texte("", if (route) 22f else 14f, Teinte.DISCRET).apply { maxLines = 1 }
    private val chiffre = ui.texte("—", if (route) 96f else taille, police = ui.chiffres).apply { maxLines = 1 }
    private val precision = ui.texte("", if (route) 16f else 14f)

    /** La courbe, derrière, suit la hauteur que le contenu donne à la case. */
    val vue = object : FrameLayout(ui.context) {
        override fun onMeasure(largeur: Int, hauteur: Int) {
            if (route || MeasureSpec.getMode(hauteur) == MeasureSpec.EXACTLY) return super.onMeasure(largeur, hauteur)
            val contenu = getChildAt(childCount - 1)
            contenu.measure(largeur, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            super.onMeasure(largeur, MeasureSpec.makeMeasureSpec(contenu.measuredHeight, MeasureSpec.EXACTLY))
        }
    }

    init {
        with(ui) {
            val entete = ligne()
            if (image != null) entete.addView(image.place(dp(20), dp(20)))
            entete.addView(titre.apply { maxLines = 1 }.place(0, poids = 1f, gauche = if (image != null) 6 else 0))
            entete.addView(reserve.place(WRAP_CONTENT))
            val contenu = colonne(entete.place())
            if (route) {
                entete.addView(uniteVue.place(WRAP_CONTENT, gauche = 8))
                chiffre.gravity = Gravity.CENTER
                chiffre.setAutoSizeTextTypeUniformWithConfiguration(32, 190, 2, TypedValue.COMPLEX_UNIT_SP)
                contenu.addView(chiffre.place(MATCH_PARENT, 0, 1f))
                precision.gravity = Gravity.CENTER
                contenu.addView(precision.place())
                contenu.setPadding(dp(14), dp(8), dp(14), dp(6))
            } else {
                val rang = ligne(chiffre.place(WRAP_CONTENT), uniteVue.place(WRAP_CONTENT, gauche = 5))
                rang.isBaselineAligned = true
                rang.gravity = Gravity.BOTTOM
                contenu.addView(rang.place(haut = 4))
                contenu.addView(precision.place(haut = 2))
                contenu.marges(10, 8)
            }
            // La courbe occupe le bas de la case, derrière les chiffres.
            val fond = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(View(context).place(MATCH_PARENT, 0, 0.38f))
                addView(courbe.place(MATCH_PARENT, 0, 0.62f))
                setPadding(dp(2), 0, dp(2), dp(2))
            }
            vue.addView(fond, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            vue.addView(contenu, FrameLayout.LayoutParams(MATCH_PARENT, if (route) MATCH_PARENT else WRAP_CONTENT))
            vue.isClickable = true
            vue.setOnClickListener { a.voir(id) }
        }
    }

    val vide get() = chiffre.text == "—"

    fun maj() = with(ui) {
        val m = Historique.derniere(id, maintenant())
        val alarme = a.seuils.depasse(m)
        val valeur = lisible(id)
        val fg = if (alarme != null) Teinte.FOND else Teinte.TEXTE
        val discret = if (alarme != null) Teinte.FOND else Teinte.DISCRET
        titre.setTextColor(fg)
        chiffre.setTextColor(fg)
        uniteVue.setTextColor(discret)
        precision.setTextColor(discret)
        image?.imageTintList = android.content.res.ColorStateList.valueOf(if (alarme != null) fg else Teinte.REPERE)
        chiffre.text = valeur
        // Les valeurs longues sont réduites pour tenir avec leur unité.
        if (!route) chiffre.textSize = if (valeur.length >= 5) taille * 0.68f else taille
        uniteVue.text = unite(id)
        reserve.visibility = if (m?.reserve?.isNotEmpty() == true) View.VISIBLE else View.GONE
        reserve.setTextColor(if (alarme != null) fg else Teinte.ATTENTION)
        val detail = alarme ?: when {
            id == "conso_inst" && Historique.source(id) == "conso_h" && m != null -> "à l'arrêt : litres par heure"
            id == "conso_trajet" && route -> "estimée · ${lisible("distance")} km · ${lisible("carburant_l")} L"
            else -> ""
        }
        precision.text = detail
        precision.visibility = if (detail.isEmpty()) View.GONE else View.VISIBLE
        vue.background = when {
            route -> fond(if (alarme != null) Teinte.ERREUR else Teinte.FOND, Teinte.TEXTE, 0, 1)
            alarme != null -> fond(Teinte.ERREUR, Teinte.ERREUR)
            else -> fond(Teinte.CASE, Teinte.TRAIT)
        }
        courbe.teinter(alarme != null)
        val g = grandeur(id)
        courbe.montrer(Historique.points(id, if (g.cumul) Fenetre.TRAJET else Fenetre.UNE), g.echelle)
    }
}
