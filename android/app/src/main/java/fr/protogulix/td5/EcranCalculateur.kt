// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout

/** Ce que fait l'écran Calculateur. */
enum class Phase { ACCUEIL, LECTURE, RESULTAT, ECHEC }

/** Somme de contrôle d'une partie carburant : total recompté et correction inscrite. */
data class Somme(val total: Int, val inscrite: Int) {
    val juste get() = total == ATTENDU
    /** Correction qui rendrait le total juste. */
    val voulue get() = (inscrite + ATTENDU - total) and 0xFFFF

    companion object {
        const val ATTENDU = 0xA5A5

        fun de(total: String, inscrite: String): Somme? {
            val t = total.toIntOrNull(16) ?: return null
            return Somme(t, inscrite.toIntOrNull(16) ?: return null)
        }
    }
}

/** Lecture de la carto en cours ou son résultat. */
object Calculateur {
    @Volatile var phase = Phase.ACCUEIL
    /** Copie de toute la mémoire, sinon partie carburant seule. */
    @Volatile var complete = false
    @Volatile var lus = 0
    @Volatile var total = 0
    @Volatile var erreur = ""
    /** Écarts du programme, `null` s'il n'a pas été comparé. */
    @Volatile var programme: Int? = null
    /** Écarts du carburant, `null` sans fichier de référence. */
    @Volatile var carburant: Int? = null
    /** Somme lue dans la voiture. */
    @Volatile var somme: Somme? = null
    @Volatile var copie: java.io.File? = null
    /** Après une copie : le détail des sommes est affiché. */
    @Volatile var detail = false
    @Volatile var explication = false
    /** Le dernier fichier choisi n'est pas un .map. */
    @Volatile var refuse = false
    /** La différence entre .map et .bin est affichée. */
    @Volatile var fichiers = false
    /** Contenu en attente du choix de sa destination. */
    @Volatile var aExporter: ByteArray? = null
    /** Le fichier refusé a la forme d'un .map mais sa somme Nanocom est fausse. */
    @Volatile var abime = false

    fun commencer(toute: Boolean) {
        complete = toute
        lus = 0
        total = 0
        erreur = ""
        programme = null
        carburant = null
        somme = null
        copie = null
        detail = false
        explication = false
        refuse = false
        fichiers = false
        phase = Phase.LECTURE
    }

    /** Résultat de [Coeur.comparer]. */
    fun recevoirComparaison(texte: String) {
        val c = texte.split('\t')
        if (c.size != 6 || c[0] != "ok") {
            erreur = c.getOrElse(1) { "comparaison impossible" }
            return
        }
        programme = c[1].toIntOrNull()
        carburant = c[2].toIntOrNull()
        somme = Somme.de(c[4], c[5])
    }

    /** Referme la vue ouverte par-dessus l'écran ; `false` s'il n'y en a pas. */
    fun fermerVue(): Boolean {
        when {
            explication -> explication = false
            fichiers -> fichiers = false
            refuse -> refuse = false
            detail -> detail = false
            // D'un résultat ou d'un échec, on revient au choix du fichier.
            phase == Phase.RESULTAT || phase == Phase.ECHEC -> phase = Phase.ACCUEIL
            else -> return false
        }
        return true
    }
}

class EcranCalculateur(a: Actions) : Ecran(a) {
    override val retour = true

    private val gauche = ui.bouton("") { actions.first?.invoke() }
    private val droite = ui.bouton("", principal = true) { actions.second?.invoke() }
    private var actions: Pair<(() -> Unit)?, (() -> Unit)?> = null to null

    init {
        commander(gauche, droite)
    }

    /** Voiture fausse alors que le fichier est juste : la seule alerte rouge. */
    private fun alerte() = Calculateur.somme?.juste == false && a.sommeReference()?.juste == true

    private fun identique() = Calculateur.carburant == 0 && (Calculateur.programme ?: 0) == 0

    /** Après une copie comparée, sans alerte ni demande de détail. */
    private fun copieFaite() =
        Calculateur.complete && Calculateur.carburant != null && !Calculateur.detail && !alerte()

