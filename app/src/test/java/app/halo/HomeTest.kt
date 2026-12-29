package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class HomeTest {
    private val apps = Category.entries.flatMap { c -> (1..7).map { AppEntry("p.${c.name}$it/Main", "p.${c.name}$it", "$c $it", c) } } +
        listOf("com.whatsapp", "com.sec.android.app.camera", "com.dialer", "com.sms", "com.android.chrome").map { AppEntry("$it/M", it, it, Categorizer.of(it)) }
    private val dock = listOf("com.dialer/M", "com.sms/M", "com.android.chrome/M", "com.sec.android.app.camera/M")

    private fun valid(l: HomeLayout) {
        l.pages.forEach { p ->
            p.forEach { a ->
                assertTrue(a.col >= 0 && a.row >= 0 && a.col + a.w <= l.cols && a.row + a.h <= l.rows)
                p.filter { it !== a }.forEach { assertFalse("$a / $it", it.overlaps(a.col, a.row, a.w, a.h)) }
            }
        }
        val keys = l.dock + l.pages.flatten().flatMap { when (val i = it.item) { is AppItem -> listOf(i.key); is FolderItem -> i.apps; else -> emptyList() } }
        assertEquals("aucun doublon", keys.size, keys.toSet().size)
        val ids = l.pages.flatten().map { it.item.id }; assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun `chaque modele donne un ecran valide, quelle que soit la grille`() {
        for (t in Template.entries) for ((c, r) in listOf(4 to 5, 4 to 6, 5 to 7)) for (n in listOf(0, 1, 9, apps.size)) {
            val l = Organizer(c, r).organize(t, apps.takeLast(n), dock); valid(l)
            assertTrue(l.dock.size <= 5)
        }
    }

    @Test fun `aucune app perdue hors Focus`() {
        for (t in Template.entries - Template.FOCUS) assertEquals(t.name, apps.map { it.key }.toSet(), Organizer().organize(t, apps, dock).allKeys())
    }

    @Test fun `sauvegarde aller-retour`() {
        for (t in Template.entries) { val l = Organizer().organize(t, apps, dock); assertEquals(l, LayoutCodec.decode(LayoutCodec.encode(l))) }
    }

    @Test fun `sauvegarde abimee toleree`() {
        val s = LayoutCodec.encode(Organizer().organize(Template.CLASSIC, apps, dock))
        assertNull(LayoutCodec.decode("")); assertNull(LayoutCodec.decode("n'importe|quoi\nA|1"))
        for (cut in s.indices step 37) LayoutCodec.decode(s.take(cut))?.let(::valid)
        valid(LayoutCodec.decode(s + "A|0|0|1|1|dup/Main\nZ|?\nA|99|0|1|1|x")!!)
    }

    @Test fun `glisser une app sur une autre cree un dossier`() {
        val l = HomeLayout(4, 6, listOf(listOf(Placed(AppItem("a"), 0, 0), Placed(AppItem("b"), 1, 0))), listOf("d"))
        val f = LayoutEditor.drop(l, AppItem("a"), 1, 1, 0, 1, 0).also(::valid).pages[0].single()
        assertEquals(listOf("b", "a"), (f.item as FolderItem).apps)
        val out = LayoutEditor.removeFromFolder(LayoutEditor.drop(l, AppItem("a"), 1, 1, 0, 1, 0), f.item.id, "a")
        assertEquals(AppItem("b"), out.pages[0].single().item)
        assertEquals(AppItem("d"), LayoutEditor.drop(l, AppItem("d"), 1, 1, 0, 3, 3).pages[0].last().item)
    }

    @Test fun `mille deplacements au hasard ne cassent rien`() {
        val rnd = java.util.Random(7); var l = Organizer().organize(Template.ULTRA, apps, dock)
        repeat(1000) {
            val all = l.pages.flatten()
            l = when (rnd.nextInt(6)) {
                0 -> l.dock.randomOrNull()?.let { k -> LayoutEditor.drop(l, AppItem(k), 1, 1, rnd.nextInt(l.pages.size + 1), rnd.nextInt(4), rnd.nextInt(6)) } ?: l
                1 -> (all.map { it.item }.filterIsInstance<AppItem>().randomOrNull())?.let { LayoutEditor.toDock(l, it.key, rnd.nextInt(5)) } ?: l
                else -> all[rnd.nextInt(all.size)].let { LayoutEditor.drop(l, it.item, it.w, it.h, rnd.nextInt(l.pages.size + 1), rnd.nextInt(6) - 1, rnd.nextInt(8) - 1) }
            }
            valid(l)
            assertEquals(apps.map { it.key }.toSet(), l.allKeys())
        }
    }

    @Test fun `dock limite et app desinstallee retiree`() {
        var l = HomeLayout(4, 6, listOf((0..3).map { Placed(AppItem("a$it"), it, 0) }), listOf("1", "2", "3", "4"))
        l = LayoutEditor.toDock(l, "a0", 0); assertEquals(5, l.dock.size)
        assertSame(l, LayoutEditor.toDock(l, "a1", 0))
        assertFalse("a2" in LayoutEditor.prune(l, l.allKeys() - "a2").allKeys())
    }

    @Test fun categories() {
        assertEquals(Category.COMMUNICATION, Categorizer.of("com.whatsapp")); assertEquals(Category.GAMES, Categorizer.of("com.foo", 0))
        assertEquals(Category.MUSIC, Categorizer.of("com.spotify.music")); assertEquals(Category.OTHER, Categorizer.of("com.inconnu"))
        assertEquals("TikTok s'appelle « musically »", Category.SOCIAL, Categorizer.of("com.zhiliaoapp.musically"))
    }
}

class PersonalTest {
    private val base = HomeLayout(4, 6, listOf(listOf(Placed(WidgetItem("w", WidgetType.CLOCK, "2;Paris"), 0, 0, 2, 2), Placed(AppItem("a"), 2, 0), Placed(AppItem("b"), 0, 2), Placed(HostedItem(7), 0, 3, 4, 2))), listOf("d"))
    private fun noOverlap(l: HomeLayout) = l.pages.forEach { p -> p.forEach { a -> assertTrue(a.col + a.w <= l.cols && a.row + a.h <= l.rows); assertEquals(1, p.count { it.overlaps(a.col, a.row, a.w, a.h) }) } }

    @Test fun `le reglage d un widget est garde, les anciennes sauvegardes aussi`() {
        assertEquals(base, LayoutCodec.decode(LayoutCodec.encode(base)))
        val old = LayoutCodec.decode("L|4|6\nP\nW|0|0|2|2|w1|CLOCK\n")!!
        assertEquals(WidgetItem("w1", WidgetType.CLOCK), old.pages[0][0].item)
    }

    @Test fun `redimensionner ne perd rien et ne superpose rien`() {
        for (w in 1..6) for (h in 1..8) for (id in listOf("w", "h7")) {
            val l = LayoutEditor.resize(base, id, w, h); noOverlap(l)
            assertEquals(4, l.pages.flatten().size)
        }
        assertSame(base, LayoutEditor.resize(base, "absent", 2, 2))
    }

    @Test fun `un widget pose sur un autre cree sa place`() {
        val a = WidgetItem("a", WidgetType.CLOCK); val b = WidgetItem("b", WidgetType.CALENDAR)
        val apps = (0 until 16).map { Placed(AppItem("p$it"), it % 4, 2 + it / 4) }
        val full = HomeLayout(4, 6, listOf(listOf(Placed(a, 0, 0, 2, 2), Placed(b, 2, 0, 2, 2)) + apps), emptyList())
        // Page pleine : les deux widgets s'échangent, les apps ne bougent pas.
        val swap = LayoutEditor.drop(full, a, 2, 2, 0, 2, 0); noOverlap(swap)
        assertEquals(2 to 0, swap.find("a")!!.second.let { it.col to it.row }); assertEquals(0 to 0, swap.find("b")!!.second.let { it.col to it.row }); assertEquals(apps.toSet(), swap.pages[0].filter { it.item is AppItem }.toSet())
        // Au milieu des apps : elles remontent à la place libérée.
        val down = LayoutEditor.drop(full, a, 2, 2, 0, 1, 3); noOverlap(down); assertEquals(1, down.pages.size); assertEquals(1 to 3, down.find("a")!!.second.let { it.col to it.row })
        // Un widget venu d'ailleurs pousse ce qui ne tient plus sur la page suivante.
        val more = LayoutEditor.drop(full, WidgetItem("c", WidgetType.NEWS), 4, 3, 0, 0, 0); noOverlap(more); assertEquals(19, more.pages.flatten().size); assertEquals(0, more.find("c")!!.first)
    }

    @Test fun `le widget va toujours ou on le pose et rien ne se perd`() {
        val rnd = java.util.Random(3); val apps = (0 until 40).map { AppEntry("a$it", "p$it", "App $it", Category.entries[it % 13]) }
        for (t in listOf(Template.GLASS, Template.MINI, Template.INFO)) {
            var l = Organizer(4, 6).organize(t, apps, emptyList()); val n = l.pages.flatten().size
            repeat(400) {
                val p = l.pages.flatten().filter { it.item !is AppItem }.let { it[rnd.nextInt(it.size)] }; val pg = rnd.nextInt(l.pages.size); val c = rnd.nextInt(5 - p.w); val r = rnd.nextInt(7 - p.h)
                val moved = LayoutEditor.move(l, p.item, p.w, p.h, pg, c, r); assertEquals(pg to p.copy(col = c, row = r), moved.find(p.item.id))
                l = LayoutEditor.drop(l, p.item, p.w, p.h, pg, c, r); noOverlap(l); assertEquals(n, l.pages.flatten().size)
            }
        }
    }

    @Test fun `villes et decalages`() {
        assertEquals("Kinshasa", Cities.search("kin").first().name); assertEquals("Montréal", Cities.search("montreal").first().name)
        assertTrue(Cities.search("Reykjavik").isNotEmpty())
        val here = java.util.TimeZone.getTimeZone("Africa/Kinshasa"); val t = 1_798_500_000_000L // hiver 2026
        assertEquals("Même heure", Cities.gap("Europe/Paris", t, here)); assertEquals("-6 h", Cities.gap("America/New_York", t, here)); assertEquals("+4 h 30", Cities.gap("Asia/Kolkata", t, here))
        // Un fuseau mal écrit afficherait l'heure de Londres sans prévenir.
        val ids = java.util.TimeZone.getAvailableIDs().toSet(); Cities.search("").forEach { assertTrue(it.zone, it.zone in ids) }
    }

    @Test fun `reglage d horloge`() {
        val o = ClockOpt(3, listOf("São Paulo", "New York")); assertEquals(o, ClockOpt.decode(o.encode())); assertEquals(ClockOpt(), ClockOpt.decode("")); assertEquals(0, ClockOpt.decode("x;").style)
    }

    @Test fun `non lues, une icone par app, la plus recente d abord`() {
        val l = listOf(Mark("1", "whatsapp", 10, true), Mark("2", "gmail", 20, true), Mark("3", "whatsapp", 30, true), Mark("4", "meteo", 40, false))
        assertEquals(listOf("3", "2", "1"), l.unread(0).map { it.key }); assertEquals(listOf("whatsapp", "gmail"), l.unread(0).perApp(3).map { it.pkg })
        assertEquals(listOf("3"), l.unread(20).map { it.key })
    }

    @Test fun twoCitiesStayDifferentAndKeepTheirPlace() {
        val d = Cities.duo(emptyList()); assertEquals(2, d.map { it.name }.toSet().size)
        assertEquals(listOf("Kinshasa", "Tokyo"), Cities.duo(listOf("Kinshasa", "Tokyo")).map { it.name })
        assertEquals("New York", Cities.duo(listOf("Paris"))[1].name)
        val w = WidgetItem("w", WidgetType.DUO, ClockOpt(2, listOf("Kinshasa", "Tokyo")).encode())
        val l = LayoutEditor.update(base, w); assertEquals(w, l.find("w")!!.second.item)
    }

    @Test fun dayAndPhaseFollowTheCity() {
        val utc = java.util.TimeZone.getTimeZone("UTC"); val evening = 20 * 3_600_000L
        assertEquals("Demain", Cities.day("Asia/Tokyo", evening, utc)); assertEquals("Aujourd'hui", Cities.day("Europe/Paris", evening, utc)); assertEquals("Hier", Cities.day("America/New_York", 3_600_000L, utc))
        assertEquals(listOf(0, 1, 2, 3, 0), listOf(3, 7, 12, 18, 22).map(Cities::phase))
    }
}
