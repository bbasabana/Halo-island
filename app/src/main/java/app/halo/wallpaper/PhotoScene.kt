package app.halo.wallpaper

import app.halo.core.tr
import android.content.Context
import android.graphics.*
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Anime la photo pendant quelques secondes au réveil, puis se fige : aucun coût ensuite. */
class PhotoScene(private val ctx: Context) {
    companion object { val names get() = listOf(tr("Éveil", "Awakening"), tr("Vagues", "Waves"), tr("Dérive", "Drift"), tr("Aurore", "Aurora")); private const val NX = 20; private const val NY = 40 }

    private var bmp: Bitmap? = null; private var version = -1
    private var palette = intArrayOf(0xFF5B4BD6.toInt(), 0xFFB04BC8.toInt(), 0xFF2B7BD6.toInt())
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val dst = RectF(); private val src = Rect()
    private val verts = FloatArray((NX + 1) * (NY + 1) * 2)
    val hasPhoto get() = bmp != null

    fun load() {
        if (version == Photos.version) return
        version = Photos.version; bmp = Photos.full(ctx)
        bmp?.let { b -> runCatching { val s = Bitmap.createScaledBitmap(b, 3, 3, true); val hsv = FloatArray(3)
            palette = intArrayOf(s.getPixel(0, 0), s.getPixel(1, 1), s.getPixel(2, 2)).map { Color.colorToHSV(it, hsv); hsv[1] = (hsv[1] * 1.3f).coerceIn(0.25f, 0.8f); hsv[2] = hsv[2].coerceIn(0.45f, 0.95f); Color.HSVToColor(hsv) }.toIntArray() } }
    }

    fun duration(style: Int) = when (style) { 0 -> 1.5f; 1 -> 2.8f; else -> 9f }
    fun frameMs(style: Int) = if (style < 2) 0L else 33L

    private fun ease(x: Float): Float { val v = x.coerceIn(0f, 1f); return 1 - (1 - v) * (1 - v) * (1 - v) }

    /** [t] secondes depuis le réveil ; [shift] parallaxe de -1 à 1. */
    fun draw(c: Canvas, w: Float, h: Float, t: Float, shift: Float, style: Int) {
        val b = bmp
        if (style == 3 || b == null) { aurora(c, w, h, t); return }
        c.drawColor(Color.BLACK)
        val zoom = when (style) { 0 -> 1.2f - 0.14f * ease(t / 1.5f); 2 -> 1.06f + 0.1f * ease(t / 9f); else -> 1.06f }
        val k = maxOf(w / b.width, h / b.height) * zoom; val dw = b.width * k; val dh = b.height * k
        val drift = if (style == 2) (ease(t / 9f) - 0.5f) * 0.03f * w else 0f
        val x = (w - dw) / 2 + (shift * (dw - w) / 2).coerceIn(-(dw - w) / 2, (dw - w) / 2) + drift.coerceIn(-(dw - w) / 2, (dw - w) / 2) * 0.5f; val y = (h - dh) / 2
        if (style == 1 && t < 2.8f) {
            // Onde qui part du lecteur d'empreinte et traverse la photo.
            val amp = w * 0.06f * exp(-1.5f * t) * (1f - (t / 2.8f)); val ox = w / 2; val oy = h * 0.8f; var i = 0
            for (r in 0..NY) for (q in 0..NX) {
                val px = x + dw * q / NX; val py = y + dh * r / NY; val dx = px - ox; val dy = py - oy; val dist = hypot(dx, dy).coerceAtLeast(1f); val rel = dist / h
                val s = if (rel < t * 1.1f) sin(rel * 26f - t * 13f) * amp / (1f + rel) else 0f
                verts[i++] = px + dx / dist * s; verts[i++] = py + dy / dist * s
            }
            paint.shader = null; paint.alpha = 255; c.drawBitmapMesh(b, NX, NY, verts, 0, null, 0, paint)
        } else { src.set(0, 0, b.width, b.height); dst.set(x, y, x + dw, y + dh); paint.shader = null; paint.alpha = 255; c.drawBitmap(b, src, dst, paint) }
        if (style == 0 && t < 1f) c.drawColor(Color.argb((150 * (1 - ease(t))).toInt(), 0, 0, 0))
    }

    private fun aurora(c: Canvas, w: Float, h: Float, t: Float) {
        c.drawColor(0xFF0A0A16.toInt()); val e = ease(t / 9f) * 9f
        for (i in 0 until 3) {
            val px = w * (0.5f + 0.42f * sin(e * 0.35f + i * 2.1f)); val py = h * (0.28f + 0.22f * i + 0.08f * sin(e * 0.5f + i)); val r = w * (0.85f + 0.12f * sin(e * 0.4f + i * 1.3f))
            paint.alpha = 255; paint.shader = RadialGradient(px, py, r, intArrayOf(palette[i] and 0x00FFFFFF or 0xB8000000.toInt(), palette[i] and 0x00FFFFFF), null, Shader.TileMode.CLAMP); c.drawCircle(px, py, r, paint)
        }
        paint.shader = null
    }
}
