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
    /** Options, contacteurs ou air ([Coeur]). */
    fun lire(mode: Int)
    /** Demande confirmation, puis commande le compte-tours. */
    fun testerCompteTours()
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

/** Les cinq premières pages sont les onglets, parcourus aussi par balayage. */
enum class Page(val libelle: String, val icone: Int) {
    CABLE("Connexion", R.drawable.ic_plug),
    VALEURS("Valeurs", R.drawable.ic_rpm),
    TRAJET("Trajet", R.drawable.ic_trip),
    DEFAUTS("Défauts", R.drawable.ic_warn),
    TRACES("Trajets", R.drawable.ic_file),
    PARAMETRES("Paramètres", R.drawable.ic_gear),
    REFERENCES("Références", R.drawable.ic_book),
    CALCULATEUR("Calculateur", R.drawable.ic_chip),
    RAPPORT("Signaler un problème", R.drawable.ic_warn),
    ROUTE("Route", R.drawable.ic_road),
    ROUTE_REGLAGE("Mode route", R.drawable.ic_gear),
    ROUTE_CHOIX("Valeur", R.drawable.ic_rpm),
    VALEUR("Valeur", R.drawable.ic_rpm),
    JOURNAL("Journal", R.drawable.ic_list),
    SERIE("Série de tests", R.drawable.ic_list),
    OPTIONS("Options", R.drawable.ic_chip),
    AIR("Air du moteur", R.drawable.ic_air),
    COMPTE_TOURS("Test compte-tours", R.drawable.ic_rpm);

    val onglet get() = ordinal <= TRACES.ordinal
}

/** Titre, précision et couleur du bandeau. */
data class Bandeau(val titre: String, val detail: String = "", val couleur: Int = Teinte.SOMBRE)

/**
 * Un écran : un bandeau d'état, un contenu reconstruit quand les données
 * changent, et des commandes fixes en bas (un appui n'est pas interrompu).
 */
abstract class Ecran(protected val a: Actions) {
    protected val ui = a.ui
    protected val corps = ui.colonne()
    protected val pied = ui.ligne()
    private val tete = ui.ligne()
    private var vu: Any? = null
    protected open val retour = false
    /** Page ouverte par l'engrenage d'un écran avec retour. */
    protected open val reglage: Page? = null

