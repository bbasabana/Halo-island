package app.halo.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Typeface
import app.halo.R
import app.halo.core.tr
import kotlin.math.abs
import kotlin.math.sin

/** Démonstrations du guide : un petit écran de réglages où un doigt montre exactement quoi toucher. */
class GuideArt(private val ink: Ink) {
    private val d = ink.d; private val clip = Path()

    companion object { const val LOOP = 5.2f }

    /** Avancement adouci de 0 à 1 entre [from] et [to] secondes. */
    private fun at(t: Float, from: Float, to: Float): Float { val v = ((t - from) / (to - from)).coerceIn(0f, 1f); return v * v * (3 - 2 * v) }

    private fun panel(c: Canvas, w: Float, h: Float, title: String): Float {
        val m = 26 * d; ink.round(c, m, 20 * d, w - m, h + 40 * d, 28 * d, 0xFF101012.toInt()); ink.text(c, "‹", m + 18 * d, 45 * d, 24f, Color.WHITE)
        ink.text(c, title, m + 38 * d, 46 * d, 16f, Color.WHITE, Fonts.bold, 0, w - 2 * m - 86 * d); return m
    }

    /** Pastille du doigt : elle se déplace de ([x0], [y0]) à ([x1], [y1]) puis appuie. */
    private fun finger(c: Canvas, x: Float, y: Float, press: Float, alpha: Float) {
        if (alpha <= 0f) return
        ink.circle(c, x, y, (15 - 4 * press) * d, Color.WHITE.fade(0.38f * alpha)); ink.circle(c, x, y, (10 - 3 * press) * d, Color.WHITE.fade(0.9f * alpha))
    }
    private fun pulse(c: Canvas, x: Float, y: Float, r: Float, k: Float) { ink.stroke.shader = null; ink.stroke.strokeWidth = 2 * d; ink.stroke.color = Tint.ORANGE.fade(1 - k); c.drawCircle(x, y, r * (0.7f + 0.6f * k), ink.stroke) }

    fun logo(c: Canvas, x: Float, y: Float, s: Float) {
        ink.round(c, x - s / 2, y - s / 2, x + s / 2, y + s / 2, s * 0.26f, 0xFF7D5BD0.toInt()); ink.round(c, x - s * 0.33f, y - s * 0.14f, x + s * 0.33f, y + s * 0.14f, s * 0.14f, Color.BLACK)
        ink.stroke.shader = null; ink.stroke.strokeWidth = s * 0.045f; ink.stroke.color = Tint.GREEN; c.drawCircle(x - s * 0.2f, y, s * 0.065f, ink.stroke)
        ink.stroke.color = Color.WHITE; for (i in 0..2) { val q = s * (if (i == 1) 0.07f else 0.035f); c.drawLine(x + s * (0.13f + i * 0.06f), y - q, x + s * (0.13f + i * 0.06f), y + q, ink.stroke) }
    }

    private fun toggle(c: Canvas, x: Float, y: Float, on: Float) { val w = 40 * d; val r = 12 * d; ink.round(c, x - w / 2, y - r, x + w / 2, y + r, r, ChargeArt.blend(0xFF48484A.toInt(), Tint.GREEN, on)); ink.circle(c, x + lerp(-8f, 8f, on) * d, y, 9.5f * d, Color.WHITE) }

    private fun line(c: Canvas, m: Float, w: Float, y: Float, label: String, halo: Boolean, hot: Float, dim: Float = 0.45f) {
        if (hot > 0f) ink.round(c, m + 8 * d, y - 23 * d, w - m - 8 * d, y + 23 * d, 15 * d, 0x33FFFFFF.fade(hot * 0.2f / 0.2f))
        if (halo) logo(c, m + 34 * d, y, 30 * d) else ink.round(c, m + 20 * d, y - 13 * d, m + 46 * d, y + 13 * d, 8 * d, 0xFF3A3A3C.toInt())
        if (label.isNotEmpty()) ink.text(c, label, m + 60 * d, y, 15f, Color.WHITE, Fonts.medium, 0, w - 2 * m - 120 * d) else ink.round(c, m + 60 * d, y - 4 * d, m + (if (y.toInt() % 2 == 0) 150 else 176) * d, y + 4 * d, 4 * d, 0xFF3A3A3C.toInt().fade(dim * 2))
    }

