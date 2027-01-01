// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DEMARRAGE = "Branche le cordon, mets le contact."

private fun signe(v: Int) = if (v < 0) "−${-v}" else "+$v"

/** Rien à lire pendant un enregistrement : la liaison est prise. */
private fun Actions.libre() = !enEssai() && !Trajet.actif

/** Équipements (`21 20`) et contacteurs (`21 1E`). */
class EcranOptions(a: Actions) : Ecran(a) {
    override val retour = true
    private var contacteurs = false

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        when {
            a.enEssai() -> a.arreterLecture()
            contacteurs -> a.lire(Coeur.CONTACTEURS)
            else -> a.lire(Coeur.OPTIONS)
        }
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        a.enEssai() && contacteurs -> Bandeau("Options", "En direct", Teinte.BON)
        a.enEssai() -> Bandeau("Options", "Lecture…", Teinte.ATTENTION)
        !contacteurs && Direct.options != null -> Bandeau("Options", "Lecture seule")
        contacteurs && Direct.contacteurs != null -> Bandeau("Options", "Lecture arrêtée")
        else -> Bandeau("Options", "Pas lues")
    }

    override fun commandes() {
        val lues = if (contacteurs) Direct.contacteurs else Direct.options
        when {
            a.enEssai() -> commande.montrer("Arrêter la lecture", R.drawable.ic_stop, true)
            contacteurs -> commande.montrer("Lire en direct", R.drawable.ic_play, true)
            lues != null -> commande.montrer("Relire", R.drawable.ic_redo, true)
            else -> commande.montrer("Lire", R.drawable.ic_play, true)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, contacteurs, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        fun choix(libelle: String, vaut: Boolean) = texte(libelle, 17f, if (contacteurs == vaut) Teinte.FOND else Teinte.TEXTE, gras)
            .apply {
                gravity = Gravity.CENTER
                minHeight = dp(52)
                background = fond(if (contacteurs == vaut) Teinte.TEXTE else Teinte.BOUTON)
                setOnClickListener {
                    if (a.enEssai()) a.arreterLecture()
                    contacteurs = vaut
                    a.actualiser()
                }
            }
        ajouter(ligne(choix("Équipements", false).place(0, poids = 1f), choix("Contacteurs", true).place(0, poids = 1f, gauche = 8)), 10)
        if (contacteurs) contacteurs() else equipements()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
    }

    private fun rang(libelle: String, valeur: String, actif: Boolean, detail: String = "", essai: Boolean = false) = with(ui) {
        val noms = colonne(texte(libelle))
        if (detail.isNotEmpty()) noms.addView(texte(detail, 14f, Teinte.DISCRET).place(haut = 2))
        val contenu = ligne(noms.place(0, poids = 1f)).apply { minimumHeight = dp(52) }
        if (essai) {
            contenu.addView(
                texte("Tester", 16f, Teinte.REPERE, gras).apply {
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    background = fond(Teinte.FOND_REPERE)
                    setOnClickListener { a.aller(Page.COMPTE_TOURS) }
                }.place(WRAP_CONTENT, gauche = 8),
            )
        }
        contenu.addView(texte(valeur, 16f, if (actif) Teinte.BON else Teinte.DISCRET, gras).place(WRAP_CONTENT, gauche = 10))
        ajouter(colonne(contenu, filet()))
    }

    private fun equipements() {
        val o = Direct.options ?: return vide(R.drawable.ic_chip, "Rien de lu", DEMARRAGE)
        fun prevu(cle: String, libelle: String, detail: String = "", essai: Boolean = false) =
            rang(libelle, if (o[cle] == true) "Prévu" else "Non", o[cle] == true, detail, essai)
        ajouter(ui.rubrique("Prévu par la carto"), 4)
        prevu("compte_tours", "Compte-tours", essai = true)
        prevu("boite_auto", "Boîte automatique")
        prevu("wastegate", "Turbo piloté", "Wastegate")
        prevu("volet_egr", "Volet d'air", "Admission EGR")
        fun recu(cle: String, libelle: String) =
            rang(libelle, if (o[cle] == true) "Reçu" else "Pas reçu", o[cle] == true)
        ajouter(ui.rubrique("Signal reçu depuis le contact"), 4)
        recu("embrayage", "Embrayage")
        recu("climatisation", "Climatisation")
        recu("regulateur", "Régulateur de vitesse")
        note("Reçu ne veut pas dire monté. Un seul signal suffit à l'allumer.")
    }

    private fun contacteurs() {
        val c = Direct.contacteurs ?: return vide(R.drawable.ic_list, "Rien de lu", DEMARRAGE)
        fun etat(cle: String, libelle: String, oui: String, non: String) =
            rang(libelle, if (c[cle] == true) oui else non, c[cle] == true)
        ajouter(ui.rubrique("Pédales"), 4)
        etat("frein", "Frein", "Appuyé", "Relâché")
        etat("frein_2", "Second contact de frein", "Appuyé", "Relâché")
        etat("embrayage", "Embrayage", "Appuyé", "Relâché")
        ajouter(ui.rubrique("Commandes"), 4)
        etat("climatisation", "Climatisation", "Marche", "Arrêt")
        etat("regulateur_marche", "Régulateur : marche", "Marche", "Arrêt")
        etat("regulateur_reglage", "Régulateur : réglage", "Appuyé", "Relâché")
        etat("regulateur_reprise", "Régulateur : reprise", "Appuyé", "Relâché")
        ajouter(ui.rubrique("Transmission"), 4)
        etat("gamme_courte", "Gamme courte", "Oui", "Non")
        note("Noms pas tous vérifiés. Actionne pour contrôler.")
    }
}

