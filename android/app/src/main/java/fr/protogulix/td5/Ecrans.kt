// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

/** Ce que les écrans demandent à l'activité. */
interface Actions {
    val ui: Ui
    var simule: Boolean
    var ecranAllume: Boolean
    fun enEssai(): Boolean
    fun cableBranche(): Boolean
    fun cableAutorise(): Boolean
    fun identifiantCable(): String
    fun cleImportee(): Boolean
    fun autoriserCable()
    fun importerCle()
    fun tester()
    fun lireDefauts()
    fun demarrerTrajet()
    fun arreterTrajet()
    fun traces(): List<FichierTrace>
    fun partager(trace: FichierTrace)
    fun aller(onglet: Onglet)
}

enum class Onglet(val libelle: String, val icone: Int) {
    CABLE("Câble", R.drawable.nav_cable),
    VALEURS("Valeurs", R.drawable.nav_valeurs),
    TRAJET("Trajet", R.drawable.nav_trajet),
    DEFAUTS("Défauts", R.drawable.nav_defauts),
    TRACES("Traces", R.drawable.nav_traces),
}

/**
 * Un écran : un titre, un voyant, un contenu reconstruit quand les données
 * changent, et des commandes fixes en bas (un appui n'est pas interrompu).
 */
abstract class Ecran(protected val a: Actions, private val nom: String) {
    protected val ui = a.ui
    private val voyant = ui.colonne()
    protected val corps = ui.colonne()
    protected val pied = ui.colonne()
    private var vu: Any? = null

    val vue: View by lazy {
        with(ui) {
            val entete = ligne(
                texte(nom, 26f, police = titre).place(0, poids = 1f),
                voyant.place(WRAP_CONTENT),
            ).marges(16, 14)
            val defilement = android.widget.ScrollView(context).apply {
                addView(corps.marges(16, 12))
            }
            colonne(
                entete.place(),
                filet(),
                defilement.place(MATCH_PARENT, 0, 1f),
                pied.apply { setPadding(dp(16), 0, dp(16), dp(10)) }.place(),
            )
        }
    }

    /** Ce dont dépend l'affichage ; tant que rien ne change, rien n'est reconstruit. */
    protected abstract fun empreinte(): Any
    protected abstract fun dessiner()
    protected open fun commandes() {}
    protected abstract fun voyant(): Pair<String, Int>?

    fun actualiser() {
        commandes()
        val e = listOf(empreinte(), voyant())
        if (e == vu) return
        vu = e
        voyant.removeAllViews()
        voyant()?.let { (libelle, couleur) -> voyant.addView(ui.etat(libelle, couleur)) }
        corps.removeAllViews()
        dessiner()
    }

    protected fun ajouter(vue: View, haut: Int = 10) {
        with(ui) { corps.addView(vue.place(haut = haut)) }
    }

    protected fun note(contenu: String) = ajouter(
        ui.texte(contenu, 13f, Teinte.DISCRET).apply { setLineSpacing(0f, 1.2f) },
    )

    /** Grille à filets, deux cases par rangée. */
    protected fun grille(cases: List<View>) = with(ui) {
        colonne().apply {
            setBackgroundColor(Teinte.TRAIT)
            setPadding(1, 1, 1, 1)
            cases.chunked(2).forEachIndexed { i, paire ->
                val rangee = ligne()
                rangee.gravity = Gravity.TOP
                paire.forEachIndexed { j, c ->
                    rangee.addView(c.place(0, MATCH_PARENT, 1f).also { v ->
                        (v.layoutParams as LinearLayout.LayoutParams).leftMargin = if (j > 0) 1 else 0
                    })
                }
                addView(rangee.place().also { v ->
                    (v.layoutParams as LinearLayout.LayoutParams).topMargin = if (i > 0) 1 else 0
                })
            }
        }
    }

    protected fun case(libelle: String, valeur: String, unite: String, taille: Float, reserve: Boolean = false) = with(ui) {
        val tete = ligne(texte(libelle, 13f, Teinte.DISCRET, moyen).place(0, poids = 1f))
        if (reserve) tete.addView(texte("À VÉRIFIER", 10f, Teinte.INFO, gras).place(WRAP_CONTENT))
        val chiffre = ligne(
            texte(valeur, taille, police = grandsChiffres).place(WRAP_CONTENT),
            texte(unite, 13f, Teinte.DISCRET, moyen).place(WRAP_CONTENT, gauche = 5),
        )
        chiffre.isBaselineAligned = true
        chiffre.gravity = Gravity.BOTTOM
        colonne(tete.place(), chiffre.place(haut = 4)).apply { setBackgroundColor(Teinte.SURFACE) }.marges(12, 10)
    }