    /** Une page de réglages : [shelf] à ouvrir d'abord s'il est donné, puis l'interrupteur de Halo. */
    fun switch(c: Canvas, w: Float, h: Float, t: Float, title: String, shelf: String?) {
        val first = shelf != null; val open = if (first) at(t, 1.5f, 1.9f) else 1f; val s0 = if (first) 1.9f else 0.2f
        if (open < 1f) {
            val m = panel(c, w, h, title); listOf("", "", shelf!!).forEachIndexed { i, s -> line(c, m, w, (92 + i * 50) * d, s, false, if (i == 2) at(t, 0.9f, 1.3f) else 0f); if (i == 2) ink.text(c, "›", w - m - 24 * d, 192 * d, 22f, Tint.GREY, Fonts.regular, 1) }
            val k = at(t, 0.2f, 1f); finger(c, lerp(w * 0.8f, w * 0.52f, k), lerp(h * 0.98f, 196 * d, k), at(t, 1.1f, 1.3f), at(t, 0f, 0.3f) * (1 - open))
        }
        if (open > 0f) {
            c.save(); c.translate(w * (1 - open), 0f); val m = panel(c, w, h, shelf ?: title); val on = at(t, s0 + 1.35f, s0 + 1.7f)
            line(c, m, w, 92 * d, "Halo", true, 1f); toggle(c, w - m - 40 * d, 92 * d, on); line(c, m, w, 142 * d, "", false, 0f); line(c, m, w, 192 * d, "", false, 0f)
            val k = at(t, s0 + 0.3f, s0 + 1.1f); finger(c, lerp(w * 0.7f, w - m - 40 * d, k), lerp(h * 0.95f, 96 * d, k), at(t, s0 + 1.15f, s0 + 1.35f) * (1 - at(t, s0 + 1.5f, s0 + 1.8f)), at(t, s0, s0 + 0.3f) * (1 - at(t, s0 + 2f, s0 + 2.3f))); c.restore()
        }
    }

    /** Infos de l'app : le menu ⋮ puis « Autoriser les paramètres restreints ». */
    fun unlock(c: Canvas, w: Float, h: Float, t: Float) {
        val m = panel(c, w, h, tr("Infos sur l'application", "App info")); val x = w - m - 24 * d; val y = 46 * d; val menu = at(t, 1.35f, 1.6f) * (1 - at(t, 3.1f, 3.3f)); val ok = at(t, 3.2f, 3.6f)
        for (i in -1..1) ink.circle(c, x, y + i * 6 * d, 2.2f * d, Color.WHITE); if (t < 1.4f) pulse(c, x, y, 17 * d, t % 0.7f / 0.7f)
        logo(c, w / 2, 112 * d, 52 * d); ink.text(c, "Halo", w / 2, 156 * d, 17f, Color.WHITE, Fonts.semibold, 1)
        if (ok > 0f) { ink.round(c, w / 2 - 84 * d, 178 * d, w / 2 + 84 * d, 208 * d, 15 * d, Tint.GREEN.fade(ok)); ink.icon(c, R.drawable.ic_check, w / 2 - 60 * d, 193 * d, 18 * d, Color.BLACK.fade(ok)); ink.text(c, tr("C'est débloqué", "Unblocked"), w / 2 + 12 * d, 193 * d, 14f, Color.BLACK.fade(ok), Fonts.semibold, 1) }
        else for (i in 0..1) ink.round(c, m + 20 * d, (180 + i * 20) * d, w - m - (if (i == 0) 60 else 120) * d, (188 + i * 20) * d, 4 * d, 0xFF2C2C2E.toInt())
        if (menu > 0f) {
            val l = m + 34 * d; val top = 66 * d; c.save(); c.scale(0.8f + 0.2f * menu, 0.8f + 0.2f * menu, x, y)
            ink.round(c, l, top, w - m - 8 * d, top + 52 * d, 16 * d, 0xFF3A3A3F.toInt().fade(menu)); if (t > 2.5f) ink.round(c, l + 5 * d, top + 5 * d, w - m - 13 * d, top + 47 * d, 12 * d, 0x40FFFFFF)
            ink.text(c, tr("Autoriser les paramètres restreints", "Allow restricted settings"), l + 16 * d, top + 26 * d, 13.5f, Color.WHITE.fade(menu), Fonts.semibold, 0, w - m - 24 * d - l); c.restore()
        }
        val a = at(t, 0.2f, 0.95f); val b = at(t, 1.8f, 2.4f); finger(c, lerp(lerp(w * 0.6f, x, a), w * 0.58f, b), lerp(lerp(h * 0.95f, y + 4 * d, a), 94 * d, b), at(t, 1.1f, 1.3f) * (1 - at(t, 1.4f, 1.6f)) + at(t, 2.5f, 2.7f), at(t, 0f, 0.3f) * (1 - at(t, 2.9f, 3.1f)))
    }

    /** Choix de l'accueil par défaut. */
    fun home(c: Canvas, w: Float, h: Float, t: Float) {
        val m = panel(c, w, h, tr("Accueil par défaut", "Default home app")); val on = at(t, 1.4f, 1.7f)
        listOf(tr("Accueil actuel", "Current home") to false, "Halo" to true).forEachIndexed { i, (s, me) ->
            val y = (98 + i * 56) * d; line(c, m, w, y, s, me, if (me) on else 0f); val x = w - m - 34 * d; val v = if (me) on else 1 - on
            ink.stroke.shader = null; ink.stroke.strokeWidth = 2 * d; ink.stroke.color = if (v > 0.5f) Tint.GREEN else 0xFF636366.toInt(); c.drawCircle(x, y, 10 * d, ink.stroke); ink.circle(c, x, y, 6 * d * v, Tint.GREEN)
        }
        val k = at(t, 0.3f, 1.1f); finger(c, lerp(w * 0.8f, w - m - 34 * d, k), lerp(h * 0.98f, 158 * d, k), at(t, 1.2f, 1.4f) * (1 - at(t, 1.6f, 1.8f)), at(t, 0f, 0.3f) * (1 - at(t, 2.1f, 2.4f)))
    }

