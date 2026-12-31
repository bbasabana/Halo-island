package app.halo.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.util.LruCache
import app.halo.Halo
import app.halo.Prefs
import app.halo.core.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Seul endroit de Halo qui va sur Internet. Il télécharge des pages publiques (actualité, météo, sport)
 * quand un widget en a besoin et que l'accueil est affiché. Rien du téléphone n'est envoyé : ni notification,
 * ni message, ni position GPS ; seulement la ville choisie ou cherchée (nom et coordonnées), pour la météo.
 */
object Web {
    var news: List<News> = emptyList(); private set
    /** Sites suivis qui n'ont rien donné au dernier chargement. */
    @Volatile var silent: Set<String> = emptySet(); private set
    private val weather = HashMap<String, Weather>(); private val sport = HashMap<Int, Sport>()
    private val tried = HashMap<String, Long>(); private val busy = HashSet<String>()
    private val pics = object : LruCache<String, Bitmap>(10 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 + 1 }
    private val net = ThreadPoolExecutor(3, 3, 8, TimeUnit.SECONDS, LinkedBlockingQueue()) { r -> Thread(r, "halo-net").apply { priority = Thread.MIN_PRIORITY } }.apply { allowCoreThreadTimeOut(true) }
    private const val FRESH = 30 * 60_000L; private const val RETRY = 2 * 60_000L; private const val MAX = 1_500_000
    private val dir get() = File(Halo.app.cacheDir, "web").apply { mkdirs() }
    private fun file(k: String) = File(dir, Integer.toHexString(k.hashCode()) + "_" + k.length)

    fun weather(city: String) = weather[city]
    fun sport(league: Int) = sport[league]
    fun online(c: Context) = runCatching { c.getSystemService(ConnectivityManager::class.java).activeNetwork != null }.getOrDefault(false)