    val vue: View by lazy {
        with(ui) {
            colonne(tete.place(), contenu().place(MATCH_PARENT, 0, 1f), pied.place())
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
        val b = bandeau()
        val e = listOf(b, empreinte())
        if (e == vu) return
        vu = e
        dessinerBandeau(b)
        dessiner()
    }

    private fun dessinerBandeau(b: Bandeau) = with(ui) {
        fun touche(icone: Int, nom: String, action: () -> Unit) = FrameLayout(context).apply {
            contentDescription = nom
            addView(icone(icone, Teinte.FOND), FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
            setOnClickListener { action() }
        }.place(dp(56), dp(56))
        tete.removeAllViews()
        tete.setBackgroundColor(b.couleur)
        tete.minimumHeight = dp(72)
        tete.setPadding(dp(if (retour) 4 else 16), dp(6), dp(if (retour) 16 else 4), dp(6))
        if (retour) tete.addView(touche(R.drawable.ic_back, "Retour") { a.retour() })
        val titres = colonne(texte(b.titre.uppercase(), 22f, Teinte.FOND, gras))
        if (b.detail.isNotEmpty()) titres.addView(texte(b.detail, 15f, Teinte.FOND).place(haut = 4))
        tete.addView(titres.place(0, poids = 1f))
        if (!retour) tete.addView(touche(R.drawable.ic_road, "Mode route") { a.aller(Page.ROUTE) })
        val cible = if (retour) reglage else Page.PARAMETRES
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
        when {
            !a.simule && a.cableBranche() && !a.cableAutorise() -> a.autoriserCable()
            pret() -> a.aller(Page.VALEURS)
            else -> a.tester()
        }
    }
    private val refaire = ui.bouton("Refaire", R.drawable.ic_redo) { a.tester() }

    init {
        commander(refaire, principal)
    }

    private fun pret() = a.simule || Validation.de(Etape.SESSION) == Pas.OK
    private fun echec() = Etape.values().any { Validation.de(it) == Pas.ECHEC }

    override fun bandeau() = when {
        a.simule -> Bandeau("Connexion simulée", "Sans cordon ni voiture")
        a.enEssai() -> Bandeau("Connexion en cours", "Contact mis")
        Validation.de(Etape.SESSION) == Pas.OK -> Bandeau("Connecté", "Calculateur joint", Teinte.BON)
        Validation.de(Etape.ECHO) == Pas.ECHEC -> Bandeau("Pas d'écho", "Brancher la prise OBD, contact mis", Teinte.ERREUR)
        echec() -> Bandeau("Connexion non aboutie", "Voir ci-dessous", Teinte.ERREUR)
        a.cableBranche() -> Bandeau("Cordon branché", "Contact mis, se connecter")
        else -> Bandeau("Aucun cordon", "Le brancher avec l'adaptateur OTG")
    }

    override fun commandes() {
        val autoriser = !a.simule && a.cableBranche() && !a.cableAutorise()
        val testReussi = pret() && !a.simule
        when {
            autoriser -> principal.montrer("Autoriser le câble", R.drawable.ic_lock)
            pret() -> principal.montrer("Voir les valeurs", R.drawable.ic_rpm)
            echec() -> principal.montrer("Réessayer", R.drawable.ic_redo)
            else -> principal.montrer("Connexion", R.drawable.ic_redo)
        }
        // En mode simulé, la connexion reste possible : il donne la carto, donc l'accès au Calculateur.
        refaire.montrer(if (a.simule) "Connexion" else "Refaire", R.drawable.ic_redo)
        refaire.visible(testReussi || a.simule)
        val libre = !a.enEssai() && !Trajet.actif
        principal.actif(libre || pret())
        refaire.actif(libre)
    }

    /** Les trois premières étapes se lisent sur le téléphone, sans connexion. */
    private fun etat(e: Etape): Pas = when {
        a.simule -> Pas.ATTENTE
        e == Etape.USB && a.usbHote() -> Pas.OK
        e == Etape.CABLE && a.cableBranche() -> Pas.OK
        e == Etape.ACCES && a.cableBranche() && a.cableAutorise() -> Pas.OK
        else -> Validation.de(e)
    }

    override fun empreinte(): Any =
        listOf(Etape.values().map { etat(it) }, a.cleImportee(), Validation.conseil, Validation.carto, Calculateur.phase)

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

    /** La carto annoncée, et l'accès à l'écran Calculateur. */
    private fun carte() = with(ui) {
        val c = Validation.carto
        val textes = colonne(texte("Carto en place", 14f, Teinte.DISCRET))
        val titre = when {
            c == null -> "Calculateur"
            c.moteur.isEmpty() -> "Code inconnu"
            else -> "Prévue pour un ${c.moteur}"
        }
        textes.addView(texte(titre, 20f, police = gras).place(haut = 2))
        textes.addView(texte(c?.famille?.ifEmpty { "Véhicule non reconnu" } ?: "Lecture de la carto", 14f).place(haut = 2))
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
            ).apply { minimumHeight = dp(46) }
            if (pas == Pas.ECHEC) rang.setBackgroundColor(Teinte.FOND_ERREUR)
            // L'étape des options mène à leur écran.
            if (e == Etape.OPTIONS) {
                rang.addView(texte("›", 22f, Teinte.DISCRET).place(WRAP_CONTENT, gauche = 10))
                rang.setOnClickListener { a.aller(Page.OPTIONS) }
            }
            val bloc = colonne(rang)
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
        if (!a.simule && echec() && Validation.conseil.isNotEmpty()) note(Validation.conseil.removePrefix("✗ "))
        ajouter(rang(R.drawable.ic_air, "Air du moteur") { a.aller(Page.AIR) })
        ajouter(rang(R.drawable.ic_list, "Série de tests") { a.aller(Page.SERIE) })
        ajouter(rang(R.drawable.ic_warn, "Signaler un problème") { a.aller(Page.RAPPORT) })
    }
}

/** Bouton de l'enregistrement, le même sur les écrans Valeurs et Trajet. */
private fun Bouton.enregistrement(a: Actions) {
    if (Trajet.actif) {
        montrer("Terminer", R.drawable.ic_stop, true)
    } else {
        montrer("Démarrer l'enregistrement", R.drawable.ic_play, false)
    }
    actif(!a.enEssai())
}

private val SUITE = listOf(
    "pression_atmospherique", "air_exterieur", "pedale_piste1", "pedale_piste2", "pedale_piste3",
    "pedale_alimentation", "demande_conducteur", "erreur_regime", "equilibrage_1", "equilibrage_2",
    "equilibrage_3", "equilibrage_4", "equilibrage_5", "egr", "wastegate", "egr_admission",
)

class EcranValeurs(a: Actions) : Ecran(a) {
    private val commande = ui.bouton("") { if (Trajet.actif) a.arreterTrajet() else a.demarrerTrajet() }