    /** Case d'une mesure reçue, ou un tiret. */
    protected fun mesure(id: String, libelle: String, unite: String, taille: Float): View {
        val m = Trajet.mesures[id]
        return case(libelle, m?.valeur ?: "—", m?.unite ?: unite, taille, m?.reserve?.isNotEmpty() == true)
    }
}

class EcranCable(a: Actions) : Ecran(a, "Câble") {
    private lateinit var principal: android.widget.TextView
    private lateinit var secondaire: android.widget.TextView
    private val interrupteur = ui.interrupteur("Mode simulé (sans câble)", a.simule) {
        a.simule = it
        actualiser()
    }

    init {
        with(ui) {
            principal = bouton("", true) {
                when {
                    !a.simule && a.cableBranche() && !a.cableAutorise() -> a.autoriserCable()
                    pret() -> a.aller(Onglet.VALEURS)
                    else -> a.tester()
                }
            }
            secondaire = bouton("Tester le câble") { a.tester() }
            pied.addView(interrupteur)
            pied.addView(principal)
            pied.addView(secondaire)
        }
    }

    private fun pret() = a.simule || Validation.de(Etape.SESSION) == Pas.OK
    private fun echec() = Etape.values().any { Validation.de(it) == Pas.ECHEC }

    override fun voyant() = when {
        a.simule -> "Simulé" to Teinte.INFO
        a.enEssai() -> "Test en cours" to Teinte.ACCENT
        pret() -> "Prêt" to Teinte.BON
        echec() -> "Pas prêt" to Teinte.ERREUR
        else -> "Non testé" to Teinte.DISCRET
    }

    override fun commandes() {
        interrupteur.isChecked = a.simule
        val autoriser = !a.simule && a.cableBranche() && !a.cableAutorise()
        principal.text = when {
            autoriser -> "Autoriser le câble"
            pret() -> "Voir les valeurs"
            echec() -> "Relancer le test"
            else -> "Tester le câble"
        }
        secondaire.visibility = if (pret() && !a.simule) View.VISIBLE else View.GONE
        secondaire.text = "Refaire le test"
        val libre = !a.enEssai() && !Trajet.actif
        ui.actif(principal, libre || pret())
        ui.actif(secondaire, libre)
        ui.actif(interrupteur, libre)
    }

    override fun empreinte(): Any = listOf(
        Etape.values().map { etat(it) }, a.cableBranche(), a.cableAutorise(), a.cleImportee(),
        Validation.conseil, Validation.dureeRequete, a.simule, a.enEssai(),
    )

    /** Les trois premières étapes se lisent sur le téléphone, sans test. */
    private fun etat(e: Etape): Pas = when (e) {
        Etape.CABLE -> if (a.cableBranche()) Pas.OK else Validation.de(e)
        Etape.ACCES -> if (a.cableBranche() && a.cableAutorise()) Pas.OK else Validation.de(e)
        else -> Validation.de(e)
    }

    override fun dessiner() = with(ui) {
        val (tete, detail, couleur) = when {
            a.simule -> Triple("Calculateur simulé", "Ne teste ni le câble ni le véhicule.", Teinte.INFO)
            Validation.de(Etape.SESSION) == Pas.OK ->
                Triple("Calculateur joint", "FT232R · ${a.identifiantCable()}", Teinte.BON)
            Validation.de(Etape.ECHO) == Pas.ECHEC -> Triple(
                "Pas d'écho sur la K-line",
                "Branchez le cordon sur la prise OBD (il a besoin du 12 V), puis relancez. Hors voiture, c'est normal.",
                Teinte.ERREUR,
            )
            echec() -> Triple("Test non abouti", Validation.conseil.removePrefix("✗ "), Teinte.ERREUR)
            a.cableBranche() -> Triple("Cordon branché", "Contact mis, lancez le test.", Teinte.TRAIT_FORT)
            else -> Triple("Aucun cordon", "Branchez-le avec l'adaptateur OTG.", Teinte.TRAIT_FORT)
        }
        ajouter(
            panneau(
                texte(tete, 18f, police = gras),
                texte(detail, 14f, Teinte.DISCRET).apply { setLineSpacing(0f, 1.2f) }.place(haut = 5),
                bord = couleur,
            ),
            0,
        )
        val liste = colonne()
        Etape.values().forEachIndexed { i, e ->
            if (i > 0) liste.addView(filet())
            val pas = etat(e)
            val (signe, teinte) = when (pas) {
                Pas.OK -> "OK" to Teinte.BON
                Pas.ECHEC -> "ÉCHEC" to Teinte.ERREUR
                Pas.ATTENTE -> "—" to Teinte.DISCRET
            }
            val libelle = if (e == Etape.REQUETE && Validation.dureeRequete.isNotEmpty()) {
                "${e.libelle} · ${Validation.dureeRequete}"
            } else {
                e.libelle
            }
            liste.addView(
                ligne(
                    texte(libelle, 14f, if (pas == Pas.ATTENTE) Teinte.DISCRET else Teinte.TEXTE, moyen)
                        .place(0, poids = 1f),
                    texte(signe, 12f, teinte, titre).place(WRAP_CONTENT),
                ).marges(0, 8).place(),
            )
        }
        liste.background = fond(Teinte.SURFACE, Teinte.TRAIT)
        ajouter(liste.marges(14, 2))
        val cle = ligne(
            texte("Table des clés", 14f, police = moyen).place(0, poids = 1f),
            if (a.cleImportee()) {
                texte("IMPORTÉE", 12f, Teinte.BON, titre)
            } else {
                texte("ABSENTE · IMPORTER", 12f, Teinte.ACCENT, titre)
            }.place(WRAP_CONTENT),
        )
        cle.background = fond(Teinte.SURFACE, Teinte.TRAIT)
        cle.minimumHeight = dp(48)
        if (!a.cleImportee()) cle.setOnClickListener { a.importerCle() }
        ajouter(cle.marges(14, 8))
    }
}

