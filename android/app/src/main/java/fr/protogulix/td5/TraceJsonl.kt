// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Trace (traces/FORMAT.md) écrite au fil de l'eau dans Téléchargements/Td5 : ce
 * qui est enregistré reste lisible même si l'application est arrêtée.
 *
 * Aucune méthode d'écriture ne lève d'exception : [erreur] signale un échec.
 */
class TraceJsonl(context: Context, suffixe: String, port: String, puce: String) : Closeable {
    val nom = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")) +
        "_android_$suffixe.jsonl"
    val uri: Uri
    private val sortie: java.io.OutputStream

    var erreur: String? = null
        private set

    /** Octets écrits. */
    @Volatile var octets = 0L
        private set

    init {
        val valeurs = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, nom)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Td5")
        }
        uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valeurs)
            ?: throw IOException("impossible de créer la trace dans Téléchargements")
        sortie = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("impossible d'écrire la trace")
        ecrire(
            JSONObject().put("meta", true).put("format", "1").put("outil", "td5-android")
                .put("version_outil", versionApplication(context)).put("port", port).put("puce_usb", puce)
                .put("ecu", Saisie.lire(context).ecu ?: JSONObject.NULL),
        )
    }

    @Synchronized
    private fun ecrire(objet: JSONObject) {
        try {
            val ligne = (objet.toString() + "\n").toByteArray()
            sortie.write(ligne)
            octets += ligne.size
        } catch (e: IOException) {
            erreur = e.message ?: "écriture impossible"
        }
    }

    fun echange(tMs: Long, sens: String, hex: String, etiquette: String, code: String = "") {
        val t = OffsetDateTime.ofInstant(Instant.ofEpochMilli(tMs), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
        val objet = JSONObject().put("t", t).put("sens", sens).put("hex", hex).put("etiquette", etiquette)
        if (code.isNotEmpty()) objet.put("code", code)
        ecrire(objet)
    }

    /** Événement de l'application : cordon perdu, reprise, arrêt. */
    fun info(message: String) = echange(System.currentTimeMillis(), "info", "", message)

    override fun close() {
        try {
            sortie.close()
        } catch (e: IOException) {
            erreur = e.message
        }
    }
}
