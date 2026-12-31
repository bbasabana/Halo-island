package app.halo.core

/** Article d'un site d'actualité. */
data class News(val title: String, val link: String, val time: Long, val image: String, val source: String, val text: String = "")

/** Réglage du widget Actualité : « rubrique;style ». */
object NewsOpt {
    val STYLES get() = listOf(tr("Grande photo", "Big photo"), "Magazine", tr("Liste", "List"))
    /** 0 tout, 1 Congo, 2 Afrique, 3 monde, 4 les médias mis en avant. */
    const val STARS = 4
    fun zone(o: String) = o.substringBefore(';').toIntOrNull()?.takeIf { it in 0..STARS } ?: 0
    fun style(o: String) = (o.substringAfter(';', "0").toIntOrNull() ?: 0).coerceIn(0, 2)
    fun of(zone: Int, style: Int) = "$zone;$style"
}

/** Site suivi : [host] sert d'identifiant. [zone] : 1 Congo, 2 Afrique, 3 monde. [feed] : adresse du flux si elle est particulière. */
data class Site(val host: String, val name: String, val zone: Int = 1, val feed: String = "", val english: Boolean = false)

/** Lecture des flux, sans rien d'Android : tout se teste sur l'ordinateur. */
object Feeds {
    val sites = listOf(Site("infos27.cd", "Infos27"), Site("okapinews.net", "Okapi News"), Site("reveil-congo.net", "Réveil Congo"), Site("decrypt-eco.net", "DecryptEco"), Site("zoom-eco.net", "Zoom Eco"),
        Site("politico.cd", "Beto.cd"), Site("infos.cd", "Infos.cd"), Site("radiookapi.net", "Radio Okapi"), Site("lepoint.cd", "Lepoint.cd"), Site("congoprofond.net", "CongoProfond"),
        Site("scooprdc.net", "Scoop RDC"), Site("depeche.cd", "Dépêche.cd"), Site("linterview.cd", "L'Interview"), Site("footrdc.com", "Foot RDC"), Site("leopardsfoot.com", "Leopardsfoot"),
        Site("rfi.fr/afrique", "RFI Afrique", 2, "https://www.rfi.fr/fr/afrique/rss"), Site("bbc.com/afrique", "BBC Afrique", 2, "https://feeds.bbci.co.uk/afrique/rss.xml"), Site("fr.africanews.com", "Africanews", 2, "https://fr.africanews.com/feed/rss"),
        Site("france24.com/afrique", "France 24 Afrique", 2, "https://www.france24.com/fr/afrique/rss"), Site("jeuneafrique.com", "Jeune Afrique", 2, "https://www.jeuneafrique.com/feed/"), Site("lemonde.fr/afrique", "Le Monde Afrique", 2, "https://www.lemonde.fr/afrique/rss_full.xml"),
        Site("france24.com", "France 24", 3, "https://www.france24.com/fr/rss"), Site("rfi.fr/monde", "RFI Monde", 3, "https://www.rfi.fr/fr/monde/rss"), Site("news.un.org", "ONU Info", 3, "https://news.un.org/feed/subscribe/fr/news/all/rss.xml"),
        Site("lemonde.fr", "Le Monde", 3, "https://www.lemonde.fr/international/rss_full.xml"), Site("courrierinternational.com", "Courrier international", 3, "https://www.courrierinternational.com/feed/all/rss.xml"), Site("fr.euronews.com", "Euronews", 3, "https://fr.euronews.com/rss"),
        Site("bbc.com/africa", "BBC Africa", 2, "https://feeds.bbci.co.uk/news/world/africa/rss.xml", true), Site("rfi.fr/en/africa", "RFI Africa", 2, "https://www.rfi.fr/en/africa/rss", true), Site("africanews.com", "Africanews English", 2, "https://www.africanews.com/feed/rss", true), Site("france24.com/en/africa", "France 24 Africa", 2, "https://www.france24.com/en/africa/rss", true),
        Site("bbc.com/world", "BBC World", 3, "https://feeds.bbci.co.uk/news/world/rss.xml", true), Site("france24.com/en", "France 24 English", 3, "https://www.france24.com/en/rss", true), Site("news.un.org/en", "UN News", 3, "https://news.un.org/feed/subscribe/en/news/all/rss.xml", true), Site("aljazeera.com", "Al Jazeera", 3, "https://www.aljazeera.com/xml/rss/all.xml", true))
    val ZONES get() = listOf(tr("Tout", "All"), "Congo", tr("Afrique", "Africa"), tr("Monde", "World"), tr("Mes médias", "My outlets"))
    /** Sites suivis hors du Congo au départ. */
    val abroad = listOf("rfi.fr/afrique", "bbc.com/afrique", "fr.africanews.com", "france24.com", "rfi.fr/monde", "news.un.org")
    private val congo = sites.take(5).map { it.host }
    private val abroadEnglish = listOf("bbc.com/africa", "rfi.fr/en/africa", "africanews.com", "bbc.com/world", "france24.com/en", "news.un.org/en")
    /** Sites suivis tant que rien n'est choisi. En anglais, la presse congolaise (en français) n'est proposée d'office qu'aux deux Congo. */
    fun basic(english: Boolean, country: String) = if (!english) congo + abroad else (if (country == "CD" || country == "CG") congo else emptyList()) + abroadEnglish
    /** Médias mis en avant tant que rien n'est choisi : plus d'articles, et l'écran verrouillé « Actualité ». */
    fun stars(english: Boolean, country: String) = listOf(if (!english || country == "CD" || country == "CG") "decrypt-eco.net" else "bbc.com/africa")
    /** Nombre d'articles demandés à un site, selon qu'il est mis en avant ou non. */
    const val MANY = 30; const val FEW = 6
    /** Sites à ajouter quand un widget montre une rubrique dont aucun site n'est suivi. */
    fun missing(zones: List<Int>, followed: List<String>, english: Boolean) = zones.filter { it in 1..3 }.distinct().filter { z -> followed.none { (site(it)?.zone ?: 1) == z } }
        .flatMap { z -> if (z == 1) congo else (if (english) abroadEnglish else abroad).filter { site(it)?.zone == z } }

