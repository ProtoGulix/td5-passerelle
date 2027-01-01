// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException

/**
 * Câble KKL à puce FTDI FT232R, piloté par les API USB hôte d'Android.
 *
 * Requêtes de contrôle et calcul du diviseur d'après pyftdi (BSD-3-Clause,
 * Emmanuel Blot), réécrits ici : aucun code repris.
 *
 * Les méthodes appelées par le cœur Rust (ecrire, lire, vider, ligneBasse,
 * impulsionParOctet) ne lèvent pas d'exception : après une perte de liaison,
 * elles n'envoient et ne reçoivent plus rien.
 */
class PortFtdi(manager: UsbManager, device: UsbDevice) : Closeable {
    private val connexion: UsbDeviceConnection
    private val iface: UsbInterface = device.getInterface(0)
    private val entree: UsbEndpoint
    private val sortie: UsbEndpoint
    private val recus = ArrayDeque<Byte>()
    private var parOctet = false

    /** Message de la première erreur USB, ou `null`. */
    var erreur: String? = null
        private set

    init {
        val points = (0 until iface.endpointCount).map { iface.getEndpoint(it) }
            .filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
        entree = points.firstOrNull { it.direction == UsbConstants.USB_DIR_IN }
            ?: throw IOException("point d'entrée USB absent")
        sortie = points.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
            ?: throw IOException("point de sortie USB absent")
        connexion = manager.openDevice(device) ?: throw IOException("ouverture du périphérique refusée")
        if (!connexion.claimInterface(iface, true)) {
            connexion.close()
            throw IOException("interface USB occupée par une autre application")
        }
    }

    private fun controle(requete: Int, valeur: Int, index: Int = INTERFACE_A) {
        val r = connexion.controlTransfer(TYPE_VENDEUR_SORTIE, requete, valeur, index, null, 0, DELAI_USB_MS)
        if (r < 0) throw IOException("requête USB $requete refusée")
    }

    fun reinitialiser() = controle(REQ_RESET, 0)
    fun latence(ms: Int) = controle(REQ_LATENCE, ms)
    fun format8N1() = controle(REQ_DONNEES, BITS_8N1)
    fun sansControleDeFlux() = controle(REQ_FLUX, 0)

    /** DTR et RTS actifs, comme pyserial à l'ouverture sur PC. */
    fun dtrRts() {
        controle(REQ_MODEM, 0x0101)
        controle(REQ_MODEM, 0x0202)
    }

    fun debit(bauds: Int) {
        val (valeur, index) = diviseur(bauds)
        controle(REQ_DEBIT, valeur, index)
    }

    fun breakActif(actif: Boolean) = controle(REQ_DONNEES, if (actif) BITS_8N1 or BIT_BREAK else BITS_8N1)

    fun configurer() {
        reinitialiser()
        format8N1()
        sansControleDeFlux()
        dtrRts()
        debit(DEBIT_KLINE)
        latence(LATENCE_MS)
        purger()
    }

    private fun purger() {
        controle(REQ_RESET, PURGE_RX)
        controle(REQ_RESET, PURGE_TX)
        recus.clear()
    }

    private fun emettre(octets: ByteArray) {
        val n = connexion.bulkTransfer(sortie, octets, octets.size, DELAI_USB_MS)
        if (n != octets.size) throw IOException("écriture USB incomplète")
    }

    /** Octets reçus dans le délai ; chaque paquet FTDI commence par 2 octets d'état. */
    private fun recevoir(max: Int, delaiMs: Long): ByteArray {
        val fin = SystemClock.elapsedRealtime() + delaiMs
        val tampon = ByteArray(512)
        val taillePaquet = entree.maxPacketSize
        while (recus.isEmpty() && SystemClock.elapsedRealtime() < fin) {
            val n = connexion.bulkTransfer(entree, tampon, tampon.size, DELAI_PAQUET_MS)
            var debut = 0
            while (debut < n) {
                val finPaquet = minOf(debut + taillePaquet, n)
                for (i in debut + 2 until finPaquet) recus.addLast(tampon[i])
                debut += taillePaquet
            }
        }
        return ByteArray(minOf(max, recus.size)) { recus.removeFirst() }
    }

    private inline fun <T> proteger(defaut: T, action: () -> T): T {
        if (erreur != null) return defaut
        return try {
            action()
        } catch (e: Exception) {
            erreur = e.message ?: e.javaClass.simpleName
            defaut
        }
    }

    fun ecrire(octets: ByteArray) = proteger(Unit) { emettre(octets) }

    fun lire(max: Int): ByteArray = proteger(ByteArray(0)) { recevoir(max, DELAI_REPONSE_MS) }

    fun vider() = proteger(Unit) { purger() }

    fun impulsionParOctet(actif: Boolean) {
        parOctet = actif
    }

    /**
     * En mode « octet », la ligne basse est un octet 0x00 à 360 bauds (9 bits bas,
     * 25 ms) : sa durée est tenue par la puce et non par le téléphone.
     */
    fun ligneBasse(basse: Boolean) = proteger(Unit) {
        when {
            !parOctet -> breakActif(basse)
            basse -> {
                debit(DEBIT_IMPULSION)
                emettre(byteArrayOf(0))
            }
            else -> {
                // Fin du bit de stop avant de revenir au débit de la K-line.
                SystemClock.sleep(4)
                debit(DEBIT_KLINE)
            }
        }
    }

    override fun close() {
        connexion.releaseInterface(iface)
        connexion.close()
    }

    companion object {
        const val VID_FTDI = 0x0403
        const val PID_FT232 = 0x6001
        const val DEBIT_KLINE = 10400
        const val DEBIT_IMPULSION = 360
        const val LATENCE_MS = 2
        private const val TYPE_VENDEUR_SORTIE = 0x40
        private const val REQ_RESET = 0
        private const val REQ_MODEM = 1
        private const val REQ_FLUX = 2
        private const val REQ_DEBIT = 3
        private const val REQ_DONNEES = 4
        private const val REQ_LATENCE = 9
        private const val PURGE_RX = 1
        private const val PURGE_TX = 2
        private const val BITS_8N1 = 8
        private const val BIT_BREAK = 1 shl 14
        private const val INTERFACE_A = 1
        private const val DELAI_USB_MS = 500
        private const val DELAI_PAQUET_MS = 20
        private const val DELAI_REPONSE_MS = 200L

        /** Diviseur d'une horloge de 3 MHz, au huitième près : (wValue, wIndex). */
        fun diviseur(bauds: Int): Pair<Int, Int> {
            val huitiemes = (24_000_000 + bauds / 2) / bauds
            val fraction = intArrayOf(0, 3, 2, 4, 1, 5, 6, 7)[huitiemes and 7]
            val d = (huitiemes shr 3) or (fraction shl 14)
            return (d and 0xFFFF) to (d shr 16)
        }
    }
}
