// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.TextView
import java.util.Locale

/** Actionneur commandable. Les textes sont réunis ici pour être ajustés facilement. */
data class Organe(
    val id: Int,
    val cle: String,
    val nom: String,
    val detail: String,
    val oui: String,
    val non: String,
    /** « la pompe », pour les phrases. */
    val sujet: String,
    val question: String,
    /** A déjà réagi sur la voiture (01/01/2027). */
    val essaye: Boolean = true,
)

private const val A_VERIFIER = "État à vérifier"

private val CARBURANT = listOf(
    Organe(0xA1, "pompe", "Pompe à carburant", "Relais de pompe", "Active", "Repos", "la pompe", "La pompe a tourné ?"),
    Organe(0xB3, "relais_prechauffage", "Préchauffage", "Relais des bougies", "Actif", "Repos", "le préchauffage", "Le relais a claqué ?"),
    Organe(0xAB, "voyant_prechauffage", "Voyant préchauffage", A_VERIFIER, "Allumé", "Éteint", "le voyant de préchauffage", "Le voyant s'est allumé ?"),
)
private val FROID = listOf(
    Organe(0xA4, "ventilateur", "Ventilateur", A_VERIFIER, "Actif", "Repos", "le ventilateur", "Le ventilateur a tourné ?"),
    Organe(0xA3, "clim", "Compresseur de clim", A_VERIFIER, "Actif", "Repos", "le compresseur", "Le compresseur a claqué ?"),
)
private val VOYANT = Organe(0xA2, "voyant_moteur", "Voyant moteur", A_VERIFIER, "Allumé", "Éteint", "le voyant moteur", "Le voyant s'est allumé ?")

val ORGANES = CARBURANT + FROID + VOYANT

/** Durée maximale d'un maintien, affichée ; le cœur l'impose (secondes). */
fun dureeMax(id: Int) = if (id == 0xB3) 5 else 10

private fun Actions.libre() = !enEssai() && !Trajet.actif

/** États des sorties (`21 36`) et accès aux tests. */
class EcranOrganes(a: Actions) : Ecran(a) {
    override val selonProgramme = true
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.ORGANES)
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        moteurTournant() -> Bandeau("Coupe le moteur", "Tests bloqués", Teinte.ERREUR)
        a.enEssai() && Direct.organes != null -> Bandeau("Organes", "En direct", Teinte.BON)
        a.enEssai() -> Bandeau("Organes", "Connexion…", Teinte.ATTENTION)
        Direct.organes != null -> Bandeau("Organes", "Lecture arrêtée")
        else -> Bandeau("Organes", "Prêt")
    }

    override fun commandes() {
        if (a.enEssai()) {
            commande.montrer("Arrêter la lecture", R.drawable.ic_stop)
        } else {
            commande.montrer("Lire", R.drawable.ic_play)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    private fun ligneOrgane(o: Organe?, nom: String, detail: String, etat: String, actif: Boolean, fin: View) = with(ui) {
        val noms = colonne(texte(nom, 17f, police = gras), texte(detail, 14f, Teinte.DISCRET).place(haut = 2))
        if (o != null || etat.isNotEmpty()) {
            noms.addView(texte(etat, 15f, if (actif) Teinte.BON else Teinte.DISCRET, gras).place(haut = 2))
        }
        // La ligne qui mène aux injecteurs n'a pas de valeur : elle reste noire.
        if (etat.isNotEmpty()) noms.alpha = if (a.enEssai() && Direct.organes != null) 1f else PALE
        val contenu = ligne(noms.place(0, poids = 1f), fin.place(WRAP_CONTENT, gauche = 10))
        contenu.minimumHeight = dp(76)
        ajouter(colonne(contenu.marges(0, 6), filet()))
    }

    private fun tester(o: Organe) {
        val lu = Direct.organes?.get(o.cle)
        val bouton = boutonTest(ui) { a.testerOrgane(o) }
        bouton.bloquer(!Trajet.actif && moteurArrete())
        val etat = when (lu) {
            true -> o.oui
            false -> o.non
            null -> "—"
        }
        ligneOrgane(o, o.nom, o.detail, etat, lu == true, bouton.vue)
    }

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        blocage()?.let { note(it) }
        ajouter(rubrique("Carburant et préchauffage"), 4)
        CARBURANT.forEach(::tester)
        val injecteurs = ligne(texte("›", 26f))
        ligneOrgane(null, "Injecteurs", "Un par un", "", false, injecteurs)
        corps.getChildAt(corps.childCount - 1).setOnClickListener { a.aller(Page.TEST_INJECTEURS) }
        ajouter(rubrique("Refroidissement et clim"), 4)
        FROID.forEach(::tester)
        ajouter(rubrique("Divers"), 4)
        tester(VOYANT)
        val relais = Direct.organes?.get("relais_principal")
        val etat = when (relais) {
            true -> "Actif"
            false -> "Repos"
            null -> "—"
        }
        ligneOrgane(null, "Relais principal", "Lecture seule", etat, relais == true, ligne())
        if (moteurArrete()) note("Test : moteur arrêté, contact mis.")
    }
}

