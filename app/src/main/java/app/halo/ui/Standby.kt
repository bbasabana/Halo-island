package app.halo.ui

import android.app.Activity
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.view.View
import android.view.WindowInsets
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.Cities
import app.halo.core.EnergyPolicy
import app.halo.home.WidgetPainter
import app.halo.service.Web
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Écran de veille d'Android : il se lance pendant la charge, quand l'écran s'éteindrait. */
class StandbyService : DreamService() {
    private var view: StandbyView? = null
    override fun onAttachedToWindow() { super.onAttachedToWindow(); isInteractive = false; isFullscreen = true; view = StandbyView(this, false) { isScreenBright = false }.also(::setContentView) }
    override fun onDreamingStarted() { super.onDreamingStarted(); Halo.dream(true); view?.start() }
    override fun onDreamingStopped() { view?.stop(); Halo.dream(false); super.onDreamingStopped() }
    override fun onDetachedFromWindow() { view?.stop(); view = null; super.onDetachedFromWindow() }
}

/** Même écran, ouvert depuis les réglages pour l'essayer. Un toucher le ferme. */
class StandbyActivity : Activity() {
    private lateinit var view: StandbyView
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Ui.edgeToEdge(window); view = StandbyView(this, true) {}; setContentView(view); view.contentDescription = "Écran de veille, toucher pour fermer"; view.setOnClickListener { finish() }
        if (android.os.Build.VERSION.SDK_INT >= 30) window.insetsController?.hide(WindowInsets.Type.systemBars()) else @Suppress("DEPRECATION") { view.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE }
    }
    override fun onResume() { super.onResume(); Halo.dream(true); view.start() }
    override fun onPause() { view.stop(); Halo.dream(false); super.onPause() }
}

/**
 * Fond noir (pixels éteints sur AMOLED), une animation, l'heure et l'essentiel. La cadence vient
 * d'[EnergyPolicy] : le mouvement s'arrête sans courant, en économie d'énergie ou si le téléphone chauffe.
 */
class StandbyView(ctx: Context, private val preview: Boolean, private val dim: () -> Unit) : View(ctx) {
    private val ink = Ink(ctx); private val painter = WidgetPainter(ctx, ink); private val d = ink.d; private val serif = Typeface.create("serif", Typeface.NORMAL)
    private val power = ctx.getSystemService(PowerManager::class.java); private val manager = ctx.getSystemService(BatteryManager::class.java)
    private var running = false; private var born = 0L; private var last = 0L; private var phase = 0f; private var dimmed = false
    private var pct = 100; private var plugged = false; private var info = ""; private var alarm: String? = null
    private val frame = Runnable { invalidate() }
    private val events = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { read(); invalidate() } }

    init { setBackgroundColor(Color.BLACK) }

    fun start() {
        if (running) return; running = true; born = SystemClock.uptimeMillis(); last = born
        context.registerReceiver(events, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) }); read(); invalidate()
    }
    fun stop() { if (!running) return; running = false; removeCallbacks(frame); runCatching { context.unregisterReceiver(events) } }

    private fun read() {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        pct = (i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)).coerceIn(0, 100); plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val left = if (plugged) manager.computeChargeTimeRemaining() else -1; val f = DateFormat.getTimeFormat(context)
        info = if (!plugged) "" else if (pct >= 100) "Pleine" else if (left > 0) "Pleine à ${f.format(Date(System.currentTimeMillis() + left))}" else "En charge"
        alarm = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.takeIf { it - System.currentTimeMillis() < 86_400_000L }?.let { f.format(Date(it)) }
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val age = now - born; val wait = EnergyPolicy.standbyFrameMs(plugged || preview, power.isPowerSaveMode, Halo.thermal); val speed = if (wait == 0L) 0f else EnergyPolicy.standbySpeed(age)
        phase += (now - last).coerceAtMost(100) / 1000f * speed; last = now
        if (!dimmed && age > 180_000) { dimmed = true; dim() }
        scene(c, width.toFloat(), height.toFloat(), phase, (age / 1600f).coerceAtMost(1f).let { if (wait == 0L) 1f else it })
        if (!running || wait == 0L) return
        removeCallbacks(frame)
        // Pendant la pause, rien n'est redessiné avant la minute suivante.
        postDelayed(frame, if (speed > 0f || age < 180_000) wait else (60_000 - age % 60_000).coerceAtLeast(wait) + 40)
    }

    /** [inn] : apparition, de 0 à 1. */
    fun scene(c: Canvas, w: Float, h: Float, t: Float, inn: Float) {
        StandbyArt.draw(c, ink, w, h, 6f + t, Prefs.standby, Prefs.accent, inn)
        // Décalage de quelques pixels chaque minute : l'écran ne marque pas.
        val m = System.currentTimeMillis() / 60_000; c.save(); c.translate(sin(m * 1.7f) * 7 * d, cos(m * 1.1f) * 9 * d)
        val cx = w / 2; val now = System.currentTimeMillis(); val f = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"; val a = inn; val wide = w > h
        val clock = DateFormat.format(f, now).toString(); var size = 92f; val max = minOf(w * 0.8f, h * 0.9f); val cw = ink.measure(clock, size, serif); if (cw > max) size *= max / cw
        val y = if (Prefs.standby == 2) h * 0.44f else if (wide) h * 0.36f else h * 0.3f
        ink.text(c, ClockFace.date(now), cx, y - size * 0.72f * d, 17f, Tint.WHITE.fade(0.85f * a), Fonts.medium, 1); ink.text(c, clock, cx, y, size, Tint.WHITE.fade(a), serif, 1)
        val city = Cities.local(); val sky = Web.weather(city.name)?.takeIf { now - it.at < 3 * 3_600_000L }; val wy = y + size * 0.78f * d
        if (sky != null) { val s = "${sky.temp}°  ${city.name}"; val tw = ink.measure(s, 16f, Fonts.medium); val l = cx - (tw + 34 * d) / 2; painter.more.sky(c, sky.code, sky.day, l + 13 * d, wy, 27 * d); ink.text(c, s, l + 34 * d, wy, 16f, Tint.WHITE.fade(0.9f * a), Fonts.medium) }
        val low = h - (if (wide) 74 else 128) * d; val b = "$pct %" + if (info.isEmpty()) "" else "  ·  $info"; val bw = ink.measure(b, 15f, Fonts.semibold); val bl = cx - (bw + 36 * d) / 2
        Motif.battery(c, ink, bl + 12 * d, low, 11 * d, pct, plugged, Prefs.motif); ink.text(c, b, bl + 36 * d, low, 15f, Tint.WHITE.fade(0.92f * a), Fonts.semibold)
        // Nombre de notifications seulement, jamais leur contenu.
        val n = Halo.notes.size; val extra = listOfNotNull(if (n == 0) null else if (n == 1) "1 notification" else "$n notifications", alarm?.let { "Réveil $it" }).joinToString("  ·  ")
        ink.text(c, extra, cx, low - 30 * d, 14f, Tint.WHITE.fade(0.66f * a), Fonts.medium, 1)
        val sy = h - (if (wide) 34 else 74) * d; ink.text(c, StandbyArt.names[Prefs.standby.coerceIn(0, 2)].uppercase(), cx, sy - 22 * d, 9.5f, Tint.WHITE.fade(if (wide) 0f else 0.45f * a), Fonts.semibold, 1); Motif.signature(c, ink, cx, sy, 15f, Tint.WHITE.fade(0.85f * a))
        c.restore()
    }
}

