// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Ce que l'utilisateur dit de son véhicule et du problème ; gardé entre deux rapports. */
data class Saisie(
    val calculateur: String = "",
    val reference: String = "",
    val annee: String = "",
    val modele: String = "",
    val description: String = "",
) {
    fun enregistrer(context: Context) {
        preferences(context).edit()
            .putString("calculateur", calculateur).putString("reference", reference)
            .putString("annee", annee).putString("modele", modele)
            .putString("description", description).apply()
    }

    /** Champ `ecu` des traces : la référence de l'étiquette, sinon le type. */
    val ecu: String? get() = Masque.texte(reference.trim().ifEmpty { calculateur }).ifEmpty { null }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("vehicule", Context.MODE_PRIVATE)

        fun lire(context: Context): Saisie {
            val p = preferences(context)
            fun champ(nom: String) = p.getString(nom, "").orEmpty()
            return Saisie(champ("calculateur"), champ("reference"), champ("annee"), champ("modele"), champ("description"))
        }
    }
}

/** Le rapport de problème : un seul fichier texte, montré en entier avant tout partage. */
object Rapport {
    fun composer(context: Context, saisie: Saisie, simule: Boolean): String {
        val version = versionApplication(context)
        val carto = Validation.carto
        var usbEtat = ""
        var table = ""
        if (!simule) {
            val usb = context.getSystemService(UsbManager::class.java)
            val cordons = usb.deviceList.values.joinToString {
                "%04X:%04X %s".format(it.vendorId, it.productId, if (usb.hasPermission(it)) "autorisé" else "non autorisé")
            }
            val hote = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
            usbEtat = cordons.ifEmpty { "rien de branché" } + (if (hote) "" else " · pas d'OTG")
            table = if (File(context.filesDir, "td5_cle.bin").length() == 0x2_0000L) "importée" else "ABSENTE"
        }
        return Gabarit.ecrire(
            saisie.description,
            Gabarit.Contexte(
                application = version,
                telephone = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
                mode = if (simule) "SIMULÉ (rien ne vient de la voiture)" else "sur la voiture ou le câble",
                date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                calculateur = saisie.calculateur,
                reference = saisie.reference,
                annee = saisie.annee,
                modele = saisie.modele,
                carto = carto?.let {
                    "${it.programme} / ${it.carburant} / ${it.homologation} ${it.famille} ${it.moteur}"
                }.orEmpty(),
                usb = usbEtat,
                table = table,
            ),
            JournalApp.notes(),
            Synthese.plantage(JournalApp.lirePlantage(), version),
            Releve.valeurs(),
            if (SerieTests.commencee()) {
                val date = SerieTests.date()?.let { "Dernière écriture : $it. " }.orEmpty()
                "${date}Service 21, réponses brutes ; après la première étape, seuls les changements.\n" +
                    SerieTests.rapport()
            } else {
                ""
            },
            Releve.trames(),
        )
    }

    /** Écrit le rapport dans Téléchargements/Td5, pour le joindre à un message. */
    fun enregistrer(context: Context, texte: String): Uri? = runCatching {
        val nom = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")) + "_rapport.txt"
        val valeurs = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, nom)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Td5")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valeurs)!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write(texte.toByteArray()) }
        uri
    }.getOrNull()
}