/** Moteur lu à l'arrêt. Le cœur relit le régime juste avant tout envoi. */
private fun moteurArrete() = Direct.organes?.get("moteur") == false

private fun moteurTournant() = Direct.organes?.get("moteur") == true

private fun boutonTest(ui: Ui, action: () -> Unit) =
    ui.bouton("Tester", couleur = if (moteurTournant()) Teinte.ERREUR else Teinte.TEXTE, taille = 16f, action = action)

/** Moteur tournant : rouge, et bien visible. Autre blocage : grisé. */
private fun Bouton.bloquer(libre: Boolean) {
    actif(libre)
    if (moteurTournant()) vue.alpha = 1f
}

/** Pourquoi les tests sont bloqués, ou `null`. */
private fun blocage() = when (Direct.organes?.get("moteur")) {
    false -> null
    true -> "Moteur tournant. Coupe-le, laisse le contact, puis « Lire »."
    null -> "Tests bloqués tant que le régime n'est pas lu : « Lire » sur l'écran Organes."
}

/** Issue d'un test, commune aux organes et aux injecteurs. */
private fun Ecran.issue(ui: Ui, corps: android.widget.LinearLayout, surtitre: String, titre: String, vararg lignes: String) = with(ui) {
    corps.addView(texte(surtitre.uppercase(), 14f, Teinte.DISCRET, gras).place(haut = 18))
    corps.addView(texte(titre, 26f, police = gras).place(haut = 4))
    lignes.filter { it.isNotEmpty() }.forEach { corps.addView(texte(it, 18f).place(haut = 10)) }
}

/** La commande est peut-être arrivée : reste à dire ce qui s'est passé. */
private fun partie(t: TestOrgane) = t.verdict == "fini" || t.verdict == "limite" ||
    t.verdict == "incertain" || (t.verdict != "tenu" && t.ms > 0)

private fun Ecran.raconter(ui: Ui, corps: android.widget.LinearLayout, t: TestOrgane, question: String) {
    when {
        t.verdict == "fini" -> issue(ui, corps, "Commande acceptée", "Test terminé", question, "L'état lu ne bouge pas pendant un test : écoute ou regarde.")
        t.verdict == "limite" -> issue(ui, corps, "Commande acceptée", "Arrêt automatique", question, "Durée maximale atteinte.")
        t.verdict == "moteur" && t.ms == 0 -> issue(ui, corps, "Impossible", "Moteur tournant", "Coupe le moteur.", "Laisse le contact mis. Rien n'a été envoyé.")
        t.verdict == "moteur" -> issue(ui, corps, "Arrêté", "Moteur tournant", question, t.motif)
        t.verdict == "refuse" -> issue(ui, corps, "Refusé", "La voiture n'accepte pas", "Réponse : ${t.motif}")
        t.verdict == "incertain" -> issue(ui, corps, "Pas de réponse claire", "Commande peut-être partie", question, t.motif)
        t.ms > 0 -> issue(ui, corps, "Arrêté", "Test interrompu", question, t.motif)
        else -> issue(ui, corps, "Impossible", "Rien n'a été envoyé", t.motif)
    }
}

