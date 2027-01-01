// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val DATE_TRAME = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss.SSS")
private val DATE_VALEUR = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

/**
 * Les dernières trames et les dernières valeurs du cœur, pour le rapport. Gardées
 * d'un lancement à l'autre, même après un plantage.
 */
object Releve {
    const val TRAMES = 300
    const val PAR_VALEUR = 5

    private var fichierTrames: File? = null
    private var fichierValeurs: File? = null
    private val trames = ArrayDeque<String>()
    /** Nom → derniers changements (`date`, `valeur`). */
    private val valeurs = sortedMapOf<String, ArrayDeque<Pair<String, String>>>()
    private var ecritesTrames = 0
    private var ecritesValeurs = 0
    private var envoi = ""

    @Synchronized
    fun ouvrir(dossier: File) {
        fichierTrames = File(dossier, "trames.txt")
        fichierValeurs = File(dossier, "valeurs.txt")
        trames.clear()
        valeurs.clear()
        envoi = ""
        runCatching { fichierTrames!!.readLines().forEach(::garderTrame) }
        runCatching {
            fichierValeurs!!.readLines().forEach {
                val c = it.split('\t')
                if (c.size == 3) garderValeur(c[0], c[1], c[2])
            }
        }
        recrireTrames()
        recrireValeurs()
    }

    /** Un échange du cœur ; seeds, clés et VIN masqués avant d'être écrits. */
    @Synchronized
    fun trame(sens: String, hex: String, etiquette: String, code: String, date: LocalDateTime = LocalDateTime.now()) {
        // Des milliers de lignes sans intérêt, et leurs réponses portent la mémoire.
        if (etiquette == "Lecture mémoire" || etiquette.startsWith("réponse de lecture mémoire")) return
        if (sens == "tx") envoi = hex
        fun json(s: String, h: String, c: String) = "{\"sens\":\"$s\",\"hex\":\"$h\",\"code\":\"$c\"}"
        val paire = listOf(json("tx", envoi, ""), json(sens, hex, code))
        val masque = Masque.trace(paire)[1].substringAfter("\"hex\":\"").substringBefore('"')
        val suite = if (code.isEmpty()) "" else " [$code]"
        val ligne = "${date.format(DATE_TRAME)}  ${sens.padEnd(6)} ${masque.ifEmpty { "-" }}  ${Masque.texte(etiquette)}$suite"
            .replace('\n', ' ')
        garderTrame(ligne)
        runCatching { fichierTrames?.appendText(ligne + "\n") }
        if (++ecritesTrames > TRAMES) recrireTrames()
    }

    /** Une valeur du cœur ; seul un changement prend une place. */
    @Synchronized
    fun valeur(nom: String, valeur: String, date: LocalDateTime = LocalDateTime.now()) {
        val n = plat(nom)
        val v = plat(valeur)
        if (valeurs[n]?.lastOrNull()?.second == v) return
        val d = date.format(DATE_VALEUR)
        garderValeur(d, n, v)
        runCatching { fichierValeurs?.appendText("$d\t$n\t$v\n") }
        if (++ecritesValeurs > 1000) recrireValeurs()
    }

    /**
     * Un message du cœur : `type⇥champs`, puis une ligne `nom⇥champs` par valeur.
     */
    fun message(texte: String) {
        val lignes = texte.lineSequence().filter { it.isNotEmpty() }.map { it.split('\t') }.toList()
        val tete = lignes.firstOrNull() ?: return
        val type = tete[0]
        if (lignes.size == 1) return valeur(type, tete.drop(1).joinToString(" "))
        lignes.drop(1).forEach { valeur("$type.${it[0]}", it.drop(1).joinToString(" ")) }
    }

    @Synchronized fun trames(): List<String> = trames.toList()

    /** Une ligne par valeur, par ordre de nom, la plus récente à droite. */
    @Synchronized
    fun valeurs(): List<String> =
        valeurs.map { (nom, v) -> "$nom : " + v.joinToString(" | ") { "${it.first} = ${it.second}" } }

    private fun plat(t: String) = Masque.texte(t.replace('\t', ' ').replace('\n', ' ').trim())

    private fun garderTrame(ligne: String) {
        trames.addLast(ligne)
        while (trames.size > TRAMES) trames.removeFirst()
    }

    private fun garderValeur(date: String, nom: String, valeur: String) {
        val file = valeurs.getOrPut(nom) { ArrayDeque() }
        file.addLast(date to valeur)
        while (file.size > PAR_VALEUR) file.removeFirst()
    }

    private fun recrireTrames() {
        ecritesTrames = 0
        runCatching { fichierTrames?.writeText(trames.joinToString("") { "$it\n" }) }
    }

    private fun recrireValeurs() {
        ecritesValeurs = 0
        runCatching {
            fichierValeurs?.writeText(
                valeurs.entries.joinToString("") { (nom, v) -> v.joinToString("") { "${it.first}\t$nom\t${it.second}\n" } },
            )
        }
    }
}
