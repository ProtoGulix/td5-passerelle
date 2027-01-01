// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/**
 * La forme du rapport (docs/rapport.md). **Figée** : mêmes rubriques, même ordre,
 * mêmes bornes. Un changement de forme change [FORMAT], la doc et GabaritTest.
 */
object Gabarit {
    const val FORMAT = 1
    const val ACTIONS = 200
    private const val VIDE = "-"

    /** Les champs de la rubrique 1, dans l'ordre. */
    data class Contexte(
        val application: String,
        val telephone: String,
        val mode: String,
        val date: String,
        val calculateur: String = "",
        val reference: String = "",
        val annee: String = "",
        val modele: String = "",
        val carto: String = "",
        val usb: String = "",
        val table: String = "",
    )

    fun ecrire(
        description: String,
        contexte: Contexte,
        notes: List<Note>,
        plantage: List<String>,
        valeurs: List<String>,
        serie: String,
        trames: List<String>,
    ): String {
        val t = StringBuilder()
        fun ligne(l: String = "") {
            t.append(l).append('\n')
        }
        fun rubrique(titre: String, lignes: List<String>) {
            ligne()
            ligne(titre)
            lignes.ifEmpty { listOf(VIDE) }.forEach { ligne(it) }
        }

        ligne("# Rapport Td5 : ${description.trim().lineSequence().first().take(80)}")
        ligne()
        ligne("Format $FORMAT (docs/rapport.md dans github.com/ProtoGulix/td5-passerelle). Application Android")
        ligne("qui dialogue avec le calculateur moteur d'un Land Rover Td5 par un câble USB.")
        ligne()
        description.trim().lines().forEach { ligne("> $it") }

        val c = contexte
        rubrique(
            "## 1. Contexte",
            listOf(
                "Application" to c.application, "Téléphone" to c.telephone, "Mode" to c.mode, "Date" to c.date,
                "Calculateur" to c.calculateur, "Référence" to c.reference, "Année" to c.annee, "Modèle" to c.modele,
                "Carto" to c.carto, "USB" to c.usb, "Table des clés" to c.table,
            ).map { (nom, v) -> "$nom : ${v.trim().ifEmpty { VIDE }}" },
        )
        rubrique("## 2. Actions ($ACTIONS dernières)", actions(notes))
        rubrique("### Essais d'organes et d'injecteurs", Synthese.essais(notes))
        rubrique("### Dernier plantage", plantage)
        rubrique("## 3. Valeurs du cœur (${Releve.PAR_VALEUR} derniers changements par valeur)", valeurs)
        rubrique("### Série de tests", serie.lines().filter { it.isNotEmpty() })
        rubrique("## 4. Trames (${Releve.TRAMES} dernières)", trames)
        // Tout peut contenir du texte libre.
        return Masque.texte(t.toString())
    }

    /** Vous, App ou Calculateur ; répétitions regroupées, détail des échecs. */
    private fun actions(notes: List<Note>): List<String> {
        val groupes = mutableListOf<Pair<Note, Int>>()
        notes.forEach { n ->
            val dernier = groupes.lastOrNull()
            if (dernier != null && dernier.first.qui == n.qui && dernier.first.texte == n.texte) {
                groupes[groupes.size - 1] = dernier.first to dernier.second + 1
            } else {
                groupes.add(n to 1)
            }
        }
        return groupes.takeLast(ACTIONS).flatMap { (n, fois) ->
            val suite = if (fois > 1) " (×$fois)" else ""
            val tete = "${n.date}  ${n.qui.libelle.padEnd(11)} ${n.etat.signe} ${Synthese.traduire(n.texte)}$suite"
            val detail = if (n.etat == Etat.ECHEC) n.detail.lines().filter { it.isNotEmpty() } else emptyList()
            listOf(tete) + detail.take(8).map { "      $it" }
        }
    }
}
