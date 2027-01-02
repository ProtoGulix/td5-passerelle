// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog

/** La série de tests : une consigne, « Lire » ou « Passer », un rapport à la fin. */
class EcranSerie(a: Actions) : Ecran(a) {
    override val retour = true

    private val gauche = ui.bouton("Passer", R.drawable.ic_redo) {
        if (SerieTests.courante < SerieTests.ETAPES.size) {
            SerieTests.passer()
            a.actualiser()
        } else {
            confirmerRecommencer()
        }
    }
    private val droite = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (SerieTests.courante < SerieTests.ETAPES.size) a.lireEtape() else a.aller(Page.RAPPORT)
    }

    init {
        commander(gauche, droite)
    }

    private fun confirmerRecommencer() {
        AlertDialog.Builder(ui.context)
            .setTitle("Recommencer la série ?")
            .setMessage("Les lectures gardées sont effacées.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Recommencer") { _, _ ->
                SerieTests.recommencer()
                a.actualiser()
            }
            .show()
    }

    override fun bandeau(): Bandeau {
        val i = SerieTests.courante
        return when {
            a.enEssai() && SerieTests.enCours >= 0 -> Bandeau("Lecture", "Tenir la position", Teinte.ATTENTION)
            i >= SerieTests.ETAPES.size -> Bandeau("Série finie", "Envoyer le rapport", Teinte.BON)
            else -> Bandeau("Série de tests", "Étape ${i + 1} sur ${SerieTests.ETAPES.size}")
        }
    }

    override fun commandes() {
        val fini = SerieTests.courante >= SerieTests.ETAPES.size
        gauche.montrer(if (fini) "Recommencer" else "Passer", R.drawable.ic_redo)
        droite.montrer(
            when {
                fini -> "Rapport"
                SerieTests.nombre(SerieTests.courante) > 0 -> "Relire"
                else -> "Lire"
            },
            R.drawable.ic_play,
        )
        val libre = !a.enEssai() && !Trajet.actif
        gauche.actif(libre)
        droite.actif(libre)
    }

    override fun empreinte(): Any = listOf(SerieTests.version, SerieTests.lus, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val i = SerieTests.courante
        if (i < SerieTests.ETAPES.size) {
            val e = SerieTests.ETAPES[i]
            ajouter(texte(e.titre, 26f, police = gras), 16)
            ajouter(texte(e.consigne, 19f), 10)
            when {
                a.enEssai() && SerieTests.total > 0 -> ajouter(texte("${SerieTests.lus} / ${SerieTests.total}", 22f, police = gras), 18)
                SerieTests.nombre(i) > 0 -> note("Lecture interrompue : ${SerieTests.nombre(i)} gardées. Vérifier le contact, relire.", 18)
                i == 0 -> note("Voiture à l'arrêt, dehors. Lecture seule, environ 10 s par étape.", 18)
            }
        }
        SerieTests.derniereLue(i)?.let { d ->
            val diff = SerieTests.changes(d, 0)
            val resume = if (d == 0) "${SerieTests.nombre(d)} lectures" else
                if (diff.isEmpty()) "rien ne change" else "changé : " + diff.joinToString { "21 $it" }
            note("${SerieTests.ETAPES[d].titre} : $resume", 18)
        }
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
    }
}