    fun site(host: String) = sites.firstOrNull { it.host == host }
    /** Rubrique d'un article ; un site ajouté à la main compte comme congolais. */
    fun zone(source: String) = sites.firstOrNull { it.name == source }?.zone ?: 1

    /** Articles d'une rubrique. Tout : un du Congo, un d'Afrique, un du Congo, un du monde, et ainsi de suite. */
    fun pick(all: List<News>, zone: Int, max: Int = 40, stars: Set<String> = emptySet()): List<News> {
        if (zone == NewsOpt.STARS) return all.filter { it.source in stars }.take(max)
        val (lead, rest) = all.filter { zone == 0 || zone(it.source) == zone }.partition { it.source in stars }
        if (zone in 1..3) return front(lead, rest).take(max)
        val q = (1..3).map { z -> ArrayDeque(rest.filter { zone(it.source) == z }) }; val out = ArrayList<News>()
        while (out.size < max && q.any { it.isNotEmpty() }) for (z in intArrayOf(0, 1, 0, 2)) q[z].removeFirstOrNull()?.let(out::add)
        return front(lead, out).take(max)
    }

    /** Un article sur deux vient des médias mis en avant, tant qu'il y en a. */
    private fun front(lead: List<News>, rest: List<News>) = (0 until maxOf(lead.size, rest.size)).flatMap { listOfNotNull(lead.getOrNull(it), rest.getOrNull(it)) }

    fun name(host: String) = sites.firstOrNull { it.host == host }?.name ?: host

    /** « https://www.site.cd/page » devient « site.cd », ou null si ce n'est pas une adresse. */
    fun host(typed: String): String? {
        val h = typed.trim().lowercase().substringAfter("://").removePrefix("www.").substringBefore('/').substringBefore('?').substringBefore('#')
        return h.takeIf { Regex("([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}").matches(it) }
    }

