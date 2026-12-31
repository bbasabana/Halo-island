package app.halo.ui

import app.halo.core.tr
import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.*
import android.graphics.*
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.*
import app.halo.Halo
import app.halo.Note
import app.halo.Prefs
import app.halo.R
import app.halo.core.News
import app.halo.core.Spring
import app.halo.home.WidgetPainter
import app.halo.island.IslandController
import app.halo.island.Torch
import app.halo.service.Web
import app.halo.wallpaper.PhotoScene
import kotlin.math.abs

/**
 * Habillage posé DEVANT le verrouillage du téléphone. Il ne remplace pas la sécurité : le balayage
 * demande toujours à Android l'empreinte, le visage ou le code.
 */
class LockActivity : Activity() {
    private lateinit var view: LockView
    private val changed: () -> Unit = { view.invalidate() }
    private val sleep = Runnable { if (Halo.locked) serviceRef?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
    private val events = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (i?.action == Intent.ACTION_USER_PRESENT) leave() else view.invalidate() } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); setShowWhenLocked(true); Ui.edgeToEdge(window)
        view = LockView(this, ::unlock, ::camera, { n -> unlock { runCatching(n.open) } }) { a -> unlock { IslandController.launch(this, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(a.link))) } }; setContentView(view)
        view.setOnApplyWindowInsetsListener { _, i -> val (t, bo) = Ui.insets(i); view.top0 = t; view.bottom0 = bo; view.invalidate(); i }
        Halo.watch(changed)
        registerReceiver(events, IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_TIME_TICK) })
    }

    override fun onDestroy() { Halo.unwatch(changed); runCatching { unregisterReceiver(events) }; super.onDestroy() }
    override fun onResume() { super.onResume(); if (!Halo.locked) { leave(); return }; view.wake(); idle() }
    override fun onPause() { super.onPause(); view.rest(); Halo.ui.removeCallbacks(sleep) }
    override fun onUserInteraction() { super.onUserInteraction(); idle() }
    /** Comme l'écran d'origine : on rééteint après quelques secondes sans geste, un peu plus pour lire l'actualité. */
    private fun idle() { Halo.ui.removeCallbacks(sleep); Halo.ui.postDelayed(sleep, if (view.media) 30_000 else 12_000) }

    private fun leave() { finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out) }

    private fun unlock(then: () -> Unit = {}) {
        Halo.ui.removeCallbacks(sleep)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { then(); leave() }
            override fun onDismissCancelled() { view.reset(); idle() }
            override fun onDismissError() { view.reset(); leave() }
        })
    }

    private fun camera() { runCatching { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)) } }
    @Deprecated("Deprecated in Java") override fun onBackPressed() {}

    companion object {
        private var serviceRef: AccessibilityService? = null
        fun disarm() { serviceRef = null }

        /** Prépare l'écran juste après l'extinction, sauf en appel (le capteur de proximité éteint aussi l'écran). */
        fun arm(c: Context) {
            if (!Prefs.lockScreen || Halo.safeMode) return
            serviceRef = c as? AccessibilityService
            Halo.ui.postDelayed({
                val mode = c.getSystemService(AudioManager::class.java).mode
                if (mode != AudioManager.MODE_NORMAL || !c.getSystemService(KeyguardManager::class.java).isDeviceSecure && !Halo.locked) return@postDelayed
                runCatching { c.startActivity(Intent(c, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION), ActivityOptions.makeBasic().toBundle()) }
            }, 350)
        }
    }
}

