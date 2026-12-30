// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Couleurs de l'application (les mêmes que res/values/styles.xml). */
object Teinte {
    const val FOND = 0xFF0F1214.toInt()
    const val SURFACE = 0xFF171B1F.toInt()
    const val TRAIT = 0xFF2A3138.toInt()
    const val TRAIT_FORT = 0xFF4A545E.toInt()
    const val TEXTE = 0xFFECEFF1.toInt()
    const val DISCRET = 0xFF9AA4AD.toInt()
    const val ACCENT = 0xFFF2A30F.toInt()
    const val SUR_ACCENT = 0xFF17120A.toInt()
    const val BON = 0xFF4CC38A.toInt()
    const val ERREUR = 0xFFF2705F.toInt()
    const val INFO = 0xFF7FB2F0.toInt()
}

/** Briques d'écran : une police (Barlow), des angles vifs, des filets. */
class Ui(val context: Context) {
    private val densite = context.resources.displayMetrics.density

    val normal: Typeface = context.resources.getFont(R.font.barlow_400)
    val moyen: Typeface = context.resources.getFont(R.font.barlow_500)
    val gras: Typeface = context.resources.getFont(R.font.barlow_600)
    val titre: Typeface = context.resources.getFont(R.font.barlow_700)
    val chiffres: Typeface = context.resources.getFont(R.font.barlow_etroit_600)
    val grandsChiffres: Typeface = context.resources.getFont(R.font.barlow_etroit_700)

    fun dp(v: Int) = (v * densite + 0.5f).toInt()

    fun fond(couleur: Int, bord: Int = 0, rayon: Int = 4) = GradientDrawable().apply {
        setColor(couleur)
        cornerRadius = dp(rayon).toFloat()
        if (bord != 0) setStroke(dp(1), bord)
    }

    fun texte(
        contenu: CharSequence,
        taille: Float = 15f,
        couleur: Int = Teinte.TEXTE,
        police: Typeface = normal,
    ) = TextView(context).apply {
        text = contenu
        textSize = taille
        setTextColor(couleur)
        typeface = police
        includeFontPadding = false
        fontFeatureSettings = "tnum"
    }

    /** Intertitre en capitales. */
    fun rubrique(contenu: String, couleur: Int = Teinte.DISCRET) =
        texte(contenu.uppercase(), 12f, couleur, gras).apply { letterSpacing = 0.08f }

    fun colonne(vararg vues: View) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        vues.forEach { addView(it) }
    }

    fun ligne(vararg vues: View) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        vues.forEach { addView(it) }
    }

    fun <T : View> T.place(
        largeur: Int = MATCH_PARENT,
        hauteur: Int = WRAP_CONTENT,
        poids: Float = 0f,
        haut: Int = 0,
        gauche: Int = 0,
    ): T {
        layoutParams = LinearLayout.LayoutParams(largeur, hauteur, poids).also {
            it.topMargin = dp(haut)
            it.leftMargin = dp(gauche)
        }
        return this
    }

    fun <T : View> T.marges(h: Int, v: Int): T {
        setPadding(dp(h), dp(v), dp(h), dp(v))
        return this
    }

    fun filet(couleur: Int = Teinte.TRAIT) = View(context).apply { setBackgroundColor(couleur) }
        .place(hauteur = dp(1).coerceAtLeast(1))

    fun panneau(vararg vues: View, bord: Int = Teinte.TRAIT) = colonne(*vues).apply {
        background = fond(Teinte.SURFACE, bord)
    }.marges(14, 10)

    /** Voyant carré suivi d'un libellé. */
    fun etat(libelle: String, couleur: Int) = ligne(
        View(context).apply { setBackgroundColor(couleur) }.place(dp(9), dp(9)),
        texte(libelle.uppercase(), 12f, couleur, gras).apply { letterSpacing = 0.08f }
            .place(WRAP_CONTENT, gauche = 8),
    )

    fun bouton(libelle: String, principal: Boolean = false, hauteur: Int = 52, action: () -> Unit) =
        texte(libelle, 16f, if (principal) Teinte.SUR_ACCENT else Teinte.TEXTE, gras).apply {
            gravity = Gravity.CENTER
            minHeight = dp(hauteur)
            val forme = if (principal) fond(Teinte.ACCENT) else fond(Teinte.FOND, Teinte.TRAIT_FORT)
            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), forme, null)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }.marges(12, 8).place(haut = 8)

    fun actif(vue: View, oui: Boolean) {
        vue.isEnabled = oui
        vue.alpha = if (oui) 1f else 0.4f
    }

    fun interrupteur(libelle: String, coche: Boolean, action: (Boolean) -> Unit) = Switch(context).apply {
        text = libelle
        textSize = 15f
        setTextColor(Teinte.TEXTE)
        typeface = moyen
        isChecked = coche
        minHeight = dp(52)
        background = fond(Teinte.SURFACE, Teinte.TRAIT)
        thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Teinte.ACCENT, Teinte.DISCRET),
        )
        setOnCheckedChangeListener { _, v -> action(v) }
    }.marges(14, 0).place(haut = 8)
}
