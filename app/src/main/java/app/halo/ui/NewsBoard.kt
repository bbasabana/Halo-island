package app.halo.ui

import android.graphics.*
import android.text.StaticLayout
import app.halo.R
import app.halo.core.Feeds
import app.halo.core.News
import app.halo.core.NewsOpt
import app.halo.core.Spring
import app.halo.core.tr
import app.halo.home.MoreWidgets
import app.halo.service.Web
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Actualité hors de l'accueil (écran verrouillé et veille) : une carte par article, qu'on fait glisser. */
class NewsBoard(private val ink: Ink, private val more: MoreWidgets) {
    private val d = ink.d; private val clip = Path(); private val veil = Paint(); private val serif = Typeface.create("serif", Typeface.BOLD)
    /** Place dans la liste, sans borne : elle tourne en boucle. */
    private val pos = Spring(0f, 190f, 0.95f, 0.001f)
    private var grip = 0f

    val list: List<News> get() = more.articles(OPT)
    val ready get() = list.isNotEmpty()
    val moving get() = !pos.atRest
    val article: News? get() = list.let { if (it.isEmpty()) null else it[Math.floorMod(pos.target.roundToInt(), it.size)] }

    fun step(dt: Float) = pos.step(dt)
    fun jump() = pos.snap(pos.target)
    fun turn(way: Int) { pos.target = pos.target.roundToInt() + way.toFloat() }
    fun grab() { grip = pos.value }
    fun drag(share: Float) = pos.snap(grip - share.coerceIn(-1f, 1f))
    /** [speed] : vitesse du doigt, en largeurs d'écran par seconde. */
    fun release(speed: Float) {
        val from = grip.roundToInt(); val gone = pos.value - grip
        pos.target = (from + when { speed < -0.7f && gone > 0 -> 1; speed > 0.7f && gone < 0 -> -1; abs(gone) > 0.3f -> if (gone > 0) 1 else -1; else -> 0 }).toFloat(); pos.velocity = -speed.coerceIn(-6f, 6f)
    }
    /** Chaque allumage montre un autre article ; de nouveaux articles font repartir du plus récent. */
    fun wake() { val first = list.firstOrNull()?.link ?: return; if (first != head) { head = first; next = 0 }; pos.snap(next.toFloat()); next = (next + 1) % list.size }

    private inline fun around(run: (News, Float) -> Unit) { val l = list; if (l.isEmpty()) return; val i = floor(pos.value).toInt(); for (k in 0..1) { val off = i + k - pos.value; if (off < 1f) run(l[Math.floorMod(i + k, l.size)], off) } }

