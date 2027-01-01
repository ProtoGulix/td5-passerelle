// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Une trace : `horodatage_android_genre[ surnom].jsonl`. */
data class FichierTrace(val uri: Uri, val nom: String, val octets: Long) {
    private val reste get() = nom.substringAfter("_android_").removeSuffix(".jsonl")
    val genre get() = reste.substringBefore(' ')
    val surnom get() = reste.substringAfter(' ', "")
    val date get() = runCatching { LocalDateTime.parse(nom.substringBefore("_android_"), HORODATAGE) }.getOrNull()

    private val automatique: String
        get() {
            val type = when (genre) {
                "trajet" -> "Trajet"
                "defauts" -> "Erreurs"
                "effacement" -> "Effacement erreurs"
                "test" -> "Connexion"
                "serie" -> "Série de tests"
                "options" -> "Options"
                "contacteurs" -> "Contacteurs"
                "air" -> "Air du moteur"
                "comptetours" -> "Test compte-tours"
                "organes" -> "Organes"
                "capteurs" -> "Capteurs"
                "charge" -> "Charge injecteurs"
                "antidemarrage" -> "Antidémarrage"
                "organe" -> "Test d'organe"
                "injecteur" -> "Test injecteur"
                "carto" -> "Lecture carto"
                "sauvegarde" -> "Sauvegarde carto"
                else -> "Trace"
            }
            return date?.let { "$type ${it.format(AFFICHAGE)}" } ?: type
        }

    val titre get() = surnom.ifEmpty { automatique }
    val detail get() = if (surnom.isEmpty()) taille(octets) else "$automatique · ${taille(octets)}"
}

private val HORODATAGE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")
private val AFFICHAGE = DateTimeFormatter.ofPattern("dd/MM HH:mm")

/** Traces écrites par l'application, les plus récentes d'abord. */
fun lireTraces(context: Context): List<FichierTrace> {
    val colonnes = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE)
    val trouvees = mutableListOf<FichierTrace>()
    context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        colonnes,
        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
        arrayOf("%_android_%.jsonl"),
        "${MediaStore.Downloads.DISPLAY_NAME} DESC",
    )?.use { c ->
        while (c.moveToNext()) {
            val nom = c.getString(1) ?: continue
            val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
            trouvees.add(FichierTrace(uri, nom, c.getLong(2)))
        }
    }
    return trouvees
}

/** Ajoute ou change le surnom, en gardant la date et le genre. */
fun renommerTrace(context: Context, trace: FichierTrace, surnom: String): Boolean {
    val propre = surnom.replace(Regex("[\\\\/:*?\"<>|.\\p{Cntrl}]"), " ").trim().take(60)
    val base = trace.nom.substringBefore("_android_") + "_android_" + trace.genre
    val nom = if (propre.isEmpty()) "$base.jsonl" else "$base $propre.jsonl"
    val valeurs = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, nom) }
    return runCatching { context.contentResolver.update(trace.uri, valeurs, null, null) > 0 }.getOrDefault(false)
}