private enum class Groupe(val libelle: String) { CONDUITE("Conduite"), MOTEUR("Moteur"), INJECTION("Injection"), TOUT("Tout") }

private val MOTEUR = listOf(
    "liquide", "air_admission", "air_exterieur", "carburant", "batterie", "pression_atmospherique",
    "egr", "wastegate", "egr_admission",
)
private val INJECTION = listOf(
    "demande_conducteur", "debit_injecte", "erreur_regime", "equilibrage_1", "equilibrage_2",
    "equilibrage_3", "equilibrage_4", "equilibrage_5", "pedale_piste1", "pedale_piste2",
    "pedale_piste3", "pedale_alimentation",
)

class EcranValeurs(a: Actions) : Ecran(a, "Valeurs") {
    private var groupe = Groupe.CONDUITE
    private val commande = ui.bouton("") { if (Trajet.actif) a.arreterTrajet() else a.demarrerTrajet() }

    init {
        pied.addView(commande)
    }

    override fun voyant() = when {
        !Trajet.actif -> "Arrêté" to Teinte.DISCRET
        !Trajet.liaison() -> "Connexion" to Teinte.ACCENT
        Trajet.simule -> "Simulé · cycle ${Trajet.cycles}" to Teinte.INFO
        else -> "Direct · cycle ${Trajet.cycles}" to Teinte.BON
    }

    override fun commandes() {
        commande.text = if (Trajet.actif) "Arrêter la lecture" else "Démarrer la lecture"
        ui.actif(commande, !a.enEssai())
    }

    override fun empreinte(): Any = listOf(groupe, Trajet.mesures)

    override fun dessiner() = with(ui) {
        val onglets = ligne()
        Groupe.values().forEach { g ->
            val choisi = g == groupe
            val t = texte(g.libelle, 13f, if (choisi) Teinte.TEXTE else Teinte.DISCRET, gras)
            t.gravity = Gravity.CENTER
            t.minHeight = dp(46)
            t.setOnClickListener {
                groupe = g
                actualiser()
            }
            onglets.addView(
                colonne(t.place(), filet(if (choisi) Teinte.ACCENT else Teinte.TRAIT).apply {
                    layoutParams.height = dp(if (choisi) 3 else 1)
                }).apply { gravity = Gravity.BOTTOM }.place(0, poids = 1f),
            )
        }
        ajouter(onglets, 0)
        when (groupe) {
            Groupe.CONDUITE -> {
                ajouter(grille(listOf(mesure("regime", "Régime", "tr/min", 72f))))
                ajouter(
                    grille(
                        listOf(
                            mesure("vitesse", "Vitesse", "km/h", 38f),
                            mesure("pression_collecteur", "Pression collecteur", "kPa", 38f),
                            mesure("liquide", "Liquide refroid.", "°C", 38f),
                            mesure("air_admission", "Air d'admission", "°C", 38f),
                            mesure("batterie", "Batterie", "V", 38f),
                            mesure("debit_air", "Débit d'air", "kg/h", 38f),
                            mesure("pedale_piste1", "Pédale, piste 1", "V", 38f),
                            mesure("debit_injecte", "Débit injecté", "mg/coup", 38f),
                        ),
                    ),
                    1,
                )
            }
            else -> {
                val ids = when (groupe) {
                    Groupe.MOTEUR -> MOTEUR
                    Groupe.INJECTION -> INJECTION
                    else -> Trajet.mesures.keys.toList()
                }
                val recues = ids.mapNotNull { Trajet.mesures[it] }
                if (recues.isEmpty()) {
                    note("Aucune valeur reçue.")
                } else {
                    ajouter(grille(recues.map { case(it.nom, it.valeur, it.unite, 30f, it.reserve.isNotEmpty()) }))
                }
            }
        }
    }
}

