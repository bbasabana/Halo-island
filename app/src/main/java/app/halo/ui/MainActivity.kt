package app.halo.ui

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.*
import android.widget.*
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.home.*
import app.halo.island.*
import app.halo.service.*
import app.halo.ui.Ui.dp
import app.halo.wallpaper.*

/** Réglages : quatre onglets, un aperçu vivant, et rien à enregistrer. */
class MainActivity : Activity() {
    private lateinit var page: LinearLayout; private lateinit var tabs: LinearLayout; private lateinit var scroller: ScrollView
    private var tab = 0; private var demo: IslandController? = null; private val demoEngine = IslandEngine()
    private val d get() = resources.displayMetrics.density
    private var setup = ""; private var fine = false; private var pickKinds = false; private var pickLand = false; private var landTab = 0; private var pickStars = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Halo.language(); Ui.edgeToEdge(window); window.decorView.setBackgroundColor(Color.BLACK)
        tab = intent.getIntExtra("tab", b?.getInt("tab") ?: 0)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller = ScrollView(this).apply { addView(page); clipToPadding = false; isVerticalScrollBarEnabled = false }
        tabs = LinearLayout(this).apply { background = Ui.shape(0xFF2C2C2E.toInt(), 30 * d); setPadding(dp(5), dp(5), dp(5), dp(5)); elevation = 12 * d }
        // Le contenu passe derrière un voile, jamais sous l'heure.
        val veil = View(this).apply { background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.BLACK, Color.BLACK, Color.BLACK, 0)) }
        val root = FrameLayout(this).apply { addView(scroller); addView(veil, FrameLayout.LayoutParams(-1, 0)); addView(tabs, FrameLayout.LayoutParams(-1, dp(60), Gravity.BOTTOM)) }
        root.setOnApplyWindowInsetsListener { _, i ->
            val (t, bo) = Ui.insets(i); veil.layoutParams.height = t + dp(12); veil.requestLayout(); scroller.setPadding(dp(18), t + dp(18), dp(18), bo + dp(92)); (tabs.layoutParams as FrameLayout.LayoutParams).setMargins(dp(22), 0, dp(22), bo + dp(12)); tabs.requestLayout(); i
        }
        setContentView(root); if (Apps.list.isEmpty()) Apps.load(this) { if (tab == 1) build() }
        build()
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("tab", tab) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.hasExtra("tab")) { tab = i.getIntExtra("tab", 0); build() } }
    /** Les aperçus se complètent quand les articles et les photos arrivent. */
    private val arrived: () -> Unit = { if (tab == 2) refreshSamples(page) }
    override fun onResume() { super.onResume(); Halo.watch(arrived); if (state() != setup) build() }
    override fun onPause() { Halo.unwatch(arrived); super.onPause() }
    override fun onDestroy() { demo?.stop(); super.onDestroy() }

    // --- État des autorisations ---

    private fun island() = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ComponentName(this, IslandService::class.java) }
    private fun notifs() = getSystemService(android.app.NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(this, NotifService::class.java))
    private val extras get() = buildList { add(Manifest.permission.ANSWER_PHONE_CALLS); if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT) }
    private fun more() = extras.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun launcher() = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    private fun state() = "${island()}${notifs()}${more()}${launcher()}${Prefs.layout?.hashCode()}"

    private fun build() {
        setup = state(); demo?.stop(); demo = null; page.removeAllViews(); tabs.removeAllViews()
        listOf("Island", tr("Accueil", "Home"), tr("Écran", "Screen"), tr("À propos", "About")).forEachIndexed { i, s ->
            tabs.addView(Ui.text(this, s, 15f, if (i == tab) Color.BLACK else Color.WHITE, Fonts.semibold).apply { gravity = Gravity.CENTER; if (i == tab) background = Ui.shape(Color.WHITE, 25 * d); setOnClickListener { if (tab != i) { tab = i; scroller.scrollTo(0, 0); build() } } }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        when (tab) { 0 -> islandTab(); 1 -> homeTab(); 2 -> screenTab(); else -> aboutTab() }
    }

    private fun header(s: String) = page.addView(Ui.text(this, s, 34f, Color.WHITE, Fonts.bold).apply { setPadding(0, 0, 0, dp(14)) })
    private fun card(vararg v: View) = page.addView(Ui.card(this, *v))
    private fun note(s: String) = Ui.text(this, s, 13.5f, Tint.GREY).apply { setPadding(0, dp(2), 0, dp(8)); setLineSpacing(0f, 1.12f) }
    private fun head(s: String) = Ui.text(this, s, 17f, Color.WHITE, Fonts.bold).apply { setPadding(0, dp(4), 0, dp(8)) }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // --- Island ---

    private fun step(done: Boolean, title: String, sub: String, run: () -> Unit) = Ui.row(this, title, sub, if (done) R.drawable.ic_check else R.drawable.ic_chevron_right, run).also { if (done) ((it as ViewGroup).getChildAt(1) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(Tint.GREEN) }

    private fun islandTab() {
        header("Halo"); val on = island(); suggestion()
        if (Halo.safeMode) card(head(tr("Mode sûr", "Safe mode")), note(tr("Halo s'est arrêté plusieurs fois de suite. L'island est en pause pour protéger ton téléphone.", "Halo stopped several times in a row. The island is paused to protect your phone.")), Ui.chip(this, tr("Réessayer", "Try again"), true) { Prefs.sp.edit().remove("crashes").apply(); startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); build() })
        if (!on || !notifs() || !more()) {
            card(head(tr("Mise en route", "Getting started")),
                step(on, tr("Afficher l'island", "Show the island"), tr("Accessibilité → Applis installées → Halo. Elle sert à dessiner en haut de l'écran ; Halo ne lit pas ce que tu fais.", "Accessibility → Installed apps → Halo. It is used to draw at the top of the screen; Halo does not read what you do.")) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                step(notifs(), tr("Appels, messages, musique", "Calls, messages, music"), tr("Accès aux notifications. Halo les lit seulement pour les afficher : elles ne sont jamais envoyées sur Internet.", "Notification access. Halo only reads them to show them: they are never sent over the Internet.")) { openListener() },
                step(more(), tr("Écouteurs et appels", "Headphones and calls"), tr("Niveau de batterie Bluetooth, boutons répondre et refuser.", "Bluetooth battery level, answer and decline buttons.")) { requestPermissions(extras.toTypedArray(), 1) },
                *(if (Build.VERSION.SDK_INT >= 33 && (!on || !notifs())) arrayOf(note(tr("Un réglage est grisé ? Ouvre les infos de Halo, touche ⋮ en haut, puis « Autoriser les paramètres restreints ».", "Is a setting greyed out? Open Halo's app info, tap ⋮ at the top, then “Allow restricted settings”.")), Ui.chip(this, tr("Infos de Halo", "Halo app info")) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) else emptyArray()))
        }
        else card(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)); addView(Ui.icon(context, R.drawable.ic_check, Color.BLACK).apply { background = Ui.shape(Tint.GREEN, 14 * d); setPadding(dp(4), dp(4), dp(4), dp(4)) }, LinearLayout.LayoutParams(dp(28), dp(28))); addView(Ui.text(context, tr("L'island est active", "The island is on"), 16f, Color.WHITE, Fonts.semibold).apply { setPadding(dp(12), 0, 0, 0) }) })
        val stage = FrameLayout(this).apply { background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3A3F7A.toInt(), 0xFF7A4B8C.toInt(), 0xFFC97B63.toInt())).apply { cornerRadius = 26 * d }; clipToOutline = true }
        if (!on) {
            val v = IslandView(this); stage.addView(v, FrameLayout.LayoutParams(-1, -1)); demoEngine.clear()
            val w = resources.displayMetrics.widthPixels / d - 36; v.geo = Geometry(w, Box(w / 2 - 13, 12f, w / 2 + 13, 38f), 50f)
            demo = IslandController(this, v, demoEngine, object : IslandHost { override fun resize(w: Int, h: Int) {} override fun reply(send: ((String) -> Unit)?) { toast(tr("Le clavier s'ouvre dans l'island réelle", "The keyboard opens in the real island")) } }).also { it.render() }
            page.addView(stage, LinearLayout.LayoutParams(-1, dp(250)).apply { bottomMargin = dp(12) })
        }
        card(head(tr("Essayer", "Try it")), note(if (on) tr("Touche une case et regarde tout en haut, autour de la caméra.", "Tap a tile and look at the very top, around the camera.") else tr("Touche une case et regarde l'aperçu.", "Tap a tile and watch the preview.")),
            Ui.grid(this, 4, Demo.all.map { t -> Ui.tile(this, t.name, t.icon, t.color) { play(t.make()) } }))
        if (on) card(head(tr("Les gestes", "Gestures")), gesture(tr("Toucher", "Tap"), tr("Ouvre l'island avec toutes ses options", "Opens the island with all its options")), gesture(tr("Glisser vers le haut", "Swipe up"), tr("La referme", "Closes it")), gesture(tr("Glisser sur le côté", "Swipe sideways"), tr("Cache l'activité affichée", "Hides the current activity")), gesture(tr("Appui long", "Long press"), tr("Raccourcis : lampe, capture, minuteur…", "Shortcuts: torch, screenshot, timer…")))
        val p = Prefs.geometry; fun set(k: String): (Float) -> Unit = { Prefs.sp.edit().putFloat(k, it).apply() }
        val sizes = listOf(0.88f to -10f, 1f to 0f, 1.18f to 24f)
        card(head(tr("Taille", "Size")), Ui.segments(this, listOf(tr("Petite", "Small"), tr("Normale", "Normal"), tr("Grande", "Large")), sizes.indexOfFirst { it.first == p.scale && it.second == p.widthExtra }) { i -> Prefs.sp.edit().putFloat("scale", sizes[i].first).putFloat("width", sizes[i].second).apply(); again() },
            Ui.row(this, tr("Réglages fins", "Fine tuning"), if (fine) "" else tr("Hauteur, largeur et position au millimètre", "Precise height, width and position"), if (fine) R.drawable.ic_close else R.drawable.ic_chevron_right) { fine = !fine; again() },
            *(if (!fine) emptyArray() else arrayOf<View>(Ui.slider(this, tr("Hauteur", "Height"), 0.75f, 1.35f, p.scale, set("scale")), Ui.slider(this, tr("Largeur", "Width"), -60f, 90f, p.widthExtra, set("width")), Ui.slider(this, tr("Plus haut ou plus bas", "Higher or lower"), -12f, 12f, p.offsetY, set("y")), Ui.slider(this, tr("Plus à gauche ou à droite", "Further left or right"), -20f, 20f, p.offsetX, set("x")),
                Ui.chip(this, tr("Remettre comme avant", "Reset")) { Prefs.sp.edit().remove("scale").remove("width").remove("x").remove("y").apply(); again() })))
        themeCard()
        card(head("Options"), Ui.switch(this, tr("Toujours visible", "Always visible"), tr("Sinon, elle n'apparaît que lorsqu'il se passe quelque chose", "Otherwise it only appears when something happens"), !Prefs.hideIdle) { Prefs.hideIdle = !it },
            Ui.switch(this, tr("Messages privés", "Private messages"), tr("Écran verrouillé : seul le nom de l'app s'affiche", "Lock screen: only the app name is shown"), Prefs.hideLocked) { Prefs.hideLocked = it },
            Ui.switch(this, tr("Toucher ouvre l'island", "Tap opens the island"), tr("Sinon, toucher ouvre directement l'app", "Otherwise a tap opens the app directly"), Prefs.tapExpands) { Prefs.tapExpands = it },
            Ui.row(this, tr("Éviter les doublons Samsung", "Avoid Samsung duplicates"), tr("Choisis « Bref » pour les notifications contextuelles", "Choose “Brief” for notification pop-ups"), R.drawable.ic_chevron_right) { runCatching { startActivity(Intent("android.settings.NOTIFICATION_SETTINGS")) } })
        card(Ui.row(this, tr("Ce que l'island affiche", "What the island shows"), if (pickKinds) tr("Touche une case pour l'activer ou la couper", "Tap a tile to turn it on or off") else tr("Appels, messages, musique, charge…", "Calls, messages, music, charging…"), if (pickKinds) R.drawable.ic_close else R.drawable.ic_chevron_right) { pickKinds = !pickKinds; again() },
            *(if (!pickKinds) emptyArray() else arrayOf<View>(Ui.grid(this, 4, listOf(Kind.CALL_INCOMING to tr("Appels", "Calls"), Kind.CALL_ACTIVE to tr("En appel", "In call"), Kind.MESSAGE to "Messages", Kind.CODE to "Codes", Kind.NOTIFICATION to tr("Autres", "Other"), Kind.MEDIA to tr("Musique", "Music"), Kind.TIMER to tr("Minuteur", "Timer"), Kind.STOPWATCH to tr("Chrono", "Stopwatch"), Kind.NAVIGATION to "Navigation", Kind.TRANSFER to tr("Fichiers", "Files"), Kind.RECORDING to tr("Micro", "Mic"),
                Kind.CHARGING to tr("Charge", "Charging"), Kind.BATTERY_LOW to tr("Batterie", "Battery"), Kind.BLUETOOTH to tr("Écouteurs", "Headphones"), Kind.LOCK to tr("Verrou", "Lock"), Kind.UNLOCK to tr("Ouverture", "Unlock"), Kind.RINGER to tr("Sonnerie", "Ring"), Kind.FOCUS to tr("Calme", "Focus"), Kind.NETWORK to tr("Réseau", "Network"), Kind.TORCH to tr("Lampe", "Torch"), Kind.HOTSPOT to tr("Partage", "Hotspot"), Kind.VOLUME to "Volume")
                .map { (k, s) -> val col = Demo.color(k); Ui.tile(this, s, kindIcon(k), col, Prefs.enabled(k)) { v -> val now = !Prefs.enabled(k); Prefs.enable(k, now); Ui.paintTile(v, col, now) } }))))
        languageCard()
    }

    // --- Langue ---

    private fun speak(choice: String) { Prefs.lang = choice; Prefs.langAsked = true; Halo.language(); again() }

    /** Proposée une seule fois, dans la langue du pays, quand elle diffère de celle de l'app. */
    private fun suggestion() {
        val iso = Motif.here(); if (!Lang.suggest(iso, Lang.english, Prefs.lang, Prefs.langAsked)) return
        val land = java.util.Locale.Builder().setRegion(iso).build().getDisplayCountry(if (Lang.english) java.util.Locale.FRENCH else java.util.Locale.ENGLISH); val flag = Motif.flag(iso)
        val (title, sub) = if (Lang.english) "$flag  Halo en français ?" to "Pays du téléphone : $land. Tu peux changer de langue à tout moment, en bas de cet onglet." else "$flag  Use Halo in English?" to "Phone country: $land. You can change the language at any time, at the bottom of this tab."
        card(head(title), note(sub), LinearLayout(this).apply {
            addView(Ui.chip(context, if (Lang.english) "Passer en français" else "Switch to English", true) { speak(if (Lang.english) "fr" else "en") }); addView(Ui.chip(context, if (Lang.english) "Keep English" else "Garder le français") { Prefs.langAsked = true; again() }); setPadding(0, 0, 0, dp(6))
        })
    }

    private fun languageCard() = card(head("Langue · Language"), Ui.segments(this, listOf(tr("Automatique", "Automatic"), "Français", "English"), listOf("", "fr", "en").indexOf(Prefs.lang).coerceAtLeast(0)) { speak(listOf("", "fr", "en")[it]) },
        note(tr("Automatique suit la langue du téléphone.", "Automatic follows the phone language.")))

    /** Thème des icônes de l'island et animation de branchement. */
    private fun themeCard() {
        val ink = Ink(this); val pct = if (Halo.battery in 1..99) Halo.battery else 80
        card(head(tr("Batterie et réseau", "Battery and network")), note(tr("Choisis ton univers : ces icônes s'affichent dans l'island, de chaque côté de la caméra. Celles de la barre Samsung ne peuvent pas être changées par une app.", "Pick your world: these icons appear in the island, on each side of the camera. Apps cannot change the ones in the system status bar.")),
            Ui.choices(this, Motif.names.size, 176, 84, { Prefs.motif }, { Motif.names[it] }, { c, i, w, h -> sky(c, ink, w, h); val r = 15 * d; val l = 14 * d; ink.round(c, l, h / 2 - r * 1.35f, w - l, h / 2 + r * 1.35f, r * 1.35f, Color.BLACK); Motif.network(c, ink, l + 30 * d, h / 2, r * 0.72f, 3, i); Motif.battery(c, ink, w - l - 32 * d, h / 2, r * 0.72f, pct, false, i) }) { val was = Prefs.motif; Prefs.motif = it; if (was == 4 || it == 4) again() },
            *(if (Prefs.motif != 4) emptyArray() else arrayOf<View>(Ui.row(this, "${Motif.flag(Motif.country())}  ${Motif.land(Motif.country())}", if (pickLand) tr("Touche un drapeau ou écris le nom d'un pays", "Tap a flag or type a country name") else tr("Toucher pour changer de pays", "Tap to change country"), if (pickLand) R.drawable.ic_close else R.drawable.ic_chevron_right) { pickLand = !pickLand; again() }, *(if (pickLand) arrayOf<View>(countries()) else emptyArray()))))
        card(head(tr("Quand tu branches le chargeur", "When you plug in the charger")), Ui.choices(this, ChargeArt.names.size, 250, 92, { Prefs.chargeStyle }, { ChargeArt.names[it] }, { c, i, w, h -> val p = Path(); Ink.squircle(p, 0f, 0f, w, h, h / 2); c.clipPath(p); c.drawColor(Color.BLACK); c.translate(w / 2, 0f); ChargeArt.draw(c, ink, w, h, 0f, 1.7f, 0.66f, tr("Pleine à 16:32", "Full at 4:32 PM"), i, Motif.accent(Prefs.motif)) }) { Prefs.chargeStyle = it; play(Demo.all[2].make()) },
            note(tr("Touche un style pour le voir en haut de l'écran.", "Tap a style to see it at the top of the screen.")))
    }

    private fun countries(): View {
        val all = java.util.Locale.getISOCountries().map { it to Motif.land(it) }.sortedBy { plain(it.second) }; val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val field = Ui.field(this, tr("Rechercher un pays", "Search for a country"))
        fun flag(iso: String, name: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(3), dp(9), dp(3), dp(9)); contentDescription = name; if (iso == Motif.country()) background = Ui.shape(Tint.FILL, 16 * d)
            addView(Ui.text(context, Motif.flag(iso), 28f, Color.WHITE).apply { gravity = Gravity.CENTER }); addView(Ui.text(context, name, 12f, Color.WHITE, Fonts.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(5), 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            setOnClickListener { Prefs.country = iso; pickLand = false; again() }
        }
        fun show(q: String) {
            box.removeAllViews(); val t = plain(q.trim())
            // L'Afrique d'abord, le reste du monde à côté ; la recherche couvre tous les pays.
            if (t.isEmpty()) box.addView(Ui.segments(this, listOf(tr("Afrique", "Africa"), tr("Reste du monde", "Rest of the world")), landTab) { landTab = it; show("") })
            val some = if (t.isEmpty()) (if (landTab == 0) Lands.africa else Lands.world).toSet() else null
            box.addView(Ui.grid(this, 4, (if (some != null) all.filter { it.first in some } else all.filter { plain(it.second).contains(t) }.take(12)).map { (iso, name) -> flag(iso, name) }))
        }
        field.addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { show(s.toString()) } override fun afterTextChanged(s: android.text.Editable?) {} }); show("")
        return LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(field, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) }); addView(box) }
    }
    private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    private fun gesture(a: String, b: String) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(7), 0, dp(7)); addView(Ui.text(context, a, 14.5f, Color.WHITE, Fonts.semibold), LinearLayout.LayoutParams(dp(128), -2)); addView(Ui.text(context, b, 13.5f, Tint.GREY), LinearLayout.LayoutParams(0, -2, 1f)) }
    /** Reconstruit l'onglet sans perdre la position. */
    private fun again() { val y = scroller.scrollY; build(); scroller.post { scroller.scrollTo(0, y) } }

    private fun play(events: List<IslandEvent>) { if (Halo.onEngine != null) Demo.play(events) else Demo.play(events, demoEngine) { demo?.render() } }

    private fun openListener() {
        val c = ComponentName(this, NotifService::class.java).flattenToString()
        runCatching { if (Build.VERSION.SDK_INT >= 30) startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, c)) else error("") }.onFailure { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    // --- Accueil ---

    private fun homeTab() {
        header(tr("Accueil", "Home"))
        val mine = launcher(); val brand = if (Build.MANUFACTURER.equals("samsung", true)) "One UI (Samsung)" else tr("Accueil du téléphone", "Phone home screen")
        if (mine) card(Ui.row(this, tr("Voir l'accueil", "Show home screen"), "", R.drawable.ic_home) { startActivity(Intent(this, HomeActivity::class.java)) }, Ui.row(this, tr("Ajouter un widget", "Add a widget"), tr("Actualité, météo, sport, heures du monde et tes apps", "News, weather, sports, world clock and your apps"), R.drawable.ic_widgets) { startActivity(Intent(this, HomeActivity::class.java).putExtra("widgets", true)) })
        card(head(tr("Écran d'accueil par défaut", "Default home screen")),
            step(mine, "Halo", if (mine) tr("Démarre tout seul, même après un redémarrage", "Starts on its own, even after a restart") else tr("Touche ici : il démarrera tout seul, même après un redémarrage", "Tap here: it will start on its own, even after a restart")) { if (mine) toast(tr("Halo est déjà ton accueil par défaut", "Halo is already your default home screen")) else HomeActivity.choose(this) },
            step(!mine, brand, if (mine) tr("Touche ici, puis choisis-le dans la liste. Ta disposition Halo est gardée.", "Tap here, then pick it from the list. Your Halo layout is kept.") else tr("C'est ton accueil actuel. Il n'est jamais modifié.", "This is your current home screen. It is never modified.")) { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) })
        val ink = Ink(this); val painter = WidgetPainter(this, ink); val layouts = Template.entries.map { HomeActivity.organize(this, it) }
        card(head(tr("Rangement automatique", "Automatic layout")), note(tr("Halo trie tes apps par thème et place les widgets. Choisis un modèle ; tu pourras ensuite tout déplacer au doigt.", "Halo sorts your apps by theme and places the widgets. Pick a layout; you can then move everything by hand.")),
            Ui.choices(this, layouts.size, 132, 262, { if (Prefs.layout == null) -1 else Prefs.template.ordinal }, { Template.entries[it].label }, { c, i, w, h -> miniature(c, ink, painter, layouts[i], w, h) }) { i ->
                Prefs.sp.edit().putString("layoutPrev", Prefs.layout).apply(); Prefs.template = Template.entries[i]; Prefs.layout = LayoutCodec.encode(HomeActivity.organize(this, Prefs.template)); setup = state(); toast("${Prefs.template.label} : ${Prefs.template.hint}")
            }, Ui.chip(this, tr("Annuler le dernier rangement", "Undo last layout")) { val p = Prefs.sp.getString("layoutPrev", null); if (p == null) toast(tr("Rien à annuler", "Nothing to undo")) else { Prefs.layout = p; Prefs.sp.edit().remove("layoutPrev").apply(); toast(tr("Disposition précédente rétablie", "Previous layout restored")) } }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) })
        val sample = (Apps.dock(this).ifEmpty { Apps.list.take(4).map { it.key } }).take(4)
        card(head("Dock"), Ui.choices(this, 5, 200, 76, { Prefs.dockStyle }, { listOf(tr("Verre", "Glass"), tr("Nuit", "Night"), tr("Plein", "Solid"), tr("Sans fond", "No background"), tr("Contour", "Outline"))[it] }, { c, i, w, h -> dockSample(c, ink, i, w, h, sample) }) { Prefs.dockStyle = it; Halo.changed() })
        // Aperçu à la taille réelle de l'écran d'accueil.
        val sizer = object : View(this) { override fun onDraw(c: Canvas) { sky(c, ink, width.toFloat(), height.toFloat()); val s = minOf(60 * d, resources.displayMetrics.widthPixels / 4 * 0.74f) * Prefs.iconScale; sample.forEachIndexed { i, k -> val x = width * (i + 0.5f) / sample.size; small(c, ink, k, RectF(x - s / 2, height / 2f - s / 2, x + s / 2, height / 2f + s / 2)) } } }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(104)) }
        card(head(tr("Icônes", "Icons")), Ui.choices(this, Apps.STYLES.size, 132, 132, { Prefs.iconStyle }, { Apps.STYLES[it] }, { c, i, w, h -> iconSample(c, ink, i, w, h, sample) }) { Prefs.iconStyle = it; Apps.clearIcons(); Halo.changed(); sizer.invalidate() },
            head(tr("Couleur des icônes monochromes", "Monochrome icon color")).apply { setPadding(0, dp(14), 0, dp(4)) }, Ui.colors(this, { Prefs.iconTint }) { Prefs.iconTint = it; if (!Apps.tinted(Prefs.iconStyle)) Prefs.iconStyle = 7; Apps.clearIcons(); Halo.changed(); again() },
            head(tr("Taille des icônes", "Icon size")).apply { setPadding(0, dp(14), 0, dp(6)) }, sizer, Ui.segments(this, listOf(tr("Petites", "Small"), tr("Normales", "Normal"), tr("Grandes", "Large")), listOf(0.8f, 1f, 1.15f).indexOf(Prefs.iconScale)) { i -> Prefs.iconScale = listOf(0.8f, 1f, 1.15f)[i]; Halo.changed(); again() },
            Ui.slider(this, tr("Ajuster", "Adjust"), 0.65f, 1.25f, Prefs.iconScale) { Prefs.iconScale = it; sizer.invalidate(); Halo.changed() },
            Ui.switch(this, tr("Noms des apps", "App names"), "", Prefs.labels) { Prefs.labels = it; Halo.changed() })
        card(head(tr("Style des widgets", "Widget style")), Ui.segments(this, listOf(tr("Verre clair", "Clear glass"), tr("Verre fumé", "Smoked glass"), tr("Couleur", "Color")), Prefs.skin) { Prefs.skin = it; Halo.changed(); again() }, head(tr("Couleur d'accent", "Accent color")).apply { setPadding(0, dp(8), 0, dp(4)) }, Ui.colors(this, { Prefs.accent }) { Prefs.accent = it; Halo.changed(); again() })
        card(head("Widgets"), note(tr("Appui long sur un widget : changer le style, la ville, la taille, ou le supprimer. Appui long sur le fond : tout déplacer.", "Long-press a widget to change its style, city or size, or to delete it. Long-press the background to move everything.")))
    }

    private fun sky(c: Canvas, ink: Ink, w: Float, h: Float) {
        ink.paint.color = Color.BLACK; ink.paint.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF31407F.toInt(), 0xFF8A5396.toInt(), 0xFFE0956F.toInt()), null, Shader.TileMode.CLAMP)
        val p = Path(); Ink.squircle(p, 0f, 0f, w, h, 20 * d); c.drawPath(p, ink.paint); ink.paint.shader = null; c.clipPath(p)
    }

    private fun small(c: Canvas, ink: Ink, key: String, b: RectF) { val i = Apps.icon(this, key, ((if (b.width() < 30 * d) 30 else 60) * d).toInt()) { page.postInvalidateOnAnimation(); refreshSamples(page) }; ink.paint.shader = null; ink.paint.color = Color.BLACK; if (i != null) c.drawBitmap(i, null, b, ink.paint) else ink.round(c, b.left, b.top, b.right, b.bottom, b.width() * 0.23f, 0x40FFFFFF) }
    private fun refreshSamples(v: View) { if (v is ViewGroup) for (i in 0 until v.childCount) refreshSamples(v.getChildAt(i)) else v.invalidate() }

    /** Aperçu fidèle : les vraies apps, rangées par le vrai algorithme. */
    private fun miniature(c: Canvas, ink: Ink, painter: WidgetPainter, l: HomeLayout, w: Float, h: Float) {
        sky(c, ink, w, h); ink.round(c, w / 2 - 14 * d, 6 * d, w / 2 + 14 * d, 13 * d, 4 * d, Color.BLACK)
        val m = 7 * d; val cw = (w - 2 * m) / l.cols; val top = 20 * d; val dockH = 32 * d; val ch = (h - top - dockH - 14 * d) / l.rows; val s = minOf(cw, ch) * 0.7f
        fun tile(cx: Float, cy: Float) = RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
        l.pages.first().forEach { p ->
            val x = m + p.col * cw; val y = top + p.row * ch
            when (val i = p.item) {
                is AppItem -> small(c, ink, i.key, tile(x + cw / 2, y + ch / 2))
                is FolderItem -> { val b = tile(x + cw / 2, y + ch / 2); ink.round(c, b.left, b.top, b.right, b.bottom, s * 0.24f, 0x59FFFFFF); i.apps.take(4).forEachIndexed { n, k -> val q = s * 0.36f; val fx = b.left + s * 0.1f + n % 2 * s * 0.44f; val fy = b.top + s * 0.1f + n / 2 * s * 0.44f; small(c, ink, k, RectF(fx, fy, fx + q, fy + q)) } }
                is WidgetItem -> { val b = RectF(x + 2 * d, y + 2 * d, x + p.w * cw - 2 * d, y + p.h * ch - 2 * d); painter.draw(c, i.type, b, i.opt, i.id) }
                else -> {}
            }
        }
        ink.round(c, m, h - dockH - 6 * d, w - m, h - 6 * d, 11 * d, 0x59FFFFFF); val n = l.dock.size
        l.dock.forEachIndexed { i, k -> small(c, ink, k, tile(m + (w - 2 * m) * (i + 0.5f) / n, h - dockH / 2 - 6 * d)) }
    }

    private fun dockSample(c: Canvas, ink: Ink, style: Int, w: Float, h: Float, keys: List<String>) {
        sky(c, ink, w, h); val m = 9 * d
        when (style) { 0 -> ink.round(c, m, m, w - m, h - m, 18 * d, 0x59FFFFFF); 1 -> ink.round(c, m, m, w - m, h - m, h / 2, 0xD9101012.toInt()); 2 -> { ink.paint.color = 0x4D000000; c.drawRect(0f, m, w, h, ink.paint) }
            4 -> { ink.stroke.shader = null; ink.stroke.color = 0xB3FFFFFF.toInt(); ink.stroke.strokeWidth = 1.3f * d; val p = Path(); Ink.squircle(p, m, m, w - m, h - m, 18 * d); c.drawPath(p, ink.stroke) } }
        val s = 32 * d; keys.forEachIndexed { i, k -> val x = m + (w - 2 * m) * (i + 0.5f) / keys.size; small(c, ink, k, RectF(x - s / 2, h / 2 - s / 2, x + s / 2, h / 2 + s / 2)) }
    }

    private val samples = HashMap<String, Bitmap>()
    private fun iconSample(c: Canvas, ink: Ink, style: Int, w: Float, h: Float, keys: List<String>) {
        sky(c, ink, w, h); val s = 44 * d
        keys.forEachIndexed { i, k ->
            val id = "$k$style@${Prefs.iconTint}"; val b = samples[id]
            if (b == null) { Halo.io.execute { val r = Apps.sample(this, k, s.toInt(), style); if (r != null) Halo.ui.post { if (samples.put(id, r) == null) refreshSamples(page) } } }
            else { val x = w * (0.28f + 0.44f * (i % 2)); val y = h * (0.28f + 0.44f * (i / 2)); c.drawBitmap(b, x - s / 2, y - s / 2, null) }
        }
    }

    // --- Écran ---

    private fun screenTab() {
        header(tr("Écran", "Screen")); val ink = Ink(this); val board = NewsBoard(ink, WidgetPainter(this, ink).more); val scene = PhotoScene(this).also { it.load() }; val began = SystemClock.uptimeMillis()
        val hero = object : View(this) {
            var t0 = began; private val p = Path()
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat(); val t = (SystemClock.uptimeMillis() - t0) / 1000f; Ink.squircle(p, 0f, 0f, w, h, 34 * d); c.clipPath(p)
                if (Prefs.lockStyle == 1) { paper(c, board, w, h, true); return }
                scene.draw(c, w, h, t, 0f, Prefs.wallStyle); ClockFace.draw(c, ink, w / 2, 34 * d, w * 0.9f, Prefs.clockStyle, Prefs.clockColor, System.currentTimeMillis())
                if (t < scene.duration(Prefs.wallStyle)) postInvalidateOnAnimation()
            }
            fun replay() { t0 = SystemClock.uptimeMillis(); invalidate() }
        }
        hero.setOnClickListener { hero.replay() }; hero.contentDescription = tr("Aperçu de l'écran, toucher pour rejouer", "Screen preview, tap to replay")
        page.addView(hero, LinearLayout.LayoutParams(dp(232), dp(430)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(16) })
        val lead = Prefs.stars.joinToString { Feeds.name(it) }
        card(head(tr("Écran verrouillé", "Lock screen")), Ui.switch(this, tr("Écran verrouillé Halo", "Halo lock screen"), if (island()) tr("Il apparaît quand tu appuies sur Power. Ton empreinte ou ton code reste obligatoire.", "It appears when you press the power button. Your fingerprint or PIN is still required.") else tr("Active d'abord l'island dans le premier onglet.", "Turn on the island in the first tab first."), Prefs.lockScreen) { Prefs.lockTold = true; Prefs.lockScreen = it },
            Ui.choices(this, 2, 132, 262, { Prefs.lockStyle }, { if (it == 0) tr("Horloge", "Clock") else tr("Actualité", "News") }, { c, i, w, h -> val q = Path(); Ink.squircle(q, 0f, 0f, w, h, 22 * d); c.clipPath(q); if (i == 1) paper(c, board, w, h, true) else { scene.draw(c, w, h, 9f, 0f, Prefs.wallStyle); ClockFace.draw(c, ink, w / 2, 20 * d, w * 0.9f, Prefs.clockStyle, Prefs.clockColor, System.currentTimeMillis()) } }) { Prefs.lockTold = true; Prefs.lockStyle = it; if (it == 1) Web.board(); if (!Prefs.lockScreen) Prefs.lockScreen = true; again() },
            Ui.switch(this, tr("Masquer le contenu", "Hide content"), tr("Seul le nom de l'app s'affiche tant que c'est verrouillé", "Only the app name is shown while locked"), Prefs.hideLocked) { Prefs.hideLocked = it })
        card(head(tr("Médias mis en avant", "Featured outlets")), note(tr("Leurs articles s'affichent sur l'écran verrouillé et la veille « Actualité », et ils sont plus nombreux dans tes widgets.", "Their articles appear on the “News” lock screen and screen saver, and take more room in your widgets.")),
            Ui.row(this, lead, if (pickStars) tr("Touche un média pour l'ajouter ou le retirer (5 au maximum)", "Tap an outlet to add or remove it (up to 5)") else tr("Touche ici pour changer", "Tap here to change"), if (pickStars) R.drawable.ic_close else R.drawable.ic_edit) { pickStars = !pickStars; again() }, if (pickStars) outlets() else Space(this))
        card(head(tr("Fond animé", "Live wallpaper")), note(tr("Ta photo s'anime quand l'écran s'allume, puis se fige pour économiser la batterie. Ton fond actuel n'est remplacé que si tu confirmes sur l'écran suivant.", "Your photo moves when the screen turns on, then freezes to save battery. Your current wallpaper is only replaced if you confirm on the next screen.")),
            LinearLayout(this).apply { addView(Ui.chip(context, if (scene.hasPhoto) tr("Changer de photo", "Change photo") else tr("Choisir une photo", "Choose a photo"), !scene.hasPhoto) { pick() }); addView(Ui.chip(context, tr("Appliquer", "Apply"), scene.hasPhoto) { applyWallpaper() }) },
            LinearLayout(this).apply { setPadding(0, dp(12), 0, dp(4)); PhotoScene.names.forEachIndexed { i, n -> addView(Ui.text(context, n, 14f, if (Prefs.wallStyle == i) Color.BLACK else Color.WHITE, Fonts.semibold).apply { gravity = Gravity.CENTER; background = Ui.shape(if (Prefs.wallStyle == i) Color.WHITE else Tint.FILL, 20 * d)
                setOnClickListener { Prefs.wallStyle = i; val y = scroller.scrollY; build(); scroller.post { scroller.scrollTo(0, y) }; Halo.changed() } }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { if (i > 0) marginStart = dp(6) }) } })
        card(head(tr("Horloge", "Clock")), Ui.choices(this, ClockFace.names.size, 118, 132, { Prefs.clockStyle }, { ClockFace.names[it] }, { c, i, w, h -> sky(c, ink, w, h); ClockFace.draw(c, ink, w / 2, 14 * d, w * 0.9f, i, Prefs.clockColor, System.currentTimeMillis()) }) { Prefs.clockStyle = it; hero.invalidate(); Halo.changed() },
            Ui.choices(this, ClockFace.colors.size, 52, 52, { ClockFace.colors.indexOf(Prefs.clockColor) }, { "" }, { c, i, w, h -> ink.round(c, 0f, 0f, w, h, 18 * d, ClockFace.colors[i]) }) { Prefs.clockColor = ClockFace.colors[it]; hero.invalidate(); refreshSamples(page); Halo.changed() })
        card(head(tr("Écran de veille animé", "Animated screen saver")), note(tr("Il apparaît quand le téléphone charge et que l'écran s'éteindrait : heure, météo, batterie et nombre de notifications. Sur batterie il ne tourne pas, et il se fige si le téléphone chauffe.", "It appears while the phone is charging, when the screen would turn off: time, weather, battery and number of notifications. It does not run on battery and freezes if the phone gets warm.")),
            Ui.choices(this, StandbyArt.names.size, 132, 262, { Prefs.standby }, { StandbyArt.names[it] }, { c, i, w, h -> val q = Path(); Ink.squircle(q, 0f, 0f, w, h, 22 * d); c.clipPath(q); c.drawColor(Color.BLACK); if (i == 3) { paper(c, board, w, h, false); return@choices }; StandbyArt.draw(c, ink, w, h, 9f, i, Prefs.accent, 1f); val y = h * (if (i == 2) 0.44f else 0.3f); ink.text(c, android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date()), w / 2, y, 30f, Tint.WHITE, Typeface.create("serif", Typeface.NORMAL), 1); Motif.signature(c, ink, w / 2, h - 18 * d, 8f, Tint.WHITE) }) { Prefs.standby = it; if (it == 3) Web.board() },
            LinearLayout(this).apply { setPadding(0, dp(10), 0, dp(4)); addView(Ui.chip(context, tr("Voir en grand", "Full preview"), true) { startActivity(Intent(context, StandbyActivity::class.java)) }); addView(Ui.chip(context, tr("Activer", "Turn on")) { runCatching { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }.onFailure { toast(tr("Cherche « Écran de veille » dans les Paramètres", "Look for “Screen saver” in Settings")) } }) },
            note(tr("Après « Activer », choisis « ${getString(R.string.dream)} ».", "After “Turn on”, choose “${getString(R.string.dream)}”.")))
    }

    /** Écran « Actualité » en miniature, dessiné comme en grand puis réduit. */
    private fun paper(c: Canvas, board: NewsBoard, w: Float, h: Float, lock: Boolean) {
        val k = w / (390 * d); val hh = h / k; val ink = Ink(this); c.save(); c.scale(k, k); val full = 390 * d; if (lock) board.backdrop(c, full, hh, 1f) else c.drawColor(Color.BLACK)
        val y = ClockFace.draw(c, ink, full / 2, 46 * d, full * 0.72f, 0, if (lock) Prefs.clockColor else Color.WHITE, System.currentTimeMillis()) + 14 * d; val q = RectF(14 * d, y, full - 14 * d, hh - 34 * d)
        board.card(c, board.article ?: NewsBoard.sample(Feeds.name(Prefs.stars[0])), q, 0f, 1f, ""); c.restore()
    }

    private fun outlets() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; val on = Prefs.stars
        for (h in (on + Prefs.newsSites + Feeds.sites.filter { it.english == Lang.english || it.zone == 1 }.map { it.host }).distinct()) addView(step(h in on, Feeds.name(h), Feeds.ZONES[Feeds.site(h)?.zone ?: 1]) {
            val next = if (h in on) on - h else on + h
            if (next.isEmpty()) toast(tr("Garde au moins un média", "Keep at least one outlet")) else if (next.size > 5) toast(tr("5 médias au maximum : retires-en un", "5 outlets at most: remove one first")) else { Prefs.stars = next; Web.stale(); if (Prefs.board) Web.board(); again() }
        })
    }

    // --- À propos ---

    private fun aboutTab() {
        header(tr("À propos", "About")); val ink = Ink(this); val v = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty(); val began = SystemClock.uptimeMillis()
        val hero = object : View(this) {
            private val p = Path()
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat(); val t = (SystemClock.uptimeMillis() - began) / 1000f; Ink.squircle(p, 0f, 0f, w, h, 30 * d); c.clipPath(p); c.drawColor(Color.BLACK); StandbyArt.draw(c, ink, w, h, 4f + t, 0, Prefs.accent, (t / 1.4f).coerceAtMost(1f))
                ink.text(c, "Halo", w / 2, h * 0.3f, 54f, Tint.WHITE, Typeface.create("serif", Typeface.NORMAL), 1); ink.text(c, "Version $v", w / 2, h * 0.3f + 42 * d, 14f, 0xB3FFFFFF.toInt(), Fonts.medium, 1); Motif.signature(c, ink, w / 2, h - 34 * d, 18f, Tint.WHITE)
                if (t < 12f) postInvalidateDelayed(33)
            }
        }
        page.addView(hero, LinearLayout.LayoutParams(-1, dp(300)).apply { bottomMargin = dp(12) })
        card(head(tr("Le concepteur", "The creator")), Ui.text(this, Motif.AUTHOR, 26f, Color.WHITE, Typeface.create("serif", Typeface.NORMAL)), note(tr("Concepteur et développeur de Halo. L'idée : un téléphone Android plus beau, plus vivant et plus simple, sans fatiguer la batterie.", "Designer and developer of Halo. The idea: an Android phone that is more beautiful, more alive and simpler, without draining the battery.")),
            Ui.row(this, tr("Voir ses projets", "See their projects"), "github.com/bbasabana", R.drawable.ic_public) { web("https://github.com/bbasabana") })
        card(head(tr("Le projet", "The project")), Ui.row(this, tr("Code source", "Source code"), tr("Halo est libre et gratuit, licence Apache 2.0", "Halo is free and open source, Apache 2.0 license"), R.drawable.ic_public) { web("https://github.com/bbasabana/Halo-island") },
            Ui.row(this, tr("Signaler un problème ou proposer une idée", "Report a problem or suggest an idea"), "", R.drawable.ic_edit_note) { web("https://github.com/bbasabana/Halo-island/issues") },
            Ui.row(this, tr("Dernière version", "Latest version"), tr("Télécharger l'APK", "Download the APK"), R.drawable.ic_download) { web("https://github.com/bbasabana/Halo-island/releases/latest") })
        card(head(tr("Confidentialité", "Privacy")), note(tr("Tes notifications restent sur ton téléphone. Internet ne sert qu'à l'actualité, à la météo et au sport. Aucun compte, aucune publicité, aucun suivi.", "Your notifications stay on your phone. The Internet is only used for news, weather and sports. No account, no ads, no tracking.")), note(tr("Météo : Open-Meteo. Sport : TheSportsDB. Les articles appartiennent à leurs éditeurs.", "Weather: Open-Meteo. Sports: TheSportsDB. Articles belong to their publishers.")))
    }
    private fun web(u: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }.onFailure { toast(tr("Aucun navigateur trouvé", "No browser found")) } }

    private fun pick() { val i = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES) else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE); runCatching { startActivityForResult(i, 3) } }

    private fun applyWallpaper() {
        val c = ComponentName(this, HaloWallpaper::class.java)
        runCatching { startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, c)) }.recoverCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }.onFailure { toast(tr("Ce téléphone ne propose pas les fonds animés", "This phone does not support live wallpapers")) }
    }

    @Deprecated("Deprecated in Java") override fun onActivityResult(req: Int, res: Int, data: Intent?) { if (req == 3 && res == RESULT_OK) data?.data?.let { u -> Photos.save(this, u) { ok -> if (!ok) toast(tr("Photo illisible, essaie-en une autre", "Unreadable photo, try another one")) else if (tab == 2) build() } } }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); build() }
}

