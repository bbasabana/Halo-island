package app.halo.home

import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.OverScroller
import app.halo.Halo
import app.halo.core.AppEntry
import app.halo.core.Category
import app.halo.ui.*

/** Surface dessinée qui défile verticalement ; base des dossiers et de la bibliothèque. */
abstract class ScrollCanvas(context: Context) : View(context) {
    protected val ink = Ink(context); protected val d = ink.d
    protected abstract val contentHeight: Float
    protected abstract fun content(c: Canvas, visible: RectF)
    protected abstract fun tap(x: Float, y: Float)
    protected open fun hold(x: Float, y: Float) {}
    private val roller = OverScroller(context); private val win = RectF()
    private val maxY get() = (contentHeight - height).coerceAtLeast(0f).toInt()
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { roller.forceFinished(true); return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { if (maxY > 0) parent?.requestDisallowInterceptTouchEvent(true); scrollTo(0, (scrollY + dy.toInt()).coerceIn(0, maxY)); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { roller.fling(0, scrollY, 0, -vy.toInt(), 0, 0, 0, maxY); postInvalidateOnAnimation(); return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean { tap(e.x, e.y + scrollY); performClick(); return true }
        override fun onLongPress(e: MotionEvent) { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); hold(e.x, e.y + scrollY) }
    })
    override fun computeScroll() { if (roller.computeScrollOffset()) { scrollTo(0, roller.currY); postInvalidateOnAnimation() } }
    override fun onDraw(c: Canvas) { win.set(0f, scrollY.toFloat(), width.toFloat(), (scrollY + height).toFloat()); content(c, win) }
    @Suppress("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent) = gestures.onTouchEvent(e)
}

/** Grille d'apps avec libellés. */
class AppGrid(context: Context, private val onOpen: (String, RectF) -> Unit, private val onHold: (String, RectF) -> Unit) : ScrollCanvas(context) {
    var apps: List<AppEntry> = emptyList(); set(v) { field = v; scrollTo(0, 0); invalidate() }
    private val cols = 4; val rowH = 96 * d; private val size = (58 * d).toInt()
    override val contentHeight get() = ((apps.size + cols - 1) / cols) * rowH + 16 * d
    private fun box(i: Int): RectF { val cw = width / cols.toFloat(); val x = cw * (i % cols + 0.5f); val y = i / cols * rowH + 8 * d; return RectF(x - size / 2f, y, x + size / 2f, y + size) }
    override fun content(c: Canvas, visible: RectF) = apps.forEachIndexed { i, a ->
        val b = box(i); if (b.bottom + 30 * d < visible.top || b.top > visible.bottom) return@forEachIndexed
        val bmp = Apps.icon(context, a.key, size) { invalidate() }
        if (bmp != null) { ink.paint.shader = null; ink.paint.color = Color.BLACK; c.drawBitmap(bmp, null, b, ink.paint) } else ink.round(c, b.left, b.top, b.right, b.bottom, b.width() * 0.235f, 0x26FFFFFF)
        ink.text(c, a.label, b.centerX(), b.bottom + 12 * d, 11.5f, Tint.WHITE, Fonts.medium, 1, width / cols - 6 * d)
    }
    private fun at(x: Float, y: Float): Int { val i = (y / rowH).toInt() * cols + (x / (width / cols.toFloat())).toInt(); return if (i in apps.indices) i else -1 }
    private fun onScreen(i: Int) = box(i).apply { offset(0f, -scrollY.toFloat()) }
    override fun tap(x: Float, y: Float) { val i = at(x, y); if (i >= 0) onOpen(apps[i].key, onScreen(i)) }
    override fun hold(x: Float, y: Float) { val i = at(x, y); if (i >= 0) onHold(apps[i].key, onScreen(i)) }
}

/** Bibliothèque : une tuile par thème, trois apps directes et le reste en un geste. */
class CategoryGrid(context: Context, private val onOpen: (String, RectF) -> Unit, private val onCategory: (Category, List<AppEntry>) -> Unit, private val onHold: (String, RectF) -> Unit) : ScrollCanvas(context) {
    private var groups: List<Pair<Category, List<AppEntry>>> = emptyList()
    fun set(apps: List<AppEntry>) { groups = apps.groupBy { it.category }.toSortedMap().map { it.key to it.value }; invalidate() }
    private val cols = 3; private val gap = 13 * d
    private val tile get() = (width - 32 * d - (cols - 1) * gap) / cols; private val rowH get() = tile + 32 * d
    override val contentHeight get() = ((groups.size + cols - 1) / cols) * rowH + 40 * d
    private fun box(i: Int): RectF { val x = 16 * d + (i % cols) * (tile + gap); val y = i / cols * rowH + 6 * d; return RectF(x, y, x + tile, y + tile) }
    private fun slot(b: RectF, i: Int): RectF { val g = tile * 0.09f; val s = (tile - 3 * g) / 2; val x = b.left + g + (i % 2) * (s + g); val y = b.top + g + (i / 2) * (s + g); return RectF(x, y, x + s, y + s) }
    private fun icon(c: Canvas, key: String, b: RectF) { Apps.icon(context, key, (44 * d).toInt()) { invalidate() }?.let { ink.paint.shader = null; ink.paint.color = Color.BLACK; c.drawBitmap(it, null, b, ink.paint) } }
    override fun content(c: Canvas, visible: RectF) = groups.forEachIndexed { i, (cat, l) ->
        val b = box(i); if (b.bottom + 30 * d < visible.top || b.top > visible.bottom) return@forEachIndexed
        ink.round(c, b.left, b.top, b.right, b.bottom, 24 * d, 0x33FFFFFF)
        l.take(3).forEachIndexed { n, a -> icon(c, a.key, slot(b, n).apply { inset(d, d) }) }
        if (l.size == 4) icon(c, l[3].key, slot(b, 3).apply { inset(d, d) })
        val q = slot(b, 3).apply { inset(d, d) }; val m = q.width() * 0.46f
        if (l.size > 4) l.drop(3).take(4).forEachIndexed { n, a -> val x = q.left + (n % 2) * (q.width() - m); val y = q.top + (n / 2) * (q.height() - m); icon(c, a.key, RectF(x, y, x + m, y + m)) }
        ink.text(c, cat.label, b.centerX(), b.bottom + 12 * d, 12f, Tint.WHITE, Fonts.medium, 1, tile + gap - 4 * d)
    }
    private inline fun at(x: Float, y: Float, f: (Category, List<AppEntry>, Int, RectF) -> Unit) = groups.forEachIndexed { i, (cat, l) -> val b = box(i); if (b.contains(x, y)) for (n in 0..3) { val s = slot(b, n); if (s.contains(x, y)) { s.offset(0f, -scrollY.toFloat()); f(cat, l, n, s) } } }
    private fun direct(l: List<AppEntry>) = if (l.size <= 4) l.size else 3
    override fun tap(x: Float, y: Float) = at(x, y) { cat, l, n, b -> if (n < direct(l)) onOpen(l[n].key, b) else onCategory(cat, l) }
    override fun hold(x: Float, y: Float) = at(x, y) { _, l, n, b -> if (n < direct(l)) onHold(l[n].key, b) }
}