class EcranTrajet(a: Actions) : Ecran(a, "Trajet") {
    private val repere = ui.bouton("Ajouter un repère", hauteur = 64) { Trajet.repere() }
    private val commande = ui.bouton("", true, 64) { if (Trajet.actif) a.arreterTrajet() else a.demarrerTrajet() }

    init {
        pied.addView(repere)
        pied.addView(commande)
    }

    override fun voyant() = if (Trajet.actif) "Enregistre" to Teinte.ERREUR else "Arrêté" to Teinte.DISCRET

    override fun commandes() {
        commande.text = if (Trajet.actif) "Terminer et enregistrer" else "Démarrer l'enregistrement"
        ui.actif(commande, !a.enEssai())
        repere.visibility = if (Trajet.actif) View.VISIBLE else View.GONE
    }

    override fun empreinte(): Any = listOf(
        Trajet.dureeS(), Trajet.cycles, Trajet.erreurs, Trajet.sessions, Trajet.reperes, Trajet.liaison(),
        Trajet.journal(1),
    )

    override fun dessiner() = with(ui) {
        val s = Trajet.dureeS()
        val duree = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
        val (liaison, teinte) = when {
            !Trajet.actif -> "Enregistrement arrêté" to Teinte.DISCRET
            Trajet.liaison() -> "Liaison bonne" to Teinte.BON
            else -> "Pas de réponse du calculateur" to Teinte.ACCENT
        }
        ajouter(
            panneau(
                texte(duree, 68f, police = grandsChiffres).apply { gravity = Gravity.CENTER }.place(),
                texte(liaison, 14f, teinte, gras).apply { gravity = Gravity.CENTER }.place(haut = 4),
            ),
            0,
        )
        val octets = Trajet.traceur?.octets
        val taille = when {
            octets == null -> "—"
            octets < 1_000_000 -> "${octets / 1000} ko"
            else -> "%.1f Mo".format(octets / 1e6)
        }
        ajouter(
            grille(
                listOf(
                    case("Cycles lus", "${Trajet.cycles}", "", 24f),
                    case("Erreurs", "${Trajet.erreurs}", "", 24f),
                    case("Reconnexions", "${(Trajet.sessions - 1).coerceAtLeast(0)}", "", 24f),
                    case("Taille de la trace", taille, "", 24f),
                ),
            ),
        )
        ajouter(
            grille(
                listOf(
                    mesure("regime", "Régime", "tr/min", 30f),
                    mesure("vitesse", "Vitesse", "km/h", 30f),
                    mesure("liquide", "Liquide refroid.", "°C", 30f),
                    mesure("pression_collecteur", "Collecteur", "kPa", 30f),
                ),
            ),
        )
        note("La lecture continue écran éteint. La trace est écrite au fil de l'eau.")
        Trajet.journal(6).forEach { note(it) }
    }
}

class EcranDefauts(a: Actions) : Ecran(a, "Défauts") {
    private var deplie = setOf<String>()
    private val commande = ui.bouton("", true) { a.lireDefauts() }

    init {
        pied.addView(commande)
    }

    override fun voyant() = when {
        a.enEssai() -> "Lecture" to Teinte.ACCENT
        else -> Trajet.defauts?.let { "${it.size} signalés" to if (it.isEmpty()) Teinte.BON else Teinte.ACCENT }
    }