private fun noter(nom: String, oui: Boolean) {
    Direct.constater(oui)
    JournalApp.noter("$nom : ${if (oui) "a réagi" else "n'a pas réagi"}", Qui.VOUS)
}

/** Un organe : maintenir pour commander, lâcher pour arrêter. */
@SuppressLint("ClickableViewAccessibility")
class EcranOrgane(a: Actions) : Ecran(a) {
    override val retour = true

    private var doigt = false
    /** La session est à ouvrir, dès que la liaison est libre. */
    private var aPreparer = false
    /** Une session a été demandée : sans issue, c'est qu'elle n'a pas pris. */
    private var tente = false

    private val non = ui.bouton("Non", R.drawable.ic_ko) { repondre(false) }
    private val oui = ui.bouton("Oui", R.drawable.ic_ok, true) { repondre(true) }
    private val maintenir: TextView = with(ui) {
        texte("Maintenir", 24f, Teinte.FOND, gras).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Teinte.TEXTE)
            }
            setOnTouchListener { vue, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (!a.enEssai() && !aPreparer) {
                            aPreparer = true
                            a.actualiser()
                            return@setOnTouchListener true
                        }
                        // Un doigt qui glisse ne doit pas être pris pour un balayage.
                        vue.parent.requestDisallowInterceptTouchEvent(true)
                        if (pret()) {
                            doigt = true
                            a.maintenirOrgane()
                            a.actualiser()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (doigt) a.relacherOrgane()
                        doigt = false
                    }
                }
                true
            }
        }
    }

    init {
        commander(non, oui)
        pied.gravity = Gravity.CENTER
        with(ui) { pied.addView(maintenir.place(dp(168), dp(168))) }
    }

    /** À l'arrivée sur l'écran. */
    fun ouvrir() {
        aPreparer = true
        tente = false
        doigt = false
    }

    private fun repondre(reponse: Boolean) {
        noter(a.organe.nom, reponse)
        aPreparer = true
        a.actualiser()
    }

    /** Session ouverte, en attente du doigt. */
    private fun pret() = a.enEssai() && Direct.test?.let { it.id == cle() && it.verdict == "pret" } == true

    private fun question() = !a.enEssai() && Direct.constate == null &&
        Direct.test?.let { it.id == cle() && partie(it) } == true

    private fun cle() = "%02X".format(a.organe.id)

    override fun bandeau(): Bandeau {
        val t = Direct.test?.takeIf { it.id == cle() }
        val detail = when {
            a.enEssai() && t?.verdict == "tenu" -> "Commandé · ${t.ms / 1000} s"
            pret() -> "Prêt"
            a.enEssai() -> "Connexion…"
            else -> "Commande au doigt"
        }
        val couleur = when {
            pret() -> Teinte.BON
            a.enEssai() -> Teinte.ATTENTION
            else -> Teinte.SOMBRE
        }
        return Bandeau(a.organe.nom, detail, couleur)
    }

    override fun commandes() {
        // La lecture en direct de l'écran précédent doit d'abord rendre la liaison.
        if (aPreparer && a.libre()) {
            aPreparer = false
            tente = a.preparerOrgane()
        }
        val q = question()
        non.visible(q)
        oui.visible(q)
        // Après un test ou un échec, « Réessayer » rouvre la session.
        val fini = !a.enEssai() && !aPreparer && !q
        maintenir.visibility = if (q) View.GONE else View.VISIBLE
        maintenir.text = if (fini) "Réessayer" else "Maintenir"
        maintenir.alpha = if (pret() || doigt || fini) 1f else 0.4f
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif, a.organe, tente)

    override fun dessiner() {
        corps.removeAllViews()
        val o = a.organe
        val t = Direct.test?.takeIf { it.id == cle() }
        when {
            a.enEssai() && t?.verdict == "tenu" ->
                issue(ui, corps, "Commandé", "${t.ms / 1000} s sur ${dureeMax(o.id)}", "Lâche pour arrêter.")
            pret() -> issue(
                ui, corps, "Prêt", "Reste appuyé et écoute.",
                "${o.sujet.replaceFirstChar { it.uppercase() }} s'arrête quand tu lâches, ou si tu quittes l'écran.",
                "Arrêt forcé après ${dureeMax(o.id)} s.",
            )
            a.enEssai() -> issue(ui, corps, "Connexion", "Patiente", "La liaison s'ouvre.")
            Direct.constate != null -> issue(ui, corps, "Noté", "Dans le journal")
            t != null && t.verdict != "pret" -> raconter(ui, corps, t, o.question)
            tente -> issue(ui, corps, "Impossible", "Rien n'a été envoyé", "Voir le journal.")
        }
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
    }
}

/** Les cinq injecteurs, une impulsion chacun. */
class EcranTestInjecteurs(a: Actions) : Ecran(a) {
    override val retour = true

    private val non = ui.bouton("Non", R.drawable.ic_ko) { repondre(false) }
    private val oui = ui.bouton("Oui", R.drawable.ic_ok, true) { repondre(true) }

    init {
        commander(non, oui)
    }

