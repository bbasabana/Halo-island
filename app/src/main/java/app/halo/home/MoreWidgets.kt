package app.halo.home

import android.bluetooth.BluetoothManager
import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.format.DateFormat
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.island.Torch
import app.halo.service.Web
import app.halo.ui.*
import app.halo.wallpaper.Photos
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Widgets en verre : météo, actualité, sport, boutons rapides, notes, boussole… */
class MoreWidgets(private val ctx: Context, private val ink: Ink, private val glass: Glass) {
    private val d = ink.d; private val path = Path(); private val p2 = Path(); private val m = Matrix()
    /** Une icône ou une photo vient d'arriver. */
    var ready: () -> Unit = {}
    var heading = 0f

    private val serif = Typeface.create("serif", Typeface.NORMAL); private val serifBold = Typeface.create("serif", Typeface.BOLD)
    private val black = Typeface.create("sans-serif-black", Typeface.NORMAL); private val narrow = Typeface.create("sans-serif-condensed", Typeface.BOLD); private val script = Typeface.create("cursive", Typeface.BOLD)

    /** Bande centrée : un widget d'une case de haut reste fin, façon pilule. */
    fun strip(b: RectF): RectF { val h = minOf(b.height(), 76 * d); return RectF(b.left, b.centerY() - h / 2, b.right, b.centerY() + h / 2) }
    fun isStrip(b: RectF) = b.height() < 118 * d && b.width() > b.height() * 1.35f || b.width() > b.height() * 3.2f

    /** Texte espacé, avec dégradé possible ; la taille baisse si la place manque. */
    private fun spaced(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, face: Typeface, ls: Float = 0f, align: Int = 1, maxW: Float = Float.MAX_VALUE, shader: Shader? = null, stretch: Float = 1f): Float {
        var p = ink.font(size, face, color); p.letterSpacing = ls; var w = p.measureText(s)
        if (w > maxW) { p = ink.font(size * maxW / w, face, color); p.letterSpacing = ls; w = p.measureText(s) }
        p.shader = shader; val left = when (align) { 1 -> x - w / 2 + ls * p.textSize / 2; 2 -> x - w; else -> x }
        c.save(); c.scale(1f, stretch, x, cy); c.drawText(s, left, cy - (p.ascent() + p.descent()) / 2, p); c.restore(); p.shader = null; p.letterSpacing = 0f; return w
    }
    private fun name(field: Int, style: Int) = Calendar.getInstance().getDisplayName(field, style, Locale.getDefault()).orEmpty().trimEnd('.')

    // --- Heure et date ---

    /** Rouleau : les minutes défilent autour de l'heure. */
    fun roller(c: Canvas, b: RectF, h: String, min: Int, place: String) {
        glass.card(c, b); val s = minOf(b.width(), b.height()) / d * 0.27f; val cy = b.centerY(); val step = s * 1.04f * d
        val mw = ink.measure("00", s, serifBold); val hw = ink.measure("$h:", s, serifBold); val x = b.centerX() - (hw + mw + 3 * d) / 2
        c.save(); Ink.squircle(path, b.left, b.top, b.right, b.bottom, glass.radius(b)); c.clipPath(path)
        for (i in -3..3) if (i != 0) ink.text(c, "%02d".format((min + i + 60) % 60), x + hw + 3 * d, cy + i * step, s, Tint.WHITE.fade(when (kotlin.math.abs(i)) { 1 -> 0.42f; 2 -> 0.2f; else -> 0.09f }), serifBold)
        c.restore()
        ink.text(c, "$h:", x, cy, s, Tint.WHITE, serifBold); ink.text(c, "%02d".format(min), x + hw + 3 * d, cy, s, Tint.WHITE, serifBold)
        if (place.isNotEmpty()) ink.text(c, place, b.left + 16 * d, b.bottom - 17 * d, 12.5f, glass.soft, Fonts.semibold, 0, b.width() * 0.5f)
    }

    /** Lignes techniques : jour, date, heure en couleur. */
    fun mono(c: Canvas, b: RectF, lines: List<String>) {
        glass.card(c, b); val side = minOf(b.width(), b.height()); val face = Typeface.create("monospace", Typeface.BOLD); val room = b.width() - side * 0.22f
        val size = minOf(side / d * 0.18f, lines.minOf { s -> room * 100 / ink.measure(s, 100f, face) }); val step = size * 1.2f * d; val y = b.centerY() - step * (lines.size - 1) / 2
        lines.forEachIndexed { i, s -> ink.text(c, s, b.left + side * 0.12f, y + i * step, size, if (i == 2) glass.accent else if (i == 3) glass.soft else Tint.WHITE, face) }
    }

    /** Heures au-dessus des minutes, très gras. */
    fun stacked(c: Canvas, b: RectF, h: String, min: String, place: String) {
        glass.card(c, b); val foot = if (place.isEmpty()) 0f else 18 * d; val s = minOf(b.width() / d * 0.52f, (b.height() - foot) / d * 0.44f); val step = s * 0.84f * d; val y = b.centerY() - foot / 2
        ink.text(c, h, b.centerX(), y - step / 2, s, glass.accent, black, 1); ink.text(c, min, b.centerX(), y + step / 2, s, Tint.WHITE, black, 1)
        if (place.isNotEmpty()) ink.text(c, place, b.centerX(), b.bottom - 16 * d, 12.5f, glass.soft, Fonts.semibold, 1, b.width() - 20 * d)
    }

