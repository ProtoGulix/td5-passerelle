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
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val ACTION_PERMISSION = "fr.protogulix.td5.PERMISSION_USB"
private const val DEMANDE_CLE = 1
private const val VID_CH340 = 0x1A86
private const val TAILLE_TABLE_CLES = 0x10000 * 2

class MainActivity : Activity(), Actions {
    private lateinit var usb: UsbManager
    override lateinit var ui: Ui
    private lateinit var contenu: FrameLayout
    private lateinit var bandeau: View
    private lateinit var barre: LinearLayout
    private lateinit var ecrans: Map<Onglet, Ecran>
    private var onglet = Onglet.CABLE

    private val arret = AtomicBoolean(false)
    private var enCours = false

    private val fichierCles get() = File(filesDir, "td5_cle.bin")
    private val preferences get() = getSharedPreferences("reglages", MODE_PRIVATE)

    override var simule = false
        set(valeur) {
            if (field == valeur) return
            field = valeur
            Validation.vider()
            // Des valeurs de la voiture ne doivent pas passer pour simulées, ni l'inverse.
            if (!Trajet.actif) Trajet.oublier()
            // Après la fin de l'appui en cours sur l'interrupteur.
            minuterie.post { actualiser() }
        }

    override var ecranAllume: Boolean
        get() = preferences.getBoolean("ecran_allume", true)
        set(valeur) {
            preferences.edit().putBoolean("ecran_allume", valeur).apply()
        }

