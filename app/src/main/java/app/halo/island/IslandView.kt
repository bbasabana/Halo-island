package app.halo.island

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.text.StaticLayout
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import app.halo.Note
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.ui.*
import kotlin.math.abs
import kotlin.math.sin

/** Informations de lecture, tenues à jour par la source média. */
class MediaInfo(
    val playing: Boolean, val duration: Long, private val position: Long, private val at: Long, private val speed: Float,
    val seek: (Long) -> Unit, val prev: () -> Unit, val toggle: () -> Unit, val next: () -> Unit,
) {
    fun position(): Long = (if (playing) position + ((SystemClock.elapsedRealtime() - at) * speed).toLong() else position).coerceIn(0, duration.coerceAtLeast(0))
}

/**
 * Dessine l'island. Une seule vue, aucune hiérarchie : le GPU ne redessine que pendant un
 * mouvement, puis la vue s'endort jusqu'à la prochaine seconde utile.
 */
class IslandView(context: Context) : View(context) {
    /** Notification du panneau ; [tint] vient des couleurs de l'icône. */
    class Line(val title: String, val text: String, val art: Bitmap?, val from: String, val tint: Int, val action: IslandAction)
    /** Contenu du panneau ouvert : [tiles] deux par ligne, puis minuteurs et verrouillage. */
    class Hub(val title: String, val battery: Int, val charging: Boolean, val tiles: List<IslandAction>, val timers: List<IslandAction>, val lock: IslandAction, val seen: IslandAction, val lines: List<Line>, val count: Int)

    interface Host {
        fun onTap(state: IslandState, side: Boolean)
        fun onLongPress(state: IslandState)
        fun onSwipe(state: IslandState, dx: Int, dy: Int)
        fun onAction(event: IslandEvent?, action: IslandAction)
        fun onOutside()
        /** Taille maximale nécessaire (px) ; appelé avant d'agrandir et après s'être posé. */
        fun onBounds(widthPx: Int, heightPx: Int)
        fun hub(): Hub
        /** Notifications pas encore vues, la plus récente d'abord. */
        fun unread(): List<Note>
    }

    var host: Host? = null
    var geo = Geometry(360f, null, 24f)
        set(v) { field = v; state?.let { rebuild(it); snap() } }
    /** Millisecondes entre deux images d'ambiance ; 0 fige les animations permanentes. */
    var ambientMs = 66L
    var active = true
        set(v) { if (v && !field) pulseAt = 0; field = v; if (v) { last = 0; invalidate() } else removeCallbacks(wake) }
    var hidePill = false
        set(v) { field = v; state?.let { rebuild(it) }; invalidate() }
    var replying = false
        set(v) { field = v; state?.let { rebuild(it) } }
    /** Zone du champ de réponse, en px, relative à la vue. */
    val replyBox = RectF()

    private val ink = Ink(context)
    private val d = ink.d
    private val w = Spring(80f, 420f, 0.74f); private val h = Spring(28f, 460f, 0.8f); private val r = Spring(14f, 460f, 0.95f)
    private val bubble = Spring(0f, 330f, 0.72f, 0.002f); private val press = Spring(1f, 700f, 0.62f, 0.0005f)
    private val drag = Spring(0f, 500f, 0.7f); private val shift = Spring(0f, 360f, 0.85f); private val shown = Spring(1f, 300f, 0.9f, 0.002f)
    private val springs = arrayOf(w, h, r, bubble, press, drag, shift, shown)

    private class Scene(val s: IslandState, val w: Float, val h: Float, val r: Float, val body: StaticLayout?, val hub: Hub?)
    private class Hit(val box: RectF, val action: IslandAction?, val seek: ((Float) -> Unit)? = null)

