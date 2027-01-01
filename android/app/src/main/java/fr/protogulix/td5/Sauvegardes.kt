// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Lectures de la carto. Elles contiennent le VIN et le codage antidémarrage :
 * elles restent dans le stockage privé de l'application, hors sauvegarde
 * Android, et n'en sortent que sur demande.
 */
object Sauvegardes {
    private val HORODATAGE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    private fun dossier(c: Context) = File(c.noBackupFilesDir, "cartos").apply { mkdirs() }

    /** Écrit une lecture ; le fichier n'apparaît qu'une fois complet. */
    fun enregistrer(c: Context, octets: ByteArray, partie: String): File {
        val nom = "${LocalDateTime.now().format(HORODATAGE)}_$partie.bin"
        val provisoire = File(dossier(c), "$nom.tmp")
        provisoire.writeBytes(octets)
        val fichier = File(dossier(c), nom)
        check(provisoire.renameTo(fichier)) { "Carto non enregistrée" }
        return fichier
    }

    fun liste(c: Context): List<File> =
        dossier(c).listFiles { f -> f.extension == "bin" }.orEmpty().sortedByDescending { it.name }
}
