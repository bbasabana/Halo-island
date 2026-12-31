package app.halo.ui

import app.halo.core.tr
import android.graphics.*
import app.halo.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Animations de branchement. [t] secondes depuis le branchement ; tout se fige une fois l'island refermée. */
object ChargeArt {
    val names get() = listOf(tr("Liquide", "Liquid"), tr("Énergie", "Energy"), tr("Orbite", "Orbit"))
    private val wave = Path(); private val box = RectF(); private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun ease(x: Float): Float { val v = x.coerceIn(0f, 1f); return 1 - (1 - v) * (1 - v) * (1 - v) }
    /** Suite de nombres stables entre 0 et 1 : mêmes particules à chaque image, sans mémoire à tenir. */
    private fun rnd(i: Int, k: Int): Float { val v = sin(i * 127.1f + k * 311.7f) * 43758.547f; return v - kotlin.math.floor(v) }

    /** Repère : x centré sur 0, y depuis le haut. [safe] : bas de la caméra. */
    fun draw(c: Canvas, ink: Ink, w: Float, h: Float, safe: Float, t: Float, pct: Float, text: String, style: Int, color: Int) {
        val d = ink.d; val e = ease((t - 0.1f) / 1.3f); val shown = pct * e; val col = if (pct <= 0.2f) Tint.ORANGE else color
        when (style) { 0 -> liquid(c, ink, w, h, t, shown, col); 1 -> energy(c, ink, w, h, t, col); else -> orbit(c, ink, w, h, safe, t, shown, col) }
        val cy = if (safe > 0) (safe + h) / 2 - 2 * d else h / 2; val num = "${(shown * 100 + 0.5f).toInt()}"
        if (style == 2) {
            val x = -w / 2 + h * 0.98f; ink.text(c, tr("En charge", "Charging"), x, cy - 11 * d, 18f, Tint.WHITE, Fonts.bold, 0, w / 2 - 22 * d - x); ink.text(c, text, x, cy + 12 * d, 14f, 0xE6FFFFFF.toInt(), Fonts.medium, 0, w / 2 - 22 * d - x)
            return
        }
        // L'éclair arrive en rebondissant.
        val s = 46 * d; val lx = -w / 2 + 20 * d + s / 2; val pop = if (t < 0.6f) 1f + 0.35f * sin((t / 0.6f) * PI.toFloat()) * (1 - t / 0.6f) else 1f + 0.04f * sin(t * 5f); val k = ease(t / 0.3f) * pop
        c.save(); c.scale(k, k, lx, cy); ink.circle(c, lx, cy, s / 2, Color.WHITE); ink.icon(c, R.drawable.ic_bolt, lx, cy, s * 0.68f, 0xFF0B7A3B.toInt().takeIf { col == Tint.GREEN } ?: Color.BLACK); c.restore()
        val pw = ink.measure("%", 18f, Fonts.bold); val rx = w / 2 - 20 * d; ink.text(c, "%", rx, cy + 4 * d, 18f, 0xE6FFFFFF.toInt(), Fonts.bold, 2); val nw = ink.text(c, num, rx - pw - 2 * d, cy, 38f, Tint.WHITE, Fonts.bold, 2)
        val x = lx + s / 2 + 13 * d; val max = rx - pw - nw - 14 * d - x; ink.text(c, tr("En charge", "Charging"), x, cy - 10 * d, 17f, Tint.WHITE, Fonts.bold, 0, max); ink.text(c, text, x, cy + 11 * d, 13.5f, 0xE6FFFFFF.toInt(), Fonts.medium, 0, max)
    }

    /** La couleur envahit l'island jusqu'au niveau de la batterie, avec une vague et des bulles. */
    private fun liquid(c: Canvas, ink: Ink, w: Float, h: Float, t: Float, shown: Float, col: Int) {
        val edge = -w / 2 + w * shown; val calm = 1f - 0.45f * ease(t / 3f)
        for (layer in 0..1) {
            val amp = h * (if (layer == 0) 0.13f else 0.09f) * calm; val ph = t * (if (layer == 0) 4.6f else 6.2f) + layer * 1.9f; val off = if (layer == 0) h * 0.09f else 0f
            wave.rewind(); wave.moveTo(-w / 2, 0f); var y = 0f; val step = h / 18
            while (y <= h + 0.5f) { wave.lineTo(edge + off + sin(y / h * 5.2f + ph) * amp + sin(y / h * 9f - ph * 0.7f) * amp * 0.35f, y); y += step }
            wave.lineTo(-w / 2, h); wave.close()
            ink.paint.color = Color.BLACK; ink.paint.shader = LinearGradient(-w / 2, 0f, edge + h * 0.2f, h, blend(col, Color.BLACK, 0.45f).fade(if (layer == 0) 0.5f else 1f), blend(col, Color.BLACK, 0.2f).fade(if (layer == 0) 0.45f else 0.95f), Shader.TileMode.CLAMP); c.drawPath(wave, ink.paint); ink.paint.shader = null
        }
        c.save(); c.clipPath(wave)
        for (i in 0 until 16) { val p = (t * (0.28f + 0.4f * rnd(i, 1)) + rnd(i, 2)) % 1f; val x = -w / 2 + (w * shown) * rnd(i, 3) + sin(t * 3f + i) * h * 0.04f; ink.circle(c, x, h * (1.05f - 1.1f * p), h * (0.018f + 0.035f * rnd(i, 4)), Color.WHITE.fade(0.4f * sin(p * PI.toFloat()))) }
        c.restore()
    }

