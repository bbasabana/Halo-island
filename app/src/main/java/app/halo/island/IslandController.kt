package app.halo.island

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import app.halo.*
import app.halo.core.*
import app.halo.service.TimerCenter
import app.halo.ui.Pics
import app.halo.ui.Tint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ce qui porte l'island : fenêtre système, ou aperçu dans l'app. */
interface IslandHost {
    fun resize(w: Int, h: Int)
    fun reply(send: ((String) -> Unit)?)
    val service: AccessibilityService? get() = null
}

/** Relie le moteur, la vue et les gestes. */
class IslandController(private val ctx: Context, val view: IslandView, private val engine: IslandEngine, private val surface: IslandHost) : IslandView.Host {
    private val deadline = Runnable { engine.tick(now()); render() }
    private fun now() = System.currentTimeMillis()

    init { view.host = this }

    fun render() {
        Halo.ui.removeCallbacks(deadline)
        view.show(withUnread(discreet(engine.state)))
        if (engine.nextDeadline > 0) Halo.ui.postDelayed(deadline, (engine.nextDeadline - now()).coerceAtLeast(16))
    }

    fun stop() { Halo.ui.removeCallbacks(deadline) }

    /** Une seule activité affichée : les notifications en attente prennent la bulle de droite. */
    private fun withUnread(s: IslandState): IslandState {
        if (s.mode != Mode.COMPACT || s.side != null) return s
        val n = unread().firstOrNull() ?: return s
        return s.copy(side = IslandEvent("unread", Kind.NOTIFICATION, n.title, art = n.icon))
    }

    override fun unread() = if (surface.service == null) emptyList() else Halo.unread()
    private fun seen() { Prefs.seenAt = now() }

    private val tints = java.util.WeakHashMap<android.graphics.Bitmap, Int>()

    private fun lines() = unread().take(3).map { n ->
        val hide = n.sensitive && Prefs.hideLocked && Halo.locked; val name = appName(n.pkg); val min = (now() - n.time) / 60_000
        val age = if (min < 1) "maintenant" else if (min < 60) "$min min" else if (min < 1440) "${min / 60} h" else "${min / 1440} j"
        IslandView.Line(if (hide) name else n.title.ifEmpty { name }, if (hide) tr("Contenu masqué", "Content hidden") else n.text, n.icon, if (hide || n.title == name || n.title.isEmpty()) age else "$name · $age", n.icon?.let { tints.getOrPut(it) { Pics.accent(it) } } ?: Tint.GREY, IslandAction(tr("Ouvrir", "Open")) { engine.collapse(now()); n.open() })
    }

