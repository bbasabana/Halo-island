package app.halo.home

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.*
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.ui.*
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Écran d'accueil : pages, dock, dossiers, glisser-déposer. Icônes et widgets Halo sont dessinés
 * directement ; seuls les widgets d'autres apps sont de vraies vues.
 */
class HomeView(context: Context) : ViewGroup(context) {
    interface Host {
        fun launch(key: String, box: RectF)
        fun openFolder(folder: FolderItem, box: RectF)
        fun menu(item: Item, inDock: Boolean, box: RectF)
        fun closeMenu()
        fun tapWidget(item: WidgetItem, box: RectF, x: Float, y: Float)
        fun onLibrary(progress: Float)
        fun search()
        fun changed(layout: HomeLayout)
        fun removed(item: Item)
        fun resized()
        fun editing(on: Boolean)
        /** Une fois par minute, tant que l'accueil est affiché. */
        fun tick()
    }

    var host: Host? = null
    var layout = HomeLayout(4, 6, listOf(emptyList()), emptyList())
        set(v) { field = v; nodes.keys.retainAll(v.pages.flatten().map { it.item.id }.toSet()); scroll.target = scroll.target.coerceIn(0f, v.pages.size.toFloat()); requestLayout(); invalidate() }
    var insetTop = 0; var insetBottom = 0
    var editing = false
        set(v) { if (field == v) return; field = v; host?.editing(v); invalidate() }
    var resumed = false
        set(v) { field = v; sense(); removeCallbacks(second); removeCallbacks(turn); if (v) { refreshWidgets(); second.run(); postDelayed(turn, TURN) } else slider.cancel() }
    /** Une fenêtre est ouverte par-dessus : rien ne bouge derrière. */
    var covered = false

    private val ink = Ink(context); private val d = ink.d
    private val painter = WidgetPainter(context, ink)
    private val scroll = Spring(0f, 260f, 0.92f, 0.0005f); private val press = Spring(1f, 600f, 0.6f, 0.001f); private val enter = Spring(1f, 130f, 0.82f, 0.001f)
    private val nodes = HashMap<String, RenderNode>()
    private val stale = HashSet<String>()
    private val tmp = RectF(); private val path = Path()
    private var last = 0L
    private var pressed: String? = null

    private val dockH get() = 88 * d
    private val dockTop get() = height - insetBottom - dockH - 6 * d
    private val gridTop get() = insetTop + 10 * d
    private val gridBottom get() = dockTop - 26 * d
    private val padX get() = 12 * d
    val cellW get() = (width - 2 * padX) / layout.cols
    val cellH get() = (gridBottom - gridTop) / layout.rows
    val iconPx get() = (minOf(60 * d, cellW * 0.74f, cellH * 0.64f) * Prefs.iconScale).coerceAtMost(minOf(cellW * 0.9f, cellH * 0.7f)).toInt().coerceAtLeast(24) / 2 * 2
    val page get() = scroll.target.roundToInt().coerceIn(0, layout.pages.lastIndex)

    init { painter.more.ready = { refreshWidgets() }; setWillNotDraw(false); clipChildren = false; isMotionEventSplittingEnabled = false }

    // --- Rafraîchissement ---

    private val second = object : Runnable {
        private var minute = -1
        override fun run() {
            if (!resumed) return
            val now = Calendar.getInstance(); val m = now[Calendar.MINUTE]
            if (m != minute) { minute = m; refreshWidgets(); host?.tick() }
            // La trotteuse ne tourne que si une horloge est à l'écran.
            val clocks = layout.pages.getOrNull(page).orEmpty().filter { (it.item as? WidgetItem)?.let { w -> w.type == WidgetType.CLOCK && ClockOpt.decode(w.opt).style <= 1 && w.opt.isNotEmpty() || w.type == WidgetType.CLOCK && w.opt.isEmpty() } == true }
            if (clocks.isNotEmpty() && scroll.atRest) { clocks.forEach { stale.add(it.item.id) }; invalidate() }
            postDelayed(this, if (clocks.isEmpty()) 60_000L - System.currentTimeMillis() % 60_000 + 20 else 1000L - System.currentTimeMillis() % 1000 + 5)
        }
    }

    // --- Actualité : un nouveau groupe d'articles glisse toutes les huit secondes ---