    init {
        commander(commande)
    }

    override fun bandeau(): Bandeau {
        val alarme = alarme()
        return when {
            !Trajet.actif -> Bandeau("Valeurs", "À l'arrêt")
            alarme != null -> Bandeau("Alarme", alarme, Teinte.ERREUR)
            !Trajet.liaison() -> Bandeau("Connexion…", "Pas encore de réponse", Teinte.ATTENTION)
            Trajet.simule -> Bandeau("Valeurs simulées", "Enregistrement ${Trajet.duree()}")
            else -> Bandeau("En direct", "Enregistrement ${Trajet.duree()}", Teinte.BON)
        }
    }

    override fun commandes() = commande.enregistrement(a)

    override fun empreinte(): Any = listOf(Historique.version, a.seuils)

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
        tuiles.forEach { it.maj() }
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

class EcranTrajet(a: Actions) : Ecran(a) {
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
    private val commande = ui.bouton("") { if (Trajet.actif) a.arreterTrajet() else a.demarrerTrajet() }
    private var vuJournal: Any? = null
    private val accueil = etatVide(R.drawable.ic_trip, "Rien en cours", "Démarre l'enregistrement.")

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
            return Bandeau("Trajet", if (Trajet.dureeS() > 0) "Terminé, ${Trajet.duree()}" else "Prêt à enregistrer")
        }
        val alarme = alarme()
        val detail = alarme ?: if (Trajet.liaison()) "Liaison bonne" else "Pas de réponse du calculateur"
        return Bandeau("● Enregistre ${Trajet.duree()}", detail, Teinte.ERREUR)
    }

    override fun commandes() {
        commande.enregistrement(a)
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
    private var deplie = setOf<String>()
    private val commande = ui.bouton("Lire les défauts", R.drawable.ic_redo, true) { a.lireDefauts() }
    private val effacer = ui.bouton("Effacer…", R.drawable.ic_trash, couleur = Teinte.ERREUR) { a.effacerDefauts() }

    init {
        commander(commande, effacer)
    }

    override fun bandeau(): Bandeau {
        bandeauEffacement()?.let { return it }
        val d = Trajet.defauts ?: return Bandeau("Défauts", if (a.enEssai()) "Lecture en cours" else "Pas encore lus")
        val presents = d.count { it.etat == "present" }
        val autres = "${d.count { it.etat == "memorise" }} mémorisés · ${d.count { it.etat == "inconnu" }} à l'état inconnu"
        return when {
            d.isEmpty() -> Bandeau("Aucun défaut", "Lu à ${Trajet.heureDefauts}", Teinte.BON)
            presents > 0 -> Bandeau("$presents défaut${if (presents > 1) "s" else ""} présent${if (presents > 1) "s" else ""}", autres, Teinte.ERREUR)
            else -> Bandeau("Aucun défaut présent", autres, Teinte.ATTENTION)
        }
    }

    private fun bandeauEffacement(): Bandeau? {
        val e = Trajet.effacement
        if (e == null) return null
        val apres = Trajet.defauts?.size ?: 0
        return when (e.verdict) {
            "fait" -> if (apres == 0) {
                Bandeau("Défauts effacés", "${e.avant} avant · aucun après", Teinte.BON)
            } else {
                Bandeau("$apres défaut${if (apres > 1) "s revenus" else " revenu"}", "${e.avant} avant · relus après", Teinte.ERREUR)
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
        val relire = if (efface) "Relire" else "Relire les défauts"
        commande.montrer(if (liste == null) "Lire les défauts" else relire, R.drawable.ic_redo)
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
            vide(R.drawable.ic_warn, "Pas encore lus", "Contact mis, puis lire.")
            return
        }
        listOf(
            Triple("present", "Présents maintenant", Teinte.ERREUR),
            Triple("memorise", "Mémorisés", Teinte.ATTENTION),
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
            "incertain" -> note("Liste d'avant : relis les défauts.")
        }
        note("Lu à ${Trajet.heureDefauts}.")
    }
}
