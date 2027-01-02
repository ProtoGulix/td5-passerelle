// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

private const val ATTENTE_MS = 100L

/**
 * La session avec le calculateur, unique et partagée par les pages et
 * l'enregistrement. La première opération l'ouvre ; elle reste ouverte tant que
 * l'application est à l'écran ou qu'un trajet s'enregistre. Le cœur l'entretient
 * et la rend s'il ne reçoit plus de réponse : l'opération suivante la rouvre.
 */
object Liaison {
    /** L'écran de l'application est affiché. */
    @Volatile var visible = false

    private class Operation(val mode: Int, val retour: Retour) {
        @Volatile var reussi = false
        @Volatile var erreur: String? = null
        val faite = CountDownLatch(1)
        fun conclure(ok: Boolean, perte: String?) {
            reussi = ok
            erreur = perte
            faite.countDown()
        }
    }

    private class Session(val simule: Boolean, val port: PortFtdi?) {
        lateinit var fil: Thread
        var attente: Operation? = null
        @Volatile var courante: Operation? = null
        @Volatile var couper = false
        /** N'accepte plus d'opération. */
        var sortante = false
    }

    private val verrou = Object()
    private var session: Session? = null

    /** Une session de ce genre est ouverte : inutile d'ouvrir le port. */
    fun ouverte(simule: Boolean) = synchronized(verrou) {
        session.let { it != null && !it.sortante && it.simule == simule }
    }

    /**
     * Déroule `mode` sur la session, en l'ouvrant au besoin avec le port rendu par
     * `ouvrir` (nul : simulateur). Bloquant. Rend le résultat et, le cas échéant,
     * l'erreur USB.
     */
    @Synchronized
    fun executer(mode: Int, simule: Boolean, cles: ByteArray, retour: Retour, ouvrir: () -> PortFtdi?): Pair<Boolean, String?> {
        val operation = Operation(mode, retour)
        val confiee = synchronized(verrou) {
            val s = session
            if (s != null && !s.sortante && s.simule == simule) {
                s.attente = operation
                verrou.notifyAll()
                true
            } else {
                false
            }
        }
        if (!confiee) demarrer(operation, simule, cles, ouvrir)
        operation.faite.await()
        // La session a fini avant de prendre l'opération : on en ouvre une.
        if (confiee && operation.erreur == REPRENDRE) {
            val reprise = Operation(mode, retour)
            demarrer(reprise, simule, cles, ouvrir)
            reprise.faite.await()
            return reprise.reussi to reprise.erreur
        }
        return operation.reussi to operation.erreur
    }

    /** Ferme la session et attend que le port soit libre. */
    fun fermer() {
        val s = synchronized(verrou) {
            session?.also {
                it.couper = true
                verrou.notifyAll()
            }
        }
        s?.fil?.join()
    }

    /** Comme [fermer], sans attendre (fil de l'interface). */
    fun couper() = synchronized(verrou) {
        session?.couper = true
        verrou.notifyAll()
    }

    private const val REPRENDRE = "reprendre"

    private fun demarrer(premiere: Operation, simule: Boolean, cles: ByteArray, ouvrir: () -> PortFtdi?) {
        fermer()
        val s = Session(simule, ouvrir())
        s.courante = premiere
        synchronized(verrou) { session = s }
        s.fil = thread(name = "liaison") {
            var reussi = false
            var panne: String? = null
            try {
                reussi = Coeur.executer(premiere.mode, s.port, cles, relais(s))
            } catch (e: Exception) {
                panne = e.message ?: e.javaClass.simpleName
            } finally {
                val perte = s.port?.erreur ?: panne
                runCatching { s.port?.close() }
                synchronized(verrou) {
                    s.sortante = true
                    s.courante?.conclure(reussi && s.courante === premiere, perte)
                    s.courante = null
                    s.attente?.conclure(false, REPRENDRE)
                    s.attente = null
                }
                JournalApp.noter("Session fermée")
            }
        }
    }

    /** Remet chaque résultat du cœur à l'opération en cours. */
    private fun relais(s: Session) = object : Retour() {
        private val cible get() = s.courante?.retour

        override fun ligne(texte: String) {
            cible?.ligne(texte) ?: Trajet.noter(texte)
        }

        override fun tableau(texte: String) {
            cible?.tableau(texte)
        }

        override fun defauts(texte: String) {
            cible?.defauts(texte)
        }

        override fun garder(liste: String) = cible?.garder(liste) ?: false

        override fun effacement(texte: String) {
            cible?.effacement(texte)
        }

        override fun carto(texte: String) {
            cible?.carto(texte)
        }

        override fun progres(lus: Int, total: Int) {
            cible?.progres(lus, total)
        }

        override fun memoire(octets: ByteArray) {
            cible?.memoire(octets)
        }

        override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) {
            cible?.trace(tMs, sens, hex, etiquette, code) ?: JournalApp.echange(sens, hex, etiquette, code)
        }

        override fun continuer() = !s.couper && cible?.continuer() != false

        override fun appuye() = cible?.appuye() == true

        override fun fini(reussi: Boolean) {
            s.courante?.conclure(reussi, s.port?.erreur)
            s.courante = null
        }

        override fun rendre() {
            s.courante?.conclure(false, REPRENDRE)
            s.courante = null
        }

        override fun suivant(): Int = synchronized(verrou) {
            if (s.attente == null && !s.couper) verrou.wait(ATTENTE_MS)
            val operation = s.attente
            when {
                s.couper || s.port?.erreur != null || (operation == null && !visible && !Trajet.actif) -> {
                    s.sortante = true
                    FERMER
                }
                operation != null -> {
                    s.attente = null
                    s.courante = operation
                    operation.mode
                }
                else -> RIEN
            }
        }
    }
}
