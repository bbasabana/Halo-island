package app.halo.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.SparseArray
import app.halo.R
import app.halo.core.Kind

object Tint {
    const val GREEN = 0xFF30D158.toInt(); const val RED = 0xFFFF453A.toInt(); const val ORANGE = 0xFFFF9F0A.toInt()
    const val BLUE = 0xFF409CFF.toInt(); const val INDIGO = 0xFF7D7AFF.toInt(); const val YELLOW = 0xFFFFD60A.toInt()
    const val TEAL = 0xFF40C8E0.toInt(); const val WHITE = Color.WHITE; const val GREY = 0xFF98989F.toInt()
    const val FILL = 0xFF2C2C2E.toInt(); const val TRACK = 0xFF3A3A3C.toInt()

    fun of(k: Kind) = when (k) {
        Kind.CALL_INCOMING, Kind.CALL_ACTIVE, Kind.CHARGING, Kind.UNLOCK, Kind.HOTSPOT -> GREEN
        Kind.TIMER, Kind.STOPWATCH, Kind.ALARM -> ORANGE
        Kind.RECORDING, Kind.BATTERY_LOW -> RED
        Kind.NAVIGATION, Kind.TRANSFER, Kind.BLUETOOTH, Kind.CODE -> BLUE
        Kind.FOCUS -> INDIGO; Kind.TORCH -> YELLOW
        else -> WHITE
    }
}

fun Int.fade(a: Float) = Color.argb((Color.alpha(this) * a.coerceIn(0f, 1f)).toInt(), Color.red(this), Color.green(this), Color.blue(this))
fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

object Fonts {
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create(regular, 500, false)
    val semibold: Typeface = Typeface.create(regular, 600, false)
    val bold: Typeface = Typeface.create(regular, 700, false)
    val thin: Typeface = Typeface.create(regular, 200, false)
}

fun kindIcon(k: Kind) = when (k) {
    Kind.CALL_INCOMING, Kind.CALL_ACTIVE -> R.drawable.ic_call
    Kind.ALARM -> R.drawable.ic_alarm; Kind.NAVIGATION -> R.drawable.ic_navigation
    Kind.RECORDING -> R.drawable.ic_fiber_manual_record; Kind.TIMER, Kind.STOPWATCH -> R.drawable.ic_timer
    Kind.TRANSFER -> R.drawable.ic_download; Kind.MEDIA -> R.drawable.ic_music_note
    Kind.TORCH -> R.drawable.ic_flashlight_on; Kind.HOTSPOT -> R.drawable.ic_wifi_tethering
    Kind.UNLOCK -> R.drawable.ic_lock_open; Kind.LOCK -> R.drawable.ic_lock
    Kind.CODE -> R.drawable.ic_key; Kind.BATTERY_LOW -> R.drawable.ic_battery_alert; Kind.CHARGING -> R.drawable.ic_bolt
    Kind.BLUETOOTH -> R.drawable.ic_bluetooth; Kind.MESSAGE -> R.drawable.ic_chat_bubble
    Kind.RINGER, Kind.VOLUME -> R.drawable.ic_volume_up; Kind.FOCUS -> R.drawable.ic_bedtime
    Kind.NOTIFICATION -> R.drawable.ic_notifications; Kind.NETWORK -> R.drawable.ic_wifi
}

/** Boîte à outils de dessin partagée par l'island, l'accueil, les widgets et l'écran verrouillé. */
class Ink(private val ctx: Context) {
    val d = ctx.resources.displayMetrics.density
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    val type = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val icons = SparseArray<Drawable>()
    private val rect = RectF()
    private val path = Path()
    private val matrix = Matrix()
    private val shaders = java.util.WeakHashMap<Bitmap, BitmapShader>()

    fun font(size: Float, face: Typeface, color: Int): TextPaint = type.apply {
        textSize = size * d; typeface = face; this.color = color; fontFeatureSettings = "tnum"; textAlign = Paint.Align.LEFT; letterSpacing = 0f
    }