    fun bigDate(c: Canvas, b: RectF, style: Int, h: String, min: String) {
        val cal = Calendar.getInstance(); val u = minOf(b.height() / 176f, b.width() / 346f); val cx = b.centerX(); val day = "%02d".format(cal[Calendar.DAY_OF_MONTH]); val month = name(Calendar.MONTH, Calendar.LONG)
        ink.type.setShadowLayer(6 * u, 0f, 1.5f * u, 0x40000000)
        when (style) {
            1 -> { // Heure géante
                spaced(c, ClockFace.date(System.currentTimeMillis()).uppercase(), cx, b.top + 15 * u, 13.5f * u / d, Tint.WHITE, Fonts.semibold, 0.12f, maxW = b.width())
                val y = b.top + 100 * u; val s = 118 * u / d
                spaced(c, "$h:$min", cx, y, s, Tint.WHITE, narrow, -0.02f, maxW = b.width(), stretch = 1.22f, shader = LinearGradient(0f, y - 48 * u, 0f, y + 50 * u, 0xFFFFFFFF.toInt(), 0x6BFFFFFF, Shader.TileMode.CLAMP))
            }
            2 -> { // Manuscrite
                spaced(c, name(Calendar.DAY_OF_WEEK, Calendar.LONG).replaceFirstChar { it.titlecase() }, cx, b.top + 52 * u, 62 * u / d, Tint.WHITE, script, maxW = b.width())
                spaced(c, "$day $month", cx, b.top + 108 * u, 34 * u / d, glass.accent, script, maxW = b.width()); spaced(c, "$h:$min", cx, b.top + 150 * u, 20 * u / d, Tint.WHITE.fade(0.9f), Fonts.medium, 0.1f)
            }
            else -> { // Grand jour, le mois par-dessus
                spaced(c, day, cx, b.top + 66 * u, 126 * u / d, Tint.WHITE, Fonts.bold, shader = LinearGradient(0f, b.top + 14 * u, 0f, b.top + 118 * u, 0xD9FFFFFF.toInt(), 0x24FFFFFF, Shader.TileMode.CLAMP))
                spaced(c, month.uppercase(), cx, b.top + 102 * u, 42 * u / d, Tint.WHITE, serif, 0.22f, maxW = b.width() * 0.96f)
                // Le jour, l'heure et le ciel, dans la même police que le mois ; l'heure prend le reflet de verre du grand jour.
                val y = b.top + 150 * u; val w = Web.weather(Web.city("").name); val word = name(Calendar.DAY_OF_WEEK, Calendar.LONG).uppercase(); val time = "$h:$min"; val temp = w?.let { "${it.temp}°" }.orEmpty()
                val s1 = 15.5f * u / d; val s2 = 27f * u / d; val s3 = 21f * u / d; val gap = 13 * u; val icon = 25 * u
                fun wide(t: String, s: Float, ls: Float) = ink.measure(t, s, serif) + t.length * s * d * ls
                val w1 = wide(word, s1, 0.16f); val w2 = wide(time, s2, 0.04f); val w3 = if (w == null) 0f else icon + 6 * u + wide(temp, s3, 0f)
                var x = cx - (w1 + w2 + w3 + gap * (if (w == null) 2 else 4)) / 2
                fun bar() { x += gap; ink.paint.shader = null; ink.paint.color = 0x73FFFFFF; c.drawRect(x - 0.5f * d, y - 8 * u, x + 0.5f * d, y + 8 * u, ink.paint); x += gap }
                spaced(c, word, x, y, s1, Tint.WHITE, serif, 0.16f, 0); x += w1; bar()
                spaced(c, time, x, y, s2, Tint.WHITE, serif, 0.04f, 0, shader = LinearGradient(0f, y - 11 * u, 0f, y + 11 * u, 0xFFFFFFFF.toInt(), 0xBFFFFFFF.toInt(), Shader.TileMode.CLAMP)); x += w2
                if (w != null) { bar(); sky(c, w.code, w.day, x + icon / 2, y, icon); spaced(c, temp, x + icon + 6 * u, y, s3, Tint.WHITE, serif, 0f, 0) }
            }
        }
        ink.type.clearShadowLayer()
    }

    fun week(c: Canvas, box: RectF) {
        val b = strip(box); glass.card(c, b, minOf(26 * d, b.height() / 2)); val u = b.height() / 76f; val cal = Calendar.getInstance(); val today = cal[Calendar.DAY_OF_YEAR]
        cal.add(Calendar.DAY_OF_YEAR, -((cal[Calendar.DAY_OF_WEEK] - cal.firstDayOfWeek + 7) % 7)); val cw = (b.width() - 20 * u) / 7
        for (i in 0..6) {
            val x = b.left + 10 * u + cw * (i + 0.5f); val now = cal[Calendar.DAY_OF_YEAR] == today; val fg = if (now) glass.onAccent() else Tint.WHITE
            if (now) ink.round(c, x - 19 * u, b.top + 9 * u, x + 19 * u, b.bottom - 9 * u, 17 * u, glass.accent)
            ink.text(c, cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()).orEmpty().take(3).trimEnd('.'), x, b.top + 25 * u, 11.5f * u / d, if (now) fg else glass.soft, Fonts.medium, 1); ink.text(c, "${cal[Calendar.DAY_OF_MONTH]}", x, b.top + 49 * u, 18f * u / d, fg, Fonts.bold, 1)
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
    }

