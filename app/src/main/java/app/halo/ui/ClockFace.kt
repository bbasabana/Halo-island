package app.halo.ui

import app.halo.core.Lang
import app.halo.core.tr
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Styles d'horloge communs à l'écran verrouillé et aux widgets. */
object ClockFace {
    val names get() = listOf(tr("Classique", "Classic"), tr("Fin", "Thin"), tr("Empilé", "Stacked"), tr("Aiguilles", "Analog"), tr("Contour", "Outline"), "Duo")
    val colors = listOf(Color.WHITE, 0xFFFFD9A0.toInt(), 0xFFFFB3C7.toInt(), 0xFFB9C8FF.toInt(), 0xFFA8F0D0.toInt(), 0xFFFFE97A.toInt())
    /** Les formats de date sont refaits seulement quand la langue change. */
    private class Formats(val locale: Locale) { val day = SimpleDateFormat(tr("EEEE d MMMM", "EEEE, MMMM d"), locale); val name = SimpleDateFormat("EEEE", locale); val short = SimpleDateFormat(tr("d MMM", "MMM d"), locale) }
    private var made: Formats? = null
    private val formats: Formats @Synchronized get() = Lang.locale.let { l -> made?.takeIf { it.locale == l } ?: Formats(l).also { made = it } }

    fun date(now: Long, zone: java.util.TimeZone? = null): String = formats.day.let { day -> synchronized(day) { day.timeZone = zone ?: java.util.TimeZone.getDefault(); day.format(now) } }.replaceFirstChar { it.titlecase() }

    fun weekday(now: Long): String = formats.name.format(now).replaceFirstChar { it.titlecase() }
    fun short(now: Long): String = formats.short.format(now)

    /** Dessine l'heure centrée sur [cx] à partir de [top], pour une largeur [w]. Renvoie le bas du bloc. */
    fun draw(c: Canvas, ink: Ink, cx: Float, top: Float, w: Float, style: Int, color: Int, now: Long, h24: Boolean = true, zone: java.util.TimeZone? = null, place: String = ""): Float {
        val cal = Calendar.getInstance(zone ?: java.util.TimeZone.getDefault()).apply { timeInMillis = now }; val d = ink.d
        val hour = if (h24) cal[Calendar.HOUR_OF_DAY] else (cal[Calendar.HOUR] + 11) % 12 + 1
        val hh = if (h24) "%02d".format(hour) else "$hour"; val mm = "%02d".format(cal[Calendar.MINUTE])
        val unit = w / d; var y = top
        ink.text(c, if (place.isEmpty()) date(now) else "$place · ${date(now, zone)}", cx, y + unit * 0.035f * d, unit * 0.058f, color, Fonts.semibold, 1, w); y += unit * 0.085f * d
        when (style) {
            2 -> { val s = unit * 0.46f; ink.text(c, hh, cx, y + s * 0.42f * d, s, color, Fonts.bold, 1); ink.text(c, mm, cx, y + s * 1.22f * d, s, color.fade(0.72f), Fonts.bold, 1); return y + s * 1.68f * d }
            3 -> { val r = w * 0.27f; analog(c, ink, cx, y + r, r, color, cal, false); return y + 2 * r + 6 * d }
            else -> {
                val s = unit * (if (style == 1) 0.31f else 0.305f); val cy = y + s * 0.5f * d
                val face = when (style) { 1 -> Fonts.thin; 0, 5 -> Fonts.semibold; else -> Fonts.bold }
                if (style == 5) {
                    val a = ink.measure(hh, s, face); val b = ink.measure(mm, s, face); val l = cx - (a + b + 6 * d) / 2
                    ink.text(c, hh, l, cy, s, color, face); ink.text(c, mm, l + a + 6 * d, cy, s, color.fade(0.5f), face)
                } else {
                    if (style == 4) outline(c, ink, "$hh:$mm", cx, cy, s, color, face) else ink.text(c, "$hh:$mm", cx, cy, s, color, face, 1)
                }
                return y + s * 1.05f * d
            }
        }
    }

    private var outlineKey = ""; private val outlinePath = Path()

    /** Contour net : les tracés qui se chevauchent dans la police sont d'abord fusionnés. */
    private fun outline(c: Canvas, ink: Ink, s: String, cx: Float, cy: Float, size: Float, color: Int, face: android.graphics.Typeface) {
        val key = "$s|$size"
        if (key != outlineKey) { outlineKey = key; val p = ink.font(size, face, color); outlinePath.rewind(); p.getTextPath(s, 0, s.length, -p.measureText(s) / 2, -(p.ascent() + p.descent()) / 2, outlinePath); outlinePath.op(Path(), Path.Op.UNION) }
        ink.stroke.shader = null; ink.stroke.color = color; ink.stroke.strokeWidth = 2.2f * ink.d
        c.save(); c.translate(cx, cy); c.drawPath(outlinePath, ink.stroke); c.restore()
    }

    fun analog(c: Canvas, ink: Ink, cx: Float, cy: Float, r: Float, color: Int, cal: Calendar, seconds: Boolean) {
        val s = ink.stroke; s.shader = null
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0); val major = i % 5 == 0
            s.color = color.fade(if (major) 0.95f else 0.35f); s.strokeWidth = r * if (major) 0.03f else 0.014f
            val o = r * 0.96f; val n = r * if (major) 0.86f else 0.91f
            c.drawLine(cx + sin(a).toFloat() * n, cy - cos(a).toFloat() * n, cx + sin(a).toFloat() * o, cy - cos(a).toFloat() * o, s)
        }
        val sec = cal[Calendar.SECOND]; val min = cal[Calendar.MINUTE] + sec / 60f; val h = cal[Calendar.HOUR] + min / 60f
        hand(c, ink, cx, cy, h * 30f, r * 0.5f, r * 0.075f, color); hand(c, ink, cx, cy, min * 6f, r * 0.78f, r * 0.055f, color)
        if (seconds) hand(c, ink, cx, cy, sec * 6f, r * 0.84f, r * 0.02f, Tint.ORANGE)
        ink.circle(c, cx, cy, r * 0.05f, if (seconds) Tint.ORANGE else color)
    }

    private fun hand(c: Canvas, ink: Ink, cx: Float, cy: Float, deg: Float, len: Float, w: Float, color: Int) {
        val a = Math.toRadians(deg.toDouble()); ink.stroke.color = color; ink.stroke.strokeWidth = w
        c.drawLine(cx, cy, cx + sin(a).toFloat() * len, cy - cos(a).toFloat() * len, ink.stroke)
    }
}