    /** Fond flou tiré de la photo : elle est réduite à quelques points, puis étirée. */
    fun backdrop(c: Canvas, w: Float, h: Float, a: Float) {
        c.drawColor(0xFF0B0B0E.toInt().fade(a))
        around { n, off -> val k = a * (1f - abs(off)); val b = soft(n); if (b != null) ink.image(c, b, 0f, 0f, w, h, 0f, (255 * k).toInt()) else c.drawColor(Color.HSVToColor((150 * k).toInt(), floatArrayOf(hue(n), 0.6f, 0.4f))) }
        veil.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x73000000.toInt().fade(a), 0x8C000000.toInt().fade(a), 0xCC000000.toInt().fade(a)), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, veil)
    }
    private val blurs = LinkedHashMap<String, Bitmap>()
    private fun soft(n: News): Bitmap? = blurs[n.image] ?: Web.image(n.image, MoreWidgets.HERO)?.let { b -> runCatching { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 9, 7, true), 45, 35, true) }.getOrNull() }?.also { blurs[n.image] = it; if (blurs.size > 6) blurs.remove(blurs.keys.first()) }
    private fun hue(n: News) = Math.floorMod(n.source.hashCode(), 360).toFloat()

    /** Les cartes visibles dans [q] ; [w] est la largeur parcourue d'un article à l'autre. */
    fun cards(c: Canvas, q: RectF, w: Float, a: Float) {
        if (q.height() < 120 * d || a <= 0f) return
        val total = list.size; val at = Math.floorMod(pos.target.roundToInt(), total.coerceAtLeast(1)) + 1
        around { n, off -> c.save(); c.translate(off * w, 0f); val s = 1f - 0.05f * abs(off); c.scale(s, s, q.centerX(), q.centerY()); card(c, n, q, off, a, "$at / $total"); c.restore() }
        // Les photos voisines sont prêtes avant le geste.
        if (!moving && total > 1) for (i in intArrayOf(1, -1)) Web.image(list[Math.floorMod(at - 1 + i, total)].image, MoreWidgets.HERO)
    }

    /** Photo en haut, puis le titre et le résumé donné par le site. En paysage, tout tient sur la photo. */
    fun card(c: Canvas, n: News, q: RectF, k: Float, a: Float, count: String) {
        val rad = 30 * d; val layer = if (a < 1f) c.saveLayerAlpha(q, (255 * a).toInt()) else c.save()
        Ink.squircle(clip, q.left, q.top, q.right, q.bottom, rad); c.clipPath(clip)
        if (q.height() < q.width() * 0.95f) { more.hero(c, n, q, k, false); c.restoreToCount(layer); return }
        c.drawColor(PANEL); val photo = RectF(q.left, q.top, q.right, q.top + minOf(q.width() * 0.62f, q.height() * 0.45f))
        c.save(); c.clipRect(photo); c.translate(-q.width() * k * 0.35f, 0f); val pic = Web.image(n.image, MoreWidgets.HERO)
        if (pic != null) ink.image(c, pic, photo.left, photo.top, photo.right, photo.bottom, 0f) else more.cover(c, n, photo); c.restore()
        veil.shader = LinearGradient(0f, photo.top, 0f, photo.bottom, intArrayOf(0x59000000, 0, 0x001A1A1E, PANEL), floatArrayOf(0f, 0.3f, 0.6f, 1f), Shader.TileMode.CLAMP); c.drawRect(photo, veil)
        val l = q.left + 20 * d; val r = q.right - 20 * d; val low = q.bottom - 24 * d
        more.tag(c, n.source.uppercase(), l, q.top + 28 * d); ink.text(c, count, r, q.top + 28 * d, 12.5f, Tint.WHITE, Fonts.semibold, 2)
        val t = text(n, (r - l).toInt(), low - 20 * d - photo.bottom); var y = photo.bottom - 12 * d
        c.save(); c.translate(l, y); t.title.draw(c); c.restore(); y += t.title.height + 14 * d
        ink.text(c, Feeds.age(n.time, System.currentTimeMillis()), l, y, 13f, more.accent, Fonts.semibold); y += 14 * d
        t.body?.let { c.save(); c.translate(l, y); it.draw(c); c.restore() }
        val s = tr("Lire la suite", "Read more"); val sw = ink.text(c, s, l, low, 13.5f, Tint.WHITE, Fonts.semibold); ink.icon(c, R.drawable.ic_chevron_right, l + sw + 9 * d, low, 17 * d, Tint.WHITE)
        c.restoreToCount(layer)
    }

    private class Text(val title: StaticLayout, val body: StaticLayout?)
    private val texts = LinkedHashMap<String, Text>()
    /** Mise en page gardée : rien n'est recalculé pendant le glissement. */
    private fun text(n: News, w: Int, room: Float): Text = texts.getOrPut("${n.link}|$w|${room.toInt()}") {
        var size = 23f; var t = ink.layout(n.title, size, w, 4, Tint.WHITE, serif); while ((t.height > room * 0.7f && size > 15f) || (t.getEllipsisCount(t.lineCount - 1) > 0 && size > 18.5f)) { size -= 1.5f; t = ink.layout(n.title, size, w, 4, Tint.WHITE, serif) }
        val lines = ((room - t.height - 18 * d) / (19.8f * d)).toInt(); Text(t, if (lines < 1 || n.text.isEmpty()) null else ink.layout(n.text, 15.5f, w, lines, 0xFFD1D1D6.toInt()))
    }.also { if (texts.size > 8) texts.remove(texts.keys.first()) }

    companion object {
        val OPT = NewsOpt.of(NewsOpt.STARS, 0); private const val PANEL = 0xFF1A1A1E.toInt()
        private var head = ""; private var next = 0
        /** Exemple pour les réglages, tant qu'aucun article n'a été chargé. */
        fun sample(source: String) = News(tr("Les titres de $source arrivent ici", "Headlines from $source show up here"), "", System.currentTimeMillis(), "", source, tr("Fais glisser la carte pour passer d'un article à l'autre, sans déverrouiller.", "Swipe the card to move between articles, without unlocking."))
    }
}
