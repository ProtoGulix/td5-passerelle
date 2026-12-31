// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT

/** Ce que fait l'écran Calculateur. */
enum class Phase { ACCUEIL, LECTURE, RESULTAT, ECHEC }

/** Lecture de la carto en cours ou son résultat. */
object Calculateur {
    @Volatile var phase = Phase.ACCUEIL
    /** Sauvegarde de toute la mémoire, sinon partie carburant seule. */
    @Volatile var complete = false
    @Volatile var lus = 0
    @Volatile var total = 0
    @Volatile var erreur = ""
    /** Écarts du programme, `null` s'il n'a pas été comparé. */
    @Volatile var programme: Int? = null
    /** Écarts du carburant, `null` sans fichier de référence. */
    @Volatile var carburant: Int? = null
    @Volatile var nomLu = ""
    @Volatile var sommeJuste = false
    @Volatile var copie: java.io.File? = null

    fun commencer(toute: Boolean) {
        complete = toute
        lus = 0
        total = 0
        erreur = ""
        programme = null
        carburant = null
        nomLu = ""
        sommeJuste = false
        copie = null
        phase = Phase.LECTURE
    }

    /** Résultat de [Coeur.comparer] ; `false` si le fichier n'a pas pu être comparé. */
    fun recevoirComparaison(texte: String): Boolean {
        val c = texte.split('\t')
        if (c.size != 5 || c[0] != "ok") {
            erreur = c.getOrElse(1) { "comparaison impossible" }
            return false
        }
        programme = c[1].toIntOrNull()
        carburant = c[2].toIntOrNull()
        nomLu = c[3]
        sommeJuste = c[4] == "juste"
        return true
    }
}

class EcranCalculateur(a: Actions) : Ecran(a) {
    override val retour = true

    private val gauche = ui.bouton("") { appui(false) }
    private val droite = ui.bouton("", principal = true) { appui(true) }

    init {
        commander(gauche, droite)
    }

    private fun appui(principal: Boolean) {
        val reference = a.nomReference() != null
        when (Calculateur.phase) {
            Phase.LECTURE -> a.arreterLecture()
            Phase.ECHEC -> a.lireCarto(Calculateur.complete)
            Phase.RESULTAT -> if (Calculateur.complete) a.exporterCopie() else a.lireCarto(true)
            Phase.ACCUEIL -> when {
                !principal -> a.lireCarto(true)
                reference -> a.lireCarto(false)
                else -> a.importerReference()
            }
        }
    }

    override fun commandes() {
        val libre = !a.enEssai() && !Trajet.actif
        gauche.visible(Calculateur.phase == Phase.ACCUEIL)
        gauche.montrer("Sauvegarder", R.drawable.ic_file)
        when (Calculateur.phase) {
            Phase.LECTURE -> droite.montrer("Arrêter", R.drawable.ic_stop, false)
            Phase.ECHEC -> droite.montrer("Réessayer", R.drawable.ic_redo, true)
            Phase.RESULTAT ->
                if (Calculateur.complete) {
                    droite.montrer("Exporter la copie…", R.drawable.ic_share, false)
                } else {
                    droite.montrer("Sauvegarder toute la mémoire", R.drawable.ic_file, true)
                }
            Phase.ACCUEIL ->
                if (a.nomReference() == null) {
                    droite.montrer("Importer un .map", R.drawable.ic_file, true)
                } else {
                    droite.montrer("Lire et comparer", R.drawable.ic_play, true)
                }
        }
        gauche.actif(libre)
        droite.actif(libre || Calculateur.phase == Phase.LECTURE)
    }

    private fun identique() = Calculateur.carburant == 0 && (Calculateur.programme ?: 0) == 0

    override fun bandeau() = when (Calculateur.phase) {
        Phase.ACCUEIL -> Bandeau("Calculateur", "Lecture seule")
        Phase.LECTURE -> Bandeau(
            if (Calculateur.complete) "Sauvegarde en cours" else "Lecture en cours",
            "Ne pas couper le contact",
            Teinte.ATTENTION,
        )
        Phase.ECHEC -> Bandeau("Lecture impossible", "Rien n'a été comparé", Teinte.ERREUR)
        Phase.RESULTAT -> when {
            Calculateur.complete -> Bandeau("Sauvegarde faite", "${Calculateur.total / 1024} ko lus", Teinte.BON)
            Calculateur.carburant == null -> Bandeau("Non comparé", Calculateur.erreur, Teinte.ATTENTION)
            identique() -> Bandeau("Carburant identique", "Identique au fichier importé", Teinte.BON)
            else -> Bandeau("Carburant différent", "Autre que le fichier importé", Teinte.ERREUR)
        }
    }

    override fun empreinte(): Any = listOf(
        Calculateur.phase, Calculateur.lus / 1024, Validation.carto, a.nomReference() ?: "", a.simule,
    )

    private fun grand(texte: String, taille: Float = 20f, haut: Int = 10) =
        ajouter(ui.texte(texte, taille, police = ui.gras).apply { setLineSpacing(0f, 1.2f) }, haut)

    private fun plein(texte: String) = ajouter(ui.texte(texte, 16f).apply { setLineSpacing(0f, 1.2f) }, 8)

    private fun rubrique(titre: String) = ajouter(ui.rubrique(titre))

    private fun resultat(libelle: String, valeur: String, couleur: Int = Teinte.TEXTE) = with(ui) {
        val rang = ligne(
            texte(libelle).place(0, poids = 1f),
            texte(valeur, 16f, couleur, gras).place(WRAP_CONTENT, gauche = 10),
        ).apply { minimumHeight = dp(46) }
        ajouter(colonne(rang, filet()))
    }

