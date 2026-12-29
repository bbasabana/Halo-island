package app.halo.core

/** Article d'un site d'actualité. */
data class News(val title: String, val link: String, val time: Long, val image: String, val source: String, val text: String = "")

/** Réglage du widget Actualité : « rubrique;style ». */
object NewsOpt {
    val STYLES = listOf("Grande photo", "Magazine", "Liste")
    fun zone(o: String) = (o.substringBefore(';').toIntOrNull() ?: 0).coerceIn(0, 3)
    fun style(o: String) = (o.substringAfter(';', "0").toIntOrNull() ?: 0).coerceIn(0, 2)
    fun of(zone: Int, style: Int) = "$zone;$style"
}

/** Site suivi : [host] sert d'identifiant. [zone] : 1 Congo, 2 Afrique, 3 monde. [feed] : adresse du flux si elle est particulière. */
data class Site(val host: String, val name: String, val zone: Int = 1, val feed: String = "")

/** Lecture des flux, sans rien d'Android : tout se teste sur l'ordinateur. */
object Feeds {
    val sites = listOf(Site("infos27.cd", "Infos27"), Site("okapinews.net", "Okapi News"), Site("reveil-congo.net", "Réveil Congo"), Site("decrypt-eco.net", "DecryptEco"), Site("zoom-eco.net", "Zoom Eco"),
        Site("politico.cd", "Beto.cd"), Site("infos.cd", "Infos.cd"), Site("radiookapi.net", "Radio Okapi"), Site("lepoint.cd", "Lepoint.cd"), Site("congoprofond.net", "CongoProfond"),
        Site("scooprdc.net", "Scoop RDC"), Site("depeche.cd", "Dépêche.cd"), Site("linterview.cd", "L'Interview"), Site("footrdc.com", "Foot RDC"), Site("leopardsfoot.com", "Leopardsfoot"),
        Site("rfi.fr/afrique", "RFI Afrique", 2, "https://www.rfi.fr/fr/afrique/rss"), Site("bbc.com/afrique", "BBC Afrique", 2, "https://feeds.bbci.co.uk/afrique/rss.xml"), Site("fr.africanews.com", "Africanews", 2, "https://fr.africanews.com/feed/rss"),
        Site("france24.com/afrique", "France 24 Afrique", 2, "https://www.france24.com/fr/afrique/rss"), Site("jeuneafrique.com", "Jeune Afrique", 2, "https://www.jeuneafrique.com/feed/"), Site("lemonde.fr/afrique", "Le Monde Afrique", 2, "https://www.lemonde.fr/afrique/rss_full.xml"),
        Site("france24.com", "France 24", 3, "https://www.france24.com/fr/rss"), Site("rfi.fr/monde", "RFI Monde", 3, "https://www.rfi.fr/fr/monde/rss"), Site("news.un.org", "ONU Info", 3, "https://news.un.org/feed/subscribe/fr/news/all/rss.xml"),
        Site("lemonde.fr", "Le Monde", 3, "https://www.lemonde.fr/international/rss_full.xml"), Site("courrierinternational.com", "Courrier international", 3, "https://www.courrierinternational.com/feed/all/rss.xml"), Site("fr.euronews.com", "Euronews", 3, "https://fr.euronews.com/rss"))
    val ZONES = listOf("Tout", "Congo", "Afrique", "Monde")
    /** Sites suivis hors du Congo au départ. */
    val abroad = listOf("rfi.fr/afrique", "bbc.com/afrique", "fr.africanews.com", "france24.com", "rfi.fr/monde", "news.un.org")
    val basic = sites.take(5).map { it.host } + abroad

    fun site(host: String) = sites.firstOrNull { it.host == host }
    /** Rubrique d'un article ; un site ajouté à la main compte comme congolais. */
    fun zone(source: String) = sites.firstOrNull { it.name == source }?.zone ?: 1

