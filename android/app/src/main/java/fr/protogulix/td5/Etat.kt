// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.net.Uri
import android.os.SystemClock
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val LIGNES_JOURNAL = 200

data class Mesure(val id: String, val nom: String, val valeur: String, val unite: String, val reserve: String)

data class Defaut(val code: String, val etat: String, val libelle: String, val reserve: String)

enum class Pas { ATTENTE, OK, ECHEC }

/** Étapes de la validation du câble, dans l'ordre. */
enum class Etape(val libelle: String) {
    USB("USB hôte (OTG)"),
    CABLE("Câble FTDI détecté"),
    ACCES("Accès USB autorisé"),
    PORT("Port réglé à 10400 bauds"),
    IMPULSION("Impulsion 360 bauds et break"),
    REQUETE("Requête USB"),
    ECHO("Écho K-line (12 V présent)"),
    SESSION("Session ouverte, clé acceptée"),
}

/** Dernier test du câble. */
object Validation {
    private val pas = java.util.concurrent.ConcurrentHashMap<Etape, Pas>()
    @Volatile var dureeRequete = ""
    /** Explication donnée par le cœur quand la session ne s'ouvre pas. */
    @Volatile var conseil = ""

    fun de(etape: Etape) = pas[etape] ?: Pas.ATTENTE
    fun noter(etape: Etape, valeur: Pas = Pas.OK) {
        pas[etape] = valeur
    }

    fun vider() {
        pas.clear()
        dureeRequete = ""
        conseil = ""
    }
}

/** Dernières mesures et derniers défauts reçus, et santé de l'enregistrement. */
object Trajet {
    @Volatile var actif = false
    @Volatile var simule = false
    @Volatile var trace: Uri? = null
    @Volatile var traceur: TraceJsonl? = null

    @Volatile var mesures: Map<String, Mesure> = emptyMap()
    /** `null` tant qu'aucune lecture n'a abouti. */
    @Volatile var defauts: List<Defaut>? = null
    @Volatile var heureDefauts = ""

    @Volatile var cycles = 0
    @Volatile var erreurs = 0
    @Volatile var sessions = 0
    @Volatile var reperes = 0
    @Volatile var derniereMesure = 0L
    @Volatile private var debut = 0L
    @Volatile private var fin = 0L
    @Volatile private var cyclesAvant = 0

    private val lignes = ArrayDeque<String>()

    fun dureeS() = if (debut == 0L) 0L else ((if (actif) SystemClock.elapsedRealtime() else fin) - debut) / 1000

    /** La liaison est bonne si une mesure est arrivée dans les 5 dernières secondes. */
    fun liaison() = actif && derniereMesure > 0 && SystemClock.elapsedRealtime() - derniereMesure < 5000

    fun oublier() {
        mesures = emptyMap()
        defauts = null
    }

    fun commencer(avecSimulateur: Boolean) {
        synchronized(this) { lignes.clear() }
        simule = avecSimulateur
        mesures = emptyMap()
        defauts = null
        cycles = 0
        cyclesAvant = 0
        erreurs = 0
        sessions = 0
        reperes = 0
        derniereMesure = 0
        traceur = null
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
        noter("Repère $reperes")
    }

    fun recevoirMesures(texte: String) {
        val recues = texte.lineSequence().drop(1).mapNotNull { ligne ->
            val c = ligne.split('\t')
            if (c.size < 5) null else Mesure(c[0], c[1], c[2], c[3], c[4])
        }.associateBy { it.id }
        if (recues.isEmpty()) return
        mesures = recues
        // Le cœur repart de 1 à chaque nouvelle session.
        val cycle = texte.substringBefore(',').substringAfter("Cycle ").toIntOrNull() ?: return
        if (cycle == 1) cyclesAvant = cycles
        cycles = cyclesAvant + cycle
        derniereMesure = SystemClock.elapsedRealtime()
    }

    fun recevoirDefauts(texte: String) {
        defauts = texte.lineSequence().mapNotNull { ligne ->
            val c = ligne.split('\t')
            if (c.size < 4) null else Defaut(c[0], c[1], c[2], c[3])
        }.toList()
        heureDefauts = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    @Synchronized fun noter(texte: String) {
        if (texte.startsWith("✓ Session ouverte")) sessions++
        val heure = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        lignes.addLast("$heure $texte")
        while (lignes.size > LIGNES_JOURNAL) lignes.removeFirst()
    }

    @Synchronized fun journal(n: Int): List<String> = lignes.takeLast(n).asReversed()
}