    // --- Batterie, son, boutons ---

    fun batteryStrip(c: Canvas, box: RectF, pct: Int, charging: Boolean) {
        val b = strip(box); glass.card(c, b, b.height() / 2); val u = minOf(b.height() / 76f, b.width() / 160f); val col = if (pct <= 20 && !charging) Tint.RED else if (charging) Tint.GREEN else Tint.WHITE
        ink.text(c, "$pct %", b.left + 20 * u, b.centerY(), 21f * u / d, Tint.WHITE, Fonts.bold)
        val bw = 13 * u; val gap = 5 * u; val h = 36 * u; val x0 = b.right - 20 * u - 3 * bw - 2 * gap
        for (i in 0..2) {
            val x = x0 + i * (bw + gap); val t = b.centerY() - h / 2; val f = (pct / 100f * 3 - i).coerceIn(0f, 1f)
            ink.round(c, x, t, x + bw, t + h, bw / 2, 0x40FFFFFF); if (f > 0) ink.round(c, x, t + (h - bw) * (1 - f), x + bw, t + h, bw / 2, col)
        }
    }

    private fun caps() = runCatching { val cm = ctx.getSystemService(ConnectivityManager::class.java); cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()

    fun toggle(c: Canvas, b: RectF, kind: Int) {
        val on = when (kind) {
            1 -> caps()?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true; 2 -> caps()?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            3 -> runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled }.getOrNull() == true; else -> Torch.on
        }
        val res = listOf(R.drawable.ic_flashlight_on, R.drawable.ic_wifi, R.drawable.ic_swap_vert, R.drawable.ic_bluetooth)[kind.coerceIn(0, 3)]; val fg = if (on) glass.onAccent() else Tint.WHITE
        if (b.width() > b.height() * 1.35f) { // Pilule avec son nom
            val s = strip(b); val u = s.height() / 76f; if (on) { ink.round(c, s.left, s.top, s.right, s.bottom, s.height() / 2, glass.accent) } else glass.card(c, s, s.height() / 2)
            ink.icon(c, res, s.left + 36 * u, s.centerY(), 27 * u, fg); ink.text(c, TOGGLES[kind.coerceIn(0, 3)], s.left + 60 * u, s.centerY(), 15f * u / d, fg, Fonts.semibold, 0, s.width() - 74 * u); return
        }
        val r = minOf(b.width(), b.height(), 76 * d) / 2
        if (on) ink.circle(c, b.centerX(), b.centerY(), r, glass.accent) else glass.disc(c, b.centerX(), b.centerY(), r)
        ink.icon(c, res, b.centerX(), b.centerY(), r * 0.74f, fg)
    }

    /** Silencieux, vibreur, sonnerie : le bouton glisse d'une position à l'autre. */
    fun sound(c: Canvas, box: RectF) {
        val b = strip(box); glass.card(c, b, b.height() / 2); val mode = runCatching { ctx.getSystemService(AudioManager::class.java).ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        val r = minOf(b.height() * 0.32f, b.width() * 0.14f)
        for (i in 0..2) { val x = b.left + b.height() / 2 + i * (b.width() - b.height()) / 2; if (i != mode) ink.icon(c, SOUNDS[i], x, b.centerY(), r * 0.86f, Tint.WHITE.fade(0.6f)) else { glass.knob(c, x, b.centerY(), r, Tint.WHITE); ink.icon(c, SOUNDS[i], x, b.centerY(), r * 1.02f, Color.BLACK) } }
    }

    fun search(c: Canvas, box: RectF) {
        val b = strip(box).apply { inset(0f, 4 * d) }; val h = b.height(); val pad = h * 0.13f; val r = h / 2 - pad; glass.card(c, b, h / 2)
        glass.well(c, b.left + pad, b.top + pad, b.right - h, b.bottom - pad)
        ink.text(c, "G", b.left + h * 0.5f, b.centerY(), h / d * 0.4f, Tint.WHITE, Fonts.bold, 1); ink.text(c, "Rechercher", b.left + h * 0.9f, b.centerY(), h / d * 0.235f, glass.soft, Fonts.medium, 0, b.width() - h * 2.1f)
        ink.circle(c, b.right - h / 2, b.centerY(), r, glass.accent); ink.icon(c, R.drawable.ic_mic, b.right - h / 2, b.centerY(), r * 1.05f, glass.onAccent())
    }

    // --- Applications ---

    fun appKeys(opt: String): List<String> = opt.split(',').filter { Apps.entry(it) != null }.ifEmpty { Apps.list.filter { it.category == Category.SOCIAL || it.category == Category.COMMUNICATION }.sortedBy { it.category != Category.SOCIAL }.map { it.key } }.take(6)

    fun apps(c: Canvas, box: RectF, opt: String) {
        val b = strip(box); glass.card(c, b, b.height() / 2); val l = appKeys(opt); if (l.isEmpty()) { ink.text(c, "Choisir des apps", b.centerX(), b.centerY(), 14f, glass.soft, Fonts.medium, 1); return }
        val pad = b.height() * 0.13f; val cw = (b.width() - 2 * pad) / l.size; val r = minOf(b.height() / 2 - pad, cw / 2 - 3 * d)
        l.forEachIndexed { i, k ->
            val x = b.left + pad + cw * (i + 0.5f); val bmp = Apps.icon(ctx, k, (56 * d).toInt() / 2 * 2) { ready() }
            // Icône agrandie pour remplir le rond, sans coin vide.
            if (bmp == null) ink.circle(c, x, b.centerY(), r, 0x26FFFFFF) else { path.rewind(); path.addCircle(x, b.centerY(), r, Path.Direction.CW); picture(c, bmp, path, x, b.centerY(), r * 1.2f) }
        }
    }

    private fun picture(c: Canvas, bmp: Bitmap, p: Path, x: Float, y: Float, half: Float) {
        if (bmp.isRecycled) return
        val k = 2 * half / minOf(bmp.width, bmp.height); m.setScale(k, k); m.postTranslate(x - bmp.width * k / 2, y - bmp.height * k / 2)
        ink.paint.color = Color.BLACK; ink.paint.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }; c.drawPath(p, ink.paint); ink.paint.shader = null
    }

