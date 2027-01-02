// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/** Cœur Rust (android/coeur), qui s'appuie sur firmware/td5-protocole. */
object Coeur {
    const val COMPATIBILITE = 0
    const val DEFAUTS = 1
    const val MESURES = 2
    /** Lit la partie carburant de la carto (environ 1 min, estimation). */
    const val CARBURANT = 3
    /** Lit toute la mémoire lisible (environ 10 min, estimation). */
    const val SAUVEGARDE = 4
    /** Lit les défauts, les fait garder, les efface puis les relit. */
    const val EFFACEMENT = 5
    /** Une étape de la série de tests : tout le service 21. */
    const val SERIE = 6
    /** Relit les options. */
    const val OPTIONS = 7
    /** Contacteurs en direct, jusqu'à l'arrêt. */
    const val CONTACTEURS = 8
    /** Air mesuré et attendu en direct, jusqu'à l'arrêt. */
    const val AIR = 9
    /** Commande le compte-tours, moteur arrêté. */
    const val COMPTE_TOURS = 10
    /** États des sorties en direct, jusqu'à l'arrêt. */
    const val ORGANES = 11
    /** Tensions des capteurs en direct, jusqu'à l'arrêt. */
    const val CAPTEURS = 12
    /** Temps de charge des injecteurs et temps sous tension, jusqu'à l'arrêt. */
    const val CHARGE = 13
    /** État de l'antidémarrage, en lecture seule, jusqu'à l'arrêt. */
    const val ANTIDEMARRAGE = 14
    /** Plus l'identifiant : force un actionneur jusqu'à l'arrêt demandé. */
    const val MAINTIEN = 1000
    /** Plus le numéro : une impulsion sur un injecteur. */
    const val INJECTEUR = 2000

    init {
        System.loadLibrary("td5_android")
    }

    /**
     * Ouvre une session, déroule `mode`, puis les opérations de [Retour.suivant] sans
     * rouvrir. Appel bloquant, jusqu'à la fin de la session : passer par [Liaison].
     * `port` nul : calculateur simulé.
     */
    external fun executer(mode: Int, port: PortFtdi?, tableCles: ByteArray, retour: Retour): Boolean

    /** Compare une lecture à un fichier .map ; champs séparés par des tabulations. */
    external fun comparer(lecture: ByteArray, map: ByteArray): String?

    /** Somme d'un fichier .map (`total⇥inscrite`), `null` si ce n'en est pas un. */
    external fun controler(map: ByteArray): String?
    external fun extraire(lecture: ByteArray): ByteArray?
}

/** Résultats remontés par le cœur, sur le fil de l'essai. */
abstract class Retour {
    companion object {
        const val RIEN = -1
        const val FERMER = -2
    }

    abstract fun ligne(texte: String)
    abstract fun tableau(texte: String)
    abstract fun defauts(texte: String)
    /** Garde la liste lue avant un effacement ; `false` l'annule. */
    open fun garder(liste: String): Boolean = false
    open fun effacement(texte: String) = Unit
    /** Nom de la carto, lu pendant le test du câble. */
    open fun carto(texte: String) = Unit
    open fun progres(lus: Int, total: Int) = Unit
    /** Mémoire lue en entier : contient le VIN, à ne garder que dans [Sauvegardes]. */
    open fun memoire(octets: ByteArray) = Unit
    abstract fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String)
    abstract fun continuer(): Boolean
    /** Opération suivante sur la même session : un mode, [RIEN] (après une courte attente) ou [FERMER]. */
    open fun suivant(): Int = FERMER
    /** Fin d'une opération. */
    open fun fini(reussi: Boolean) = Unit
    /** Session perdue avant de commencer l'opération : elle est à refaire. */
    open fun rendre() = Unit
    /** Doigt posé sur « Maintenir ». */
    open fun appuye(): Boolean = false
}
