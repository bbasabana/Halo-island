package app.halo.ui

import app.halo.core.Lang
import app.halo.core.tr
import android.graphics.*
import app.halo.Prefs
import app.halo.R
import app.halo.core.Palette
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

/**
 * Thèmes de la batterie et du réseau dans l'island. Android garde les icônes de sa barre d'état ;
 * celles-ci sont dessinées par Halo, juste à côté.
 */
object Motif {
    val names get() = listOf(tr("Classique", "Classic"), tr("Informatique", "Tech"), "Sport", "Culture", tr("Mon pays", "My country"))
    private val path = Path(); private val clip = Path()
    private const val CODE = 0xFF5CFFA0.toInt(); private const val FIELD = 0xFFFFB02E.toInt(); private const val CLAY = 0xFFFF7A45.toInt(); private const val SAND = 0xFFFFD08A.toInt()

    /** Pays du téléphone, d'après son fuseau horaire : aucune localisation. */
    fun here(): String = runCatching { android.icu.util.TimeZone.getRegion(TimeZone.getDefault().id) }.getOrNull()?.takeIf { it.length == 2 && it[0].isLetter() } ?: Locale.getDefault().country.ifEmpty { "CD" }
    fun country() = Prefs.country.ifEmpty { here() }
    fun flag(iso: String) = iso.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    fun land(iso: String): String = Locale.Builder().setRegion(iso).build().getDisplayCountry(Lang.locale)

    private var flagKey = ""; private var flagArt: Bitmap? = null; private var tones = intArrayOf(Tint.WHITE, Tint.WHITE, Tint.WHITE)