    /** Texte sur une ligne, centré verticalement sur [cy]. [align] : 0 gauche, 1 centre, 2 droite. Renvoie la largeur. */
    fun text(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, face: Typeface = Fonts.regular, align: Int = 0, maxW: Float = Float.MAX_VALUE): Float {
        if (s.isEmpty() || maxW <= 0) return 0f
        val p = font(size, face, color)
        var w = p.measureText(s)
        val shown: CharSequence = if (w > maxW) TextUtils.ellipsize(s, p, maxW, TextUtils.TruncateAt.END).also { w = p.measureText(it, 0, it.length) } else s
        val left = when (align) { 1 -> x - w / 2; 2 -> x - w; else -> x }
        c.drawText(shown, 0, shown.length, left, cy - (p.ascent() + p.descent()) / 2, p)
        return w
    }

    fun measure(s: String, size: Float, face: Typeface = Fonts.regular) = font(size, face, Tint.WHITE).measureText(s)

    fun layout(s: CharSequence, size: Float, width: Int, lines: Int, color: Int, face: Typeface = Fonts.regular): StaticLayout =
        StaticLayout.Builder.obtain(s, 0, s.length, TextPaint(font(size, face, color)), width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.08f).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()

    fun icon(c: Canvas, res: Int, cx: Float, cy: Float, size: Float, color: Int) {
        if (res == 0) return
        val i = icons[res] ?: ctx.getDrawable(res)!!.mutate().also { icons.put(res, it) }
        val h = (size / 2).toInt()
        i.setTint(color or 0xFF000000.toInt()); i.alpha = Color.alpha(color)
        i.setBounds((cx - h).toInt(), (cy - h).toInt(), (cx + h).toInt(), (cy + h).toInt())
        i.draw(c)
    }

    fun circle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) { paint.shader = null; paint.color = color; c.drawCircle(cx, cy, r, paint) }

    fun round(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        paint.shader = null; paint.color = color
        squircle(path, l, t, r, b, rad); c.drawPath(path, paint)
    }

    /** Image recadrée au centre dans un carré arrondi, sans copie de pixels. */
    fun image(c: Canvas, bmp: Bitmap, l: Float, t: Float, r: Float, b: Float, rad: Float, alpha: Int = 255) {
        if (bmp.isRecycled) return
        val s = shaders.getOrPut(bmp) { BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        val k = maxOf((r - l) / bmp.width, (b - t) / bmp.height)
        matrix.setScale(k, k); matrix.postTranslate((l + r) / 2 - bmp.width * k / 2, (t + b) / 2 - bmp.height * k / 2)
        s.setLocalMatrix(matrix)
        paint.color = Color.BLACK; paint.alpha = alpha; paint.shader = s
        squircle(path, l, t, r, b, rad); c.drawPath(path, paint)
        paint.shader = null; paint.alpha = 255
    }

    fun ring(c: Canvas, cx: Float, cy: Float, r: Float, w: Float, p: Float, color: Int, track: Int = Tint.TRACK) {
        stroke.shader = null; stroke.strokeWidth = w
        stroke.color = track; c.drawCircle(cx, cy, r, stroke)
        if (p <= 0f) return
        stroke.color = color; rect.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rect, -90f, 360f * p.coerceIn(0f, 1f), false, stroke)
    }

    fun bar(c: Canvas, l: Float, r: Float, cy: Float, h: Float, p: Float, color: Int, track: Int = Tint.TRACK) {
        paint.shader = null; paint.color = track; c.drawRoundRect(l, cy - h / 2, r, cy + h / 2, h / 2, h / 2, paint)
        val e = l + (r - l) * p.coerceIn(0f, 1f)
        if (e > l) { paint.color = color; c.drawRoundRect(l, cy - h / 2, maxOf(e, l + h), cy + h / 2, h / 2, h / 2, paint) }
    }

    /** Cadenas dessiné : [open] de 0 (fermé) à 1 (ouvert). */
    fun lock(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, open: Float) {
        val bw = s * 0.62f; val bh = s * 0.46f; val top = cy - s * 0.02f
        stroke.shader = null; stroke.color = color; stroke.strokeWidth = s * 0.11f
        c.save()
        c.translate(0f, -open * s * 0.05f); c.rotate(open * 22f, cx + s * 0.19f, top)
        val r = s * 0.19f
        rect.set(cx - r, top - r * 1.9f, cx + r, top + r * 0.1f)
        path.rewind(); path.moveTo(cx - r, top + if (open > 0.05f) -r * 0.3f else 0f); path.lineTo(cx - r, rect.centerY()); path.arcTo(rect, 180f, 180f); path.lineTo(cx + r, top + s * 0.04f)
        c.drawPath(path, stroke); c.restore()
        round(c, cx - bw / 2, top, cx + bw / 2, top + bh, s * 0.12f, color)
    }

    companion object {
        /** Coins à courbure continue (façon iOS) ; redevient un cercle parfait pour une pilule. */
        fun squircle(p: Path, l: Float, t: Float, r: Float, b: Float, radius: Float) {
            p.rewind()
            val half = minOf(r - l, b - t) / 2
            if (half <= 0) return
            val rad = radius.coerceIn(0f, half)
            val e = minOf(rad * 1.28f, half)
            val k = (2.343f * rad - e) / 3
            p.moveTo(l + e, t); p.lineTo(r - e, t); p.cubicTo(r - k, t, r, t + k, r, t + e)
            p.lineTo(r, b - e); p.cubicTo(r, b - k, r - k, b, r - e, b)
            p.lineTo(l + e, b); p.cubicTo(l + k, b, l, b - k, l, b - e)
            p.lineTo(l, t + e); p.cubicTo(l, t + k, l + k, t, l + e, t); p.close()
        }
    }
}