/** Les trois animations de veille. Aucune allocation par image en dehors des dégradés. */
object StandbyArt {
    val names = listOf("Soie", "Galaxie", "Sphère")
    private const val LINES = 26; private const val STEPS = 48
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val segs = FloatArray(STEPS * 4)
    private const val TONES = 6; private const val STARS = 900; private const val DOTS = 460
    private val dots = Array(TONES) { FloatArray(STARS * 2) }; private val count = IntArray(TONES)

    private fun rnd(i: Int, k: Int): Float { val v = sin(i * 127.1f + k * 311.7f) * 43758.547f; return v - kotlin.math.floor(v) }
    private fun turn(col: Int, deg: Float): Int { val h = FloatArray(3); Color.colorToHSV(col, h); h[0] = (h[0] + deg + 360) % 360; h[1] = h[1].coerceAtLeast(0.55f); h[2] = 1f; return Color.HSVToColor(h) }

    fun draw(c: Canvas, ink: Ink, w: Float, h: Float, t: Float, style: Int, accent: Int, inn: Float) {
        val base = if (Color.luminance(accent) > 0.92f) 0xFF7A8CFF.toInt() else accent
        when (style) { 1 -> galaxy(c, w, h, t, base, inn); 2 -> sphere(c, w, h, t, base, inn); else -> silk(c, w, h, t, base, inn) }
    }

