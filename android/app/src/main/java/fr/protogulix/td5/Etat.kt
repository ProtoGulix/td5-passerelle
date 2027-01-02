// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.net.Uri
import android.os.SystemClock
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val LIGNES_JOURNAL = 1500
private val HEURE = DateTimeFormatter.ofPattern("HH:mm:ss")

data class Mesure(val id: String, val nom: String, val valeur: String, val unite: String, val reserve: String) {
    /** Valeur affichée, avec la virgule. */
    val lisible get() = valeur.replace('.', ',')
}

data class Defaut(val code: String, val etat: String, val libelle: String, val reserve: String)

/** Issue du dernier effacement (Sortie::effacement du cœur). */
data class Effacement(val verdict: String, val avant: Int, val motif: String, val conseil: String = "")

/** Carto annoncée par le calculateur ; `famille` et `moteur` vides si le code est inconnu. */
data class Carto(val programme: String, val carburant: String, val homologation: String, val famille: String, val moteur: String)

enum class Pas { ATTENTE, OK, ECHEC }

/** Étapes de la connexion, dans l'ordre. */
enum class Etape(val libelle: String, val icone: Int) {
    USB("USB du téléphone", R.drawable.ic_phone),
    CABLE("Cordon FTDI détecté", R.drawable.ic_plug),
    ACCES("Accès USB autorisé", R.drawable.ic_lock),
    PORT("Port et impulsion", R.drawable.ic_port),
    ECHO("Écho K-line (12 V)", R.drawable.ic_echo),
    SESSION("Session et clé", R.drawable.ic_key),
    OPTIONS("Options du calculateur", R.drawable.ic_chip),
}

/** Dernière connexion. */
object Validation {
    private val pas = java.util.concurrent.ConcurrentHashMap<Etape, Pas>()
    /** Explication donnée par le cœur quand la session ne s'ouvre pas. */
    @Volatile var conseil = ""
    /** `null` tant qu'aucun test ne l'a lue. */
    @Volatile var carto: Carto? = null

    /** `false` : programme sans profil ou non lu ; `null` : aucune session encore. */
    @Volatile var profil: Boolean? = null

    fun recevoirCarto(texte: String) {
        val c = texte.split('\t')
        if (c.size != 6) return
        profil = c[5] == "1"
        // Nom non lu : on garde le dernier connu à l'écran, sans profil.
        if (c[0].isEmpty() && c[1].isEmpty()) return
        Releve.valeur("carto", texte)
        carto = Carto(c[0], c[1], c[2], c[3], c[4])
    }

    /** Ligne du cœur : le résultat de l'étape des options. */
    fun recevoirLigne(texte: String) {
        if (texte.startsWith("✓ Options du calculateur")) {
            noter(Etape.OPTIONS)
        } else if (texte.startsWith("✗ Options du calculateur")) {
            noter(Etape.OPTIONS, Pas.ECHEC)
        }
    }

    fun de(etape: Etape) = pas[etape] ?: Pas.ATTENTE
    fun noter(etape: Etape, valeur: Pas = Pas.OK) {
        pas[etape] = valeur
    }

    fun vider() {
        pas.clear()
        conseil = ""
        carto = null
        profil = null
        Direct.oublierVin()
    }
}

enum class Genre { EVENEMENT, BON, ERREUR, ALARME, REPERE, VALEURS, TRAME }

/** Une ligne du journal du trajet ; `trame` s'affiche quand on la touche. */
data class Entree(val heure: String, val genre: Genre, val texte: String, val trame: String = "")

/** Dernières mesures et derniers défauts reçus, et santé de l'enregistrement. */
object Trajet {
    @Volatile var actif = false
    @Volatile var simule = false
    @Volatile var trace: Uri? = null
    @Volatile var nomTrace = ""
    @Volatile var traceur: TraceJsonl? = null

    @Volatile var mesures: Map<String, Mesure> = emptyMap()
    /** `null` tant qu'aucune lecture n'a abouti. */
    @Volatile var defauts: List<Defaut>? = null
    @Volatile var heureDefauts = ""
    @Volatile var effacement: Effacement? = null

    @Volatile var cycles = 0
    @Volatile var erreurs = 0
    @Volatile var sessions = 0
    @Volatile var reperes = 0
    @Volatile var derniereMesure = 0L
    @Volatile var version = 0
        private set
    @Volatile private var debut = 0L
    @Volatile private var fin = 0L
    @Volatile private var cyclesAvant = 0
    @Volatile private var dernierEnvoi = ""

    private val lignes = ArrayDeque<Entree>()

    fun dureeS() = if (debut == 0L) 0L else ((if (actif) SystemClock.elapsedRealtime() else fin) - debut) / 1000

