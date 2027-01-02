// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView

/** Ce que les écrans demandent à l'activité. */
interface Actions {
    val ui: Ui
    var simule: Boolean
    var ecranAllume: Boolean
    var seuils: Seuils
    var route: ReglageRoute
    /** Grandeur affichée en plein écran. */
    var valeurChoisie: String
    var caseChoisie: Int
    fun voir(id: String)
    fun enEssai(): Boolean
    fun cableBranche(): Boolean
    fun cableAutorise(): Boolean
    fun usbHote(): Boolean
    fun cleImportee(): Boolean
    fun version(): String
    fun autoriserCable()
    fun importerCle()
    fun tester()
    fun lireDefauts()
    fun lireEtape()
    /** Valeurs en direct, sans enregistrement. */
    fun lireValeurs()
    fun valeursEnDirect(): Boolean
    /** Enregistre, en arrêtant d'abord la lecture en direct. */
    fun enregistrer()
    /** Options, contacteurs ou air ([Coeur]). */
    fun lire(mode: Int)
    /** Demande confirmation, puis commande le compte-tours. */
    fun testerCompteTours()
    /** Organe de l'écran de test. */
    val organe: Organe
    /** Demande confirmation, puis ouvre l'écran de test. */
    fun testerOrgane(o: Organe)
    /** Ouvre la session d'avance ; `false` si rien n'est lancé. */
    fun preparerOrgane(): Boolean
    /** Le doigt est posé : commande jusqu'à [relacherOrgane]. */
    fun maintenirOrgane()
    fun relacherOrgane()
    /** Demande confirmation, puis envoie une impulsion. */
    fun impulsionInjecteur(n: Int)
    /** Demande confirmation, puis efface. */
    fun effacerDefauts()
    fun demarrerTrajet()
    fun arreterTrajet()
    fun traces(): List<FichierTrace>
    fun partager(traces: List<FichierTrace>)
    fun renommer(trace: FichierTrace, nom: String)
    fun supprimer(traces: List<FichierTrace>)
    fun ouvrirDepot()
    /** Nom du fichier .map importé, ou `null`. */
    fun nomReference(): String?
    fun importerReference()
    /** Somme de contrôle du fichier importé. */
    fun sommeReference(): Somme?
    fun lireCarto(complete: Boolean)
    fun arreterLecture()
    fun exporterCopie()
    /** Le fichier de référence a été tiré d'une sauvegarde .bin. */
    fun referenceBin(): Boolean
    fun exporterMapReference()
    fun envoyerRapport(texte: String)
    fun aller(page: Page)
    fun retour()
    fun actualiser()
}

/** Les quatre premières pages sont les onglets, parcourus aussi par balayage. */
enum class Page(val libelle: String, val icone: Int) {
    CABLE("Connexion", R.drawable.ic_plug),
    DIAGNOSTIC("Diagnostic", R.drawable.ic_echo),
    DEFAUTS("Erreurs", R.drawable.ic_warn),
    CONFIG("Config", R.drawable.ic_chip),
    VALEURS("Valeurs", R.drawable.ic_rpm),
    CONTACTEURS("Contacteurs", R.drawable.ic_plug),
    AIR("Air du moteur", R.drawable.ic_air),
    COMPTE_TOURS("Compte-tours", R.drawable.ic_rpm),
    SERIE("Série de tests", R.drawable.ic_ruler),
    TRACES("Enregistrements", R.drawable.ic_file),
    TRAMES("Trames", R.drawable.ic_trip),
    OPTIONS("Équipements", R.drawable.ic_gear),
    INJECTEURS("Injecteurs", R.drawable.ic_inj),
    CALCULATEUR("Carto", R.drawable.ic_chip),
    PARAMETRES("Paramètres", R.drawable.ic_gear),
    REFERENCES("Références", R.drawable.ic_book),
    RAPPORT("Signaler un problème", R.drawable.ic_warn),
    ROUTE("Route", R.drawable.ic_road),
    ROUTE_REGLAGE("Mode route", R.drawable.ic_gear),
    ROUTE_CHOIX("Valeur", R.drawable.ic_rpm),
    VALEUR("Valeur", R.drawable.ic_rpm),
    JOURNAL("Journal", R.drawable.ic_list),
    CAPTEURS("Capteurs", R.drawable.ic_pulse),
    ORGANES("Organes", R.drawable.ic_gear),
    ORGANE("Test d'organe", R.drawable.ic_gear),
    TEST_INJECTEURS("Test des injecteurs", R.drawable.ic_inj),
    CHARGE("Charge injecteurs", R.drawable.ic_inj),
    ANTIDEMARRAGE("Antidémarrage", R.drawable.ic_lock);

    val onglet get() = ordinal <= CONFIG.ordinal
}

/** Titre, précision et couleur du bandeau. */
data class Bandeau(val titre: String, val detail: String = "", val couleur: Int = Teinte.SOMBRE)

/** Bande d'état sous le bandeau ; `cible` : page ouverte en la touchant. */
data class Bande(val texte: String, val fondu: Int, val couleur: Int, val cible: Page? = null)

