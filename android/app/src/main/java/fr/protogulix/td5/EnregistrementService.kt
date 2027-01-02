// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val ARRETER = "fr.protogulix.td5.ARRETER"
private const val SIMULE = "simule"
private const val CANAL = "enregistrement"
private const val ID_NOTIFICATION = 1
private const val PAUSE_REPRISE_MS = 6000L
private const val LIGNES_JOURNAL = 200

/**
 * Enregistrement continu au premier plan, écran éteint compris. Après une perte
 * de session ou de cordon, il recommence jusqu'à l'arrêt demandé.
 */
class EnregistrementService : Service() {
    private val arret = AtomicBoolean(false)
    @Volatile private var fil: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ARRETER) {
            if (intent != null) JournalApp.geste("Arrêter l'enregistrement")
            arret.set(true)
            if (fil == null) stopSelf()
            return START_NOT_STICKY
        }
        if (fil != null) return START_NOT_STICKY
        val simule = intent.getBooleanExtra(SIMULE, false)
        premierPlan("Démarrage…")
        Trajet.commencer(simule)
        arret.set(false)
        fil = thread(name = "trajet") { enregistrer(simule) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        arret.set(true)
        super.onDestroy()
    }

    private fun premierPlan(texte: String) {
        val gestion = getSystemService(NotificationManager::class.java)
        gestion.createNotificationChannel(
            NotificationChannel(CANAL, "Enregistrement", NotificationManager.IMPORTANCE_LOW),
        )
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(ID_NOTIFICATION, notification(texte), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(ID_NOTIFICATION, notification(texte))
        }
    }

    private fun notification(texte: String): Notification {
        val ouvrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, EnregistrementService::class.java).setAction(ARRETER),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.icone)
            .setContentTitle("Td5 : enregistrement en cours")
            .setContentText(texte)
            .setContentIntent(ouvrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build())
            .build()
    }

    private fun enregistrer(simule: Boolean) {
        // Sans ce verrou, le processeur s'endort écran éteint.
        val verrou = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "td5:trajet")
        verrou.acquire(4 * 60 * 60 * 1000L)
        try {
            val trace = TraceJsonl(
                this,
                "trajet",
                if (simule) "simulateur" else "USB ${Build.MODEL}",
                if (simule) "aucune (simulateur)" else "FTDI 0403:6001",
            )
            trace.use {
                Trajet.traceur = it
                JournalApp.fichier = it.nom
                Trajet.nomTrace = it.nom
                Trajet.trace = it.uri
                Trajet.noter("Trace : Téléchargements/Td5/${it.nom}")
                boucle(simule, it)
                it.info("arrêt de l'enregistrement")
                it.erreur?.let { e -> Trajet.noter("✗ Trace incomplète : $e") }
            }
        } catch (e: Exception) {
            Trajet.noter("✗ ${e.message ?: e.javaClass.simpleName}")
        } finally {
            Trajet.noter("Enregistrement arrêté.")
            JournalApp.noter(Synthese.bilanTrajet(Trajet.dureeS(), Trajet.cycles, Trajet.erreurs, Trajet.sessions))
            JournalApp.fichier = ""
            Trajet.terminer()
            if (verrou.isHeld) verrou.release()
            fil = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun boucle(simule: Boolean, trace: TraceJsonl) {
        val gestion = getSystemService(NotificationManager::class.java)
        var majNotification = 0L
        val retour = object : Retour() {
            override fun ligne(texte: String) {
                Trajet.noter(texte)
                trace.info(texte)
            }

            override fun carto(texte: String) = Validation.recevoirCarto(texte)

            override fun tableau(texte: String) {
                Trajet.recevoirMesures(texte)
                val maintenant = SystemClock.elapsedRealtime()
                if (maintenant - majNotification > 2000) {
                    majNotification = maintenant
                    gestion.notify(ID_NOTIFICATION, notification(texte.lineSequence().first()))
                }
            }

            override fun defauts(texte: String) = Trajet.recevoirDefauts(texte)

            override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) {
                if (code.isNotEmpty()) Trajet.erreurs++
                Trajet.recevoirTrame(sens, hex, etiquette, code)
                trace.echange(tMs, sens, hex, etiquette, code)
                JournalApp.echange(sens, hex, etiquette, code)
            }

            override fun continuer() = !arret.get()
        }
        var dernierMotif = ""
        while (!arret.get()) {
            try {
                val motif = session(simule, retour)
                if (motif != null && motif != dernierMotif) {
                    retour.ligne(motif)
                }
                dernierMotif = motif.orEmpty()
            } catch (e: Exception) {
                retour.ligne("✗ ${e.message ?: e.javaClass.simpleName}")
            }
            if (arret.get()) break
            gestion.notify(ID_NOTIFICATION, notification("Pas de session, nouvel essai…"))
            // Laisse aussi au calculateur le temps de fermer la session précédente.
            val fin = SystemClock.elapsedRealtime() + PAUSE_REPRISE_MS
            while (!arret.get() && SystemClock.elapsedRealtime() < fin) Thread.sleep(200)
        }
    }

    /** Une session, jusqu'à sa perte ou l'arrêt. Renvoie ce qui l'a empêchée, ou `null`. */
    private fun session(simule: Boolean, retour: Retour): String? {
        if (simule) {
            Liaison.executer(Coeur.MESURES, true, ByteArray(0), retour) { null }
            return null
        }
        val usb = getSystemService(UsbManager::class.java)
        val cable: UsbDevice = usb.cable() ?: return "✗ Cordon absent."
        if (!usb.hasPermission(cable)) return "✗ Accès USB à autoriser : ouvrez l'application."
        val cles = File(filesDir, "td5_cle.bin").readBytes()
        val (_, perte) = Liaison.executer(Coeur.MESURES, false, cles, retour) {
            PortFtdi(usb, cable).also { it.configurer() }
        }
        return perte?.let { "✗ Liaison USB perdue : $it" }
    }

    companion object {
        fun demarrer(context: Context, simule: Boolean) = context.startForegroundService(
            Intent(context, EnregistrementService::class.java).putExtra(SIMULE, simule),
        )

        fun arreter(context: Context) {
            context.startService(Intent(context, EnregistrementService::class.java).setAction(ARRETER))
        }
    }
}

fun UsbManager.cable(): UsbDevice? = deviceList.values.firstOrNull {
    it.vendorId == PortFtdi.VID_FTDI && it.productId == PortFtdi.PID_FT232
}
