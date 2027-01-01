// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout

/** Réglages, à propos, et accès aux références. */
class EcranParametres(a: Actions) : Ecran(a) {
    override val retour = true

    override fun bandeau() = Bandeau("Paramètres")

    override fun empreinte(): Any = listOf(a.cleImportee(), a.simule, a.ecranAllume, a.seuils, Trajet.actif, a.enEssai())

    private fun resume(): String {
        val s = a.seuils
        val liste = listOfNotNull(
            s.liquideMax?.let { "> ${nombre(it)} °C" },
            s.batterieMin?.let { "< ${nombre(it)} V" },
        )
        return if (liste.isEmpty()) "Aucun" else liste.joinToString(" · ")
    }

    private fun nombre(v: Float) = (if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()).replace('.', ',')

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        ajouter(rubrique("Réglages"))
        ajouter(rang(R.drawable.ic_globe, "Langue", "Français"))
        ajouter(rang(R.drawable.ic_ruler, "Unités", "°C, km/h"))
        ajouter(rang(R.drawable.ic_warn, "Seuils d'alarme", resume()) { demanderSeuils() })
        ajouter(
            rang(
                R.drawable.ic_key,
                "Table des clés",
                if (a.cleImportee()) "Importée" else "À importer",
                if (a.cleImportee()) Teinte.BON else Teinte.ERREUR,
            ) { a.importerCle() },
        )
        ajouter(interrupteur(R.drawable.ic_sun, "Garder l'écran allumé", a.ecranAllume) { a.ecranAllume = it })
        ajouter(
            interrupteur(R.drawable.ic_sim, "Mode simulé", a.simule) {
                if (Trajet.actif || a.enEssai()) a.actualiser() else a.simule = it
            },
        )
        ajouter(rang(R.drawable.ic_list, "Journal de l'app", action = { a.aller(Page.JOURNAL) }))
        ajouter(rubrique("Aide"))
        ajouter(rang(R.drawable.ic_warn, "Signaler un problème", action = { a.aller(Page.RAPPORT) }))
        ajouter(rubrique("À propos"))
        ajouter(
            colonne(
                ligne(
                    pastille(R.drawable.ic_plug, Teinte.SOMBRE, 44),
                    colonne(
                        texte("Td5 Passerelle", 19f, police = gras),
                        texte("Version ${a.version()} · lecture seule", 15f, Teinte.DISCRET).place(haut = 4),
                    ).place(0, poids = 1f, gauche = 14),
                ).marges(0, 10),
                filet(),
            ),
        )
        ajouter(rang(R.drawable.ic_code, "Dépôt GitHub", action = { a.ouvrirDepot() }))
        note("github.com/ProtoGulix/td5-passerelle", 4)
        ajouter(rang(R.drawable.ic_book, "Références et licences", action = { a.aller(Page.REFERENCES) }))
    }

    private fun demanderSeuils() {
        fun champ(indication: String, valeur: Float?) = EditText(ui.context).apply {
            hint = indication
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(valeur?.let { nombre(it).replace(',', '.') }.orEmpty())
        }
        val s = a.seuils
        val liquide = champ("Liquide : alarme au-dessus de (°C)", s.liquideMax)
        val batterie = champ("Batterie : alarme en dessous de (V)", s.batterieMin)
        val cadre = FrameLayout(ui.context).apply {
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
            addView(ui.colonne(liquide, batterie))
        }
        AlertDialog.Builder(ui.context)
            .setTitle("Seuils d'alarme")
            .setMessage("À vous de les choisir : ce ne sont pas des limites constructeur. Champ vide : pas d'alarme.")
            .setView(cadre)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                a.seuils = Seuils(liquide.text.toString().toFloatOrNull(), batterie.text.toString().toFloatOrNull())
                a.actualiser()
            }
            .show()
    }
}

class EcranReferences(a: Actions) : Ecran(a) {
    override val retour = true

    override fun bandeau() = Bandeau("Références")

    override fun empreinte(): Any = 0

    private fun reference(nom: String, detail: String) = with(ui) {
        ajouter(
            colonne(
                colonne(texte(nom, 16f, police = gras), texte(detail, 14f, Teinte.DISCRET).place(haut = 3)).marges(0, 8),
                filet(),
            ),
        )
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        ajouter(rubrique("Documents du projet"))
        reference("Protocole Td5", "docs/protocole-td5.md")
        reference("Sécurité et trames autorisées", "docs/securite.md")
        reference("Sources", "SOURCES.md")
        ajouter(rubrique("Sources"))
        reference("ISO 14230", "Protocole K-line")
        reference("Ekaitza_Itzali · Td5OpenDiag-android", "Session, lectures, défauts")
        reference("Td5-Diagnostic-App", "Mesures, matériel")
        reference("discovery2-diag", "Fin de session, débit d'air")
        reference("DiscoTd5.com (archive)", "Clé, cartographies NNN")
        ajouter(rubrique("Licences"))
        reference("Application : GPL-3.0-or-later", "Matériel : CERN-OHL-S-2.0")
        reference("Réglage du câble FTDI", "D'après pyftdi (BSD-3-Clause), réécrit")
    }
}
