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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Thème clair à fort contraste, lisible en plein soleil. */
object Teinte {
    const val FOND = 0xFFFFFFFF.toInt()
    const val CASE = 0xFFF1F3F4.toInt()
    const val BOUTON = 0xFFEDEFF1.toInt()
    const val TRAIT = 0xFFB4BBC2.toInt()
    const val TRAIT_FORT = 0xFF4A535C.toInt()
    const val TEXTE = 0xFF0A0C0E.toInt()
    const val DISCRET = 0xFF3A4148.toInt()
    const val BON = 0xFF0A6B2D.toInt()
    const val ERREUR = 0xFFB3140C.toInt()
    const val ATTENTION = 0xFF8A5000.toInt()
    const val REPERE = 0xFF1D5FA8.toInt()
    const val SOMBRE = 0xFF20262C.toInt()
    const val INACTIF = 0xFF8B9298.toInt()
    const val SIMULE = 0xFFFFC233.toInt()
    const val FOND_ERREUR = 0xFFFDE7E5.toInt()
    const val FOND_BON = 0xFFE4F4EA.toInt()
    const val FOND_ATTENTION = 0xFFFFE2A8.toInt()
    const val FOND_REPERE = 0xFFE3EEFA.toInt()
}

/** Briques d'écran : gros caractères, icônes, couleurs réservées aux états. */
class Ui(val context: Context) {
    private val densite = context.resources.displayMetrics.density

    val normal: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val moyen: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val gras: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val chiffres: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    val console: Typeface = Typeface.MONOSPACE

    fun dp(v: Int) = (v * densite + 0.5f).toInt()

    fun fond(couleur: Int, bord: Int = 0, rayon: Int = 6, epaisseur: Int = 2) = GradientDrawable().apply {
        setColor(couleur)
        cornerRadius = dp(rayon).toFloat()
        if (bord != 0) setStroke(dp(epaisseur), bord)
    }

    fun texte(contenu: CharSequence, taille: Float = 17f, couleur: Int = Teinte.TEXTE, police: Typeface = moyen) =
        TextView(context).apply {
            text = contenu
            textSize = taille
            setTextColor(couleur)
            typeface = police
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }

    fun icone(ressource: Int, couleur: Int = Teinte.TEXTE) = ImageView(context).apply {
        setImageResource(ressource)
        imageTintList = ColorStateList.valueOf(couleur)
        scaleType = ImageView.ScaleType.FIT_CENTER
    }

    /** Icône blanche dans un disque de couleur. */
    fun pastille(ressource: Int, couleur: Int, taille: Int = 34) = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(couleur)
        }
        val cote = dp(taille - 12)
        addView(icone(ressource, Teinte.FOND), FrameLayout.LayoutParams(cote, cote, Gravity.CENTER))
    }.place(dp(taille), dp(taille))

    fun colonne(vararg vues: View) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        vues.forEach { addView(it) }
    }

    fun ligne(vararg vues: View) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        vues.forEach { addView(it) }
    }

    /** Dimensions en pixels, marges en dp. */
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

    fun filet(couleur: Int = Teinte.TRAIT, epaisseur: Int = 1) = View(context).apply { setBackgroundColor(couleur) }
        .place(hauteur = dp(epaisseur).coerceAtLeast(1))

    fun rubrique(contenu: String, couleur: Int = Teinte.TEXTE) = colonne(
        texte(contenu.uppercase(), 15f, couleur, gras).apply { setPadding(0, dp(14), 0, dp(6)) },
        filet(Teinte.TRAIT_FORT, 2),
    )

    /** Ligne de liste : icône, libellé, valeur et chevron, avec un filet dessous. */
    fun rang(
        ressource: Int,
        libelle: String,
        valeur: String = "",
        couleur: Int = Teinte.DISCRET,
        action: (() -> Unit)? = null,
    ): View {
        val contenu = ligne(
            icone(ressource).place(dp(24), dp(24)),
            texte(libelle).place(0, poids = 1f, gauche = 12),
        ).apply { minimumHeight = dp(52) }
        if (valeur.isNotEmpty()) contenu.addView(texte(valeur, 16f, couleur, gras).place(WRAP_CONTENT, gauche = 8))
        if (action != null) {
            contenu.addView(texte("›", 22f, Teinte.DISCRET).place(WRAP_CONTENT, gauche = 10))
            contenu.setOnClickListener { action() }
        }
        return colonne(contenu.marges(0, 4), filet())
    }

    fun interrupteur(ressource: Int, libelle: String, coche: Boolean, action: (Boolean) -> Unit): View {
        val bouton = Switch(context).apply {
            text = libelle
            textSize = 17f
            setTextColor(Teinte.TEXTE)
            typeface = moyen
            isChecked = coche
            minHeight = dp(56)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Teinte.BON, Teinte.INACTIF),
            )
            setOnCheckedChangeListener { _, v -> action(v) }
        }
        return colonne(
            ligne(icone(ressource).place(dp(24), dp(24)), bouton.place(0, poids = 1f, gauche = 12)),
            filet(),
        )
    }

    fun bouton(
        libelle: String,
        ressource: Int = 0,
        principal: Boolean = false,
        couleur: Int = Teinte.TEXTE,
        taille: Float = 18f,
        action: () -> Unit,
    ) = Bouton(this, libelle, ressource, principal, couleur, taille, action)
}

/** Grand bouton avec icône, pour un doigt dans un 4x4. */
class Bouton(
    private val ui: Ui,
    libelle: String,
    ressource: Int,
    private var principal: Boolean,
    private val couleur: Int,
    taille: Float,
    action: () -> Unit,
) {
    private val image = ui.icone(if (ressource != 0) ressource else R.drawable.ic_ok, couleur)
    private val libelleVue = ui.texte(libelle, taille, couleur, ui.gras)
    val vue: LinearLayout = with(ui) {
        ligne(
            image.place(dp(24), dp(24)),
            libelleVue.place(WRAP_CONTENT, gauche = if (ressource != 0) 8 else 0),
        ).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(64)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { action() }
        }
    }

    init {
        image.visibility = if (ressource != 0) View.VISIBLE else View.GONE
        peindre()
    }

    private fun peindre() = with(ui) {
        val texte = if (principal) Teinte.FOND else couleur
        val bord = when {
            principal -> Teinte.TEXTE
            couleur != Teinte.TEXTE -> couleur
            else -> Teinte.TRAIT_FORT
        }
        val forme = fond(if (principal) Teinte.TEXTE else Teinte.BOUTON, bord)
        vue.background = RippleDrawable(ColorStateList.valueOf(0x33808080), forme, null)
        libelleVue.setTextColor(texte)
        image.imageTintList = ColorStateList.valueOf(texte)
    }

    fun montrer(libelle: String, ressource: Int, fort: Boolean = principal) {
        libelleVue.text = libelle
        image.setImageResource(ressource)
        image.visibility = View.VISIBLE
        (libelleVue.layoutParams as LinearLayout.LayoutParams).leftMargin = ui.dp(8)
        if (fort != principal) {
            principal = fort
            peindre()
        }
    }

    fun actif(oui: Boolean) {
        vue.isEnabled = oui
        vue.alpha = if (oui) 1f else 0.4f
    }

    fun visible(oui: Boolean) {
        vue.visibility = if (oui) View.VISIBLE else View.GONE
    }
}