/**
 * Un écran : un bandeau d'état, un contenu reconstruit quand les données
 * changent, et des commandes fixes en bas (un appui n'est pas interrompu).
 */
/** Opacité d'une valeur qui n'est pas lue en direct. */
const val PALE = 0.45f

abstract class Ecran(protected val a: Actions) {
    protected val ui = a.ui
    protected val corps = ui.colonne()
    protected val pied = ui.ligne()
    private val tete = ui.ligne()
    private val bande = ui.ligne()
    private var vu: Any? = null
    /** Bouton du mode route dans le bandeau. */
    protected open val modeRoute = false
    /** La bande rouge rappelle l'enregistrement en cours et mène aux trames. */
    protected open val rappel = false
    protected open val retour = false
    /** Ses valeurs dépendent du programme du calculateur : le dire s'il n'a pas de profil. */
    protected open val selonProgramme = false
    /** Page ouverte par l'engrenage d'un écran avec retour. */
    protected open val reglage: Page? = null

    val vue: View by lazy {
        with(ui) {
            colonne(tete.place(), bande.place(), contenu().place(MATCH_PARENT, 0, 1f), pied.place())
        }
    }

    /** Par défaut le corps défile. */
    protected open fun contenu(): View = with(ui) {
        ScrollView(context).apply {
            isFillViewport = true
            addView(corps.apply { setPadding(dp(12), 0, dp(12), dp(8)) })
        }
    }

    protected abstract fun bandeau(): Bandeau
    /** Ce dont dépend l'affichage ; tant que rien ne change, rien n'est reconstruit. */
    protected abstract fun empreinte(): Any
    protected abstract fun dessiner()
    protected open fun commandes() {}

    fun actualiser() {
        commandes()
        dessinerBande()
        val b = bandeau()
        val e = listOf(b, a.simule, empreinte())
        if (e == vu) return
        vu = e
        dessinerBandeau(b)
        dessiner()
    }

    /** Texte, couleurs et destination de la bande sous le bandeau, ou `null`. */
    protected open fun bande(): Bande? = when {
        rappel && Trajet.actif -> Bande("●  ENREGISTREMENT ${Trajet.duree()}", Teinte.ERREUR, Teinte.FOND, Page.TRAMES)
        else -> nonVerifie()
    }

    protected fun nonVerifie(): Bande? = if (selonProgramme && Validation.profil == false) {
        Bande("PROGRAMME NON VÉRIFIÉ", Teinte.FOND_ATTENTION, Teinte.TEXTE)
    } else {
        null
    }

    private var vueBande: Bande? = null

    private fun dessinerBande() = with(ui) {
        val b = bande()
        bande.visibility = if (b == null) View.GONE else View.VISIBLE
        if (b == null || b == vueBande) return@with
        vueBande = b
        bande.removeAllViews()
        bande.setBackgroundColor(b.fondu)
        bande.setPadding(dp(16), 0, dp(16), 0)
        bande.minimumHeight = dp(if (b.cible == null) 36 else 52)
        bande.addView(texte(b.texte, 15f, b.couleur, gras).place(0, poids = 1f))
        if (b.cible != null) {
            bande.addView(texte("›", 24f, b.couleur).place(WRAP_CONTENT))
            bande.setOnClickListener { a.aller(b.cible) }
        } else {
            bande.setOnClickListener(null)
            bande.isClickable = false
        }
    }

