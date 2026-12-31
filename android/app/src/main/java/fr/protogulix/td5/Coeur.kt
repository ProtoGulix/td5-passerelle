// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

/** Cœur Rust (android/coeur), qui s'appuie sur firmware/td5-protocole. */
object Coeur {
    const val COMPATIBILITE = 0
    const val DEFAUTS = 1
    const val MESURES = 2

    init {
        System.loadLibrary("td5_android")
    }

    /** Appel bloquant. `port` nul : calculateur simulé. */
    external fun executer(mode: Int, port: PortFtdi?, tableCles: ByteArray, retour: Retour): Boolean
}

/** Résultats remontés par le cœur, sur le fil de l'essai. */
abstract class Retour {
    abstract fun ligne(texte: String)
    abstract fun tableau(texte: String)
    abstract fun defauts(texte: String)
    /** Nom de la carto, lu pendant le test du câble. */
    open fun carto(texte: String) = Unit
    abstract fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String)
    abstract fun continuer(): Boolean
}