    private fun ecarts(libelle: String, n: Int) = resultat(
        libelle,
        if (n == 0) "✓ identique" else "✗ $n octet${if (n > 1) "s différents" else " différent"}",
        if (n == 0) Teinte.BON else Teinte.ERREUR,
    )

    private fun fichierReference(nom: String) = with(ui) {
        rubrique("Fichier de référence")
        val changer = texte("Changer", 16f, police = gras).apply { setPadding(0, dp(14), 0, dp(14)) }
        changer.setOnClickListener { if (!a.enEssai()) a.importerReference() }
        val rang = ligne(
            icone(R.drawable.ic_file).place(dp(24), dp(24)),
            texte(nom, 15f, police = console).place(0, poids = 1f, gauche = 12),
            changer.place(WRAP_CONTENT, gauche = 8),
        ).apply { minimumHeight = dp(56) }
        ajouter(colonne(rang, filet()))
    }

    override fun dessiner() {
        corps.removeAllViews()
        when (Calculateur.phase) {
            Phase.ACCUEIL -> accueil()
            Phase.LECTURE -> lecture()
            Phase.ECHEC -> echec()
            Phase.RESULTAT -> fin()
        }
    }

    private fun accueil() {
        val carto = Validation.carto
        rubrique("Carto en place")
        if (carto == null) {
            plein("Pas lue : lancer le test du câble.")
        } else {
            grand(if (carto.moteur.isEmpty()) "Code inconnu" else "Prévue pour un ${carto.moteur}", 26f)
            plein(carto.famille.ifEmpty { "Véhicule non reconnu" })
            ajouter(
                ui.texte("${carto.carburant} · ${carto.programme} · ${carto.homologation}", 14f, Teinte.DISCRET, ui.console),
                8,
            )
            note("C'est un nom : une carto modifiée garde celui de sa base.", 8)
        }
        rubrique("Moteur monté")
        plein("L'app ne peut pas le lire. Numéro frappé sur le bloc, côté échappement :")
        resultat("10P à 14P", "EU2")
        resultat("15P à 19P", "EU3")
        val reference = a.nomReference()
        if (reference == null) {
            rubrique("Comparer avec un fichier .map")
            note("Importer le .map Nanocom de la carto attendue : la partie carburant est comparée.")
        } else {
            fichierReference(reference)
            rubrique("Avant de lire")
            grand("Voiture à l'arrêt, contact mis.", 19f)
            plein("Laisser le cordon branché et le contact mis jusqu'à la fin.")
            plein("Durée estimée : environ 1 min, pas encore mesurée sur la voiture.")
        }
        rubrique("Sauvegarder")
        note("Copie de toute la mémoire lisible. Durée estimée : environ 10 min.")
    }

    private fun lecture() = with(ui) {
        val total = Calculateur.total
        val part = if (total == 0) 0f else Calculateur.lus.toFloat() / total
        grand("${(part * 100).toInt()} %", 72f, 28)
        val barre = ligne(
            View(context).apply { setBackgroundColor(Teinte.TEXTE) }.place(0, dp(24), part),
            View(context).place(0, dp(24), 1f - part),
        ).apply {
            background = fond(Teinte.FOND, Teinte.TEXTE)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        ajouter(barre, 8)
        grand(if (total == 0) "Ouverture de la session…" else "${Calculateur.lus / 1024} ko sur ${total / 1024} ko", 20f, 12)
        note(
            if (Calculateur.complete) {
                "Toute la mémoire lisible. Durée estimée : environ 10 min."
            } else {
                "Partie carburant. Chaque bloc est lu deux fois."
            },
            18,
        )
    }

    private fun echec() {
        rubrique("Ce qui s'est passé")
        grand(Calculateur.erreur, 20f, 12)
        rubrique("À vérifier")
        listOf("Contact mis", "Cordon bien enfoncé", "Test du câble réussi").forEach { resultat(it, "") }
        note("La carto n'a pas été modifiée : l'app ne fait que lire.", 14)
    }

    private fun fin() {
        val reference = a.nomReference()
        val carburant = Calculateur.carburant
        rubrique(if (Calculateur.complete && reference != null) "Comparé à $reference" else "Résultat")
        Calculateur.programme?.let { ecarts("Programme", it) }
        if (carburant != null) ecarts(if (Calculateur.complete) "Carburant" else "Partie carburant", carburant)
        resultat(
            "Somme de contrôle",
            if (Calculateur.sommeJuste) "✓ juste" else "✗ fausse",
            if (Calculateur.sommeJuste) Teinte.BON else Teinte.ERREUR,
        )
        if (Calculateur.nomLu.isNotEmpty()) resultat("Nom lu", Calculateur.nomLu)
        if (!Calculateur.complete) {
            if (carburant != null && carburant > 0 && Calculateur.sommeJuste) {
                grand("Somme juste mais octets différents : c'est une autre carto qui est en place.", 17f, 14)
            }
            note("Le programme n'est pas comparé ici : il l'est après une sauvegarde complète.", 12)
            reference?.let { fichierReference(it) }
        } else {
            rubrique("Copie")
            plein("Gardée dans l'espace privé de l'app. Elle contient le VIN et le codage antidémarrage.")
            note("Elle ne sort du téléphone que si tu l'exportes.", 8)
        }
    }
}
