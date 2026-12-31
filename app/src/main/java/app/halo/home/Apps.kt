package app.halo.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.LruCache
import app.halo.Halo
import app.halo.Prefs
import app.halo.core.*
import app.halo.ui.Ink

/** Apps installées et icônes redessinées. Chargement en arrière-plan, cache borné. */
object Apps {
    private val infos = HashMap<String, LauncherActivityInfo>()
    var list: List<AppEntry> = emptyList(); private set
    private var watching = false
    private val icons = object : LruCache<String, Bitmap>(16 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 + 1 }
    private val pending = HashSet<String>()
    val STYLES get() = listOf(tr("Couleur", "Color"), tr("Sombre", "Dark"), tr("Teinté", "Tinted"), tr("Verre", "Glass"), tr("D'origine", "Original"), tr("Noir", "Black"), tr("Blanc", "White"), tr("Mono vif", "Vivid mono"), tr("Mono pastel", "Pastel mono"), tr("Mono nuit", "Night mono"))
    /** Ces styles suivent la couleur choisie. */
    fun tinted(style: Int) = style == 2 || style >= 7

    private fun la(c: Context) = c.getSystemService(LauncherApps::class.java)

    fun load(c: Context, done: () -> Unit) {
        if (!watching) {
            watching = true
            la(c.applicationContext).registerCallback(object : LauncherApps.Callback() {
                private fun again() { load(Halo.app) { Halo.changed() } }
                override fun onPackageRemoved(p: String, u: UserHandle) = again()
                override fun onPackageAdded(p: String, u: UserHandle) = again()
                override fun onPackageChanged(p: String, u: UserHandle) { icons.evictAll(); again() }
                override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = again()
                override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = again()
            }, Halo.ui)
        }
        Halo.io.execute {
            val um = c.getSystemService(UserManager::class.java); val map = HashMap<String, LauncherActivityInfo>()
            val all = la(c).profiles.flatMap { u ->
                val serial = um.getSerialNumberForUser(u)
                runCatching { la(c).getActivityList(null, u) }.getOrDefault(emptyList()).map { i ->
                    val key = "${i.componentName.flattenToShortString()}#$serial"; map[key] = i
                    val game = i.applicationInfo.category == ApplicationInfo.CATEGORY_GAME
                    AppEntry(key, i.applicationInfo.packageName, i.label.toString(), Categorizer.of(i.applicationInfo.packageName, if (game) 0 else i.applicationInfo.category))
                }
            }.sortedBy { it.label.lowercase() }
            Halo.ui.post { infos.clear(); infos.putAll(map); list = all; done() }
        }
    }

    fun entry(key: String) = list.firstOrNull { it.key == key }

    fun launch(c: Context, key: String, from: android.view.View, box: RectF) {
        val i = infos[key] ?: return
        val o = android.app.ActivityOptions.makeClipRevealAnimation(from, box.left.toInt(), box.top.toInt(), box.width().toInt(), box.height().toInt())
        runCatching { la(c).startMainActivity(i.componentName, i.user, Rect(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt()), o.toBundle()) }
    }

