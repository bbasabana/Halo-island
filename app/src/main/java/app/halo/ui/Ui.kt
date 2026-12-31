package app.halo.ui

import app.halo.core.tr
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.*
import android.widget.*

/** Petites briques d'interface, sans bibliothèque externe. */
object Ui {
    private val Context.d get() = resources.displayMetrics.density
    fun Context.dp(v: Int) = (v * d).toInt()

    fun shape(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }
    private fun press(v: View, base: GradientDrawable) { v.background = RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), base, shape(Color.WHITE, base.cornerRadius)) }

    fun text(c: Context, s: String, size: Float, color: Int = Color.WHITE, face: android.graphics.Typeface = Fonts.regular) = TextView(c).apply { text = s; textSize = size; setTextColor(color); typeface = face }
    fun title(c: Context, s: String) = text(c, s, 21f, Color.WHITE, Fonts.bold).apply { setPadding(0, c.dp(14), 0, c.dp(12)); if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }

    fun chip(c: Context, s: String, strong: Boolean = false, run: () -> Unit) = text(c, s, 14.5f, if (strong) Color.BLACK else Color.WHITE, Fonts.semibold).apply {
        gravity = Gravity.CENTER; setPadding(c.dp(18), 0, c.dp(18), 0); press(this, shape(if (strong) Color.WHITE else 0xE62C2C2E.toInt(), 22 * c.d))
        layoutParams = LinearLayout.LayoutParams(-2, c.dp(44)).apply { marginEnd = c.dp(8) }; setOnClickListener { run() }
    }

    fun field(c: Context, hint: String) = EditText(c).apply { this.hint = hint; setHintTextColor(0xB3FFFFFF.toInt()); setTextColor(Color.WHITE); textSize = 16f; isSingleLine = true; background = shape(0x33FFFFFF, 15 * c.d); setPadding(c.dp(16), 0, c.dp(16), 0) }

    fun menuRow(c: Context, s: String, icon: Int, color: Int, run: () -> Unit) = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(18), 0, c.dp(16), 0); minimumHeight = c.dp(48); press(this, shape(0, 0f)); setOnClickListener { run() }
        addView(text(c, s, 15.5f, color, Fonts.medium), LinearLayout.LayoutParams(0, -2, 1f)); addView(icon(c, icon, color), LinearLayout.LayoutParams(c.dp(21), c.dp(21)))
    }

    fun icon(c: Context, res: Int, color: Int) = ImageView(c).apply { setImageResource(res); imageTintList = ColorStateList.valueOf(color) }

    fun row(c: Context, title: String, sub: String, icon: Int, run: () -> Unit) = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = c.dp(60); setPadding(0, c.dp(8), 0, c.dp(8)); press(this, shape(0, 12 * c.d)); setOnClickListener { run() }
        addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(text(c, title, 15.5f, Color.WHITE, Fonts.medium)); if (sub.isNotEmpty()) addView(text(c, sub, 13f, Tint.GREY)) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(icon(c, icon, Tint.GREY), LinearLayout.LayoutParams(c.dp(22), c.dp(22)))
    }

    fun switch(c: Context, title: String, sub: String, on: Boolean, set: (Boolean) -> Unit): View {
        val s = Switch(c).apply { isChecked = on; isClickable = false; isFocusable = false; background = null
fun oval(color: ColorStateList, w: Int, pad: Int) = android.graphics.drawable.InsetDrawable(GradientDrawable().apply { this.color = color; cornerRadius = 16 * c.d; setSize(c.dp(w), c.dp(31 - 2 * pad)) }, c.dp(pad))
            val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            trackDrawable = oval(ColorStateList(st, intArrayOf(Tint.GREEN, 0xFF48484A.toInt())), 51, 0); thumbDrawable = oval(ColorStateList.valueOf(Color.WHITE), 27, 2); switchMinWidth = c.dp(51) }
        return LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = c.dp(56); setPadding(0, c.dp(8), 0, c.dp(8)); contentDescription = title
            addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(text(c, title, 15.5f, Color.WHITE, Fonts.medium)); if (sub.isNotEmpty()) addView(text(c, sub, 13f, Tint.GREY)) }, LinearLayout.LayoutParams(0, -2, 1f)); addView(s)
            setOnClickListener { s.toggle(); set(s.isChecked) }
        }
    }

    fun slider(c: Context, title: String, min: Float, max: Float, value: Float, set: (Float) -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; setPadding(0, c.dp(8), 0, c.dp(4)); addView(text(c, title, 15.5f, Color.WHITE, Fonts.medium))
        addView(SeekBar(c).apply {
            this.max = 200; progress = ((value - min) / (max - min) * 200).toInt(); setPadding(c.dp(12), c.dp(14), c.dp(12), c.dp(14)); contentDescription = title
            progressTintList = ColorStateList.valueOf(Color.WHITE); thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) set(min + (max - min) * p / 200f) } override fun onStartTrackingTouch(s: SeekBar?) {} override fun onStopTrackingTouch(s: SeekBar?) {} })
        }, LinearLayout.LayoutParams(-1, -2))
    }

    /** Case à toucher : pastille colorée et nom. [on] = null pour un simple bouton. */
    fun tile(c: Context, label: String, icon: Int, color: Int, on: Boolean? = null, run: (LinearLayout) -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(c.dp(2), c.dp(8), c.dp(2), c.dp(8)); press(this, shape(0, 18 * c.d)); contentDescription = label
        val badge = icon(c, icon, Color.WHITE).apply { setPadding(c.dp(14), c.dp(14), c.dp(14), c.dp(14)) }
        addView(badge, LinearLayout.LayoutParams(c.dp(52), c.dp(52))); addView(text(c, label, 12f, Color.WHITE, Fonts.medium).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(7), 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        paintTile(this, color, on != false); setOnClickListener { run(this) }
    }
    fun paintTile(t: LinearLayout, color: Int, on: Boolean) {
        val b = t.getChildAt(0) as ImageView; val pale = Color.luminance(color) > 0.55f
        b.background = shape(if (on) color else Tint.FILL, 17 * t.context.d); b.imageTintList = ColorStateList.valueOf(if (!on) Tint.GREY else if (pale) Color.BLACK else Color.WHITE)
        (t.getChildAt(1) as TextView).setTextColor(if (on) Color.WHITE else Tint.GREY)
    }

    fun grid(c: Context, cols: Int, tiles: List<View>) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        tiles.chunked(cols).forEach { r -> addView(LinearLayout(c).apply { for (i in 0 until cols) addView(r.getOrNull(i) ?: Space(c), LinearLayout.LayoutParams(0, -2, 1f)) }, LinearLayout.LayoutParams(-1, -2)) }
    }

    val PALETTE = listOf(0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF2FD8C4, 0xFF40C8E0, 0xFF409CFF, 0xFF7D7AFF, 0xFFB57BFF, 0xFFFF5FA2, 0xFFFF453A, 0xFFC8A27A, 0xFF9CC4FF, 0xFFFFFFFF, 0xFF8E8E93).map { it.toInt() }
    private val COLORS get() = listOf("Orange", tr("Jaune", "Yellow"), tr("Vert", "Green"), tr("Menthe", "Mint"), "Turquoise", tr("Bleu", "Blue"), "Indigo", tr("Violet", "Purple"), tr("Rose", "Pink"), tr("Rouge", "Red"), tr("Sable", "Sand"), tr("Bleu clair", "Light blue"), tr("Blanc", "White"), tr("Gris", "Grey"))

    /** Rangée de pastilles de couleur. */
    fun colors(c: Context, selected: () -> Int, pick: (Int) -> Unit): View {
        val row = LinearLayout(c); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        PALETTE.forEachIndexed { i, col ->
            row.addView(object : View(c) {
                override fun onDraw(k: android.graphics.Canvas) {
                    val x = width / 2f; val on = selected() == col; p.style = android.graphics.Paint.Style.FILL; p.color = col; k.drawCircle(x, x, if (on) 14 * c.d else 18 * c.d, p)
                    if (on) { p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 2.5f * c.d; p.color = Color.WHITE; k.drawCircle(x, x, 19 * c.d, p) }
                }
            }.apply { contentDescription = COLORS[i]; setOnClickListener { pick(col); for (j in 0 until row.childCount) row.getChildAt(j).invalidate() } }, LinearLayout.LayoutParams(c.dp(48), c.dp(48)))
        }
        return HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    /** Choix unique, façon iPhone. */
    fun segments(c: Context, labels: List<String>, selected: Int, pick: (Int) -> Unit) = LinearLayout(c).apply {
        background = shape(Tint.FILL, 15 * c.d); setPadding(c.dp(3), c.dp(3), c.dp(3), c.dp(3))
        labels.forEachIndexed { i, s -> addView(text(c, s, 14.5f, if (i == selected) Color.BLACK else Color.WHITE, Fonts.semibold).apply { gravity = Gravity.CENTER; if (i == selected) background = shape(Color.WHITE, 12 * c.d); setOnClickListener { pick(i) } }, LinearLayout.LayoutParams(0, c.dp(42), 1f)) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(4); bottomMargin = c.dp(10) }
    }

    fun card(c: Context, vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = shape(0xFF1C1C1E.toInt(), 26 * c.d); setPadding(c.dp(18), c.dp(12), c.dp(18), c.dp(12)); v.forEach { addView(it) }; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = c.dp(14) } }

    /** Rangée défilante de choix ; [draw] peint l'aperçu, l'élément choisi est cerclé. */
    fun choices(c: Context, n: Int, w: Int, h: Int, selected: () -> Int, label: (Int) -> String, draw: (android.graphics.Canvas, Int, Float, Float) -> Unit, pick: (Int) -> Unit): View {
        val row = LinearLayout(c); val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 2.5f * c.d; color = Color.WHITE }; val path = android.graphics.Path()
        for (i in 0 until n) {
            val v = object : View(c) {
                override fun onDraw(k: android.graphics.Canvas) {
                    val m = 4 * c.d; val iw = width - 2 * m; val ih = height - 2 * m
                    k.save(); k.translate(m, m); draw(k, i, iw, ih); k.restore()
                    if (selected() == i) { Ink.squircle(path, m / 2, m / 2, width - m / 2, height - m / 2, 22 * c.d); k.drawPath(path, ring) }
                }
            }
            row.addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; contentDescription = label(i); addView(v, LinearLayout.LayoutParams(c.dp(w), c.dp(h)))
                addView(text(c, label(i), 12.5f, Tint.GREY, Fonts.medium).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(5), 0, c.dp(4)) }, LinearLayout.LayoutParams(c.dp(w), -2))
                setOnClickListener { pick(i); for (j in 0 until row.childCount) (row.getChildAt(j) as ViewGroup).getChildAt(0).invalidate() }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = c.dp(8) })
        }
        return object : HorizontalScrollView(c) {
            private var placed = false
            /** Le choix actif est visible dès l'ouverture, même en fin de rangée. */
            override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); if (!placed && r > l) { placed = true; row.getChildAt(selected())?.let { if (it.right > r - l) scrollTo(it.right - (r - l) + c.dp(8), 0) } } }
        }.apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    @Suppress("DEPRECATION") fun edgeToEdge(w: Window) {
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false) else w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        w.statusBarColor = Color.TRANSPARENT; w.navigationBarColor = Color.TRANSPARENT; w.isNavigationBarContrastEnforced = false
        w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
    }

    @Suppress("DEPRECATION") fun insets(i: WindowInsets): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= 30) i.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()).let { it.top to it.bottom } else i.stableInsetTop to i.stableInsetBottom
    @Suppress("DEPRECATION") fun ime(i: WindowInsets) = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.ime()).bottom else i.systemWindowInsetBottom
}
