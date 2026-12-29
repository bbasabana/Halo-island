package app.halo.home

import android.graphics.*
import app.halo.Prefs
import app.halo.ui.*

/** Matière des widgets : verre liquide clair, verre fumé, ou couleur pleine. */
class Glass(private val ink: Ink) {
    private val d = ink.d; private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    companion object { /** Style imposé le temps d'un aperçu, ou -1. */ var preview = -1 }
    private val skin get() = if (preview >= 0) preview else Prefs.skin
    val on get() = skin < 2
    /** Texte secondaire, lisible sur le verre comme sur la couleur. */
    val soft get() = if (on) 0xBFFFFFFF.toInt() else 0xFFAEAEB2.toInt()
    val line get() = 0x33FFFFFF
    val accent get() = Prefs.accent
    fun onAccent(c: Int = accent) = if (Color.luminance(c) > 0.36f) 0xFF111114.toInt() else Tint.WHITE

    fun radius(b: RectF) = minOf(26 * d, minOf(b.width(), b.height()) * 0.3f)

    fun card(c: Canvas, b: RectF, rad: Float = radius(b)) { Ink.squircle(path, b.left, b.top, b.right, b.bottom, rad); shape(c, path, b) }
    fun disc(c: Canvas, x: Float, y: Float, r: Float) { path.rewind(); path.addCircle(x, y, r, Path.Direction.CW); shape(c, path, RectF(x - r, y - r, x + r, y + r)) }

    /** Teinte sombre pour la lecture, reflet en diagonale, puis un filet de lumière sur la tranche. */
    fun shape(c: Canvas, p: Path, b: RectF) {
        if (!on) { fill.shader = LinearGradient(0f, b.top, 0f, b.bottom, 0xFF232326.toInt(), 0xFF111113.toInt(), Shader.TileMode.CLAMP); c.drawPath(p, fill); return }
        val smoke = skin == 1
        fill.shader = null; fill.color = if (smoke) 0xA60C0C10.toInt() else 0x6B12121A; c.drawPath(p, fill)
        fill.shader = LinearGradient(b.left, b.top, b.right, b.bottom, intArrayOf(if (smoke) 0x38FFFFFF else 0x57FFFFFF, if (smoke) 0x14FFFFFF else 0x26FFFFFF, if (smoke) 0x0AFFFFFF else 0x17FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(p, fill); edge(c, p, b)
    }

    fun edge(c: Canvas, p: Path, b: RectF) {
        rim.strokeWidth = 1.1f * d
        rim.shader = LinearGradient(b.left, b.top, b.right, b.bottom, intArrayOf(0xA6FFFFFF.toInt(), 0x1FFFFFFF, 0x24FFFFFF, 0x73FFFFFF), floatArrayOf(0f, 0.38f, 0.66f, 1f), Shader.TileMode.CLAMP); c.drawPath(p, rim)
    }

    /** Puits plus sombre, creusé dans le verre. */
    fun well(c: Canvas, l: Float, t: Float, r: Float, b: Float) = ink.round(c, l, t, r, b, (b - t) / 2, 0x40000000)
    /** Pastille pleine entourée d'un halo. */
    fun knob(c: Canvas, x: Float, y: Float, r: Float, color: Int) { ink.circle(c, x, y, r * 1.28f, color.fade(0.32f)); ink.circle(c, x, y, r, color) }
}