    /** Des traits de lumière foncent vers l'éclair, qui répond par des ondes. */
    private fun energy(c: Canvas, ink: Ink, w: Float, h: Float, t: Float, col: Int) {
        val ox = -w / 2 + 43 * ink.d; val oy = h * 0.6f; val s = ink.stroke; s.shader = null; val on = ease(t / 0.4f)
        glow.shader = RadialGradient(ox, oy, w * 0.62f, col.fade(0.5f * on), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawRect(-w / 2, 0f, w / 2, h, glow)
        for (i in 0 until 34) {
            val p = (t * (0.55f + 0.7f * rnd(i, 1)) + rnd(i, 2)) % 1f; val a = (0.22f + rnd(i, 3) * 1.56f) * PI.toFloat(); val far = w * (0.55f + 0.5f * rnd(i, 4)); val near = (1f - p) * (1f - p); val r = far * near + 22 * ink.d; val tail = far * 0.13f * (1f - p) + 3 * ink.d
            s.color = blend(col, Color.WHITE, 0.5f * p).fade(on * sin(p * PI.toFloat()) * 0.95f); s.strokeWidth = (1.1f + 1.6f * rnd(i, 5)) * ink.d
            c.drawLine(ox + cos(a) * r, oy + sin(a) * r * 0.7f, ox + cos(a) * (r + tail), oy + sin(a) * (r + tail) * 0.7f, s)
        }
        for (i in 0..2) { val p = (t * 0.7f + i / 3f) % 1f; s.color = col.fade(0.55f * (1 - p) * on); s.strokeWidth = 2.2f * ink.d * (1 - p) + 0.4f; c.drawCircle(ox, oy, 24 * ink.d + p * h * 0.75f, s) }
    }

    /** Trois comètes tournent autour du pourcentage. */
    private fun orbit(c: Canvas, ink: Ink, w: Float, h: Float, safe: Float, t: Float, shown: Float, col: Int) {
        val cx = -w / 2 + h * 0.52f; val cy = if (safe > 0) (safe * 0.6f + h) / 2 else h / 2; val r = minOf(h - cy, cy) - 13 * ink.d; val s = ink.stroke; val on = ease(t / 0.5f)
        glow.shader = RadialGradient(cx, cy, h * 1.5f, col.fade(0.38f * on), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawRect(-w / 2, 0f, w / 2, h, glow)
        ink.ring(c, cx, cy, r, 5.5f * ink.d, shown, col, Color.WHITE.fade(0.13f)); ink.text(c, "${(shown * 100 + 0.5f).toInt()}", cx, cy, r / ink.d * 0.86f, Tint.WHITE, Fonts.bold, 1)
        s.shader = null
        for (i in 0..2) { val rr = r + (4.5f + i * 3.2f) * ink.d; val a = t * (150f - i * 34f) * (if (i == 1) -1 else 1) + i * 120f; box.set(cx - rr, cy - rr, cx + rr, cy + rr)
            for (q in 0 until 7) { s.color = blend(col, Color.WHITE, 0.4f).fade(on * 0.85f * (1f - q / 7f)); s.strokeWidth = (2f - q * 0.2f) * ink.d; c.drawArc(box, a - q * 9f * (if (i == 1) -1 else 1), 7f, false, s) }
            val rad = Math.toRadians(a.toDouble() + if (i == 1) 0.0 else 7.0); ink.circle(c, cx + cos(rad).toFloat() * rr, cy + sin(rad).toFloat() * rr, 2.6f * ink.d, Color.WHITE.fade(on)) }
    }

    fun blend(a: Int, b: Int, k: Float) = Color.rgb(lerp(Color.red(a).toFloat(), Color.red(b).toFloat(), k).toInt(), lerp(Color.green(a).toFloat(), Color.green(b).toFloat(), k).toInt(), lerp(Color.blue(a).toFloat(), Color.blue(b).toFloat(), k).toInt())
}
