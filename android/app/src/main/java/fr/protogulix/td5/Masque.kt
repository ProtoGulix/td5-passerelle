// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/** Masquage de ce qui ne doit pas quitter le téléphone dans un rapport : seeds, clés et VIN. */
object Masque {
    private val SENS = Regex("\"sens\":\"([^\"]*)\"")
    private val HEX = Regex("\"hex\":\"([^\"]*)\"")

    /** Un VIN : 17 caractères sans I, O ni Q, avec des lettres et des chiffres. */
    private val VIN = Regex(
        "(?<![A-Z0-9])(?=[A-HJ-NPR-Z0-9]{0,16}[0-9])(?=[A-HJ-NPR-Z0-9]{0,16}[A-HJ-NPR-Z])" +
            "([A-HJ-NPR-Z0-9]{3})[A-HJ-NPR-Z0-9]{14}(?![A-Z0-9])",
        RegexOption.IGNORE_CASE,
    )

    /** Texte libre : d'un VIN ne restent que les 3 premiers caractères (traces/FORMAT.md). */
    fun texte(t: String) = VIN.replace(t) { it.groupValues[1] + "**************" }

    /**
     * Lignes d'une trace. Les octets des seeds et des clés deviennent `xx`, somme de
     * contrôle comprise (elle les trahit en partie). Les refus restent entiers.
     */
    fun trace(lignes: List<String>): List<String> {
        // Vrai tant que les octets reçus répondent à une demande de seed ou à un envoi de clé.
        var sensible = false
        return lignes.map { ligne ->
            val sens = SENS.find(ligne)?.groupValues?.get(1)
            val hex = HEX.find(ligne)?.groups?.get(1)
            // Ligne coupée (application arrêtée en cours d'écriture) : on ne la garde pas.
            if (!ligne.endsWith("}")) return@map "(ligne incomplète retirée)"
            if (sens == null || hex == null || hex.value.isEmpty()) return@map texte(ligne)
            val octets = hex.value.split(' ')
            if (sens == "tx") {
                sensible = octets.size > 2 && octets[1] == "27"
            }
            val echange = (0 until octets.size - 1).firstOrNull {
                (octets[it] == "67" && octets[it + 1] == "01") || (octets[it] == "27" && octets[it + 1] == "02")
            }
            val refus = octets.size > 1 && octets[1] == "7F"
            val gardes = when {
                sensible && sens != "tx" && "\"code\":\"echo_incorrect\"" in ligne -> 0
                echange != null -> echange + 2
                sensible && sens != "tx" && !refus -> 3
                else -> octets.size
            }
            val masques = octets.mapIndexed { i, o -> if (i < gardes) o else "xx" }.joinToString(" ")
            texte(ligne.replaceRange(hex.range, masques))
        }
    }

    /** Début et fin d'une trace trop longue ; la première ligne (`meta`) reste. */
    fun abreger(lignes: List<String>, debut: Int = 500, fin: Int = 1500): List<String> {
        if (lignes.size <= debut + fin) return lignes
        val retirees = lignes.size - debut - fin
        return lignes.take(debut) + "(… $retirees lignes retirées, la trace entière reste sur le téléphone …)" +
            lignes.takeLast(fin)
    }
}