    private fun dessinerBandeau(b: Bandeau) = with(ui) {
        // En mode simulé, le bandeau passe en jaune et le dit à côté de l'engrenage ; une alarme reste rouge.
        val jaune = a.simule && b.couleur != Teinte.ERREUR
        val encre = if (jaune) Teinte.TEXTE else Teinte.FOND
        fun touche(icone: Int, nom: String, action: () -> Unit) = FrameLayout(context).apply {
            contentDescription = nom
            addView(icone(icone, encre), FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
            setOnClickListener { action() }
        }.place(dp(56), dp(56))
        tete.removeAllViews()
        tete.setBackgroundColor(if (jaune) Teinte.SIMULE else b.couleur)
        tete.minimumHeight = dp(72)
        tete.setPadding(dp(if (retour) 4 else 16), dp(6), dp(if (retour) 16 else 4), dp(6))
        if (retour) tete.addView(touche(R.drawable.ic_back, "Retour") { a.retour() })
        val titres = colonne(texte(b.titre.uppercase(), 22f, encre, gras))
        if (b.detail.isNotEmpty()) titres.addView(texte(b.detail, 15f, encre).place(haut = 4))
        tete.addView(titres.place(0, poids = 1f))
        if (modeRoute) tete.addView(touche(R.drawable.ic_road, "Mode route") { a.aller(Page.ROUTE) })
        val cible = if (retour) reglage else Page.PARAMETRES
        if (a.simule) tete.addView(texte("SIMULÉ", 16f, encre, gras).apply { setPadding(0, 0, dp(if (cible == null) 8 else 0), 0) }.place(WRAP_CONTENT, gauche = 6))
        if (cible != null) tete.addView(touche(R.drawable.ic_gear, cible.libelle) { a.aller(cible) })
    }

    protected fun commander(vararg boutons: Bouton) = with(ui) {
        pied.setPadding(dp(12), dp(8), dp(12), dp(10))
        boutons.forEachIndexed { i, b -> pied.addView(b.vue.place(0, MATCH_PARENT, 1f, gauche = if (i > 0) 10 else 0)) }
    }

    protected fun ajouter(vue: View, haut: Int = 0) {
        with(ui) { corps.addView(vue.place(haut = haut)) }
    }

    protected fun note(contenu: String, haut: Int = 10) = ajouter(
        ui.texte(contenu, 15f, Teinte.DISCRET).apply { setLineSpacing(0f, 1.2f) },
        haut,
    )

    /** Grise ce qui n'est pas en direct : une valeur absente ou ancienne ne trompe pas. */
    protected fun griser(direct: Boolean) {
        corps.alpha = if (direct) 1f else PALE
    }

    /** Ligne « nom … état » des lectures en clair. */
    protected fun rang(libelle: String, valeur: String, actif: Boolean, detail: String = "") = with(ui) {
        val noms = colonne(texte(libelle))
        if (detail.isNotEmpty()) noms.addView(texte(detail, 14f, Teinte.DISCRET).place(haut = 2))
        val contenu = ligne(noms.place(0, poids = 1f)).apply { minimumHeight = dp(52) }
        contenu.addView(texte(valeur, 16f, if (actif) Teinte.BON else Teinte.DISCRET, gras).place(WRAP_CONTENT, gauche = 10))
        ajouter(colonne(contenu, filet()))
    }

    /** État vide : icône, titre et une ligne, au centre de la place restante. */
    protected fun etatVide(icone: Int, titre: String, ligne: String): View = with(ui) {
        val bloc = colonne(
            pastille(icone, Teinte.TRAIT_FORT, 72),
            texte(titre, 20f, police = gras).apply { gravity = Gravity.CENTER }.place(haut = 12),
            texte(ligne, 16f, Teinte.DISCRET).apply { gravity = Gravity.CENTER }.place(haut = 4),
        )
        bloc.gravity = Gravity.CENTER
        bloc.setPadding(dp(12), dp(16), dp(12), dp(16))
        for (i in 0 until bloc.childCount) {
            (bloc.getChildAt(i).layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
        }
        bloc
    }

    protected fun vide(icone: Int, titre: String, ligne: String) {
        with(ui) { corps.addView(etatVide(icone, titre, ligne).place(MATCH_PARENT, 0, 1f)) }
    }

    /** Grille de cases, deux par rangée. */
    protected fun grille(cases: List<View>) = with(ui) {
        colonne().apply {
            cases.chunked(2).forEach { paire ->
                val rangee = ligne()
                paire.forEachIndexed { i, c ->
                    rangee.addView(c.place(0, MATCH_PARENT, 1f, gauche = if (i > 0) 8 else 0))
                }
                addView(rangee.place(haut = 8))
            }
        }
    }

    protected fun alarme(): String? = a.seuils.let { s ->
        listOf("liquide" to "Liquide", "batterie" to "Batterie").firstNotNullOfOrNull { (id, nom) ->
            val m = Trajet.mesures[id]
            s.depasse(m)?.let { "$nom ${m!!.lisible} ${m.unite}" }
        }
    }
}

class EcranCable(a: Actions) : Ecran(a) {
    private val principal = ui.bouton("Connexion", R.drawable.ic_redo, true) {
        if (!a.simule && a.cableBranche() && !a.cableAutorise()) a.autoriserCable() else a.tester()
    }

    init {
        commander(principal)
    }

    private fun pret() = Validation.de(Etape.SESSION) == Pas.OK
    private fun echec() = Etape.values().any { Validation.de(it) == Pas.ECHEC }

    override fun bandeau() = when {
        a.enEssai() -> Bandeau("Connexion en cours", if (a.simule) "Calculateur simulé" else "Contact mis")
        pret() -> Bandeau("Connecté", if (a.simule) "Calculateur simulé" else "Calculateur joint", Teinte.BON)
        a.simule && !echec() -> Bandeau("Connexion", "Sans cordon ni voiture")
        Validation.de(Etape.ECHO) == Pas.ECHEC -> Bandeau("Pas d'écho", "Brancher la prise OBD, contact mis", Teinte.ERREUR)
        echec() -> Bandeau("Connexion non aboutie", "Voir ci-dessous", Teinte.ERREUR)
        a.cableBranche() -> Bandeau("Cordon branché", "Contact mis, se connecter")
        else -> Bandeau("Aucun cordon", "Le brancher avec l'adaptateur OTG")
    }

    override fun commandes() {
        val autoriser = !a.simule && a.cableBranche() && !a.cableAutorise()
        when {
            autoriser -> principal.montrer("Autoriser le câble", R.drawable.ic_lock, true)
            pret() -> principal.montrer("Refaire", R.drawable.ic_redo, false)
            echec() -> principal.montrer("Réessayer", R.drawable.ic_redo, true)
            else -> principal.montrer("Connexion", R.drawable.ic_redo, true)
        }
        principal.actif(!a.enEssai() && !Trajet.actif)
    }

    /** Les trois premières étapes se lisent sur le téléphone, sans connexion. */
    private fun etat(e: Etape): Pas = when {
        // En simulé, le téléphone n'est pas examiné : tout vient de la connexion.
        a.simule -> Validation.de(e)
        e == Etape.USB && a.usbHote() -> Pas.OK
        e == Etape.CABLE && a.cableBranche() -> Pas.OK
        e == Etape.ACCES && a.cableBranche() && a.cableAutorise() -> Pas.OK
        else -> Validation.de(e)
    }

    override fun empreinte(): Any =
        listOf(Etape.values().map { etat(it) }, a.cleImportee(), Validation.conseil, Validation.carto, Calculateur.phase, Direct.vin)

    private fun teinte(p: Pas) = when (p) {
        Pas.OK -> Teinte.BON
        Pas.ECHEC -> Teinte.ERREUR
        Pas.ATTENTE -> Teinte.INACTIF
    }

    private fun signe(p: Pas) = when (p) {
        Pas.OK -> R.drawable.ic_ok
        Pas.ECHEC -> R.drawable.ic_ko
        Pas.ATTENTE -> R.drawable.ic_dash
    }

    /** Téléphone, cordon, calculateur, et l'état de chaque liaison. */
    private fun chaine(cordon: Pas, calculateur: Pas) = with(ui) {
        fun noeud(icone: Int, nom: String, pas: Pas): View {
            val cadre = FrameLayout(context)
            val fondu = when (pas) {
                Pas.OK -> Teinte.FOND_BON
                Pas.ECHEC -> Teinte.FOND_ERREUR
                Pas.ATTENTE -> Teinte.CASE
            }
            cadre.background = fond(fondu, teinte(pas), 10, 3)
            cadre.addView(icone(icone, teinte(pas)), FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
            val legende = texte(nom, 14f, police = gras).apply { gravity = Gravity.CENTER }
            return colonne(cadre.place(dp(60), dp(60)), legende.place(haut = 6)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }.place(dp(92))
        }
        fun lien(pas: Pas): View = ligne(
            View(context).apply { setBackgroundColor(teinte(pas)) }.place(0, dp(5), 1f),
            pastille(signe(pas), teinte(pas), 30),
            View(context).apply { setBackgroundColor(teinte(pas)) }.place(0, dp(5), 1f),
        ).apply { setPadding(0, 0, 0, dp(20)) }.place(0, poids = 1f)
        ligne(
            noeud(R.drawable.ic_phone, "Téléphone", etat(Etape.USB)),
            lien(cordon),
            noeud(R.drawable.ic_plug, "Cordon", cordon),
            lien(calculateur),
            noeud(R.drawable.ic_chip, "Calculateur", calculateur),
        )
    }

    /** VIN dont l'affichage en clair a été demandé. */
    private var montre: String? = null

    private fun carteVin(vin: String): Unit = with(ui) {
        val clair = montre == vin
        // `?texte|hexa` : réponse dont le VIN n'a pas été repéré.
        val brut = vin.startsWith("?")
        val masque = if (brut) "Non repéré dans la réponse" else vin.take(3) + "•".repeat(vin.length - 7) + vin.takeLast(4)
        val montrable = if (brut) vin.drop(1).replace("|", "\n\n") else vin
        val lien = texte(if (clair) "Masquer" else "Afficher", 15f, police = gras).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minimumWidth = dp(72)
            setOnClickListener {
                montre = if (clair) null else vin
                dessiner()
            }
        }
        val carte = ligne(
            colonne(
                texte("VIN enregistré dans le calculateur", 14f, Teinte.DISCRET),
                texte(if (clair) montrable else masque, if (clair && brut) 14f else 18f, police = gras).place(haut = 2),
            ).place(0, poids = 1f),
            lien.place(WRAP_CONTENT, gauche = 8),
        )
        carte.background = fond(Teinte.FOND, Teinte.TRAIT)
        carte.setPadding(dp(12), dp(6), dp(12), dp(6))
        ajouter(carte, 8)
    }

    /** La carto annoncée, et l'accès à l'écran Calculateur. */
    private fun carte() = with(ui) {
        val c = Validation.carto
        val textes = colonne(texte("Carto en place", 14f, Teinte.DISCRET))
        // Le code du programme en titre, et dessous ce qu'il désigne.
        val titre = c?.programme?.ifEmpty { "Code non lu" } ?: "Carto"
        val description = when {
            c == null -> "Lecture de la carto"
            c.famille.isEmpty() -> "Véhicule non reconnu"
            else -> listOf(c.famille, c.moteur).filter { it.isNotEmpty() }.joinToString(" · ")
        }
        textes.addView(texte(titre, 20f, police = gras).place(haut = 2))
        textes.addView(texte(description, 14f).place(haut = 2))
        val carte = ligne(
            icone(R.drawable.ic_chip).place(dp(28), dp(28)),
            textes.place(0, poids = 1f, gauche = 12),
            texte("›", 30f).place(WRAP_CONTENT, gauche = 8),
        )
        carte.background = fond(Teinte.CASE, Teinte.TEXTE)
        carte.setPadding(dp(12), dp(10), dp(12), dp(10))
        carte.setOnClickListener { a.aller(Page.CALCULATEUR) }
        ajouter(carte, 12)
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val cordon = etat(Etape.CABLE)
        val calculateur = if (etat(Etape.ECHO) == Pas.ECHEC) Pas.ECHEC else etat(Etape.SESSION)
        ajouter(chaine(cordon, calculateur), 12)
        Etape.values().forEach { e ->
            val pas = etat(e)
            val rang = ligne(
                icone(e.icone).place(dp(24), dp(24)),
                texte(e.libelle).place(0, poids = 1f, gauche = 12),
                pastille(signe(pas), teinte(pas), 30),
            ).apply { minimumHeight = dp(if (Direct.vin == null) 46 else 40) }
            if (pas == Pas.ECHEC) rang.setBackgroundColor(Teinte.FOND_ERREUR)
            // L'étape des options mène à leur écran.
            val bloc = colonne(rang)
            if (e == Etape.OPTIONS) {
                bloc.addView(texte("Voir le détail ›", 14f, police = gras).apply { setPadding(dp(36), 0, 0, dp(10)) })
                bloc.setOnClickListener { a.aller(Page.OPTIONS) }
            }
            bloc.addView(filet())
            ajouter(bloc, 0)
        }
        ajouter(
            rang(
                R.drawable.ic_key,
                "Table des clés",
                if (a.cleImportee()) "Importée" else "Absente",
                if (a.cleImportee()) Teinte.BON else Teinte.ERREUR,
                if (a.cleImportee()) null else ({ a.importerCle() }),
            ),
        )
        if (Validation.carto != null || Calculateur.phase != Phase.ACCUEIL) carte()
        Direct.vin?.let { carteVin(it) }
        if (!a.simule && echec() && Validation.conseil.isNotEmpty()) note(Validation.conseil.removePrefix("✗ "))
    }
}

private val SUITE = listOf(
    "pression_atmospherique", "air_exterieur", "pedale_piste1", "pedale_piste2", "pedale_piste3",
    "pedale_alimentation", "demande_conducteur", "erreur_regime", "equilibrage_1", "equilibrage_2",
    "equilibrage_3", "equilibrage_4", "equilibrage_5", "egr", "wastegate", "egr_admission",
)

class EcranValeurs(a: Actions) : Ecran(a) {
    override val selonProgramme = true
    override val retour = true
    override val modeRoute = true

    private val gauche = ui.bouton("") {
        when {
            Trajet.actif -> Trajet.repere()
            a.valeursEnDirect() -> a.arreterLecture()
        }
        a.actualiser()
    }
    private val droite = ui.bouton("", principal = true) {
        when {
            Trajet.actif -> a.arreterTrajet()
            a.valeursEnDirect() -> a.enregistrer()
            else -> a.lireValeurs()
        }
    }

    init {
        commander(gauche, droite)
    }

    private fun rien() = !Trajet.actif && !a.valeursEnDirect() && Trajet.mesures.isEmpty()

    override fun bandeau(): Bandeau {
        val alarme = alarme()
        val vivant = Trajet.actif || a.valeursEnDirect()
        return when {
            !vivant -> Bandeau("Valeurs", if (Trajet.mesures.isEmpty()) "Prêt" else "Lecture arrêtée")
            alarme != null -> Bandeau("Alarme", alarme, Teinte.ERREUR)
            Trajet.mesures.isEmpty() || Trajet.actif && !Trajet.liaison() ->
                Bandeau("Connexion…", "Pas encore de réponse", Teinte.ATTENTION)
            a.simule -> Bandeau("Valeurs", "Simulées")
            else -> Bandeau("En direct", couleur = Teinte.BON)
        }
    }

    override fun bande(): Bande? = when {
        Trajet.actif -> Bande("●  ENREGISTREMENT ${Trajet.duree()} · trames", Teinte.ERREUR, Teinte.FOND, Page.TRAMES)
        nonVerifie() != null -> nonVerifie()
        a.valeursEnDirect() -> Bande("NON ENREGISTRÉ", Teinte.FOND_ATTENTION, Teinte.TEXTE)
        else -> null
    }

    override fun commandes() {
        val direct = a.valeursEnDirect()
        gauche.visible(Trajet.actif || direct)
        if (Trajet.actif) gauche.montrer("Repère", R.drawable.ic_flag) else gauche.montrer("Arrêter", R.drawable.ic_stop)
        when {
            Trajet.actif -> droite.montrer("Terminer", R.drawable.ic_stop)
            direct -> droite.montrer("Enregistrer", R.drawable.ic_play)
            else -> droite.montrer("Lire", R.drawable.ic_play)
        }
        droite.actif(Trajet.actif || direct || !a.enEssai())
        // Seul, le bouton de droite prend toute la largeur.
        (droite.vue.layoutParams as LinearLayout.LayoutParams).leftMargin = if (Trajet.actif || direct) ui.dp(10) else 0
    }

    override fun empreinte(): Any = listOf(Historique.version, a.seuils, rien(), Trajet.actif, a.valeursEnDirect())

    private var tuiles: List<Tuile> = emptyList()
    private var disposition: List<String>? = null

    override fun dessiner() = with(ui) {
        val suite = SUITE.filter { Historique.connue(it) }
        if (suite != disposition) {
            disposition = suite
            corps.removeAllViews()
            fun tuile(id: String, libelle: String, taille: Float, icone: Int) = Tuile(a, id, libelle, icone, taille)
            val regime = tuile("regime", "Régime", 72f, R.drawable.ic_rpm)
            val moteur = listOf(
                tuile("vitesse", "Vitesse", 42f, R.drawable.ic_speed),
                tuile("liquide", "Liquide refroid.", 42f, R.drawable.ic_temp),
                tuile("pression_collecteur", "Pression turbo", 42f, R.drawable.ic_turbo),
                tuile("air_admission", "Air admission", 42f, R.drawable.ic_air),
                tuile("batterie", "Batterie", 42f, R.drawable.ic_batt),
                tuile("debit_air", "Débit d'air", 42f, R.drawable.ic_air),
                tuile("carburant", "Carburant", 42f, R.drawable.ic_fuel),
                tuile("debit_injecte", "Débit injecté", 42f, R.drawable.ic_inj),
            )
            val autres = suite.map { tuile(it, Historique.derniere(it, null)?.nom ?: it, 28f, 0) }
            tuiles = listOf(regime) + moteur + autres
            ajouter(grille(listOf(regime.vue)))
            ajouter(grille(moteur.map { it.vue }))
            if (autres.isNotEmpty()) {
                ajouter(rubrique("Autres mesures"))
                ajouter(grille(autres.map { it.vue }))
                if (suite.any { Historique.derniere(it, null)?.reserve?.isNotEmpty() == true }) {
                    note("? : valeur à vérifier (source unique ou incertaine).")
                }
            }
        }
        val direct = Trajet.actif || a.valeursEnDirect()
        tuiles.forEach {
            it.maj()
            it.vue.alpha = if (direct && !it.vide) 1f else PALE
        }
    }
}

private enum class Filtre(val libelle: String, val garder: (Genre) -> Boolean) {
    TOUT("Tout", { it != Genre.TRAME }),
    ALARMES("Alarmes", { it == Genre.ERREUR || it == Genre.ALARME || it == Genre.REPERE }),
    TRAMES("Trames", { it == Genre.TRAME }),
}

/** Journal du trajet : une liste, qui suit la dernière ligne tant qu'on est en bas. */
private class Journal(private val ui: Ui) : BaseAdapter() {
    var lignes: List<Entree> = emptyList()
    private var touchee: Entree? = null

    fun toucher(position: Int) {
        val e = lignes.getOrNull(position) ?: return
        if (e.trame.isEmpty()) return
        touchee = if (touchee === e) null else e
        notifyDataSetChanged()
    }

    override fun getCount() = lignes.size
    override fun getItem(position: Int) = lignes[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = with(ui) {
        val e = lignes[position]
        val (icone, teinte, fondu) = when (e.genre) {
            Genre.BON -> Triple(R.drawable.ic_ok, Teinte.BON, 0)
            Genre.ERREUR -> Triple(R.drawable.ic_ko, Teinte.ERREUR, Teinte.FOND_ERREUR)
            Genre.ALARME -> Triple(R.drawable.ic_warn, Teinte.ERREUR, Teinte.FOND_ATTENTION)
            Genre.REPERE -> Triple(R.drawable.ic_flag, Teinte.REPERE, Teinte.FOND_REPERE)
            Genre.VALEURS -> Triple(R.drawable.ic_rpm, Teinte.DISCRET, 0)
            Genre.EVENEMENT -> Triple(R.drawable.ic_trip, Teinte.REPERE, 0)
            Genre.TRAME -> Triple(0, Teinte.DISCRET, 0)
        }
        val rang = ligne()
        if (icone != 0) rang.addView(icone(icone, teinte).place(dp(18), dp(18)))
        rang.addView(texte(e.heure, 13f, Teinte.DISCRET, console).place(WRAP_CONTENT, gauche = if (icone != 0) 8 else 0))
        rang.addView(
            texte(e.texte, if (e.genre == Genre.TRAME) 13f else 15f, police = if (e.genre == Genre.TRAME) console else moyen)
                .place(0, poids = 1f, gauche = 8),
        )
        val bloc = colonne(rang.apply { minimumHeight = dp(30) })
        if (e === touchee) bloc.addView(texte(e.trame, 13f, Teinte.DISCRET, console).place(haut = 2, gauche = 26))
        bloc.setBackgroundColor(fondu)
        bloc.marges(12, 2)
    }
}

class EcranTrames(a: Actions) : Ecran(a) {
    override val retour = true
    private var versTraces = false
    private var filtre = Filtre.TOUT
    private val mesuresVue = ui.colonne()
    private val tuiles by lazy {
        listOf(
            Tuile(a, "regime", "Régime", R.drawable.ic_rpm, 32f),
            Tuile(a, "vitesse", "Vitesse", R.drawable.ic_speed, 32f),
            Tuile(a, "liquide", "Liquide", R.drawable.ic_temp, 32f),
            Tuile(a, "pression_collecteur", "Turbo", R.drawable.ic_turbo, 32f),
        )
    }
    private val grilleMesures by lazy { grille(tuiles.map { it.vue }) }
    private val filtres = ui.ligne()
    private val journal = Journal(ui)
    private val liste = ListView(ui.context).apply {
        adapter = journal
        divider = null
        transcriptMode = ListView.TRANSCRIPT_MODE_NORMAL
        isStackFromBottom = true
        setOnItemClickListener { _, _, position, _ -> journal.toucher(position) }
    }
    private val repere = ui.bouton("Repère", R.drawable.ic_flag) { Trajet.repere() }
    private val commande = ui.bouton("Terminer", R.drawable.ic_stop, true) {
        if (Trajet.actif) {
            versTraces = true
            a.arreterTrajet()
        } else {
            a.aller(Page.TRACES)
        }
    }
    private var vuJournal: Any? = null
    private val accueil = etatVide(R.drawable.ic_trip, "Rien en cours", "Lance-en un depuis Valeurs.")

    private fun rienEnCours() = !Trajet.actif && Trajet.dureeS() == 0L && Trajet.journal { true }.isEmpty()

    init {
        commander(repere, commande)
    }

    override fun contenu(): View = with(ui) {
        colonne(
            mesuresVue.apply { setPadding(dp(12), 0, dp(12), dp(8)) }.place(),
            filtres.apply { setPadding(dp(12), 0, dp(12), 0) }.place(),
            liste.place(MATCH_PARENT, 0, 1f),
            accueil.place(MATCH_PARENT, 0, 1f),
        )
    }

    override fun bandeau(): Bandeau {
        if (!Trajet.actif) {
            return Bandeau("Trames", if (Trajet.dureeS() > 0) "Terminé, ${Trajet.duree()}" else "Aucun enregistrement")
        }
        val alarme = alarme()
        val detail = alarme ?: if (Trajet.liaison()) "Liaison bonne" else "Pas de réponse du calculateur"
        return Bandeau("● Trames ${Trajet.duree()}", detail, Teinte.ERREUR)
    }

    override fun commandes() {
        if (Trajet.actif) {
            commande.montrer("Terminer", R.drawable.ic_stop)
        } else {
            commande.montrer("Enregistrements", R.drawable.ic_file)
            if (versTraces) {
                versTraces = false
                ui.context.mainExecutor.execute { a.aller(Page.TRACES) }
            }
        }
        repere.visible(Trajet.actif)
        val rien = rienEnCours()
        accueil.visibility = if (rien) View.VISIBLE else View.GONE
        listOf(mesuresVue, filtres, liste).forEach { it.visibility = if (rien) View.GONE else View.VISIBLE }
        val vu = listOf(Trajet.version, filtre)
        if (vu != vuJournal) {
            vuJournal = vu
            journal.lignes = Trajet.journal(filtre.garder)
            journal.notifyDataSetChanged()
        }
    }

    override fun empreinte(): Any = listOf(
        Historique.version, Trajet.mesures, a.seuils, filtre, Trajet.cycles, Trajet.erreurs, Trajet.sessions, Trajet.traceur != null,
    )

    override fun dessiner() = with(ui) {
        mesuresVue.removeAllViews()
        mesuresVue.addView(grilleMesures)
        tuiles.forEach { it.maj() }
        val octets = Trajet.traceur?.octets
        val taille = when {
            octets == null -> ""
            octets < 1_000_000 -> " · ${octets / 1000} ko"
            else -> " · %.1f Mo".format(octets / 1e6)
        }
        val reprises = (Trajet.sessions - 1).coerceAtLeast(0)
        mesuresVue.addView(
            texte("${Trajet.cycles} cycles · ${Trajet.erreurs} erreurs · $reprises reprises$taille", 14f, Teinte.DISCRET)
                .place(haut = 8),
        )
        filtres.removeAllViews()
        Filtre.values().forEach { f ->
            val choisi = f == filtre
            val t = texte(f.libelle, 15f, if (choisi) Teinte.FOND else Teinte.TEXTE, gras)
            t.gravity = Gravity.CENTER
            t.background = fond(if (choisi) Teinte.TEXTE else Teinte.BOUTON, Teinte.TRAIT_FORT, 0, 1)
            t.setOnClickListener {
                filtre = f
                actualiser()
            }
            filtres.addView(t.place(0, dp(48), 1f))
        }
    }
}

class EcranDefauts(a: Actions) : Ecran(a) {
    override val rappel = true
    private var deplie = setOf<String>()
    private val commande = ui.bouton("Lire les erreurs", R.drawable.ic_redo, true) { a.lireDefauts() }
    private val effacer = ui.bouton("Effacer…", R.drawable.ic_trash, couleur = Teinte.ERREUR) { a.effacerDefauts() }

    init {
        commander(commande, effacer)
    }

    override fun bandeau(): Bandeau {
        bandeauEffacement()?.let { return it }
        val d = Trajet.defauts ?: return Bandeau("Erreurs", if (a.enEssai()) "Lecture en cours" else "Pas encore lues")
        val presents = d.count { it.etat == "present" }
        val autres = "${d.count { it.etat == "memorise" }.let { "$it mémorisée${if (it > 1) "s" else ""}" }} · ${d.count { it.etat == "inconnu" }} à l'état inconnu"
        return when {
            d.isEmpty() -> Bandeau("Aucune erreur", "Lu à ${Trajet.heureDefauts}", Teinte.BON)
            presents > 0 -> Bandeau("$presents erreur${if (presents > 1) "s" else ""} présente${if (presents > 1) "s" else ""}", autres, Teinte.ERREUR)
            else -> Bandeau("Aucune erreur présente", autres, Teinte.ATTENTION)
        }
    }

    private fun bandeauEffacement(): Bandeau? {
        val e = Trajet.effacement
        if (e == null) return null
        val apres = Trajet.defauts?.size ?: 0
        return when (e.verdict) {
            "fait" -> if (apres == 0) {
                Bandeau("Erreurs effacées", "${e.avant} avant · aucun après", Teinte.BON)
            } else {
                Bandeau("$apres erreur${if (apres > 1) "s revenues" else " revenue"}", "${e.avant} avant · relus après", Teinte.ERREUR)
            }
            "incertain" -> Bandeau("Effacement à vérifier", "Envoyé, relecture impossible", Teinte.ATTENTION)
            else -> Bandeau("Pas effacé", if (e.verdict == "refuse") "Le calculateur a refusé" else e.motif, Teinte.ATTENTION)
        }
    }

    override fun commandes() {
        val liste = Trajet.defauts
        val efface = !liste.isNullOrEmpty() && Trajet.effacement?.verdict != "fait"
        effacer.visible(efface)
        effacer.actif(!a.enEssai() && !Trajet.actif)
        val relire = if (efface) "Relire" else "Relire les erreurs"
        commande.montrer(if (liste == null) "Lire les erreurs" else relire, R.drawable.ic_redo)
        // Pendant un enregistrement, le cœur relit les défauts de lui-même.
        commande.actif(!a.enEssai() && !Trajet.actif)
    }

    override fun empreinte(): Any =
        listOf(Trajet.defauts, deplie, Trajet.actif, Trajet.heureDefauts, Trajet.effacement, a.enEssai())

    private fun icone(libelle: String) = when {
        libelle.contains("njecteur") -> R.drawable.ic_inj
        libelle.contains("empérature") -> R.drawable.ic_temp
        libelle.contains("vitesse du véhicule") -> R.drawable.ic_speed
        libelle.contains("compte-tours") || libelle.contains("égime") -> R.drawable.ic_rpm
        libelle.contains("urbo") || libelle.contains("Wastegate") -> R.drawable.ic_turbo
        libelle.contains("air") -> R.drawable.ic_air
        libelle.contains("atterie") -> R.drawable.ic_batt
        else -> R.drawable.ic_warn
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val defauts = Trajet.defauts
        if (defauts == null) {
            vide(R.drawable.ic_warn, "Pas encore lues", "Contact mis, puis lire.")
            return
        }
        listOf(
            Triple("present", "Présentes maintenant", Teinte.ERREUR),
            Triple("memorise", "Mémorisées", Teinte.ATTENTION),
            Triple("inconnu", "État inconnu", Teinte.TEXTE),
        ).forEach { (etat, libelle, couleur) ->
            val groupe = defauts.filter { it.etat == etat }
            if (groupe.isEmpty()) return@forEach
            ajouter(rubrique("$libelle · ${groupe.size}", couleur))
            val tout = etat == "present" || etat in deplie || groupe.size <= 4
            (if (tout) groupe else groupe.take(3)).forEach { d ->
                val textes = colonne(texte(d.libelle).apply { setLineSpacing(0f, 1.1f) })
                if (d.reserve.isNotEmpty()) textes.addView(texte(d.reserve, 14f, Teinte.DISCRET).place(haut = 3))
                val rang = ligne(
                    View(context).apply { setBackgroundColor(couleur) }.place(dp(6), MATCH_PARENT),
                    icone(icone(d.libelle), couleur).place(dp(22), dp(22), gauche = 8),
                    texte(d.code, 16f, couleur, chiffres).place(dp(52), gauche = 8),
                    textes.apply { setPadding(0, dp(9), 0, dp(9)) }.place(0, poids = 1f),
                )
                if (etat == "present") rang.setBackgroundColor(Teinte.FOND_ERREUR)
                ajouter(colonne(rang, filet()))
            }
            if (!tout) {
                val plus = texte("Voir les ${groupe.size - 3} autres", 16f, police = gras)
                plus.gravity = Gravity.CENTER
                plus.minHeight = dp(52)
                plus.setOnClickListener {
                    deplie = deplie + etat
                    actualiser()
                }
                ajouter(colonne(plus.place(), filet()))
            }
        }
        if (Trajet.actif) note("Mis à jour pendant l'enregistrement.")
        when (Trajet.effacement?.verdict) {
            "fait" -> note("Les autres peuvent revenir en roulant : relis après un trajet.")
            "refuse", "impossible" -> note("Rien n'a changé. ${Trajet.effacement?.conseil.orEmpty()}".trim())
            "incertain" -> note("Liste d'avant : relis les erreurs.")
        }
        note("Lu à ${Trajet.heureDefauts}.")
    }
}
