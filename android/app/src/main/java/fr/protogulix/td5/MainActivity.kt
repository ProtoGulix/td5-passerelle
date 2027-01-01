// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val ACTION_PERMISSION = "fr.protogulix.td5.PERMISSION_USB"
private const val DEMANDE_CLE = 1
private const val VID_CH340 = 0x1A86
private const val TAILLE_TABLE_CLES = 0x10000 * 2

class MainActivity : Activity() {
    private lateinit var usb: UsbManager
    private lateinit var etatCable: TextView
    private lateinit var etatCle: TextView
    private lateinit var tableau: TextView
    private lateinit var journal: TextView
    private lateinit var simulateur: CheckBox
    private lateinit var actions: List<Button>
    private lateinit var arreter: Button
    private lateinit var trajet: Button
    private lateinit var partager: Button

    private val arret = AtomicBoolean(false)
    private var enCours = false
    private var derniereTrace: Uri? = null

    private val fichierCles get() = File(filesDir, "td5_cle.bin")

    private val minuterie = Handler(Looper.getMainLooper())
    private var trajetAffiche = false
    private val rafraichir = object : Runnable {
        override fun run() {
            afficherTrajet()
            minuterie.postDelayed(this, 500)
        }
    }

    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = afficherCable()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(UsbManager::class.java)
        construireEcran()
        val filtre = IntentFilter(ACTION_PERMISSION).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(recepteur, filtre, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(recepteur, filtre)
        }
        afficherCle()
    }

    override fun onResume() {
        super.onResume()
        afficherCable()
        minuterie.post(rafraichir)
    }

    override fun onPause() {
        minuterie.removeCallbacks(rafraichir)
        super.onPause()
    }

    override fun onDestroy() {
        arret.set(true)
        unregisterReceiver(recepteur)
        super.onDestroy()
    }

    // --- Écran ---

    private fun construireEcran() {
        val marge = (16 * resources.displayMetrics.density).toInt()
        val colonne = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(marge, marge, marge, marge)
        }
        fun <T : View> ajouter(vue: T): T = vue.also { colonne.addView(it) }
        fun texte(taille: Float = 15f) = ajouter(TextView(this).apply {
            textSize = taille
            setPadding(0, marge / 2, 0, marge / 2)
            setTextIsSelectable(true)
        })
        fun bouton(libelle: String, action: () -> Unit) = Button(this).apply {
            text = libelle
            isAllCaps = false
            setOnClickListener { action() }
        }.also {
            val place = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            place.topMargin = marge / 2
            colonne.addView(it, place)
        }

        etatCable = texte(17f)
        val autoriser = bouton("Autoriser le câble") { demanderPermission() }
        etatCle = texte()
        val importer = bouton("Importer la table des clés") { choisirCle() }
        simulateur = ajouter(CheckBox(this).apply { text = "Calculateur simulé (sans câble)" })
        trajet = bouton("Démarrer l'enregistrement du trajet") { basculerTrajet() }
        val test = bouton("Test de compatibilité") { lancer(Coeur.COMPATIBILITE) }
        val defauts = bouton("Lire les défauts") { lancer(Coeur.DEFAUTS) }
        arreter = bouton("Arrêter l'essai") { arret.set(true) }.apply { isEnabled = false }
        partager = bouton("Partager la dernière trace") { partagerTrace() }.apply { isEnabled = false }
        actions = listOf(autoriser, importer, test, defauts)
        tableau = texte().apply { typeface = Typeface.MONOSPACE }
        journal = texte(13f).apply { typeface = Typeface.MONOSPACE }

        // fitsSystemWindows remplace la marge de la vue qui le porte : il va sur le
        // défilement, pas sur la colonne.
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(colonne)
        })
    }

    private fun noter(texte: String) = runOnUiThread { journal.append("$texte\n") }

    // --- Câble ---

    private fun cable(): UsbDevice? = usb.cable()

    private fun afficherCable() {
        val cable = cable()
        etatCable.text = when {
            !packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) ->
                "✗ Ce téléphone ne gère pas l'USB hôte (OTG)."
            cable != null -> {
                val droit = if (usb.hasPermission(cable)) "autorisé" else "à autoriser"
                "✓ Câble FTDI détecté (${identifiant(cable)}), $droit"
            }
            usb.deviceList.values.any { it.vendorId == VID_CH340 } ->
                "✗ Câble à puce CH340 détecté : il faut un câble FTDI FT232R."
            usb.deviceList.isNotEmpty() ->
                "✗ Périphérique USB non reconnu : " + usb.deviceList.values.joinToString { identifiant(it) }
            else -> "Aucun câble détecté. Branchez-le avec l'adaptateur OTG."
        }
    }

    private fun identifiant(d: UsbDevice) = "%04X:%04X".format(d.vendorId, d.productId)

    private fun demanderPermission() {
        val cable = cable() ?: return afficherCable()
        if (usb.hasPermission(cable)) return afficherCable()
        val drapeaux = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val retour = Intent(ACTION_PERMISSION).setPackage(packageName)
        usb.requestPermission(cable, PendingIntent.getBroadcast(this, 0, retour, drapeaux))
    }

    // --- Clé ---

    private fun afficherCle() {
        etatCle.text = if (fichierCles.length() == TAILLE_TABLE_CLES.toLong()) {
            "✓ Table des clés importée"
        } else {
            "Table des clés absente (nécessaire sur le véhicule, voir android/README.md)"
        }
    }

    private fun choisirCle() {
        val intention = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        startActivityForResult(intention, DEMANDE_CLE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val source = data?.data
        if (requestCode != DEMANDE_CLE || resultCode != RESULT_OK || source == null) return
        val octets = contentResolver.openInputStream(source)?.use { it.readNBytesCompat(TAILLE_TABLE_CLES + 1) }
        if (octets?.size == TAILLE_TABLE_CLES) {
            fichierCles.writeBytes(octets)
        } else {
            noter("✗ Ce fichier n'est pas une table des clés (taille incorrecte).")
        }
        afficherCle()
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val sortie = java.io.ByteArrayOutputStream()
        val tampon = ByteArray(8192)
        while (sortie.size() < max) {
            val n = read(tampon, 0, minOf(tampon.size, max - sortie.size()))
            if (n < 0) break
            sortie.write(tampon, 0, n)
        }
        return sortie.toByteArray()
    }

    // --- Trajet ---

    private fun basculerTrajet() {
        if (Trajet.actif) return EnregistrementService.arreter(this)
        val simule = simulateur.isChecked
        if (!simule) {
            val cable = cable() ?: return noter("✗ Aucun câble FTDI 0403:6001 détecté.")
            if (!usb.hasPermission(cable)) return demanderPermission()
            if (fichierCles.length() != TAILLE_TABLE_CLES.toLong()) {
                return noter("✗ Importez d'abord la table des clés.")
            }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        EnregistrementService.demarrer(this, simule)
    }

    private fun afficherTrajet() {
        val actif = Trajet.actif
        if (!actif && !trajetAffiche) return
        if (enCours) return
        trajet.text = if (actif) "Arrêter l'enregistrement" else "Démarrer l'enregistrement du trajet"
        actions.forEach { it.isEnabled = !actif }
        simulateur.isEnabled = !actif
        tableau.text = Trajet.tableau
        // Les dernières lignes d'abord : elles restent visibles sous le tableau.
        journal.text = Trajet.journal().lines().asReversed().joinToString("\n")
        derniereTrace = Trajet.trace
        partager.isEnabled = !actif && derniereTrace != null
        trajetAffiche = actif
    }

    // --- Essais ---

    private fun occupe(valeur: Boolean) {
        enCours = valeur
        actions.forEach { it.isEnabled = !valeur }
        trajet.isEnabled = !valeur
        simulateur.isEnabled = !valeur
        arreter.isEnabled = valeur
        partager.isEnabled = !valeur && derniereTrace != null
        if (valeur) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun lancer(mode: Int) {
        if (enCours || Trajet.actif) return
        val simule = simulateur.isChecked
        journal.text = ""
        tableau.text = ""
        arret.set(false)
        occupe(true)
        thread(name = "essai") {
            try {
                essai(mode, simule)
            } catch (e: Exception) {
                noter("✗ ${e.message ?: e.javaClass.simpleName}")
            } finally {
                runOnUiThread { occupe(false) }
            }
        }
    }

    private fun essai(mode: Int, simule: Boolean) {
        val test = mode == Coeur.COMPATIBILITE
        if (test) {
            noter("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        }
        if (simule) {
            noter("Calculateur simulé : ne teste ni le câble ni le véhicule.")
            if (mode == Coeur.DEFAUTS) noter("Le simulateur refuse la lecture des défauts (normal).")
            executer(mode, null, "simulateur", "aucune (simulateur)")
            return
        }

        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            return noter("✗ USB hôte (OTG) absent sur ce téléphone.")
        }
        if (test) noter("✓ USB hôte (OTG)")
        val cable = cable() ?: return noter("✗ Aucun câble FTDI 0403:6001 détecté.")
        if (test) noter("✓ Câble détecté : ${identifiant(cable)} ${cable.productName.orEmpty()}")
        if (!usb.hasPermission(cable)) return noter("✗ Touchez « Autoriser le câble », puis recommencez.")
        if (test) noter("✓ Accès USB autorisé")

        PortFtdi(usb, cable).use { port ->
            port.configurer()
            if (test) {
                noter("✓ Port ouvert et réglé à ${PortFtdi.DEBIT_KLINE} bauds")
                port.debit(PortFtdi.DEBIT_IMPULSION)
                port.debit(PortFtdi.DEBIT_KLINE)
                noter("✓ Débit d'impulsion (${PortFtdi.DEBIT_IMPULSION} bauds) accepté")
                port.breakActif(true)
                port.breakActif(false)
                noter("✓ Break accepté")
                noter("Durée d'une requête USB : %.1f ms".format(dureeRequete(port)))
            }
            if (fichierCles.length() != TAILLE_TABLE_CLES.toLong()) {
                noter("✗ Importez la table des clés pour dialoguer avec le calculateur.")
                return
            }
            if (test) noter("Dialogue avec le calculateur (contact mis)…")
            executer(mode, port, "USB ${Build.MODEL}", "FTDI ${identifiant(cable)}")
            port.erreur?.let { noter("✗ Liaison USB perdue : $it") }
        }
    }

    private fun dureeRequete(port: PortFtdi): Double {
        val debut = SystemClock.elapsedRealtimeNanos()
        repeat(20) { port.latence(PortFtdi.LATENCE_MS) }
        return (SystemClock.elapsedRealtimeNanos() - debut) / 20 / 1e6
    }

    private fun executer(mode: Int, port: PortFtdi?, nomPort: String, puce: String) {
        val suffixe = listOf("test", "defauts")[mode]
        val cles = if (port == null) ByteArray(0) else fichierCles.readBytes()
        TraceJsonl(this, suffixe, nomPort, puce).use { fichier ->
            val retour = object : Retour() {
                override fun ligne(texte: String) {
                    noter(texte)
                }

                override fun tableau(texte: String) {
                    runOnUiThread { this@MainActivity.tableau.text = texte }
                }

                override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) =
                    fichier.echange(tMs, sens, hex, etiquette, code)

                override fun continuer() = !arret.get()
            }
            val reussi = Coeur.executer(mode, port, cles, retour)
            noter(if (reussi) "✓ Essai réussi" else "Essai terminé sans dialogue complet avec le calculateur")
            noter("Trace : Téléchargements/Td5/${fichier.nom}")
            runOnUiThread { derniereTrace = fichier.uri }
        }
    }

    // --- Trace ---

    private fun partagerTrace() {
        val uri = derniereTrace ?: return
        val envoi = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(envoi, "Partager la trace"))
    }
}