    // --- Photo, phrase, note ---

    /** 0 carré, 1 fleur, 2 rond, 3 festons. */
    fun photo(c: Canvas, b: RectF, style: Int) {
        val r = minOf(b.width(), b.height()) / 2; val x = b.centerX(); val y = b.centerY(); path.rewind(); val out = RectF(x - r, y - r, x + r, y + r)
        when (style) {
            1 -> { val q = r * 0.56f; for (i in 0..3) { p2.rewind(); p2.addCircle(x + (if (i % 2 == 0) -1 else 1) * (r - q), y + (if (i < 2) -1 else 1) * (r - q), q, Path.Direction.CW); path.op(p2, Path.Op.UNION) }; p2.rewind(); p2.addCircle(x, y, r * 0.6f, Path.Direction.CW); path.op(p2, Path.Op.UNION) }
            2 -> path.addCircle(x, y, r, Path.Direction.CW)
            3 -> for (i in 0..120) { val a = Math.toRadians(i * 3.0); val q = r * (0.94f + 0.06f * cos(a * 10).toFloat()); val px = x + sin(a).toFloat() * q; val py = y - cos(a).toFloat() * q; if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
            else -> { out.set(b); Ink.squircle(path, b.left, b.top, b.right, b.bottom, glass.radius(b)) }
        }
        path.close(); val p = Photos.thumb(ctx)
        if (p != null) { val k = maxOf(out.width() / p.width, out.height() / p.height) * minOf(p.width, p.height) / 2; picture(c, p, path, x, y, k); if (glass.on) glass.edge(c, path, out) }
        else { glass.shape(c, path, out); ink.icon(c, R.drawable.ic_photo, x, y - 9 * d, r * 0.42f, Tint.WHITE); ink.text(c, "Choisir une photo", x, y + r * 0.34f, 12f, glass.soft, Fonts.medium, 1, out.width() * 0.8f) }
    }

    fun quote(c: Canvas, b: RectF, style: Int) {
        glass.card(c, b); val q = QUOTES[if (style <= 0) Calendar.getInstance()[Calendar.DAY_OF_YEAR] % QUOTES.size else (style - 1).coerceIn(0, QUOTES.lastIndex)]; val room = b.width() * 0.82f
        // Chaque ligne occupe toute la largeur : les grandes restent grandes, les petites les relient.
        val sizes = q.map { (s, big) -> if (big) minOf(room * 100 / ink.measure(s, 100f, black), b.height() / d * 0.36f) else minOf(room * 80 / ink.measure(s, 100f, Fonts.semibold), b.height() / d * 0.1f) }
        val hs = sizes.mapIndexed { i, s -> s * d * (if (q[i].second) 0.86f else 1.45f) }; val k = minOf(1f, b.height() * 0.84f / hs.sum()); var y = b.centerY() - hs.sum() * k / 2; var n = 0
        q.forEachIndexed { i, (s, big) -> ink.text(c, s, b.centerX(), y + hs[i] * k / 2, sizes[i] * k, if (big) (if (n++ == 0) glass.accent else Tint.WHITE) else glass.soft, if (big) black else Fonts.semibold, 1); y += hs[i] * k }
    }

    fun note(c: Canvas, b: RectF, id: String) {
        glass.card(c, b); val u = minOf(1.15f * d, b.width() / 150f); val l = b.left + 16 * u; val r = b.right - 15 * u; val s = Prefs.note(id)
        ink.text(c, "Note", l, b.top + 25 * u, 17f * u / d, Tint.WHITE, Fonts.bold); ink.circle(c, r - 12 * u, b.top + 25 * u, 14 * u, glass.accent); ink.icon(c, R.drawable.ic_edit, r - 12 * u, b.top + 25 * u, 15 * u, glass.onAccent())
        if (s.isEmpty()) { ink.text(c, "Touche pour écrire", l, b.top + 58 * u, 13f * u / d, glass.soft, Fonts.medium, 0, r - l); return }
        var y = b.top + 47 * u
        for (line in s.lines().filter { it.isNotBlank() }) {
            val t = ink.layout(line.trim(), 13f * u / d, (r - l - 15 * u).toInt(), 2, Tint.WHITE, Fonts.medium); if (y + t.height > b.bottom - 9 * u) break
            ink.text(c, "›", l, y + 7.5f * u, 17f * u / d, glass.accent, Fonts.bold); c.save(); c.translate(l + 15 * u, y); t.draw(c); c.restore(); y += t.height + 6 * u
            if (y < b.bottom - 24 * u) { ink.paint.shader = null; ink.paint.color = glass.line; c.drawRect(l + 15 * u, y, r, y + 0.7f * d, ink.paint) }; y += 6 * u
        }
    }

    fun compass(c: Canvas, b: RectF) {
        val r = minOf(b.width(), b.height()) / 2; val x = b.centerX(); val y = b.centerY(); glass.disc(c, x, y, r); val s = ink.stroke; s.shader = null
        c.save(); c.rotate(-heading, x, y)
        for (i in 0 until 60) { val a = Math.toRadians(i * 6.0); val major = i % 15 == 0; s.color = Tint.WHITE.fade(if (major) 1f else if (i % 5 == 0) 0.75f else 0.35f); s.strokeWidth = r * (if (i % 5 == 0) 0.026f else 0.014f); val o = r * 0.89f; val n = r * 0.77f; c.drawLine(x + sin(a).toFloat() * n, y - cos(a).toFloat() * n, x + sin(a).toFloat() * o, y - cos(a).toFloat() * o, s) }
        for ((i, t) in listOf("N", "E", "S", "O").withIndex()) { val a = Math.toRadians(i * 90.0); val px = x + sin(a).toFloat() * r * 0.6f; val py = y - cos(a).toFloat() * r * 0.6f; c.save(); c.rotate(heading, px, py); ink.text(c, t, px, py, r / d * 0.17f, if (i == 0) glass.accent else Tint.WHITE, Fonts.bold, 1); c.restore() }
        path.rewind(); path.moveTo(x, y - r * 0.93f); path.lineTo(x - r * 0.075f, y - r * 0.76f); path.lineTo(x + r * 0.075f, y - r * 0.76f); path.close(); ink.paint.shader = null; ink.paint.color = glass.accent; c.drawPath(path, ink.paint); c.restore()
        val deg = ((heading % 360) + 360) % 360; ink.text(c, "${deg.toInt()}°", x, y - r * 0.05f, r / d * 0.3f, Tint.WHITE, Fonts.bold, 1); ink.text(c, listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[((deg + 22.5f) / 45).toInt() % 8], x, y + r * 0.2f, r / d * 0.14f, glass.soft, Fonts.semibold, 1)
    }

    // --- Météo ---

    /** Dessin du ciel, sans image : soleil ou lune, nuage, pluie, éclair. */
    private fun sky(c: Canvas, code: Int, day: Boolean, x: Float, y: Float, s: Float) {
        val k = Weather.sky(code); val sun = if (day) 0xFFFFC83D.toInt() else 0xFFB9CCFF.toInt()
        fun star(px: Float, py: Float, r: Float) { if (day) ink.circle(c, px, py, r, sun) else { path.rewind(); path.addCircle(px, py, r, Path.Direction.CW); p2.rewind(); p2.addCircle(px + r * 0.55f, py - r * 0.35f, r * 0.86f, Path.Direction.CW); path.op(p2, Path.Op.DIFFERENCE); ink.paint.shader = null; ink.paint.color = sun; c.drawPath(path, ink.paint) } }
        fun cloud(px: Float, py: Float, w: Float, col: Int) { path.rewind(); path.addRoundRect(px - w / 2, py, px + w / 2, py + w * 0.34f, w * 0.17f, w * 0.17f, Path.Direction.CW); p2.rewind(); p2.addCircle(px - w * 0.12f, py + w * 0.02f, w * 0.22f, Path.Direction.CW); path.op(p2, Path.Op.UNION); p2.rewind(); p2.addCircle(px + w * 0.17f, py + w * 0.08f, w * 0.16f, Path.Direction.CW); path.op(p2, Path.Op.UNION); ink.paint.shader = null; ink.paint.color = col; c.drawPath(path, ink.paint) }
        if (k == 0) { star(x, y, s * 0.4f); return }
        if (k == 1) { star(x - s * 0.1f, y - s * 0.12f, s * 0.31f); cloud(x + s * 0.12f, y + s * 0.06f, s * 0.66f, Tint.WHITE); return }
        val dim = if (k == 6) 0xFFC9CDD8.toInt() else Tint.WHITE; cloud(x, y - (if (k == 2) 0f else s * 0.14f), s * 0.86f, dim); val st = ink.stroke; st.shader = null; st.strokeWidth = s * 0.07f
        when (k) {
            3 -> { st.color = Tint.WHITE.fade(0.7f); for (i in 0..1) c.drawLine(x - s * 0.32f, y + s * (0.3f + i * 0.14f), x + s * 0.32f, y + s * (0.3f + i * 0.14f), st) }
            4 -> { st.color = 0xFF6CC4FF.toInt(); for (i in -1..1) c.drawLine(x + i * s * 0.22f + s * 0.04f, y + s * 0.26f, x + i * s * 0.22f - s * 0.04f, y + s * 0.42f, st) }
            5 -> for (i in -1..1) ink.circle(c, x + i * s * 0.22f, y + s * 0.34f, s * 0.05f, Tint.WHITE)
            6 -> { path.rewind(); path.moveTo(x + s * 0.06f, y + s * 0.1f); path.lineTo(x - s * 0.13f, y + s * 0.34f); path.lineTo(x, y + s * 0.34f); path.lineTo(x - s * 0.06f, y + s * 0.52f); path.lineTo(x + s * 0.15f, y + s * 0.25f); path.lineTo(x + s * 0.02f, y + s * 0.25f); path.close(); ink.paint.shader = null; ink.paint.color = 0xFFFFC83D.toInt(); c.drawPath(path, ink.paint) }
        }
    }

    private fun wait(c: Canvas, x: Float, y: Float, max: Float, u: Float) { ink.text(c, if (Web.online(ctx)) "Chargement…" else "Pas de connexion", x, y, 13f * u / d, glass.soft, Fonts.medium, 1, max) }

    fun weather(c: Canvas, box: RectF, opt: String) {
        val city = Web.city(opt); val w = Web.weather(city.name)
        if (isStrip(box)) {
            val b = strip(box); glass.card(c, b, b.height() / 2); val u = minOf(b.height() / 76f, b.width() / 160f); val y = b.centerY(); if (w == null) { wait(c, b.centerX(), y, b.width() - 24 * u, u); return }
            sky(c, w.code, w.day, b.left + 37 * u, y, 44 * u)
            if (b.width() < 230 * u) { ink.text(c, "${w.temp}°", b.right - 22 * u, y, 30f * u / d, Tint.WHITE, Fonts.bold, 2); return }
            val tw = ink.text(c, "${w.temp}°", b.right - 24 * u, y, 32f * u / d, Tint.WHITE, Fonts.bold, 2); val x = b.left + 70 * u; val max = b.right - tw - 36 * u - x
            ink.text(c, city.name, x, y - 11 * u, 16f * u / d, Tint.WHITE, Fonts.bold, 0, max); ink.text(c, "${Weather.text(w.code)}, ressenti ${w.feels}°", x, y + 11 * u, 12.5f * u / d, glass.soft, Fonts.medium, 0, max); return
        }
        glass.card(c, box); val b = box; val wide = b.width() > b.height() * 1.45f; val u = minOf(b.height() / 176f, b.width() / (if (wide) 346f else 160f)); if (w == null) { ink.text(c, city.name, b.centerX(), b.centerY() - 14 * u, 16f * u / d, Tint.WHITE, Fonts.bold, 1); wait(c, b.centerX(), b.centerY() + 12 * u, b.width() - 20 * u, u); return }
        val l = b.left + 18 * u; val r = b.right - 18 * u
        if (!wide) {
            sky(c, w.code, w.day, r - 22 * u, b.top + 38 * u, 50 * u); ink.text(c, city.name, l, b.top + 28 * u, 15f * u / d, Tint.WHITE, Fonts.bold, 0, r - l - 54 * u)
            ink.text(c, "${w.temp}°", l, b.centerY() + 8 * u, 46f * u / d, Tint.WHITE, Fonts.bold); ink.text(c, Weather.text(w.code), l, b.bottom - 38 * u, 13.5f * u / d, Tint.WHITE, Fonts.semibold, 0, r - l)
            ink.text(c, "Ressenti ${w.feels}°", l, b.bottom - 19 * u, 12.5f * u / d, glass.soft, Fonts.medium, 0, r - l); return
        }
        val tw = ink.text(c, "${w.temp}°", l, b.top + 48 * u, 54f * u / d, Tint.WHITE, Fonts.bold); val x = l + tw + 14 * u; val max = r - 70 * u - x
        ink.text(c, city.name, x, b.top + 32 * u, 17f * u / d, Tint.WHITE, Fonts.bold, 0, max); ink.text(c, Weather.text(w.code), x, b.top + 53 * u, 13.5f * u / d, Tint.WHITE, Fonts.medium, 0, max); ink.text(c, "Ressenti ${w.feels}°", x, b.top + 71 * u, 12f * u / d, glass.soft, Fonts.medium, 0, max)
        sky(c, w.code, w.day, r - 27 * u, b.top + 50 * u, 62 * u)
        val y0 = b.top + 93 * u + (b.height() - 176 * u) / 2; ink.paint.shader = null; ink.paint.color = glass.line; c.drawRect(l, y0, r, y0 + 0.8f * d, ink.paint)
        val days = w.days.take(5); val cw = (r - l) / days.size.coerceAtLeast(1); val f = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US); val g = java.text.SimpleDateFormat("EEE", Locale.getDefault())
        days.forEachIndexed { i, q ->
            val cx = l + cw * (i + 0.5f); val label = if (i == 0) "Auj." else runCatching { g.format(f.parse(q.date)!!).trimEnd('.').replaceFirstChar { it.titlecase() } }.getOrDefault("")
            ink.text(c, label, cx, y0 + 15 * u, 11.5f * u / d, glass.soft, Fonts.medium, 1); sky(c, q.code, true, cx, y0 + 36 * u, 24 * u); val a = ink.measure("${q.max}°", 13f * u / d, Fonts.bold); val z = ink.measure("${q.min}°", 11f * u / d, Fonts.medium)
            ink.text(c, "${q.max}°", cx - (a + z + 4 * u) / 2, y0 + 62 * u, 13f * u / d, Tint.WHITE, Fonts.bold); ink.text(c, "${q.min}°", cx + (a + z + 4 * u) / 2, y0 + 62.5f * u, 11f * u / d, glass.soft, Fonts.medium, 2)
        }
    }