    private val minuterie = Handler(Looper.getMainLooper())
    private val rafraichir = object : Runnable {
        override fun run() {
            actualiser()
            minuterie.postDelayed(this, 500)
        }
    }

    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) Validation.vider()
            actualiser()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(UsbManager::class.java)
        ui = Ui(this)
        simule = Trajet.actif && Trajet.simule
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
        aller(if (Trajet.actif) Onglet.TRAJET else Onglet.CABLE)
    }

    override fun onResume() {
        super.onResume()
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

    private fun construireEcran() = with(ui) {
        ecrans = mapOf(
            Onglet.CABLE to EcranCable(this@MainActivity),
            Onglet.VALEURS to EcranValeurs(this@MainActivity),
            Onglet.TRAJET to EcranTrajet(this@MainActivity),
            Onglet.DEFAUTS to EcranDefauts(this@MainActivity),
            Onglet.TRACES to EcranTraces(this@MainActivity),
        )
        bandeau = texte("MODE SIMULÉ : aucune donnée de la voiture", 14f, Teinte.FOND, titre).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(Teinte.INFO)
        }.marges(12, 8)
        contenu = FrameLayout(context)
        barre = ligne().apply { setBackgroundColor(Teinte.SURFACE) }
        val racine = colonne(
            bandeau.place(),
            contenu.place(MATCH_PARENT, 0, 1f),
            filet(),
            barre.place(),
        )
        racine.setBackgroundColor(Teinte.FOND)
        racine.fitsSystemWindows = true
        window.setBackgroundDrawable(ColorDrawable(Teinte.FOND))
        setContentView(racine)
    }

    private fun dessinerBarre() = with(ui) {
        barre.removeAllViews()
        Onglet.values().forEach { o ->
            val couleur = if (o == onglet) Teinte.ACCENT else Teinte.DISCRET
            val icone = ImageView(context).apply {
                setImageResource(o.icone)
                setColorFilter(couleur)
            }
            val case = colonne(
                filet(if (o == onglet) Teinte.ACCENT else 0).apply { layoutParams.height = dp(3) },
                icone.place(MATCH_PARENT, dp(22), haut = 9),
                texte(o.libelle, 12f, couleur, if (o == onglet) gras else moyen)
                    .apply { gravity = Gravity.CENTER }.place(haut = 4),
            )
            case.minimumHeight = dp(62)
            case.contentDescription = o.libelle
            case.setOnClickListener { aller(o) }
            barre.addView(case.place(0, poids = 1f))
        }
    }

    override fun aller(onglet: Onglet) {
        this.onglet = onglet
        val ecran = ecrans.getValue(onglet)
        (ecran as? EcranTraces)?.relire()
        contenu.removeAllViews()
        contenu.addView(ecran.vue, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        dessinerBarre()
        actualiser()
    }

    private fun actualiser() {
        bandeau.visibility = if (simule) View.VISIBLE else View.GONE
        ecrans.getValue(onglet).actualiser()
        if (enCours || (ecranAllume && Trajet.actif)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun noter(texte: String) {
        Trajet.noter(texte)
    }

    private fun message(texte: String) = runOnUiThread { Toast.makeText(this, texte, Toast.LENGTH_LONG).show() }

    // --- Câble ---

    private fun cable(): UsbDevice? = usb.cable()

    override fun cableBranche() = cable() != null

    override fun cableAutorise() = cable()?.let { usb.hasPermission(it) } == true

    override fun identifiantCable() = cable()?.let { identifiant(it) }.orEmpty()

    private fun identifiant(d: UsbDevice) = "%04X:%04X".format(d.vendorId, d.productId)

    override fun autoriserCable() {
        val cable = cable() ?: return
        if (usb.hasPermission(cable)) return
        val drapeaux = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val retour = Intent(ACTION_PERMISSION).setPackage(packageName)
        usb.requestPermission(cable, PendingIntent.getBroadcast(this, 0, retour, drapeaux))
    }

    /** Dit pourquoi le cordon manque ou ne convient pas. */
    private fun messageCable() = message(
        when {
            usb.deviceList.values.any { it.vendorId == VID_CH340 } ->
                "Câble à puce CH340 détecté : il faut un câble FTDI FT232R."
            usb.deviceList.isNotEmpty() ->
                "Périphérique USB non reconnu : " + usb.deviceList.values.joinToString { identifiant(it) }
            else -> "Aucun câble détecté. Branchez-le avec l'adaptateur OTG."
        },
    )

    // --- Clé ---

    override fun cleImportee() = fichierCles.length() == TAILLE_TABLE_CLES.toLong()

    override fun importerCle() = choisirCle()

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
            message("Ce fichier n'est pas une table des clés (taille incorrecte).")
        }
        actualiser()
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

    override fun demarrerTrajet() {
        if (Trajet.actif || enCours) return
        if (!simule) {
            val cable = cable() ?: return messageCable()
            if (!usb.hasPermission(cable)) return autoriserCable()
            if (!cleImportee()) return message("Importez d'abord la table des clés.")
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        EnregistrementService.demarrer(this, simule)
    }

    override fun arreterTrajet() = EnregistrementService.arreter(this)

    // --- Essais ---

    override fun enEssai() = enCours

    override fun tester() {
        if (!simule && !cableBranche()) return messageCable()
        lancer(Coeur.COMPATIBILITE)
    }

    override fun lireDefauts() {
        if (simule) return message("La lecture des défauts n'est pas simulée.")
        if (!cableBranche()) return messageCable()
        if (!cableAutorise()) return autoriserCable()
        lancer(Coeur.DEFAUTS)
    }

    private fun occupe(valeur: Boolean) {
        enCours = valeur
    }

    private fun lancer(mode: Int) {
        if (enCours || Trajet.actif) return
        val simule = this.simule
        if (mode == Coeur.COMPATIBILITE) Validation.vider()
        arret.set(false)
        occupe(true)
        actualiser()
        thread(name = "essai") {
            try {
                essai(mode, simule)
            } catch (e: Exception) {
                noter("✗ ${e.message ?: e.javaClass.simpleName}")
                message(e.message ?: e.javaClass.simpleName)
            } finally {
                runOnUiThread {
                    occupe(false)
                    actualiser()
                }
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
        if (test) {
            noter("✓ USB hôte (OTG)")
            Validation.noter(Etape.USB)
        }
        val cable = cable() ?: return noter("✗ Aucun câble FTDI 0403:6001 détecté.")
        if (test) {
            noter("✓ Câble détecté : ${identifiant(cable)} ${cable.productName.orEmpty()}")
            Validation.noter(Etape.CABLE)
        }
        if (!usb.hasPermission(cable)) return noter("✗ Touchez « Autoriser le câble », puis recommencez.")
        if (test) {
            noter("✓ Accès USB autorisé")
            Validation.noter(Etape.ACCES)
        }

        PortFtdi(usb, cable).use { port ->
            port.configurer()
            if (test) {
                noter("✓ Port ouvert et réglé à ${PortFtdi.DEBIT_KLINE} bauds")
                Validation.noter(Etape.PORT)
                port.debit(PortFtdi.DEBIT_IMPULSION)
                port.debit(PortFtdi.DEBIT_KLINE)
                noter("✓ Débit d'impulsion (${PortFtdi.DEBIT_IMPULSION} bauds) accepté")
                port.breakActif(true)
                port.breakActif(false)
                noter("✓ Break accepté")
                Validation.noter(Etape.IMPULSION)
                Validation.dureeRequete = "%.1f ms".format(dureeRequete(port))
                Validation.noter(Etape.REQUETE)
                noter("Durée d'une requête USB : ${Validation.dureeRequete}")
            }
            if (!cleImportee()) {
                message("Importez la table des clés pour dialoguer avec le calculateur.")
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
                    if (mode == Coeur.COMPATIBILITE) Validation.conseil = texte
                    noter(texte)
                }

                override fun tableau(texte: String) = Unit

                override fun defauts(texte: String) = Trajet.recevoirDefauts(texte)

                override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) {
                    if (mode == Coeur.COMPATIBILITE) {
                        // Un écho faux arrête le test ; tout autre retour prouve que la ligne répond.
                        if (code == "echo_incorrect") {
                            Validation.noter(Etape.ECHO, Pas.ECHEC)
                        } else if (sens == "rx" || code.isNotEmpty()) {
                            Validation.noter(Etape.ECHO)
                        }
                    }
                    fichier.echange(tMs, sens, hex, etiquette, code)
                }

                override fun continuer() = !arret.get()
            }
            val reussi = Coeur.executer(mode, port, cles, retour)
            if (mode == Coeur.COMPATIBILITE) {
                if (reussi) {
                    Validation.noter(Etape.SESSION)
                } else if (Validation.de(Etape.ECHO) != Pas.ECHEC) {
                    Validation.noter(Etape.SESSION, Pas.ECHEC)
                }
            } else if (!reussi) {
                message("Lecture des défauts non aboutie, voir la trace.")
            }
            noter(if (reussi) "✓ Essai réussi" else "Essai terminé sans dialogue complet avec le calculateur")
            noter("Trace : Téléchargements/Td5/${fichier.nom}")
        }
    }

    // --- Trace ---

    override fun traces() = lireTraces(this)

    override fun partager(trace: FichierTrace) {
        val envoi = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, trace.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(envoi, "Partager la trace"))
    }
}
