// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.concurrent.thread

private const val ACTION_PERMISSION = "fr.protogulix.td5.PERMISSION_USB"
private const val DEMANDE_CLE = 1
private const val DEMANDE_REFERENCE = 2
private const val DEMANDE_EXPORT = 3
private const val TAILLE_MAP = 118798
/** Lecture complète de la mémoire, la sauvegarde .bin. */
private const val TAILLE_SAUVEGARDE = 196592
private const val VID_CH340 = 0x1A86
private const val TAILLE_TABLE_CLES = 0x10000 * 2
private const val DEPOT = "https://github.com/ProtoGulix/td5-passerelle"

/** Zone des pages : un balayage horizontal passe à la page voisine. */
private class Balayage(context: Context, private val glisser: (Int) -> Unit) : FrameLayout(context) {
    private val seuil = ViewConfiguration.get(context).scaledTouchSlop
    private val minimum = 60 * resources.displayMetrics.density
    private var x = 0f
    private var y = 0f

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            x = e.x
            y = e.y
            return false
        }
        val dx = e.x - x
        return e.actionMasked == MotionEvent.ACTION_MOVE && abs(dx) > 2 * seuil && abs(dx) > 1.5f * abs(e.y - y)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && abs(e.x - x) > minimum) glisser(if (e.x < x) 1 else -1)
        return true
    }
}

class MainActivity : Activity(), Actions {
    private lateinit var usb: UsbManager
    override lateinit var ui: Ui
    private lateinit var contenu: FrameLayout
    private lateinit var barre: LinearLayout
    private lateinit var filetBarre: View
    private lateinit var ecrans: Map<Page, Ecran>
    private var page = Page.CABLE
    private var onglet = Page.CABLE
    private var alarmeAvant = false
    /** Pages traversées depuis l'onglet, pour le retour. */
    private val pile = ArrayDeque<Page>()
    /** Lancer l'enregistrement dès que la lecture en direct a rendu la liaison. */
    private var enregistrerEnsuite = false

    private val arret = AtomicBoolean(false)
    private val appui = AtomicBoolean(false)
    private var enCours = false
    /** Mode de l'essai en cours, pour arrêter les lectures en direct avec leur écran. */
    private var modeEnCours = -1

    private val fichierCles get() = File(filesDir, "td5_cle.bin")
    private val fichierReference get() = File(noBackupFilesDir, "reference.map")
    private val preferences get() = getSharedPreferences("reglages", MODE_PRIVATE)