    // --- Actualité ---

    private fun newsHead() = 42 * d
    /** Zones des articles, pour le dessin comme pour le toucher. */
    fun newsRows(b: RectF): List<RectF> { val top = b.top + newsHead(); val n = ((b.bottom - 8 * d - top) / (54 * d)).toInt().coerceIn(1, 8); val h = (b.bottom - 8 * d - top) / n; return (0 until n).map { RectF(b.left, top + it * h, b.right, top + (it + 1) * h) } }
    fun newsRefresh(b: RectF, x: Float, y: Float) = y < b.top + newsHead() && x > b.right - 60 * d

    // Les articles tournent par groupes ; [slide] va de 0 à 1 pendant le passage au groupe suivant.
    private var newsPage = 0; private var seen: List<News>? = null; private val picked = HashMap<Int, List<News>>()
    var slide = 1f
    private fun zone(opt: String) = (opt.toIntOrNull() ?: 0).coerceIn(0, 3)
    private fun articles(opt: String): List<News> { if (Web.news !== seen) { seen = Web.news; picked.clear(); newsPage = 0; slide = 1f }; return picked.getOrPut(zone(opt)) { Feeds.pick(Web.news, zone(opt)) } }
    private fun groups(l: List<News>, rows: Int) = if (rows <= 0 || l.size <= rows) 1 else (l.size + rows - 1) / rows
    private fun article(l: List<News>, rows: Int, page: Int, i: Int): News? { val n = groups(l, rows); return if (n == 1) l.getOrNull(i) else l[(Math.floorMod(page, n) * rows + i) % l.size] }
    fun newsAt(b: RectF, opt: String, x: Float, y: Float): News? { val r = newsRows(b); val i = r.indexOfFirst { it.contains(x, y) }; return if (i < 0 || slide < 1f) null else article(articles(opt), r.size, newsPage, i) }
    /** Groupe suivant ; faux s'il n'y a rien d'autre à montrer. */
    fun nextNews(on: List<Pair<RectF, String>>): Boolean { if (on.none { (b, o) -> groups(articles(o), newsRows(b).size) > 1 }) return false; newsPage++; slide = 0f; return true }