    /** Drapeau rendu une seule fois, et ses trois couleurs dominantes. */
    private fun load(iso: String) {
        if (flagKey == iso) return; flagKey = iso
        val b = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f; textAlign = Paint.Align.CENTER }
        Canvas(b).drawText(flag(iso), 60f, 45f - (p.ascent() + p.descent()) / 2, p); flagArt = b
        val px = IntArray(120 * 90); b.getPixels(px, 0, 120, 0, 0, 120, 90); tones = Palette.tones(px)
    }

    fun accent(theme: Int) = when (theme) { 1 -> CODE; 2 -> FIELD; 3 -> CLAY; 4 -> { load(country()); tones[0] } else -> Tint.GREEN }

    /** Batterie centrée sur [x],[cy] ; [r] est la demi-hauteur du dessin. */
    fun battery(c: Canvas, ink: Ink, x: Float, cy: Float, r: Float, pct: Int, plugged: Boolean, theme: Int) {
        val low = pct <= 20 && !plugged; val k = pct / 100f
        when (theme) {
            1 -> { // Crochets de code et blocs qui s'allument.
                val col = if (low) Tint.RED else CODE; val s = ink.stroke; s.shader = null; s.color = col; s.strokeWidth = r * 0.2f
                for (q in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(x + q * r * 1.05f, cy - r * 0.8f); path.lineTo(x + q * r * 1.4f, cy - r * 0.8f); path.lineTo(x + q * r * 1.4f, cy + r * 0.8f); path.lineTo(x + q * r * 1.05f, cy + r * 0.8f); c.drawPath(path, s) }
                for (i in 0 until 4) { val bx = x + (i - 1.5f) * r * 0.5f; ink.paint.shader = null; ink.paint.color = if (k > i / 4f + 0.04f) col else col.fade(0.2f); c.drawRect(bx - r * 0.17f, cy - r * 0.48f, bx + r * 0.17f, cy + r * 0.48f, ink.paint) }
            }
            2 -> { // Un ballon qui se remplit.
                val s = r * 2.5f; ink.icon(c, R.drawable.ic_sports_soccer, x, cy, s, 0x4DFFFFFF); c.save(); c.clipRect(x - s, cy + s * 0.42f - s * 0.84f * k, x + s, cy + s); ink.icon(c, R.drawable.ic_sports_soccer, x, cy, s, if (low) Tint.RED else FIELD); c.restore()
            }
            3 -> { // Un tambour : la peau en haut, la caisse se remplit.
                clip.rewind(); clip.moveTo(x - r * 0.92f, cy - r * 0.72f); clip.quadTo(x - r * 0.86f, cy + r * 0.1f, x - r * 0.3f, cy + r * 0.28f); clip.lineTo(x - r * 0.56f, cy + r * 1.05f); clip.lineTo(x + r * 0.56f, cy + r * 1.05f); clip.lineTo(x + r * 0.3f, cy + r * 0.28f); clip.quadTo(x + r * 0.86f, cy + r * 0.1f, x + r * 0.92f, cy - r * 0.72f); clip.close()
                c.save(); c.clipPath(clip); ink.paint.shader = null; ink.paint.color = CLAY.fade(0.28f); c.drawRect(x - r, cy - r, x + r, cy + r * 1.1f, ink.paint); ink.paint.color = if (low) Tint.RED else CLAY; c.drawRect(x - r, cy + r * 1.05f - r * 1.77f * k, x + r, cy + r * 1.1f, ink.paint)
                val s = ink.stroke; s.shader = null; s.color = Color.BLACK.fade(0.55f); s.strokeWidth = r * 0.12f; for (i in -2..2) { c.drawLine(x + i * r * 0.42f - r * 0.2f, cy - r * 0.6f, x + i * r * 0.42f + r * 0.2f, cy - r * 0.05f, s); c.drawLine(x + i * r * 0.42f + r * 0.2f, cy - r * 0.6f, x + i * r * 0.42f - r * 0.2f, cy - r * 0.05f, s) }; c.restore()
                ink.paint.color = SAND; c.drawOval(x - r, cy - r * 1.02f, x + r, cy - r * 0.5f, ink.paint)
            }
            4 -> { // Le drapeau, cerclé par le niveau.
                load(country()); flagArt?.let { b -> clip.rewind(); clip.addCircle(x, cy, r * 0.86f, Path.Direction.CW); c.save(); c.clipPath(clip); ink.paint.shader = null; ink.paint.color = Color.BLACK; val h = r * 2.5f; val w = h * b.width / b.height; c.drawBitmap(b, null, RectF(x - w / 2, cy - h / 2, x + w / 2, cy + h / 2), ink.paint); c.restore() }
                ink.ring(c, x, cy, r * 1.16f, r * 0.2f, k, if (low) Tint.RED else Tint.GREEN)
            }
            else -> { val col = if (low) Tint.RED else Tint.GREEN; ink.ring(c, x, cy, r * 0.8f, r * 0.34f, k, col); if (plugged) ink.icon(c, R.drawable.ic_bolt, x, cy, r * 1.2f, col); return }
        }
        if (plugged) { val q = r * 0.52f; val bx = x + r * (if (theme == 1) 1.4f else 1.02f); ink.circle(c, bx, cy + r * 0.72f, q * 1.25f, Color.BLACK); ink.icon(c, R.drawable.ic_bolt, bx, cy + r * 0.72f, q * 2.2f, Tint.GREEN) }
    }

    /** Réseau : [level] de 0 (rien) à 4. */
    fun network(c: Canvas, ink: Ink, x: Float, cy: Float, r: Float, level: Int, theme: Int) {
        ink.paint.shader = null
        if (level <= 0 && theme > 0) { ink.icon(c, R.drawable.ic_wifi_off, x, cy, r * 2.1f, Tint.GREY); return }
        when (theme) {
            1 -> for (i in 0 until 4) for (j in 0..i) { val q = r * 0.36f; val px = x + (i - 1.5f) * r * 0.5f; val py = cy + r * 0.78f - j * r * 0.5f; ink.paint.color = if (i < level) CODE else CODE.fade(0.18f); c.drawRect(px - q / 2, py - q / 2, px + q / 2, py + q / 2, ink.paint) }
            2 -> for (i in 0 until 4) { val px = x + (i - 1.5f) * r * 0.52f; val h = r * (0.55f + i * 0.4f); ink.stroke.shader = null; ink.stroke.color = if (i < level) FIELD else FIELD.fade(0.2f); ink.stroke.strokeWidth = r * 0.3f; c.drawLine(px - h * 0.16f, cy + r * 0.8f, px + h * 0.16f, cy + r * 0.8f - h, ink.stroke) }
            3 -> for (i in 0 until 4) { val s = r * (0.28f + i * 0.27f); ink.stroke.shader = null; ink.stroke.color = if (i < level) (if (i % 2 == 0) CLAY else SAND) else CLAY.fade(0.2f); ink.stroke.strokeWidth = r * 0.17f; path.rewind(); path.moveTo(x, cy - s); path.lineTo(x + s, cy); path.lineTo(x, cy + s); path.lineTo(x - s, cy); path.close(); c.drawPath(path, ink.stroke) }
            4 -> { load(country()); for (i in 0 until 4) { val px = x + (i - 1.5f) * r * 0.52f; val h = r * (0.55f + i * 0.4f); ink.round(c, px - r * 0.18f, cy + r * 0.88f - h, px + r * 0.18f, cy + r * 0.88f, r * 0.14f, tones[i % 3].fade(if (i < level) 1f else 0.25f)) } }
            else -> { // Le thème classique n'indique pas le réseau : c'est l'anneau lumineux de l'island.
                val q = ink.stroke; q.color = Tint.WHITE; q.strokeWidth = r * 0.34f; q.shader = SweepGradient(x, cy, intArrayOf(0xFF40C8E0.toInt(), 0xFF7D7AFF.toInt(), 0xFFFF6FAE.toInt(), 0xFFFFB35C.toInt(), 0xFF40C8E0.toInt()), null); c.drawCircle(x, cy, r * 0.8f, q); q.shader = null
            }
        }
    }

    /** Cœur moitié noir, moitié blanc, cerclé de blanc pour rester visible sur fond noir. */
    fun heart(c: Canvas, ink: Ink, x: Float, cy: Float, s: Float, color: Int = Tint.WHITE) {
        val h = s / 2; path.rewind(); path.moveTo(x, cy + h * 0.92f); path.cubicTo(x - h * 1.5f, cy - h * 0.1f, x - h * 0.86f, cy - h * 1.22f, x, cy - h * 0.42f); path.cubicTo(x + h * 0.86f, cy - h * 1.22f, x + h * 1.5f, cy - h * 0.1f, x, cy + h * 0.92f); path.close()
        ink.paint.shader = null; ink.paint.color = Color.BLACK.fade(Color.alpha(color) / 255f); c.drawPath(path, ink.paint); c.save(); c.clipRect(x, cy - s, x + s, cy + s); ink.paint.color = color; c.drawPath(path, ink.paint); c.restore()
        ink.stroke.shader = null; ink.stroke.color = color; ink.stroke.strokeWidth = s * 0.075f; c.drawPath(path, ink.stroke)
    }

    private val serif = Typeface.create("serif", Typeface.NORMAL)
    const val AUTHOR = "BBasabana"

    /** Signature centrée : « by ♥ BBasabana ». */
    fun signature(c: Canvas, ink: Ink, cx: Float, cy: Float, size: Float, color: Int) {
        val a = ink.measure("by", size, serif); val b = ink.measure(AUTHOR, size * 1.12f, serif); val h = size * ink.d * 0.95f; val gap = size * ink.d * 0.5f; var x = cx - (a + b + h + 2 * gap) / 2
        ink.text(c, "by", x, cy, size, color.fade(0.7f), serif); x += a + gap; heart(c, ink, x + h / 2, cy + h * 0.06f, h, color); x += h + gap; ink.text(c, AUTHOR, x, cy, size * 1.12f, color, serif)
    }
}
