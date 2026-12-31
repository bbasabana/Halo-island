package app.halo.home

import app.halo.core.tr
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.*
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.Feeds
import app.halo.core.News
import app.halo.service.Web
import app.halo.ui.*
import app.halo.ui.Ui.dp
import kotlin.math.abs

/**
 * Petite fenêtre de lecture : photo, titre et résumé donnés par le site. On passe d'un article à l'autre
 * en glissant ; la suite s'ouvre chez l'éditeur, à la demande.
 */
@SuppressLint("ViewConstructor")
class Reader(ctx: Context, private val list: List<News>, private var at: Int, height: Int, private val site: (News) -> Unit, private val all: () -> Unit, private val close: () -> Unit) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density; private val ink = Ink(ctx); private val serif = Typeface.create("serif", Typeface.BOLD)
    private val photo: View = Photo(); private val title: android.widget.TextView = Ui.text(ctx, "", 23f, Color.WHITE, serif).apply { setLineSpacing(0f, 1.08f) }
    private val from: android.widget.TextView = Ui.text(ctx, "", 13.5f, Tint.GREY, Fonts.medium); private val body: android.widget.TextView = Ui.text(ctx, "", 16.5f, 0xFFE5E5EA.toInt()).apply { setLineSpacing(0f, 1.32f); setPadding(0, ctx.dp(12), 0, ctx.dp(8)) }
    private val hint: android.widget.TextView = Ui.text(ctx, "", 13f, Tint.GREY); private val text: LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(20), ctx.dp(16), ctx.dp(20), ctx.dp(14)); addView(from); addView(title.apply { setPadding(0, ctx.dp(7), 0, 0) }); addView(body); addView(hint) }
    private val scroll: ScrollView = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(ctx.dp(22)); addView(text) }
    private val page: LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(photo, LinearLayout.LayoutParams(-1, (height * 0.4f).toInt())); addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)) }
    private val more: View = Ui.chip(ctx, tr("Lire la suite", "Read more"), true) { site(list[at]) }.apply { gravity = Gravity.CENTER }
    private val card: FrameLayout = Card()
    private val loaded: () -> Unit = { photo.invalidate() }

    init {
        setBackgroundColor(0x8C000000.toInt()); setOnClickListener { close() }
        val foot = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(16))
            addView(arrow(180f, tr("Article précédent", "Previous article")) { go(-1) }, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46)))
            addView(more, LinearLayout.LayoutParams(0, ctx.dp(46), 1f).apply { marginStart = ctx.dp(10); marginEnd = ctx.dp(10) })
            addView(arrow(0f, tr("Article suivant", "Next article")) { go(1) }, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46)))
        }
        card.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(page, LinearLayout.LayoutParams(-1, 0, 1f)); addView(foot) }, LayoutParams(-1, -1))
        card.addView(Ui.icon(ctx, R.drawable.ic_close, Color.WHITE).apply { background = Ui.shape(0x73000000, 18 * d); val p = ctx.dp(8); setPadding(p, p, p, p); contentDescription = tr("Fermer", "Close"); setOnClickListener { close() } }, LayoutParams(ctx.dp(36), ctx.dp(36), Gravity.TOP or Gravity.END).apply { topMargin = ctx.dp(14); marginEnd = ctx.dp(14) })
        card.addView(Ui.icon(ctx, R.drawable.ic_list, Color.WHITE).apply { background = Ui.shape(0x73000000, 18 * d); val p = ctx.dp(8); setPadding(p, p, p, p); contentDescription = tr("Toute l'actualité", "All news"); setOnClickListener { all() } }, LayoutParams(ctx.dp(36), ctx.dp(36), Gravity.TOP or Gravity.END).apply { topMargin = ctx.dp(14); marginEnd = ctx.dp(60) })
        addView(card, LayoutParams(-1, height, Gravity.CENTER).apply { marginStart = ctx.dp(18); marginEnd = ctx.dp(18) })
        fill()
    }

    private fun arrow(turn: Float, name: String, run: () -> Unit) = Ui.icon(context, R.drawable.ic_chevron_right, Color.WHITE).apply { background = Ui.shape(Tint.FILL, 23 * d); val p = dp(10); setPadding(p, p, p, p); rotation = turn; contentDescription = name; visibility = if (list.size > 1) VISIBLE else INVISIBLE; setOnClickListener { run() } }
    private fun dp(v: Int) = context.dp(v)

    private fun fill() {
        val n = list[at]; title.text = n.title; from.text = "${n.source}  ·  ${Feeds.age(n.time, System.currentTimeMillis())}"
        body.text = n.text.ifEmpty { tr("Ce site ne donne pas de résumé.", "This site does not provide a summary.") }; hint.text = tr("Résumé proposé par ${n.source}. Touche « Lire la suite » pour ouvrir l'article sur son site.", "Summary provided by ${n.source}. Tap “Read more” to open the article on its site."); photo.invalidate(); scroll.scrollTo(0, 0)
        // Les photos voisines sont prêtes avant le geste.
        for (i in intArrayOf(1, -1)) Web.image(list[Math.floorMod(at + i, list.size)].image, MoreWidgets.HERO)
    }

    /** L'article part d'un côté, le suivant arrive de l'autre. */
    private fun go(way: Int) {
        if (list.size < 2) return; val w = card.width.toFloat(); val ease = PathInterpolator(0.2f, 0.8f, 0.2f, 1f); page.animate().cancel()
        page.animate().translationX(-way * w * 0.5f).alpha(0f).setDuration(130).setInterpolator(ease).withEndAction {
            at = Math.floorMod(at + way, list.size); fill(); page.translationX = way * w * 0.4f; page.animate().translationX(0f).alpha(1f).setDuration(280).setInterpolator(ease).withEndAction(null).start()
        }.start()
    }

    fun enter() { card.scaleX = 0.88f; card.scaleY = 0.88f; card.translationY = 40 * d; alpha = 0f; animate().alpha(1f).setDuration(180).start(); card.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(380).setInterpolator(PathInterpolator(0.2f, 1.1f, 0.3f, 1f)).start() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Halo.watch(loaded) }
    override fun onDetachedFromWindow() { Halo.unwatch(loaded); super.onDetachedFromWindow() }

    private inner class Photo : View(context) {
        private val veil = Paint(); private var fade = 1f; private var shown: String? = null
        override fun onDraw(c: Canvas) {
            val n = list[at]; val w = width.toFloat(); val h = height.toFloat(); val b = Web.image(n.image, MoreWidgets.HERO)
            if (b != null) {
                // La photo arrive en fondu, avec un très léger zoom.
                if (shown != n.image) { shown = n.image; ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; addUpdateListener { fade = it.animatedValue as Float; invalidate() } }.start(); fade = 0f }
                val z = 1.08f - 0.08f * fade; c.save(); c.scale(z, z, w / 2, h / 2); ink.image(c, b, 0f, 0f, w, h, 0f, (255 * fade).toInt()); c.restore()
            } else { val hue = Math.floorMod(n.source.hashCode(), 360).toFloat(); veil.shader = LinearGradient(0f, 0f, w, h, Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.7f)), Color.HSVToColor(floatArrayOf((hue + 50) % 360, 0.7f, 0.25f)), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, veil); ink.icon(c, R.drawable.ic_newspaper, w / 2, h / 2, h * 0.34f, 0x73FFFFFF) }
            veil.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x59000000, 0, 0, 0xFF1C1C1E.toInt()), floatArrayOf(0f, 0.3f, 0.68f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, veil)
            val s = Feeds.ZONES[Feeds.zone(n.source)].uppercase(); val tw = ink.measure(s, 11f, Fonts.bold) + 22 * d; val y = 32 * d; val on = if (Color.luminance(Prefs.accent) > 0.4f) Color.BLACK else Color.WHITE
            ink.round(c, 18 * d, y - 12 * d, 18 * d + tw, y + 12 * d, 12 * d, Prefs.accent); ink.text(c, s, 18 * d + tw / 2, y, 11f, on, Fonts.bold, 1)
            ink.text(c, "${at + 1} / ${list.size}", 18 * d + tw + 12 * d, y, 13f, Tint.WHITE, Fonts.semibold)
        }
    }

    /** Carte arrondie qui capte les glissements horizontaux et laisse les autres au texte. */
    private inner class Card : FrameLayout(context) {
        private var x0 = 0f; private var y0 = 0f; private var drag = false; private val slop = ViewConfiguration.get(context).scaledTouchSlop
        init { background = Ui.shape(0xFF1C1C1E.toInt(), 34 * d); clipToOutline = true; isClickable = true }
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; drag = false }; MotionEvent.ACTION_MOVE -> if (abs(e.x - x0) > slop && abs(e.x - x0) > abs(e.y - y0) * 1.4f) drag = true }
            return drag
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; drag = false }
                MotionEvent.ACTION_MOVE -> { if (!drag && abs(e.x - x0) > slop) drag = true; if (drag && list.size > 1) { page.translationX = (e.x - x0) * 0.6f; page.alpha = 1f - (abs(e.x - x0) / width).coerceAtMost(0.5f) } }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val dx = e.x - x0; if (drag && abs(dx) > width * 0.16f && e.actionMasked == MotionEvent.ACTION_UP) go(if (dx < 0) 1 else -1) else page.animate().translationX(0f).alpha(1f).setDuration(200).start(); drag = false }
            }
            return true
        }
    }
}
