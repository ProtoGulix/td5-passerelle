// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT

/** Un onglet fait d'entrées vers d'autres écrans, grisées quand la liaison est prise. */
abstract class EcranMenu(a: Actions) : Ecran(a) {
    override val rappel = true

    override fun empreinte(): Any = Trajet.actif

    protected fun section(titre: String) = ajouter(ui.texte(titre.uppercase(), 14f, Teinte.DISCRET, ui.gras), 14)

    protected fun entree(page: Page, detail: String, libre: Boolean = !Trajet.actif) = with(ui) {
        val carte = ligne(
            icone(page.icone).place(dp(26), dp(26)),
            colonne(texte(page.libelle, 18f, police = gras), texte(detail, 14f, Teinte.DISCRET).place(haut = 3))
                .place(0, poids = 1f, gauche = 14),
        )
        carte.minimumHeight = dp(68)
        carte.setPadding(dp(14), dp(8), dp(14), dp(8))
        if (libre) {
            carte.addView(texte("›", 26f).place(WRAP_CONTENT, gauche = 8))
            carte.background = fond(Teinte.CASE, Teinte.TRAIT)
            carte.setOnClickListener { a.aller(page) }
        } else {
            carte.background = fond(Teinte.FOND, Teinte.TRAIT).apply {
                setStroke(dp(2), Teinte.TRAIT, dp(6).toFloat(), dp(4).toFloat())
            }
            carte.alpha = 0.6f
        }
        ajouter(carte as View, 8)
    }
}

class EcranDiagnostic(a: Actions) : EcranMenu(a) {
    override fun bandeau() = Bandeau("Diagnostic", "Trouver une panne")

    override fun dessiner() {
        corps.removeAllViews()
        section("Mesurer")
        entree(Page.VALEURS, "Lire, enregistrer", true)
        entree(Page.CONTACTEURS, "Pédales, commandes")
        entree(Page.ANTIDEMARRAGE, "Son état")
        entree(Page.AIR, "Mesuré et attendu")
        entree(Page.CAPTEURS, "16 tensions")
        entree(Page.CHARGE, "Comparer les cinq")
        section("Tester")
        entree(Page.COMPTE_TOURS, "Envoie une commande")
        entree(Page.ORGANES, "États et commandes")
        entree(Page.SERIE, "Étape par étape")
        section("Historique")
        entree(Page.TRACES, "Trajets et trames", true)
    }
}

class EcranConfig(a: Actions) : EcranMenu(a) {
    override fun bandeau() = Bandeau("Configuration", "Du calculateur")

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val avis = ligne(
            icone(R.drawable.ic_lock).place(dp(24), dp(24)),
            colonne(texte("Lecture seule", 17f, police = gras), texte("Rien n'est modifié dans la voiture.", 14f))
                .place(0, poids = 1f, gauche = 12),
        )
        avis.background = fond(Teinte.FOND, Teinte.TEXTE)
        avis.setPadding(dp(12), dp(10), dp(12), dp(10))
        ajouter(avis, 10)
        section("Ce qui est déclaré")
        entree(Page.OPTIONS, "Options montées")
        entree(Page.INJECTEURS, "Codage, en nombres bruts")
        section("Le programme")
        entree(Page.CALCULATEUR, "Comparer, sauvegarder")
    }
}