    override fun commandes() {
        val libre = !a.enEssai() && !Trajet.actif
        var g: Triple<String, Int, () -> Unit>? = null
        var d: Triple<String, Int, () -> Unit>? = null
        var fort = true
        val exporter = Triple("Exporter…", R.drawable.ic_share) { a.exporterCopie() }
        when {
            Calculateur.explication ->
                d = Triple("Retour au résultat", R.drawable.ic_back) { Calculateur.explication = false; a.actualiser() }
            Calculateur.fichiers ->
                d = Triple("Retour", R.drawable.ic_back) { Calculateur.fichiers = false; a.actualiser() }
            Calculateur.refuse ->
                d = Triple("Choisir un autre fichier", R.drawable.ic_file) { a.importerReference() }
            Calculateur.phase == Phase.LECTURE -> {
                d = Triple("Arrêter", R.drawable.ic_stop) { a.arreterLecture() }
                fort = false
            }
            Calculateur.phase == Phase.ECHEC ->
                d = Triple("Réessayer", R.drawable.ic_redo) { a.lireCarto(Calculateur.complete) }
            Calculateur.phase == Phase.ACCUEIL ->
                if (a.nomReference() == null) {
                    g = Triple("Copier", R.drawable.ic_phone) { a.lireCarto(true) }
                    d = Triple("Importer", R.drawable.ic_file) { a.importerReference() }
                } else {
                    d = Triple("Comparer avec la voiture", R.drawable.ic_play) { a.lireCarto(false) }
                }
            copieFaite() -> {
                g = Triple("Voir les sommes", R.drawable.ic_ruler) { Calculateur.detail = true; a.actualiser() }
                d = exporter
            }
            Calculateur.complete -> {
                if (Calculateur.carburant == null) {
                    g = Triple("Choisir mon fichier", R.drawable.ic_file) { a.importerReference() }
                }
                d = exporter
            }
            alerte() -> d = Triple("Relancer", R.drawable.ic_redo) { a.lireCarto(false) }
            else -> d = Triple("Copier toute la mémoire", R.drawable.ic_phone) { a.lireCarto(true) }
        }
        actions = g?.third to d?.third
        gauche.visible(g != null)
        g?.let { gauche.montrer(it.first, it.second) }
        d?.let { droite.montrer(it.first, it.second, fort) }
        val actif = libre || Calculateur.phase == Phase.LECTURE || Calculateur.explication || Calculateur.fichiers
        gauche.actif(actif)
        droite.actif(actif)
    }

    override fun bandeau(): Bandeau {
        val n = Calculateur.carburant
        return when {
            Calculateur.explication -> Bandeau("Somme de contrôle", "En deux mots")
            Calculateur.fichiers -> Bandeau(".map ou .bin ?", "Deux fichiers")
            Calculateur.refuse -> if (Calculateur.abime) {
                Bandeau("Fichier abîmé", "Le fichier ne se vérifie pas", Teinte.ERREUR)
            } else {
                Bandeau("Fichier refusé", "Ni .map ni sauvegarde .bin", Teinte.ERREUR)
            }
            Calculateur.phase == Phase.ACCUEIL ->
                if (a.nomReference() == null) {
                    Bandeau("Calculateur", "Vérifier les réglages du moteur")
                } else {
                    Bandeau("Prêt à comparer", "Fichier vérifié")
                }
            Calculateur.phase == Phase.LECTURE -> Bandeau(
                if (Calculateur.complete) "Copie en cours" else "Lecture en cours",
                "Ne coupe pas le contact",
                Teinte.ATTENTION,
            )
            Calculateur.phase == Phase.ECHEC -> Bandeau("Lecture impossible", "Rien n'a été comparé", Teinte.ERREUR)
            copieFaite() -> Bandeau("Copie faite", "Gardée sur ce téléphone", Teinte.BON)
            alerte() -> Bandeau("Alerte sur la voiture", "Somme fausse, le fichier est bon", Teinte.ERREUR)
            n == null -> Bandeau("Copie faite", "Aucun fichier pour comparer")
            !identique() -> {
                val total = n + (Calculateur.programme ?: 0)
                Bandeau("Ce n'est pas la même", "$total octet${if (total > 1) "s diffèrent" else " diffère"}", Teinte.ERREUR)
            }
            Calculateur.somme?.juste == true && a.sommeReference()?.juste == true ->
                Bandeau("Tout est bon", "Voiture et fichier identiques", Teinte.BON)
            else -> Bandeau("C'est la bonne carto", "Voiture et fichier identiques", Teinte.BON)
        }
    }

