package app.halo

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import app.halo.core.*
import app.halo.home.HomeActivity
import app.halo.service.Web
import app.halo.ui.Motif
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class HaloApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Halo.init(this)
        // Coupe-circuit : on note l'heure du plantage puis on laisse Android faire.
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { Prefs.sp.edit().putString("crashes", CrashGuard.encode(CrashGuard().record(CrashGuard.decode(Prefs.sp.getString("crashes", null)), System.currentTimeMillis()))).commit() }
            next?.uncaughtException(t, e)
        }
    }
    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); Halo.language() }
}

/** Notification prête à afficher sur l'écran verrouillé. */
class Note(key: String, pkg: String, val title: String, val text: String, val icon: Bitmap?, time: Long, loud: Boolean, val sensitive: Boolean, val open: () -> Unit, val dismiss: () -> Unit) : Mark(key, pkg, time, loud)

/** État partagé du processus. Tout se lit et s'écrit sur le thread principal. */
object Halo {
    lateinit var app: Context private set
    val ui = Handler(Looper.getMainLooper())
    /** Un seul thread de fond, qui s'éteint quand il n'a rien à faire. */
    val io: ExecutorService = java.util.concurrent.ThreadPoolExecutor(1, 1, 8, TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue()) { r -> Thread(r, "halo-io").apply { priority = Thread.MIN_PRIORITY } }.apply { allowCoreThreadTimeOut(true) }

    val engine = IslandEngine()
    /** Appelé après chaque changement du moteur, quand l'island est active. */
    var onEngine: (() -> Unit)? = null
    var thermal = 0
    var battery = 100
    var plugged = false
    /** Force du réseau, de 0 (hors ligne) à 4, et Wi-Fi ou données mobiles. */
    var signal = 4; var wifi = true
    var media: IslandEvent? = null
    val notes = LinkedHashMap<String, Note>()
    val replies = HashMap<String, (String) -> Unit>()
    private val watchers = LinkedHashSet<() -> Unit>()

    fun init(c: Context) { app = c.applicationContext; Prefs.sp = app.getSharedPreferences("halo", Context.MODE_PRIVATE); Prefs.sp.getString("places", null)?.let(Cities::restore); language() }

    /** Langue choisie dans les réglages, sinon celle du téléphone. À rappeler quand l'une des deux change. */
    fun language() {
        val phone = android.os.LocaleList.getDefault().let { l -> (0 until l.size()).map { l[it].language } }
        val en = Lang.english(Prefs.lang, phone); if (en == Lang.english) return
        Lang.english = en; Web.stale(); changed(); onEngine?.invoke()
    }

    /** L'écran de veille est affiché : l'island se retire pour ne pas marquer l'écran. */
    var dreaming = false; private set
    var onDream: (() -> Unit)? = null
    fun dream(on: Boolean) { if (dreaming != on) { dreaming = on; onDream?.invoke() } }

    val safeMode: Boolean get() = CrashGuard().tripped(CrashGuard.decode(Prefs.sp.getString("crashes", null)), System.currentTimeMillis())
    val locked: Boolean get() = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun post(e: IslandEvent) { if (onEngine == null || !Prefs.enabled(e.kind)) return; engine.post(e, System.currentTimeMillis()); onEngine?.invoke() }
    fun remove(key: String) { if (engine.has(key)) { engine.remove(key, System.currentTimeMillis()); onEngine?.invoke() } }

    fun watch(f: () -> Unit) { watchers.add(f) }
    fun unwatch(f: () -> Unit) { watchers.remove(f) }
    fun changed() { watchers.toList().forEach { it() } }
    /** Une notification est arrivée ou partie : l'accueil et l'island se mettent à jour. */
    fun noted() { changed(); onEngine?.invoke() }
    fun unread() = notes.values.unread(Prefs.seenAt)
    fun badge(pkg: String) = notes.values.count { it.pkg == pkg }
}