    private fun appName(p: String) = runCatching { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } }.getOrDefault("Notification")

    /** Téléphone verrouillé : on annonce l'app, jamais le contenu. */
    private fun discreet(s: IslandState): IslandState {
        val m = s.main ?: return s
        if (!m.sensitive || !Prefs.hideLocked || !Halo.locked) return s
        val label = m.pkg?.let { p -> runCatching { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } }.getOrNull() } ?: "Notification"
        return s.copy(main = m.copy(title = label, text = tr("Contenu masqué", "Content hidden"), kind = if (m.kind == Kind.CODE) Kind.MESSAGE else m.kind, actions = emptyList(), art = m.payload ?: m.art, payload = null))
    }

    override fun onTap(state: IslandState, side: Boolean) {
        when (state.mode) {
            Mode.IDLE -> { engine.openHub(now()); render() }
            Mode.COMPACT -> if (side || Prefs.tapExpands) { engine.expand(now(), side); render() } else open(state.main)
            Mode.BANNER -> { val e = state.main ?: return; if (e.kind.ongoing || e.open == null) { engine.expand(now()); render() } else open(e) }
            Mode.EXPANDED -> open(state.main)
            Mode.HUB -> {}
        }
    }

    private fun open(e: IslandEvent?) { val run = e?.open ?: return; engine.collapse(now()); render(); runCatching(run) }

    override fun onLongPress(state: IslandState) {
        when (state.mode) {
            Mode.IDLE -> engine.openHub(now())
            Mode.COMPACT -> if (Prefs.tapExpands) engine.openHub(now()) else engine.expand(now())
            Mode.BANNER -> engine.expand(now())
            else -> return
        }
        render()
    }

    override fun onSwipe(state: IslandState, dx: Int, dy: Int) {
        when {
            dy > 0 && state.mode == Mode.IDLE -> surface.service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            dy > 0 && (state.mode == Mode.COMPACT || state.mode == Mode.BANNER) -> { engine.expand(now()); render() }
            // Sur le côté, au repos : les notifications sont vues, l'island redevient calme.
            dx != 0 && state.mode == Mode.IDLE -> { seen(); render() }
            dy < 0 -> { closeReply(); engine.collapse(now()); render() }
            dx != 0 && state.mode != Mode.IDLE -> { closeReply(); engine.hide(now()); render() }
        }
    }

    override fun onOutside() { if (engine.state.mode == Mode.EXPANDED || engine.state.mode == Mode.HUB) { closeReply(); engine.collapse(now()); render() } }

    override fun onAction(event: IslandEvent?, action: IslandAction) {
        val send = event?.let { Halo.replies[it.key] }
        if (action.role == Role.REPLY && send != null) {
            if (engine.state.mode != Mode.EXPANDED) { engine.expand(now()); render() }
            view.replying = true
            surface.reply { text -> runCatching { send(text) }; closeReply(); engine.collapse(now()); render() }
            return
        }
        runCatching { action.run() }
        val k = event?.kind
        if (engine.state.mode != Mode.HUB && k != Kind.MEDIA && (k == null || !k.ongoing || action.role == Role.NEUTRAL && k == Kind.TRANSFER)) engine.collapse(now())
        render()
    }

    private fun closeReply() { if (view.replying) { view.replying = false; surface.reply(null) } }

    override fun onBounds(widthPx: Int, heightPx: Int) = surface.resize(widthPx, heightPx)

    /** Panneau rapide : appui long sur l'island. */
    override fun hub(): IslandView.Hub {
        val audio = ctx.getSystemService(AudioManager::class.java); val nm = ctx.getSystemService(NotificationManager::class.java)
        fun on(b: Boolean) = if (b) Role.POSITIVE else Role.NEUTRAL
        fun global(a: Int): () -> Unit = {
            engine.collapse(now()); render()
            // L'island se referme avant la capture ou le verrouillage.
            Halo.ui.postDelayed({ surface.service?.performGlobalAction(a) }, 420)
        }
        val ringer = audio.ringerMode; val dnd = nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        val battery = ctx.getSystemService(BatteryManager::class.java); val waiting = unread().size
        val tiles = listOf(
            IslandAction(tr("Lampe", "Torch"), R.drawable.ic_flashlight_on, on(Torch.on), if (Torch.on) tr("Allumée", "On") else tr("Éteinte", "Off"), Tint.YELLOW) { Torch.toggle(ctx) },
            IslandAction(tr("Son", "Sound"), when (ringer) { AudioManager.RINGER_MODE_NORMAL -> R.drawable.ic_volume_up; AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_vibration; else -> R.drawable.ic_volume_off },
                on(ringer == AudioManager.RINGER_MODE_NORMAL), when (ringer) { AudioManager.RINGER_MODE_NORMAL -> tr("Sonnerie", "Ring"); AudioManager.RINGER_MODE_VIBRATE -> tr("Vibreur", "Vibrate"); else -> tr("Silencieux", "Silent") }, Tint.GREEN) {
                audio.ringerMode = if (ringer == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            },
            IslandAction(tr("Concentration", "Focus"), R.drawable.ic_bedtime, on(dnd), if (dnd) tr("Activée", "On") else tr("Désactivée", "Off"), Tint.INDIGO) {
                if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(if (dnd) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                else { engine.collapse(now()); launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            },
            IslandAction(tr("Capture", "Screenshot"), R.drawable.ic_screenshot, note = tr("Prendre l'écran", "Take a screenshot"), tint = Tint.TEAL, run = global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)),
        )
        return IslandView.Hub(SimpleDateFormat(tr("EEEE d MMMM", "EEEE, MMMM d"), Lang.locale).format(Date()).replaceFirstChar { it.titlecase() }, battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100), battery.isCharging,
            tiles, listOf(timer(5), timer(15), timer(30)), IslandAction(tr("Verrouiller", "Lock"), R.drawable.ic_lock, run = global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)), IslandAction(tr("Tout vu", "Mark all seen")) { seen() }, lines(), waiting)
    }

    private fun timer(min: Int) = IslandAction("$min min", R.drawable.ic_timer) { engine.collapse(now()); TimerCenter.start(ctx, min * 60_000L) }

    companion object {
        fun launch(ctx: Context, i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

        fun send(ctx: Context, pi: PendingIntent?, fill: Intent? = null) {
            if (pi == null) return
            runCatching {
                val o = ActivityOptions.makeBasic()
                if (Build.VERSION.SDK_INT >= 34) o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(ctx, 0, fill, null, null, null, o.toBundle())
            }
        }
    }
}

object Torch {
    var on = false; private set
    private var id: String? = null
    val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (id == null) id = cameraId
            if (cameraId != id || on == enabled) return
            on = enabled
            if (enabled) Halo.post(IslandEvent("torch", Kind.TORCH, tr("Lampe torche", "Torch"), tr("Allumée", "On"), actions = listOf(IslandAction(tr("Éteindre", "Turn off"), R.drawable.ic_flashlight_on, Role.DESTRUCTIVE) { toggle(Halo.app) })))
            else Halo.remove("torch")
            Halo.onEngine?.invoke(); Halo.changed()
        }
    }
    fun toggle(c: Context) { val cam = id ?: return; runCatching { c.getSystemService(CameraManager::class.java).setTorchMode(cam, !on) } }
}