/** Exemples pour essayer l'island sans attendre un vrai appel. */
object Demo {
    val keys = listOf("d1", "d2", "d3")

    fun play(events: List<IslandEvent>, e: IslandEngine = Halo.engine, show: () -> Unit = { Halo.onEngine?.invoke() }) {
        fun clean() = keys.forEach { e.remove(it, System.currentTimeMillis()) }
        clean(); events.forEach { e.post(it, System.currentTimeMillis()) }; show()
        Halo.ui.removeCallbacksAndMessages("demo")
        // Les démonstrations ne restent pas accrochées à l'island.
        Halo.ui.postAtTime({ clean(); show() }, "demo", SystemClock.uptimeMillis() + 14_000)
    }
    private val nothing = {}
    private fun act(s: String, i: Int = 0, r: Role = Role.NEUTRAL) = IslandAction(s, i, r) { Halo.remove("d1") }
    private fun now() = System.currentTimeMillis()

    private fun cover(): Bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); p.shader = LinearGradient(0f, 0f, 160f, 160f, 0xFFFF5F6D.toInt(), 0xFFFFC371.toInt(), Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null; p.color = 0x55FFFFFF; c.drawCircle(110f, 60f, 44f, p); p.color = 0x44000000; c.drawCircle(50f, 120f, 60f, p) }
    private fun song(key: String) = cover().let { IslandEvent(key, Kind.MEDIA, tr("Lever du jour", "Daybreak"), "Halo Sessions", accent = Pics.accent(it), art = it, payload = MediaInfo(true, 214_000, 61_000, SystemClock.elapsedRealtime(), 1f, {}, nothing, nothing, nothing)) }
    private fun timer(key: String) = IslandEvent(key, Kind.TIMER, tr("Minuteur", "Timer"), clockBase = now() + 215_000, countDown = true, actions = listOf(act("Pause", R.drawable.ic_pause), act(tr("Annuler", "Cancel"), R.drawable.ic_close, Role.DESTRUCTIVE)))

    class Try(val name: String, val icon: Int, val color: Int, val make: () -> List<IslandEvent>)
    fun color(k: Kind) = when (k) { Kind.MESSAGE -> Tint.GREEN; Kind.MEDIA -> 0xFFFF4F79.toInt(); Kind.LOCK, Kind.UNLOCK -> Tint.TEAL; Kind.VOLUME, Kind.RINGER, Kind.NOTIFICATION -> Tint.RED; Kind.NETWORK -> Tint.BLUE; else -> Tint.of(k) }

    val all: List<Try> get() = listOf(
        Try(tr("Appel", "Call"), R.drawable.ic_call, Tint.GREEN) { listOf(IslandEvent("d1", Kind.CALL_INCOMING, "Maria Castillo", "Mobile", actions = listOf(act(tr("Refuser", "Decline"), R.drawable.ic_call_end, Role.DESTRUCTIVE), act(tr("Répondre", "Answer"), R.drawable.ic_call, Role.POSITIVE)))) },
        Try("Message", R.drawable.ic_chat_bubble, Tint.GREEN) { listOf(IslandEvent("d1", Kind.MESSAGE, "Paul", tr("On se retrouve à 18 h devant le café ? J'ai réservé la table du fond.", "Shall we meet at 6 PM outside the cafe? I booked the table at the back."), accent = Tint.GREEN, actions = listOf(act(tr("Répondre", "Reply"), 0, Role.REPLY), act(tr("Marquer comme lu", "Mark as read"))))) },
        Try(tr("Charge", "Charging"), R.drawable.ic_bolt, Tint.GREEN) { listOf(IslandEvent("d1", Kind.CHARGING, tr("En charge", "Charging"), tr("Pleine à 16:32", "Full at 4:32 PM"), progress = 0.66f)) },
        Try(tr("Musique", "Music"), R.drawable.ic_music_note, 0xFFFF4F79.toInt()) { listOf(song("d1")) },
        Try(tr("Deux en 1", "Two in 1"), R.drawable.ic_add, Tint.INDIGO) { listOf(timer("d1"), song("d2")) },
        Try(tr("Minuteur", "Timer"), R.drawable.ic_timer, Tint.ORANGE) { listOf(timer("d1")) },
        Try(tr("Écouteurs", "Headphones"), R.drawable.ic_headphones, Tint.BLUE) { listOf(IslandEvent("d1", Kind.BLUETOOTH, "Galaxy Buds", tr("Connecté", "Connected"), progress = 0.75f, accent = Tint.GREEN, payload = R.drawable.ic_headphones)) },
        Try(tr("Ouverture", "Unlock"), R.drawable.ic_lock_open, Tint.TEAL) { listOf(IslandEvent("d1", Kind.UNLOCK, tr("Déverrouillé", "Unlocked"))) },
        Try(tr("Code SMS", "SMS code"), R.drawable.ic_key, Tint.BLUE) { listOf(IslandEvent("d1", Kind.CODE, tr("Ma banque", "My bank"), tr("Votre code est 482913", "Your code is 482913"), actions = listOf(act(tr("Copier 482913", "Copy 482913"), R.drawable.ic_content_copy)))) },
        Try(tr("Fichier", "File"), R.drawable.ic_download, Tint.BLUE) { listOf(IslandEvent("d1", Kind.TRANSFER, tr("Réception Bluetooth", "Receiving via Bluetooth"), "vacances.mp4", progress = 0.42f, actions = listOf(act(tr("Annuler", "Cancel"), 0, Role.DESTRUCTIVE)))) },
        Try("Navigation", R.drawable.ic_navigation, Tint.BLUE) { listOf(IslandEvent("d1", Kind.NAVIGATION, "250 m", tr("Tourner à droite, avenue de la Paix", "Turn right onto Peace Avenue"))) },
        Try(tr("Silencieux", "Silent"), R.drawable.ic_volume_off, Tint.RED) { listOf(IslandEvent("d1", Kind.RINGER, tr("Silencieux", "Silent"), accent = Tint.RED, payload = R.drawable.ic_volume_off)) },
        Try(tr("Micro", "Mic"), R.drawable.ic_fiber_manual_record, Tint.RED) { listOf(IslandEvent("d1", Kind.RECORDING, tr("Enregistreur", "Recorder"), clockBase = now() - 6000, actions = listOf(act(tr("Arrêter", "Stop"), 0, Role.DESTRUCTIVE)))) },
        Try(tr("Batterie", "Battery"), R.drawable.ic_battery_alert, Tint.RED) { listOf(IslandEvent("d1", Kind.BATTERY_LOW, tr("Batterie faible", "Low battery"), tr("15 % restants", "15% left"), progress = 0.15f)) },
    )
}

/** adb shell am broadcast -n app.halo.island/app.halo.ui.DemoReceiver --ei n 3 --es do expand */
class DemoReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Halo.onEngine == null) return
        val n = i.getIntExtra("n", -1); if (n >= 0) Demo.all.getOrNull(n)?.let { Demo.play(it.make()) }
        val now = System.currentTimeMillis()
        when (i.getStringExtra("do")) { "expand" -> Halo.engine.expand(now); "hub" -> Halo.engine.openHub(now); "close" -> Halo.engine.collapse(now)
            "standby" -> c.startActivity(Intent(c, StandbyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Halo.onEngine?.invoke()
    }
}