/** Air mesuré par le débitmètre et air attendu (`21 1D`). Sans verdict. */
class EcranAir(a: Actions) : Ecran(a) {
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.AIR)
    }

    init {
        commander(commande)
    }

    override fun bandeau(): Bandeau {
        val air = Direct.air
        return when {
            air != null && air.regime == 0 -> Bandeau("Air du moteur", "Moteur arrêté")
            a.enEssai() && air != null -> Bandeau("Air du moteur", "En direct", Teinte.BON)
            a.enEssai() -> Bandeau("Air du moteur", "Connexion…", Teinte.ATTENTION)
            air != null -> Bandeau("Air du moteur", "Lecture arrêtée")
            else -> Bandeau("Air du moteur", "Non connecté")
        }
    }

    override fun commandes() {
        if (a.enEssai()) {
            commande.montrer("Arrêter la lecture", R.drawable.ic_stop, true)
        } else {
            commande.montrer("Lire", R.drawable.ic_play, true)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val air = Direct.air
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        if (air == null) return@with vide(R.drawable.ic_air, "Rien de lu", DEMARRAGE)
        if (air.regime == 0) return@with vide(R.drawable.ic_air, "Démarre le moteur", "Rien à mesurer à l'arrêt.")
        fun masse(titre: String, valeur: Float, origine: String) = ajouter(
            colonne(
                texte(titre, 15f, Teinte.DISCRET, gras),
                texte("${valeur.roundToInt()} mg/coup", 44f, police = chiffres).place(haut = 4),
                texte(origine, 14f, Teinte.DISCRET).place(haut = 4),
            ),
            16,
        )
        masse("MESURÉ", air.mesure, "Par le débitmètre")
        masse("ATTENDU", air.attendu, "Calculé d'après pression et température")
        val ecart = (air.mesure - air.attendu).roundToInt()
        val part = if (air.attendu > 0) (100 * (air.mesure - air.attendu) / air.attendu).roundToInt() else 0
        ajouter(texte("Écart  ${signe(ecart)} mg · ${signe(part)} %", 22f, police = gras), 16)
        ajouter(CourbeAir(context, Direct.courbe()).place(hauteur = dp(140)), 16)
        note("Dernière minute : trait plein mesuré, pointillé attendu.")
    }
}

/** Les deux masses d'air sur la même échelle, depuis zéro. */
private class CourbeAir(context: Context, private val points: List<PointAir>) : View(context) {
    private val densite = resources.displayMetrics.density
    private fun trait(couleur: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = densite * 3
        color = couleur
    }