    fun news(c: Canvas, b: RectF, opt: String) {
        glass.card(c, b); val l = b.left + 16 * d; val r = b.right - 16 * d; val y = b.top + 23 * d; val list = articles(opt); val z = zone(opt)
        ink.circle(c, l + 5 * d, y, 4 * d, glass.accent); ink.text(c, if (z == 0) "Actualité" else Feeds.ZONES[z], l + 17 * d, y, 16.5f, Tint.WHITE, Fonts.bold, 0, r - l - 100 * d); ink.icon(c, R.drawable.ic_refresh, r - 9 * d, y, 19 * d, glass.soft)
        if (list.isEmpty()) { wait(c, b.centerX(), b.centerY() + 10 * d, b.width() - 30 * d, d); return }
        val rows = newsRows(b); val n = groups(list, rows.size); val at = Math.floorMod(newsPage, n)
        if (n in 2..12) for (i in 0 until n) ink.circle(c, r - 32 * d - (n - 1 - i) * 8 * d, y, (if (i == at) 2.8f else 2f) * d, if (i == at) Tint.WHITE else Tint.WHITE.fade(0.35f))
        if (slide >= 1f || n == 1) { rows.forEachIndexed { i, q -> article(list, rows.size, newsPage, i)?.let { line(c, it, q, l, r, i > 0) } }; if (n > 1) rows.indices.forEach { i -> article(list, rows.size, newsPage + 1, i)?.let { Web.image(it.image, 220) } }; return }
        val w = b.width(); c.save(); c.clipRect(b.left + 6 * d, rows.first().top, b.right - 6 * d, b.bottom)
        for (k in 0..1) { c.save(); c.translate(w * (k - slide), 0f); rows.forEachIndexed { i, q -> article(list, rows.size, newsPage - 1 + k, i)?.let { line(c, it, q, l, r, i > 0) } }; c.restore() }
        c.restore()
    }

