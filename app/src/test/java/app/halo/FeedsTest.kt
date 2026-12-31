package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class FeedsTest {
    private val now = 1_798_560_000_000L
    private val xml = """<rss><channel><title>Site</title>
        <item><title><![CDATA[Kinshasa : l&#8217;eau revient &amp; la lumière]]></title><link>https://site.cd/a</link><pubDate>Tue, 29 Dec 2026 14:22:47 +0000</pubDate><description><![CDATA[<p><img src="https://site.cd/a.jpg?x=1&#038;y=2"></p>]]></description></item>
        <item><title>Goma</title><link>http://site.cd/b</link><pubDate>Tue, 29 Dec 2026 16:00:00 +0100</pubDate></item>
        <item><title>Piège</title><link>javascript:alert(1)</link></item></channel></rss>"""

    @Test fun rssIsReadCleanlyAndOnlyKeepsHttps() {
        val l = Feeds.rss(xml, "Site"); assertEquals(2, l.size)
        assertEquals("Kinshasa : l’eau revient & la lumière", l[0].title); assertEquals("https://site.cd/a.jpg?x=1&y=2", l[0].image)
        assertEquals("https://site.cd/b", l[1].link); assertEquals("", l[1].image); assertTrue(l[1].time > l[0].time)
    }

    @Test fun brokenPagesGiveNothing() { for (s in listOf("", "<!DOCTYPE html><title>Bot Verification</title>", "<item", "<rss><item></item></rss>")) assertTrue(Feeds.rss(s, "x").isEmpty()) }

    @Test fun mixIsRecentAndFair() {
        val l = (0 until 9).map { News("A$it", "https://a/$it", now - it * 60_000L, "", "A") } + News("B", "https://b", now - 3_600_000L, "", "B") + News("Vieux", "https://c", now - 40 * 86_400_000L, "", "C") + News("a0", "https://d", now - 5000, "", "D")
        val m = Feeds.mix(l, now); assertEquals(listOf("A0", "A1", "A2", "B"), m.map { it.title })
    }

    @Test fun sectionsAreMixedOrChosen() {
        fun n(t: String, s: String) = News(t, "https://x/$t", now, "", s)
        val all = listOf(n("c1", "Infos27"), n("c2", "monsite.cd"), n("c3", "Okapi News"), n("a1", "RFI Afrique"), n("a2", "BBC Afrique"), n("m1", "France 24"))
        assertEquals(listOf("c1", "a1", "c2", "m1", "c3", "a2"), Feeds.pick(all, 0).map { it.title }); assertEquals(listOf("a1", "a2"), Feeds.pick(all, 2).map { it.title }); assertEquals(listOf("c1", "c2", "c3"), Feeds.pick(all, 1).map { it.title })
        assertTrue(Feeds.pick(emptyList(), 0).isEmpty()); assertEquals(Feeds.sites.size, Feeds.sites.map { it.host }.toSet().size); assertEquals(Feeds.sites.size, Feeds.sites.map { it.name }.toSet().size)
        assertTrue(Feeds.sites.all { ',' !in it.host && (it.feed.isEmpty() || it.feed.startsWith("https://")) }); for (en in listOf(false, true)) for (land in listOf("CD", "NG")) assertTrue(Feeds.basic(en, land).all { Feeds.site(it) != null })
        val ja = Feeds.rss("<item><title>\n<![CDATA[Titre]]></title><link><![CDATA[https://a.com/1]]></link><pubDate>\n<![CDATA[2026-12-29T18:06:47+00:00]]></pubDate></item>", "Jeune Afrique").single(); assertEquals(1798567607000L, ja.time)
    }

    @Test fun featuredOutletsTakeHalfTheRoom() {
        fun n(t: String, s: String) = News(t, "https://x/$t", now, "", s)
        val star = Feeds.name(Feeds.stars(false, "FR").single()); assertEquals("DecryptEco", star); assertEquals(listOf("decrypt-eco.net"), Feeds.stars(true, "CD")); assertTrue(Feeds.site(Feeds.stars(true, "NG").single())!!.english)
        val all = (1..3).map { n("i$it", "Infos27") } + (1..5).map { n("d$it", star) } + n("m1", "France 24")
        assertEquals(listOf("d1", "i1", "d2", "i2", "d3", "i3", "d4", "d5"), Feeds.pick(all, 1, stars = setOf(star)).map { it.title })
        assertEquals((1..5).map { "d$it" }, Feeds.pick(all, NewsOpt.STARS, stars = setOf(star)).map { it.title }); assertEquals(listOf("d1", "i1", "d2", "i2", "d3", "m1", "d4", "i3", "d5"), Feeds.pick(all, 0, stars = setOf(star)).map { it.title })
        assertTrue(Feeds.pick(all, NewsOpt.STARS).isEmpty()); assertEquals(NewsOpt.STARS, NewsOpt.zone(NewsOpt.of(NewsOpt.STARS, 1))); assertEquals(NewsOpt.STARS + 1, Feeds.ZONES.size)
    }

    @Test fun featuredOutletsKeepTheirArticles() {
        val l = (0 until 40).flatMap { i -> listOf("A", "B").map { s -> News("$s$i", "https://$s/$i", now - i * 60_000L, "", s) } }
        val m = Feeds.mix(l, now, 60, 6, setOf("A")); assertEquals(Feeds.MANY, m.count { it.source == "A" }); assertEquals(6, m.count { it.source == "B" })
        assertEquals(30, Feeds.rss((0 until 50).joinToString("") { "<item><title>T$it</title><link>https://a.com/$it</link></item>" }, "A", Feeds.MANY).size)
    }

    @Test fun hostsAreCheckedBeforeUse() {
        assertEquals("infos27.cd", Feeds.host(" https://www.Infos27.cd/politique?x=1 ")); assertEquals("reveil-congo.net", Feeds.host("reveil-congo.net"))
        for (s in listOf("", "bonjour", "a b.cd", "site,autre.cd", "localhost", "-x.cd")) assertNull(s, Feeds.host(s))
    }

    @Test fun agesSkiesAndSeasonsAreRight() {
        assertEquals(listOf("à l'instant", "il y a 5 min", "il y a 3 h", "hier", "il y a 4 j"), listOf(0L, 5L, 180L, 1500L, 5800L).map { Feeds.age(now - it * 60_000, now) })
        assertEquals(listOf(0, 1, 2, 3, 4, 4, 5, 6), listOf(0, 2, 3, 45, 53, 81, 73, 95).map(Weather::sky))
        assertEquals("2026-2027", Leagues.season(2026, 12)); assertEquals("2026-2027", Leagues.season(2027, 2)); assertEquals("Premier League", Leagues.of("99").second)
    }

    @Test fun worldCitiesAreKeptWithTheirPosition() {
        val m = Cities.remember(City("Mbandaka", "Africa/Kinshasa", 0.04, 18.26, "RDC")); assertEquals(m, Cities.of("Mbandaka"))
        val p = Cities.remember(City("Paris", "America/Chicago", 33.6, -95.5, "États-Unis")); assertEquals("Paris (États-Unis)", p.name); assertEquals("Europe/Paris", Cities.of("Paris")!!.zone)
        val s = Cities.export(); Cities.restore("abîmé\n$s"); assertEquals(18.26, Cities.of("Mbandaka")!!.lon, 0.001)
    }

    @Test fun newLayoutsHoldTheirWidgets() {
        val apps = (0 until 30).map { AppEntry("a$it", "p$it", "App $it", Category.entries[it % 13]) }
        val info = Organizer().organize(Template.INFO, apps, listOf("a0")); val types = info.pages.flatten().mapNotNull { (it.item as? WidgetItem)?.type }
        assertTrue(WidgetType.NEWS in types && WidgetType.SPORT in types); assertEquals(4 to 1, info.pages[1].first { (it.item as? WidgetItem)?.type == WidgetType.WEATHER }.let { it.w to it.h })
        assertEquals(6, Organizer().organize(Template.GLASS, apps, emptyList()).pages[0].count { it.item is WidgetItem })
    }

    @Test fun articlesCarryACleanExcerpt() {
        val l = Feeds.rss("<item><title>T</title><link>https://a.com/1</link><description>&lt;p&gt;Un résumé&amp;nbsp;court. [&amp;hellip;]&lt;/p&gt;</description></item><item><title>U</title><link>https://a.com/2</link><description></description></item>", "S")
        assertEquals(2, l.size); assertTrue(l[0].text, l[0].text.startsWith("Un résumé") && l[0].text.endsWith("…") && '<' !in l[0].text && '[' !in l[0].text); assertEquals("", l[1].text)
        assertEquals("Début du texte", Feeds.digest("<p>Début du texte</p><p>L’article Titre est apparu en premier sur Site.</p>"))
        val long = Feeds.digest("mot ".repeat(600)); assertTrue(long.length <= 701 && long.endsWith("mot…"))
    }

    @Test fun oldNewsWidgetsKeepTheirZone() {
        assertEquals(2 to 0, NewsOpt.zone("2") to NewsOpt.style("2")); assertEquals(3 to 1, NewsOpt.zone("3;1") to NewsOpt.style("3;1"))
        for (o in listOf("", "x", ";", "9;9", "-1;-1")) { assertEquals(o, 0, NewsOpt.zone(o)); assertTrue(o, NewsOpt.style(o) in 0..2) }
        assertEquals("1;2", NewsOpt.of(1, 2))
    }

    @Test fun sportFollowsSeveralLeagues() {
        assertEquals(listOf(0), Leagues.picks("")); assertEquals(listOf(3), Leagues.picks("3")); assertEquals(listOf(1, 6), Leagues.picks("1, 6,1,99,x"))
        assertEquals(Leagues.MAX, Leagues.picks("0,1,2,3,4,5,6").size); assertEquals(Leagues.all.size, Leagues.all.map { it.first }.toSet().size)
    }
}
