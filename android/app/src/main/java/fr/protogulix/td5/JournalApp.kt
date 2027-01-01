// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val TAILLE_MAX_JOURNAL = 120_000
private const val LIGNES_GARDEES = 400
private const val PREFIXE_TRACE = "Trace : Téléchargements/Td5/"
private val DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

enum class Qui(val libelle: String) { VOUS("Vous"), APP("App"), CALCULATEUR("Calculateur") }

enum class Etat(val signe: String) { FAIT("✓"), ECHEC("✗"), INFO("·") }

/** Une ligne du journal de l'app. */
data class Note(
    val date: String,
    val qui: Qui,
    val etat: Etat,
    val texte: String,
    val detail: String = "",
    /** Nom du fichier d'échanges, pour le partager depuis la ligne. */
    val fichier: String = "",
) {
    /** Vrai si la toucher montre quelque chose de plus. */
    val ouvrable get() = etat == Etat.ECHEC || detail.isNotEmpty() || fichier.isNotEmpty()
    val jour get() = date.substringBefore(' ')
    val heure get() = date.substringAfter(' ').take(5)

    /** Forme écrite : une ligne, champs séparés par des tabulations. */
    fun ligne(): String {
        fun plat(t: String) = t.replace('\t', ' ').replace("\\", "/").replace("\r", "").replace("\n", "\\n")
        return listOf(date, qui.name, etat.name, plat(texte), plat(detail), plat(fichier)).joinToString("\t")
    }

    companion object {
        /** `null` pour une ligne vide ; une ligne d'une version précédente reste lisible. */
        fun lire(ligne: String): Note? {
            if (ligne.isBlank()) return null
            val c = ligne.split('\t')
            val qui = Qui.values().firstOrNull { it.name == c.getOrNull(1) }
            val etat = Etat.values().firstOrNull { it.name == c.getOrNull(2) }
            if (c.size < 5 || qui == null || etat == null) {
                val morceaux = ligne.split("  ", limit = 2)
                return Note(morceaux[0], Qui.APP, Etat.INFO, morceaux.getOrElse(1) { "" })
            }
            return Note(c[0], qui, etat, c[3], c[4].replace("\\n", "\n"), c.getOrElse(5) { "" })
        }

        /** Texte du journal dans le rapport. */
        fun rapport(notes: List<Note>) = notes.joinToString("\n") { n ->
            val tete = "${n.date}  ${n.qui.libelle.padEnd(11)} ${n.etat.signe} ${n.texte}"
            if (n.detail.isEmpty()) tete else tete + n.detail.lines().joinToString("") { "\n      $it" }
        }

        /** Les notes qui mènent à la `n`-ième : depuis le dernier geste, 8 au plus. */
        fun avant(notes: List<Note>, n: Int): List<Note> {
            var debut = n
            while (debut > 0 && n - debut < 7 && notes[debut].qui != Qui.VOUS) debut--
            return notes.subList(debut, n + 1)
        }

        /** Requête et réponse d'un échange, seeds, clés et VIN masqués. */
        fun trames(envoi: String, recu: String): String {
            val lignes = listOf("tx" to envoi, "rx" to recu).filter { it.second.isNotEmpty() }
            val masquees = Masque.trace(lignes.map { "{\"sens\":\"${it.first}\",\"hex\":\"${it.second}\"}" })
            return lignes.indices.joinToString("\n") { i ->
                lignes[i].first.uppercase() + " " + masquees[i].substringAfter("\"hex\":\"").substringBefore('"')
            }
        }
    }
}

/**
 * Journal de l'app (qui a fait quoi, fait ou non) et dernier plantage, gardés d'un
 * lancement à l'autre. Rien ne sort du téléphone sans un partage demandé.
 */
object JournalApp {
    private var dossier: File? = null
    private var derniere: Note? = null
    private var envoi = ""
    /** Fichier d'échanges en cours, joint aux échecs qui surviennent pendant qu'il s'écrit. */
    @Volatile var fichier = ""
    /** Échecs d'échange déjà notés depuis le dernier geste : un trajet en répète des centaines. */
    private val vus = HashSet<String>()

    /** Change à chaque écriture. */
    @Volatile var version = 0
        private set

    private val journal get() = dossier?.let { File(it, "journal.txt") }
    private val plantage get() = dossier?.let { File(it, "plantage.txt") }

    fun ouvrir(context: Context) {
        dossier = context.filesDir
        Releve.ouvrir(context.filesDir)
    }

    /** Sans `etat`, il vient du signe en tête du texte. */
    @Synchronized
    fun noter(texte: String, qui: Qui = Qui.APP, etat: Etat? = null, detail: String = "") {
        val f = journal ?: return
        val lu = etat ?: Etat.values().firstOrNull { texte.startsWith("${it.signe} ") } ?: Etat.INFO
        var propre = texte.removePrefix("✓ ").removePrefix("✗ ")
        var joint = if (lu == Etat.ECHEC) fichier else ""
        if (propre.startsWith(PREFIXE_TRACE)) {
            joint = propre.removePrefix(PREFIXE_TRACE)
            propre = "Échanges enregistrés"
        }
        val note = Note(LocalDateTime.now().format(DATE), qui, lu, Masque.texte(propre), Masque.texte(detail), joint)
        // Un geste répété se note à chaque fois ; un même message qui boucle, une seule.
        if (qui != Qui.VOUS && note.copy(date = "") == derniere?.copy(date = "")) return
        derniere = note
        // Un journal illisible ne doit rien interrompre.
        runCatching {
            f.appendText(note.ligne() + "\n")
            if (f.length() > TAILLE_MAX_JOURNAL) {
                f.writeText(f.readLines().takeLast(LIGNES_GARDEES).joinToString("\n", postfix = "\n"))
            }
        }
        version++
    }

    /** Action demandée par l'utilisateur. */
    @Synchronized
    fun geste(texte: String) {
        vus.clear()
        noter(texte, Qui.VOUS)
    }

    /** Chaque échange passe ici : tous vont au relevé, seuls les échecs au journal. */
    @Synchronized
    fun echange(sens: String, hex: String, etiquette: String, code: String) {
        Releve.trame(sens, hex, etiquette, code)
        if (sens == "tx") envoi = hex
        if (sens != "erreur" && code.isEmpty()) return
        if (!vus.add(etiquette)) return
        val qui = if (code == "echo_incorrect") Qui.APP else Qui.CALCULATEUR
        noter(etiquette, qui, Etat.ECHEC, Note.trames(envoi, if (sens == "tx") "" else hex))
    }

    @Synchronized
    fun notes(): List<Note> =
        runCatching { journal?.readLines()?.mapNotNull(Note::lire) }.getOrNull().orEmpty()

    /** Dernier plantage, ou chaîne vide. */
    fun lirePlantage(): String = runCatching { plantage?.readText() }.getOrNull().orEmpty()

    /** Date du dernier plantage, 0 s'il n'y en a pas. */
    fun datePlantage(): Long = plantage?.lastModified() ?: 0L

    fun effacerPlantage() {
        plantage?.delete()
    }

    fun noterPlantage(fil: String, erreur: Throwable, version: String) {
        val pile = erreur.stackTraceToString()
        runCatching {
            plantage?.writeText(
                "${LocalDateTime.now().format(DATE)}, application $version, fil « $fil »\n" + pile.take(12_000),
            )
        }
        noter("Arrêt brutal", etat = Etat.ECHEC, detail = pile.lines().take(12).joinToString("\n"))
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
