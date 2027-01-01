// SPDX-License-Identifier: GPL-3.0-or-later
package fr.protogulix.td5

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View

/** Courbe d'une grandeur dans le temps : fond d'une case, ou grand graphique gradué. */
class Courbe(context: Context, private val graduee: Boolean = false) : View(context) {
    private var points: List<Point> = emptyList()
    private var echelle = 0f
    private val densite = resources.displayMetrics.density
    private val plein = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trait = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = densite * if (graduee) 3f else 2f
        strokeJoin = Paint.Join.ROUND
    }
    private val grille = Paint().apply {
        color = Teinte.TRAIT
        strokeWidth = densite
    }
    private val chiffre = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Teinte.DISCRET
        textSize = 14f * resources.displayMetrics.scaledDensity
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
    }

    init {
        teinter(false)
    }

    fun teinter(alarme: Boolean) {
        plein.color = if (alarme) 0x38FFFFFF else 0xFFD6E6F7.toInt()
        trait.color = when {
            alarme -> 0x66FFFFFF
            graduee -> Teinte.REPERE
            else -> 0xFF8DB4DD.toInt()
        }
    }

    fun montrer(nouveaux: List<Point>, minimum: Float) {
        points = nouveaux
        echelle = minimum
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (points.size < 2) return
        var bas = points.minOf { it.v }
        var haut = points.maxOf { it.v }
        val etendue = maxOf(haut - bas, echelle, kotlin.math.abs(haut) * 0.05f, 1e-3f)
        val milieu = (haut + bas) / 2
        // Un peu d'air au-dessus et au-dessous, sans descendre sous zéro pour rien.
        bas = milieu - etendue * 0.6f
        if (bas < 0 && points.all { it.v >= 0 }) bas = 0f
        haut = bas + etendue * 1.2f
        val gauche = if (graduee) chiffre.measureText("00000") + 6 * densite else 0f
        val marge = if (graduee) 10 * densite else 0f
        val h = height - 2 * marge
        val t0 = points.first().t
        val duree = (points.last().t - t0).coerceAtLeast(1)
        fun x(p: Point) = gauche + (width - gauche) * (p.t - t0) / duree
        fun y(v: Float) = marge + h * (1 - (v - bas) / (haut - bas))
        if (graduee) {
            for (i in 0..4) {
                val v = bas + (haut - bas) * i / 4
                canvas.drawLine(gauche, y(v), width.toFloat(), y(v), grille)
                val texte = if (etendue < 8) "%.1f".format(v) else "%.0f".format(v)
                canvas.drawText(texte, gauche - 6 * densite, y(v) + chiffre.textSize / 3, chiffre)
            }
        }
        val ligne = Path()
        points.forEachIndexed { i, p -> if (i == 0) ligne.moveTo(x(p), y(p.v)) else ligne.lineTo(x(p), y(p.v)) }
        val aire = Path(ligne).apply {
            lineTo(x(points.last()), y(bas))
            lineTo(x(points.first()), y(bas))
            close()
        }
        canvas.drawPath(aire, plein)
        canvas.drawPath(ligne, trait)
    }
}