    private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val names = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "rsquo" to "’", "lsquo" to "‘", "laquo" to "«", "raquo" to "»", "ldquo" to "“", "rdquo" to "”", "hellip" to "…", "ndash" to "–", "mdash" to "—",
        "eacute" to "é", "egrave" to "è", "ecirc" to "ê", "agrave" to "à", "acirc" to "â", "ccedil" to "ç", "ocirc" to "ô", "icirc" to "î", "ucirc" to "û", "ugrave" to "ù", "euml" to "ë", "iuml" to "ï", "Eacute" to "É")
    private fun entities(s: String) = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        if (e[0] != '#') names[e] ?: m.value
        else (if (e[1] == 'x' || e[1] == 'X') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.takeIf { it in 32..0x10FFFF }?.let { String(Character.toChars(it)) } ?: ""
    }

    /** Titre lisible : ni balise, ni code HTML, ni espace en trop. */
    fun plain(s: String) = entities(entities(s.replace("<![CDATA[", "").replace("]]>", "")).replace(Regex("<[^>]{0,400}>"), " ")).replace(Regex("\\s+"), " ").trim()

    private fun tag(s: String, t: String) = Regex("<$t(?:\\s[^>]*)?>(.*?)</$t>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1).orEmpty()

    private fun date(s: String): Long = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ssXXX").firstNotNullOfOrNull { f -> runCatching { java.text.SimpleDateFormat(f, java.util.Locale.US).parse(s)!!.time }.getOrNull() } ?: 0L

    /** Flux RSS ; seuls les liens https sont gardés. */
    fun rss(xml: String, source: String, max: Int = 12): List<News> = xml.split("<item").drop(1).take(max).mapNotNull { raw ->
        val item = raw.substringBefore("</item>"); val link = https(plain(tag(item, "link"))); val title = plain(tag(item, "title"))
        val pic = Regex("<(?:media:content|media:thumbnail|enclosure)[^>]+url=\"([^\"]+)\"").find(item)?.groupValues?.get(1)
            ?: Regex("<img[^>]+src=\"([^\"]+)\"").find(entities(item))?.groupValues?.get(1)
        if (title.isEmpty() || link.isEmpty()) null else News(title, link, date(plain(tag(item, "pubDate"))), bigger(https(entities(pic.orEmpty()))), source, digest(tag(item, "description").ifBlank { tag(item, "content:encoded") }))
    }

    /** Même photo dans une taille adaptée au téléphone : assez nette, sans gaspiller la connexion. */
    private fun bigger(u: String) = u.replace("/w:1024/", "/w:640/").replace("/ace/ws/240/", "/ace/ws/624/")

    /** Résumé donné par le site, jamais l'article entier : la suite se lit chez lui. */
    fun digest(raw: String, max: Int = 700): String {
        val s = plain(raw).replace(Regex("\\s*(L['’]article .{0,300}est apparu en premier sur|The post .{0,300}appeared first on|Lire la suite|Continue reading).*$"), "").replace(Regex("\\s*(\\[(…|\\.\\.\\.)]|\\.\\.\\.|…)$"), "…")
        return if (s.length <= max) s else s.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':', '.') + "…"
    }

    fun https(u: String) = u.trim().let { if (it.startsWith("http://")) "https://" + it.drop(7) else it }.takeIf { it.startsWith("https://") && ' ' !in it }.orEmpty()

    /** Les plus récents d'abord, sans doublon et sans qu'un seul site prenne toute la place. */
    fun mix(all: List<News>, now: Long, max: Int = 12, perSite: Int = 3, stars: Set<String> = emptySet()): List<News> {
        val count = HashMap<String, Int>()
        return all.filter { it.time in now - 12 * 86_400_000L..now + 3_600_000L }.sortedByDescending { it.time }.distinctBy { it.title.lowercase() }
            .filter { n -> count.merge(n.source, 1, Int::plus)!! <= if (n.source in stars) MANY else perSite }.take(max)
    }

    fun age(time: Long, now: Long): String { val m = ((now - time) / 60_000).coerceAtLeast(0); return when { m < 2 -> tr("à l'instant", "just now"); m < 60 -> tr("il y a $m min", "$m min ago"); m < 1440 -> tr("il y a ${m / 60} h", "${m / 60} h ago"); m < 2880 -> tr("hier", "yesterday"); else -> tr("il y a ${m / 1440} j", "${m / 1440} d ago") } }
}

/** Temps qu'il fait. [code] suit la norme météo mondiale (WMO). */
data class Day(val date: String, val code: Int, val max: Int, val min: Int)
data class Weather(val temp: Int, val feels: Int, val code: Int, val day: Boolean, val days: List<Day>, val at: Long) {
    companion object {
        /** 0 clair, 1 nuages et soleil, 2 couvert, 3 brume, 4 pluie, 5 neige, 6 orage. */
        fun sky(code: Int) = when (code) { 0, 1 -> 0; 2 -> 1; 3 -> 2; 45, 48 -> 3; in 51..67, in 80..82 -> 4; in 71..77, 85, 86 -> 5; in 95..99 -> 6; else -> 1 }
        fun text(code: Int) = when (sky(code)) { 0 -> tr("Ciel clair", "Clear sky"); 1 -> tr("Quelques nuages", "Partly cloudy"); 2 -> tr("Couvert", "Overcast"); 3 -> tr("Brume", "Fog"); 4 -> if (code in 51..57) tr("Bruine", "Drizzle") else tr("Pluie", "Rain"); 5 -> tr("Neige", "Snow"); else -> tr("Orage", "Thunderstorm") }
    }
}

data class Team(val name: String, val badge: String)
data class Match(val home: Team, val away: Team, val time: Long, val score: String)
data class Rank(val pos: Int, val team: Team, val played: Int, val diff: Int, val points: Int)
data class Sport(val next: Match?, val last: Match?, val table: List<Rank>, val at: Long)

object Leagues {
    /** Identifiants TheSportsDB. */
    val all get() = listOf(4328 to "Premier League", 4334 to "Ligue 1", 4335 to "Liga", 4332 to "Serie A", 4331 to "Bundesliga", 4480 to tr("Ligue des champions", "Champions League"), 4720 to tr("Ligue des champions CAF", "CAF Champions League"), 4429 to tr("Coupe du monde", "World Cup"),
        4496 to tr("Coupe d'Afrique des nations", "Africa Cup of Nations"), 4481 to tr("Ligue Europa", "Europa League"), 4344 to "Liga Portugal", 4338 to tr("Pro League belge", "Belgian Pro League"), 4337 to "Eredivisie", 4668 to "Saudi Pro League")
    const val MAX = 4
    /** Championnats suivis par un widget : « 0,2,5 ». Toujours au moins un. */
    fun picks(opt: String) = opt.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf(all.indices::contains) }.distinct().take(MAX).ifEmpty { listOf(0) }
    fun many(opt: String) = picks(opt).map { all[it] }
    fun of(opt: String) = many(opt).first()
    /** Saison européenne : elle change en juillet. */
    fun season(year: Int, month: Int) = if (month >= 7) "$year-${year + 1}" else "${year - 1}-$year"
}