object Prefs {
    lateinit var sp: SharedPreferences
    private fun f(k: String, d: Float) = sp.getFloat(k, d)
    val geometry get() = IslandPrefs(f("scale", 1f), f("width", 0f), f("y", 0f), f("x", 0f))
    /** Langue de l'app : « fr », « en » ou vide pour suivre le téléphone. */
    var lang get() = sp.getString("lang", "").orEmpty(); set(v) = sp.edit().putString("lang", v).apply()
    /** Guide de démarrage : terminé ou remis à plus tard, et dernière étape affichée. */
    var setupDone get() = sp.getBoolean("setupDone", false); set(v) = sp.edit().putBoolean("setupDone", v).apply()
    var setupAt get() = sp.getString("setupAt", null); set(v) = sp.edit().putString("setupAt", v).apply()
    /** La suggestion de langue ne se pose qu'une fois. */
    var langAsked get() = sp.getBoolean("langAsked", false); set(v) = sp.edit().putBoolean("langAsked", v).apply()
    var hideIdle get() = sp.getBoolean("hideIdle", false); set(v) = sp.edit().putBoolean("hideIdle", v).apply()
    var tapExpands get() = sp.getBoolean("tapExpands", true); set(v) = sp.edit().putBoolean("tapExpands", v).apply()
    var hideLocked get() = sp.getBoolean("hideLocked", true); set(v) = sp.edit().putBoolean("hideLocked", v).apply()
    /** Thème de la batterie et du réseau dans l'island ; pays vide = celui du téléphone. */
    var motif get() = sp.getInt("motif", 0); set(v) = sp.edit().putInt("motif", v).apply()
    var country get() = sp.getString("country", "").orEmpty(); set(v) = sp.edit().putString("country", v).apply()
    var chargeStyle get() = sp.getInt("chargeStyle", 0); set(v) = sp.edit().putInt("chargeStyle", v).apply()
    /** Écran de veille : 0 soie, 1 galaxie, 2 sphère, 3 actualité. */
    var standby get() = sp.getInt("standby", 0); set(v) = sp.edit().putInt("standby", v).apply()
    /** Sans choix de l'utilisateur, l'écran verrouillé Halo suit l'accueil : actif si Halo est l'accueil par défaut. */
    var lockScreen get() = if (sp.contains("lockScreen")) sp.getBoolean("lockScreen", false) else HomeActivity.held(Halo.app); set(v) = sp.edit().putBoolean("lockScreen", v).apply()
    /** Écran verrouillé : 0 horloge et photo, 1 actualité. */
    var lockStyle get() = sp.getInt("lockStyle", 0); set(v) = sp.edit().putInt("lockStyle", v).apply()
    /** Le choix de l'écran verrouillé n'est proposé qu'une fois. */
    var lockTold get() = sp.getBoolean("lockTold", false); set(v) = sp.edit().putBoolean("lockTold", v).apply()
    /** Médias mis en avant : écran verrouillé, veille, et davantage d'articles dans les widgets. */
    var stars: List<String> get() = sp.getString("stars", null)?.split(',')?.filter { it.isNotEmpty() }?.ifEmpty { null } ?: Feeds.stars(Lang.english, Motif.here()); set(v) = sp.edit().putString("stars", v.joinToString(",")).apply()
    /** L'actualité s'affiche hors de l'accueil. */
    val board get() = lockStyle == 1 && lockScreen || standby == 3
    var clockStyle get() = sp.getInt("clockStyle", 0); set(v) = sp.edit().putInt("clockStyle", v).apply()
    var clockColor get() = sp.getInt("clockColor", -1); set(v) = sp.edit().putInt("clockColor", v).apply()
    var dockStyle get() = sp.getInt("dockStyle", 0); set(v) = sp.edit().putInt("dockStyle", v).apply()
    var iconStyle get() = sp.getInt("iconStyle", 0); set(v) = sp.edit().putInt("iconStyle", v).apply()
    var iconScale get() = f("iconScale", 1f).coerceIn(0.65f, 1.25f); set(v) = sp.edit().putFloat("iconScale", v).apply()
    /** Dernière fois où l'utilisateur a dit « vu » dans l'island. */
    var seenAt get() = sp.getLong("seenAt", 0L); set(v) = sp.edit().putLong("seenAt", v).apply()
    /** Style des widgets : 0 verre clair, 1 verre fumé, 2 couleur. */
    var skin get() = sp.getInt("skin", 0); set(v) = sp.edit().putInt("skin", v).apply()
    /** Couleur d'accent des widgets et couleur des icônes monochromes. */
    var accent get() = sp.getInt("accent", 0xFFFF9F0A.toInt()); set(v) = sp.edit().putInt("accent", v).apply()
    var iconTint get() = sp.getInt("iconTint", 0xFF9CC4FF.toInt()); set(v) = sp.edit().putInt("iconTint", v).apply()
    var newsSites: List<String> get() = sp.getString("newsSites", null)?.split(',')?.filter { it.isNotEmpty() } ?: Feeds.basic(Lang.english, Motif.here()); set(v) = sp.edit().putString("newsSites", v.joinToString(",")).putBoolean("newsAbroad", true).apply()
    /** Un choix de sites fait avant l'arrivée des rubriques Afrique et Monde : on les ajoute une seule fois. */
    fun addAbroad() { if (sp.contains("newsSites") && !sp.getBoolean("newsAbroad", false)) newsSites = (newsSites + Feeds.abroad).distinct() }
    fun note(id: String) = sp.getString("note_$id", "").orEmpty()
    fun note(id: String, s: String) = sp.edit().apply { if (s.isBlank()) remove("note_$id") else putString("note_$id", s.trim()) }.apply()
    var labels get() = sp.getBoolean("labels", true); set(v) = sp.edit().putBoolean("labels", v).apply()
    var template get() = runCatching { Template.valueOf(sp.getString("template", "GLASS")!!) }.getOrDefault(Template.GLASS); set(v) = sp.edit().putString("template", v.name).apply()
    var layout: String? get() = sp.getString("layout", null); set(v) = sp.edit().putString("layout", v).apply()
    var wallStyle get() = sp.getInt("wallStyle", 0); set(v) = sp.edit().putInt("wallStyle", v).apply()

    /** Le volume a déjà sa barre dans One UI : désactivé au départ. */
    fun enabled(k: Kind) = sp.getBoolean("k_$k", k != Kind.VOLUME)
    fun enable(k: Kind, on: Boolean) = sp.edit().putBoolean("k_$k", on).apply()
}