object Pics {
    /** Dessine un Drawable dans une petite image ; null plutôt qu'un plantage si l'image est invalide. */
    fun of(dr: Drawable?, size: Int): Bitmap? = runCatching {
        if (dr == null || size <= 0) return null
        val iw = dr.intrinsicWidth.takeIf { it > 0 } ?: size; val ih = dr.intrinsicHeight.takeIf { it > 0 } ?: size
        val k = size.toFloat() / maxOf(iw, ih)
        val b = Bitmap.createBitmap((iw * k).toInt().coerceAtLeast(1), (ih * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        dr.setBounds(0, 0, b.width, b.height); dr.draw(Canvas(b)); b
    }.getOrNull()

    fun shrink(b: Bitmap?, size: Int): Bitmap? = runCatching {
        if (b == null || b.isRecycled) return null
        val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val k = size.toFloat() / minOf(soft.width, soft.height)
        if (k >= 1f) soft else Bitmap.createScaledBitmap(soft, (soft.width * k).toInt().coerceAtLeast(1), (soft.height * k).toInt().coerceAtLeast(1), true)
    }.getOrNull()

    /** Couleur vive dominante, éclaircie pour rester lisible sur noir. */
    fun accent(b: Bitmap?): Int {
        val s = runCatching { Bitmap.createScaledBitmap(b!!, 12, 12, true) }.getOrNull() ?: return Tint.WHITE
        val hsv = FloatArray(3); val best = floatArrayOf(0f, 0f, 1f); var score = 0f
        for (y in 0 until 12) for (x in 0 until 12) {
            Color.colorToHSV(s.getPixel(x, y), hsv)
            val sc = hsv[1] * hsv[2]
            if (sc > score) { score = sc; hsv.copyInto(best) }
        }
        if (score < 0.18f) return Tint.WHITE
        best[1] = best[1].coerceAtMost(0.65f); best[2] = best[2].coerceAtLeast(0.9f)
        return Color.HSVToColor(best)
    }
}