    private var state: IslandState? = null
    private var cur: Scene? = null
    private var old: Scene? = null
    private var sideEvent: IslandEvent? = null
    private var mix = 1f
    private var born = 0L
    private var last = 0L
    private var reported = 0
    private val hits = ArrayList<Hit>()
    private val body = Path(); private val neck = Path(); private val layer = RectF(); private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x1FFFFFFF; strokeWidth = d * 0.6f }
    private var glowKey = 0
    private var newestKey: String? = null; private var pending = 0; private var apps: List<Note> = emptyList()
    private var pulseAt = 0L
    private val aura = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }; private val spin = Matrix()
    private val auraColors = SweepGradient(0f, 0f, intArrayOf(0xFF40C8E0.toInt(), 0xFF7D7AFF.toInt(), 0xFFFF6FAE.toInt(), 0xFFFFB35C.toInt(), 0xFF40C8E0.toInt()), null)
    private val wake = Runnable { invalidate() }

    fun show(s: IslandState) {
        val prev = state
        state = s
        val same = prev != null && prev.mode == s.mode && prev.main?.key == s.main?.key && prev.main?.kind == s.main?.kind
        val before = cur
        val fresh = host?.unread().orEmpty(); val newest = fresh.firstOrNull()?.let { it.key + it.time }
        // Une nouvelle notification fait rebondir sa petite icône.
        if (newest != null && newest != newestKey) pulseAt = 0
        newestKey = newest; pending = fresh.size; apps = fresh.perApp(2)
        rebuild(s)
        if (!same) {
            old = before; mix = 0f; born = SystemClock.uptimeMillis(); replying = false
            contentDescription = listOfNotNull(s.main?.title, s.main?.text).joinToString(", ").ifEmpty { "Island" }
        }
        if (prev == null) snap()
        invalidate()
    }

    private fun snap() { cur?.let { w.snap(it.w); h.snap(it.h); r.snap(it.r) }; report(true); invalidate() }

    private fun slim(k: Kind) = k == Kind.LOCK || k == Kind.UNLOCK || k == Kind.RINGER || k == Kind.FOCUS || k == Kind.NETWORK || k == Kind.VOLUME
    private fun timed(e: IslandEvent) = e.clockBase > 0

    private fun rebuild(s: IslandState) {
        val e = s.main; var layout: StaticLayout? = null; var hub: Hub? = null
        val textW = ((geo.expandedW - 40) * d).toInt()
        val (tw, th, tr) = when (s.mode) {
            Mode.IDLE -> Triple(geo.idleW + (apps.size - 1).coerceAtLeast(0) * 12f, geo.pillH, geo.pillH / 2)
            Mode.COMPACT -> Triple(geo.compactW(timed(e!!) || e.kind == Kind.NAVIGATION, s.side != null), geo.pillH, geo.pillH / 2)
            Mode.BANNER -> if (slim(e!!.kind)) {
                val side = maxOf(geo.pillH * 0.9f, if (e.kind == Kind.VOLUME) 64f else ink.measure(e.title, 12.5f, Fonts.semibold) / d + 22f)
                Triple((side * 2 + geo.pillH + 6).coerceAtMost(geo.bannerW), geo.pillH + 2, geo.pillH / 2 + 1)
            } else if (e.kind == Kind.CHARGING) (geo.bannerH + 22f).let { Triple(geo.bannerW, it, minOf(it / 2, 46f)) }
            else Triple(geo.bannerW, geo.bannerH, minOf(geo.bannerH / 2, 40f))
            Mode.EXPANDED -> {
                e!!
                val top = geo.contentTop
                val height = when {
                    e.kind == Kind.MEDIA -> top + 158f
                    timed(e) || e.kind == Kind.CALL_ACTIVE || e.kind == Kind.CALL_INCOMING -> top + 58f + (if (e.actions.isEmpty()) 14f else 70f)
                    e.progress >= 0 && e.kind != Kind.TRANSFER -> top + 78f + (if (e.actions.isEmpty()) 0f else 54f)
                    else -> {
                        if (e.text.isNotEmpty()) layout = ink.layout(e.text, 15f, textW, 6, 0xFFE5E5EA.toInt())
                        top + 48f + (layout?.let { it.height / d + 13 } ?: 0f) + (if (e.progress >= 0) 20f else 0f) + (if (e.actions.isEmpty() && !replying) 10f else 56f)
                    }
                }
                Triple(geo.expandedW, height, 42f)
            }
            Mode.HUB -> { hub = host?.hub(); val n = hub?.lines?.size ?: 0; Triple(geo.expandedW, geo.contentTop + 42f + (if (n == 0) 0f else 38f + n * (NOTE + 6f) + 8f) + (((hub?.tiles?.size ?: 0) + 1) / 2) * (TILE + 8f) + TILE + 14f, 42f) }
        }
        cur = Scene(s, tw * d, th * d, tr * d, layout, hub)
        w.target = tw * d; h.target = th * d; r.target = tr * d
        shown.target = if (hidePill && s.mode == Mode.IDLE) 0f else 1f
        val side = s.side?.takeIf { s.mode == Mode.COMPACT }
        if (side != null) sideEvent = side
        bubble.target = if (side != null) 1f else 0f
        shift.target = if (side != null) geo.sideShift * d else 0f
        // Grandir doit être nerveux, se refermer plus posé.
        if (w.target > w.value) { w.stiffness = 400f; w.damping = 0.74f; h.damping = 0.78f } else { w.stiffness = 340f; w.damping = 0.84f; h.damping = 0.88f }
        report(false)
    }

    private fun report(settled: Boolean) {
        val c = cur ?: return
        val bub = if (bubble.target > 0 || !settled && bubble.value > 0) 2 * (geo.pillH + 8) * d else 0f
        val (mw, mh) = if (settled) c.w to c.h else maxOf(c.w, w.value) to maxOf(c.h, h.value)
        // 9 % de marge : place pour le rebond du ressort.
        val pw = (mw * 1.09f + bub + 8 * d).toInt(); val ph = (geo.top * d + mh * 1.09f + 6 * d).toInt()
        val hash = pw * 31 + ph
        if (hash != reported) { reported = hash; host?.onBounds(pw, ph) }
    }

    override fun onDraw(c: Canvas) {
        val scene = cur ?: return
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.008f else ((now - last) / 1000f).coerceIn(0.001f, 0.05f)
        last = now
        if (scene.s.mode == Mode.IDLE && ambientMs > 0 && now - pulseAt >= PULSE_EVERY) { pulseAt = now; w.velocity += 70 * d }
        var moving = false
        for (s in springs) if (s.step(dt)) moving = true
        if (mix < 1f) { mix = ((now - born) / 260f).coerceAtMost(1f); moving = true } else old = null

        val cx = width / 2f + drag.value + shift.value; val top = geo.top * d
        val alpha = shown.value.coerceIn(0f, 1f)
        if (alpha > 0.01f) {
            c.save()
            val sc = press.value * lerp(0.6f, 1f, alpha)
            c.scale(sc, sc, cx, top + geo.pillH * d / 2)
            drawShape(c, scene, cx, top, alpha)
            c.restore()
        }
        if (moving) postInvalidateOnAnimation()
        else { last = 0; report(true); schedule(scene) }
    }

    /** Prochain réveil utile : seconde suivante, barre de musique, ou jamais. */
    private fun schedule(scene: Scene) {
        removeCallbacks(wake)
        if (!active) return
        val shownEvents = listOfNotNull(scene.s.main, scene.s.side)
        val e = scene.s.main
        val bars = shownEvents.any { (it.payload as? MediaInfo)?.playing == true } || shownEvents.any { it.kind == Kind.RECORDING }
        val lively = scene.s.mode == Mode.BANNER && e != null && (e.kind == Kind.LOCK || e.kind == Kind.UNLOCK || e.kind == Kind.CHARGING || e.kind == Kind.CALL_INCOMING || e.kind == Kind.ALARM || e.kind == Kind.BLUETOOTH)
        when {
            // Au repos : un souffle de temps en temps, et rien entre deux.
            scene.s.mode == Mode.IDLE -> if (ambientMs > 0 && !hidePill) { val t = SystemClock.uptimeMillis() - pulseAt; postDelayed(wake, if (t < PULSE_MS) 16 else PULSE_EVERY - t) }
            lively && SystemClock.uptimeMillis() - born < (if (e!!.kind == Kind.CHARGING && ambientMs > 0) e.kind.ttl + 400 else 1600) -> postInvalidateOnAnimation()
            (bars || lively) && ambientMs > 0 && scene.s.mode != Mode.HUB -> postDelayed(wake, ambientMs)
            shownEvents.any { timed(it) && !it.paused } || scene.s.mode == Mode.EXPANDED && bars -> postDelayed(wake, 1000 - System.currentTimeMillis() % 1000 + 4)
        }
    }

    private fun drawShape(c: Canvas, scene: Scene, cx: Float, top: Float, alpha: Float) {
        val bw = w.value.coerceAtLeast(4f); val bh = h.value.coerceAtLeast(4f)
        val l = cx - bw / 2
        val big = ((bh / d - geo.pillH) / 40f).coerceIn(0f, 1f)

        if (bubble.value > 0.01f) drawBubble(c, l + bw, top, alpha)

        Ink.squircle(body, l, top, l + bw, top + bh, r.value)
        ink.paint.shader = null; ink.paint.color = Color.BLACK.fade(alpha)
        c.drawPath(body, ink.paint)
        // Liseré gris à peine visible : sans lui, l'island disparaît sur un fond noir.
        edge.alpha = (lerp(44f, 31f, big) * alpha).toInt(); c.drawPath(body, edge)

        val ev = scene.s.main
        if (big > 0 && ev != null && scene.s.mode != Mode.HUB && ev.kind != Kind.CHARGING) halo(c, cx, top, bw, bh, tint(ev), big)
        c.save(); c.clipPath(body)
        hits.clear()
        old?.let { if (mix < 0.5f) content(c, it, cx, top, bw, bh, 1f - mix * 2f, false) }
        val a = if (old == null) 1f else ((mix - 0.25f) / 0.75f).coerceIn(0f, 1f)
        if (a > 0f) content(c, scene, cx, top, bw, bh, a, true)
        c.restore()
    }

    private fun tint(e: IslandEvent) = if (e.accent != 0) e.accent else Tint.of(e.kind)

    /** Lueur discrète de la couleur de l'activité, en bas de la carte. */
    private fun halo(c: Canvas, cx: Float, top: Float, bw: Float, bh: Float, color: Int, k: Float) {
        if (color == Tint.WHITE) return
        val key = color * 31 + bw.toInt() / 8 * 7 + bh.toInt() / 8
        if (key != glowKey) {
            glowKey = key
            glow.shader = RadialGradient(cx, top + bh * 1.25f, bw * 0.62f, color.fade(0.30f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        glow.alpha = (255 * k).toInt()
        c.drawPath(body, glow)
    }

    /** Deuxième activité : une goutte qui se détache de l'island. */
    private fun drawBubble(c: Canvas, right: Float, top: Float, alpha: Float) {
        val p = bubble.value; val s = geo.pillH * d; val rad = s / 2 * lerp(0.7f, 1f, p.coerceIn(0f, 1f))
        val bx = lerp(right - rad, right + 4 * d + rad, p); val cy = top + s / 2
        val gap = bx - rad - right
        ink.paint.shader = null; ink.paint.color = Color.BLACK.fade(alpha)
        if (gap < 5 * d && p < 0.97f) {
            val t = (1f - (gap / (5 * d)).coerceIn(0f, 1f)) * minOf(s, h.value) * 0.3f
            neck.rewind(); neck.moveTo(right - s * 0.4f, cy - t * 1.25f); neck.quadTo((right + bx - rad) / 2, cy - t * 0.55f, bx, cy - t * 1.25f)
            neck.lineTo(bx, cy + t * 1.25f); neck.quadTo((right + bx - rad) / 2, cy + t * 0.55f, right - s * 0.4f, cy + t * 1.25f); neck.close()
            c.drawPath(neck, ink.paint)
        }
        c.drawCircle(bx, cy, rad, ink.paint)
        val e = sideEvent ?: return
        val a = ((p - 0.45f) / 0.5f).coerceIn(0f, 1f) * alpha
        if (a <= 0f) return
        when {
            (e.kind == Kind.MEDIA || e.kind == Kind.NOTIFICATION) && e.art is Bitmap -> ink.image(c, e.art, bx - rad * 0.62f, cy - rad * 0.62f, bx + rad * 0.62f, cy + rad * 0.62f, rad * 0.62f, (255 * a).toInt())
            e.progress >= 0 -> ink.ring(c, bx, cy, rad * 0.56f, 2.6f * d, e.progress, tint(e).fade(a), Tint.TRACK.fade(a))
            else -> ink.icon(c, kindIcon(e.kind), bx, cy, s * 0.52f, tint(e).fade(a))
        }
    }

    private fun content(c: Canvas, s: Scene, cx: Float, top: Float, bw: Float, bh: Float, a: Float, live: Boolean) {
        val layered = a < 0.995f
        layer.set(cx - bw / 2, top, cx + bw / 2, top + bh)
        val save = if (layered) c.saveLayerAlpha(layer, (255 * a).toInt()) else c.save()
        // Le contenu grandit avec la forme, comme s'il y était collé.
        val k = lerp(0.88f, 1f, a) * (bw / s.w).coerceIn(0.7f, 1.06f)
        c.translate(cx, top); c.scale(k, k)
        val e = s.s.main
        when (s.s.mode) {
            Mode.COMPACT -> compact(c, e!!, s.w, s.h)
            Mode.BANNER -> if (slim(e!!.kind)) slimBanner(c, e, s.w, s.h) else banner(c, e, s.w, s.h, live)
            Mode.EXPANDED -> expanded(c, s, e!!, live)
            Mode.HUB -> hub(c, s, live)
            Mode.IDLE -> idle(c, s.w, s.h)
        }
        c.restoreToCount(save)
    }

    // --- Contenus. Repère : x centré sur 0, y depuis le haut de l'island, en px. ---

    /** Au repos : un anneau coloré qui tourne par moments, et la batterie. */
    private fun idle(c: Canvas, w: Float, h: Float) {
        val cy = h / 2; val lx = -w / 2 + h * 0.52f; val rx = w / 2 - h * 0.52f; val r = h * 0.2f
        val k = ((SystemClock.uptimeMillis() - pulseAt) / PULSE_MS.toFloat()).coerceIn(0f, 1f); val beat = sin(k * Math.PI.toFloat())
        if (apps.isNotEmpty()) { waiting(c, lx, rx, cy, h, beat); return }
        val theme = Prefs.motif
        if (theme > 0) {
            val g = h * 0.27f * (1f + 0.1f * beat); val m = app.halo.Halo
            Motif.network(c, ink, lx + h * 0.12f, cy, g, m.signal, theme); Motif.battery(c, ink, rx - h * (if (theme == 1) 0.2f else 0.1f), cy, g, m.battery, m.plugged, theme); return
        }
        spin.setRotate(420f * ease(k)); auraColors.setLocalMatrix(spin); aura.shader = auraColors
        c.save(); c.translate(lx, cy)
        aura.strokeWidth = h * 0.16f; aura.alpha = (70 * beat).toInt(); c.drawCircle(0f, 0f, r * (1f + 0.45f * beat), aura)
        aura.strokeWidth = h * 0.085f; aura.alpha = 255; c.drawCircle(0f, 0f, r * (1f + 0.12f * beat), aura)
        c.restore()
        val b = app.halo.Halo.battery; val color = if (app.halo.Halo.plugged || b > 20) Tint.GREEN else Tint.RED
        ink.ring(c, rx, cy, r, h * 0.085f, b / 100f, color)
        if (app.halo.Halo.plugged) ink.icon(c, R.drawable.ic_bolt, rx, cy, r * 1.5f, color)
    }

    /** Il reste des notifications à voir : l'icône de chaque app, et combien il y en a. */
    private fun waiting(c: Canvas, lx: Float, rx: Float, cy: Float, h: Float, beat: Float) {
        val q = h * 0.33f; val hop = -beat * h * 0.1f
        for (i in apps.indices.reversed()) {
            val x = lx + i * h * 0.42f; val s = q * (if (i == 0) 1f + 0.12f * beat else 1f); val y = cy + if (i == 0) hop else 0f; val b = apps[i].icon
            if (apps.size > 1) ink.round(c, x - s - 1.5f * d, y - s - 1.5f * d, x + s + 1.5f * d, y + s + 1.5f * d, s * 0.62f, Color.BLACK)
            if (b != null) ink.image(c, b, x - s, y - s, x + s, y + s, s * 0.5f) else ink.icon(c, R.drawable.ic_notifications, x, y, 2 * s, Tint.WHITE)
        }
        val t = if (pending > 99) "99+" else "$pending"; val fs = h / d * 0.36f; val r = h * 0.27f; val w = maxOf(2 * r, ink.measure(t, fs, Fonts.bold) + h * 0.3f); val right = rx + h * 0.24f
        ink.round(c, right - w, cy - r, right, cy + r, r, Tint.RED); ink.text(c, t, right - w / 2, cy, fs, Tint.WHITE, Fonts.bold, 1)
    }

    private fun compact(c: Canvas, e: IslandEvent, w: Float, h: Float) {
        val cy = h / 2; val pad = h * 0.5f; val color = tint(e)
        val lx = -w / 2 + pad + h * 0.06f; val rx = w / 2 - pad * 0.72f
        when {
            e.kind == Kind.RECORDING -> ink.circle(c, lx, cy, h * 0.17f * (1f + 0.14f * sin(SystemClock.uptimeMillis() / 420f)), Tint.RED)
            e.art is Bitmap && (e.kind == Kind.MEDIA || e.kind == Kind.NAVIGATION || e.kind == Kind.TRANSFER) -> { val q = h * 0.34f; ink.image(c, e.art, lx - q, cy - q, lx + q, cy + q, h * 0.16f) }
            else -> ink.icon(c, kindIcon(e.kind), lx, cy, h * 0.6f, color)
        }
        when {
            e.kind == Kind.MEDIA -> bars(c, rx - h * 0.24f, cy, h * 0.5f, color, (e.payload as? MediaInfo)?.playing == true)
            timed(e) -> ink.text(c, formatClock(e.elapsed(System.currentTimeMillis())), rx, cy, h / d * 0.42f, color, Fonts.semibold, 2, w / 2 - h * 0.7f)
            e.progress >= 0 -> ink.ring(c, rx - h * 0.2f, cy, h * 0.22f, 2.6f * d, e.progress, color)
            e.kind == Kind.NAVIGATION -> ink.text(c, e.title, rx, cy, h / d * 0.4f, Tint.WHITE, Fonts.semibold, 2, w / 2 - h * 0.7f)
            e.kind == Kind.CALL_INCOMING || e.kind == Kind.ALARM -> ink.circle(c, rx - h * 0.12f, cy, h * 0.12f, color)
        }
    }

    /** Barres sonores : cinq sinusoïdes déphasées, figées en pause. */
    private fun bars(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, playing: Boolean) {
        val t = SystemClock.uptimeMillis() / 1000f; val bw = size * 0.115f; val step = size * 0.215f
        ink.paint.shader = null; ink.paint.color = color
        for (i in 0 until 5) {
            val v = if (playing) 0.3f + 0.7f * abs(sin(t * (3.1f + i * 0.83f) + i * 1.7f) * sin(t * 1.9f + i * 2.3f)) else 0.16f
            val x = cx + (i - 2) * step; val hh = size * 0.46f * v
            c.drawRoundRect(x - bw / 2, cy - hh, x + bw / 2, cy + hh, bw, bw, ink.paint)
        }
    }

    private fun slimBanner(c: Canvas, e: IslandEvent, w: Float, h: Float) {
        val cy = h / 2; val color = tint(e); val lx = -w / 2 + h * 0.6f; val rx = w / 2 - h * 0.42f
        val t = (SystemClock.uptimeMillis() - born) / 1000f
        when (e.kind) {
            Kind.UNLOCK -> {
                ink.lock(c, lx, cy, h * 0.62f, Tint.WHITE, ease((t - 0.18f) / 0.3f))
                val k = ease((t - 0.35f) / 0.35f)
                if (k > 0) { ink.stroke.color = Tint.GREEN; ink.stroke.strokeWidth = 2.4f * d; ink.stroke.shader = null; check(c, rx - h * 0.18f, cy, h * 0.2f, k) }
            }
            Kind.LOCK -> { val shake = if (t in 0.15f..0.6f) sin(t * 42f) * (0.6f - t) * 6 * d else 0f; ink.lock(c, lx + shake, cy, h * 0.62f, Tint.WHITE, 1f - ease(t / 0.22f)) }
            Kind.VOLUME -> { ink.icon(c, if (e.progress <= 0f) R.drawable.ic_volume_off else R.drawable.ic_volume_up, lx, cy, h * 0.6f, Tint.WHITE); ink.bar(c, rx - 48 * d, rx, cy, 5 * d, e.progress, Tint.WHITE) }
            else -> {
                val icon = (e.payload as? Int) ?: kindIcon(e.kind)
                val wob = if (e.kind == Kind.RINGER && t < 0.7f) sin(t * 34f) * (0.7f - t) * 26f else 0f
                c.save(); c.rotate(wob, lx, cy - h * 0.2f); ink.icon(c, icon, lx, cy, h * 0.6f, color); c.restore()
                ink.text(c, e.title, rx, cy, 12.5f, color, Fonts.semibold, 2, w / 2 - h * 0.5f)
            }
        }
    }

    private fun ease(x: Float): Float { val v = x.coerceIn(0f, 1f); return 1 - (1 - v) * (1 - v) * (1 - v) }

    private fun check(c: Canvas, x: Float, y: Float, s: Float, k: Float) {
        val a = (k / 0.4f).coerceAtMost(1f); val b = ((k - 0.4f) / 0.6f).coerceIn(0f, 1f)
        c.drawLine(x - s, y, x - s + s * 0.7f * a, y + s * 0.7f * a, ink.stroke)
        if (b > 0) c.drawLine(x - s * 0.3f, y + s * 0.7f, x - s * 0.3f + s * 1.3f * b, y + s * 0.7f - s * 1.4f * b, ink.stroke)
    }

    private fun badge(c: Canvas, e: IslandEvent, x: Float, cy: Float, s: Float) {
        val color = tint(e)
        if (e.art is Bitmap) {
            val q = s / 2; val avatar = e.kind == Kind.MESSAGE || e.kind == Kind.CALL_INCOMING || e.kind == Kind.CALL_ACTIVE
            ink.image(c, e.art, x - q, cy - q, x + q, cy + q, if (avatar) q else s * 0.27f)
            // Pastille de l'app d'origine sur l'avatar.
            if (e.payload is Bitmap) { val m = s * 0.2f; ink.circle(c, x + q * 0.78f, cy + q * 0.78f, m * 1.2f, Color.BLACK); ink.image(c, e.payload, x + q * 0.78f - m, cy + q * 0.78f - m, x + q * 0.78f + m, cy + q * 0.78f + m, m) }
        } else {
            ink.circle(c, x, cy, s / 2, (if (color == Tint.WHITE) Tint.GREY else color).fade(0.22f))
            ink.icon(c, (e.payload as? Int) ?: kindIcon(e.kind), x, cy, s * 0.56f, color)
        }
    }

    private fun banner(c: Canvas, e: IslandEvent, w: Float, h: Float, live: Boolean) {
        if (e.kind == Kind.CHARGING) { val m = Prefs.motif; ChargeArt.draw(c, ink, w, h, geo.cameraBottom * d, (SystemClock.uptimeMillis() - born) / 1000f, e.progress.coerceAtLeast(0f), e.text, Prefs.chargeStyle, Motif.accent(m)); return }
        val cy = h / 2 + geo.cameraBottom * d * 0.2f; val s = 44 * d; val t = (SystemClock.uptimeMillis() - born) / 1000f
        val lx = -w / 2 + 18 * d + s / 2
        val pulse = if ((e.kind == Kind.CALL_INCOMING || e.kind == Kind.ALARM || e.kind == Kind.BLUETOOTH) && t > 0.25f) 1f + 0.05f * sin(t * 6f) else 1f
        c.save(); c.scale(pulse, pulse, lx, cy); badge(c, e, lx, cy, s); c.restore()
        var right = w / 2 - 18 * d
        when {
            e.progress >= 0 -> {
                val rr = 20 * d; right -= rr
                ink.ring(c, right, cy, rr, 4 * d, e.progress * ease((t - 0.1f) / 0.8f), tint(e), tint(e).fade(0.2f))
                ink.text(c, "${(e.progress * 100).toInt()}", right, cy, 14f, Tint.WHITE, Fonts.bold, 1)
                right -= rr + 12 * d
            }
            e.kind == Kind.CODE -> e.actions.firstOrNull()?.let { a ->
                val bw = ink.measure(a.label, 14f, Fonts.semibold) + 28 * d
                pill(c, a, right - bw, cy - 18 * d, right, cy + 18 * d, live, Tint.BLUE, Tint.WHITE); right -= bw + 12 * d
            }
            e.kind == Kind.CALL_INCOMING || e.kind == Kind.ALARM -> {
                for (a in e.actions.sortedByDescending { it.role == Role.POSITIVE }.take(2)) { round(c, a, right - 22 * d, cy, 22 * d, live); right -= 54 * d }
                right -= 2 * d
            }
        }
        val x = lx + s / 2 + 12 * d; val max = right - x
        if (e.text.isEmpty()) ink.text(c, e.title, x, cy, 16f, Tint.WHITE, Fonts.semibold, 0, max)
        else {
            // Appel, comme sur iPhone : petite ligne grise au-dessus du nom.
            val over = e.kind == Kind.CALL_INCOMING
            ink.text(c, if (over) e.text else e.title, x, cy - 10 * d, if (over) 13f else 15.5f, if (over) Tint.GREY else Tint.WHITE, if (over) Fonts.regular else Fonts.semibold, 0, max)
            ink.text(c, if (over) e.title else e.text, x, cy + 10 * d, if (over) 17f else 13.5f, if (over) Tint.WHITE else 0xFFAEAEB2.toInt(), if (over) Fonts.semibold else Fonts.regular, 0, max)
        }
    }

    private fun pill(c: Canvas, a: IslandAction, l: Float, t: Float, r: Float, b: Float, live: Boolean, fill: Int, ink2: Int) {
        ink.round(c, l, t, r, b, (b - t) / 2, fill)
        ink.text(c, a.label, (l + r) / 2, (t + b) / 2, 14f, ink2, Fonts.semibold, 1, r - l - 14 * d)
        if (live) hits.add(Hit(RectF(l, t, r, b), a))
    }

    private fun round(c: Canvas, a: IslandAction, x: Float, y: Float, rad: Float, live: Boolean) {
        val fill = when (a.role) { Role.POSITIVE -> Tint.GREEN; Role.DESTRUCTIVE -> Tint.RED; else -> Tint.FILL }
        ink.circle(c, x, y, rad, fill)
        if (a.icon != 0) ink.icon(c, a.icon, x, y, rad * 1.08f, Tint.WHITE) else ink.text(c, a.label.take(1).uppercase(), x, y, 16f, Tint.WHITE, Fonts.semibold, 1)
        if (live) hits.add(Hit(RectF(x - rad, y - rad, x + rad, y + rad), a))
    }

    private fun expanded(c: Canvas, s: Scene, e: IslandEvent, live: Boolean) {
        val w = s.w; val top = geo.contentTop * d; val l = -w / 2 + 20 * d; val rr = w / 2 - 20 * d; val now = System.currentTimeMillis()
        when {
            e.kind == Kind.MEDIA -> media(c, e, top, l, rr, live)
            timed(e) || e.kind == Kind.CALL_ACTIVE || e.kind == Kind.CALL_INCOMING -> {
                val cy = top + 26 * d
                badge(c, e, l + 23 * d, cy, 46 * d)
                val time = if (timed(e)) formatClock(e.elapsed(now)) else ""
                val tw = ink.text(c, time, rr, cy, 32f, tint(e), Fonts.medium, 2)
                val x = l + 58 * d
                if (e.text.isEmpty()) ink.text(c, e.title, x, cy, 16f, Tint.WHITE, Fonts.semibold, 0, rr - tw - x - 10 * d)
                else {
                    ink.text(c, e.text, x, cy - 10 * d, 13f, Tint.GREY, Fonts.regular, 0, rr - tw - x - 10 * d)
                    ink.text(c, e.title, x, cy + 10 * d, 16f, Tint.WHITE, Fonts.semibold, 0, rr - tw - x - 10 * d)
                }
                rowPills(c, e, top + 62 * d, l, rr, live)
            }
            e.progress >= 0 && e.kind != Kind.TRANSFER -> {
                val cy = top + 34 * d; val rad = 27 * d
                ink.ring(c, rr - rad, cy, rad, 6 * d, e.progress, tint(e), tint(e).fade(0.2f))
                ink.text(c, "${(e.progress * 100).toInt()}", rr - rad, cy, 18f, Tint.WHITE, Fonts.bold, 1)
                badge(c, e, l + 22 * d, cy, 44 * d)
                ink.text(c, e.title, l + 56 * d, cy - 11 * d, 17f, Tint.WHITE, Fonts.bold, 0, rr - l - 122 * d)
                ink.text(c, e.text, l + 56 * d, cy + 11 * d, 13.5f, Tint.GREY, Fonts.regular, 0, rr - l - 122 * d)
                rowPills(c, e, top + 78 * d, l, rr, live)
            }
            else -> {
                badge(c, e, l + 18 * d, top + 18 * d, 36 * d)
                ink.text(c, e.title, l + 48 * d, top + 18 * d, 16.5f, Tint.WHITE, Fonts.semibold, 0, rr - l - 48 * d)
                var y = top + 46 * d
                s.body?.let { c.save(); c.translate(l, y); it.draw(c); c.restore(); y += it.height + 13 * d }
                if (e.progress >= 0) { ink.bar(c, l, rr, y + 5 * d, 6 * d, e.progress, tint(e)); y += 20 * d }
                if (replying && live) replyBox.set(l, y, rr, y + 42 * d) else rowPills(c, e, y, l, rr, live)
            }
        }
    }

    private fun rowPills(c: Canvas, e: IslandEvent, y: Float, l: Float, r: Float, live: Boolean) {
        val list = e.actions.take(3); if (list.isEmpty()) return
        val gap = 8 * d; val bw = (r - l - gap * (list.size - 1)) / list.size
        list.forEachIndexed { i, a ->
            val x = l + i * (bw + gap)
            val fill = when (a.role) { Role.POSITIVE -> Tint.GREEN; Role.DESTRUCTIVE -> Tint.RED; Role.REPLY -> Tint.BLUE; else -> Tint.FILL }
            pill(c, a, x, y, x + bw, y + 42 * d, live, fill, if (a.role == Role.POSITIVE) Color.BLACK else Tint.WHITE)
        }
    }

    private fun media(c: Canvas, e: IslandEvent, top: Float, l: Float, r: Float, live: Boolean) {
        val m = e.payload as? MediaInfo ?: return
        val art = 54 * d
        if (e.art is Bitmap) ink.image(c, e.art, l, top, l + art, top + art, 13 * d)
        else { ink.round(c, l, top, l + art, top + art, 13 * d, Tint.FILL); ink.icon(c, R.drawable.ic_music_note, l + art / 2, top + art / 2, 28 * d, Tint.WHITE) }
        val x = l + art + 12 * d
        ink.text(c, e.title, x, top + 17 * d, 16f, Tint.WHITE, Fonts.semibold, 0, r - x - 40 * d)
        ink.text(c, e.text, x, top + 38 * d, 14f, Tint.GREY, Fonts.regular, 0, r - x - 40 * d)
        bars(c, r - 13 * d, top + 26 * d, 26 * d, tint(e), m.playing)
        val by = top + 76 * d
        if (m.duration > 0) {
            val p = m.position(); val left = ink.text(c, formatClock(p), l, by, 11.5f, Tint.GREY); val rest = "-" + formatClock(m.duration - p)
            val rw = ink.text(c, rest, r, by, 11.5f, Tint.GREY, Fonts.regular, 2)
            val bl = l + maxOf(left, 28 * d) + 10 * d; val br = r - maxOf(rw, 32 * d) - 10 * d
            ink.bar(c, bl, br, by, 6 * d, p / m.duration.toFloat(), Tint.WHITE)
            if (live) hits.add(Hit(RectF(bl - 6 * d, by - 16 * d, br + 6 * d, by + 14 * d), null) { f -> m.seek((((f - bl) / (br - bl)).coerceIn(0f, 1f) * m.duration).toLong()) })
        }
        val cy = top + 118 * d
        listOf(Triple(-76f, R.drawable.ic_skip_previous, m.prev), Triple(0f, if (m.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, m.toggle), Triple(76f, R.drawable.ic_skip_next, m.next)).forEach { (dx, icon, run) ->
            ink.icon(c, icon, dx * d, cy, (if (dx == 0f) 44 else 36) * d, Tint.WHITE)
            if (live) hits.add(Hit(RectF((dx - 32) * d, cy - 26 * d, (dx + 32) * d, cy + 26 * d), IslandAction("", icon, run = run)))
        }
    }

    /** [a] versé à hauteur de [k] dans [base]. */
    private fun mix(a: Int, k: Float, base: Int = 0xFF1C1C1E.toInt()): Int {
        val r = lerp(Color.red(base).toFloat(), Color.red(a).toFloat(), k); val g = lerp(Color.green(base).toFloat(), Color.green(a).toFloat(), k); val b = lerp(Color.blue(base).toFloat(), Color.blue(a).toFloat(), k)
        return Color.rgb(r.toInt(), g.toInt(), b.toInt())
    }

    private fun hub(c: Canvas, s: Scene, live: Boolean) {
        val hub = s.hub ?: return; val l = -s.w / 2 + 14 * d; val r = s.w / 2 - 14 * d; val top = geo.contentTop * d
        fun tap(a: Float, b: Float, e: Float, f: Float, act: IslandAction) { if (live) hits.add(Hit(RectF(a, b, e, f), act)) }
        // Date et batterie.
        val pct = tr("${hub.battery} %", "${hub.battery}%"); val col = if (hub.charging) Tint.GREEN else if (hub.battery <= 20) Tint.RED else Tint.WHITE; val hy = top + 15 * d; val bx = r - 6 * d
        ink.round(c, bx - 25 * d, hy - 6 * d, bx, hy + 6 * d, 4 * d, 0xFF48484A.toInt()); ink.round(c, bx + 1.5f * d, hy - 2 * d, bx + 3.5f * d, hy + 2 * d, 1 * d, 0xFF48484A.toInt())
        ink.round(c, bx - 23.5f * d, hy - 4.5f * d, bx - 23.5f * d + maxOf(4f, 22 * hub.battery / 100f) * d, hy + 4.5f * d, 2.8f * d, col)
        val pw = ink.text(c, pct, bx - 32 * d, hy, 14f, Tint.WHITE, Fonts.semibold, 2)
        ink.text(c, hub.title, l + 6 * d, hy, 19f, Tint.WHITE, Fonts.bold, 0, bx - 44 * d - pw - l)
        var y = top + 42 * d
        // Notifications : une carte par message, à la couleur de son app.
        if (hub.lines.isNotEmpty()) {
            val my = y + 14 * d; val tw = ink.text(c, "Notifications", l + 6 * d, my, 14f, 0xFFAEAEB2.toInt(), Fonts.semibold)
            if (hub.count > hub.lines.size) ink.text(c, "${hub.count}", l + 14 * d + tw, my, 14f, 0xFF7C7C82.toInt(), Fonts.semibold)
            val bw = ink.measure(hub.seen.label, 13f, Fonts.semibold) + 40 * d
            ink.round(c, r - bw, my - 14 * d, r, my + 14 * d, 14 * d, 0xFF16304F.toInt()); ink.icon(c, R.drawable.ic_check, r - bw + 17 * d, my, 16 * d, 0xFF7DBBFF.toInt())
            ink.text(c, hub.seen.label, r - 12 * d, my, 13f, 0xFF7DBBFF.toInt(), Fonts.semibold, 2); tap(r - bw - 8 * d, my - 22 * d, r + 8 * d, my + 20 * d, hub.seen)
            y += 38 * d
            for (n in hub.lines) {
                val e = y + NOTE * d; val cy = (y + e) / 2; val q = 19 * d; val ix = l + 31 * d; val x = l + 61 * d; val end = r - 15 * d
                ink.round(c, l, y, r, e, 20 * d, mix(n.tint, 0.2f))
                if (n.art != null) ink.image(c, n.art, ix - q, cy - q, ix + q, cy + q, 11 * d) else { ink.circle(c, ix, cy, q, 0xFF3A3A3C.toInt()); ink.icon(c, R.drawable.ic_notifications, ix, cy, 21 * d, Tint.WHITE) }
                val ty = if (n.text.isEmpty()) cy else cy - 10 * d; val fw = ink.text(c, n.from, end, ty, 11.5f, 0xFFB4B4BA.toInt(), Fonts.medium, 2, (end - x) * 0.5f)
                ink.text(c, n.title, x, ty, 15f, Tint.WHITE, Fonts.semibold, 0, end - x - fw - 8 * d)
                if (n.text.isNotEmpty()) ink.text(c, n.text, x, cy + 11 * d, 13.5f, 0xFFD6D6DB.toInt(), Fonts.regular, 0, end - x)
                tap(l, y, r, e, n.action); y = e + 6 * d
            }
            y += 8 * d
        }
        // Réglages rapides : la tuile prend sa couleur quand elle est active.
        val half = (r - l - 8 * d) / 2
        hub.tiles.forEachIndexed { i, a ->
            val x = l + i % 2 * (half + 8 * d); val t = y + i / 2 * (TILE + 8) * d; val cy = t + TILE / 2 * d; val on = a.role == Role.POSITIVE
            ink.round(c, x, t, x + half, t + TILE * d, 22 * d, if (on) mix(a.tint, 0.3f) else 0xFF1C1C1E.toInt())
            ink.circle(c, x + 30 * d, cy, 19 * d, if (on) a.tint else mix(a.tint, 0.22f, 0xFF2C2C2E.toInt())); ink.icon(c, a.icon, x + 30 * d, cy, 21 * d, if (!on) a.tint else if (Color.luminance(a.tint) > 0.4f) Color.BLACK else Tint.WHITE)
            val tx = x + 58 * d; val max = half - 68 * d
            ink.text(c, a.label, tx, cy - 9 * d, 14.5f, Tint.WHITE, Fonts.semibold, 0, max); ink.text(c, a.note, tx, cy + 10 * d, 12f, if (on) Tint.WHITE.fade(0.85f) else 0xFFAEAEB2.toInt(), Fonts.medium, 0, max)
            tap(x, t, x + half, t + TILE * d, a)
        }
        y += (hub.tiles.size + 1) / 2 * (TILE + 8) * d
        // Minuteur en un geste, puis verrouillage.
        val e = y + TILE * d; val cy = y + TILE / 2 * d; val lk = r - TILE * d; val tr = lk - 8 * d
        ink.round(c, l, y, tr, e, 22 * d, 0xFF1C1C1E.toInt()); ink.circle(c, l + 30 * d, cy, 19 * d, mix(Tint.ORANGE, 0.22f, 0xFF2C2C2E.toInt())); ink.icon(c, R.drawable.ic_timer, l + 30 * d, cy, 21 * d, Tint.ORANGE)
        val cw = (tr - l - 66 * d) / hub.timers.size.coerceAtLeast(1)
        hub.timers.forEachIndexed { i, a -> val x = l + 58 * d + i * cw; ink.round(c, x, cy - 18 * d, x + cw - 6 * d, cy + 18 * d, 18 * d, 0xFF323235.toInt()); ink.text(c, a.label, x + (cw - 6 * d) / 2, cy, 14f, Tint.WHITE, Fonts.semibold, 1, cw - 10 * d); tap(x - 3 * d, y, x + cw - 3 * d, e, a) }
        ink.round(c, lk, y, r, e, 22 * d, 0xFF1C1C1E.toInt()); ink.icon(c, hub.lock.icon, (lk + r) / 2, cy, 24 * d, Tint.WHITE); tap(lk, y, r, e, hub.lock)
    }

    // --- Toucher ---

    private var downX = 0f; private var downY = 0f; private var moved = false; private var longDone = false; private var onSide = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val long = Runnable {
        longDone = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); press.target = 1f; press.velocity = 3f
        state?.let { host?.onLongPress(it) }; invalidate()
    }

    private fun hit(x: Float, y: Float): Hit? { val lx = x - width / 2f - shift.value; val ly = y - geo.top * d; return hits.lastOrNull { it.box.contains(lx, ly) } }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val s = state ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> { host?.onOutside(); return true }
            MotionEvent.ACTION_DOWN -> {
                val dx = ev.x - width / 2f - shift.value; val inMain = abs(dx) <= w.value / 2 + 8 * d && ev.y <= geo.top * d + h.value + 8 * d
                onSide = !inMain && bubble.target > 0 && dx > 0 && dx < w.value / 2 + (geo.pillH + 14) * d
                if (!inMain && !onSide) return false
                downX = ev.rawX; downY = ev.rawY; moved = false; longDone = false
                press.target = if (h.value > geo.pillH * d * 1.6f) 0.985f else 0.93f
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (hit(ev.x, ev.y) == null) postDelayed(long, 380)
                last = 0; invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX; val dy = ev.rawY - downY
                if (!moved && (abs(dx) > slop || abs(dy) > slop)) { moved = true; removeCallbacks(long) }
                hit(ev.x, ev.y)?.seek?.takeIf { moved }?.let { return true }
                if (moved && abs(dx) > abs(dy)) { drag.target = dx * 0.22f; invalidate() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(long); press.target = 1f; drag.target = 0f; last = 0; invalidate()
                if (ev.actionMasked == MotionEvent.ACTION_CANCEL || longDone) return true
                val dx = ev.rawX - downX; val dy = ev.rawY - downY; val hit = hit(ev.x, ev.y)
                when {
                    hit?.seek != null -> hit.seek.invoke(ev.x - width / 2f - shift.value)
                    moved -> if (maxOf(abs(dx), abs(dy)) > 18 * d) host?.onSwipe(s, if (abs(dx) > abs(dy)) (if (dx > 0) 1 else -1) else 0, if (abs(dy) >= abs(dx)) (if (dy > 0) 1 else -1) else 0)
                    hit?.action != null -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); host?.onAction(s.main, hit.action) }
                    else -> { press.velocity = 2.2f; performClick(); host?.onTap(s, onSide) }
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDetachedFromWindow() { removeCallbacks(wake); removeCallbacks(long); super.onDetachedFromWindow() }

    companion object { private const val NOTE = 58f; private const val TILE = 60f; private const val PULSE_MS = 1500L; private const val PULSE_EVERY = 20_000L }
}
