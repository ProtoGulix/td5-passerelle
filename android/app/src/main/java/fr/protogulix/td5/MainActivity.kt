// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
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
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
    private lateinit var partager: Button

    private val arret = AtomicBoolean(false)
    private var enCours = false
    private var derniereTrace: Uri? = null

    private val fichierCles get() = File(filesDir, "td5_cle.bin")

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
        val test = bouton("Test de compatibilité") { lancer(Coeur.COMPATIBILITE) }
        val defauts = bouton("Lire les défauts") { lancer(Coeur.DEFAUTS) }
        val valeurs = bouton("Lire les valeurs") { lancer(Coeur.MESURES) }
        arreter = bouton("Arrêter") { arret.set(true) }.apply { isEnabled = false }
        partager = bouton("Partager la dernière trace") { partagerTrace() }.apply { isEnabled = false }
        actions = listOf(autoriser, importer, test, defauts, valeurs)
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

    private fun cable(): UsbDevice? = usb.deviceList.values.firstOrNull {
        it.vendorId == PortFtdi.VID_FTDI && it.productId == PortFtdi.PID_FT232
    }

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

    // --- Essais ---

    private fun occupe(valeur: Boolean) {
        enCours = valeur
        actions.forEach { it.isEnabled = !valeur }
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
        if (enCours) return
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
        val nom = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")) +
            "_android_" + listOf("test", "defauts", "mesures")[mode] + ".jsonl"
        val fichier = File(filesDir, nom)
        val cles = if (port == null) ByteArray(0) else fichierCles.readBytes()
        fichier.bufferedWriter().use { ecriture ->
            fun ligneJson(objet: JSONObject) {
                ecriture.write(objet.toString())
                ecriture.write("\n")
                ecriture.flush()
            }
            ligneJson(
                JSONObject().put("meta", true).put("format", "1").put("outil", "td5-android")
                    .put("version_outil", "0.1.0").put("port", nomPort).put("puce_usb", puce)
                    .put("ecu", JSONObject.NULL),
            )
            val retour = object : Retour() {
                override fun ligne(texte: String) {
                    noter(texte)
                }

                override fun tableau(texte: String) {
                    runOnUiThread { this@MainActivity.tableau.text = texte }
                }

                override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) {
                    val t = OffsetDateTime.ofInstant(Instant.ofEpochMilli(tMs), ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
                    val objet = JSONObject().put("t", t).put("sens", sens).put("hex", hex)
                        .put("etiquette", etiquette)
                    if (code.isNotEmpty()) objet.put("code", code)
                    ligneJson(objet)
                }

                override fun continuer() = !arret.get()
            }
            val reussi = Coeur.executer(mode, port, cles, retour)
            noter(if (reussi) "✓ Essai réussi" else "Essai terminé sans dialogue complet avec le calculateur")
        }
        publier(fichier)
    }

    // --- Trace ---

    /** Copie la trace dans Téléchargements/Td5. */
    private fun publier(fichier: File) {
        val valeurs = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fichier.name)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Td5")
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valeurs)
            ?: return noter("✗ Trace non copiée dans Téléchargements.")
        contentResolver.openOutputStream(uri)?.use { sortie -> fichier.inputStream().use { it.copyTo(sortie) } }
        noter("Trace : Téléchargements/Td5/${fichier.name}")
        runOnUiThread { derniereTrace = uri }
    }

    private fun partagerTrace() {
        val uri = derniereTrace ?: return
        val envoi = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(envoi, "Partager la trace"))
    }
}