class LockView(ctx: Context, private val unlock: () -> Unit, private val camera: () -> Unit, private val open: (Note) -> Unit, private val read: (News) -> Unit = {}) : View(ctx) {
    var top0 = 0; var bottom0 = 0
    private val ink = Ink(ctx); private val d = ink.d; private val scene = PhotoScene(ctx); private val painter = WidgetPainter(ctx, ink)
    private val lift = Spring(0f, 300f, 0.86f); private val intro = Spring(0f, 120f, 0.85f, 0.001f); private val side = Spring(0f, 300f, 0.86f)
    private var woke = 0L; private var last = 0L; private var swiped: String? = null; private var expanded = false
    private val cards = ArrayList<Pair<RectF, Note>>(); private val torch = RectF(); private val cam = RectF()
    private val board = NewsBoard(ink, painter.more); private val page = RectF(); private val pill = RectF()
    /** Style « Actualité » ; sans article reçu, l'horloge et la photo restent. */
    val media get() = Prefs.lockStyle == 1 && board.ready
    private val turn = object : Runnable {
        override fun run() { if (media && !expanded && axis == 0 && Halo.thermal < 2 && !context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) { board.turn(1); last = 0; invalidate() }; postDelayed(this, 9000) }
    }

    fun rest() = removeCallbacks(turn)
    fun wake() {
        if (Prefs.lockStyle == 1) { Web.board(); board.wake(); rest(); postDelayed(turn, 9000) }
        runCatching { scene.load() }; woke = SystemClock.uptimeMillis(); intro.snap(0f); intro.target = 1f; lift.snap(0f); expanded = false; last = 0; invalidate()
    }
    fun reset() { lift.target = 0f; last = 0; invalidate() }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val dt = if (last == 0L) 0.008f else ((now - last) / 1000f).coerceIn(0.001f, 0.05f); last = now
        var moving = lift.step(dt); moving = intro.step(dt) || moving; moving = side.step(dt) || moving; moving = board.step(dt) || moving
        val w = width.toFloat(); val h = height.toFloat(); val t = (now - woke) / 1000f; val style = Prefs.wallStyle; val media = media
        // Sans photo choisie, le fond d'écran du téléphone reste visible tel quel.
        val e = intro.value.coerceIn(0f, 1f); if (media) board.backdrop(c, w, h, e) else if (scene.hasPhoto || style == 3) scene.draw(c, w, h, t, 0f, style)
         val a = e * (1f - (-lift.value / (h * 0.45f)).coerceIn(0f, 1f))
        c.drawColor(Color.BLACK.fade((if (media) 0f else 0.16f) + 0.3f * (1 - a) * e))
        c.save(); c.translate(0f, lift.value * 0.55f)
        val s = lerp(0.94f, 1f, e); c.scale(s, s, w / 2, h * 0.25f)
        ink.type.setShadowLayer(8 * d, 0f, 2 * d, 0x40000000)
        val end = ClockFace.draw(c, ink, w / 2, top0 + (if (media) 26 else 34) * d, w * (if (media) 0.72f else 0.92f), if (media && Prefs.clockStyle in 2..3) 0 else Prefs.clockStyle, Prefs.clockColor.fade(a), System.currentTimeMillis(), DateFormat.is24HourFormat(context))
        ink.type.clearShadowLayer(); c.restore()
        page.setEmpty()
        if (media && !expanded) {
            val low = h - bottom0 - (if (Halo.notes.isEmpty()) 88 else 136) * d; page.set(14 * d, end + 14 * d, w - 14 * d, low); val dy = (1 - e) * 90 * d + lift.value * 0.35f
            c.save(); c.translate(0f, dy); board.cards(c, page, w, a); c.restore()
        }
        notes(c, w, h, a, end); footer(c, w, h, a)
        if (moving) postInvalidateOnAnimation()
        else { last = 0; if (!media && t < scene.duration(style) && (scene.hasPhoto || style == 3)) if (scene.frameMs(style) == 0L) postInvalidateOnAnimation() else postInvalidateDelayed(scene.frameMs(style)) }
    }

    /** Notifications empilées en bas ; un toucher sur la pile les déploie. */
    private fun notes(c: Canvas, w: Float, h: Float, a: Float, clockEnd: Float) {
        cards.clear(); pill.setEmpty(); val all = Halo.notes.values.sortedByDescending { it.time }; if (all.isEmpty() || a <= 0f) return
        if (media && !expanded) { bubble(c, w / 2, h - bottom0 - 106 * d, all, a); return }
        val ch = 66 * d; val gap = 8 * d; val floor = h - bottom0 - 104 * d; val room = ((floor - clockEnd - 20 * d) / (ch + gap)).toInt().coerceIn(1, 7)
        val list = all.take(if (expanded) room else 3); val n = list.size
        list.forEachIndexed { i, note ->
            val slide = (1 - intro.value) * (60 + 40 * i) * d
            val y = if (expanded) floor - (n - i) * (ch + gap) else floor - ch - i * -9 * d
            val inset = if (expanded) 0f else i * 12 * d; val x = if (swiped == note.key) side.value else 0f
            val b = RectF(14 * d + inset + x, y + slide + lift.value * 0.3f, w - 14 * d - inset + x, y + ch + slide + lift.value * 0.3f)
            cards.add(b to note)
        }
        for (i in list.indices.reversed()) {
            val (b, n0) = cards[i]; val k = a * if (expanded || i == 0) 1f else 0.75f
            ink.round(c, b.left, b.top, b.right, b.bottom, 22 * d, (if (i == 0 || expanded) 0xE6262629 else 0xE64A4A50).toInt().fade(k)); if (!expanded && i > 0) continue
            val hide = n0.sensitive && Prefs.hideLocked; val cy = b.centerY(); val ix = b.left + 33 * d
            n0.icon?.let { val q = 19 * d; ink.image(c, it, ix - q, cy - q, ix + q, cy + q, 10 * d, (255 * k).toInt()) }
            val x = ix + 31 * d; val ago = DateFormat.getTimeFormat(context).format(n0.time); val tw = ink.text(c, ago, b.right - 16 * d, cy - 11 * d, 12f, Tint.GREY.fade(k), Fonts.regular, 2)
            val label = if (hide) runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(n0.pkg, 0)).toString() } }.getOrDefault("Notification") else n0.title
            ink.text(c, label, x, cy - 11 * d, 15f, Tint.WHITE.fade(k), Fonts.semibold, 0, b.right - 26 * d - tw - x)
            ink.text(c, if (hide) tr("Contenu masqué", "Content hidden") else n0.text, x, cy + 11 * d, 14f, 0xFFD1D1D6.toInt().fade(k), Fonts.regular, 0, b.right - 16 * d - x)
        }
        if (!expanded && all.size > 1) ink.text(c, "${all.size} notifications", w / 2, floor + 32 * d, 12.5f, Tint.WHITE.fade(a * 0.85f), Fonts.medium, 1)
    }

    /** Avec l'actualité, les notifications tiennent dans une pastille : un toucher les déploie. */
    private fun bubble(c: Canvas, cx: Float, cy: Float, all: List<Note>, a: Float) {
        val icons = all.distinctBy { it.pkg }.mapNotNull { it.icon }.take(4); val s = if (all.size == 1) "1 notification" else "${all.size} notifications"
        val iw = if (icons.isEmpty()) 0f else 26 * d + (icons.size - 1) * 17 * d + 9 * d; val w = 26 * d + iw + ink.measure(s, 14f, Fonts.semibold); pill.set(cx - w / 2, cy - 20 * d, cx + w / 2, cy + 20 * d)
        ink.round(c, pill.left, pill.top, pill.right, pill.bottom, 20 * d, 0xD92C2C2E.toInt().fade(a))
        for (i in icons.indices.reversed()) { val x = pill.left + 26 * d + i * 17 * d; ink.image(c, icons[i], x - 13 * d, cy - 13 * d, x + 13 * d, cy + 13 * d, 13 * d, (255 * a).toInt()) }
        ink.text(c, s, pill.right - 13 * d, cy, 14f, Tint.WHITE.fade(a), Fonts.semibold, 2)
    }

    private fun footer(c: Canvas, w: Float, h: Float, a: Float) {
        val y = h - bottom0 - 40 * d; val r = 25 * d
        torch.set(34 * d - 8 * d, y - r, 34 * d + 2 * r, y + r); cam.set(w - 34 * d - 2 * r, y - r, w - 26 * d, y + r)
        ink.circle(c, 34 * d + r, y, r, (if (Torch.on) Color.WHITE else 0x66000000).fade(a)); ink.icon(c, R.drawable.ic_flashlight_on, 34 * d + r, y, 24 * d, (if (Torch.on) Color.BLACK else Color.WHITE).fade(a))
        ink.circle(c, w - 34 * d - r, y, r, 0x66000000.fade(a)); ink.icon(c, R.drawable.ic_photo_camera, w - 34 * d - r, y, 24 * d, Color.WHITE.fade(a))
        ink.text(c, tr("${painter.battery()} %", "${painter.battery()}%"), w / 2, y - 4 * d, 13f, Color.WHITE.fade(a * 0.9f), Fonts.medium, 1)
        ink.bar(c, w / 2 - 62 * d, w / 2 + 62 * d, y + 28 * d, 4.5f * d, 0f, Color.WHITE, Color.WHITE.fade(a * 0.9f))
    }

    private var x0 = 0f; private var y0 = 0f; private var axis = 0; private var vt: VelocityTracker? = null; private var card: Note? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; axis = 0; vt = VelocityTracker.obtain(); card = cards.firstOrNull { it.first.contains(e.x, e.y) }?.second }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - x0; val dy = e.y - y0
                if (axis == 0 && maxOf(abs(dx), abs(dy)) > slop) { axis = if (abs(dx) > abs(dy)) 1 else 2; if (axis == 1 && media && !expanded) { board.grab(); rest() } }
                if (axis == 1 && media && !expanded) { board.drag((dx - Math.signum(dx) * slop) / width); invalidate(); vt?.addMovement(e); return true }
                if (axis == 2) { lift.snap(if (dy < 0) dy else dy * 0.12f); invalidate() } else if (axis == 1 && card != null) { swiped = card!!.key; side.snap(dx); invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                vt?.addMovement(e); vt?.computeCurrentVelocity(1000); val vy = vt?.yVelocity ?: 0f; val n = card
                when {
                    axis == 1 && media && !expanded -> { board.release((vt?.xVelocity ?: 0f) / width); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); postDelayed(turn, 20_000) }
                    axis == 2 && (lift.value < -height * 0.13f || vy < -900 * d / 2) -> { lift.target = -height * 0.4f; unlock() }
                    axis == 2 -> { lift.target = 0f; if (e.y - y0 > 60 * d) expanded = false }
                    axis == 1 && n != null && abs(side.value) > width * 0.32f -> { Halo.notes.remove(n.key); n.dismiss(); side.snap(0f); swiped = null }
                    axis == 1 -> side.target = 0f
                    torch.contains(x0, y0) -> { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); Torch.toggle(context); postInvalidateDelayed(150) }
                    cam.contains(x0, y0) -> camera()
                    axis == 0 && pill.contains(x0, y0) -> expanded = true
                    axis == 0 && page.contains(x0, y0) -> board.article?.let(read)
                    n == null && media && axis == 0 -> expanded = false
                    n != null -> if (!expanded && Halo.notes.size > 1) { expanded = true } else open(n)
                }
                axis = 0; last = 0; invalidate(); vt?.recycle(); vt = null; return true
            }
            MotionEvent.ACTION_CANCEL -> { if (axis == 1 && media && !expanded) { board.release(0f); postDelayed(turn, 20_000) }; axis = 0; reset(); side.target = 0f; vt?.recycle(); vt = null; return true }
        }
        vt?.addMovement(e); return true
    }
}