    override var simule = false
        set(valeur) {
            if (field == valeur) return
            field = valeur
            JournalApp.geste(if (valeur) "Activer le mode simulé" else "Quitter le mode simulé")
            Validation.vider()
            if (!Trajet.actif) Liaison.couper()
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

    override var seuils: Seuils
        get() = Seuils(seuil("seuil_liquide"), seuil("seuil_batterie"))
        set(valeur) {
            val e = preferences.edit()
            valeur.liquideMax?.let { e.putFloat("seuil_liquide", it) } ?: e.remove("seuil_liquide")
            valeur.batterieMin?.let { e.putFloat("seuil_batterie", it) } ?: e.remove("seuil_batterie")
            e.apply()
        }

    override var route: ReglageRoute
        get() {
            val defaut = ReglageRoute()
            val cases = preferences.getString("route_cases", null)?.split(',')?.takeIf { it.size == 4 } ?: defaut.cases
            return ReglageRoute(
                preferences.getInt("route_nombre", defaut.nombre),
                cases,
                preferences.getInt("route_orientation", defaut.orientation),
                preferences.getFloat("route_correction", defaut.correction),
            )
        }
        set(valeur) {
            preferences.edit()
                .putInt("route_nombre", valeur.nombre)
                .putString("route_cases", valeur.cases.joinToString(","))
                .putInt("route_orientation", valeur.orientation)
                .putFloat("route_correction", valeur.correction)
                .apply()
            Historique.correction = valeur.correction
        }

    override var valeurChoisie = "regime"
    override var caseChoisie = 0
    override fun voir(id: String) {
        valeurChoisie = id
        aller(Page.VALEUR)
    }

    private fun seuil(nom: String) = if (preferences.contains(nom)) preferences.getFloat(nom, 0f) else null

    private val minuterie = Handler(Looper.getMainLooper())
    private val rafraichir = object : Runnable {
        override fun run() {
            actualiser()
            minuterie.postDelayed(this, 500)
        }
    }

    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                Validation.vider()
                Liaison.couper()
            }
            JournalApp.noter(
                when (intent.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> "Périphérique USB branché"
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> "Périphérique USB débranché"
                    else -> {
                        val accorde = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        if (accorde) "✓ Accès USB accordé" else "✗ Accès USB refusé"
                    }
                },
            )
            actualiser()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(UsbManager::class.java)
        ui = Ui(this)
        Historique.correction = route.correction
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
        if (Trajet.actif) {
            aller(Page.DIAGNOSTIC)
            aller(Page.VALEURS)
        } else {
            aller(Page.CABLE)
        }
        if (savedInstanceState == null) proposerRapportApresPlantage()
    }

    /** Après un plantage, propose une fois de préparer le rapport. */
    private fun proposerRapportApresPlantage() {
        val date = JournalApp.datePlantage()
        if (date == 0L || date == preferences.getLong("plantage_propose", 0)) return
        preferences.edit().putLong("plantage_propose", date).apply()
        AlertDialog.Builder(this)
            .setTitle("L'application s'est arrêtée")
            .setMessage("L'erreur a été gardée. Voulez-vous préparer un rapport ? Rien ne part sans votre accord.")
            .setPositiveButton("Préparer") { _, _ -> aller(Page.RAPPORT) }
            .setNegativeButton("Plus tard", null)
            .setNeutralButton("Effacer l'erreur") { _, _ -> JournalApp.effacerPlantage() }
            .show()
    }

    override fun onStart() {
        super.onStart()
        Liaison.visible = true
    }

    override fun onResume() {
        super.onResume()
        minuterie.post(rafraichir)
    }

    override fun onStop() {
        arreterDirect()
        // La session se ferme dès que l'opération en cours est finie, hors trajet.
        Liaison.visible = false
        super.onStop()
    }

    private fun arreterDirect() {
        val direct = modeEnCours in listOf(Coeur.CONTACTEURS, Coeur.AIR, Coeur.MESURES, Coeur.ORGANES, Coeur.CAPTEURS, Coeur.CHARGE, Coeur.ANTIDEMARRAGE)
        // Un test d'organe ou d'injecteur ne survit pas à son écran.
        if (enCours && (direct || modeEnCours >= Coeur.MAINTIEN)) {
            enregistrerEnsuite = false
            arret.set(true)
        }
    }

    // Panneau de notifications, appel, dialogue : le doigt ne commande plus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) relacherOrgane()
    }

    override fun onPause() {
        relacherOrgane()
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
            Page.CABLE to EcranCable(this@MainActivity),
            Page.DIAGNOSTIC to EcranDiagnostic(this@MainActivity),
            Page.CONFIG to EcranConfig(this@MainActivity),
            Page.VALEURS to EcranValeurs(this@MainActivity),
            Page.TRAMES to EcranTrames(this@MainActivity),
            Page.CONTACTEURS to EcranContacteurs(this@MainActivity),
            Page.INJECTEURS to EcranInjecteurs(this@MainActivity),
            Page.DEFAUTS to EcranDefauts(this@MainActivity),
            Page.TRACES to EcranTraces(this@MainActivity),
            Page.PARAMETRES to EcranParametres(this@MainActivity),
            Page.REFERENCES to EcranReferences(this@MainActivity),
            Page.CALCULATEUR to EcranCalculateur(this@MainActivity),
            Page.RAPPORT to EcranRapport(this@MainActivity),
            Page.ROUTE to EcranRoute(this@MainActivity),
            Page.ROUTE_REGLAGE to EcranRouteReglage(this@MainActivity),
            Page.ROUTE_CHOIX to EcranRouteChoix(this@MainActivity),
            Page.VALEUR to EcranValeur(this@MainActivity),
            Page.JOURNAL to EcranJournal(this@MainActivity),
            Page.SERIE to EcranSerie(this@MainActivity),
            Page.OPTIONS to EcranOptions(this@MainActivity),
            Page.AIR to EcranAir(this@MainActivity),
            Page.COMPTE_TOURS to EcranCompteTours(this@MainActivity),
            Page.CAPTEURS to EcranCapteurs(this@MainActivity),
            Page.ORGANES to EcranOrganes(this@MainActivity),
            Page.ORGANE to EcranOrgane(this@MainActivity),
            Page.TEST_INJECTEURS to EcranTestInjecteurs(this@MainActivity),
            Page.CHARGE to EcranCharge(this@MainActivity),
            Page.ANTIDEMARRAGE to EcranAntidemarrage(this@MainActivity),
        )
        contenu = Balayage(context) { sens ->
            if (page.onglet) Page.values().getOrNull(page.ordinal + sens)?.takeIf { it.onglet }?.let { aller(it) }
        }
        barre = ligne().apply { setBackgroundColor(Teinte.BOUTON) }
        filetBarre = filet(Teinte.TRAIT_FORT, 2)
        val racine = colonne(
            contenu.place(MATCH_PARENT, 0, 1f),
            filetBarre,
            barre.place(),
        )
        racine.setBackgroundColor(Teinte.FOND)
        racine.fitsSystemWindows = true
        setContentView(racine)
    }

    private fun dessinerBarre() = with(ui) {
        barre.removeAllViews()
        Page.values().filter { it.onglet }.forEach { p ->
            val choisi = p == onglet
            val couleur = if (choisi) Teinte.FOND else Teinte.TEXTE
            val case = colonne(
                icone(p.icone, couleur).place(MATCH_PARENT, dp(26), haut = 10),
                texte(p.libelle, 14f, couleur, if (choisi) gras else moyen)
                    .apply { gravity = android.view.Gravity.CENTER }.place(haut = 5),
            )
            if (choisi) case.setBackgroundColor(Teinte.TEXTE)
            case.minimumHeight = dp(68)
            case.contentDescription = p.libelle
            case.setOnClickListener { aller(p) }
            barre.addView(case.place(0, poids = 1f))
        }
    }

    override fun aller(page: Page) {
        // Les écrans de travail seulement : ni réglages, ni journal, ni rapport.
        val travail = page.ordinal <= Page.CALCULATEUR.ordinal || page.ordinal >= Page.CAPTEURS.ordinal
        if (page != this.page && (travail || page == Page.ROUTE || page == Page.VALEUR)) {
            val nom = if (page == Page.ROUTE) "mode route" else page.libelle
            JournalApp.noter(Synthese.ECRAN + nom + if (page == Page.VALEUR) " ($valeurChoisie)" else "", Qui.VOUS)
        }
        // La lecture en direct des valeurs continue en mode route et en plein écran.
        val suit = modeEnCours == Coeur.MESURES &&
            page in listOf(Page.VALEURS, Page.VALEUR, Page.ROUTE, Page.ROUTE_REGLAGE, Page.ROUTE_CHOIX)
        if (page != this.page && !suit) arreterDirect()
        when {
            page.onglet -> pile.clear()
            page in pile -> while (pile.removeLast() != page) Unit
            page != this.page -> pile.addLast(this.page)
        }
        this.page = page
        if (page.onglet) onglet = page
        val ecran = ecrans.getValue(page)
        (ecran as? EcranTraces)?.relire()
        (ecran as? EcranRapport)?.ouvrir()
        if (page == Page.JOURNAL) (ecran as EcranJournal).ouvrir()
        (ecran as? EcranOrgane)?.ouvrir()
        contenu.removeAllViews()
        contenu.addView(ecran.vue, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        dessinerBarre()
        // Le mode route et le plein écran suivent l'orientation choisie.
        val plein = page == Page.ROUTE || page == Page.VALEUR
        // La barre ne sert qu'aux onglets : les autres pages ont la flèche retour.
        barre.visibility = if (page.onglet) View.VISIBLE else View.GONE
        filetBarre.visibility = barre.visibility
        requestedOrientation = when {
            !plein || route.orientation == 0 -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            route.orientation == 1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        actualiser()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        actualiser()
    }

    override fun retour() {
        if ((ecrans.getValue(page) as? EcranRapport)?.fermerApercu() == true) return
        if (page == Page.CALCULATEUR && Calculateur.fermerVue()) return actualiser()
        if (page == Page.JOURNAL && (ecrans.getValue(page) as EcranJournal).fermerDetail()) return
        aller(pile.lastOrNull() ?: onglet)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            !page.onglet -> retour()
            (ecrans.getValue(page) as? EcranTraces)?.annuler() == true -> Unit
            else -> {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    override fun actualiser() {
        // La série simulée a son fichier : elle ne prend pas la place de celle de la voiture.
        if (!enCours) SerieTests.ouvrir(java.io.File(filesDir, if (simule) "serie-simulee.txt" else "serie.txt"))
        surveiller()
        ecrans.getValue(page).actualiser()
        if (enCours || (ecranAllume && Trajet.actif) || page == Page.ROUTE || page == Page.VALEUR) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Note dans le journal le franchissement d'un seuil. */
    private fun surveiller() {
        val s = seuils
        val depasses = Trajet.mesures.values.mapNotNull { m -> s.depasse(m)?.let { "${m.nom} ${m.lisible} ${m.unite}" } }
        if (Trajet.actif && depasses.isNotEmpty() && !alarmeAvant) Trajet.ajouter(Genre.ALARME, depasses.joinToString())
        alarmeAvant = depasses.isNotEmpty()
    }

    private fun noter(texte: String) {
        Trajet.noter(texte)
    }

    private fun message(texte: String, echec: Boolean = true) = runOnUiThread {
        JournalApp.noter(texte, etat = if (echec) Etat.ECHEC else Etat.FAIT)
        Toast.makeText(this, texte, Toast.LENGTH_LONG).show()
    }

    // --- Câble ---

    private fun cable(): UsbDevice? = usb.cable()

    override fun cableBranche() = cable() != null

    override fun cableAutorise() = cable()?.let { usb.hasPermission(it) } == true

    override fun usbHote() = packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    override fun version(): String = versionApplication(this)

    private fun identifiant(d: UsbDevice) = "%04X:%04X".format(d.vendorId, d.productId)

    override fun autoriserCable() {
        val cable = cable() ?: return
        if (usb.hasPermission(cable)) return
        JournalApp.geste("Autoriser le câble")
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

    override fun importerCle() {
        JournalApp.geste("Importer la table des clés")
        choisirCle()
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
        if (resultCode != RESULT_OK || source == null) return
        when (requestCode) {
            DEMANDE_REFERENCE -> return recevoirReference(source)
            DEMANDE_EXPORT -> return ecrireCopie(source)
            DEMANDE_CLE -> Unit
            else -> return
        }
        lireDocument(source, TAILLE_TABLE_CLES) { octets, _ ->
            if (octets.size == TAILLE_TABLE_CLES) {
                fichierCles.writeBytes(octets)
                JournalApp.noter("Table des clés importée", etat = Etat.FAIT)
            } else {
                message("Ce fichier n'est pas une table des clés (taille incorrecte).")
            }
            actualiser()
        }
    }

    /**
     * Lit un document choisi, au plus `taille` + 1 octets, hors du fil principal : un
     * fournisseur en ligne (Nextcloud…) télécharge à la lecture. `suite` revient sur le
     * fil principal avec le contenu et le nom.
     */
    private fun lireDocument(source: Uri, taille: Int, suite: (ByteArray, String?) -> Unit) {
        thread(name = "fichier") {
            val lu = runCatching {
                val octets = contentResolver.openInputStream(source)!!.use { it.readNBytesCompat(taille + 1) }
                val nom = runCatching {
                    contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull()
                octets to nom
            }.getOrNull()
            runOnUiThread {
                if (lu == null) message("Fichier illisible.") else suite(lu.first, lu.second)
            }
        }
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

    // --- Calculateur ---

    override fun nomReference() =
        if (fichierReference.exists()) preferences.getString("nom_reference", null) ?: "reference.map" else null

    private var sommeFichier: Pair<Long, Somme?>? = null

    private fun controler(map: ByteArray): Somme? {
        val c = Coeur.controler(map)?.split('\t') ?: return null
        return if (c.size == 2) Somme.de(c[0], c[1]) else null
    }

    override fun sommeReference(): Somme? {
        if (!fichierReference.exists()) return null
        val date = fichierReference.lastModified()
        sommeFichier?.let { if (it.first == date) return it.second }
        return controler(fichierReference.readBytes()).also { sommeFichier = date to it }
    }

    override fun importerReference() {
        JournalApp.geste("Choisir un fichier de carto")
        val intention = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        startActivityForResult(intention, DEMANDE_REFERENCE)
    }

    private fun recevoirReference(source: Uri) =
        lireDocument(source, maxOf(TAILLE_MAP, TAILLE_SAUVEGARDE), ::retenirReference)

    /** Une sauvegarde .bin est retenue sous la forme du .map qu'elle contient. */
    private fun retenirReference(lus: ByteArray, nom: String?) {
        val tire = if (lus.size == TAILLE_SAUVEGARDE) Coeur.extraire(lus) else null
        val octets = tire ?: lus
        if (controler(octets) == null) {
            Calculateur.refuse = true
            Calculateur.abime = Coeur.controler(octets) == "abime"
            JournalApp.noter(if (Calculateur.abime) "Fichier de carto abîmé" else "Fichier de carto refusé", etat = Etat.ECHEC)
            actualiser()
            return
        }
        fichierReference.writeBytes(octets)
        sommeFichier = null
        preferences.edit()
            .putString("nom_reference", nom ?: "reference.map")
            .putBoolean("reference_bin", tire != null)
            .apply()
        Calculateur.refuse = false
        JournalApp.noter("Fichier de carto retenu", etat = Etat.FAIT)
        // Après une copie, le fichier choisi se compare à elle sans relire la voiture.
        val copie = Calculateur.copie
        if (Calculateur.phase == Phase.RESULTAT && Calculateur.complete && copie != null) {
            Calculateur.recevoirComparaison(Coeur.comparer(copie.readBytes(), octets) ?: "erreur")
        } else if (Calculateur.phase != Phase.LECTURE) {
            Calculateur.phase = Phase.ACCUEIL
        }
        actualiser()
    }

    override fun lireCarto(complete: Boolean) {
        if (enCours) return
        JournalApp.geste(if (complete) "Copier la mémoire" else "Lire la carto")
        if (Trajet.actif) return message("Terminez d'abord l'enregistrement.")
        if (!simule) {
            if (!cableBranche()) return messageCable()
            if (!cableAutorise()) return autoriserCable()
            if (!cleImportee()) return message("Importez d'abord la table des clés.")
        }
        Calculateur.commencer(complete)
        lancer(if (complete) Coeur.SAUVEGARDE else Coeur.CARBURANT)
    }

    override fun arreterLecture() {
        JournalApp.geste("Arrêter la lecture")
        arret.set(true)
    }

    override fun referenceBin() = fichierReference.exists() && preferences.getBoolean("reference_bin", false)

    override fun exporterCopie() {
        val copie = Calculateur.copie ?: return
        AlertDialog.Builder(this)
            .setTitle("Exporter")
            .setItems(
                arrayOf(
                    "Carto (.map)\nProgramme et réglages, sans VIN. Flash : NNN seulement.",
                    "Sauvegarde (.bin)\nAvec VIN et antidémarrage. À garder pour toi.",
                ),
            ) { _, i ->
                if (i == 1) {
                    proposerExport(copie.name, copie.readBytes())
                } else {
                    proposerMap(copie.name, Coeur.extraire(copie.readBytes()))
                }
            }
            .show()
    }

    override fun exporterMapReference() {
        if (fichierReference.exists()) proposerMap(nomReference() ?: "carto", fichierReference.readBytes())
    }

    private fun proposerMap(nom: String, map: ByteArray?) {
        if (map == null) return message("Pas de .map dans cette sauvegarde.")
        proposerExport(nom.removeSuffix(".bin").removeSuffix(".map") + ".map", map)
    }

    private fun proposerExport(nom: String, octets: ByteArray) {
        JournalApp.geste("Exporter ${if (nom.endsWith(".map")) "un .map" else "une sauvegarde .bin"}")
        Calculateur.aExporter = octets
        val intention = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_TITLE, nom)
        startActivityForResult(intention, DEMANDE_EXPORT)
    }

    private fun ecrireCopie(destination: Uri) {
        val octets = Calculateur.aExporter ?: return
        thread(name = "fichier") {
            val faite = runCatching {
                contentResolver.openOutputStream(destination)!!.use { it.write(octets) }
            }
            message(if (faite.isSuccess) "Fichier exporté." else "Export impossible.", !faite.isSuccess)
        }
    }

    /** Mémoire lue : garde la copie d'une sauvegarde, puis compare. */
    private fun recevoirMemoire(octets: ByteArray, simule: Boolean) {
        if (Calculateur.complete) {
            val partie = if (simule) "carto_simulateur" else "carto"
            Calculateur.copie = Sauvegardes.enregistrer(this, octets, partie)
        }
        val reference = if (fichierReference.exists()) fichierReference.readBytes() else ByteArray(0)
        Calculateur.recevoirComparaison(Coeur.comparer(octets, reference) ?: "erreur")
    }

    /** Fin d'une lecture, réussie ou non. */
    private fun conclureLecture(reussi: Boolean) {
        Calculateur.phase = when {
            reussi -> Phase.RESULTAT
            arret.get() -> Phase.ACCUEIL
            else -> Phase.ECHEC
        }
    }

    // --- Trajet ---

    override fun valeursEnDirect() = enCours && modeEnCours == Coeur.MESURES && !arret.get()

    override fun lireValeurs() {
        if (enCours || Trajet.actif) return
        JournalApp.geste("Lire les valeurs")
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        if (!simule && !cleImportee()) return message("Importez d'abord la table des clés.")
        Trajet.mesures = emptyMap()
        Historique.vider()
        lancer(Coeur.MESURES)
    }

    override fun enregistrer() {
        if (!valeursEnDirect()) return demarrerTrajet()
        enregistrerEnsuite = true
        arret.set(true)
    }

    override fun demarrerTrajet() {
        if (Trajet.actif || enCours) return
        JournalApp.geste("Démarrer l'enregistrement")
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
        JournalApp.geste("Connexion")
        if (!simule && !cableBranche()) return messageCable()
        lancer(Coeur.COMPATIBILITE)
    }

    override fun lireEtape() {
        if (enCours || Trajet.actif) return
        JournalApp.geste("Série de tests")
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        lancer(Coeur.SERIE)
    }

    override fun lire(mode: Int) {
        if (enCours || Trajet.actif) return
        JournalApp.geste(
            when (mode) {
                Coeur.CONTACTEURS -> "Lire les contacteurs"
                Coeur.AIR -> "Lire l'air"
                Coeur.ORGANES -> "Lire les organes"
                Coeur.CAPTEURS -> "Lire les capteurs"
                Coeur.CHARGE -> "Lire la charge des injecteurs"
                Coeur.ANTIDEMARRAGE -> "Lire l'antidémarrage"
                else -> "Lire les options"
            },
        )
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        lancer(mode)
    }

    override fun testerCompteTours() {
        if (enCours || Trajet.actif) return
        JournalApp.geste("Tester le compte-tours")
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        AlertDialog.Builder(this)
            .setTitle(if (simule) "Envoyer (simulé) ?" else "Envoyer à la voiture ?")
            .setMessage("Fait bouger le compte-tours. Jamais essayé.\nContact mis, moteur arrêté.")
            .setNegativeButton("Annuler") { _, _ -> JournalApp.geste("Annuler le test du compte-tours") }
            .setOnCancelListener { JournalApp.geste("Annuler le test du compte-tours") }
            .setPositiveButton("Envoyer") { _, _ ->
                JournalApp.geste("Confirmer le test du compte-tours")
                lancer(Coeur.COMPTE_TOURS)
            }
            .show()
    }

    override var organe = ORGANES.first()
        private set

    /** La liaison est possible, sinon dit pourquoi. */
    private fun liaisonPrete(): Boolean {
        if (simule) return true
        when {
            !cableBranche() -> messageCable()
            !cableAutorise() -> autoriserCable()
            !cleImportee() -> message("Importez d'abord la table des clés.")
            else -> return true
        }
        return false
    }

    private fun confirmer(titre: String, texte: String, bouton: String, suite: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(titre)
            .setMessage(texte)
            .setNegativeButton("Annuler") { _, _ -> JournalApp.geste("Annuler le test") }
            .setOnCancelListener { JournalApp.geste("Annuler le test") }
            .setPositiveButton(bouton) { _, _ -> suite() }
            .show()
    }

    override fun testerOrgane(o: Organe) {
        if (Trajet.actif) return
        JournalApp.geste("Tester ${o.sujet}")
        if (!liaisonPrete()) return
        confirmer(
            if (simule) "Commander ${o.sujet} (simulé) ?" else "Commander ${o.sujet} ?",
            "Tient tant que tu appuies. Moteur arrêté, contact mis." +
                if (o.essaye) "" else " Jamais essayé sur la voiture.",
            "Continuer",
        ) {
            organe = o
            Direct.oublierTest()
            aller(Page.ORGANE)
        }
    }

    override fun preparerOrgane(): Boolean {
        if (enCours || Trajet.actif || !liaisonPrete()) return false
        appui.set(false)
        lancer(Coeur.MAINTIEN + organe.id)
        return true
    }

    override fun maintenirOrgane() {
        JournalApp.geste("Maintenir ${organe.sujet}")
        appui.set(true)
    }

    override fun relacherOrgane() = appui.set(false)

    override fun impulsionInjecteur(n: Int) {
        if (enCours || Trajet.actif) return
        JournalApp.geste("Tester l'injecteur $n")
        if (!liaisonPrete()) return
        confirmer(
            if (simule) "Commander l'injecteur $n (simulé) ?" else "Commander l'injecteur $n ?",
            "Une seule impulsion. Moteur arrêté, contact mis.",
            "Envoyer",
        ) {
            JournalApp.geste("Confirmer l'impulsion sur l'injecteur $n")
            lancer(Coeur.INJECTEUR + n)
        }
    }

    override fun lireDefauts() {
        JournalApp.geste("Lire les erreurs")
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        Trajet.effacement = null
        lancer(Coeur.DEFAUTS)
    }

    override fun effacerDefauts() {
        if (enCours || Trajet.actif) return
        JournalApp.geste("Effacer les erreurs")
        if (!simule && !cableBranche()) return messageCable()
        if (!simule && !cableAutorise()) return autoriserCable()
        val n = Trajet.defauts?.size ?: return
        AlertDialog.Builder(this)
            .setTitle(if (n > 1) "Effacer les $n erreurs ?" else "Effacer l'erreur ?")
            .setMessage("Contact mis, moteur arrêté.\nLa liste est d'abord gardée dans le journal.")
            .setNegativeButton("Annuler") { _, _ -> JournalApp.geste("Annuler l'effacement") }
            .setOnCancelListener { JournalApp.geste("Annuler l'effacement") }
            .setPositiveButton("Effacer") { _, _ ->
                JournalApp.geste("Confirmer l'effacement")
                Trajet.effacement = null
                lancer(Coeur.EFFACEMENT)
            }
            .show()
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
        modeEnCours = mode
        Direct.oublier(mode)
        if (mode == Coeur.SERIE) SerieTests.demarrer()
        actualiser()
        val lecture = mode == Coeur.CARBURANT || mode == Coeur.SAUVEGARDE
        thread(name = "essai") {
            JournalApp.fichier = ""
            try {
                essai(mode, simule)
            } catch (e: Exception) {
                noter("✗ ${e.message ?: e.javaClass.simpleName}")
                JournalApp.noter("Erreur pendant l'essai", etat = Etat.ECHEC, detail = e.stackTraceToString().take(1500))
                message(e.message ?: e.javaClass.simpleName)
            } finally {
                // Essai interrompu avant le dialogue : cordon absent, clé manquante…
                if (lecture && Calculateur.phase == Phase.LECTURE) {
                    if (Calculateur.erreur.isEmpty()) Calculateur.erreur = "Lecture non démarrée, voir le journal."
                    conclureLecture(false)
                }
                if (mode == Coeur.SERIE) SerieTests.terminer(false)
                runOnUiThread {
                    occupe(false)
                    if (mode == Coeur.MESURES && enregistrerEnsuite) {
                        enregistrerEnsuite = false
                        demarrerTrajet()
                    }
                    actualiser()
                }
            }
        }
    }

    private fun essai(mode: Int, simule: Boolean) {
        val test = mode == Coeur.COMPATIBILITE
        // Le test du câble repart d'un port neuf.
        if (test) Liaison.fermer()
        if (test) {
            noter("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        }
        if (simule) {
            noter("Calculateur simulé : ne vérifie ni le câble ni le véhicule.")
            // Mêmes coches qu'en réel ; l'écho, la session et les options viennent du dialogue simulé.
            if (test) listOf(Etape.USB, Etape.CABLE, Etape.ACCES, Etape.PORT).forEach { Validation.noter(it) }
            executer(mode, true, "simulateur", "aucune (simulateur)") { null }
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

        fun ouvrir() = PortFtdi(usb, cable).also { it.configurer() }
        var pret: PortFtdi? = null
        if (test) {
            val port = ouvrir()
            pret = port
            noter("✓ Port ouvert et réglé à ${PortFtdi.DEBIT_KLINE} bauds")
            port.debit(PortFtdi.DEBIT_IMPULSION)
            port.debit(PortFtdi.DEBIT_KLINE)
            noter("✓ Débit d'impulsion (${PortFtdi.DEBIT_IMPULSION} bauds) accepté")
            port.breakActif(true)
            port.breakActif(false)
            noter("✓ Break accepté")
            Validation.noter(Etape.PORT)
            noter("Durée d'une requête USB : %.1f ms".format(dureeRequete(port)))
        }
        if (!cleImportee()) {
            pret?.close()
            message("Importez la table des clés pour dialoguer avec le calculateur.")
            noter("✗ Importez la table des clés pour dialoguer avec le calculateur.")
            return
        }
        if (test) noter("Dialogue avec le calculateur (contact mis)…")
        executer(mode, false, "USB ${Build.MODEL}", "FTDI ${identifiant(cable)}") { pret ?: ouvrir() }
    }

    private fun dureeRequete(port: PortFtdi): Double {
        val debut = SystemClock.elapsedRealtimeNanos()
        repeat(20) { port.latence(PortFtdi.LATENCE_MS) }
        return (SystemClock.elapsedRealtimeNanos() - debut) / 20 / 1e6
    }

    private fun executer(mode: Int, simulee: Boolean, nomPort: String, puce: String, ouvrir: () -> PortFtdi?) {
        val suffixe = when (mode) {
            Coeur.COMPATIBILITE -> "test"
            Coeur.DEFAUTS -> "defauts"
            Coeur.EFFACEMENT -> "effacement"
            Coeur.CARBURANT -> "carto"
            Coeur.SERIE -> "serie"
            Coeur.OPTIONS -> "options"
            Coeur.CONTACTEURS -> "contacteurs"
            Coeur.AIR -> "air"
            Coeur.COMPTE_TOURS -> "comptetours"
            Coeur.ORGANES -> "organes"
            Coeur.CAPTEURS -> "capteurs"
            Coeur.CHARGE -> "charge"
            Coeur.ANTIDEMARRAGE -> "antidemarrage"
            in Coeur.MAINTIEN until Coeur.INJECTEUR -> "organe"
            in Coeur.INJECTEUR until Coeur.INJECTEUR + 256 -> "injecteur"
            else -> "sauvegarde"
        }
        if (mode == Coeur.MESURES) return lireEnDirect(simulee, ouvrir)
        val lecture = mode == Coeur.CARBURANT || mode == Coeur.SAUVEGARDE
        val cles = if (simulee) ByteArray(0) else fichierCles.readBytes()
        TraceJsonl(this, suffixe, nomPort, puce).use { fichier ->
            JournalApp.fichier = fichier.nom
            val retour = object : Retour() {
                override fun ligne(texte: String) {
                    if (mode == Coeur.COMPATIBILITE) {
                        Validation.conseil = texte
                        Validation.recevoirLigne(texte)
                    }
                    if (lecture && !texte.startsWith("✓") && !texte.startsWith("Lecture terminée")) Calculateur.erreur = texte.removePrefix("✗ ")
                    noter(texte)
                }

                override fun tableau(texte: String) {
                    if (mode == Coeur.SERIE) SerieTests.recevoir(texte) else Direct.recevoir(texte)
                }

                override fun defauts(texte: String) {
                    Trajet.recevoirDefauts(texte)
                    JournalApp.noter("Erreurs lues : ${Trajet.defauts?.size ?: 0}", Qui.CALCULATEUR, Etat.FAIT)
                }

                override fun garder(liste: String): Boolean {
                    liste.lineSequence().filter { it.isNotEmpty() }
                        .forEach { fichier.info("avant effacement : ${it.replace('\t', ' ').trim()}") }
                    val gardee = fichier.erreur == null
                    JournalApp.noter(
                        "Liste gardée avant effacement : ${liste.lines().count { it.isNotEmpty() }}",
                        etat = if (gardee) Etat.FAIT else Etat.ECHEC,
                        detail = liste.trim().replace('\t', ' '),
                    )
                    return gardee
                }

                override fun effacement(texte: String) = Trajet.recevoirEffacement(texte)

                override fun carto(texte: String) = Validation.recevoirCarto(texte)

                override fun progres(lus: Int, total: Int) {
                    if (mode == Coeur.SERIE) {
                        SerieTests.total = total
                        SerieTests.lus = lus
                        return
                    }
                    Calculateur.total = total
                    Calculateur.lus = lus
                }

                override fun memoire(octets: ByteArray) = recevoirMemoire(octets, simulee)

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
                    JournalApp.echange(sens, hex, etiquette, code)
                    if (mode == Coeur.EFFACEMENT) noterEffacement(sens, hex, etiquette)
                }

                override fun continuer() = !arret.get()
                override fun appuye() = appui.get()
            }
            val (reussi, perte) = Liaison.executer(mode, simulee, cles, retour, ouvrir)
            if (mode == Coeur.COMPATIBILITE) {
                if (reussi) {
                    Validation.noter(Etape.SESSION)
                } else if (Validation.de(Etape.ECHO) != Pas.ECHEC) {
                    Validation.noter(Etape.SESSION, Pas.ECHEC)
                }
            } else if (mode == Coeur.SERIE) {
                SerieTests.terminer(reussi)
            } else if (lecture) {
                conclureLecture(reussi)
            } else if (!reussi && mode == Coeur.DEFAUTS) {
                message("Lecture des erreurs non aboutie, voir le journal.")
            }
            // Un effacement non fait a déjà dit pourquoi : le dialogue, lui, a pu aboutir.
            if (reussi) {
                noter("✓ Essai réussi")
            } else if ((mode != Coeur.EFFACEMENT || Trajet.effacement == null) &&
                (mode != Coeur.COMPTE_TOURS || Direct.tacho == null)
            ) {
                noter("Essai terminé sans dialogue complet avec le calculateur")
            }
            perte?.let { noter("✗ Liaison USB perdue : $it") }
            noter("Trace : Téléchargements/Td5/${fichier.nom}")
            JournalApp.fichier = ""
        }
    }

    /** Comme l'enregistrement, mais rien n'est écrit dans un fichier. */
    private fun lireEnDirect(simulee: Boolean, ouvrir: () -> PortFtdi?) {
        val cles = if (simulee) ByteArray(0) else fichierCles.readBytes()
        val retour = object : Retour() {
            override fun ligne(texte: String) = noter(texte)
            override fun tableau(texte: String) = Trajet.recevoirMesures(texte)
            override fun carto(texte: String) = Validation.recevoirCarto(texte)
            override fun defauts(texte: String) = Trajet.recevoirDefauts(texte)
            override fun trace(tMs: Long, sens: String, hex: String, etiquette: String, code: String) =
                JournalApp.echange(sens, hex, etiquette, code)
            override fun continuer() = !arret.get()
        }
        val (reussi, perte) = Liaison.executer(Coeur.MESURES, simulee, cles, retour, ouvrir)
        perte?.let { noter("✗ Liaison USB perdue : $it") }
        if (!reussi && !arret.get()) message("Lecture des valeurs interrompue, voir le journal.")
    }

    /** La commande d'effacement et sa réponse se notent même quand tout va bien. */
    private fun noterEffacement(sens: String, hex: String, etiquette: String) {
        if (sens == "tx" && hex.startsWith("14 31 DD")) JournalApp.noter("Commande d'effacement envoyée")
        if (sens == "rx" && etiquette.endsWith("Effacement des défauts")) {
            val refus = hex.startsWith("03 7F")
            JournalApp.noter(
                if (refus) "Effacement refusé" else "Effacement accepté",
                Qui.CALCULATEUR,
                if (refus) Etat.ECHEC else Etat.FAIT,
                detail = "RX $hex",
            )
        }
    }

    // --- Trace ---

    override fun traces() = lireTraces(this).filter { !Trajet.actif || it.nom != Trajet.nomTrace }

    override fun partager(traces: List<FichierTrace>) {
        if (traces.isEmpty()) return
        JournalApp.geste("Partager ${traces.size} trace(s)")
        val envoi = if (traces.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, traces[0].uri)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(traces.map { it.uri }))
        }
        envoi.setType("application/octet-stream").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(envoi, "Partager"))
    }

    override fun renommer(trace: FichierTrace, nom: String) {
        JournalApp.geste("Renommer une trace")
        if (!renommerTrace(this, trace, nom)) message("Renommage impossible.")
        relireTraces()
    }

    override fun supprimer(traces: List<FichierTrace>) {
        JournalApp.geste("Supprimer ${traces.size} trace(s)")
        val restantes = traces.count { t ->
            runCatching { contentResolver.delete(t.uri, null, null) }.getOrDefault(0) == 0
        }
        if (restantes > 0) message("$restantes trace(s) non supprimée(s).")
        relireTraces()
    }

    private fun relireTraces() {
        (ecrans.getValue(Page.TRACES) as EcranTraces).relire()
        actualiser()
    }

    override fun envoyerRapport(texte: String) {
        JournalApp.geste("Envoyer un rapport")
        val uri = Rapport.enregistrer(this, texte) ?: return message("Impossible d'enregistrer le rapport.")
        val envoi = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Rapport de problème Td5 Passerelle ${version()}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        envoi.clipData = ClipData.newRawUri("", uri)
        startActivity(Intent.createChooser(envoi, "Envoyer le rapport (GitHub est public)"))
        // La phrase décrit ce problème-ci : le suivant aura la sienne.
        (ecrans.getValue(Page.RAPPORT) as EcranRapport).oublierDescription()
    }

    override fun ouvrirDepot() {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DEPOT))) }
            .onFailure { message("Aucun navigateur.") }
    }
}
