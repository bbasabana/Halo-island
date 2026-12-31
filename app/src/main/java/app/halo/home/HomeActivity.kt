package app.halo.home

import android.app.Activity
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.island.IslandController
import app.halo.island.MediaInfo
import app.halo.service.Web
import app.halo.ui.*
import java.text.Normalizer
import kotlin.math.ceil

/** Écran d'accueil Halo. Le fond d'écran du téléphone reste visible derrière, sans jamais y toucher. */
class HomeActivity : Activity(), HomeView.Host {
    private lateinit var root: FrameLayout; private lateinit var home: HomeView; private lateinit var library: LinearLayout
    private lateinit var search: EditText; private lateinit var categories: CategoryGrid; private lateinit var results: AppGrid
    private lateinit var bar: LinearLayout
    private var sheet: View? = null; private var under: View? = null; private var menu: View? = null
    private var hosted: AppWidgetHost? = null
    private var pendingId = -1
    private var english = false
    private var progress = -1f
    private var wasLocked = false
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private val onChanged: () -> Unit = { sync(); home.refreshWidgets(); sheet?.let(::refresh) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Halo.language(); english = Lang.english
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        Ui.edgeToEdge(window)
        home = HomeView(this).also { it.host = this }
        categories = CategoryGrid(this, ::launch, { c, l -> openSheet(c.label, l.map { it.key }, null, RectF(home.width / 2f, home.height / 2f, home.width / 2f, home.height / 2f)) }, { k, box -> menu(AppItem(k), false, box, true) })
        results = AppGrid(this, ::launch) { k, box -> menu(AppItem(k), false, box, true) }.apply { visibility = View.GONE }
        search = Ui.field(this, tr("Rechercher une app", "Search apps")).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable) = filter(e.toString())
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
            setOnEditorActionListener { _, _, _ -> results.apps.firstOrNull()?.let { a -> launch(a.key, RectF(0f, 0f, 1f, 1f)) }; true }
        }
        library = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.INVISIBLE; setBackgroundColor(0x73000000)
            addView(search, LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(dp(16), dp(12), dp(16), dp(12)) })
            addView(FrameLayout(context).apply { addView(categories); addView(results) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER; visibility = View.GONE
            addView(Ui.chip(context, "Widgets") { widgetSheet() }); addView(Ui.chip(context, tr("Réglages", "Settings")) { startActivity(Intent(context, MainActivity::class.java).putExtra("tab", 1)) }); addView(Ui.chip(context, "OK", true) { home.editing = false })
        }
        root = object : FrameLayout(this) {
            private var sx = 0f; private var sy = 0f
            /** Depuis la bibliothèque, un geste vers la droite ramène à l'accueil. */
            override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { sx = e.x; sy = e.y; if (menu != null && !hit(menu!!, e)) { closeMenu(); return false } }
                if (sheet == null && progress >= 1f && e.actionMasked == MotionEvent.ACTION_MOVE && e.x - sx > 28 * d && kotlin.math.abs(e.y - sy) < (e.x - sx) * 0.7f) { closeLibrary(); return true }
                return false
            }
            private fun hit(v: View, e: MotionEvent) = e.x in v.x..v.x + v.width && e.y in v.y..v.y + v.height
        }.apply { addView(home); addView(library); addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP)) }
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, i ->
            val (t, bo) = Ui.insets(i); home.insetTop = t; home.insetBottom = bo
            library.setPadding(0, t, 0, Ui.ime(i).coerceAtLeast(bo)); bar.setPadding(0, t + dp(2), 0, 0); home.requestLayout(); home.invalidate(); i
        }
        if (!Halo.safeMode) hosted = AppWidgetHost(applicationContext, 0x4A10)
        Prefs.layout?.let(LayoutCodec::decode)?.let { home.layout = it }
        Halo.watch(onChanged)
        Apps.load(this) { sync(); rebuildHosted() }
        home.playEntrance(); if (b == null && intent.getBooleanExtra("widgets", false)) home.postDelayed({ widgetSheet() }, 600)
    }

    override fun onDestroy() { Halo.unwatch(onChanged); super.onDestroy() }
    override fun onStart() {
        super.onStart(); runCatching { hosted?.startListening() }
        // La lampe se commande aussi depuis l'accueil, même si l'island est arrêtée.
        runCatching { getSystemService(android.hardware.camera2.CameraManager::class.java).registerTorchCallback(app.halo.island.Torch.callback, Halo.ui) }
    }
    override fun onStop() { super.onStop(); runCatching { hosted?.stopListening() }; closeMenu() }

    override fun onResume() {
        super.onResume(); if (english != Lang.english) return recreate()
        // Le réglage a pu changer dans l'app Halo pendant l'absence.
        Prefs.layout?.let(LayoutCodec::decode)?.let { if (it != home.layout) { home.layout = it; rebuildHosted() } }
        if (SetupActivity.pending(this)) resumeGuide() else { keepAsHome(); lockChoice() }; home.resumed = true; Web.refresh(items()); if (wasLocked) home.playEntrance(); wasLocked = false
    }

    /** Certains téléphones passent à l'accueil dès qu'il est choisi : le guide revient tout de suite, sinon il se propose une fois. */
    private fun resumeGuide() {
        if (Halo.locked || asked) return
        asked = true; home.postDelayed({ if (!isFinishing && home.resumed && sheet == null && SetupActivity.pending(this)) if (SetupActivity.busy()) SetupActivity.comeBack(this) else bottomSheet { col ->
            col.addView(Ui.title(this, tr("Terminer la mise en route ?", "Finish setting up?"))); col.addView(Ui.text(this, tr("Il reste quelques étapes, une minute suffit.", "A few steps are left, it takes a minute."), 14.5f, Tint.GREY).apply { setPadding(0, 0, 0, dp(16)) })
            col.addView(LinearLayout(this).apply { addView(Ui.chip(context, tr("Plus tard", "Later")) { Prefs.setupDone = true; closeSheet() }); addView(Ui.chip(context, tr("Continuer", "Continue"), true) { closeSheet(); startActivity(Intent(context, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) })
        } }, 500)
    }

    /** Ouvert avec « Une seule fois » : Android oublierait ce choix, on propose de le garder. */
    private fun keepAsHome() {
        if (asked || !intent.hasCategory(Intent.CATEGORY_HOME) || Halo.locked || held(this)) return
        asked = true
        home.postDelayed({ if (!isFinishing && home.resumed && sheet == null) bottomSheet { col ->
            col.addView(Ui.title(this, tr("Garder Halo comme accueil ?", "Keep Halo as your home screen?"))); col.addView(Ui.text(this, tr("Il démarrera tout seul, même après un redémarrage. Tu pourras revenir à ton ancien accueil dans Halo → Accueil.", "It will start on its own, even after a restart. You can go back to your previous home screen in Halo → Home."), 14.5f, Tint.GREY).apply { setPadding(0, 0, 0, dp(16)) })
            col.addView(LinearLayout(this).apply { addView(Ui.chip(context, tr("Plus tard", "Later")) { closeSheet() }); addView(Ui.chip(context, tr("Garder Halo", "Keep Halo"), true) { closeSheet(); choose(this@HomeActivity) }) })
        } }, 900)
    }

    /** L'écran verrouillé Halo vient avec l'accueil Halo ; on le dit une fois, et chacun garde ce qu'il veut. */
    private fun lockChoice() {
        if (Prefs.lockTold || Halo.locked || Halo.onEngine == null || !held(this)) return
        home.postDelayed({ if (!Prefs.lockTold && !isFinishing && home.resumed && sheet == null) { Prefs.lockTold = true; bottomSheet { col ->
            col.addView(Ui.title(this, tr("Ton écran verrouillé", "Your lock screen"))); col.addView(Ui.text(this, tr("Il apparaît quand tu appuies sur le bouton Power. Ton empreinte ou ton code reste obligatoire. Tu peux changer dans Halo → Écran.", "It appears when you press the power button. Your fingerprint or PIN is still required. You can change it in Halo → Screen."), 14.5f, Tint.GREY).apply { setPadding(0, 0, 0, dp(10)) })
            fun set(on: Boolean, style: Int) { Prefs.lockStyle = style; Prefs.lockScreen = on; if (on && style == 1) Web.board(); closeSheet(); toast(if (on) tr("C'est réglé : verrouille le téléphone pour voir", "All set: lock your phone to see it") else tr("L'écran du téléphone est gardé", "Keeping the phone's own screen")) }
            col.addView(pick(tr("Horloge Halo", "Halo clock"), tr("Grande heure, ta photo et tes notifications", "Large time, your photo and your notifications"), Prefs.lockScreen && Prefs.lockStyle == 0) { set(true, 0) })
            col.addView(pick(tr("Actualité", "News"), tr("Les articles de ${Prefs.stars.joinToString { Feeds.name(it) }}, à faire glisser", "Articles from ${Prefs.stars.joinToString { Feeds.name(it) }}, swipe to browse"), Prefs.lockScreen && Prefs.lockStyle == 1) { set(true, 1) })
            col.addView(pick(tr("Celui du téléphone", "The phone's own"), tr("Halo n'affiche rien quand c'est verrouillé", "Halo shows nothing while locked"), !Prefs.lockScreen) { set(false, Prefs.lockStyle) })
        } } }, 1400)
    }

    override fun onPause() { super.onPause(); home.resumed = false; wasLocked = Halo.locked || !getSystemService(android.os.PowerManager::class.java).isInteractive }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.hasCategory(Intent.CATEGORY_HOME)) { closeMenu(); closeSheet(); closeSheet(); closeLibrary(); home.home() }; if (i.hasExtra("read")) home.more.articles("").let { l -> l.getOrNull(i.getIntExtra("read", 0))?.let { n -> home.postDelayed({ read(l, n) }, 500) } }; if (i.getBooleanExtra("widgets", false)) home.postDelayed({ widgetSheet(); val at = i.getIntExtra("at", 0); if (at > 0) home.postDelayed({ ((sheet as? ViewGroup)?.getChildAt(0) as? ScrollView)?.scrollTo(0, dp(at)) }, 900) }, 350) }

    @Deprecated("Deprecated in Java") override fun onBackPressed() { back() }
    private fun back() { when { menu != null -> closeMenu(); sheet != null -> closeSheet(); home.editing -> home.editing = false; progress > 0 -> closeLibrary(); else -> home.home() } }

    private fun sync() {
        if (Apps.list.isEmpty()) return
        val saved = Prefs.layout?.let(LayoutCodec::decode)
        val next = (saved?.let { LayoutEditor.prune(it, Apps.list.mapTo(HashSet()) { a -> a.key }) } ?: organize(this, Prefs.template)).let { l ->
            // Halo doit rester trouvable depuis son propre accueil, pour pouvoir en changer.
            val me = Apps.self(this); if (me == null || Prefs.sp.getBoolean("selfShown", false)) l else { Prefs.sp.edit().putBoolean("selfShown", true).apply(); if (me in l.allKeys()) l else LayoutEditor.add(l, AppItem(me), 1, 1) }
        }
        if (next != saved) Prefs.layout = LayoutCodec.encode(next)
        if (next != home.layout) home.layout = next
        Web.refresh(items()); categories.set(Apps.list); filter(search.text.toString()); home.invalidate()
    }

    private fun items() = home.layout.pages.flatten().mapNotNull { it.item as? WidgetItem }

    // --- Accueil ---

    override fun launch(key: String, box: RectF) { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0); Apps.launch(this, key, root, box); closeSheet() }
    override fun openFolder(folder: FolderItem, box: RectF) = openSheet(Category.folder(folder.name), folder.apps, folder.id, box)
    override fun changed(layout: HomeLayout) { Prefs.layout = LayoutCodec.encode(layout); Web.refresh(items()) }
    override fun removed(item: Item) { if (item is HostedItem) { hosted?.deleteAppWidgetId(item.widgetId); home.findViewWithTag<View>(item.id)?.let(home::removeView) } }
    override fun editing(on: Boolean) {
        // L'accueil recule un peu : les boutons du haut ne couvrent plus la première ligne.
        val k = if (on) 0.95f else 1f; home.pivotX = home.width / 2f; home.pivotY = home.height.toFloat(); home.animate().scaleX(k).scaleY(k).setDuration(260).setInterpolator(android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start()
        bar.visibility = if (on) View.VISIBLE else View.GONE; if (on) { bar.alpha = 0f; bar.animate().alpha(1f).setDuration(200).start() } }

    override fun resized() = rebuildHosted()

    override fun tapWidget(item: WidgetItem, box: RectF, x: Float, y: Float) {
        fun go(i: Intent) = IslandController.launch(this, i)
        when (item.type) {
            WidgetType.SEARCH -> google(x > box.right - 60 * d)
            WidgetType.CLOCK, WidgetType.DIGITAL, WidgetType.SMART, WidgetType.CITIES, WidgetType.DUO -> go(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            WidgetType.CALENDAR -> go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            WidgetType.BATTERY -> go(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            WidgetType.SYSTEM -> go(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            WidgetType.BIGDATE, WidgetType.WEEK -> go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            WidgetType.WEATHER -> { Web.refresh(listOf(item)); clockSheet(item.id) }
            WidgetType.SPORT -> if (home.more.sportRefresh(box, x, y)) { Web.refresh(listOf(item), true); toast(if (Web.online(this)) tr("Mise à jour…", "Updating…") else tr("Pas de connexion", "No connection")) } else if (y < box.top + 46 * d && Leagues.picks(item.opt).size > 1) home.turnNews() else styleSheet(item.id)
            WidgetType.NEWS -> if (home.more.newsRefresh(box, x, y)) { Web.refresh(listOf(item), true); toast(if (Web.online(this)) tr("Mise à jour…", "Updating…") else tr("Pas de connexion", "No connection")) }
                else if (home.more.newsList(box, x, y) || y < home.more.newsRows(box, item.opt).first().top) allNews(NewsOpt.zone(item.opt)) else home.more.newsAt(box, item.opt, item.id, x, y)?.let { read(home.more.articles(item.opt), it, NewsOpt.zone(item.opt)) }
            WidgetType.TOGGLE -> when (item.opt.toIntOrNull() ?: 0) {
                1 -> go(Intent(android.provider.Settings.Panel.ACTION_WIFI)); 2 -> go(Intent(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY)); 3 -> go(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); else -> app.halo.island.Torch.toggle(this)
            }
            WidgetType.SOUND -> { ringer(((x - box.left) / box.width() * 3).toInt().coerceIn(0, 2)); home.refreshWidgets() }
            WidgetType.APPS -> { val l = home.more.appKeys(item.opt); if (l.isEmpty()) appsSheet(item.id) else { val i = ((x - box.left) / box.width() * l.size).toInt().coerceIn(0, l.lastIndex); val w = box.width() / l.size; launch(l[i], RectF(box.left + i * w, box.top, box.left + (i + 1) * w, box.bottom)) } }
            WidgetType.NOTE -> noteSheet(item.id)
            WidgetType.QUOTE -> lookSheet()
            WidgetType.COMPASS -> {}
            WidgetType.PHOTO -> startActivity(Intent(this, MainActivity::class.java).putExtra("tab", 2))
            WidgetType.MUSIC -> { val m = Halo.media; val i = m?.payload as? MediaInfo; when (home.musicControls(box).indexOfFirst { it.contains(x, y) }) { 0 -> i?.prev?.invoke(); 1 -> i?.toggle?.invoke(); 2 -> i?.next?.invoke(); else -> m?.open?.invoke() } }
        }
    }

    /** Le mode silencieux complet demande une autorisation d'Android : on ouvre l'écran si elle manque. */
    private fun ringer(mode: Int) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (mode == 0 && !nm.isNotificationPolicyAccessGranted) { toast(tr("Autorise Halo pour passer en silencieux", "Allow Halo to switch to silent mode")); IslandController.launch(this, Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return }
        runCatching { getSystemService(android.media.AudioManager::class.java).ringerMode = mode }
    }

    /** Barre Google : ouvre la recherche, ou le micro à droite. */
    private fun google(voice: Boolean) {
        val tries = if (voice) listOf(Intent("android.speech.action.WEB_SEARCH").setPackage(GOOGLE), Intent(Intent.ACTION_VOICE_COMMAND)) else listOf(Intent("android.search.action.GLOBAL_SEARCH").setPackage(GOOGLE), Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE), Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com")))
        if (tries.none { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }) toast(tr("L'app Google n'est pas disponible", "The Google app is not available"))
    }

    override fun onLibrary(progress: Float) {
        if (progress == this.progress) return
        this.progress = progress
        library.visibility = if (progress > 0f) View.VISIBLE else View.INVISIBLE; library.translationX = (1 - progress) * home.width
        // Parallaxe du fond, s'il la gère.
        root.windowToken?.let { runCatching { WallpaperManager.getInstance(this).setWallpaperOffsets(it, progress, 0.5f) } }
    }

    override fun search() { home.showLibrary(); search.postDelayed({ search.requestFocus(); getSystemService(InputMethodManager::class.java).showSoftInput(search, 0) }, 260) }

    private fun closeLibrary() { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0); search.setText(""); search.clearFocus(); home.goTo(home.layout.pages.lastIndex) }

    private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    private fun filter(q: String) {
        val t = plain(q.trim()); results.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE; categories.visibility = if (t.isEmpty()) View.VISIBLE else View.GONE
        if (t.isNotEmpty()) results.apps = Apps.list.filter { plain(it.label).contains(t) }.sortedBy { !plain(it.label).startsWith(t) }
    }

    // --- Dossier et feuilles ---

    override fun tick() = Web.refresh(items())
    private fun blur(on: Boolean) { home.covered = on; if (Build.VERSION.SDK_INT >= 31) { val e = if (on) RenderEffect.createBlurEffect(22 * d, 22 * d, Shader.TileMode.CLAMP) else null; home.setRenderEffect(e); library.setRenderEffect(e) } }

    private fun openSheet(title: String, keys: List<String>, folderId: String?, from: RectF) {
        closeSheet(); val entries = keys.mapNotNull(Apps::entry)
        val grid = AppGrid(this, ::launch) { k, box -> val l = IntArray(2).also { sheet?.findViewWithTag<View>("grid")?.getLocationInWindow(it) }; box.offset(l[0].toFloat(), l[1].toFloat()); menu(AppItem(k), false, box, folderId == null, folderId) }.apply { apps = entries; tag = "grid" }
        val name = Ui.field(this, tr("Dossier", "Folder")).apply { setText(title); background = null; gravity = Gravity.CENTER; textSize = 26f; typeface = Fonts.bold; isEnabled = folderId != null; imeOptions = EditorInfo.IME_ACTION_DONE; setTextColor(Color.WHITE) }
        val panel = FrameLayout(this).apply { background = Ui.shape(0x4DFFFFFF, 36 * d); clipToOutline = true; setPadding(dp(8), dp(16), dp(8), dp(4)); addView(grid) }
        val h = (minOf((entries.size + 3) / 4, 5) * grid.rowH + 28 * d).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; addView(name, LinearLayout.LayoutParams(-1, dp(64))); addView(panel, LinearLayout.LayoutParams(-1, h).apply { setMargins(dp(20), 0, dp(20), dp(40)) }) }
        val back = FrameLayout(this).apply { setBackgroundColor(0x66000000); addView(col); isClickable = true; setOnClickListener { closeSheet() } }
        back.tag = folderId to name
        sheet = back; root.addView(back); blur(true)
        // Le dossier s'ouvre depuis son icône.
        col.pivotX = from.centerX(); col.pivotY = from.centerY(); col.scaleX = 0.2f; col.scaleY = 0.2f; back.alpha = 0f
        back.animate().alpha(1f).setDuration(180).start(); col.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(android.view.animation.PathInterpolator(0.2f, 1.15f, 0.3f, 1f)).start()
    }

    private fun closeSheet() {
        val s = sheet ?: return; sheet = under; under = null; blur(sheet != null); Apps.settle(); getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        (s.tag as? Pair<*, *>)?.let { (id, f) -> if (id is String && f is EditText) { val l = LayoutEditor.renameFolder(home.layout, id, f.text.toString()); if (l != home.layout) { home.layout = l; changed(l) } } }
        s.isClickable = false; s.animate().alpha(0f).setDuration(160).withEndAction { root.removeView(s) }.start()
    }

    // --- Menu contextuel ---

    override fun menu(item: Item, inDock: Boolean, box: RectF) = menu(item, inDock, box, false)

    private fun menu(item: Item, inDock: Boolean, box: RectF, fromLibrary: Boolean, folderId: String? = null) {
        closeMenu()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ui.shape(0xF21C1C1E.toInt(), 20 * d); elevation = 16 * d; setPadding(0, dp(6), 0, dp(6)) }
        fun row(s: String, icon: Int, color: Int = Color.WHITE, run: () -> Unit) = list.addView(Ui.menuRow(this, s, icon, color) { closeMenu(); run() })
        if (item is AppItem) {
            row(tr("Infos de l'app", "App info"), R.drawable.ic_info) { Apps.details(this, item.key) }
            if (fromLibrary) row(tr("Ajouter à l'accueil", "Add to home screen"), R.drawable.ic_add) { val l = LayoutEditor.add(LayoutEditor.remove(home.layout, item.key), item, 1, 1); home.layout = l; changed(l); toast(tr("Ajoutée à l'accueil", "Added to home screen")) }
            if (folderId != null) row(tr("Sortir du dossier", "Remove from folder"), R.drawable.ic_home) { closeSheet(); val l = LayoutEditor.add(LayoutEditor.removeFromFolder(home.layout, folderId, item.key), item, 1, 1); home.layout = l; changed(l) }
        }
        if (!fromLibrary && folderId == null) {
            if (item is WidgetItem) when (item.type) {
                WidgetType.CLOCK, WidgetType.DIGITAL, WidgetType.CITIES, WidgetType.DUO -> row(tr("Style et ville", "Style and city"), R.drawable.ic_schedule) { clockSheet(item.id) }
                WidgetType.WEATHER -> row(tr("Choisir les villes", "Choose cities"), R.drawable.ic_location_on) { clockSheet(item.id) }
                WidgetType.NEWS -> { row(tr("Style et rubrique", "Style and section"), R.drawable.ic_public) { styleSheet(item.id) }; row(tr("Choisir les sites", "Choose sources"), R.drawable.ic_newspaper) { newsSheet() } }
                WidgetType.SPORT -> row(tr("Choisir les championnats", "Choose leagues"), R.drawable.ic_sports_soccer) { styleSheet(item.id) }
                WidgetType.APPS -> row(tr("Choisir les apps", "Choose apps"), R.drawable.ic_tune) { appsSheet(item.id) }
                WidgetType.NOTE -> row(tr("Écrire", "Write"), R.drawable.ic_edit_note) { noteSheet(item.id) }
                WidgetType.PHOTO, WidgetType.BIGDATE, WidgetType.QUOTE, WidgetType.TOGGLE -> row(tr("Changer le style", "Change style"), R.drawable.ic_tune) { styleSheet(item.id) }
                else -> {}
            }
            if (item is WidgetItem) row(tr("Verre et couleurs", "Glass and colors"), R.drawable.ic_palette) { lookSheet() }
            if (item is WidgetItem && item.type == WidgetType.PHOTO) row(tr("Changer la photo", "Change photo"), R.drawable.ic_photo) { startActivity(Intent(this, MainActivity::class.java).putExtra("tab", 2)) }
            if (item is HostedItem && adjustable(item.widgetId)) row(tr("Réglages du widget", "Widget settings"), R.drawable.ic_tune) { runCatching { hosted?.startAppWidgetConfigureActivityForResult(this, item.widgetId, 0, 9, null) }.onFailure { toast(tr("Ce widget n'a pas de réglages", "This widget has no settings")) } }
            if (item is WidgetItem || item is HostedItem) { row(tr("Changer la taille", "Resize"), R.drawable.ic_open_in_full) { home.editing = true; toast(tr("Tire le rond blanc en bas à droite", "Drag the white handle at the bottom right")) }; row(tr("Ajouter un widget", "Add a widget"), R.drawable.ic_widgets) { widgetSheet() } }
            row(tr("Modifier l'écran", "Edit home screen"), R.drawable.ic_edit) { home.editing = true }
            row(if (item is AppItem) tr("Retirer de l'accueil", "Remove from home screen") else tr("Supprimer", "Delete"), R.drawable.ic_close) { removed(item); val l = LayoutEditor.remove(home.layout, item.id); home.layout = l; changed(l) }
        }
        if (item is AppItem && Apps.removable(item.key)) row(tr("Désinstaller", "Uninstall"), R.drawable.ic_delete, Tint.RED) { Apps.uninstall(this, item.key) }
        val w = dp(232); list.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val x = (box.centerX() - w / 2).coerceIn(12 * d, root.width - w - 12 * d); val above = box.bottom + list.measuredHeight + 20 * d > root.height - dp(20)
        val y = if (above) (box.top - list.measuredHeight - 12 * d).coerceAtLeast(home.insetTop.toFloat()) else box.bottom + (if (item is AppItem) 24 else 8) * d
        menu = list; root.addView(list, FrameLayout.LayoutParams(w, -2)); list.x = x; list.y = y
        list.pivotX = box.centerX() - x; list.pivotY = if (above) list.measuredHeight.toFloat() else 0f; list.scaleX = 0.4f; list.scaleY = 0.4f; list.alpha = 0f
        list.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).start()
    }

    override fun closeMenu() { val m = menu ?: return; menu = null; m.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(120).withEndAction { root.removeView(m) }.start() }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // --- Widgets ---

    /** Panneau qui monte du bas ; [fill] y pose le contenu. */
    private fun bottomSheet(fill: (LinearLayout) -> Unit) {
        closeSheet()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(40) + home.insetBottom) }
        col.addView(View(this).apply { background = Ui.shape(0x4DFFFFFF, 3 * d) }, LinearLayout.LayoutParams(dp(38), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(4) })
        fill(col)
        val panel = ScrollView(this).apply { background = Ui.shape(0xF51C1C1E.toInt(), 32 * d); clipToOutline = true; isVerticalScrollBarEnabled = false; isClickable = true; addView(col) }
        val back = FrameLayout(this).apply { setBackgroundColor(0x66000000); setOnClickListener { closeSheet() }; addView(panel, FrameLayout.LayoutParams(-1, (root.height * 0.86f).toInt(), Gravity.BOTTOM)) }
        sheet = back; root.addView(back); blur(true); panel.translationY = root.height.toFloat(); panel.animate().translationY(0f).setDuration(380).setInterpolator(android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start()
    }

    private fun typed(f: EditText, run: (String) -> Unit) = f.addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(e: Editable) = run(e.toString())
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })

    private class Offer(val info: AppWidgetProviderInfo, val app: String, val name: String)

    private fun widgetSheet() = bottomSheet { col ->
        col.addView(Ui.title(this, tr("Ajouter un widget", "Add a widget")))
        val field = Ui.field(this, tr("Chercher une app ou un widget", "Search for an app or widget")); col.addView(field, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(14) })
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; col.addView(body)
        val offers = runCatching { AppWidgetManager.getInstance(this).installedProviders }.getOrDefault(emptyList()).filter { it.provider.packageName != packageName }.map { p ->
            val app = Apps.list.firstOrNull { it.pkg == p.provider.packageName }?.label ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p.provider.packageName, 0)).toString() }.getOrDefault(p.provider.packageName)
            Offer(p, app, p.loadLabel(packageManager).orEmpty().ifEmpty { app })
        }
        fun show(q: String) {
            body.removeAllViews(); val t = plain(q.trim())
            if (t.isEmpty()) {
                // Météo et recherche d'abord : ce qu'on vient chercher le plus souvent.
                val top = offers.filter { o -> Regex("weather|meteo", RegexOption.IGNORE_CASE).containsMatchIn(o.info.provider.flattenToString()) }.take(4) + offers.filter { it.info.provider.packageName == GOOGLE }.take(3)
                if (top.isNotEmpty()) { body.addView(Ui.title(this, tr("Météo et recherche", "Weather and search"))); body.addView(strip(top)) }
                halo(body); body.addView(Ui.title(this, tr("Widgets de tes apps", "Widgets from your apps")))
            }
            val groups = offers.filter { t.isEmpty() || plain(it.app).contains(t) || plain(it.name).contains(t) }.groupBy { it.info.provider.packageName }.values.sortedBy { plain(it[0].app) }
            if (groups.isEmpty()) body.addView(Ui.text(this, if (t.isEmpty()) tr("Aucune app ne propose de widget.", "No app offers a widget.") else tr("Aucun widget pour « $q ».", "No widget for “$q”."), 14.5f, Tint.GREY).apply { setPadding(0, dp(10), 0, dp(10)) })
            groups.forEach { g -> body.addView(group(g, t.isNotEmpty() && groups.size <= 3)) }
        }
        typed(field, ::show); show("")
    }

    private class Pick(val type: WidgetType, val opt: String, val name: String, val w: Int = type.w, val h: Int = type.h)

    private fun halo(body: LinearLayout) {
        val painter = WidgetPainter(this); painter.more.ready = { refresh(body) }
        fun p(t: WidgetType, opt: String, name: String, w: Int = t.w, h: Int = t.h) = Pick(t, opt, name, w, h)
        val groups = listOf(
            tr("Heure et date", "Time and date") to listOf(p(WidgetType.DUO, "0;", tr("Deux villes", "Two cities")), p(WidgetType.DUO, "5;", tr("Deux villes, jour et nuit", "Two cities, day and night")), p(WidgetType.CLOCK, "5;", tr("Rouleau", "Roller")), p(WidgetType.CLOCK, "7;", tr("Empilée", "Stacked")), p(WidgetType.CLOCK, "6;", tr("Technique", "Technical")), p(WidgetType.CLOCK, "0;", tr("Aiguilles", "Analog")),
                p(WidgetType.BIGDATE, "0", tr("Grand jour", "Big day")), p(WidgetType.BIGDATE, "1", tr("Heure géante", "Giant time")), p(WidgetType.BIGDATE, "2", tr("Manuscrite", "Handwritten")), p(WidgetType.CITIES, "", tr("Heures du monde", "World clock")), p(WidgetType.CITIES, "1;", tr("Villes en liste", "City list")), p(WidgetType.WEEK, "", tr("Semaine", "Week")), p(WidgetType.CALENDAR, "", tr("Calendrier", "Calendar")), p(WidgetType.CLOCK, "2;", tr("Chiffres", "Digital"))),
            tr("Infos en direct", "Live info") to listOf(p(WidgetType.NEWS, "0;0", tr("Actualité, grande photo", "News, big photo")), p(WidgetType.NEWS, "0;1", tr("Actualité, magazine", "News, magazine")), p(WidgetType.NEWS, "0;2", tr("Actualité, liste", "News, list")), p(WidgetType.NEWS, "1;0", tr("Actualité du Congo", "Congo news"), 4, 2), p(WidgetType.NEWS, "2;0", tr("Actualité d'Afrique", "Africa news"), 4, 2), p(WidgetType.NEWS, "3;0", tr("Actualité du monde", "World news"), 4, 2), p(WidgetType.WEATHER, "", tr("Météo, 5 jours", "Weather, 5 days")), p(WidgetType.WEATHER, "", tr("Météo", "Weather"), 2, 2), p(WidgetType.WEATHER, "", tr("Mini météo", "Mini weather"), 2, 1), p(WidgetType.WEATHER, "0;" + (listOf(Cities.local().name) + listOf("Paris", "New York", "Dubaï")).distinct().take(4).joinToString(","), tr("Météo de plusieurs villes", "Weather in several cities")), p(WidgetType.SPORT, "0", tr("Sport : choisis tes championnats", "Sports: choose your leagues"))),
            "Mini widgets" to listOf(p(WidgetType.TOGGLE, "0", tr("Lampe", "Torch")), p(WidgetType.TOGGLE, "1", "Wi-Fi"), p(WidgetType.TOGGLE, "2", tr("Données", "Data")), p(WidgetType.TOGGLE, "3", "Bluetooth"), p(WidgetType.BATTERY, "", tr("Mini batterie", "Mini battery"), 2, 1), p(WidgetType.SOUND, "", tr("Son", "Sound")), p(WidgetType.APPS, "", tr("Mes apps", "My apps")), p(WidgetType.SEARCH, "", tr("Recherche Google", "Google Search")), p(WidgetType.MUSIC, "", tr("Mini musique", "Mini music"), 4, 1)),
            tr("Et aussi", "More") to listOf(p(WidgetType.NOTE, "", "Note"), p(WidgetType.QUOTE, "0", tr("Phrase", "Quote")), p(WidgetType.COMPASS, "", tr("Boussole", "Compass")), p(WidgetType.PHOTO, "1", tr("Photo fleur", "Flower photo")), p(WidgetType.PHOTO, "0", "Photo"), p(WidgetType.BATTERY, "", tr("Batterie", "Battery")), p(WidgetType.MUSIC, "", tr("Musique", "Music")), p(WidgetType.SMART, "", tr("Ma journée", "My day")), p(WidgetType.SYSTEM, "", tr("Mémoire", "Memory"))))
        body.addView(Ui.row(this, tr("Verre et couleurs", "Glass and colors"), tr("Change le style de tous les widgets Halo", "Changes the style of all Halo widgets"), R.drawable.ic_palette) { lookSheet() })
        for ((title, list) in groups) {
            body.addView(Ui.title(this, title)); var row: LinearLayout? = null; var used = 0
            for (k in list) {
                val v = object : View(this) { override fun onDraw(c: android.graphics.Canvas) = painter.draw(c, k.type, RectF(8 * d, 8 * d, width - 8 * d, height - 8 * d), k.opt, tr("aperçu", "preview")) }.apply { background = backdrop() }
                val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; contentDescription = k.name; addView(v, LinearLayout.LayoutParams(-1, dp(listOf(84, 172, 262)[k.h - 1]))); addView(Ui.text(context, k.name, 12.5f, Tint.GREY).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(6), 0, dp(14)) }); setOnClickListener { addWidget(WidgetItem("w${System.currentTimeMillis()}_${k.type.name}", k.type, k.opt), k.w, k.h) } }
                // Rangées de quatre cases, comme sur l'accueil.
                if (row == null || used + k.w > 4) { row = LinearLayout(this).apply { weightSum = 4f }; body.addView(row); used = 0 }
                row.addView(cell, LinearLayout.LayoutParams(0, -2, k.w.toFloat()).apply { marginStart = dp(4); marginEnd = dp(4) }); used += k.w
            }
        }
        // Les aperçus montrent de vraies informations dès qu'elles arrivent.
        Web.refresh(listOf(WidgetItem("a", WidgetType.NEWS), WidgetItem("b", WidgetType.WEATHER), WidgetItem("c", WidgetType.SPORT, "0")))
    }

    /** Fond coloré derrière les aperçus : le verre se voit. */
    private fun backdrop() = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF1F2A5C.toInt(), 0xFF6A3F7E.toInt(), 0xFFB5553F.toInt())).apply { cornerRadius = 30 * d }

    private fun lookSheet() = bottomSheet { col ->
        val painter = WidgetPainter(this); col.addView(Ui.title(this, tr("Style des widgets", "Widget style")))
        fun done() { Halo.changed(); refresh(col) }
        col.addView(Ui.choices(this, 3, 150, 150, { Prefs.skin }, { listOf(tr("Verre clair", "Clear glass"), tr("Verre fumé", "Smoked glass"), tr("Couleur", "Color"))[it] }, { c, i, w, h ->
            Ink.squircle(lookPath, 0f, 0f, w, h, 26 * d); c.drawPath(lookPath, lookPaint(w, h)); skinned(i) { painter.draw(c, WidgetType.CLOCK, RectF(12 * d, 12 * d, w - 12 * d, h - 12 * d), "7;") }
        }) { Prefs.skin = it; done() })
        col.addView(Ui.title(this, tr("Couleur d'accent", "Accent color"))); col.addView(Ui.colors(this, { Prefs.accent }) { Prefs.accent = it; done() })
    }
    private val lookPath = android.graphics.Path()
    private fun lookPaint(w: Float, h: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.LinearGradient(0f, 0f, w, h, intArrayOf(0xFF1F2A5C.toInt(), 0xFF6A3F7E.toInt(), 0xFFB5553F.toInt()), null, Shader.TileMode.CLAMP) }
    private fun skinned(i: Int, draw: () -> Unit) { Glass.preview = i; try { draw() } finally { Glass.preview = -1 } }

    /** Choix d'un style avec aperçu : photo, date, phrase, bouton, championnat. */
    private fun styleSheet(id: String) {
        fun item() = home.layout.find(id)?.second?.item as? WidgetItem
        val first = item() ?: return; val painter = WidgetPainter(this)
        fun save(i: Int) { val it = item() ?: return; val l = LayoutEditor.update(home.layout, it.copy(opt = "$i")); home.layout = l; changed(l); home.refreshWidgets() }
        bottomSheet { col ->
            col.addView(Ui.title(this, first.type.label))
            if (first.type == WidgetType.NEWS) {
                fun opt() = item()?.opt.orEmpty()
                fun set(z: Int, s: Int) { val it = item() ?: return; val l = LayoutEditor.update(home.layout, it.copy(opt = NewsOpt.of(z, s))); home.layout = l; changed(l); home.refreshWidgets(); tick() }
                painter.more.ready = { refresh(col) }
                col.addView(Ui.choices(this, NewsOpt.STYLES.size, 262, 250, { NewsOpt.style(opt()) }, { NewsOpt.STYLES[it] }, { c, i, w, h -> Ink.squircle(lookPath, 0f, 0f, w, h, 26 * d); c.drawPath(lookPath, lookPaint(w, h)); painter.draw(c, WidgetType.NEWS, RectF(0f, 0f, w, h), NewsOpt.of(NewsOpt.zone(opt()), i)) }) { set(NewsOpt.zone(opt()), it) })
                col.addView(Ui.title(this, tr("Rubrique", "Section"))); val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; col.addView(list); val subs = listOf(tr("Congo, Afrique et monde mélangés", "Congo, Africa and world mixed"), tr("Seulement les sites congolais", "Congolese sites only"), tr("RFI, BBC, Africanews…", "BBC, RFI, Africanews…"), tr("France 24, RFI, ONU Info…", "BBC, France 24, UN News…"), Prefs.stars.joinToString { Feeds.name(it) })
                fun show() { list.removeAllViews(); Feeds.ZONES.forEachIndexed { i, n -> list.addView(pick(n, subs[i], NewsOpt.zone(opt()) == i) { set(i, NewsOpt.style(opt())); show(); refresh(col) }) } }
                show(); return@bottomSheet
            }
            if (first.type == WidgetType.SPORT) {
                col.addView(Ui.text(this, tr("Choisis jusqu'à ${Leagues.MAX} championnats : ils défilent dans le widget.", "Choose up to ${Leagues.MAX} leagues: they rotate in the widget."), 14f, Tint.GREY).apply { setPadding(0, 0, 0, dp(8)) })
                val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; col.addView(list)
                fun show() { list.removeAllViews(); val on = Leagues.picks(item()?.opt.orEmpty()); Leagues.all.forEachIndexed { i, (_, n) -> list.addView(pick(n, "", i in on) {
                    val next = if (i in on) on - i else on + i
                    if (next.isEmpty()) toast(tr("Garde au moins un championnat", "Keep at least one league")) else if (next.size > Leagues.MAX) toast(tr("${Leagues.MAX} championnats au maximum : retires-en un", "${Leagues.MAX} leagues at most: remove one first"))
                    else { item()?.let { val w = it.copy(opt = next.joinToString(",")); val l = LayoutEditor.update(home.layout, w); home.layout = l; changed(l); home.refreshWidgets(); Web.refresh(listOf(w)) }; show() }
                }) } }
                show(); return@bottomSheet
            }
            painter.more.ready = { refresh(col) }
            val names = when (first.type) { WidgetType.PHOTO -> MoreWidgets.SHAPES; WidgetType.BIGDATE -> MoreWidgets.DATES; WidgetType.TOGGLE -> MoreWidgets.TOGGLES; else -> MoreWidgets.QUOTE_NAMES }; val wide = first.type.w == 4
            names.chunked(if (wide) 1 else 2).forEachIndexed { r, l -> col.addView(LinearLayout(this).apply { l.forEachIndexed { q, n ->
                val i = r * (if (wide) 1 else 2) + q
                addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; contentDescription = n; setOnClickListener { save(i); closeSheet() }
                    addView(object : View(context) { override fun onDraw(c: android.graphics.Canvas) = painter.draw(c, first.type, RectF(12 * d, 12 * d, width - 12 * d, height - 12 * d), "$i") }.apply { background = backdrop() }, LinearLayout.LayoutParams(-1, dp(if (first.type == WidgetType.TOGGLE) 100 else 178)))
                    addView(Ui.text(context, n, 13f, Tint.GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(14)) }) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5); marginEnd = dp(5) })
            }; if (!wide && l.size == 1) addView(Space(context), LinearLayout.LayoutParams(0, 1, 1f)) }) }
        }
    }

    private fun pick(name: String, sub: String, on: Boolean, run: () -> Unit) = Ui.row(this, name, sub, if (on) R.drawable.ic_check else R.drawable.ic_add, run).also { if (on) ((it as ViewGroup).getChildAt(1) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(Tint.GREEN) }

    /** Sites d'actualité : ceux qu'on suit, et l'ajout d'un nouveau. */
    private fun newsSheet() = bottomSheet { col ->
        col.addView(Ui.title(this, tr("Sites d'actualité", "News sources"))); val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun save(l: List<String>) { Prefs.newsSites = l; Web.refresh(listOf(WidgetItem("n", WidgetType.NEWS)), true) }
        fun show() {
            list.removeAllViews(); val on = Prefs.newsSites
            val mine = on.filter { Feeds.site(it) == null }
            for (z in 1..3) { list.addView(Ui.title(this, Feeds.ZONES[z])); ((if (z == 1) mine else emptyList()) + Feeds.sites.filter { it.zone == z }.sortedBy { it.english != Lang.english }.map { it.host }).forEach { h -> list.addView(pick(Feeds.name(h), if (h in on && h in Web.silent) tr("$h · aucun article reçu", "$h · no articles received") else h, h in on) { if (h in on && on.size == 1) toast(tr("Garde au moins un site", "Keep at least one source")) else { save(if (h in on) on - h else on + h); show() } }) } }
        }
        val field = Ui.field(this, tr("Ajouter un site : exemple.cd", "Add a site: example.com")).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_DONE }
        fun add() {
            val h = Feeds.host(field.text.toString()) ?: return toast(tr("Écris l'adresse du site, par exemple infos27.cd", "Type the site address, for example infos27.cd"))
            toast(tr("Vérification de $h…", "Checking $h…")); Web.test(h) { ok -> if (!ok) toast(tr("$h ne donne pas ses articles", "$h does not share its articles")) else { save((Prefs.newsSites + h).distinct()); field.setText(""); show(); toast(tr("$h ajouté", "$h added")) } }
        }
        field.setOnEditorActionListener { _, _, _ -> add(); true }
        col.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(field, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(10) }); addView(Ui.chip(context, tr("Ajouter", "Add"), true) { add() }) }); col.addView(list); show()
    }

    private fun appsSheet(id: String) = bottomSheet { col ->
        col.addView(Ui.title(this, tr("Mes apps (6 au maximum)", "My apps (up to 6)"))); val field = Ui.field(this, tr("Chercher une app", "Search for an app")); col.addView(field, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(8) }); val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; col.addView(list)
        fun item() = home.layout.find(id)?.second?.item as? WidgetItem
        fun show(q: String) {
            list.removeAllViews(); val on = home.more.appKeys(item()?.opt.orEmpty()); val t = plain(q.trim())
            Apps.list.filter { t.isEmpty() || plain(it.label).contains(t) }.sortedBy { it.key !in on }.forEach { a -> list.addView(pick(a.label, "", a.key in on) {
                val next = if (a.key in on) on - a.key else on + a.key; if (next.size > 6) toast(tr("6 apps au maximum : retires-en une", "6 apps at most: remove one first")) else if (next.isEmpty()) toast(tr("Garde au moins une app", "Keep at least one app"))
                else { item()?.let { val l = LayoutEditor.update(home.layout, it.copy(opt = next.joinToString(","))); home.layout = l; changed(l); home.refreshWidgets() }; show(q) }
            }) }
        }
        typed(field, ::show); show("")
    }

    private fun noteSheet(id: String) = bottomSheet { col ->
        col.addView(Ui.title(this, "Note"))
        val f = Ui.field(this, tr("Une idée par ligne", "One idea per line")).apply { isSingleLine = false; minLines = 6; gravity = Gravity.TOP; setPadding(dp(16), dp(14), dp(16), dp(14)); setText(Prefs.note(id)); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        // Enregistrée au fil de la frappe : rien ne se perd.
        typed(f) { Prefs.note(id, it); home.refreshWidgets() }
        col.addView(f, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }); col.addView(Ui.chip(this, tr("Terminé", "Done"), true) { closeSheet() }); f.requestFocus(); f.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(f, 0) }, 420)
    }

    /** Une app et ses widgets ; les aperçus ne se chargent qu'à l'ouverture. */
    private fun group(g: List<Offer>, open: Boolean): View {
        val pkg = g[0].info.provider.packageName; val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val icon = ImageView(this); Halo.io.execute { val b = Apps.appIcon(this, pkg, dp(40)); Halo.ui.post { icon.setImageBitmap(b) } }
        val arrow = Ui.icon(this, R.drawable.ic_chevron_right, Tint.GREY)
        fun toggle() { if (box.childCount > 1) { box.removeViewAt(1); arrow.rotation = 0f } else { box.addView(strip(g)); arrow.rotation = 90f } }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(60); addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(Ui.text(context, g[0].app, 16f, Color.WHITE, Fonts.medium).apply { setPadding(dp(14), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f)); addView(Ui.text(context, "${g.size}", 14f, Tint.GREY)); addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)))
            setOnClickListener { toggle() }
        })
        if (open) toggle()
        return box
    }

    private fun strip(l: List<Offer>) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false; setPadding(0, dp(4), 0, dp(12))
        addView(LinearLayout(context).apply {
            for (o in l) {
                val (w, h) = span(o.info); val art = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                val stage = FrameLayout(context).apply { background = Ui.shape(Tint.FILL, 20 * d); setPadding(dp(10), dp(10), dp(10), dp(10)); addView(art) }
                Halo.io.execute {
                    val b = Pics.of(runCatching { o.info.loadPreviewImage(this@HomeActivity, 0) }.getOrNull(), dp(150)); val i = if (b == null) Apps.appIcon(this@HomeActivity, o.info.provider.packageName, dp(56)) else null
                    Halo.ui.post { if (b != null) art.setImageBitmap(b) else if (!live(o.info, stage)) { art.scaleType = ImageView.ScaleType.CENTER; art.setImageBitmap(i) } }
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; contentDescription = "${o.app}, ${o.name}"; setOnClickListener { bind(o.info) }
                    addView(stage, LinearLayout.LayoutParams(dp(168), dp(128))); addView(Ui.text(context, o.name, 13f, Color.WHITE, Fonts.medium).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(4), dp(7), 0, 0) }); addView(Ui.text(context, "${o.app} · $w × $h", 11.5f, Tint.GREY).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(4), 0, 0, 0) })
                }, LinearLayout.LayoutParams(dp(168), -2).apply { marginEnd = dp(12) })
            }
        })
    }

    /** Aperçu dessiné par l'app elle-même (Android 12+), réduit pour tenir dans la case. */
    private fun live(p: AppWidgetProviderInfo, into: FrameLayout): Boolean {
        if (Build.VERSION.SDK_INT < 31 || p.previewLayout == 0) return false
        return runCatching {
            val v = RemoteViews(p.provider.packageName, p.previewLayout).apply(applicationContext, into); val (w, h) = span(p)
            val pw = (w * home.cellW).toInt(); val ph = (h * home.cellH).toInt(); val k = minOf(dp(148) / pw.toFloat(), dp(108) / ph.toFloat())
            into.clipChildren = false; into.addView(v, FrameLayout.LayoutParams(pw, ph)); v.pivotX = 0f; v.pivotY = 0f; v.scaleX = k; v.scaleY = k; v.translationX = (dp(148) - pw * k) / 2; v.translationY = (dp(108) - ph * k) / 2; block(v)
        }.isSuccess
    }
    private fun block(v: View) { v.isClickable = false; v.isFocusable = false; if (v is ViewGroup) for (i in 0 until v.childCount) block(v.getChildAt(i)) }

    // --- Réglage d'une horloge ---

    private fun clockSheet(id: String) {
        fun item() = home.layout.find(id)?.second?.item as? WidgetItem
        val first = item() ?: return
        fun save(o: ClockOpt, t: WidgetType = item()?.type ?: first.type) { val i = item() ?: return; val l = LayoutEditor.update(home.layout, i.copy(type = t, opt = o.encode())); home.layout = l; changed(l); home.refreshWidgets() }
        fun type() = item()?.type ?: first.type
        fun opt(): ClockOpt { val i = item() ?: first; return ClockOpt.decode(i.opt).let { if (i.opt.isEmpty() && i.type == WidgetType.DIGITAL) it.copy(style = Prefs.clockStyle) else it } }
        // L'horloge simple et l'horloge à deux villes se choisissent au même endroit.
        val square = first.type == WidgetType.CLOCK || first.type == WidgetType.DUO; val n = CLOCKS.size
        fun kind(i: Int) = if (!square) first.type else if (i < n) WidgetType.CLOCK else WidgetType.DUO
        fun style(i: Int) = if (square && i >= n) i - n else i
        bottomSheet { col ->
            col.addView(Ui.title(this, if (square) tr("Horloge", "Clock") else first.type.label)); val painter = WidgetPainter(this)
            val names = when { square -> CLOCKS + WidgetPainter.ROW_NAMES; first.type == WidgetType.CITIES -> listOf(tr("Cadrans", "Dials")) + WidgetPainter.ROW_NAMES; else -> ClockFace.names }
            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; var slot = 0; var asked = ""
            fun keep(c: City): City? = if (c.land.isEmpty()) c else Cities.remember(c).also { Prefs.sp.edit().putString("places", Cities.export()).apply() }
            fun cities() {
                body.removeAllViews(); val t = type(); val duo = t == WidgetType.DUO; val sky = t == WidgetType.WEATHER; val many = t == WidgetType.CITIES || sky
                body.addView(Ui.title(this, if (duo) tr("Quelle ville changer ?", "Which city to change?") else if (many) tr("Villes (4 au maximum)", "Cities (up to 4)") else tr("Ville", "City")))
                if (duo) body.addView(Ui.segments(this, Cities.duo(opt().cities).mapIndexed { i, c -> (if (i == 0) tr("Haut : ", "Top: ") else tr("Bas : ", "Bottom: ")) + c.label }, slot) { slot = it; cities() })
                val field = Ui.field(this, tr("Chercher une ville", "Search for a city")); body.addView(field, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(8) })
                val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; body.addView(list)
                fun show(q: String) {
                    list.removeAllViews(); val o = opt(); val now = System.currentTimeMillis(); val f = android.text.format.DateFormat.getTimeFormat(this); val pair = Cities.duo(o.cities).map { it.name }
                    fun row(name: String, sub: String, on: Boolean, run: () -> Unit) = list.addView(Ui.row(this, name, sub, if (on) R.drawable.ic_check else R.drawable.ic_add) { run(); if (duo) cities() else show(q); refresh(col) }.also { if (on) ((it as ViewGroup).getChildAt(1) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(Tint.GREEN) })
                    if ((!many || sky) && !duo && q.isBlank()) row(tr("Ma ville : ${Cities.local().label}", "My city: ${Cities.local().label}"), tr("Suit le téléphone", "Follows the phone"), o.cities.isEmpty()) { save(opt().copy(cities = emptyList())) }
                    val chosen = if (duo) listOfNotNull(Cities.of(pair[slot]), Cities.local()) else o.cities.mapNotNull(Cities::of)
                    fun line(city: City) {
                        val on = if (duo) city.name == pair[slot] else city.name in o.cities; f.timeZone = java.util.TimeZone.getTimeZone(city.zone)
                        row(city.label, listOf(city.land, f.format(now), Cities.gap(city.zone, now)).filter { it.isNotEmpty() }.joinToString(" · "), on) {
                            keep(city)?.let { city -> val cur = opt(); when { duo -> save(cur.copy(cities = pair.toMutableList().also { it[slot] = city.name })); !many -> save(cur.copy(cities = listOf(city.name))); on -> save(cur.copy(cities = cur.cities - city.name)); sky && cur.cities.isEmpty() -> save(cur.copy(cities = listOf(Cities.local().name, city.name).distinct())); cur.cities.size >= 4 -> toast(tr("4 villes au maximum : retires-en une", "4 cities at most: remove one first")); else -> save(cur.copy(cities = cur.cities + city.name)) } }
                        }
                    }
                    val near = if (q.isBlank()) (chosen + Cities.search("")).distinctBy { it.name } else Cities.search(q); near.take(60).forEach(::line)
                    // Puis toutes les villes du monde, dès que la réponse arrive.
                    if (q.trim().length >= 2) { asked = q; field.postDelayed({ if (asked == q && field.isAttachedToWindow) Web.cities(q.trim()) { l -> if (asked == q && field.isAttachedToWindow) l.filter { c -> near.none { it.name == c.name && it.zone == c.zone } }.forEach(::line) } }, 350) }
                }
                typed(field, ::show); show("")
            }
            val wide = first.type.w == 4
            if (first.type != WidgetType.WEATHER) col.addView(Ui.choices(this, names.size, if (wide) 216 else 132, if (wide) 112 else 152, { if (type() == WidgetType.DUO) n + opt().style else opt().style }, { names[it] }, { c, i, w, h -> painter.draw(c, kind(i), RectF(0f, 0f, w, h), opt().copy(style = style(i)).encode()) }) {
                val was = type(); save(opt().copy(style = style(it)), kind(it)); if (type() != was) cities()
            })
            col.addView(body); cities()
        }
    }
    private fun refresh(v: View) { if (v is ViewGroup) for (i in 0 until v.childCount) refresh(v.getChildAt(i)) else v.invalidate() }

    /** Lecture d'un article sans quitter l'accueil. */
    private fun read(list: List<News>, n: News, zone: Int = 0) {
        // Ouvert depuis la liste, l'article se pose dessus : le fermer y ramène.
        val from = sheet as? NewsList; if (from == null) closeSheet(); closeMenu(); val at = list.indexOf(n).coerceAtLeast(0)
        val r = Reader(this, list, at, minOf((root.height * 0.74f).toInt(), dp(640)), { a -> IslandController.launch(this, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(a.link))) }, { closeSheet(); if (from == null) allNews(zone) }, ::closeSheet)
        under = from; sheet = r; root.addView(r); blur(true); r.enter()
    }

    /** Toute l'actualité, avec un filtre par média. */
    private fun allNews(zone: Int) {
        closeSheet(); closeMenu()
        val l = NewsList(this, zone, (root.height * 0.88f).toInt(), home.insetBottom, { list, n -> read(list, n) }, { Web.refresh(items().filter { it.type == WidgetType.NEWS }, true); toast(if (Web.online(this)) tr("Mise à jour…", "Updating…") else tr("Pas de connexion", "No connection")) }, ::closeSheet)
        sheet = l; root.addView(l); blur(true); l.enter()
    }

    private fun addWidget(i: Item, w: Int, h: Int) { val l = LayoutEditor.add(home.layout, i, w, h, home.page); home.layout = l; changed(l); closeSheet(); l.find(i.id)?.let { home.goTo(it.first) }; if (i is HostedItem) rebuildHosted()
        // Sport : on choisit tout de suite ses championnats.
        if (i is WidgetItem && i.type == WidgetType.SPORT) home.postDelayed({ if (sheet == null) styleSheet(i.id) }, 450) }
    private fun span(p: AppWidgetProviderInfo) = ceil(p.minWidth / home.cellW).toInt().coerceIn(1, home.layout.cols) to ceil(p.minHeight / home.cellH).toInt().coerceIn(1, home.layout.rows)

    private fun bind(p: AppWidgetProviderInfo) {
        val h = hosted ?: return toast(tr("Mode sûr : widgets désactivés", "Safe mode: widgets disabled")); val m = AppWidgetManager.getInstance(this); val id = h.allocateAppWidgetId(); pendingId = id
        if (m.bindAppWidgetIdIfAllowed(id, p.profile, p.provider, null)) configure(id)
        else startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, p.profile), 1)
    }

    private fun configure(id: Int) {
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id) ?: return
        val optional = Build.VERSION.SDK_INT >= 28 && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional && runCatching { hosted?.startAppWidgetConfigureActivityForResult(this, id, 0, 2, null) }.isSuccess) return
        place(id)
    }

    private fun place(id: Int) { val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id) ?: return; val (w, h) = span(info); addWidget(HostedItem(id), w, h) }

    @Deprecated("Deprecated in Java") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
        if (id < 0 || req == 9) return
        if (res != RESULT_OK) { hosted?.deleteAppWidgetId(id); return }
        if (req == 1) configure(id) else if (req == 2) place(id)
    }

    private fun adjustable(id: Int) = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.let { it.configure != null && (Build.VERSION.SDK_INT < 28 || it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0) } == true

    private fun rebuildHosted() {
        val h = hosted ?: return; val m = AppWidgetManager.getInstance(this)
        val wanted = home.layout.pages.flatten().mapNotNull { p -> (p.item as? HostedItem)?.let { it to p } }.toMap()
        (0 until home.childCount).map(home::getChildAt).filter { v -> wanted.keys.none { it.id == v.tag } }.forEach(home::removeView)
        for ((i, p) in wanted) {
            val w = (p.w * home.cellW / d).toInt() - 14; val hh = (p.h * home.cellH / d).toInt() - 14
            // Déjà là : on lui dit seulement sa nouvelle taille.
            home.findViewWithTag<View>(i.id)?.let { v -> @Suppress("DEPRECATION") runCatching { (v as android.appwidget.AppWidgetHostView).updateAppWidgetSize(null, w, hh, w, hh) } } ?: run {
            val info = m.getAppWidgetInfo(i.widgetId) ?: return@run
            runCatching {
                val v = h.createView(applicationContext, i.widgetId, info); v.tag = i.id; v.setPadding(0, 0, 0, 0)
                @Suppress("DEPRECATION") v.updateAppWidgetSize(null, w, hh, w, hh); home.addView(v)
            }
            }
        }
        home.requestLayout()
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); home.refreshWidgets() }

    companion object {
        /** La question n'est posée qu'une fois par démarrage. */
        private var asked = false
        fun held(c: android.content.Context) = c.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
        /** Demande à Android de garder Halo par défaut ; sinon ouvre la liste des accueils. */
        fun choose(a: Activity) { val r = a.getSystemService(android.app.role.RoleManager::class.java); runCatching { @Suppress("DEPRECATION") a.startActivityForResult(r.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 2) }.onFailure { a.startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) } }
        private const val GOOGLE = "com.google.android.googlequicksearchbox"
        private val CLOCKS get() = listOf(tr("Aiguilles", "Analog"), tr("Aiguilles claires", "Light analog"), tr("Chiffres", "Digital"), tr("Chiffres couleur", "Color digital"), tr("Chiffres transparent", "Clear digital"), tr("Rouleau", "Roller"), tr("Technique", "Technical"), tr("Empilée", "Stacked"))
        /** Grille adaptée à la hauteur réelle de l'écran. */
        fun organize(c: android.content.Context, t: Template): HomeLayout {
            val m = c.resources.displayMetrics; val h = m.heightPixels / m.density
            return Organizer(4, ((h - 200) / 96).toInt().coerceIn(5, 7)).organize(t, Apps.list, Apps.dock(c))
        }
    }
}