    private fun line(c: Canvas, n: News, q: RectF, l: Float, r: Float, rule: Boolean) {
        val s = minOf(q.height() - 11 * d, 48 * d); val cy = q.centerY(); val x = l + s * 1.18f + 11 * d; val pic = Web.image(n.image, 220)
        if (rule) { ink.paint.shader = null; ink.paint.color = glass.line; c.drawRect(x, q.top, r, q.top + 0.7f * d, ink.paint) }
        if (pic != null) ink.image(c, pic, l, cy - s / 2, l + s * 1.18f, cy + s / 2, 11 * d) else { ink.round(c, l, cy - s / 2, l + s * 1.18f, cy + s / 2, 11 * d, glass.accent.fade(0.85f)); ink.icon(c, R.drawable.ic_newspaper, l + s * 0.59f, cy, s * 0.5f, glass.onAccent()) }
        val t = ink.layout(n.title, 13.2f, (r - x).toInt(), 2, Tint.WHITE, Fonts.semibold); val top = cy - (t.height + 16 * d) / 2
        c.save(); c.translate(x, top); t.draw(c); c.restore(); ink.text(c, "${n.source} · ${Feeds.age(n.time, System.currentTimeMillis())}", x, top + t.height + 9 * d, 11f, glass.soft, Fonts.medium, 0, r - x)
    }