    /** L'island s'ouvre sur un appel. */
    fun call(c: Canvas, w: Float, h: Float, t: Float) {
        val k = at(t, 0.5f, 1.1f) * (1 - at(t, 4.4f, 4.9f)); val hw = lerp(62f, w / d / 2 - 28, k) * d; val hh = lerp(34f, 84f, k) * d; val top = 40 * d; val r = lerp(17f, 34f, k) * d
        ink.round(c, w / 2 - hw, top, w / 2 + hw, top + hh, r, Color.BLACK); if (k < 0.7f) return
        val a = (k - 0.7f) / 0.3f; val y = top + hh / 2; ink.circle(c, w / 2 - hw + 42 * d, y, 22 * d, 0xFF8E7CF0.toInt().fade(a)); ink.text(c, "M", w / 2 - hw + 42 * d, y, 18f, Color.WHITE.fade(a), Fonts.bold, 1)
        ink.text(c, tr("Appel entrant", "Incoming call"), w / 2 - hw + 76 * d, y - 11 * d, 12f, Tint.GREY.fade(a)); ink.text(c, tr("Maman", "Mom"), w / 2 - hw + 76 * d, y + 9 * d, 17f, Color.WHITE.fade(a), Fonts.semibold)
        for ((i, q) in listOf(Tint.RED to R.drawable.ic_call_end, Tint.GREEN to R.drawable.ic_call).withIndex()) { val x = w / 2 + hw - (if (i == 0) 88 else 38) * d; ink.circle(c, x, y, (20 + if (i == 1) 1.5f * abs(sin(t * 5)) else 0f) * d, q.first.fade(a)); ink.icon(c, q.second, x, y, 21 * d, Color.WHITE.fade(a)) }
    }

    /** Batterie : Halo reste ouvert. */
    fun alive(c: Canvas, w: Float, h: Float, t: Float) {
        val y = h * 0.5f; logo(c, w / 2, y, 74 * d); for (i in 0..2) { val k = ((t / 2.6f + i / 3f) % 1f); ink.stroke.shader = null; ink.stroke.strokeWidth = 2 * d; ink.stroke.color = Tint.GREEN.fade((1 - k) * 0.8f); c.drawCircle(w / 2, y, (46 + 60 * k) * d, ink.stroke) }
    }

    fun welcome(c: Canvas, w: Float, h: Float, t: Float, accent: Int) {
        StandbyArt.draw(c, ink, w, h, 4f + t, 0, accent, (t / 1.2f).coerceAtMost(1f)); val k = at(t, 0.5f, 1.1f); val hw = lerp(40f, 84f, k) * d; ink.round(c, w / 2 - hw, 24 * d, w / 2 + hw, 58 * d, 17 * d, Color.BLACK)
        ink.stroke.shader = null; ink.stroke.strokeWidth = 1 * d; ink.stroke.color = 0x33FFFFFF; Ink.squircle(clip, w / 2 - hw, 24 * d, w / 2 + hw, 58 * d, 17 * d); c.drawPath(clip, ink.stroke)
        if (k > 0.8f) { ink.ring(c, w / 2 - hw + 19 * d, 41 * d, 7 * d, 2.4f * d, 0.7f, Tint.GREEN); for (i in 0..3) { val q = (3 + 5 * abs(sin(t * 4 + i * 1.3f))) * d; ink.stroke.strokeWidth = 2.2f * d; ink.stroke.color = Color.WHITE; c.drawLine(w / 2 + hw - (28 - i * 5) * d, 41 * d - q, w / 2 + hw - (28 - i * 5) * d, 41 * d + q, ink.stroke) } }
        ink.text(c, "Halo", w / 2, h * 0.52f, 58f, Color.WHITE, Typeface.create("serif", Typeface.NORMAL), 1); Motif.signature(c, ink, w / 2, h - 28 * d, 14f, Color.WHITE)
    }

    /** Fin : une coche qui se dessine, ou une attente tant que [ready] est faux. */
    fun finish(c: Canvas, w: Float, h: Float, t: Float, ready: Boolean) {
        val y = h * 0.5f; val r = 44 * d
        if (!ready) { ink.stroke.shader = null; ink.stroke.strokeWidth = 5 * d; ink.stroke.color = Tint.TRACK; c.drawCircle(w / 2, y, r, ink.stroke); ink.stroke.color = Color.WHITE; c.drawArc(w / 2 - r, y - r, w / 2 + r, y + r, t * 300 % 360, 90f, false, ink.stroke); return }
        val k = at(t, 0f, 0.45f); ink.circle(c, w / 2, y, r * (0.6f + 0.4f * k), Tint.GREEN); ink.icon(c, R.drawable.ic_check, w / 2, y, 56 * d * k, Color.BLACK)
    }
}