    fun duree(): String {
        val s = dureeS()
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    /** La liaison est bonne si une mesure est arrivée dans les 5 dernières secondes. */
    fun liaison() = actif && derniereMesure > 0 && SystemClock.elapsedRealtime() - derniereMesure < 5000

    fun oublier() {
        mesures = emptyMap()
        defauts = null
        effacement = null
        Historique.vider()
    }

    fun commencer(avecSimulateur: Boolean) {
        synchronized(this) {
            lignes.clear()
            version++
        }
        simule = avecSimulateur
        oublier()
        cycles = 0
        cyclesAvant = 0
        erreurs = 0
        sessions = 0
        reperes = 0
        derniereMesure = 0
        traceur = null
        nomTrace = ""
        debut = SystemClock.elapsedRealtime()
        actif = true
    }

    fun terminer() {
        fin = SystemClock.elapsedRealtime()
        traceur = null
        actif = false
    }

    fun repere() {
        val trace = traceur ?: return
        reperes++
        trace.info("repère $reperes")
        ajouter(Genre.REPERE, "Repère $reperes")
    }

    fun recevoirMesures(texte: String) {
        val recues = texte.lineSequence().drop(1).mapNotNull { ligne ->
            val c = ligne.split('\t')
            if (c.size < 5) null else Mesure(c[0], c[1], c[2], c[3], c[4])
        }.associateBy { it.id }
        if (recues.isEmpty()) return
        mesures = recues
        recues.values.forEach { Releve.valeur("${it.nom} (${it.unite})", it.valeur) }
        Historique.recevoir(SystemClock.elapsedRealtime(), recues)
        // Le cœur repart de 1 à chaque nouvelle session.
        val cycle = texte.substringBefore(',').substringAfter("Cycle ").toIntOrNull() ?: return
        if (cycle == 1) cyclesAvant = cycles
        cycles = cyclesAvant + cycle
        derniereMesure = SystemClock.elapsedRealtime()
        val resume = listOf("regime", "vitesse", "liquide", "batterie")
            .mapNotNull { recues[it] }
            .joinToString(" · ") { "${it.lisible} ${it.unite}" }
        if (resume.isNotEmpty()) ajouter(Genre.VALEURS, resume)
    }

    fun recevoirDefauts(texte: String) {
        defauts = texte.lineSequence().mapNotNull { ligne ->
            val c = ligne.split('\t')
            if (c.size < 4) null else Defaut(c[0], c[1], c[2], c[3])
        }.toList()
        heureDefauts = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        Releve.valeur("erreurs", defauts.orEmpty().joinToString(" ; ") { "${it.code} ${it.etat} ${it.libelle}" }.ifEmpty { "aucune" })
    }

    fun recevoirEffacement(texte: String) {
        Releve.valeur("effacement", texte)
        val c = texte.split('\t')
        if (c.size >= 3) effacement = Effacement(c[0], c[1].toIntOrNull() ?: 0, c[2], c.getOrElse(3) { "" })
    }

    /** Message du cœur ou de l'application. */
    fun noter(texte: String) {
        if (texte.startsWith("✓ Session ouverte")) sessions++
        // Les échecs de lecture sont déjà notés, en clair, d'après la trace.
        if (texte.startsWith("02 21 ")) return
        JournalApp.noter(texte)
        val genre = when {
            texte.startsWith("✓") -> Genre.BON
            texte.startsWith("✗") -> Genre.ERREUR
            else -> Genre.EVENEMENT
        }
        ajouter(genre, texte.removePrefix("✓ ").removePrefix("✗ "))
    }

    /** Une ligne de la trace : trame brute, et version en clair pour les échecs. */
    fun recevoirTrame(sens: String, hex: String, etiquette: String, code: String) {
        if (sens == "tx") dernierEnvoi = hex
        if (hex.isNotEmpty()) ajouter(Genre.TRAME, "${sens.uppercase().take(3)}  $hex")
        if (sens == "erreur" || code.isNotEmpty()) {
            val motif = etiquette.substringBefore(" (")
            val quoi = etiquette.substringAfter(" (", "").removeSuffix(")").removePrefix("Lecture ")
                .replaceFirstChar { it.uppercase() }
            val clair = if (quoi.isEmpty()) motif else "$quoi : $motif"
            ajouter(Genre.ERREUR, clair, "TX $dernierEnvoi · " + if (hex.isEmpty()) "rien reçu" else "reçu $hex")
        }
    }

    @Synchronized fun ajouter(genre: Genre, texte: String, trame: String = "") {
        lignes.addLast(Entree(LocalTime.now().format(HEURE), genre, texte, trame))
        while (lignes.size > LIGNES_JOURNAL) lignes.removeFirst()
        version++
    }

    @Synchronized fun journal(garder: (Genre) -> Boolean): List<Entree> = lignes.filter { garder(it.genre) }
}

/** Seuils d'alarme choisis par l'utilisateur ; aucun par défaut. */
data class Seuils(val liquideMax: Float?, val batterieMin: Float?) {
    fun depasse(m: Mesure?): String? {
        val v = m?.valeur?.toFloatOrNull() ?: return null
        return when {
            m.id == "liquide" && liquideMax != null && v > liquideMax -> "TROP CHAUD"
            m.id == "batterie" && batterieMin != null && v < batterieMin -> "BASSE"
            else -> null
        }
    }
}
