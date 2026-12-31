package app.halo.ui

import android.app.Activity
import android.graphics.*
import android.view.*
import android.widget.*
import app.halo.Halo
import app.halo.Prefs
import app.halo.core.*
import app.halo.home.*
import app.halo.ui.Ui.dp
import app.halo.wallpaper.PhotoScene

/** Aperçus partagés par les réglages et le guide de démarrage. [redraw] est appelé quand une image arrive. */
class Samples(private val a: Activity, private val redraw: () -> Unit) {
    private val d = a.resources.displayMetrics.density
    val ink = Ink(a)
    private val painter = WidgetPainter(a, ink)
    val board = NewsBoard(ink, painter.more)

    fun sky(c: Canvas, w: Float, h: Float) {
        ink.paint.color = Color.BLACK; ink.paint.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF31407F.toInt(), 0xFF8A5396.toInt(), 0xFFE0956F.toInt()), null, Shader.TileMode.CLAMP)
        val p = Path(); Ink.squircle(p, 0f, 0f, w, h, 20 * d); c.drawPath(p, ink.paint); ink.paint.shader = null; c.clipPath(p)
    }

    fun small(c: Canvas, key: String, b: RectF) { val i = Apps.icon(a, key, ((if (b.width() < 30 * d) 30 else 60) * d).toInt()) { redraw() }; ink.paint.shader = null; ink.paint.color = Color.BLACK; if (i != null) c.drawBitmap(i, null, b, ink.paint) else ink.round(c, b.left, b.top, b.right, b.bottom, b.width() * 0.23f, 0x40FFFFFF) }
    fun refresh(v: View) { if (v is ViewGroup) for (i in 0 until v.childCount) refresh(v.getChildAt(i)) else v.invalidate() }

    /** Aperçu fidèle : les vraies apps, rangées par le vrai algorithme. */
    fun miniature(c: Canvas, l: HomeLayout, w: Float, h: Float) {
        sky(c, w, h); ink.round(c, w / 2 - 14 * d, 6 * d, w / 2 + 14 * d, 13 * d, 4 * d, Color.BLACK)
        val m = 7 * d; val cw = (w - 2 * m) / l.cols; val top = 20 * d; val dockH = 32 * d; val ch = (h - top - dockH - 14 * d) / l.rows; val s = minOf(cw, ch) * 0.7f
        fun tile(cx: Float, cy: Float) = RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
        l.pages.first().forEach { p ->
            val x = m + p.col * cw; val y = top + p.row * ch
            when (val i = p.item) {
                is AppItem -> small(c, i.key, tile(x + cw / 2, y + ch / 2))
                is FolderItem -> { val b = tile(x + cw / 2, y + ch / 2); ink.round(c, b.left, b.top, b.right, b.bottom, s * 0.24f, 0x59FFFFFF); i.apps.take(4).forEachIndexed { n, k -> val q = s * 0.36f; val fx = b.left + s * 0.1f + n % 2 * s * 0.44f; val fy = b.top + s * 0.1f + n / 2 * s * 0.44f; small(c, k, RectF(fx, fy, fx + q, fy + q)) } }
                is WidgetItem -> { val b = RectF(x + 2 * d, y + 2 * d, x + p.w * cw - 2 * d, y + p.h * ch - 2 * d); painter.draw(c, i.type, b, i.opt, i.id) }
                else -> {}
            }
        }
        ink.round(c, m, h - dockH - 6 * d, w - m, h - 6 * d, 11 * d, 0x59FFFFFF); val n = l.dock.size
        l.dock.forEachIndexed { i, k -> small(c, k, tile(m + (w - 2 * m) * (i + 0.5f) / n, h - dockH / 2 - 6 * d)) }
    }

    fun dockSample(c: Canvas, style: Int, w: Float, h: Float, keys: List<String>) {
        sky(c, w, h); val m = 9 * d
        when (style) { 0 -> ink.round(c, m, m, w - m, h - m, 18 * d, 0x59FFFFFF); 1 -> ink.round(c, m, m, w - m, h - m, h / 2, 0xD9101012.toInt()); 2 -> { ink.paint.color = 0x4D000000; c.drawRect(0f, m, w, h, ink.paint) }
            4 -> { ink.stroke.shader = null; ink.stroke.color = 0xB3FFFFFF.toInt(); ink.stroke.strokeWidth = 1.3f * d; val p = Path(); Ink.squircle(p, m, m, w - m, h - m, 18 * d); c.drawPath(p, ink.stroke) } }
        val s = 32 * d; keys.forEachIndexed { i, k -> val x = m + (w - 2 * m) * (i + 0.5f) / keys.size; small(c, k, RectF(x - s / 2, h / 2 - s / 2, x + s / 2, h / 2 + s / 2)) }
    }

    private val samples = HashMap<String, Bitmap>()
    fun iconSample(c: Canvas, style: Int, w: Float, h: Float, keys: List<String>) {
        sky(c, w, h); val s = 44 * d
        keys.forEachIndexed { i, k ->
            val id = "$k$style@${Prefs.iconTint}"; val b = samples[id]
            if (b == null) { Halo.io.execute { val r = Apps.sample(a, k, s.toInt(), style); if (r != null) Halo.ui.post { if (samples.put(id, r) == null) redraw() } } }
            else { val x = w * (0.28f + 0.44f * (i % 2)); val y = h * (0.28f + 0.44f * (i / 2)); c.drawBitmap(b, x - s / 2, y - s / 2, null) }
        }
    }

    /** Écran « Actualité » en miniature, dessiné comme en grand puis réduit. */
    fun paper(c: Canvas, w: Float, h: Float, lock: Boolean) {
        val k = w / (390 * d); val hh = h / k; c.save(); c.scale(k, k); val full = 390 * d; if (lock) board.backdrop(c, full, hh, 1f) else c.drawColor(Color.BLACK)
        val y = ClockFace.draw(c, ink, full / 2, 46 * d, full * 0.72f, 0, if (lock) Prefs.clockColor else Color.WHITE, System.currentTimeMillis()) + 14 * d; val q = RectF(14 * d, y, full - 14 * d, hh - 34 * d)
        board.card(c, board.article ?: NewsBoard.sample(Feeds.name(Prefs.stars[0])), q, 0f, 1f, ""); c.restore()
    }

    fun countries(tab: Int, moved: (Int) -> Unit, picked: (String) -> Unit): View {
        var landTab = tab
        val all = java.util.Locale.getISOCountries().map { it to Motif.land(it) }.sortedBy { plain(it.second) }; val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; val field = Ui.field(a, tr("Rechercher un pays", "Search for a country"))
        fun flag(iso: String, name: String) = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(3), a.dp(9), a.dp(3), a.dp(9)); contentDescription = name; if (iso == Motif.country()) background = Ui.shape(Tint.FILL, 16 * d)
            addView(Ui.text(context, Motif.flag(iso), 28f, Color.WHITE).apply { gravity = Gravity.CENTER }); addView(Ui.text(context, name, 12f, Color.WHITE, Fonts.medium).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(5), 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            setOnClickListener { Prefs.country = iso; picked(iso) }
        }
        fun show(q: String) {
            box.removeAllViews(); val t = plain(q.trim())
            // L'Afrique d'abord, le reste du monde à côté ; la recherche couvre tous les pays.
            if (t.isEmpty()) box.addView(Ui.segments(a, listOf(tr("Afrique", "Africa"), tr("Reste du monde", "Rest of the world")), landTab) { landTab = it; moved(it); show("") })
            val some = if (t.isEmpty()) (if (landTab == 0) Lands.africa else Lands.world).toSet() else null
            box.addView(Ui.grid(a, 4, (if (some != null) all.filter { it.first in some } else all.filter { plain(it.second).contains(t) }.take(12)).map { (iso, name) -> flag(iso, name) }))
        }
        field.addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { show(s.toString()) } override fun afterTextChanged(s: android.text.Editable?) {} }); show("")
        return LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(field, LinearLayout.LayoutParams(-1, a.dp(48)).apply { bottomMargin = a.dp(6) }); addView(box) }
    }
    fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    /** Thèmes de la batterie et du réseau, dans l'island. */
    fun themes(picked: (was: Int) -> Unit) = Ui.choices(a, Motif.names.size, 176, 84, { Prefs.motif }, { Motif.names[it] }, { c, i, w, h ->
        sky(c, w, h); val pct = if (Halo.battery in 1..99) Halo.battery else 80; val r = 15 * d; val l = 14 * d
        ink.round(c, l, h / 2 - r * 1.35f, w - l, h / 2 + r * 1.35f, r * 1.35f, Color.BLACK); Motif.network(c, ink, l + 30 * d, h / 2, r * 0.72f, 3, i); Motif.battery(c, ink, w - l - 32 * d, h / 2, r * 0.72f, pct, false, i)
    }) { val was = Prefs.motif; Prefs.motif = it; picked(was) }

    fun standby(c: Canvas, i: Int, w: Float, h: Float) {
        val q = Path(); Ink.squircle(q, 0f, 0f, w, h, 22 * d); c.clipPath(q); c.drawColor(Color.BLACK); if (i == 3) return paper(c, w, h, false)
        StandbyArt.draw(c, ink, w, h, 9f, i, Prefs.accent, 1f); val y = h * (if (i == 2) 0.44f else 0.3f)
        ink.text(c, android.text.format.DateFormat.getTimeFormat(a).format(java.util.Date()), w / 2, y, 30f, Tint.WHITE, Typeface.create("serif", Typeface.NORMAL), 1); Motif.signature(c, ink, w / 2, h - 18 * d, 8f, Tint.WHITE)
    }

    /** Écran verrouillé en miniature : l'actualité, ou l'horloge sur la photo. */
    fun lock(c: Canvas, scene: PhotoScene, news: Boolean, w: Float, h: Float) {
        val q = Path(); Ink.squircle(q, 0f, 0f, w, h, 22 * d); c.clipPath(q); if (news) return paper(c, w, h, true)
        scene.draw(c, w, h, 9f, 0f, Prefs.wallStyle); ClockFace.draw(c, ink, w / 2, 20 * d, w * 0.9f, Prefs.clockStyle, Prefs.clockColor, System.currentTimeMillis())
    }
}