    /** Widgets de la page qui font défiler plusieurs vues. */
    private fun newsOnPage() = if (scroll.target > layout.pages.lastIndex) emptyList() else layout.pages.getOrNull(page).orEmpty().filter { (it.item as? WidgetItem)?.type in LIVE }
    private val turn: Runnable = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (!covered && !editing && scroll.atRest && Halo.thermal < 2 && !context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) turnNews()
            postDelayed(this, TURN)
        }
    }
    private val slider = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 620; interpolator = android.view.animation.PathInterpolator(0.3f, 0f, 0.1f, 1f)
        addUpdateListener { painter.more.slide = it.animatedValue as Float; newsOnPage().forEach { p -> stale.add(p.item.id) }; invalidate() }
        addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { painter.more.slide = 1f; refreshWidgets() } })
    }
    fun turnNews() { val n = newsOnPage(); if (n.isEmpty() || slider.isRunning || painter.more.held.isNotEmpty()) return; if (painter.more.next(n.map { widgetBox(it) to it.item as WidgetItem })) slider.start() }

    /** Actualité et sport passent aussi au doigt ; le reste de l'écran continue de changer de page. */
    private var turning: Placed? = null
    private var glide: android.animation.ValueAnimator? = null

    private fun grab() {
        val p = hold?.takeIf { !it.dock }?.placed ?: return; val w = p.item as? WidgetItem ?: return
        if (editing || w.type != WidgetType.NEWS && w.type != WidgetType.SPORT || abs(s0 - s0.roundToInt()) > 0.02f || !painter.more.many(w, widgetBox(p))) return
        if (slider.isRunning) slider.end()
        turning = p; painter.more.held = w.id; painter.more.hand = 0f; removeCallbacks(turn)
    }
    private fun pull(x: Float) { val p = turning ?: return; val gap = x - x0; painter.more.hand = ((gap - Math.signum(gap) * slop) / widgetBox(p).width()).coerceIn(-1f, 1f); stale.add(p.item.id); invalidate() }
    private fun release(vx: Float, cancel: Boolean) {
        val p = turning ?: return; turning = null; val from = painter.more.hand
        val to = when { cancel -> 0f; vx < -350 * d && from < 0 -> -1f; vx > 350 * d && from > 0 -> 1f; abs(from) > 0.34f -> Math.signum(from); else -> 0f }
        glide = android.animation.ValueAnimator.ofFloat(from, to).apply {
            duration = (120 + 260 * abs(to - from)).toLong(); interpolator = android.view.animation.PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
            addUpdateListener { painter.more.hand = it.animatedValue as Float; stale.add(p.item.id); invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { glide = null; painter.more.settle(-to.toInt()); stale.add(p.item.id); invalidate() } }); start()
        }
        if (to != 0f) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        // On vient de choisir : le défilement automatique attend plus longtemps.
        removeCallbacks(turn); if (resumed) postDelayed(turn, REST)
    }

    // --- Boussole : le capteur ne tourne que si elle est à l'écran ---

    val more get() = painter.more
    private var sensing = false
    private val needle = object : android.hardware.SensorEventListener {
        private val rot = FloatArray(9); private val dir = FloatArray(3); private var at = 0L
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val now = SystemClock.uptimeMillis(); if (now - at < 60) return
            android.hardware.SensorManager.getRotationMatrixFromVector(rot, e.values); android.hardware.SensorManager.getOrientation(rot, dir)
            val h = Math.toDegrees(dir[0].toDouble()).toFloat(); val gap = ((h - painter.more.heading + 540) % 360) - 180
            if (abs(gap) < 1.2f) return
            at = now; painter.more.heading += gap * 0.45f; compasses().forEach { stale.add(it.item.id) }; invalidate()
        }
    }
    private fun compasses() = layout.pages.getOrNull(page).orEmpty().filter { (it.item as? WidgetItem)?.type == WidgetType.COMPASS }
    private fun sense() {
        val want = resumed && Halo.thermal < 3 && compasses().isNotEmpty(); if (want == sensing) return
        val m = context.getSystemService(android.hardware.SensorManager::class.java); sensing = want
        if (want) m.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)?.let { m.registerListener(needle, it, android.hardware.SensorManager.SENSOR_DELAY_UI) } else m.unregisterListener(needle)
    }

    fun refreshWidgets() { stale.addAll(nodes.keys); invalidate() }
    fun home() { editing = false; scroll.target = 0f; kick() }
    fun showLibrary() { scroll.target = layout.pages.size.toFloat(); kick() }
    fun playEntrance() { enter.snap(0f); enter.target = 1f; kick() }
    fun goTo(p: Int) { scroll.target = p.toFloat().coerceIn(0f, layout.pages.size.toFloat()); kick() }
    private fun kick() { invalidate() }

    // --- Géométrie ---

    fun boxOf(p: Placed, out: RectF = RectF()): RectF = out.apply { val x = padX + p.col * cellW; val y = gridTop + p.row * cellH; set(x, y, x + p.w * cellW, y + p.h * cellH) }
    private fun widgetBox(p: Placed) = boxOf(p).apply { inset(7 * d, 7 * d) }
    private fun iconBox(cell: RectF, label: Boolean): RectF { val s = iconPx.toFloat(); val y = cell.centerY() - s / 2 - (if (label && Prefs.labels) 8 * d else 0f); return RectF(cell.centerX() - s / 2, y, cell.centerX() + s / 2, y + s) }
    private fun dockCell(i: Int, n: Int): RectF { val m = if (Prefs.dockStyle == 2) 0f else 14 * d; val w = (width - 2 * m - 16 * d) / n; val x = m + 8 * d + i * w; return RectF(x, dockTop, x + w, dockTop + dockH) }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        forEachHosted { v, p, _ -> val b = widgetBox(p); v.measure(MeasureSpec.makeMeasureSpec(b.width().toInt().coerceAtLeast(1), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(b.height().toInt().coerceAtLeast(1), MeasureSpec.EXACTLY)) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = forEachHosted { v, p, _ -> val x = widgetBox(p); v.layout(x.left.toInt(), x.top.toInt(), x.left.toInt() + v.measuredWidth, x.top.toInt() + v.measuredHeight) }

    private fun forEachHosted(f: (View, Placed, Int) -> Unit) {
        for (i in 0 until childCount) { val v = getChildAt(i); val id = v.tag as? String ?: continue; val (pg, p) = layout.find(id) ?: continue; f(v, p, pg) }
    }

    // --- Dessin ---

    override fun dispatchDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val dt = if (last == 0L) 0.008f else ((now - last) / 1000f).coerceIn(0.001f, 0.05f)
        var moving = scroll.step(dt); moving = press.step(dt) || moving; moving = enter.step(dt) || moving
        val s = scroll.value; val n = layout.pages.size; sense()
        val lib = if (drag != null) 0f else (s - (n - 1)).coerceIn(0f, 1f)
        host?.onLibrary(lib)
        moving = settle(dt) || moving
        val view = shown
        for (p in view.pages.indices) {
            val off = (p - s) * width; if (abs(off) >= width) continue
            c.save(); c.translate(off, 0f)
            // Légère profondeur pendant le défilement.
            val a = 1f - abs(p - s).coerceAtMost(1f) * 0.35f; val sc = 1f - abs(p - s).coerceAtMost(1f) * 0.06f
            c.scale(sc, sc, width / 2f, height / 2f)
            view.pages[p].forEach { if (drag?.item?.id != it.item.id) drawPlaced(c, it, a) }
            c.restore()
        }
        forEachHosted { v, p0, pg0 ->
            if (drag?.item?.id == v.tag) { val b = boxOf(p0); v.translationX = dx - b.centerX(); v.translationY = dy - b.centerY() - 14 * d; v.visibility = VISIBLE; v.alpha = 0.92f; return@forEachHosted }
            val (pg, p) = view.find(p0.item.id) ?: (pg0 to p0); val f = drift[p0.item.id]
            v.translationX = (pg - s) * width + (p.col - p0.col) * cellW + (f?.get(0) ?: 0f); v.translationY = (p.row - p0.row) * cellH + (f?.get(1) ?: 0f); v.visibility = if (abs(pg - s) < 1f) VISIBLE else INVISIBLE; v.alpha = 1f
        }
        super.dispatchDraw(c)
        if (editing && drag == null) layout.pages.getOrNull(page)?.forEach { if (it.item !is AppItem) { val f = drift[it.item.id]; c.save(); if (f != null) c.translate(f[0], f[1]); minus(c, boxOf(it)); if (it.item !is FolderItem) grip(c, it); c.restore() } }
        if (lib < 1f) { drawDots(c, s, n, 1f - lib); drawDock(c, 1f - lib) }
        drawDrag(c)
        last = if (moving || editing) now else 0
        if (moving || editing || drag != null) postInvalidateOnAnimation()
    }

    private fun entrance(c: Canvas, x: Float, y: Float): Float {
        val e = enter.value; if (e >= 0.999f && enter.atRest) return 1f
        val dist = hypot(x - width / 2f, y - height / 2f) / height; val k = lerp(1.35f + dist * 0.6f, 1f, e)
        c.scale(k, k, width / 2f, height / 2f); return e.coerceIn(0f, 1f)
    }

    private fun jiggle(c: Canvas, id: String, x: Float, y: Float, big: Boolean) { if (editing) c.rotate(sin(SystemClock.uptimeMillis() / 62f + id.hashCode() % 7) * (if (big) 0.5f else 1.5f), x, y) }

    private fun drawPlaced(c: Canvas, p: Placed, alpha: Float) {
        val cell = boxOf(p); val id = p.item.id
        c.save(); drift[id]?.let { c.translate(it[0], it[1]) }
        val a = alpha * entrance(c, cell.centerX(), cell.centerY())
        jiggle(c, id, cell.centerX(), cell.centerY(), p.w > 1)
        if (pressed == id) c.scale(press.value, press.value, cell.centerX(), cell.centerY())
        when (val i = p.item) {
            is AppItem -> drawApp(c, i.key, iconBox(cell, true), a, true)
            is FolderItem -> drawFolder(c, i, iconBox(cell, true), a)
            is WidgetItem -> drawWidget(c, i, widgetBox(p), a)
            is HostedItem -> {}
        }
        c.restore()
    }

    private fun drawWidget(c: Canvas, w: WidgetItem, b: RectF, a: Float) {
        val node = nodes.getOrPut(w.id) { stale.add(w.id); RenderNode(w.id) }
        val bw = b.width().toInt(); val bh = b.height().toInt(); if (bw <= 0 || bh <= 0) return
        if (!c.isHardwareAccelerated) { painter.draw(c, w.type, b, w.opt, w.id); return }
        if (stale.remove(w.id) || node.width != bw || node.height != bh || !node.hasDisplayList()) {
            node.setPosition(0, 0, bw, bh); node.setClipToBounds(false)
            val rc = node.beginRecording()
            try { tmp.set(0f, 0f, bw.toFloat(), bh.toFloat()); painter.draw(rc, w.type, RectF(tmp), w.opt, w.id) } finally { node.endRecording() }
        }
        node.alpha = a
        c.save(); c.translate(b.left, b.top); c.drawRenderNode(node); c.restore()
    }

    private fun drawApp(c: Canvas, key: String, b: RectF, a: Float, label: Boolean) {
        val bmp = Apps.icon(context, key, iconPx) { invalidate() }; val e = Apps.entry(key)
        if (bmp != null) { ink.paint.shader = null; ink.paint.color = Color.BLACK; ink.paint.alpha = (255 * a).toInt(); c.drawBitmap(bmp, null, b, ink.paint); ink.paint.alpha = 255 }
        else ink.round(c, b.left, b.top, b.right, b.bottom, b.width() * 0.235f, 0x26FFFFFF.fade(a))
        if (label && e != null) label(c, e.label, b, a)
        if (e != null && !editing) { val n = Halo.badge(e.pkg); if (n > 0) badge(c, b, n, a) }
    }

    private fun label(c: Canvas, s: String, b: RectF, a: Float) {
        if (!Prefs.labels) return
        ink.type.setShadowLayer(3 * d, 0f, d, Color.BLACK.fade(0.45f * a))
        ink.text(c, s, b.centerX(), b.bottom + 11 * d, 11.5f, Tint.WHITE.fade(a), Fonts.medium, 1, cellW - 6 * d)
        ink.type.clearShadowLayer()
    }

    private fun badge(c: Canvas, b: RectF, n: Int, a: Float) {
        val s = if (n > 99) "99+" else "$n"; val r = 9.5f * d; val w = maxOf(2 * r, ink.measure(s, 11.5f, Fonts.semibold) + 11 * d); val x = b.right + 4 * d - w / 2; val y = b.top + 2 * d
        ink.paint.shader = null; ink.paint.color = Tint.RED.fade(a); c.drawRoundRect(x - w / 2, y - r, x + w / 2, y + r, r, r, ink.paint)
        ink.text(c, s, x, y, 11.5f, Tint.WHITE.fade(a), Fonts.semibold, 1)
    }

    private fun drawFolder(c: Canvas, f: FolderItem, b: RectF, a: Float) {
        ink.round(c, b.left, b.top, b.right, b.bottom, b.width() * 0.235f, 0x4DFFFFFF.fade(a))
        val g = b.width() * 0.1f; val m = (b.width() - g * 2 - g * 0.55f * 2) / 3
        f.apps.take(9).forEachIndexed { i, k ->
            val x = b.left + g + i % 3 * (m + g * 0.55f); val y = b.top + g + i / 3 * (m + g * 0.55f)
            Apps.icon(context, k, iconPx) { invalidate() }?.let { ink.paint.shader = null; ink.paint.color = Color.BLACK; ink.paint.alpha = (255 * a).toInt(); tmp.set(x, y, x + m, y + m); c.drawBitmap(it, null, tmp, ink.paint); ink.paint.alpha = 255 }
        }
        label(c, Category.folder(f.name), b, a)
        val n = f.apps.sumOf { k -> Apps.entry(k)?.let { Halo.badge(it.pkg) } ?: 0 }; if (n > 0 && !editing) badge(c, b, n, a)
    }

    private fun minus(c: Canvas, cell: RectF) {
        val x = cell.left + 12 * d; val y = cell.top + 12 * d
        ink.circle(c, x, y, 11 * d, 0xFFD1D1D6.toInt()); ink.paint.color = Color.BLACK; c.drawRoundRect(x - 5 * d, y - d, x + 5 * d, y + d, d, d, ink.paint)
    }

    // --- Taille des widgets ---

    private var sizing: Placed? = null; private var sw = 0; private var sh = 0
    private fun gripAt(p: Placed) = boxOf(p).let { it.right - 13 * d to it.bottom - 13 * d }

    private fun grip(c: Canvas, p: Placed) {
        val s = sizing?.takeIf { it.item.id == p.item.id }
        if (s != null) { val b = widgetBox(s.copy(w = sw, h = sh)); ink.stroke.shader = null; ink.stroke.color = Tint.WHITE; ink.stroke.strokeWidth = 2.5f * d; Ink.squircle(path, b.left, b.top, b.right, b.bottom, 24 * d); ink.round(c, b.left, b.top, b.right, b.bottom, 24 * d, 0x33FFFFFF); Ink.squircle(path, b.left, b.top, b.right, b.bottom, 24 * d); c.drawPath(path, ink.stroke) }
        val (x, y) = gripAt(if (s != null) s.copy(w = sw, h = sh) else p)
        ink.circle(c, x, y, 13 * d, Tint.WHITE); c.save(); c.rotate(90f, x, y); ink.icon(c, R.drawable.ic_open_in_full, x, y, 15 * d, Color.BLACK); c.restore()
    }

    private fun startSizing(x: Float, y: Float): Boolean {
        if (!editing) return false
        val p = layout.pages.getOrNull(page)?.firstOrNull { it.item !is AppItem && it.item !is FolderItem && gripAt(it).let { (gx, gy) -> hypot(x - gx, y - gy) < 26 * d } } ?: return false
        sizing = p; sw = p.w; sh = p.h; return true
    }

    private fun size(x: Float, y: Float) {
        val p = sizing ?: return; val min = (p.item as? WidgetItem)?.type?.least ?: 1
        val w = ((x + 13 * d - padX) / cellW - p.col).roundToInt().coerceIn(minOf(min, layout.cols - p.col), layout.cols - p.col); val h = ((y + 13 * d - gridTop) / cellH - p.row).roundToInt().coerceIn(1, layout.rows - p.row)
        if (w != sw || h != sh) { sw = w; sh = h; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        invalidate()
    }

    private fun endSizing(cancel: Boolean) {
        val p = sizing ?: return; sizing = null; if (cancel) return
        val next = LayoutEditor.resize(layout, p.item.id, sw, sh)
        if (next != layout) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); shift(layout, next); layout = next; host?.changed(next); host?.resized() }
    }

    private fun drawDots(c: Canvas, s: Float, n: Int, a: Float) {
        val y = dockTop - 14 * d; val total = n + 1; val x0 = width / 2f - (total - 1) * 7 * d
        for (i in 0 until total) {
            val on = 1f - abs(i - s).coerceAtMost(1f); val x = x0 + i * 14 * d; val col = Tint.WHITE.fade((0.35f + 0.65f * on) * a)
            if (i == n) ink.icon(c, R.drawable.ic_search, x, y, 11 * d, col) else ink.circle(c, x, y, (2.7f + 0.8f * on) * d, col)
        }
    }

    private fun drawDock(c: Canvas, a: Float) {
        c.save(); val e = enter.value.coerceIn(0f, 1f); c.translate(0f, (1 - a) * dockH * 1.4f + (1 - e) * dockH)
        val l = 14 * d; val r = width - l; val b = dockTop + dockH; val rad = 30 * d
        when (Prefs.dockStyle) {
            0 -> { // Verre
                ink.round(c, l, dockTop, r, b, rad, 0x40FFFFFF)
                ink.stroke.shader = LinearGradient(0f, dockTop, 0f, b, 0x66FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP); ink.stroke.color = Color.WHITE; ink.stroke.strokeWidth = d
                Ink.squircle(path, l, dockTop, r, b, rad); c.drawPath(path, ink.stroke); ink.stroke.shader = null
            }
            1 -> ink.round(c, l, dockTop, r, b, dockH / 2, 0xD9101012.toInt()) // Nuit
            2 -> { ink.paint.shader = null; ink.paint.color = 0x4D000000; c.drawRect(0f, dockTop - 2 * d, width.toFloat(), height + dockH, ink.paint) } // Plein
            4 -> { ink.stroke.color = 0x99FFFFFF.toInt(); ink.stroke.strokeWidth = 1.4f * d; Ink.squircle(path, l, dockTop, r, b, rad); c.drawPath(path, ink.stroke) } // Contour
        }
        val n = layout.dock.size
        layout.dock.forEachIndexed { i, k ->
            if (drag?.item?.id == k) return@forEachIndexed
            val box = iconBox(dockCell(i, n), false); c.save(); jiggle(c, k, box.centerX(), box.centerY(), false)
            if (pressed == k) c.scale(press.value, press.value, box.centerX(), box.centerY())
            drawApp(c, k, box, a, false); c.restore()
        }
        c.restore()
    }

    // --- Glisser-déposer ---

    private var drag: Placed? = null
    private var dx = 0f; private var dy = 0f
    private val flip = Runnable { flipPage() }
    private var flipping = 0

    // Les autres s'écartent pendant qu'on déplace un widget, puis chacun glisse jusqu'à sa place.
    private var preview: HomeLayout? = null; private var spot: Triple<Int, Int, Int>? = null
    private val shown get() = preview ?: layout
    private val drift = HashMap<String, FloatArray>()

    private fun shift(from: HomeLayout, to: HomeLayout) = to.pages.forEachIndexed { pg, l ->
        val old = from.pages.getOrNull(pg).orEmpty().associateBy { it.item.id }
        l.forEach { p -> val o = old[p.item.id]; if (o != null && (o.col != p.col || o.row != p.row)) { val f = drift.getOrPut(p.item.id) { FloatArray(2) }; f[0] += (o.col - p.col) * cellW; f[1] += (o.row - p.row) * cellH } }
    }
    private fun settle(dt: Float): Boolean {
        if (drift.isEmpty()) return false
        val k = kotlin.math.exp(-13f * dt); val i = drift.values.iterator()
        while (i.hasNext()) { val f = i.next(); f[0] *= k; f[1] *= k; if (hypot(f[0], f[1]) < 0.5f) i.remove() }
        return true
    }
    private fun preview(l: HomeLayout?) { val old = shown; preview = l; shift(old, shown); invalidate() }
    private val makeRoom = Runnable { val p = drag; val t = spot; if (p != null && t != null) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); preview(LayoutEditor.move(layout, p.item, p.w, p.h, t.first, t.second, t.third)) } }
    private fun hover() {
        val p = drag ?: return; if (p.item is AppItem) return
        val (c, r) = cellAt(p); val t = if (dy < insetTop + 44 * d || dy > dockTop) null else Triple(scroll.target.roundToInt(), c.coerceIn(0, layout.cols - p.w), r.coerceIn(0, layout.rows - p.h))
        if (t == spot) return
        spot = t; removeCallbacks(makeRoom); if (t == null) preview(null) else postDelayed(makeRoom, 130)
    }

    private fun flipPage() {
        if (drag == null || flipping == 0) return
        scroll.target = (scroll.target.roundToInt() + flipping).coerceIn(0, layout.pages.size).toFloat()
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); hover(); invalidate(); postDelayed(flip, 700)
    }

    private fun drawDrag(c: Canvas) {
        val p = drag ?: return
        val on = dy < insetTop + 44 * d
        ink.round(c, width / 2f - 74 * d, insetTop + 4 * d, width / 2f + 74 * d, insetTop + 42 * d, 19 * d, if (on) Tint.RED else 0xCC1C1C1E.toInt())
        ink.text(c, tr("Retirer", "Remove"), width / 2f, insetTop + 23 * d, 14.5f, Tint.WHITE, Fonts.semibold, 1)
        if (!on && dy < dockTop) { val (col, row) = cellAt(p); boxOf(Placed(p.item, col.coerceIn(0, layout.cols - p.w), row.coerceIn(0, layout.rows - p.h), p.w, p.h), tmp); tmp.inset(5 * d, 5 * d); ink.round(c, tmp.left, tmp.top, tmp.right, tmp.bottom, 18 * d, 0x2EFFFFFF) }
        val b = boxOf(p); c.save(); c.translate(dx - b.centerX(), dy - b.centerY() - 14 * d); c.scale(1.12f, 1.12f, b.centerX(), b.centerY())
        when (val i = p.item) {
            is AppItem -> drawApp(c, i.key, iconBox(b, false), 0.92f, false); is FolderItem -> drawFolder(c, i, iconBox(b, false), 0.92f)
            is WidgetItem -> drawWidget(c, i, widgetBox(p), 0.9f); is HostedItem -> {}
        }
        c.restore()
    }

    private fun cellAt(p: Placed) = ((dx - padX - (p.w - 1) * cellW / 2) / cellW).let { Math.floor(it.toDouble()).toInt() } to ((dy - 14 * d - gridTop - (p.h - 1) * cellH / 2) / cellH).let { Math.floor(it.toDouble()).toInt() }

    private fun startDrag(p: Placed, x: Float, y: Float) { host?.closeMenu(); drag = p; dx = x; dy = y; pressed = null; editing = true; parent?.requestDisallowInterceptTouchEvent(true); invalidate() }

    private fun endDrag(cancel: Boolean) {
        val p = drag ?: return; drag = null; removeCallbacks(flip); flipping = 0; removeCallbacks(makeRoom); spot = null; val before = shown; preview = null
        if (!cancel) {
            val key = (p.item as? AppItem)?.key; val (col, row) = cellAt(p); val old = layout
            val next = when {
                dy < insetTop + 44 * d -> { host?.removed(p.item); LayoutEditor.remove(old, p.item.id) }
                dy > dockTop - 8 * d && key != null -> LayoutEditor.toDock(old, key, ((dx / width) * (old.dock.size + 1)).toInt())
                dy > dockTop -> old
                else -> LayoutEditor.drop(old, p.item, p.w, p.h, scroll.target.roundToInt(), col, row)
            }
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            if (next != old) { layout = next; host?.changed(next) }
        }
        shift(before, layout)
        // L'élément lâché part du doigt et rejoint sa case.
        layout.find(p.item.id)?.let { (pg, q) -> if (pg == scroll.target.roundToInt()) { val b = boxOf(q); drift[p.item.id] = floatArrayOf(dx - b.centerX(), dy - 14 * d - b.centerY()) } }
        scroll.target = scroll.target.coerceAtMost(layout.pages.lastIndex.toFloat()); invalidate()
    }

    // --- Toucher ---

    private class Target(val placed: Placed, val box: RectF, val dock: Boolean)
    private var x0 = 0f; private var y0 = 0f; private var s0 = 0f; private var axis = 0; private var hold: Target? = null; private var long = false; private var steal = false
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable {
        long = true; steal = true; press.target = 1f; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val t = hold
        if (t == null) editing = true else host?.menu(t.placed.item, t.dock, t.box)
        invalidate()
    }

    private fun target(x: Float, y: Float): Target? {
        if (y >= dockTop - 4 * d) {
            val n = layout.dock.size
            layout.dock.forEachIndexed { i, k -> val b = dockCell(i, n); if (b.contains(x, y)) return Target(Placed(AppItem(k), 0, 0), iconBox(b, false), true) }
            return null
        }
        val p = layout.pages.getOrNull(page)?.firstOrNull { boxOf(it, tmp).contains(x, y) } ?: return null
        return Target(p, if (p.item is AppItem || p.item is FolderItem) iconBox(boxOf(p), true) else widgetBox(p), false)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(e)
            MotionEvent.ACTION_MOVE -> { if (steal) return true; decide(e); return axis != 0 }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finish()
        }
        return editing && e.actionMasked == MotionEvent.ACTION_DOWN
    }

    private fun begin(e: MotionEvent) {
        glide?.end(); if (resumed) { removeCallbacks(turn); postDelayed(turn, TURN) }
        x0 = e.x; y0 = e.y; s0 = scroll.value; axis = 0; long = false; steal = false
        scroll.target = scroll.value.let { if (scroll.atRest) scroll.target else it }; scroll.velocity = 0f
        if (startSizing(e.x, e.y)) { hold = null; pressed = null; steal = true; long = true; return }
        hold = target(e.x, e.y); pressed = hold?.placed?.item?.id; press.target = 0.9f
        vt?.recycle(); vt = VelocityTracker.obtain().also { it.addMovement(e) }
        postDelayed(longPress, if (editing) 160 else 400); invalidate()
    }

    private fun decide(e: MotionEvent) {
        if (axis != 0 || long) return
        val ax = abs(e.x - x0); val ay = abs(e.y - y0)
        if (ax > slop || ay > slop) { axis = if (ax > ay) 1 else 2; removeCallbacks(longPress); press.target = 1f; if (axis == 1) grab() }
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        vt?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                if (sizing != null) { size(e.x, e.y); return true }
                if (drag != null) {
                    dx = e.x; dy = e.y
                    val f = if (dx < 22 * d) -1 else if (dx > width - 22 * d) 1 else 0
                    if (f != flipping) { flipping = f; removeCallbacks(flip); if (f != 0) postDelayed(flip, 450) }
                    hover(); invalidate(); return true
                }
                if (long) { val t = hold; if (t != null && hypot(e.x - x0, e.y - y0) > slop) startDrag(t.placed, e.x, e.y); return true }
                decide(e)
                if (turning != null) { pull(e.x); return true }
                if (axis == 1) {
                    var v = s0 - (e.x - x0) / width; val max = layout.pages.size.toFloat()
                    if (v < 0) v *= 0.3f else if (v > max) v = max + (v - max) * 0.3f
                    scroll.snap(v); invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val t = hold; vt?.computeCurrentVelocity(1000); val vx = vt?.xVelocity ?: 0f; val vy = vt?.yVelocity ?: 0f
                when {
                    sizing != null -> endSizing(false)
                    drag != null -> endDrag(false)
                    turning != null -> release(vx, false)
                    axis == 1 -> {
                        val from = s0.roundToInt(); val moved = scroll.value - s0
                        val to = when { vx < -400 * d / 2 -> from + 1; vx > 400 * d / 2 -> from - 1; abs(moved) > 0.4f -> scroll.value.roundToInt(); else -> from }
                        scroll.target = to.coerceIn(from - 1, from + 1).coerceIn(0, layout.pages.size).toFloat(); scroll.velocity = (-vx / width).coerceIn(-9f, 9f)
                    }
                    axis == 2 && !editing -> if (vy > 700 * d / 2 && e.y > y0) host?.search() else if (vy < -700 * d / 2) showLibrary()
                    !long && axis == 0 -> tap(t, e.x, e.y)
                }
                finish()
            }
            MotionEvent.ACTION_CANCEL -> { endSizing(true); endDrag(true); if (turning != null) release(0f, true) else if (axis == 1) scroll.target = s0.roundToInt().toFloat(); finish() }
        }
        return true
    }

    private fun finish() { removeCallbacks(longPress); press.target = 1f; if (scroll.target == scroll.value) scroll.target = scroll.target.roundToInt().toFloat().coerceIn(0f, layout.pages.size.toFloat()); vt?.recycle(); vt = null; invalidate() }

    private fun tap(t: Target?, x: Float, y: Float) {
        if (editing) {
            if (t == null) { editing = false; return }
            if (!t.dock && t.placed.item !is AppItem) { val b = boxOf(t.placed); if (x < b.left + 34 * d && y < b.top + 34 * d) { host?.removed(t.placed.item); layout = LayoutEditor.remove(layout, t.placed.item.id); host?.changed(layout) } }
            return
        }
        press.velocity = 3f
        when (val i = t?.placed?.item) {
            is AppItem -> host?.launch(i.key, t.box); is FolderItem -> host?.openFolder(i, t.box)
            is WidgetItem -> host?.tapWidget(i, t.box, x, y); else -> {}
        }
    }

    fun musicControls(b: RectF) = painter.controls(b)

    private companion object { val LIVE = setOf(WidgetType.NEWS, WidgetType.SPORT, WidgetType.WEATHER); const val TURN = 8000L; const val REST = 20_000L }
}