    override fun onDraw(canvas: Canvas) {
        if (points.size < 2) return
        val haut = points.maxOf { maxOf(it.mesure, it.attendu) }.coerceAtLeast(1f) * 1.1f
        val t0 = points.first().t
        val duree = abs(points.last().t - t0).coerceAtLeast(1)
        fun tracer(peinture: Paint, valeur: (PointAir) -> Float) {
            val chemin = Path()
            points.forEachIndexed { i, p ->
                val x = width.toFloat() * (p.t - t0) / duree
                val y = height * (1 - valeur(p) / haut)
                if (i == 0) chemin.moveTo(x, y) else chemin.lineTo(x, y)
            }
            canvas.drawPath(chemin, peinture)
        }
        tracer(trait(Teinte.REPERE)) { it.mesure }
        tracer(trait(Teinte.TRAIT_FORT).apply { pathEffect = DashPathEffect(floatArrayOf(8 * densite, 6 * densite), 0f) }) { it.attendu }
    }
}

/** Test du compte-tours : confirmation à chaque envoi ; le cœur refuse moteur tournant. */
class EcranCompteTours(a: Actions) : Ecran(a) {
    override val retour = true

    private val gauche = ui.bouton("Non", R.drawable.ic_ko) {
        if (question()) noter(false) else Direct.repondre(null)
        a.actualiser()
    }
    private val droite = ui.bouton("Tester", R.drawable.ic_play, true) {
        when {
            question() -> noter(true)
            Direct.aBouge != null -> Direct.repondre(null)
            else -> a.testerCompteTours()
        }
        a.actualiser()
    }

    init {
        commander(gauche, droite)
    }

    /** La commande est partie : reste à savoir si l'aiguille a bougé. */
    private fun question() = !a.enEssai() && Direct.aBouge == null &&
        Direct.tacho?.verdict.let { it == "envoye" || it == "incertain" }

    private fun noter(oui: Boolean) {
        Direct.repondre(oui)
        JournalApp.noter("Compte-tours : l'aiguille ${if (oui) "a bougé" else "n'a pas bougé"}", Qui.VOUS)
    }

    override fun bandeau() = Bandeau(
        "Test compte-tours",
        when {
            a.enEssai() -> "Envoi en cours"
            question() -> "Commande envoyée"
            else -> "Envoie une commande"
        },
        if (a.enEssai()) Teinte.ATTENTION else Teinte.SOMBRE,
    )

    override fun commandes() {
        val verdict = Direct.tacho?.verdict
        val repondu = Direct.aBouge != null
        gauche.visible(question() || repondu)
        gauche.montrer(if (question()) "Non" else "Refaire", if (question()) R.drawable.ic_ko else R.drawable.ic_redo)
        when {
            question() -> droite.montrer("Oui", R.drawable.ic_ok, true)
            repondu -> droite.montrer("Terminer", R.drawable.ic_ok, true)
            verdict != null -> droite.montrer("Réessayer", R.drawable.ic_redo, true)
            else -> droite.montrer("Tester", R.drawable.ic_play, true)
        }
        // « Terminer » ramène à l'écran de départ.
        droite.actif(a.libre())
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)

    private fun message(titre: String, vararg lignes: String) = with(ui) {
        ajouter(texte(titre, 26f, police = gras), 18)
        lignes.forEach { ajouter(texte(it, 18f), 10) }
    }

    override fun dessiner() {
        corps.removeAllViews()
        val t = Direct.tacho
        when {
            Direct.aBouge == true -> message("Il répond", "Le compte-tours obéit au calculateur.", "Noté dans le journal.")
            Direct.aBouge == false -> message(
                "Pas de mouvement",
                "Commande acceptée, cause inconnue.",
                "L'impulsion ne dure qu'environ 0,5 s : une aiguille immobile ne prouve pas que le compte-tours est mort.",
            )
            t == null -> message(
                "L'aiguille doit monter vers 3000.",
                "Contact mis, moteur arrêté.",
                "Impulsion d'environ 0,5 s : ne quitte pas l'aiguille des yeux.",
                "Commande jamais essayée sur ce véhicule.",
            )
            t.verdict == "envoye" -> message("Regarde le tableau de bord", "L'aiguille a bougé ?")
            t.verdict == "incertain" -> message("Pas de réponse claire", "La commande est partie. L'aiguille a bougé ?", t.motif)
            t.verdict == "moteur" -> message("Impossible pour le moment", "Coupe le moteur.", "Laisse le contact mis.", "Rien n'a été envoyé (${t.motif}).")
            t.verdict == "refuse" -> message("La voiture n'accepte pas", "Rien n'a été fait.", "Réponse : ${t.motif}")
            else -> message("Rien n'a été envoyé", t.motif)
        }
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
    }
}
