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
    /** Fichier joint par défaut : le seul qui concerne le problème. */
    fun tracesProposees(traces: List<FichierTrace>): List<FichierTrace> {
        val nom = Synthese.fichier(Synthese.session(JournalApp.notes()))
        // La série tient dans le rapport lui-même.
        return traces.filter { it.nom == nom && "_serie" !in it.nom }
    }

    fun composer(context: Context, saisie: Saisie, traces: List<FichierTrace>, simule: Boolean): String {
        val t = StringBuilder()
        fun ligne(l: String = "") {
            t.append(l).append('\n')
        }
        fun rubrique(titre: String) {
            ligne()
            ligne("## $titre")
        }

        val version = versionApplication(context)
        val notes = JournalApp.notes()
        val session = Synthese.session(notes)
        val plantage = Synthese.plantage(JournalApp.lirePlantage(), version, notes, session)
        val description = saisie.description.trim()

        ligne("# Bug : ${description.lineSequence().first().take(80)}")
        ligne()
        ligne(
            "Application $version · ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} · " +
                (if (simule) "mode SIMULÉ (rien ne vient de la voiture)" else "sur la voiture ou le câble") +
                " · " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
        )
        ligne()
        ligne("> $description")

        rubrique("Pour comprendre")
        ligne("Td5 Passerelle : application Android qui dialogue avec le calculateur moteur d'un")
        ligne("Land Rover Td5 par un câble USB. Code : android/ dans github.com/ProtoGulix/td5-passerelle.")

        val vehicule = listOf(
            "Calculateur" to saisie.calculateur, "référence" to saisie.reference,
            "année" to saisie.annee, "modèle" to saisie.modele,
        ).filter { it.second.isNotBlank() }
        val carto = Validation.carto
        val essai = Etape.values().filter { Validation.de(it) != Pas.ATTENTE }
        if (vehicule.isNotEmpty() || carto != null || !simule) {
            rubrique("Véhicule et cordon")
            if (vehicule.isNotEmpty()) ligne(vehicule.joinToString(" · ") { "${it.first} : ${it.second.trim()}" })
            carto?.let { ligne("Carto : ${it.programme} / ${it.carburant} / ${it.homologation} ${it.famille} ${it.moteur}".trim()) }
            if (!simule) {
                val usb = context.getSystemService(UsbManager::class.java)
                val cordons = usb.deviceList.values.joinToString {
                    "%04X:%04X %s".format(it.vendorId, it.productId, if (usb.hasPermission(it)) "autorisé" else "non autorisé")
                }
                val hote = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
                val table = File(context.filesDir, "td5_cle.bin").length() == 0x2_0000L
                ligne(
                    "USB : ${cordons.ifEmpty { "rien de branché" }}" + (if (hote) "" else " · pas d'OTG") +
                        " · table des clés ${if (table) "importée" else "ABSENTE"}",
                )
            }
        }

        Synthese.bilan(session)?.let {
            rubrique("Trajet")
            ligne(it)
        }

        val etapes = Synthese.etapes(session)
        if (etapes.isNotEmpty()) {
            rubrique("Reproduire")
            etapes.forEachIndexed { i, e -> ligne("${i + 1}. $e") }
            Synthese.constat(session)?.let { ligne("Constaté : $it") }
        }

        rubrique("Dernières actions" + (session.firstOrNull()?.let { " (${it.jour})" } ?: ""))
        ligne(Synthese.actions(session).joinToString("\n").ifEmpty { "Aucune." })

        // Tout le journal, pas la seule session : un essai ne doit pas se perdre.
        val essais = Synthese.essais(notes)
        if (essais.isNotEmpty()) {
            rubrique("Essais d'organes et d'injecteurs")
            essais.forEach { ligne(it) }
        }

        if (plantage.isNotEmpty()) {
            rubrique("Erreur")
            plantage.forEach { ligne(it) }
        }
        if (essai.isNotEmpty()) {
            rubrique("Connexion")
            essai.forEach { ligne("${it.libelle} : ${Validation.de(it).name.lowercase()}") }
            if (essai.any { Validation.de(it) == Pas.ECHEC }) ligne(Synthese.traduire(Validation.conseil))
        }
        if (SerieTests.commencee()) {
            val date = SerieTests.date()?.let { " du $it" }.orEmpty()
            rubrique("Série de tests$date (service 21, réponses brutes ; ensuite seuls les changements)")
            ligne(SerieTests.rapport())
        }
        if (Calculateur.erreur.isNotEmpty()) ligne("Lecture de la carto : ${Synthese.traduire(Calculateur.erreur)}")

        Trajet.defauts?.let { defauts ->
            rubrique("Erreurs lues à ${Trajet.heureDefauts}")
            if (defauts.isEmpty()) ligne("Aucun.")
            defauts.forEach { ligne("${it.code} ${it.etat} : ${it.libelle}") }
        }
        if (Trajet.mesures.isNotEmpty()) {
            rubrique("Dernières valeurs")
            ligne(Trajet.mesures.values.joinToString(" · ") { "${it.nom} ${it.valeur} ${it.unite}".trim() })
        }

        // Tout ce qui précède peut contenir du texte libre.
        val entete = Masque.texte(t.toString())
        t.setLength(0)
        // Le fichier de l'opération manque : le dire, plutôt que d'en joindre un autre.
        Synthese.fichier(session)?.takeIf { nom -> traces.none { it.nom == nom } }?.let { nom ->
            rubrique("Échanges de cette opération")
            val present = lireTraces(context).any { it.nom == nom }
            ligne(Masque.texte(nom) + if (present) " : non joint." else " : supprimé ou renommé sur le téléphone.")
        }
        traces.forEach { trace ->
            rubrique("Échanges ${Masque.texte(trace.nom)} (seeds et clés masqués en xx)")
            val lignes = runCatching {
                context.contentResolver.openInputStream(trace.uri)!!.bufferedReader().use { it.readLines() }
            }
            lignes.onSuccess { l -> Masque.abreger(Synthese.condenser(Masque.trace(l)), 100, 300).forEach { ligne(it) } }
                .onFailure { ligne("Fichier illisible : ${it.message}") }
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
