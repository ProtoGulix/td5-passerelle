// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val TAILLE_MAX_JOURNAL = 80_000
private const val LIGNES_GARDEES = 400
private val DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

/**
 * Journal des étapes et dernier plantage, gardés d'un lancement à l'autre pour le
 * rapport de problème. Rien ne sort du téléphone sans un partage demandé.
 */
object JournalApp {
    private var dossier: File? = null
    private var derniere = ""

    private val journal get() = dossier?.let { File(it, "journal.txt") }
    private val plantage get() = dossier?.let { File(it, "plantage.txt") }

    fun ouvrir(context: Context) {
        dossier = context.filesDir
    }

    @Synchronized
    fun noter(texte: String) {
        val f = journal ?: return
        if (texte == derniere) return
        derniere = texte
        // Un journal illisible ne doit rien interrompre.
        runCatching {
            f.appendText("${LocalDateTime.now().format(DATE)}  ${texte.replace('\n', ' ')}\n")
            if (f.length() > TAILLE_MAX_JOURNAL) {
                f.writeText(f.readLines().takeLast(LIGNES_GARDEES).joinToString("\n", postfix = "\n"))
            }
        }
    }

    @Synchronized
    fun lire(): String = runCatching { journal?.readText() }.getOrNull().orEmpty()

    /** Dernier plantage, ou chaîne vide. */
    fun lirePlantage(): String = runCatching { plantage?.readText() }.getOrNull().orEmpty()

    /** Date du dernier plantage, 0 s'il n'y en a pas. */
    fun datePlantage(): Long = plantage?.lastModified() ?: 0L

    fun effacerPlantage() {
        plantage?.delete()
    }

    fun noterPlantage(fil: String, erreur: Throwable, version: String) {
        runCatching {
            plantage?.writeText(
                "${LocalDateTime.now().format(DATE)}, application $version, fil « $fil »\n" +
                    erreur.stackTraceToString().take(12_000),
            )
        }
        noter("✗ Arrêt brutal de l'application : ${erreur.javaClass.simpleName}")
    }
}

/** Garde l'erreur d'un plantage, puis laisse Android arrêter l'application comme d'habitude. */
class Td5Application : Application() {
    override fun onCreate() {
        super.onCreate()
        JournalApp.ouvrir(this)
        val version = versionApplication(this)
        JournalApp.noter("Lancement $version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        val suite = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { fil, erreur ->
            JournalApp.noterPlantage(fil.name, erreur, version)
            suite?.uncaughtException(fil, erreur)
        }
    }
}

fun versionApplication(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