    // --- Sport ---

    private fun badge(c: Canvas, t: Team, x: Float, y: Float, s: Float) {
        val p = Web.image(t.badge, 100)
        if (p != null) { val k = s / maxOf(p.width, p.height); ink.paint.shader = null; ink.paint.color = Color.BLACK; c.drawBitmap(p, null, RectF(x - p.width * k / 2, y - p.height * k / 2, x + p.width * k / 2, y + p.height * k / 2), ink.paint) }
        else { ink.circle(c, x, y, s * 0.46f, 0x33FFFFFF); ink.text(c, t.name.take(1), x, y, s / d * 0.44f, Tint.WHITE, Fonts.bold, 1) }
    }

    fun sport(c: Canvas, b: RectF, opt: String) {
        glass.card(c, b); val (id, league) = Leagues.of(opt); val s = Web.sport(id); val u = minOf(b.width() / 346f, 1.1f * d); val cx = b.centerX(); val l = b.left + 18 * u; val r = b.right - 18 * u
        ink.text(c, league, cx, b.top + 21 * u, 14.5f * u / d, Tint.WHITE, Fonts.bold, 1, r - l - 40 * u); ink.icon(c, R.drawable.ic_sports_soccer, l + 8 * u, b.top + 21 * u, 18 * u, glass.accent)
        val m = s?.next ?: s?.last; if (s == null) { wait(c, cx, b.centerY(), r - l, u); return }
        var y = b.top + 42 * u
        if (m != null) {
            val live = m === s.next; val cy = y + 23 * u; val dx = b.width() * 0.32f; val f = java.util.Date(m.time)
            for ((t, x) in listOf(m.home to cx - dx, m.away to cx + dx)) { badge(c, t, x, cy, 42 * u); ink.text(c, t.name, x, cy + 33 * u, 12f * u / d, Tint.WHITE, Fonts.semibold, 1, b.width() * 0.34f) }
            ink.text(c, if (live && m.score.isEmpty()) DateFormat.getTimeFormat(ctx).format(f) else m.score, cx, cy - 5 * u, 25f * u / d, Tint.WHITE, Fonts.bold, 1, dx * 1.1f)
            ink.text(c, java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(f).replaceFirstChar { it.titlecase() }, cx, cy + 18 * u, 11.5f * u / d, glass.soft, Fonts.medium, 1); y += 70 * u
        }
        val rows = ((b.bottom - 8 * u - y - 16 * u) / (23 * u)).toInt().coerceAtMost(s.table.size)
        if (rows < 2) { s.last?.takeIf { it !== m && it.score.isNotEmpty() && b.bottom - y > 26 * u }?.let { ink.text(c, "Dernier : ${it.home.name} ${it.score} ${it.away.name}", cx, (y + b.bottom) / 2, 12f * u / d, glass.soft, Fonts.medium, 1, r - l) }; return }
        fun col(i: Int) = r - (i * 32 + 6) * u
        listOf("Pts", "Diff", "J").forEachIndexed { i, t -> ink.text(c, t, col(i), y + 9 * u, 10.5f * u / d, glass.soft, Fonts.semibold, 1) }; y += 17 * u; val rh = (b.bottom - 8 * u - y) / rows
        s.table.take(rows).forEachIndexed { i, t ->
            val cy = y + rh * (i + 0.5f); ink.paint.shader = null; ink.paint.color = glass.line; c.drawRect(l, y + rh * i, r, y + rh * i + 0.7f * d, ink.paint)
            ink.text(c, "${t.pos}", l + 7 * u, cy, 12.5f * u / d, if (i == 0) glass.accent else glass.soft, Fonts.bold, 1); badge(c, t.team, l + 31 * u, cy, 19 * u); ink.text(c, t.team.name, l + 48 * u, cy, 13.5f * u / d, Tint.WHITE, Fonts.semibold, 0, col(2) - l - 66 * u)
            ink.text(c, "${t.points}", col(0), cy, 13.5f * u / d, Tint.WHITE, Fonts.bold, 1); ink.text(c, (if (t.diff > 0) "+" else "") + t.diff, col(1), cy, 12.5f * u / d, glass.soft, Fonts.medium, 1); ink.text(c, "${t.played}", col(2), cy, 12.5f * u / d, glass.soft, Fonts.medium, 1)
        }
    }

    companion object {
        val TOGGLES = listOf("Lampe", "Wi-Fi", "Données", "Bluetooth"); val SHAPES = listOf("Carré", "Fleur", "Rond", "Festons"); val DATES = listOf("Grand jour", "Heure géante", "Manuscrite")
        private val SOUNDS = listOf(R.drawable.ic_volume_off, R.drawable.ic_vibration, R.drawable.ic_volume_up)
        private val QUOTES = listOf(listOf("RÊVE" to true, "grand, puis" to false, "BOSSE" to true), listOf("UN PAS" to true, "chaque jour" to false, "SUFFIT" to true), listOf("RESTE" to true, "calme et" to false, "AVANCE" to true), listOf("KIN" to true, "ne dort pas," to false, "MOI NON PLUS" to true), listOf("FAIS-LE" to true, "maintenant," to false, "PAS DEMAIN" to true))
        val QUOTE_NAMES = listOf("Change chaque jour") + QUOTES.map { q -> q.first().first.lowercase().replaceFirstChar { it.titlecase() } }
    }
}
