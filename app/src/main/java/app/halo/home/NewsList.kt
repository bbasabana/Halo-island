package app.halo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.Feeds
import app.halo.core.News
import app.halo.core.NewsOpt
import app.halo.core.tr
import app.halo.ui.*
import app.halo.ui.Ui.dp

/**
 * Toute l'actualité reçue, la plus récente d'abord. Les pastilles du haut passent d'un média ou d'une
 * rubrique à l'autre. Seules les lignes visibles sont dessinées, et seules leurs photos sont chargées.
 */
@SuppressLint("ViewConstructor")
class NewsList(ctx: Context, zone: Int, height: Int, bottom: Int, private val open: (List<News>, News) -> Unit, refresh: () -> Unit, private val close: () -> Unit) : FrameLayout(ctx) {
    /** Filtre : une rubrique (« 1 » à « 3 »), un média par son nom, ou vide pour tout. */
    private var filter = when { zone in 1..3 -> "$zone"; zone == NewsOpt.STARS && Prefs.stars.size == 1 -> Feeds.name(Prefs.stars[0]); else -> "" }
    private var all: List<News> = emptyList(); private var shown: List<News> = emptyList()
    private val count = Ui.text(ctx, "", 13.5f, Tint.GREY, Fonts.medium); private val chips = LinearLayout(ctx); private val rows = Rows()
    private val panel: LinearLayout; private val changed: () -> Unit = { read(); rows.invalidate() }

    init {
        setBackgroundColor(0x66000000); setOnClickListener { close() }
        fun button(res: Int, name: String, run: () -> Unit) = Ui.icon(ctx, res, Color.WHITE).apply { background = Ui.shape(Tint.FILL, ctx.dp(19).toFloat()); val p = ctx.dp(9); setPadding(p, p, p, p); contentDescription = name; setOnClickListener { run() }; layoutParams = LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(38)).apply { marginStart = ctx.dp(10) } }
        panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.shape(0xF51C1C1E.toInt(), ctx.dp(32).toFloat()); clipToOutline = true; isClickable = true
            addView(View(ctx).apply { background = Ui.shape(0x4DFFFFFF, ctx.dp(3).toFloat()) }, LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ctx.dp(12) })
            addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dp(20), ctx.dp(10), ctx.dp(16), ctx.dp(12))
                addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(Ui.text(ctx, tr("Toute l'actualité", "All news"), 23f, Color.WHITE, Fonts.bold)); addView(count) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button(R.drawable.ic_refresh, tr("Actualiser", "Refresh"), refresh)); addView(button(R.drawable.ic_close, tr("Fermer", "Close"), close))
            })
            addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(ctx.dp(16), 0, ctx.dp(8), ctx.dp(10)); addView(chips) })
            addView(rows, LinearLayout.LayoutParams(-1, 0, 1f)); rows.foot = bottom
        }
        addView(panel, LayoutParams(-1, height, Gravity.BOTTOM)); read()
    }

    private fun read() {
        val list = rows.more.everything(0).sortedByDescending { it.time }; if (list == all && chips.childCount > 0) return
        all = list; if (filter.isNotEmpty() && all.none(::kept)) filter = ""; build(); pick()
    }
    private fun kept(n: News) = when (filter) { "" -> true; "1", "2", "3" -> "${Feeds.zone(n.source)}" == filter; else -> n.source == filter }
    private fun pick() { shown = all.filter(::kept); count.text = if (shown.size < 2) tr("${shown.size} article", "${shown.size} article") else tr("${shown.size} articles", "${shown.size} articles"); rows.set(shown) }

    /** Tout, les médias mis en avant, les rubriques, puis les autres médias. */
    private fun build() {
        chips.removeAllViews(); val lead = Prefs.stars.map(Feeds::name); val has = all.mapTo(LinkedHashSet()) { it.source }
        val zones = (1..3).filter { z -> all.any { Feeds.zone(it.source) == z } }.map { "$it" to Feeds.ZONES[it] }
        for ((key, name) in listOf("" to Feeds.ZONES[0]) + lead.filter { it in has }.map { it to it } + zones + has.filter { it !in lead }.map { it to it })
            chips.addView(Ui.chip(context, name, key == filter) { if (filter != key) { filter = key; build(); pick() } }.apply { (layoutParams as LinearLayout.LayoutParams).height = context.dp(38) })
    }

    fun enter() { panel.translationY = panel.layoutParams.height.toFloat(); panel.animate().translationY(0f).setDuration(380).setInterpolator(android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); Halo.watch(changed) }
    override fun onDetachedFromWindow() { Halo.unwatch(changed); super.onDetachedFromWindow() }

    /** Le premier article en grand, les autres en lignes. */
    private inner class Rows : ScrollCanvas(context) {
        val more = WidgetPainter(context, ink).more; var foot = 0; private var list: List<News> = emptyList(); private val clip = Path()
        private val hero = 226 * d; private val rowH = 90 * d
        override val contentHeight get() = if (list.isEmpty()) 0f else hero + 10 * d + (list.size - 1) * rowH + foot + 16 * d
        fun set(l: List<News>) { list = l; scrollTo(0, 0); invalidate() }
        private fun box(i: Int) = if (i == 0) RectF(16 * d, 0f, width - 16 * d, hero) else (hero + 10 * d + (i - 1) * rowH).let { RectF(0f, it, width.toFloat(), it + rowH) }
        override fun content(c: Canvas, visible: RectF) {
            if (list.isEmpty()) { ink.text(c, tr("Aucun article pour l'instant", "No articles yet"), width / 2f, 60 * d, 15f, Tint.GREY, Fonts.medium, 1); return }
            for (i in list.indices) {
                val b = box(i); if (b.bottom < visible.top) continue; if (b.top > visible.bottom) break
                if (i == 0) { c.save(); Ink.squircle(clip, b.left, b.top, b.right, b.bottom, 26 * d); c.clipPath(clip); more.hero(c, list[0], b, 0f, false); c.restore() } else more.line(c, list[i], b, 18 * d, width - 18 * d, i > 1)
            }
        }
        override fun tap(x: Float, y: Float) { list.indices.firstOrNull { box(it).contains(x, y) }?.let { open(list, list[it]) } }
    }
}
