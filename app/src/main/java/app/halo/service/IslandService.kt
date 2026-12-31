package app.halo.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import app.halo.Halo
import app.halo.Prefs
import app.halo.core.*
import app.halo.island.*
import app.halo.ui.Tint

/**
 * Porte la fenêtre de l'island. L'accessibilité sert uniquement à dessiner au-dessus de la barre
 * d'état et de l'écran verrouillé : le service ne demande aucun événement et ne lit aucun écran.
 */
class IslandService : AccessibilityService(), IslandHost {
    override val service get() = this
    private lateinit var wm: WindowManager
    private lateinit var ctx: Context
    private var root: FrameLayout? = null
    private var view: IslandView? = null
    private var control: IslandController? = null
    private var system: SystemSource? = null
    private var input: EditText? = null
    private var density = 0
    private val lp = WindowManager.LayoutParams(
        1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; title = "Halo" }

    private val prefs = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k in setOf("scale", "width", "x", "y", "hideIdle")) measure() else if (k == "motif" || k == "country") view?.invalidate() }

    override fun onServiceConnected() {
        if (Halo.safeMode || view != null) return
        density = resources.configuration.densityDpi
        // Le gestionnaire de fenêtres du service porte lui-même le jeton d'accessibilité, sur toutes les versions.
        ctx = this; wm = getSystemService(WindowManager::class.java)
        val v = IslandView(ctx); view = v
        val box = FrameLayout(ctx).apply { addView(v, FrameLayout.LayoutParams(-1, -1)) }; root = box
        lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) lp.fitInsetsTypes = 0
        // Un toucher hors de la fenêtre arrive au conteneur, jamais à ses enfants.
        @Suppress("ClickableViewAccessibility") box.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) control?.onOutside(); false }
        runCatching { wm.addView(box, lp) }.onFailure { root = null; view = null; return }
        control = IslandController(ctx, v, Halo.engine, this)
        measure()
        Halo.onEngine = { visibility(); control?.render() }
        Halo.onDream = { measure(); control?.render() }
        Prefs.sp.registerOnSharedPreferenceChangeListener(prefs)
        system = SystemSource(this) { on -> refresh(on) }.also { it.start() }
        TimerCenter.show(); NotifService.instance?.replay()
        control?.render(); app.halo.ui.SetupActivity.comeBack(this)
    }

    private fun refresh(screenOn: Boolean) {
        val pm = getSystemService(PowerManager::class.java)
        view?.ambientMs = EnergyPolicy.ambientFrameMs(screenOn, pm.isPowerSaveMode, Halo.thermal)
        view?.active = screenOn
        val m = Halo.engine.state.mode
        if (screenOn) control?.render() else if (m == Mode.EXPANDED || m == Mode.HUB) control?.onOutside()
    }

    private val landscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** Toujours visible en portrait ; s'efface en paysage, sauf appel et alarme. */
    private fun visibility() {
        val show = Halo.engine.state.visible(landscape)
        view?.visibility = if (show) View.VISIBLE else View.INVISIBLE
        val touch = if (show) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (touch != lp.flags) { lp.flags = touch; update() }
    }

    private fun measure() {
        val v = view ?: return
        val d = resources.displayMetrics.density; val screen = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point(); @Suppress("DEPRECATION") screen.getRealSize(p); val w = p.x / d
        @Suppress("DiscouragedApi", "InternalInsetResource") val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val bar = if (id != 0) resources.getDimensionPixelSize(id) / d else 28f
        val hole = screen.cutout?.boundingRectTop?.takeIf { !it.isEmpty }?.let { Box(it.left / d, it.top / d, it.right / d, it.bottom / d) }
        val g = Geometry(w, hole, bar, Prefs.geometry)
        lp.x = ((g.centerX - w / 2) * d).toInt()
        v.hidePill = Prefs.hideIdle || Halo.dreaming
        v.geo = g
        visibility()
    }

    override fun resize(w: Int, h: Int) {
        if (lp.width == w && lp.height == h) return
        lp.width = w; lp.height = h; update()
    }

    private fun update() { root?.let { if (it.isAttachedToWindow) runCatching { wm.updateViewLayout(it, lp) } } }

    override fun reply(send: ((String) -> Unit)?) {
        val box = root ?: return; val v = view ?: return; val d = resources.displayMetrics.density
        input?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); box.removeView(it) }; input = null
        lp.flags = if (send == null) lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE else lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        update()
        if (send == null) return
        val et = EditText(ctx).apply {
            hint = tr("Répondre…", "Reply…"); setTextColor(Color.WHITE); setHintTextColor(Tint.GREY); textSize = 15f; isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEND
            background = GradientDrawable().apply { setColor(Tint.FILL); cornerRadius = 21 * d }
            setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
            setOnEditorActionListener { t, _, _ -> t.text.toString().trim().takeIf { it.isNotEmpty() }?.let(send); true }
            alpha = 0f
        }
        input = et
        // Attend que la vue ait calculé la place du champ.
        v.postDelayed({
            val b = v.replyBox; if (input !== et || b.isEmpty) return@postDelayed
            box.addView(et, FrameLayout.LayoutParams(b.width().toInt(), b.height().toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (v.geo.top * d + b.top).toInt() })
            et.animate().alpha(1f).setDuration(160).start(); et.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(et, 0)
        }, 220)
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        // Zoom d'affichage modifié : toutes les tailles changent, on repart proprement.
        if (view != null && c.densityDpi != density) { shutdown(); onServiceConnected() } else measure()
    }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(i: android.content.Intent?): Boolean { shutdown(); return super.onUnbind(i) }
    override fun onDestroy() { shutdown(); super.onDestroy() }

    private fun shutdown() {
        app.halo.ui.LockActivity.disarm()
        Halo.onEngine = null; Halo.onDream = null; Halo.engine.clear(); control?.stop(); control = null
        system?.stop(); system = null
        Prefs.sp.unregisterOnSharedPreferenceChangeListener(prefs)
        root?.let { runCatching { wm.removeViewImmediate(it) } }; root = null; view = null
    }
}