    override fun commandes() {
        commande.text = if (Trajet.defauts == null) "Lire les défauts" else "Relire les défauts"
        // Pendant un enregistrement, le cœur relit les défauts de lui-même.
        ui.actif(commande, !a.enEssai() && !Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Trajet.defauts, deplie, Trajet.actif, a.enEssai(), Trajet.journal(1))

    override fun dessiner() = with(ui) {
        val defauts = Trajet.defauts
        if (defauts == null) {
            note("Aucune lecture pour l'instant.")
            Trajet.journal(3).forEach { note(it) }
            return
        }
        listOf(
            Triple("present", "Présents maintenant", Teinte.ERREUR),
            Triple("memorise", "Mémorisés", Teinte.ACCENT),
            Triple("inconnu", "État inconnu", Teinte.INFO),
        ).forEach { (etat, libelle, couleur) ->
            val groupe = defauts.filter { it.etat == etat }
            if (groupe.isEmpty()) return@forEach
            val bloc = colonne(
                ligne(
                    rubrique(libelle, couleur).place(0, poids = 1f),
                    texte("${groupe.size}", 15f, couleur, chiffres).place(WRAP_CONTENT),
                ).marges(0, 8),
            )
            val tout = etat == "present" || etat in deplie || groupe.size <= 4
            (if (tout) groupe else groupe.take(3)).forEach { d ->
                val texte = colonne(texte(d.libelle, 14f, police = moyen).apply { setLineSpacing(0f, 1.1f) })
                if (d.reserve.isNotEmpty()) {
                    texte.addView(texte(d.reserve, 12f, Teinte.INFO).place(haut = 3))
                }
                bloc.addView(filet())
                val rang = ligne(
                    texte(d.code, 16f, police = chiffres).place(dp(48)),
                    texte.place(0, poids = 1f),
                )
                rang.gravity = Gravity.TOP
                bloc.addView(rang.marges(0, 8).place())
            }
            if (!tout) {
                val plus = texte("Voir les ${groupe.size - 3} autres", 14f, Teinte.ACCENT, gras)
                plus.gravity = Gravity.CENTER
                plus.minHeight = dp(46)
                plus.setOnClickListener {
                    deplie = deplie + etat
                    actualiser()
                }
                bloc.addView(filet())
                bloc.addView(plus.place())
            }
            bloc.background = fond(Teinte.SURFACE, Teinte.TRAIT)
            ajouter(bloc.marges(14, 2), if (corps.childCount == 0) 0 else 10)
        }
        if (Trajet.actif) note("Mis à jour automatiquement pendant l'enregistrement.")
        note("Lu à ${Trajet.heureDefauts}. Lecture seule : l'application n'efface aucun défaut.")
    }
}

class EcranTraces(a: Actions) : Ecran(a, "Traces") {
    private var version = 0

    /** La liste est relue à chaque ouverture de l'écran. */
    fun relire() {
        version++
    }

    override fun voyant(): Pair<String, Int>? = null

    override fun empreinte(): Any = listOf(version, a.cleImportee(), a.simule, Trajet.actif, a.enEssai())

    override fun dessiner() = with(ui) {
        val traces = a.traces()
        if (traces.isEmpty()) note("Aucune trace.")
        if (traces.isNotEmpty()) {
            val liste = colonne()
            traces.forEachIndexed { i, t ->
                if (i > 0) liste.addView(filet())
                val partager = texte("PARTAGER", 12f, Teinte.ACCENT, titre)
                partager.gravity = Gravity.CENTER
                partager.minHeight = dp(52)
                partager.contentDescription = "Partager la trace ${t.titre}"
                partager.setOnClickListener { a.partager(t) }
                liste.addView(
                    ligne(
                        colonne(
                            texte(t.titre, 14f, police = gras),
                            texte(t.detail, 12f, Teinte.DISCRET).place(haut = 3),
                        ).place(0, poids = 1f),
                        partager.place(dp(80)),
                    ).marges(0, 4).place(),
                )
            }
            liste.background = fond(Teinte.SURFACE, Teinte.TRAIT)
            ajouter(liste.marges(14, 0), 0)
        }
        note("Traces dans Téléchargements/Td5. Ni VIN ni mémoire du calculateur, mais les seeds et clés échangés : ne pas les publier telles quelles.")
        ajouter(rubrique("Réglages"), 20)
        ajouter(
            panneau(
                ligne(
                    texte("Table des clés", 14f, police = moyen).place(0, poids = 1f),
                    texte(
                        if (a.cleImportee()) "IMPORTÉE" else "ABSENTE",
                        12f,
                        if (a.cleImportee()) Teinte.BON else Teinte.ACCENT,
                        titre,
                    ).place(WRAP_CONTENT),
                ),
                bouton(if (a.cleImportee()) "Remplacer la table" else "Importer la table") { a.importerCle() },
            ),
        )
        val simule = interrupteur("Mode simulé (sans câble)", a.simule) {
            a.simule = it
        }
        actif(simule, !Trajet.actif && !a.enEssai())
        ajouter(simule, 8)
        ajouter(interrupteur("Garder l'écran allumé", a.ecranAllume) { a.ecranAllume = it }, 8)
    }
}