    /** Un voile de fils lumineux qui ondule et se croise. */
    private fun silk(c: Canvas, w: Float, h: Float, t: Float, col: Int, inn: Float) {
        val a = turn(col, 0f); val b = turn(col, 58f); val e = turn(col, -52f); val m = minOf(w, h)
        pen.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0, e, a, b, 0), floatArrayOf(0f, 0.2f, 0.52f, 0.82f, 1f), Shader.TileMode.CLAMP); val step = w / STEPS; pen.strokeCap = Paint.Cap.BUTT
        for (l in 0 until LINES) {
            val k = l / (LINES - 1f); val v = k * 2 - 1; var px = 0f; var py = 0f
            for (i in 0..STEPS) {
                val x = i * step; val u = i / STEPS.toFloat(); val env = sin(u * PI.toFloat())
                val y = h * 0.58f + m * (0.2f * sin(u * 4.4f + t * 0.42f) + 0.11f * sin(u * 8.2f - t * 0.31f)) * env + v * m * 0.3f * sin(u * 5.1f - t * 0.36f + k * 0.9f) * env * inn
                if (i > 0) { val q = (i - 1) * 4; segs[q] = px; segs[q + 1] = py; segs[q + 2] = x; segs[q + 3] = y }; px = x; py = y
            }
            pen.alpha = (255 * inn * (0.2f + 0.6f * (0.5f + 0.5f * sin(k * 7f + t * 0.8f)))).toInt(); pen.strokeWidth = m * (0.0016f + 0.0024f * (0.5f + 0.5f * sin(k * 9f - t * 0.5f))); c.drawLines(segs, pen)
        }
        pen.strokeCap = Paint.Cap.ROUND; pen.shader = null
    }

    private fun put(tone: Float, x: Float, y: Float) { val k = (tone * TONES).toInt().coerceIn(0, TONES - 1); val n = count[k]; if (n + 1 < dots[k].size) { dots[k][n] = x; dots[k][n + 1] = y; count[k] = n + 2 } }
    /** Les points sont groupés par éclat : six appels de dessin au lieu de plusieurs centaines. */
    private fun flush(c: Canvas, far: Int, near: Int, size: Float, inn: Float) { for (k in 0 until TONES) { val v = (k + 0.6f) / TONES; pen.color = ChargeArt.blend(far, near, v).fade((0.18f + 0.82f * v) * inn); pen.strokeWidth = size * (0.45f + 0.9f * v); c.drawPoints(dots[k], 0, count[k], pen); count[k] = 0 } }

    /** Une galaxie inclinée : le cœur tourne plus vite que les bras. */
    private fun galaxy(c: Canvas, w: Float, h: Float, t: Float, col: Int, inn: Float) {
        val cx = w / 2; val cy = h * 0.6f; val r = minOf(w, h) * 0.62f; val s = sin(-0.42f); val k = cos(-0.42f)
        pen.style = Paint.Style.FILL; pen.color = Color.BLACK; pen.shader = RadialGradient(cx, cy, r * 0.5f, intArrayOf(ChargeArt.blend(col, Color.WHITE, 0.55f).fade(0.75f * inn), col.fade(0.32f * inn), turn(col, -40f).fade(0.1f * inn), 0), floatArrayOf(0f, 0.16f, 0.5f, 1f), Shader.TileMode.CLAMP); c.drawCircle(cx, cy, r * 0.5f, pen); pen.shader = null; pen.style = Paint.Style.STROKE
        for (i in 0 until STARS) {
            val q = rnd(i, 1).pow(0.62f); val a = (i % 3) * 2.094f + q * 5.2f + (rnd(i, 2) - 0.5f) * (1.25f - 0.7f * q) + t * 0.2f / (0.3f + q) + (1 - inn) * 2.4f; val rr = r * (0.05f + q) * (0.35f + 0.65f * inn)
            val x = cos(a) * rr; val y = sin(a) * rr * 0.42f + (rnd(i, 3) - 0.5f) * r * 0.09f * (1 - q); val glint = 0.5f + 0.5f * sin(t * (0.8f + 1.8f * rnd(i, 4)) + i); put((1 - q) * 0.62f + 0.5f * glint * rnd(i, 5) + 0.08f * sin(a), cx + x * k - y * s, cy + x * s + y * k)
        }
        flush(c, turn(col, -78f), ChargeArt.blend(col, Color.WHITE, 0.78f), minOf(w, h) * 0.0078f, inn)
    }

    /** Une sphère de lumière qui respire autour de l'heure. */
    private fun sphere(c: Canvas, w: Float, h: Float, t: Float, col: Int, inn: Float) {
        val cx = w / 2; val cy = h * 0.44f; val r = minOf(w, h) * 0.44f * (0.7f + 0.3f * inn); val sy = sin(t * 0.22f); val ky = cos(t * 0.22f); val sx = sin(0.38f); val kx = cos(0.38f)
        for (i in 0 until DOTS) {
            val v = 1 - 2 * (i + 0.5f) / DOTS; val q = sqrt(1 - v * v); val a = i * 2.39996f; val x0 = cos(a) * q; val z0 = sin(a) * q; val x = x0 * ky + z0 * sy; val z1 = z0 * ky - x0 * sy; val y = v * kx - z1 * sx; val z = v * sx + z1 * kx
            val swell = 1f + 0.07f * sin(v * 5f + t * 1.1f) + 0.05f * sin(x0 * 6f - t * 0.8f); val p = 1.25f / (1.25f - z * 0.22f); val rim = sqrt(x * x + y * y)
            // Le centre s'efface : l'heure reste lisible.
            put((0.5f + 0.5f * z) * 0.45f + 0.5f * rim * rim * (0.6f + 0.4f * sin(v * 6f - t * 1.4f)) - (1 - rim) * 0.35f, cx + x * r * swell * p, cy + y * r * swell * p)
        }
        flush(c, turn(col, -46f), ChargeArt.blend(turn(col, 24f), Color.WHITE, 0.45f), minOf(w, h) * 0.0105f, inn)
    }
}
