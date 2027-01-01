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
    /** Fichiers joints par défaut : le dernier trajet, la dernière lecture et le dernier test du câble. */
    fun tracesProposees(traces: List<FichierTrace>): List<FichierTrace> = listOfNotNull(
        traces.firstOrNull { it.genre == "trajet" },
        traces.firstOrNull { it.genre != "trajet" && it.genre != "test" },
        traces.firstOrNull { it.genre == "test" },
    )

    fun composer(context: Context, saisie: Saisie, traces: List<FichierTrace>, simule: Boolean): String {
        val t = StringBuilder()
        fun ligne(l: String = "") {
            t.append(l).append('\n')
        }
        fun rubrique(titre: String) {
            ligne()
            ligne("## $titre")
        }
        fun dit(v: String) = v.trim().ifEmpty { "non indiqué" }

        ligne("# Rapport de problème Td5 Passerelle")
        ligne("Date : ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}")
        ligne("Application : ${versionApplication(context)}")
        ligne("Téléphone : ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        ligne("Mode simulé : ${if (simule) "OUI, rien ne vient de la voiture" else "non"}")

        rubrique("Ce qui s'est passé")
        ligne(dit(saisie.description))

        rubrique("Véhicule (saisi par l'utilisateur)")
        ligne("Calculateur : ${dit(saisie.calculateur)}")
        ligne("Référence de l'étiquette : ${dit(saisie.reference)}")
        ligne("Année : ${dit(saisie.annee)}")
        ligne("Modèle : ${dit(saisie.modele)}")

        rubrique("Cordon et USB")
        val hote = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        ligne("USB hôte (OTG) : ${if (hote) "oui" else "NON"}")
        val usb = context.getSystemService(UsbManager::class.java)
        val appareils = usb.deviceList.values
        if (appareils.isEmpty()) ligne("Aucun périphérique USB branché au moment du rapport.")
        appareils.forEach {
            ligne(
                "%04X:%04X %s %s, accès %s".format(
                    it.vendorId, it.productId, it.manufacturerName.orEmpty(), it.productName.orEmpty(),
                    if (usb.hasPermission(it)) "autorisé" else "non autorisé",
                ),
            )
        }
        val table = File(context.filesDir, "td5_cle.bin")
        ligne("Table des clés : ${if (table.length() == 0x2_0000L) "importée" else "ABSENTE"}")

        rubrique("Dernier test du câble (depuis le lancement ou le dernier débranchement)")
        Etape.values().forEach { ligne("${it.libelle} : ${Validation.de(it).name.lowercase()}") }
        if (Validation.conseil.isNotEmpty()) ligne("Message : ${Validation.conseil}")
        Validation.carto?.let {
            ligne("Carto annoncée : ${it.programme} / ${it.carburant} / ${it.homologation} ${it.famille} ${it.moteur}".trim())
        }
        if (Calculateur.erreur.isNotEmpty()) ligne("Lecture de la carto : ${Calculateur.erreur}")

        Trajet.defauts?.let { defauts ->
            rubrique("Défauts lus à ${Trajet.heureDefauts}")
            if (defauts.isEmpty()) ligne("Aucun.")
            defauts.forEach { ligne("${it.code} ${it.etat} : ${it.libelle}") }
        }
        if (Trajet.mesures.isNotEmpty()) {
            rubrique("Dernières valeurs reçues")
            Trajet.mesures.values.forEach { ligne("${it.nom} : ${it.valeur} ${it.unite}") }
        }

        rubrique("Dernier plantage de l'application")
        ligne(JournalApp.lirePlantage().ifEmpty { "Aucun." }.trimEnd())

        rubrique("Journal de l'application")
        ligne(Note.rapport(JournalApp.notes()).ifEmpty { "Vide." })

        // Tout ce qui précède peut contenir du texte libre.
        val entete = Masque.texte(t.toString())
        t.setLength(0)
        if (traces.isEmpty()) {
            rubrique("Trace")
            ligne("Aucune trace jointe.")
        }
        traces.forEach { trace ->
            rubrique("Trace ${Masque.texte(trace.nom)} (seeds et clés masqués)")
            val lignes = runCatching {
                context.contentResolver.openInputStream(trace.uri)!!.bufferedReader().use { it.readLines() }
            }
            lignes.onSuccess { l -> Masque.abreger(Masque.trace(l)).forEach { ligne(it) } }
                .onFailure { ligne("Trace illisible : ${it.message}") }
        }
        return entete + t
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