    /** Articles d'une rubrique. Tout : un du Congo, un d'Afrique, un du Congo, un du monde, et ainsi de suite. */
    fun pick(all: List<News>, zone: Int, max: Int = 24): List<News> {
        if (zone in 1..3) return all.filter { zone(it.source) == zone }.take(max)
        val q = (1..3).map { z -> ArrayDeque(all.filter { zone(it.source) == z }) }; val out = ArrayList<News>()
        while (out.size < max && q.any { it.isNotEmpty() }) for (z in intArrayOf(0, 1, 0, 2)) q[z].removeFirstOrNull()?.let(out::add)
        return out.take(max)
    }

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
    fun rss(xml: String, source: String): List<News> = xml.split("<item").drop(1).take(12).mapNotNull { raw ->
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
    fun mix(all: List<News>, now: Long, max: Int = 12, perSite: Int = 3): List<News> {
        val count = HashMap<String, Int>()
        return all.filter { it.time in now - 12 * 86_400_000L..now + 3_600_000L }.sortedByDescending { it.time }.distinctBy { it.title.lowercase() }
            .filter { n -> count.merge(n.source, 1, Int::plus)!! <= perSite }.take(max)
    }

    fun age(time: Long, now: Long): String { val m = ((now - time) / 60_000).coerceAtLeast(0); return when { m < 2 -> "à l'instant"; m < 60 -> "il y a $m min"; m < 1440 -> "il y a ${m / 60} h"; m < 2880 -> "hier"; else -> "il y a ${m / 1440} j" } }
}

/** Temps qu'il fait. [code] suit la norme météo mondiale (WMO). */
data class Day(val date: String, val code: Int, val max: Int, val min: Int)
data class Weather(val temp: Int, val feels: Int, val code: Int, val day: Boolean, val days: List<Day>, val at: Long) {
    companion object {
        /** 0 clair, 1 nuages et soleil, 2 couvert, 3 brume, 4 pluie, 5 neige, 6 orage. */
        fun sky(code: Int) = when (code) { 0, 1 -> 0; 2 -> 1; 3 -> 2; 45, 48 -> 3; in 51..67, in 80..82 -> 4; in 71..77, 85, 86 -> 5; in 95..99 -> 6; else -> 1 }
        fun text(code: Int) = when (sky(code)) { 0 -> "Ciel clair"; 1 -> "Quelques nuages"; 2 -> "Couvert"; 3 -> "Brume"; 4 -> if (code in 51..57) "Bruine" else "Pluie"; 5 -> "Neige"; else -> "Orage" }
    }
}

data class Team(val name: String, val badge: String)
data class Match(val home: Team, val away: Team, val time: Long, val score: String)
data class Rank(val pos: Int, val team: Team, val played: Int, val diff: Int, val points: Int)
data class Sport(val next: Match?, val last: Match?, val table: List<Rank>, val at: Long)

object Leagues {
    /** Identifiants TheSportsDB. */
    val all = listOf(4328 to "Premier League", 4334 to "Ligue 1", 4335 to "Liga", 4332 to "Serie A", 4331 to "Bundesliga", 4480 to "Ligue des champions", 4720 to "Ligue des champions CAF", 4429 to "Coupe du monde",
        4496 to "Coupe d'Afrique des nations", 4481 to "Ligue Europa", 4344 to "Liga Portugal", 4338 to "Pro League belge", 4337 to "Eredivisie", 4668 to "Saudi Pro League")
    const val MAX = 4
    /** Championnats suivis par un widget : « 0,2,5 ». Toujours au moins un. */
    fun picks(opt: String) = opt.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf(all.indices::contains) }.distinct().take(MAX).ifEmpty { listOf(0) }
    fun many(opt: String) = picks(opt).map { all[it] }
    fun of(opt: String) = many(opt).first()
    /** Saison européenne : elle change en juillet. */
    fun season(year: Int, month: Int) = if (month >= 7) "$year-${year + 1}" else "${year - 1}-$year"
}