    /** Toujours en https : une redirection vers http est suivie en https. */
    private fun get(u: String, max: Int = MAX, hops: Int = 3): ByteArray {
        require(u.startsWith("https://"))
        val c = URL(u).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 10_000; c.setRequestProperty("User-Agent", "Halo/1.0 (Android)")
            if (c.responseCode in 301..308 && hops > 0) c.getHeaderField("Location")?.let { return get(Feeds.https(URL(URL(u), it).toString()), max, hops - 1) }
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
            c.inputStream.use { i -> while (true) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); check(out.size() <= max) { "trop gros" } } }
            return out.toByteArray()
        } finally { c.disconnect() }
    }
    private fun text(u: String) = String(get(u), Charsets.UTF_8)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Une seule tâche par sujet, au plus toutes les 30 minutes (2 après un échec). */
    private fun job(key: String, at: Long, force: Boolean, load: () -> (() -> Unit)?) {
        val now = System.currentTimeMillis()
        if (key in busy || !force && (now - at < FRESH || now - (tried[key] ?: 0) < RETRY) || !online(Halo.app)) return
        busy.add(key); tried[key] = now
        net.execute { val done = runCatching(load).getOrNull(); Halo.ui.post { busy.remove(key); done?.invoke(); if (done != null) Halo.changed() } }
    }

    private var restored = false; private var newsAt = 0L
    /** La langue a changé : les prochains articles viendront des sites de cette langue. */
    fun stale() { newsAt = 0; tried.remove("news") }

    private fun saved() = Prefs.layout?.let(LayoutCodec::decode)?.pages.orEmpty().flatten().mapNotNull { it.item as? WidgetItem }
    private fun lacks(z: Int) = if (z == NewsOpt.STARS) Prefs.stars.map(Feeds::name).let { s -> news.none { it.source in s } } else z > 0 && news.none { Feeds.zone(it.source) == z }

    /** Pour l'écran verrouillé et la veille : ceux de l'accueil sont chargés en même temps, une seule fois pour tous. */
    fun board() = refresh(saved().filter { it.type == WidgetType.NEWS } + WidgetItem("board", WidgetType.NEWS, NewsOpt.of(NewsOpt.STARS, 0)))

    /** Appelé quand l'accueil s'affiche : ne charge que ce que ses widgets montrent. */
    fun refresh(items: List<WidgetItem>, force: Boolean = false) {
        val live = items.filter(::online); if (live.isEmpty()) return
        if (!restored) { restored = true; restore(live, live + saved()); return }
        for (w in live) when (w.type) {
            WidgetType.NEWS -> job("news", if (lacks(NewsOpt.zone(w.opt))) 0 else newsAt, force) { val l = loadNews(live.filter { it.type == WidgetType.NEWS }.map { NewsOpt.zone(it.opt) }); if (l.isEmpty()) null else { save("news3", l.joinToString("\n") { n -> listOf(n.title, n.link, n.time, n.image, n.source, n.text).joinToString("\t") }); { news = l; newsAt = System.currentTimeMillis() } } }
            WidgetType.WEATHER, WidgetType.BIGDATE -> for (c in towns(w)) job("w" + c.name, weather[c.name]?.at ?: 0, force) { val raw = loadWeather(c); val v = parseWeather(raw, System.currentTimeMillis()); save("w" + c.name, raw); { weather[c.name] = v } }
            WidgetType.SPORT -> for ((id, _) in Leagues.many(w.opt)) job("s$id", sport[id]?.at ?: 0, force) { val raw = loadSport(id); val v = parseSport(raw, System.currentTimeMillis()); save("s$id", raw.toString()); { sport[id] = v } }
            else -> {}
        }
    }

    /** La grande date montre aussi le temps qu'il fait. */
    private fun sky(w: WidgetItem) = w.type == WidgetType.WEATHER || w.type == WidgetType.BIGDATE && (w.opt.toIntOrNull() ?: 0) == 0
    private fun online(w: WidgetItem) = w.type.online || sky(w)

    private fun towns(w: WidgetItem) = if (w.type == WidgetType.BIGDATE) listOf(Cities.local()) else cities(w.opt)
    /** Villes d'un widget météo : celles choisies, sinon la ville du téléphone. */
    fun cities(opt: String) = ClockOpt.decode(opt).cities.mapNotNull(Cities::of).take(4).ifEmpty { listOf(Cities.local()) }
    fun city(opt: String) = ClockOpt.decode(opt).cities.firstOrNull()?.let(Cities::of) ?: Cities.local()

    private fun save(k: String, s: String) { runCatching { file(k).writeText(s) } }

    /** Au démarrage : on montre tout de suite les dernières informations, puis on les rafraîchit. */
    private fun restore(live: List<WidgetItem>, all: List<WidgetItem>) = net.execute {
        fun <T> old(k: String, f: (String, Long) -> T): T? = runCatching { val x = file(k); if (x.exists()) f(x.readText(), x.lastModified()) else null }.getOrNull()
        val n = old("news3") { s, t -> s.lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 6 }?.let { News(it[0], it[1], it[2].toLong(), it[3], it[4], it[5]) } } to t }
        val w = all.filter(::sky).flatMap(::towns).distinct().mapNotNull { c -> old("w" + c.name, ::parseWeather)?.let { c.name to it } }
        val s = all.filter { it.type == WidgetType.SPORT }.flatMap { Leagues.many(it.opt) }.map { it.first }.distinct().mapNotNull { id -> old("s$id") { r, t -> parseSport(JSONObject(r), t) }?.let { id to it } }
        // Images de plus de dix jours : supprimées de ce cache, qui n'appartient qu'à Halo.
        runCatching { dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 10 * 86_400_000L }?.forEach { it.delete() } }
        Halo.ui.post { if (n != null) { news = n.first; newsAt = n.second }; weather.putAll(w); sport.putAll(s); Halo.changed(); refresh(live) }
    }

    // --- Actualité ---

    private fun loadNews(zones: List<Int>): List<News> {
        // Quatre sites à la fois : un site lent ne retient pas les autres.
        val crew = java.util.concurrent.Executors.newFixedThreadPool(4) { r -> Thread(r, "halo-news").apply { priority = Thread.MIN_PRIORITY } }; Prefs.addAbroad()
        val lead = Prefs.stars; val names = lead.map(Feeds::name).toSet()
        // Si seuls les médias mis en avant sont montrés, les autres sites ne sont pas interrogés.
        val hosts = ((if (zones.all { it == NewsOpt.STARS }) emptyList() else Prefs.newsSites.let { it + Feeds.missing(zones, it, Lang.english) }) + (if (NewsOpt.STARS in zones || Prefs.board) lead else emptyList())).distinct()
        val got = try { hosts.map { h -> h to crew.submit(java.util.concurrent.Callable { runCatching { site(h, h in lead) }.getOrDefault(emptyList()) }) }.associate { (h, f) -> h to f.get() } } finally { crew.shutdown() }
        val all = got.values.flatten()
        if (all.isNotEmpty()) silent = got.filterValues { it.isEmpty() }.keys
        return (1..3).flatMap { z -> val l = all.filter { Feeds.zone(it.source) == z }; Feeds.mix(l, System.currentTimeMillis(), 30 + Feeds.MANY * l.mapTo(HashSet()) { it.source }.count { it in names }, if (z == 1) Feeds.FEW else 8, names) }
    }

    /** WordPress donne la photo de chaque article ; les autres sites passent par leur flux RSS. */
    fun site(host: String, many: Boolean = false): List<News> {
        val name = Feeds.name(host); val max = if (many) Feeds.MANY else 12
        Feeds.site(host)?.feed?.takeIf { it.isNotEmpty() }?.let { return Feeds.rss(text(it), name, max) }
        if (host != "radiookapi.net" && host != "depeche.cd") runCatching {
            val a = org.json.JSONArray(text("https://$host/wp-json/wp/v2/posts?per_page=${if (many) Feeds.MANY else Feeds.FEW}&_embed=wp:featuredmedia&_fields=title,link,date_gmt,excerpt,_links.wp:featuredmedia,_embedded.wp:featuredmedia"))
            val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            val l = (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i); val m = o.optJSONObject("_embedded")?.optJSONArray("wp:featuredmedia")?.optJSONObject(0); val s = m?.optJSONObject("media_details")?.optJSONObject("sizes")
                val pic = listOf("medium_large", "large", "medium", "thumbnail").firstNotNullOfOrNull { s?.optJSONObject(it)?.optString("source_url")?.takeIf(String::isNotEmpty) } ?: m?.optString("source_url").orEmpty()
                val link = Feeds.https(o.optString("link")); val title = Feeds.plain(o.getJSONObject("title").getString("rendered"))
                if (link.isEmpty() || title.isEmpty()) null else News(title, link, f.parse(o.getString("date_gmt"))!!.time, Feeds.https(pic), name, Feeds.digest(o.optJSONObject("excerpt")?.optString("rendered").orEmpty()))
            }
            if (l.isNotEmpty()) return l
        }
        return Feeds.rss(text("https://$host/feed/"), name, max)
    }

    /** Essaie un site avant de l'ajouter. */
    fun test(host: String, done: (Boolean) -> Unit) = net.execute { val ok = runCatching { site(host).isNotEmpty() }.getOrDefault(false); Halo.ui.post { done(ok) } }

    // --- Météo et villes (Open-Meteo) ---

    private fun search(q: String, lang: String): List<City> {
        val a = JSONObject(text("https://geocoding-api.open-meteo.com/v1/search?name=${enc(q)}&count=20&language=$lang&format=json")).optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).map(a::getJSONObject).filter { it.optString("feature_code").startsWith("PPL") && it.has("timezone") }.map { City(it.getString("name"), it.getString("timezone"), it.getDouble("latitude"), it.getDouble("longitude"), it.optString("country")) }
    }

    /** Toutes les villes du monde ; la réponse arrive sur le thread principal. */
    fun cities(q: String, done: (List<City>) -> Unit) { if (online(Halo.app)) net.execute { val l = runCatching { search(q, Lang.code) }.getOrDefault(emptyList()); Halo.ui.post { done(l) } } }

    private fun loadWeather(c: City): String {
        val p = if (c.lat != 0.0 || c.lon != 0.0) c else search(c.name.substringBefore(" ("), "fr").let { l -> l.firstOrNull { it.zone == c.zone } ?: l.first() }
        return text("https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}&current=temperature_2m,apparent_temperature,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=5")
    }

    private fun parseWeather(s: String, at: Long): Weather {
        val o = JSONObject(s); val c = o.getJSONObject("current"); val d = o.getJSONObject("daily"); val t = d.getJSONArray("time")
        fun r(x: Double) = Math.round(x).toInt()
        return Weather(r(c.getDouble("temperature_2m")), r(c.getDouble("apparent_temperature")), c.getInt("weather_code"), c.getInt("is_day") == 1,
            (0 until t.length()).map { Day(t.getString(it), d.getJSONArray("weather_code").getInt(it), r(d.getJSONArray("temperature_2m_max").getDouble(it)), r(d.getJSONArray("temperature_2m_min").getDouble(it))) }, at)
    }

    // --- Sport (TheSportsDB) ---

    private fun loadSport(id: Int): JSONObject {
        val b = "https://www.thesportsdb.com/api/v1/json/123/"; val now = Calendar.getInstance()
        fun part(u: String) = runCatching { JSONObject(text(b + u)) }.getOrDefault(JSONObject())
        val o = JSONObject().put("next", part("eventsnextleague.php?id=$id")).put("last", part("eventspastleague.php?id=$id")).put("table", part("lookuptable.php?l=$id&s=" + if (id == 4429) "2026" else if (id == 4496) "2025" else Leagues.season(now[Calendar.YEAR], now[Calendar.MONTH] + 1)))
        check(listOf("next", "last").any { o.getJSONObject(it).optJSONArray("events") != null } || o.getJSONObject("table").optJSONArray("table") != null); return o
    }

    private fun parseSport(o: JSONObject, at: Long): Sport {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)
        fun match(k: String) = o.getJSONObject(k).optJSONArray("events")?.optJSONObject(0)?.let { e ->
            val a = e.str("intHomeScore"); val z = e.str("intAwayScore")
            Match(Team(e.str("strHomeTeam"), e.str("strHomeTeamBadge")), Team(e.str("strAwayTeam"), e.str("strAwayTeamBadge")), runCatching { f.parse(e.str("strTimestamp"))!!.time }.getOrDefault(0L), if (a.isEmpty() || z.isEmpty()) "" else "$a - $z")
        }
        val t = o.getJSONObject("table").optJSONArray("table")
        return Sport(match("next"), match("last"), (0 until (t?.length() ?: 0)).map(t!!::getJSONObject).map { Rank(it.optInt("intRank"), Team(it.str("strTeam"), it.str("strBadge").removeSuffix("/tiny")), it.optInt("intPlayed"), it.optInt("intGoalDifference"), it.optInt("intPoints")) }, at)
    }

    // --- Images ---

    /** Image réduite, ou null le temps de la charger ; [Halo.changed] suit. */
    fun image(url: String, size: Int): Bitmap? {
        if (url.isEmpty()) return null
        val k = "$url@$size"; pics[k]?.let { return it }
        val now = System.currentTimeMillis(); if (k in busy || now - (tried[k] ?: 0) < 10 * 60_000L && k !in kept) return null
        busy.add(k); tried[k] = now
        net.execute {
            val b = runCatching {
                val x = file(k); val bytes = if (x.exists()) x.readBytes() else get(if ("thesportsdb.com" in url) "$url/tiny" else url, 4_000_000)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                o.inSampleSize = (minOf(o.outWidth, o.outHeight) / size).coerceAtLeast(1).takeHighestOneBit(); o.inJustDecodeBounds = false
                if ("thesportsdb.com" !in url) o.inPreferredConfig = Bitmap.Config.RGB_565; val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)!!
                if (!x.exists()) x.outputStream().use { @Suppress("DEPRECATION") raw.compress(Bitmap.CompressFormat.WEBP, 88, it) }
                raw
            }.getOrNull()
            Halo.ui.post { busy.remove(k); if (b != null) { kept.add(k); pics.put(k, b); poke() } }
        }
        return null
    }

    /** Plusieurs images arrivent ensemble : un seul rafraîchissement. */
    private val kept = HashSet<String>()
    private val poke = Runnable { Halo.changed() }
    private fun poke() { Halo.ui.removeCallbacks(poke); Halo.ui.postDelayed(poke, 120) }
}
