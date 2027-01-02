// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns

/**
 * Présente une trace comme un fichier texte : beaucoup d'applications refusent le `.jsonl`.
 * Rien n'est recopié, la trace est lue sur place, en lecture seule.
 */
class PartageTexte : ContentProvider() {
    companion object {
        fun uri(context: Context, trace: FichierTrace): Uri = Uri.Builder()
            .scheme("content")
            .authority("${context.packageName}.partage")
            .appendPath(ContentUris.parseId(trace.uri).toString())
            .appendPath(trace.nom.removeSuffix(".jsonl") + ".txt")
            .build()
    }

    private fun ouvrir(uri: Uri): ParcelFileDescriptor? {
        val source = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, uri.pathSegments[0].toLong())
        return context?.contentResolver?.openFileDescriptor(source, "r")
    }

    override fun onCreate() = true

    override fun getType(uri: Uri) = "text/plain"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, tri: String?): Cursor {
        val colonnes = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val valeurs = colonnes.map { colonne ->
            when (colonne) {
                OpenableColumns.DISPLAY_NAME -> uri.lastPathSegment
                OpenableColumns.SIZE -> ouvrir(uri)?.use { it.statSize }
                else -> null
            }
        }
        return MatrixCursor(colonnes, 1).apply { addRow(valeurs) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        require(mode == "r") { "lecture seule" }
        return ouvrir(uri)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
