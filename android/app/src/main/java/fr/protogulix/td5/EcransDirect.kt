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

/** Contacteurs (`21 1E`) en direct. */
class EcranContacteurs(a: Actions) : Ecran(a) {
    override val selonProgramme = true
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.CONTACTEURS)
    }

    init {
        commander(commande)
    }

    override fun bandeau() = when {
        a.enEssai() && Direct.contacteurs != null -> Bandeau("Contacteurs", "En direct", Teinte.BON)
        a.enEssai() -> Bandeau("Contacteurs", "Connexion…", Teinte.ATTENTION)
        Direct.contacteurs != null -> Bandeau("Contacteurs", "Lecture arrêtée")
        else -> Bandeau("Contacteurs", "Prêt")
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
        val c = Direct.contacteurs
        griser(a.enEssai() && c != null)
        // Un bit non établi pour ce programme n'est pas affiché, plutôt que « Relâché ».
        fun etat(cle: String, libelle: String, oui: String, non: String) {
            if (c == null) return rang(libelle, "—", false)
            val v = c[cle] ?: return
            rang(libelle, if (v) oui else non, v)
        }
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
        if (c != null && c.size < 8) note("Des contacteurs manquent : leur position n'est pas établie pour ce programme.")
        note("Noms pas tous vérifiés. Actionne pour contrôler.")
    }
}

/** Une lecture unique des options et des injecteurs, relançable. */
abstract class EcranDeclare(a: Actions, private val titre: String) : Ecran(a) {
    override val retour = true

    private val commande = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (a.enEssai()) a.arreterLecture() else a.lire(Coeur.OPTIONS)
    }

    init {
        commander(commande)
    }

    protected abstract fun lu(): Boolean

    override fun bandeau() = when {
        a.enEssai() -> Bandeau(titre, "Lecture…", Teinte.ATTENTION)
        lu() -> Bandeau(titre, "Lecture seule")
        else -> Bandeau(titre, "Pas lus")
    }

    override fun commandes() {
        when {
            a.enEssai() -> commande.montrer("Arrêter la lecture", R.drawable.ic_stop)
            lu() -> commande.montrer("Relire", R.drawable.ic_redo)
            else -> commande.montrer("Lire", R.drawable.ic_play)
        }
        commande.actif(!Trajet.actif)
    }

    override fun empreinte(): Any = listOf(Direct.version, a.enEssai(), Trajet.actif)
}

/** Équipements (`21 20`). */
class EcranOptions(a: Actions) : EcranDeclare(a, "Équipements") {
    override val selonProgramme = true
    override fun lu() = Direct.options != null

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        val o = Direct.options ?: return@with vide(R.drawable.ic_chip, "Rien de lu", DEMARRAGE)
        fun prevu(cle: String, libelle: String, detail: String = "") =
            rang(libelle, if (o[cle] == true) "Prévu" else "Non", o[cle] == true, detail)
        ajouter(ui.rubrique("Prévu par la carto"), 4)
        prevu("compte_tours", "Compte-tours")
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
}

/** Codage des injecteurs (`21 3D`), en nombres bruts. */
class EcranInjecteurs(a: Actions) : EcranDeclare(a, "Injecteurs") {
    override fun lu() = Direct.injecteurs != null

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
        val places = Direct.injecteurs ?: return@with vide(R.drawable.ic_inj, "Rien de lu", DEMARRAGE)
        fun rangee(cases: List<String>, entete: Boolean) {
            val r = ligne().apply { minimumHeight = dp(if (entete) 40 else 56) }
            cases.forEachIndexed { i, c ->
                val t = texte(c, if (entete) 15f else if (i == 0) 17f else 26f, police = if (entete || i == 0) gras else chiffres)
                if (i > 0) t.gravity = Gravity.END
                r.addView(t.place(0, poids = 1f))
            }
            ajouter(colonne(r, filet(if (entete) Teinte.TRAIT_FORT else Teinte.TRAIT)))
        }
        rangee(listOf("Place", "Début", "Fin", "Ralenti"), true)
        places.forEachIndexed { i, p -> rangee(listOf("${i + 1}") + p.map { "$it" }, false) }
        note("Pas les 5 lettres gravées.\nNombres bruts du calculateur.\nPlace 1 n'est pas forcément le cylindre 1.", 14)
    }
}

/** Air mesuré par le débitmètre et air attendu (`21 1D`). Sans verdict. */
class EcranAir(a: Actions) : Ecran(a) {
    override val selonProgramme = true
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
            else -> Bandeau("Air du moteur", "Prêt")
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
        // Moteur arrêté : rien à mesurer.
        val mesure = air?.takeIf { it.regime != 0 }
        griser(a.enEssai() && mesure != null)
        if (air != null && mesure == null) note("Démarre le moteur : rien à mesurer à l'arrêt.")
        fun masse(titre: String, valeur: Float?, origine: String) = ajouter(
            colonne(
                texte(titre, 15f, Teinte.DISCRET, gras),
                texte("${valeur?.roundToInt() ?: "—"} mg/coup", 44f, police = chiffres).place(haut = 4),
                texte(origine, 14f, Teinte.DISCRET).place(haut = 4),
            ),
            16,
        )
        masse("MESURÉ", mesure?.mesure, "Par le débitmètre")
        masse("ATTENDU", mesure?.attendu, "Calculé d'après pression et température")
        val ecart = mesure?.let {
            val part = if (it.attendu > 0) (100 * (it.mesure - it.attendu) / it.attendu).roundToInt() else 0
            "${signe((it.mesure - it.attendu).roundToInt())} mg · ${signe(part)} %"
        } ?: "—"
        ajouter(texte("Écart  $ecart", 22f, police = gras), 16)
        if (mesure != null) {
            ajouter(CourbeAir(context, Direct.courbe()).place(hauteur = dp(140)), 16)
            note("Dernière minute : trait plein mesuré, pointillé attendu.")
        }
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
