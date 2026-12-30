// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class FichierTrace(val uri: Uri, val titre: String, val detail: String)

private val HORODATAGE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")
private val AFFICHAGE = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.FRANCE)

/** Traces écrites par l'application, les plus récentes d'abord. */
fun lireTraces(context: Context, max: Int = 30): List<FichierTrace> {
    val colonnes = arrayOf(
        MediaStore.Downloads._ID,
        MediaStore.Downloads.DISPLAY_NAME,
        MediaStore.Downloads.SIZE,
    )
    val trouvees = mutableListOf<FichierTrace>()
    context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        colonnes,
        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
        arrayOf("%_android_%.jsonl"),
        "${MediaStore.Downloads.DISPLAY_NAME} DESC",
    )?.use { c ->
        while (c.moveToNext() && trouvees.size < max) {
            val nom = c.getString(1) ?: continue
            val genre = when (nom.substringAfter("_android_").substringBefore('.').substringBefore(' ')) {
                "trajet" -> "Trajet"
                "defauts" -> "Défauts"
                "test" -> "Test du câble"
                else -> "Trace"
            }
            val date = runCatching {
                LocalDateTime.parse(nom.substringBefore("_android_"), HORODATAGE).format(AFFICHAGE)
            }.getOrDefault(nom)
            val octets = c.getLong(2)
            val taille = if (octets < 1_000_000) "${(octets + 999) / 1000} ko" else "%.1f Mo".format(octets / 1e6)
            trouvees.add(
                FichierTrace(
                    ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)),
                    "$genre, $date",
                    taille,
                ),
            )
        }
    }
    return trouvees
}