    fun details(c: Context, key: String) { infos[key]?.let { runCatching { la(c).startAppDetailsActivity(it.componentName, it.user, null, null) } } }
    fun uninstall(c: Context, key: String) { infos[key]?.let { runCatching { c.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${it.applicationInfo.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    fun removable(key: String) = infos[key]?.let { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0 } == true

    /** Téléphone, SMS, navigateur, appareil photo : les apps par défaut de CE téléphone. */
    fun dock(c: Context): List<String> {
        val pm = c.packageManager
        fun of(pkg: String?) = pkg?.let { p -> list.firstOrNull { it.pkg == p }?.key }
        fun by(i: Intent) = of(i.resolveActivity(pm)?.packageName)
        return listOfNotNull(
            of(c.getSystemService(TelecomManager::class.java).defaultDialerPackage) ?: by(Intent(Intent.ACTION_DIAL)),
            of(Telephony.Sms.getDefaultSmsPackage(c)),
            by(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))) ?: list.firstOrNull { "browser" in it.pkg || "chrome" in it.pkg }?.key,
            by(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        ).distinct()
    }

    fun clearIcons() { icons.evictAll() }

    /** Icône prête, ou null le temps de la préparer ; [ready] est alors appelé. */
    fun icon(c: Context, key: String, size: Int, ready: () -> Unit): Bitmap? {
        val style = Prefs.iconStyle; val id = "$key@$size@$style" + if (tinted(style)) "@${Prefs.iconTint}" else ""
        icons[id]?.let { return it }
        val i = infos[key] ?: return null
        if (pending.add(id)) Halo.io.execute {
            val b = runCatching { render(source(c, i), size, style) }.getOrNull()
            Halo.ui.post { pending.remove(id); if (b != null) { icons.put(id, b); ready() }; if (pending.isEmpty()) settle() }
        }
        return null
    }

    /** Lire les icônes ouvre les ressources de chaque app : une fois la série finie, on rend cette mémoire en une seule fois. */
    // Deux passages : le premier libère les ressources, le second les fichiers des apps qu'elles tenaient ouverts.
    private val sweep = Runnable { Halo.io.execute { val r = Runtime.getRuntime(); r.gc(); r.runFinalization(); r.gc() } }
    fun settle() { Halo.ui.removeCallbacks(sweep); Halo.ui.postDelayed(sweep, 2500) }

    private fun full(size: Int, draw: (Canvas) -> Unit) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun Drawable.on(c: Canvas, size: Int, scale: Float) { val e = (size * (scale - 1) / 2).toInt(); setBounds(-e, -e, size + e, size + e); draw(c) }

    /**
     * Icône d'origine de l'app. Samsung renvoie une version déjà découpée et habillée par le thème :
     * on lit donc le fichier de l'app elle-même, et la version du système ne sert que de secours.
     */
    private fun source(c: Context, i: LauncherActivityInfo): Drawable {
        val pm = c.packageManager
        return runCatching {
            val a = if (Build.VERSION.SDK_INT >= 31) i.activityInfo else pm.getActivityInfo(i.componentName, 0)
            pm.getResourcesForApplication(a.applicationInfo).getDrawable(a.iconResource, null)
        }.getOrNull() ?: i.getIcon(0) ?: pm.defaultActivityIcon
    }

    /** Icône d'une app pour l'island et les listes : la vraie, sans l'habillage du thème. Hors du thread principal. */
    fun appIcon(c: Context, pkg: String, size: Int): Bitmap? {
        val pm = c.packageManager
        return runCatching { val a = pm.getApplicationInfo(pkg, 0); render(pm.getResourcesForApplication(a).getDrawable(a.icon, null), size, 4) }.getOrNull() ?: app.halo.ui.Pics.of(runCatching { pm.getApplicationIcon(pkg) }.getOrNull(), size)
    }

    fun self(c: Context) = list.firstOrNull { it.pkg == c.packageName }?.key

    /** Aperçu d'un style, hors cache. À appeler hors du thread principal. */
    fun sample(c: Context, key: String, size: Int, style: Int): Bitmap? = infos[key]?.let { runCatching { render(source(c, it), size, style) }.getOrNull() }.also { Halo.ui.post(::settle) }

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** Image plein cadre, sans marge ni coins vides, quel que soit le format fourni par l'app. */
    private fun square(d: Drawable, size: Int): Bitmap {
        val ad = d as? AdaptiveIconDrawable
        if (ad != null) return full(size) { c -> c.drawColor(Color.WHITE); ad.background?.on(c, size, 1.5f); ad.foreground?.on(c, size, 1.5f) }
        val raw = full(size) { c -> d.on(c, size, 1f) }; val b = IconPixels.bounds(raw.pixels(), size) ?: return raw
        val src = Rect(b.left, b.top, b.right, b.bottom); val p = Paint(Paint.FILTER_BITMAP_FLAG)
        if (b.shaped(size)) {
            // Déjà découpée : agrandie jusqu'au bord, et les coins prolongent sa propre couleur.
            val fit = full(size) { c -> c.drawBitmap(raw, src, Rect(0, 0, size, size), p) }
            val px = fit.pixels(); val edge = IconPixels.plate(px, size) ?: px[size / 2 + size * (size / 12)]
            return full(size) { c -> c.drawColor(edge or 0xFF000000.toInt()); c.drawBitmap(fit, 0f, 0f, p) }
        }
        val pale = IconPixels.tone(raw.pixels()).first < 0.22f
        val k = size * 0.66f / maxOf(b.w, b.h); val w = b.w * k / 2; val h = b.h * k / 2; val m = size / 2f
        return full(size) { c -> if (pale) c.drawColor(0xFFD9DCE3.toInt()) else graphite(c, size); c.drawBitmap(raw, src, RectF(m - w, m - h, m + w, m + h), p) }
    }

    private fun graphite(c: Canvas, size: Int) = c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3C3D45.toInt(), 0xFF1D1D21.toInt(), Shader.TileMode.CLAMP) })
    private fun only(color: Int) = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)

    /** Gris étiré pour que le motif ressorte sur sa plaque. [flip] : noir sur blanc. */
    private fun ink(gain: Float, shift: Float, flip: Boolean): ColorFilter {
        val g = if (flip) -gain else gain; val s = if (flip) 255f - shift else shift
        val row = floatArrayOf(0.3f * g, 0.59f * g, 0.11f * g, 0f, s); return ColorMatrixColorFilter(row + row + row + floatArrayOf(0f, 0f, 0f, 1f, 0f))
    }

    /** Noir et blanc : [dark] = motif blanc sur noir, sinon noir sur blanc. */
    private fun blackWhite(base: Bitmap, px: IntArray, logo: Bitmap?, cut: IntArray?, mono: Drawable?, size: Int, dark: Boolean) = full(size) { c ->
        val fg = if (dark) Color.WHITE else 0xFF111113.toInt(); val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(if (dark) 0xFF0B0B0D.toInt() else 0xFFF4F4F6.toInt())
        when {
            mono != null -> { p.colorFilter = only(fg); c.drawBitmap(full(size) { a -> mono.on(a, size, 1.5f) }, 0f, 0f, p) }
            logo != null -> {
                val (lum, col) = IconPixels.tone(cut!!)
                p.colorFilter = if (col < 0.25f && (lum < 0.25f || lum > 0.75f)) only(fg) else if (dark) ink(0.75f, 90f, false) else ink(0.75f, 0f, false)
                c.drawBitmap(logo, 0f, 0f, p)
            }
            else -> {
                val src = if (IconPixels.tone(px).first > 0.6f) Bitmap.createBitmap(IconPixels.night(px), size, size, Bitmap.Config.ARGB_8888) else base
                p.colorFilter = ink(1.9f, -230f, !dark); c.drawBitmap(src, 0f, 0f, p)
            }
        }
    }

    private fun blend(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())

    /** Une seule couleur : le noir devient la plaque, le blanc devient le motif. */
    private fun recolor(g: Bitmap, style: Int): Bitmap {
        val t = Prefs.iconTint
        val (plate, fg) = when (style) { 2 -> 0xFF26262B.toInt() to t; 7 -> t to if (Color.luminance(t) > 0.36f) 0xFF111114.toInt() else Color.WHITE; 8 -> blend(t, Color.WHITE, 0.72f) to blend(t, Color.BLACK, 0.55f); else -> blend(t, Color.BLACK, 0.8f) to blend(t, Color.WHITE, 0.25f) }
        fun row(p: Int, f: Int) = floatArrayOf((f - p) / 255f, 0f, 0f, 0f, p.toFloat())
        val p = Paint().apply { colorFilter = ColorMatrixColorFilter(row(Color.red(plate), Color.red(fg)) + row(Color.green(plate), Color.green(fg)) + row(Color.blue(plate), Color.blue(fg)) + floatArrayOf(0f, 0f, 0f, 1f, 0f)) }
        return Bitmap.createBitmap(g.width, g.height, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(g, 0f, 0f, p) }
    }

    /** 0 couleur sans plaque blanche, 1 sombre, 2 teinté, 3 verre, 4 d'origine, 5 noir, 6 blanc, 7 à 9 une seule couleur. Jamais de contour. */
    fun render(d: Drawable, size: Int, style: Int): Bitmap {
        val base = square(d, size); val px = base.pixels(); val plate = IconPixels.plate(px, size)
        val wanted = style in 1..3 || style >= 5 || style == 0 && plate != null && IconPixels.light(plate)
        val cut = if (wanted && plate != null) IconPixels.cutout(px, size, plate) else null
        val logo = cut?.let { Bitmap.createBitmap(it, size, size, Bitmap.Config.ARGB_8888) }
        val mono = if (Build.VERSION.SDK_INT >= 33 && (style in 2..3 || style >= 5)) (d as? AdaptiveIconDrawable)?.monochrome else null
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val art = when {
            style >= 7 || style == 2 -> blackWhite(base, px, logo, cut, mono, size, true).let { g -> recolor(g, style).also { g.recycle() } }
            style >= 5 -> blackWhite(base, px, logo, cut, mono, size, style == 5)
            style == 4 || !wanted -> base
            style <= 1 && logo == null -> if (style == 0 || IconPixels.tone(px).let { it.first > 0.5f && it.second < 0.5f }) Bitmap.createBitmap(IconPixels.night(px), size, size, Bitmap.Config.ARGB_8888) else base
            style <= 1 -> full(size) { c ->
                graphite(c, size)
                run {
                    val (lum, col) = IconPixels.tone(cut!!)
                    // Logo noir : passe en blanc. Logo blanc sur plaque vive : prend la couleur de la marque.
                    if (lum < 0.2f && col < 0.25f) p.colorFilter = only(Color.WHITE)
                    else if (lum > 0.8f && col < 0.1f && IconPixels.colorful(plate!!) && lum(plate) > 0.25f) p.colorFilter = only(plate or 0xFF000000.toInt())
                    c.drawBitmap(logo!!, 0f, 0f, p)
                }
            }
            else -> full(size) { c ->
                c.drawColor(0x4DFFFFFF)
                if (mono != null) { p.colorFilter = only(Color.WHITE); c.drawBitmap(full(size) { a -> mono.on(a, size, 1.5f) }, 0f, 0f, p) }
                else { p.colorFilter = duotone(Color.WHITE); c.drawBitmap(logo ?: base, 0f, 0f, p) }
            }
        }
        val out = full(size) { c ->
            val path = Path(); val e = size * 0.02f; Ink.squircle(path, e, e, size - e, size - e, size * 0.235f)
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        }
        // Les étapes intermédiaires ne servent plus : on n'attend pas le ramasse-miettes.
        art.recycle(); base.recycle(); logo?.recycle()
        return out
    }

    private fun lum(p: Int) = IconPixels.tone(intArrayOf(p or 0xFF000000.toInt())).first

    private fun duotone(color: Int): ColorFilter {
        fun row(ch: Int) = (ch / 255f).let { floatArrayOf(0.35f * it, 0.55f * it, 0.25f * it, 0f, 60f * it) }
        return ColorMatrixColorFilter(row(Color.red(color)) + row(Color.green(color)) + row(Color.blue(color)) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
    }
}
