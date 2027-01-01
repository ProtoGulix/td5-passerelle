// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.app.AlertDialog

/** La série de tests : une consigne, « Lire » ou « Passer », un rapport à la fin. */
class EcranSerie(a: Actions) : Ecran(a) {
    override val retour = true

    private val gauche = ui.bouton("Passer", R.drawable.ic_redo) {
        if (Serie.courante < Serie.ETAPES.size) {
            Serie.passer()
            a.actualiser()
        } else {
            confirmerRecommencer()
        }
    }
    private val droite = ui.bouton("Lire", R.drawable.ic_play, true) {
        if (Serie.courante < Serie.ETAPES.size) a.lireEtape() else a.aller(Page.RAPPORT)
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
                Serie.recommencer()
                a.actualiser()
            }
            .show()
    }

    override fun bandeau(): Bandeau {
        val i = Serie.courante
        return when {
            a.enEssai() && Serie.enCours >= 0 -> Bandeau("Lecture", "Tenir la position", Teinte.ATTENTION)
            i >= Serie.ETAPES.size -> Bandeau("Série finie", "Envoyer le rapport", Teinte.BON)
            else -> Bandeau("Série de tests", "Étape ${i + 1} sur ${Serie.ETAPES.size}")
        }
    }

    override fun commandes() {
        val fini = Serie.courante >= Serie.ETAPES.size
        gauche.montrer(if (fini) "Recommencer" else "Passer", R.drawable.ic_redo)
        droite.montrer(
            when {
                fini -> "Rapport"
                Serie.nombre(Serie.courante) > 0 -> "Relire"
                else -> "Lire"
            },
            R.drawable.ic_play,
        )
        val libre = !a.enEssai() && !Trajet.actif
        gauche.actif(libre)
        droite.actif(libre)
    }

    override fun empreinte(): Any = listOf(Serie.version, Serie.lus, a.enEssai(), Trajet.actif)

    override fun dessiner() = with(ui) {
        corps.removeAllViews()
        val i = Serie.courante
        if (i < Serie.ETAPES.size) {
            val e = Serie.ETAPES[i]
            ajouter(texte(e.titre, 26f, police = gras), 16)
            ajouter(texte(e.consigne, 19f), 10)
            when {
                a.enEssai() && Serie.total > 0 -> ajouter(texte("${Serie.lus} / ${Serie.total}", 22f, police = gras), 18)
                Serie.nombre(i) > 0 -> note("Lecture interrompue : ${Serie.nombre(i)} gardées. Vérifier le contact, relire.", 18)
                i == 0 -> note("Voiture à l'arrêt, dehors. Lecture seule, environ 10 s par étape.", 18)
            }
        }
        Serie.derniereLue(i)?.let { d ->
            val diff = Serie.changes(d, 0)
            val resume = if (d == 0) "${Serie.nombre(d)} lectures" else
                if (diff.isEmpty()) "rien ne change" else "changé : " + diff.joinToString { "21 $it" }
            note("${Serie.ETAPES[d].titre} : $resume", 18)
        }
        if (Trajet.actif) note("Arrêter d'abord l'enregistrement.")
    }
}