    private fun numero() = Direct.test?.id?.takeIf { it.startsWith("I") }?.drop(1)

    private fun question() = !a.enEssai() && Direct.constate == null &&
        numero() != null && Direct.test?.let(::partie) == true

    private fun repondre(reponse: Boolean) {
        noter("Injecteur ${numero()}", reponse)
        a.actualiser()
    }

    override fun bandeau() = if (moteurTournant()) Bandeau("Coupe le moteur", "Tests bloqués", Teinte.ERREUR) else Bandeau(
        "Injecteurs",
        if (a.enEssai()) "Envoi en cours" else "Une impulsion",
        if (a.enEssai()) Teinte.ATTENTION else Teinte.SOMBRE,
    )

    override fun commandes() {
        val q = question()
        non.visible(q)
        oui.visible(q)
        pied.visibility = if (q) View.VISIBLE else View.GONE
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        note(blocage() ?: "Moteur arrêté : écoute le claquement.")
        val t = Direct.test
        val n = numero()
        if (t != null && n != null) {
            if (Direct.constate != null) {
                issue(ui, corps, "Injecteur $n", "Noté dans le journal")
            } else {
                raconter(ui, corps, t, "Tu l'as entendu claquer ?")
            }
        }
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        for (i in 1..5) {
            val bouton = boutonTest(ui) { a.impulsionInjecteur(i) }
            bouton.bloquer(a.libre() && moteurArrete())
            val contenu = ligne(
                texte("Injecteur $i", 17f, police = gras).place(0, poids = 1f),
                bouton.vue.place(WRAP_CONTENT, gauche = 10),
            )
            contenu.minimumHeight = dp(76)
            ajouter(colonne(contenu.marges(0, 6), filet()))
        }
    }
}

/** Tensions des capteurs (`21 43`), en direct. */
class EcranCapteurs(a: Actions) : Ecran(a) {
    override val selonProgramme = true
    override val retour = true

    /** Voie du calculateur et nom, dans l'ordre d'affichage. */
    private val voies = listOf(
        12 to "Pression collecteur",
        14 to "Débitmètre",
        7 to "Pression atmosphérique",
        0 to "Température air admission",
        2 to "Température liquide",
        1 to "Température carburant",
        5 to "Température air extérieur",
        3 to "Tension batterie",
        15 to "Pédale piste 1",
        13 to "Pédale piste 2",
        6 to "Alimentation pédale",
        4 to "Référence capteurs",
        11 to "Jauge de température",
        8 to "Volet EGR",
        9 to "Wastegate",
        10 to "Dépression EGR",
    )

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.CAPTEURS)
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        a.enEssai() && Direct.capteurs != null -> Bandeau("Capteurs", "En direct · tensions", Teinte.BON)
        a.enEssai() -> Bandeau("Capteurs", "Connexion…", Teinte.ATTENTION)
        Direct.capteurs != null -> Bandeau("Capteurs", "Lecture arrêtée")
        else -> Bandeau("Capteurs", "Prêt")
    }

    override fun commandes() {
        if (a.enEssai()) {
            commande.montrer("Arrêter la lecture", R.drawable.ic_stop)
        } else {
            commande.montrer("Lire", R.drawable.ic_play)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        val volts = Direct.capteurs
        griser(a.enEssai() && volts != null)
        voies.forEach { (voie, nom) ->
            rang(nom, volts?.get(voie)?.let { String.format(Locale.FRANCE, "%.2f V", it) } ?: "—", false)
        }
        note("Capteur muet : tension collée près de 0 ou 5 V.")
    }
}

/** Verdict d'un temps de charge, d'après les seuils de la carto d'origine ; `null` : normal. */
fun defautCharge(v: Int) = when {
    v == 0x8000 -> "Pas de mesure"
    v <= 2 -> "Court-circuit"
    v <= 250 -> "Trop court"
    v >= 450 -> "Trop long"
    else -> null
}


