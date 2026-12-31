package app.halo.ui

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.*
import android.view.animation.PathInterpolator
import android.widget.*
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.home.Apps
import app.halo.home.HomeActivity
import app.halo.service.Access
import app.halo.service.Web
import app.halo.ui.Ui.dp
import app.halo.wallpaper.*

/**
 * Guide de démarrage : une question par écran, tout peut être passé, et rien n'est à chercher dans les réglages.
 * Il reprend où il s'est arrêté, et revient seul au premier plan quand une autorisation vient d'être donnée.
 */
class SetupActivity : Activity() {
    private lateinit var bar: LinearLayout; private lateinit var scroller: ScrollView; private lateinit var page: LinearLayout; private lateinit var foot: LinearLayout
    private val d get() = resources.displayMetrics.density
    private val samples: Samples by lazy { Samples(this) { page.postInvalidateOnAnimation(); samples.refresh(page) } }
    private val art by lazy { GuideArt(samples.ink) }; private val scene by lazy { PhotoScene(this) }
    private var step = Step.WELCOME; private var ask = Ask.FIRST; private var seen: Seen? = null; private var tries = 0
    /** Ouvert depuis les réglages pour les seules autorisations. */
    private var brief = false
    private var moving = false; private var zone = 0; private var landTab = 0; private var ready = false; private var busy = false; private var left = 0L
    /** Étape rouverte depuis la liste finale : on y revient ensuite. */
    private var fix = false
    private val done get() = Access.done(this)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Halo.language(); Ui.edgeToEdge(window); window.decorView.setBackgroundColor(Color.BLACK)
        fun of(s: String?) = s?.let { n -> Step.entries.firstOrNull { it.name == n } }
        brief = intent.hasExtra("at"); step = of(b?.getString("step")) ?: of(intent.getStringExtra("at")) ?: of(Prefs.setupAt.takeIf { !Prefs.setupDone }) ?: Step.WELCOME
        ask = Ask.entries[b?.getInt("ask") ?: 0]; seen = b?.getString("seen")?.let(Seen::valueOf); tries = b?.getInt("tries") ?: 0
        val root = frame()
        setContentView(root); if (Apps.list.isEmpty()) Apps.load(this) { if (step == Step.LAYOUT || step == Step.ICONS) show(false) else if (step == Step.DONE) prepare() }
        scene.load(); show(false)
    }

    /** Barre d'avancement, page qui défile, boutons toujours visibles en bas. */
    private fun frame(): View {
        bar = LinearLayout(this); page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; foot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller = ScrollView(this).apply { addView(page); isVerticalScrollBarEnabled = false; isFillViewport = true }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(bar, LinearLayout.LayoutParams(-1, dp(4)).apply { setMargins(dp(24), dp(14), dp(24), dp(14)) }); addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f)); addView(foot) }
        root.setOnApplyWindowInsetsListener { _, i -> val (t, bo) = Ui.insets(i); root.setPadding(0, t, 0, Ui.ime(i).coerceAtLeast(bo)); i }
        return root
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("step", step.name); o.putInt("ask", ask.ordinal); o.putString("seen", seen?.name); o.putInt("tries", tries) }
    private val arrived: () -> Unit = { samples.refresh(page) }
    override fun onPause() { Halo.unwatch(arrived); super.onPause() }

    override fun onResume() {
        super.onResume(); Halo.watch(arrived); val s = seen; seen = null; waiting = 0
        if (step in done) return granted()
        if (s != null && !moving) { tries++; ask = Guide.after(step, s, Build.VERSION.SDK_INT, Access.source(this), Access.notifs(this)); show(true) }
    }

    /** L'autorisation est là : on le montre un instant, puis on avance tout seul. */
    private fun granted() {
        if (moving) return; moving = true
        (foot.getChildAt(0) as? TextView)?.apply { text = tr("Autorisé  ✓", "Allowed  ✓"); setTextColor(Color.BLACK); background = Ui.shape(Tint.GREEN, 27 * d) }
        page.postDelayed({ moving = false; if (!isFinishing) next() }, 750)
    }

    private fun next() {
        if (step == Step.DONE) return
        if (fix) { fix = false; return go(Step.DONE) }
        val n = Guide.next(step, Access.maker, done); if (brief && n > Step.ALIVE) { finish(); return }
        go(n)
    }
    private fun go(s: Step) { step = s; ask = Ask.FIRST; tries = 0; if (!brief && !Prefs.setupDone) Prefs.setupAt = s.name; show(true) }
    @Deprecated("Deprecated in Java") override fun onBackPressed() {
        if (moving) return; if (ask != Ask.FIRST) { ask = Ask.FIRST; return show(true) }
        if (fix) { fix = false; return go(Step.DONE) }
        val b = if (brief || step == Step.DONE) null else Guide.back(step, Access.maker, done); if (b == null) finish() else go(b)
    }

    private fun later() { Prefs.setupDone = true; finish() }

    /** Part vers un écran d'Android en rappelant quoi y toucher. */
    private fun leave(s: Seen, hint: String, open: () -> Boolean) {
        seen = s; waiting = SystemClock.elapsedRealtime(); if (hint.isNotEmpty()) Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
        if (!open()) { seen = null; waiting = 0; Toast.makeText(this, tr("Ce téléphone n'a pas cet écran", "This phone does not have that screen"), Toast.LENGTH_LONG).show() }
    }

    // --- Mise en page ---

    private fun show(slide: Boolean) {
        val all = Guide.steps(Access.maker, done, step).filter { !brief || it in Step.HOME..Step.ALIVE }; bar.removeAllViews(); val at = Step.entries.indexOf(step)
        all.forEach { s -> bar.addView(View(this).apply { background = Ui.shape(if (s.ordinal <= at) Color.WHITE else Tint.FILL, 2 * d) }, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }) }
        page.removeAllViews(); foot.removeAllViews(); page.setPadding(dp(22), 0, dp(22), dp(16)); foot.setPadding(dp(22), dp(8), dp(22), dp(8)); draw(); scroller.scrollTo(0, 0)
        if (slide) { page.alpha = 0f; page.translationX = 40 * d; page.animate().alpha(1f).translationX(0f).setDuration(280).setInterpolator(PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start() }
    }

    /** Illustration animée. Elle s'arrête d'elle-même pour ne pas user la batterie. */
    private fun hero(tall: Int, sky: Boolean = true, loop: Boolean = true, paint: (Canvas, Float, Float, Float) -> Unit) = page.addView(object : View(this) {
        private val p = Path(); private val t0 = SystemClock.uptimeMillis(); private val still = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val t = (SystemClock.uptimeMillis() - t0) / 1000f; Ink.squircle(p, 0f, 0f, w, h, 32 * d); c.clipPath(p); if (sky) samples.sky(c, w, h)
            paint(c, w, h, if (still) GuideArt.LOOP * 0.55f else if (loop) t % GuideArt.LOOP else t); if (!still && t < GuideArt.LOOP * 6) postInvalidateDelayed(16)
        }
    }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-1, dp(tall)).apply { bottomMargin = dp(20) })

    private fun say(title: String, text: String) {
        page.addView(Ui.text(this, title, 27f, Color.WHITE, Fonts.bold).apply { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true; setPadding(0, 0, 0, dp(8)) })
        if (text.isNotEmpty()) page.addView(Ui.text(this, text, 16f, 0xFFB4B4BB.toInt()).apply { setLineSpacing(0f, 1.15f); setPadding(0, 0, 0, dp(14)) })
    }
    private fun small(s: String) = page.addView(Ui.text(this, s, 14f, Tint.GREY).apply { setLineSpacing(0f, 1.12f); setPadding(0, dp(10), 0, dp(4)) })
    private fun add(v: View) = page.addView(v)

    private fun main(label: String, run: () -> Unit) = foot.addView(Ui.text(this, label, 17f, Color.BLACK, Fonts.semibold).apply { gravity = Gravity.CENTER; background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x30000000), Ui.shape(Color.WHITE, 27 * d), null); setOnClickListener { if (!moving) run() } }, 0, LinearLayout.LayoutParams(-1, dp(54)))
    private fun skip(label: String = tr("Passer", "Skip"), run: () -> Unit = ::next) = foot.addView(Ui.text(this, label, 15.5f, 0xFFB4B4BB.toInt(), Fonts.medium).apply { gravity = Gravity.CENTER; setOnClickListener { if (!moving) run() } }, LinearLayout.LayoutParams(-1, dp(48)))
    private fun link(label: String, run: () -> Unit) = page.addView(Ui.text(this, label, 15f, Tint.BLUE, Fonts.medium).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = dp(44); setOnClickListener { if (!moving) run() } })

    /** Consigne numérotée. */
    private fun line(n: Int, s: String) = page.addView(LinearLayout(this).apply {
        setPadding(0, dp(6), 0, dp(6)); addView(Ui.text(context, "$n", 14f, Color.BLACK, Fonts.bold).apply { gravity = Gravity.CENTER; background = Ui.shape(Color.WHITE, 13 * d) }, LinearLayout.LayoutParams(dp(26), dp(26)))
        addView(Ui.text(context, s, 16f, Color.WHITE).apply { setPadding(dp(12), dp(1), 0, 0); setLineSpacing(0f, 1.1f) }, LinearLayout.LayoutParams(0, -2, 1f))
    })

    // --- Étapes ---

    private fun draw() {
        when (step) {
            Step.WELCOME -> {
                hero(300, false, false) { c, w, h, t -> c.drawColor(Color.BLACK); art.welcome(c, w, h, t, Prefs.accent) }
                say(tr("Bienvenue", "Welcome"), tr("Halo s'installe avec toi, étape par étape. Tu touches « Autoriser », et tu passes ce que tu ne veux pas.", "Halo sets itself up with you, one step at a time. Tap “Allow”, and skip what you don't want."))
                add(Ui.segments(this, listOf(tr("Automatique", "Automatic"), "Français", "English"), listOf("", "fr", "en").indexOf(Prefs.lang).coerceAtLeast(0)) { Prefs.lang = listOf("", "fr", "en")[it]; Prefs.langAsked = true; Halo.language(); show(false) })
                main(tr("Commencer", "Start")) { next() }; skip(tr("Plus tard", "Later"), ::later)
            }
            Step.HOME -> {
                hero(230) { c, w, h, t -> art.home(c, w, h, t) }
                say(tr("Halo comme écran d'accueil", "Halo as your home screen"), tr("Tes apps se rangent toutes seules, et Halo démarre avec le téléphone. Tu peux revenir à ton ancien accueil quand tu veux.", "Your apps sort themselves, and Halo starts with the phone. You can go back to your previous home screen at any time."))
                main(tr("Mettre par défaut", "Set as default")) { left = SystemClock.elapsedRealtime(); waiting = left; HomeActivity.choose(this) }; skip()
            }
            Step.NOTIFICATIONS, Step.ISLAND -> special()
            Step.CALLS -> {
                hero(200) { c, w, h, t -> art.call(c, w, h, t) }
                say(tr("Appels et écouteurs", "Calls and headphones"), tr("Pour répondre ou refuser depuis l'island, et voir la batterie de tes écouteurs.", "To answer or decline from the island, and see your headphones' battery."))
                main(tr("Autoriser", "Allow")) { requestPermissions(Access.extras.toTypedArray(), 1) }; skip()
            }
            Step.ALIVE -> {
                hero(200) { c, w, h, t -> art.alive(c, w, h, t) }
                say(tr("Garder Halo actif", "Keep Halo running"), tr("Ton téléphone ferme les apps en arrière-plan. Autorise Halo à rester ouvert, sinon l'island disparaîtra.", "Your phone closes background apps. Let Halo stay open, or the island will disappear."))
                small(tr("Si ton téléphone propose aussi « Démarrage automatique », active Halo dans cette liste.", "If your phone also offers “Auto-start”, turn Halo on in that list."))
                main(tr("Autoriser", "Allow")) { if (!Access.openAlive(this)) next() }; skip()
            }
            Step.THEME -> {
                say(tr("Ton univers, ton pays", "Your world, your country"), tr("Le style de la batterie et du réseau dans l'island.", "The battery and network style in the island."))
                add(samples.themes { show(false) }); if (Prefs.motif != 4) link("${Motif.flag(Motif.country())}  " + tr("Mettre le drapeau de mon pays", "Use my country's flag")) { Prefs.motif = 4; show(false) } else { small("${Motif.flag(Motif.country())}  ${Motif.land(Motif.country())}"); add(samples.countries(landTab, { landTab = it }) { show(false) }) }
                main(tr("Continuer", "Continue")) { next() }; skip()
            }
            Step.LAYOUT -> {
                say(tr("Ton écran d'accueil", "Your home screen"), tr("Halo trie tes apps par thème. Choisis un modèle ; tu pourras tout déplacer ensuite.", "Halo sorts your apps by theme. Pick a layout; you can move everything later."))
                if (Apps.list.isEmpty()) small(tr("Un instant…", "One moment…")) else {
                    val l = Template.entries.map { HomeActivity.organize(this, it) }
                    add(Ui.choices(this, l.size, 176, 350, { Prefs.template.ordinal }, { Template.entries[it].label }, { c, i, w, h -> samples.miniature(c, l[i], w, h) }) { i -> Prefs.layout?.let { p -> Prefs.sp.edit().putString("layoutPrev", p).apply() }; Prefs.template = Template.entries[i]; Prefs.layout = LayoutCodec.encode(l[i]) })
                }
                main(tr("Continuer", "Continue")) { next() }; skip(tr("Garder comme c'est", "Keep as is"))
            }
            Step.ICONS -> {
                val keys = Apps.dock(this).ifEmpty { Apps.list.map { it.key } }.take(4)
                say(tr("Tes icônes", "Your icons"), tr("Un seul style pour toutes tes apps.", "One style for all your apps."))
                add(Ui.choices(this, Apps.STYLES.size, 150, 150, { Prefs.iconStyle }, { Apps.STYLES[it] }, { c, i, w, h -> samples.iconSample(c, i, w, h, keys) }) { Prefs.iconStyle = it; Apps.clearIcons(); Halo.changed() })
                small(tr("Taille", "Size")); val sizes = listOf(0.8f, 1f, 1.15f); add(Ui.segments(this, listOf(tr("Petites", "Small"), tr("Normales", "Normal"), tr("Grandes", "Large")), sizes.indexOf(Prefs.iconScale)) { Prefs.iconScale = sizes[it]; Halo.changed(); show(false) })
                main(tr("Continuer", "Continue")) { next() }; skip()
            }
            Step.NEWS -> {
                say(tr("Ton actualité", "Your news"), tr("Choisis jusqu'à 5 médias. Ils passeront en premier.", "Pick up to 5 outlets. They will come first."))
                val on = Prefs.stars; if (zone == 0) zone = Feeds.site(on[0])?.zone ?: 1
                add(Ui.segments(this, Feeds.ZONES.subList(1, 4), zone - 1) { zone = it + 1; show(false) })
                val list = Feeds.sites.filter { it.zone == zone && (it.host in on || zone == 1 || it.english == Lang.english) }
                add(Ui.grid(this, 2, list.map { s -> outlet(s, s.host in on) })); main(tr("Continuer", "Continue")) { next() }; skip()
            }
            Step.LOCK -> {
                say(tr("Quand tu appuies sur Power", "When you press the power button"), tr("Choisis ce qui s'affiche sur l'écran verrouillé. Ton empreinte ou ton code reste obligatoire.", "Choose what the lock screen shows. Your fingerprint or PIN is still required."))
                add(Ui.choices(this, 3, 158, 314, { if (!Prefs.lockScreen) 2 else 1 - Prefs.lockStyle }, { listOf(tr("Actualité", "News"), tr("Horloge", "Clock"), tr("Celui du téléphone", "The phone's own"))[it] }, { c, i, w, h ->
                    if (i < 2) samples.lock(c, scene, i == 0, w, h) else { samples.ink.round(c, 0f, 0f, w, h, 22 * d, Tint.FILL); samples.ink.icon(c, R.drawable.ic_lock, w / 2, h / 2, 44 * d, Tint.GREY) }
                }) { i -> Prefs.lockTold = true; Prefs.lockScreen = i < 2; if (i < 2) Prefs.lockStyle = 1 - i; if (i == 0) Web.board() })
                main(tr("Continuer", "Continue")) { Prefs.lockTold = true; next() }; skip()
            }
            Step.PHOTO -> {
                hero(300, false, false) { c, w, h, t -> scene.draw(c, w, h, t, 0f, Prefs.wallStyle) }
                say(tr("Une photo qui bouge", "A photo that moves"), tr("Ta photo s'anime quand l'écran s'allume. Ton fond actuel n'est remplacé que si tu confirmes.", "Your photo moves when the screen turns on. Your current wallpaper is only replaced if you confirm."))
                if (scene.hasPhoto) { link(tr("Changer de photo", "Change photo")) { pickPhoto(this, 3) }; main(tr("Mettre en fond d'écran", "Set as wallpaper")) { applyWallpaper(this); page.postDelayed({ next() }, 700) } } else main(tr("Choisir une photo", "Choose a photo")) { pickPhoto(this, 3) }
                skip(tr("Garder mon fond d'écran", "Keep my wallpaper"))
            }
            Step.STANDBY -> {
                say(tr("Pendant la charge", "While charging"), tr("Un écran de veille animé, avec l'heure et la météo. Il ne tourne jamais sur batterie.", "An animated screen saver with the time and weather. It never runs on battery."))
                add(Ui.choices(this, StandbyArt.names.size, 158, 314, { Prefs.standby }, { StandbyArt.names[it] }, samples::standby) { Prefs.standby = it; if (it == 3) Web.board() })
                small(tr("Sur l'écran suivant, choisis « ${getString(R.string.dream)} ».", "On the next screen, choose “${getString(R.string.dream)}”."))
                main(tr("Activer", "Turn on")) { runCatching { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }.onFailure { Toast.makeText(this, tr("Cherche « Écran de veille » dans les Paramètres", "Look for “Screen saver” in Settings"), Toast.LENGTH_LONG).show() }; page.postDelayed({ next() }, 700) }; skip()
            }
            Step.DONE -> end()
        }
    }

    private fun outlet(s: Site, on: Boolean) = Ui.text(this, s.name, 14.5f, if (on) Color.BLACK else Color.WHITE, Fonts.semibold).apply {
        gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(10), 0, dp(10), 0); height = dp(48); isSelected = on
        background = android.graphics.drawable.InsetDrawable(Ui.shape(if (on) Color.WHITE else Tint.FILL, 16 * d), dp(4)); setOnClickListener {
            val now = Prefs.stars; val n = if (on) now - s.host else now + s.host
            if (n.isEmpty()) Toast.makeText(context, tr("Garde au moins un média", "Keep at least one outlet"), Toast.LENGTH_SHORT).show() else if (n.size > 5) Toast.makeText(context, tr("5 médias au maximum : retires-en un", "5 outlets at most: remove one first"), Toast.LENGTH_SHORT).show()
            else { Prefs.stars = n; Web.stale(); val y = scroller.scrollY; show(false); scroller.post { scroller.scrollTo(0, y) } }
        }
    }

    /** Les deux autorisations qu'Android protège : l'accès aux notifications et l'accessibilité. */
    private fun special() {
        val notes = step == Step.NOTIFICATIONS; val shelf = Guide.shelf(Access.maker); val direct = notes && Build.VERSION.SDK_INT >= 30
        val title = if (notes) tr("Accès aux notifications", "Notification access") else tr("Accessibilité", "Accessibility")
        fun open(plain: Boolean = false) = leave(Seen.SETTING, if (direct) tr("Active l'interrupteur de Halo", "Turn on the Halo switch") else tr("Touche « $shelf », puis Halo", "Tap “$shelf”, then Halo")) { if (notes) Access.openNotifs(this) else Access.openIsland(this, plain) }
        when (ask) {
            Ask.BLOCKED -> {
                hero(220) { c, w, h, t -> art.unlock(c, w, h, t) }
                say(tr("Ton téléphone bloque Halo", "Your phone is blocking Halo"), tr("C'est normal pour une app installée hors du Play Store. On débloque une seule fois.", "This is normal for an app installed outside the Play Store. You only unblock it once."))
                line(1, tr("Touche ⋮ en haut à droite", "Tap ⋮ at the top right")); line(2, tr("Touche « Autoriser les paramètres restreints »", "Tap “Allow restricted settings”")); line(3, tr("Confirme avec ton code, puis reviens ici", "Confirm with your PIN, then come back here"))
                small(tr("Pas de ⋮ ? Touche d'abord l'interrupteur grisé de Halo, puis reviens.", "No ⋮? First tap Halo's greyed-out switch, then come back."))
                link(tr("Ouvrir l'interrupteur de Halo", "Open the Halo switch")) { open() }
                if (!notes) link(tr("Ce n'est pas bloqué, je ne trouve pas Halo", "It isn't blocked, I can't find Halo")) { ask = Ask.LOST; show(true) }
                main(tr("Débloquer", "Unblock")) { leave(Seen.INFO, tr("Touche ⋮ en haut, puis « Autoriser les paramètres restreints »", "Tap ⋮ at the top, then “Allow restricted settings”")) { Access.openInfo(this) } }; skip()
            }
            Ask.LOST -> {
                hero(230) { c, w, h, t -> art.switch(c, w, h, t, title, if (direct) null else shelf) }
                say(tr("On y est presque", "Almost there"), tr("Halo n'est pas encore activé. Voici où le trouver.", "Halo is not on yet. Here is where to find it."))
                if (direct) line(1, tr("Active l'interrupteur de Halo", "Turn on the Halo switch")) else { line(1, tr("Descends et touche « $shelf »", "Scroll down and tap “$shelf”")); line(2, tr("Touche « Halo »", "Tap “Halo”")) }
                line(if (direct) 2 else 3, tr("Active-le, puis touche « Autoriser »", "Turn it on, then tap “Allow”"))
                if (Build.VERSION.SDK_INT >= 33) link(tr("C'est grisé, ou le téléphone refuse", "It's greyed out, or the phone refuses")) { ask = Ask.BLOCKED; show(true) }
                main(tr("Ouvrir les réglages", "Open settings")) { open(tries % 2 == 1) }; skip()
            }
            else -> {
                hero(230) { c, w, h, t -> art.switch(c, w, h, t, title, if (direct) null else shelf) }
                if (ask == Ask.RETRY) say(tr("Maintenant, active Halo", "Now turn Halo on"), tr("Si tu as touché « Autoriser les paramètres restreints », l'interrupteur fonctionne.", "If you tapped “Allow restricted settings”, the switch now works."))
                else if (notes) say(tr("Messages, appels, musique", "Messages, calls, music"), tr("L'island les affiche en haut de l'écran. Ils restent sur ton téléphone : Halo ne les envoie nulle part.", "The island shows them at the top of the screen. They stay on your phone: Halo never sends them anywhere."))
                else say(tr("Afficher l'island", "Show the island"), tr("L'accessibilité permet de dessiner autour de la caméra. Halo ne lit pas ton écran et ne voit pas ce que tu écris.", "Accessibility lets Halo draw around the camera. Halo does not read your screen and does not see what you type."))
                if (!direct) small(tr("Dans la liste : « $shelf », puis Halo.", "In the list: “$shelf”, then Halo.")) else if (ask == Ask.FIRST && Guide.mayBlock(Build.VERSION.SDK_INT, Access.source(this))) small(tr("Si le téléphone refuse, reviens simplement ici : Halo te montre comment débloquer.", "If the phone refuses, just come back here: Halo shows you how to unblock it."))
                main(if (ask == Ask.RETRY) tr("Activer Halo", "Turn Halo on") else tr("Autoriser", "Allow")) { open() }; skip()
            }
        }
    }

    // --- Fin ---

    private fun end() {
        hero(200, false, false) { c, w, h, t -> art.finish(c, w, h, t, ready) }
        if (!ready) { say(tr("Un instant…", "One moment…"), tr("Halo range tes apps et prépare ton écran.", "Halo is sorting your apps and preparing your screen.")); if (Apps.list.isNotEmpty()) page.post { prepare() }; return }
        val ok = done; val miss = listOf(Step.HOME to tr("Écran d'accueil Halo", "Halo home screen"), Step.NOTIFICATIONS to tr("Notifications dans l'island", "Notifications in the island"), Step.ISLAND to tr("Island en haut de l'écran", "Island at the top of the screen"), Step.CALLS to tr("Appels et écouteurs", "Calls and headphones"))
        say(if (miss.all { it.first in ok }) tr("Tout est prêt", "All set") else tr("C'est prêt", "Ready"), if (miss.all { it.first in ok }) tr("Tu peux tout changer plus tard dans l'app Halo.", "You can change everything later in the Halo app.") else tr("Touche une ligne pour ajouter ce qui manque.", "Tap a line to add what is missing."))
        add(Ui.card(this, *miss.map { (s, n) -> Ui.row(this, n, if (s in ok) "" else tr("Pas encore activé", "Not on yet"), if (s in ok) R.drawable.ic_check else R.drawable.ic_chevron_right) { if (s !in done) { fix = true; go(s) } }.also { if (s in ok) (it.getChildAt(1) as ImageView).imageTintList = ColorStateList.valueOf(Tint.GREEN) } }.toTypedArray()))
        main(if (Step.HOME in ok) tr("Voir mon écran", "See my screen") else tr("Terminer", "Finish")) { Prefs.setupDone = true; if (Step.HOME in ok) startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
    }

    /** Vrai travail : rangement des apps et premiers articles, avant de montrer l'écran. */
    private fun prepare() {
        if (ready || busy || isFinishing) return; busy = true
        if (Prefs.layout == null) Prefs.layout = LayoutCodec.encode(HomeActivity.organize(this, Prefs.template))
        if (Prefs.board) Web.board(); page.postDelayed({ ready = true; if (step == Step.DONE && !isFinishing) show(false) }, 900)
    }

    // --- Retours d'Android ---

    @Deprecated("Deprecated in Java") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        // Android n'affiche plus sa question après deux refus : on ouvre alors la liste des accueils.
        if (req == 2 && res != RESULT_OK && SystemClock.elapsedRealtime() - left < 600) runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        if (req == 3 && res == RESULT_OK) data?.data?.let { u -> Photos.save(this, u) { ok -> if (!ok) Toast.makeText(this, tr("Photo illisible, essaie-en une autre", "Unreadable photo, try another one"), Toast.LENGTH_LONG).show() else { scene.load(); if (step == Step.PHOTO) show(false) } } }
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); if (g.isNotEmpty() && step == Step.CALLS && !moving) { if (Step.CALLS in done) granted() else next() } }

    companion object {
        /** Heure du départ vers les réglages ; 0 si le guide n'attend rien. */
        @Volatile private var waiting = 0L

        /** Vrai tant que le guide n'est ni terminé ni remis à plus tard. Une installation où l'island marche déjà n'est pas dérangée. */
        fun pending(c: Context) = !Prefs.setupDone && (Prefs.setupAt != null || !Access.island(c))

        /** Le guide vient d'envoyer l'utilisateur vers un écran d'Android. */
        fun busy() = waiting != 0L && SystemClock.elapsedRealtime() - waiting < 60_000

        /** L'autorisation attendue vient d'arriver : le guide repasse devant, sans que l'utilisateur ait à revenir en arrière. */
        fun comeBack(c: Context) {
            if (waiting == 0L || SystemClock.elapsedRealtime() - waiting > 5 * 60_000) return
            waiting = 0; Halo.ui.postDelayed({ runCatching { c.startActivity(Intent(c, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } }, 650)
        }
    }
}