    override fun empreinte(): Any = listOf(
        Calculateur.phase, Calculateur.lus / 1024, Calculateur.detail, Calculateur.explication,
        Calculateur.refuse, Calculateur.fichiers, a.referenceBin(), Validation.carto, a.nomReference() ?: "", a.sommeReference() ?: "", a.simule,
    )

    override fun dessiner() {
        corps.removeAllViews()
        when {
            Calculateur.explication -> explication()
            Calculateur.fichiers -> differences()
            Calculateur.refuse -> refus()
            Calculateur.phase == Phase.ACCUEIL -> accueil()
            Calculateur.phase == Phase.LECTURE -> lecture()
            Calculateur.phase == Phase.ECHEC -> echec()
            copieFaite() -> copie()
            else -> resultat()
        }
    }

    // --- Éléments ---

    private fun texte(contenu: CharSequence, taille: Float = 16f, haut: Int = 10, gras: Boolean = false) =
        ajouter(
            ui.texte(contenu, taille, police = if (gras) ui.gras else ui.moyen).apply { setLineSpacing(0f, 1.2f) },
            haut,
        )

    private fun etapes(faites: Int) = with(ui) {
        val rang = ligne()
        listOf("1. Fichier", "2. Lecture", "3. Résultat").forEachIndexed { i, nom ->
            val fait = i < faites
            val t = texte(nom, 15f, if (fait) Teinte.TEXTE else Teinte.DISCRET, gras).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(8))
            }
            val trait = View(context).apply { setBackgroundColor(if (fait) Teinte.TEXTE else Teinte.TRAIT) }
            rang.addView(colonne(t.place(), trait.place(hauteur = dp(5))).place(0, poids = 1f, gauche = if (i > 0) 6 else 0))
        }
        ajouter(rang)
    }

    /** Les deux bouts de la comparaison et leur lien. */
    private fun schema(
        voiture: Int,
        lien: Int,
        legende: String,
        droite: Int,
        icone: Int = R.drawable.ic_file,
        nom: String = "Ton fichier",
        signe: Int = R.drawable.ic_dash,
    ) = with(ui) {
        fun fondu(teinte: Int) = when (teinte) {
            Teinte.BON -> Teinte.FOND_BON
            Teinte.ERREUR -> Teinte.FOND_ERREUR
            Teinte.ATTENTION -> Teinte.FOND_ATTENTION
            else -> Teinte.CASE
        }
        fun noeud(image: Int, libelle: String, teinte: Int): View {
            val cadre = FrameLayout(context)
            cadre.background = fond(fondu(teinte), teinte, 10, 3)
            cadre.addView(icone(image, teinte), FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
            val t = texte(libelle, 14f, police = gras).apply { gravity = Gravity.CENTER }
            return colonne(cadre.place(dp(68), dp(68)), t.place(haut = 6)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }.place(dp(96))
        }
        fun trait() = View(context).apply { setBackgroundColor(lien) }.place(0, dp(5), 1f)
        val t = texte(legende, 13f, lien, gras).apply { gravity = Gravity.CENTER }
        val milieu = colonne(
            ligne(trait(), pastille(signe, lien), trait()).place(),
            t.place(haut = 6),
        ).apply { setPadding(0, dp(17), 0, 0) }
        val rang = ligne(noeud(R.drawable.ic_chip, "Dans la voiture", voiture), milieu.place(0, poids = 1f), noeud(icone, nom, droite))
        rang.gravity = Gravity.TOP
        ajouter(rang, 12)
    }

    /** Détail d'une somme de contrôle. */
    private fun carte(titre: String, image: Int, somme: Somme, teinte: Int) = with(ui) {
        fun valeur(libelle: String, v: String, couleur: Int = Teinte.TEXTE) = ligne(
            texte(libelle, 15f).place(0, poids = 1f),
            texte(v, 15f, couleur, console).place(WRAP_CONTENT, gauche = 8),
        ).apply { setPadding(0, dp(2), 0, dp(2)) }
        val fondu = when (teinte) {
            Teinte.BON -> Teinte.FOND_BON
            Teinte.ERREUR -> Teinte.FOND_ERREUR
            else -> Teinte.FOND_ATTENTION
        }
        val etat = texte(if (somme.juste) "✓ juste" else "✗ fausse", 15f, Teinte.FOND, gras)
        etat.background = GradientDrawable().apply {
            setColor(teinte)
            cornerRadius = dp(4).toFloat()
        }
        etat.setPadding(dp(8), dp(4), dp(8), dp(4))
        val entete = ligne(
            icone(image).place(dp(26), dp(26)),
            texte(titre, 17f, police = gras).place(0, poids = 1f, gauche = 10),
            etat.place(WRAP_CONTENT),
        )
        entete.setBackgroundColor(fondu)
        entete.marges(10, 8)
        val lignes = colonne(
            valeur("Attendu", "%04X".format(Somme.ATTENDU)),
            valeur("Trouvé", "%04X".format(somme.total), if (somme.juste) Teinte.TEXTE else teinte),
        )
        if (!somme.juste) {
            lignes.addView(valeur("Correction : inscrite → juste", "%04X → %04X".format(somme.inscrite, somme.voulue)))
        }
        lignes.marges(10, 6)
        val carte = colonne(entete.place(), lignes.place())
        carte.background = fond(Teinte.FOND, teinte, 8, 3)
        carte.setPadding(dp(3), dp(3), dp(3), dp(3))
        ajouter(carte, 10)
    }

    private fun carteVoiture(somme: Somme) =
        carte("Dans la voiture", R.drawable.ic_chip, somme, teinte(somme, alerte()))

    private fun carteFichier(somme: Somme) = carte("Ton fichier", R.drawable.ic_file, somme, teinte(somme, false))

    private fun teinte(somme: Somme, alerte: Boolean) = when {
        somme.juste -> Teinte.BON
        alerte -> Teinte.ERREUR
        else -> Teinte.ATTENTION
    }

    private fun conclusion(titre: String, detail: String, teinte: Int) = with(ui) {
        val fondu = if (teinte == Teinte.ERREUR) Teinte.FOND_ERREUR else Teinte.CASE
        val bloc = colonne(texte(titre, 18f, police = gras), texte(detail, 15f).place(haut = 3))
        bloc.marges(12, 10)
        val rang = ligne(View(context).apply { setBackgroundColor(teinte) }.place(dp(7), MATCH_PARENT), bloc.place(0, poids = 1f))
        rang.setBackgroundColor(fondu)
        ajouter(rang, 10)
    }

    private fun lienCopie() {
        if (Calculateur.copie != null) lien("Exporter la dernière sauvegarde") { a.exporterCopie() }
    }

    private fun lienExplication() = lien("La somme de contrôle ?") { Calculateur.explication = true }

    private fun lienFichiers() = lien(".map ou .bin ?") { Calculateur.fichiers = true }

    private fun lien(libelle: String, action: () -> Unit) = with(ui) {
        val t = texte(libelle, 16f, police = gras).apply {
            gravity = Gravity.CENTER
            minHeight = dp(52)
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        }
        t.setOnClickListener {
            action()
            a.actualiser()
        }
        ajouter(t, 4)
    }

    private fun barre(part: Float) = with(ui) {
        ligne(
            View(context).apply { setBackgroundColor(Teinte.TEXTE) }.place(0, dp(24), part),
            View(context).place(0, dp(24), 1f - part),
        ).apply {
            background = fond(Teinte.FOND, Teinte.TEXTE)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
    }

    private fun ligneCopie(titre: String, sous: String, n: Int) = with(ui) {
        val etat = if (n == 0) "✓ identique" else "✗ $n différent${if (n > 1) "s" else ""}"
        val rang = ligne(
            colonne(texte(titre, 17f, police = gras), texte(sous, 14f, Teinte.DISCRET)).place(0, poids = 1f),
            texte(etat, 16f, if (n == 0) Teinte.BON else Teinte.ERREUR, gras).place(WRAP_CONTENT, gauche = 8),
        ).apply { minimumHeight = dp(52) }
        ajouter(colonne(rang, filet()))
    }

    // --- Écrans ---

    private fun accueil() = with(ui) {
        val nom = a.nomReference()
        etapes(1)
        if (nom == null) {
            schema(Teinte.TEXTE, Teinte.TRAIT_FORT, "Pas encore comparés", Teinte.TRAIT_FORT)
            vide(R.drawable.ic_file, "Aucun fichier", "Importe un .map ou un .bin.")
            val carto = Validation.carto
            val annonce = when {
                carto == null -> "pas lue, lancer la connexion"
                carto.moteur.isEmpty() -> "code inconnu"
                else -> "${carto.famille.substringBefore(',')}, moteur ${carto.moteur}"
            }
            texte("Carto annoncée : $annonce", 16f, 12)
            lienCopie()
            lienFichiers()
            return@with
        }
        val somme = a.sommeReference()
        schema(
            Teinte.TEXTE, Teinte.TRAIT_FORT, "Pas encore comparés",
            if (somme?.juste == true) Teinte.BON else Teinte.ATTENTION,
        )
        val changer = texte("Changer", 16f, police = gras).apply { setPadding(0, dp(14), 0, dp(14)) }
        changer.setOnClickListener { if (!a.enEssai()) a.importerReference() }
        val rang = ligne(
            icone(R.drawable.ic_file).place(dp(24), dp(24)),
            texte(nom, 15f, police = console).place(0, poids = 1f, gauche = 10),
            changer.place(WRAP_CONTENT, gauche = 8),
        ).apply { minimumHeight = dp(52) }
        ajouter(colonne(rang, filet()), 8)
        if (somme != null) {
            carteFichier(somme)
            if (!somme.juste) conclusion("Fichier : somme fausse", "À corriger avant de réécrire.", Teinte.ATTENTION)
        }
        if (a.referenceBin()) {
            lien("Enregistrer en .map (NNN)") { a.exporterMapReference() }
            texte("Extrait du .bin, jamais essayé au flash.", 14f, 0)
        }
        texte("À l'arrêt, contact mis. Environ 1 min.", 16f, 10)
        lienCopie()
        lienFichiers()
        lienExplication()
    }

    private fun lecture() {
        val total = Calculateur.total
        val part = if (total == 0) 0f else Calculateur.lus.toFloat() / total
        if (!Calculateur.complete) etapes(2)
        schema(
            Teinte.TEXTE, Teinte.ATTENTION, if (Calculateur.complete) "Copie…" else "Lecture…",
            if (Calculateur.complete) Teinte.TEXTE else Teinte.BON,
            if (Calculateur.complete) R.drawable.ic_phone else R.drawable.ic_file,
            if (Calculateur.complete) "Ce téléphone" else "Ton fichier",
            R.drawable.ic_chip,
        )
        texte("${(part * 100).toInt()} %", 64f, 24, gras = true)
        ajouter(barre(part), 8)
        texte(if (total == 0) "Connexion…" else "${Calculateur.lus / 1024} ko sur ${total / 1024} ko", 20f, 12, gras = true)
        if (Calculateur.complete) texte("Environ 10 min.", 16f, 8)
    }

    private fun echec() {
        etapes(2)
        schema(Teinte.TRAIT_FORT, Teinte.ERREUR, "Pas de lecture", Teinte.TRAIT_FORT, signe = R.drawable.ic_ko)
        vide(R.drawable.ic_ko, "La voiture refuse", "Vérifie contact et cordon.")
        ajouter(ui.texte(Calculateur.erreur, 13f, Teinte.DISCRET, ui.console), 14)
        if (a.nomReference() != null) lienChanger()
    }

    private fun refus() {
        etapes(0)
        schema(Teinte.TRAIT_FORT, Teinte.ERREUR, "Rien à comparer", Teinte.ERREUR, signe = R.drawable.ic_ko)
        vide(
            R.drawable.ic_file,
            if (Calculateur.abime) "Fichier abîmé" else "Fichier non reconnu",
            "Choisis un autre fichier.",
        )
    }

    private fun explication() {
        texte("Les réglages additionnés doivent donner A5A5.", 19f, 18)
        texte("Juste : calcul à jour.", 17f, 14)
        texte("Fausse : carto modifiée sans recalcul, ou abîmée.", 17f, 8)
        texte("Elle ne prouve pas que deux cartos sont identiques : ça, c'est la comparaison octet par octet.", 17f, 14)
    }

    private fun differences() {
        texte(".map : la carto", 19f, 18, gras = true)
        texte("Programme et carburant. Flashable sur un NNN, pas sur un MSB.", 17f, 4)
        texte(".bin : ta sauvegarde", 19f, 18, gras = true)
        texte("La même chose, plus le VIN et l'antidémarrage. À ne pas partager.", 17f, 4)
        texte("Cette application ne flashe rien.", 16f, 18)
    }

    private fun copie() {
        val programme = Calculateur.programme
        val carburant = Calculateur.carburant ?: return
        schema(Teinte.BON, Teinte.BON, "${Calculateur.total / 1024} ko copiés", Teinte.BON, R.drawable.ic_phone, "Ce téléphone", R.drawable.ic_ok)
        texte("Comparé à ton fichier", 19f, 18, gras = true)
        ligneCopie("Carburant", "les réglages", carburant)
        programme?.let { ligneCopie("Programme", "le logiciel", it) }
        texte("Somme du programme : non vérifiable.", 15f, 10)
        texte("Contient le VIN et le code antidémarrage : ne pas partager.", 15f, 10, gras = true)
        lienChanger()
        lienFichiers()
    }

    /** Comparaison et sommes des deux côtés. */
    private fun resultat() {
        val voiture = Calculateur.somme
        val fichier = a.sommeReference()
        val compare = Calculateur.carburant != null
        etapes(3)
        val couleurVoiture = voiture?.let { teinte(it, alerte()) } ?: Teinte.TRAIT_FORT
        val couleurFichier = if (compare) fichier?.let { teinte(it, false) } ?: Teinte.TRAIT_FORT else Teinte.TRAIT_FORT
        val (lien, legende, signe) = when {
            !compare -> Triple(Teinte.TRAIT_FORT, "Rien à comparer", R.drawable.ic_ko)
            alerte() -> Triple(Teinte.ATTENTION, "Sommes différentes", R.drawable.ic_warn)
            identique() -> Triple(Teinte.BON, "Identiques", R.drawable.ic_ok)
            else -> Triple(Teinte.ERREUR, "Différents", R.drawable.ic_ko)
        }
        schema(couleurVoiture, lien, legende, couleurFichier, signe = signe)
        voiture?.let { carteVoiture(it) }
        if (compare) fichier?.let { carteFichier(it) }
        when {
            alerte() -> conclusion("N'écris rien", "Relance la comparaison.", Teinte.ERREUR)
            !compare -> if (voiture?.juste == false) {
                conclusion("Cause inconnue", "Importe le .map pour comparer.", Teinte.ATTENTION)
            }
            !identique() -> conclusion("Autre carto dans la voiture", "Vérifie le fichier choisi.", Teinte.ERREUR)
            voiture?.juste == false ->
                conclusion("Même erreur que le fichier", "Lecture bonne. À corriger avant de réécrire.", Teinte.ATTENTION)
        }
        if (compare) lienChanger()
        lienExplication()
    }

    private fun lienChanger() = lien("Changer de fichier") { if (!a.enEssai()) a.importerReference() }
}