/** Temps de charge des cinq injecteurs et temps depuis la mise du contact, en direct. */
class EcranCharge(a: Actions) : Ecran(a) {
    override val selonProgramme = true
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.CHARGE)
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        a.enEssai() && Direct.charge != null -> Bandeau("Charge injecteurs", "En direct", Teinte.BON)
        a.enEssai() -> Bandeau("Charge injecteurs", "Connexion…", Teinte.ATTENTION)
        Direct.charge != null -> Bandeau("Charge injecteurs", "Lecture arrêtée")
        else -> Bandeau("Charge injecteurs", "Prêt")
    }

    override fun commandes() {
        if (a.enEssai()) {
            commande.montrer("Arrêter la lecture", R.drawable.ic_stop)
        } else {
            commande.montrer("Lire", R.drawable.ic_play)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif, Validation.profil to Validation.carto)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        val c = Direct.charge
        if (c == null && Validation.profil == false) {
            val nom = Validation.carto?.programme?.ifEmpty { null } ?: "non lu"
            corps.alpha = 1f
            return@with vide(R.drawable.ic_warn, "Rien n'est lu", "Programme $nom sans profil : l'adresse de ces valeurs n'est pas connue.")
        }
        griser(a.enEssai() && c != null)
        note("Temps de charge, sans unité. Normal : 251 à 449. Moteur au ralenti.", 4)
        val normaux = c?.temps.orEmpty().filter { defautCharge(it) == null }.sorted()
        val mediane = normaux.getOrNull(normaux.size / 2)
        repeat(5) { i ->
            val v = c?.temps?.getOrNull(i)
            val defaut = v?.let(::defautCharge)
            val couleur = if (defaut == null) Teinte.TEXTE else Teinte.ERREUR
            val part = if (v == null || v == 0x8000) 0f else (v / 500f).coerceIn(0f, 1f)
            val barre = ligne(
                View(context).apply { setBackgroundColor(couleur) }.place(0, dp(12), part),
                View(context).apply { setBackgroundColor(Teinte.TRAIT) }.place(0, dp(12), 1f - part),
            )
            val ecart = mediane?.takeIf { v != null && v != 0x8000 }?.let { String.format(Locale.FRANCE, " · écart %+d", v!! - it) }.orEmpty()
            val verdict = if (v == null) "—" else (defaut ?: "Normal") + ecart
            ajouter(
                colonne(
                    ligne(
                        texte("Injecteur ${i + 1}", 17f, police = gras).place(0, poids = 1f),
                        texte(if (v == null || v == 0x8000) "—" else "$v", 22f, couleur, gras).place(WRAP_CONTENT),
                    ),
                    barre.place(haut = 4),
                    texte(verdict, 14f, if (defaut == null) Teinte.DISCRET else couleur, gras).place(haut = 3),
                    filet().apply { (layoutParams as android.widget.LinearLayout.LayoutParams).topMargin = dp(7) },
                ),
                7,
            )
        }
        ajouter(rubrique("Heures calculateur"), 4)
        ajouter(texte(c?.let { String.format(Locale.FRANCE, "%,d h", it.secondes / 3600) } ?: "—", 28f, police = gras), 4)
        note("Temps contact mis, véhicule précédent compris si le calculateur est d'occasion.", 2)
        note("Seuils et unité lus dans le programme, pas vérifiés sur la voiture.")
    }
}

/** État de l'antidémarrage (`21 24`), en lecture seule. Sens tiré du programme. */
class EcranAntidemarrage(a: Actions) : Ecran(a) {
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.ANTIDEMARRAGE)
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        a.enEssai() && Direct.antidemarrage != null -> Bandeau("Antidémarrage", "En direct", Teinte.BON)
        a.enEssai() -> Bandeau("Antidémarrage", "Connexion…", Teinte.ATTENTION)
        Direct.antidemarrage != null -> Bandeau("Antidémarrage", "Lecture arrêtée")
        else -> Bandeau("Antidémarrage", "Prêt")
    }

    override fun commandes() {
        if (a.enEssai()) {
            commande.montrer("Arrêter la lecture", R.drawable.ic_stop)
        } else {
            commande.montrer("Lire", R.drawable.ic_play)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        val etat = Direct.antidemarrage
        griser(a.enEssai() && etat != null)
        val (titre, detail) = when (etat) {
            null -> "—" to "Contact mis, puis « Lire »."
            0 -> "Mise sous tension" to "Vérification pas encore commencée."
            1 -> "En attente" to "Aucun échange avec l'alarme pour l'instant."
            2 -> "Séquence terminée" to "La vérification est allée à son terme. Ce que donne un refus n'est pas connu."
            else -> "État inconnu" to "Code $etat."
        }
        ajouter(rubrique("État de l'antidémarrage"), 4)
        ajouter(texte(titre, 26f, police = gras), 8)
        note(detail, 6)
        note("Lecture seule : rien n'est appris ni écrit.", 16)
    }
}
