package app.halo

import app.halo.core.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LangTest {
    @After fun back() { Lang.english = false }
    private fun <T> english(f: () -> T): T { Lang.english = true; return try { f() } finally { Lang.english = false } }

    @Test fun phoneLanguageIsFollowedUnlessChosen() {
        assertFalse(Lang.english("", listOf("fr"))); assertTrue(Lang.english("", listOf("en"))); assertTrue("ni français ni anglais", Lang.english("", listOf("pt", "zh"))); assertTrue(Lang.english("", emptyList()))
        assertFalse("la deuxième langue du téléphone compte", Lang.english("", listOf("ln", "fr", "en"))); assertTrue(Lang.english("en", listOf("fr"))); assertFalse(Lang.english("fr", listOf("en")))
        assertEquals("fr", Lang.locale.language); assertEquals("en", english { Lang.locale.language })
    }

    @Test fun suggestionIsRareAndAskedOnce() {
        for (c in listOf("KE", "NG", "GH", "RW", "US", "ke")) assertTrue(c, Lang.suggest(c, false, "", false))
        for (c in listOf("CD", "FR", "CM", "CA", "BE", "")) assertFalse(c, Lang.suggest(c, false, "", false))
        assertTrue(Lang.suggest("CD", true, "", false)); assertFalse(Lang.suggest("KE", true, "", false)); assertFalse(Lang.suggest("KE", false, "fr", false)); assertFalse(Lang.suggest("KE", false, "", true))
    }

    @Test fun listsFollowTheLanguage() {
        assertEquals("Afrique", Feeds.ZONES[2]); assertEquals("Africa", english { Feeds.ZONES[2] }); assertEquals("Weather", english { WidgetType.WEATHER.label }); assertEquals("5 min ago", english { Feeds.age(0, 300_000) })
        assertEquals("Social", english { Category.folder("Réseaux") }); assertEquals("Réseaux", Category.folder("Social")); assertEquals("Folder", english { Category.folder("Dossier") }); assertEquals("Famille", english { Category.folder("Famille") })
    }

    @Test fun cityKeysNeverChange() {
        val c = Cities.of("Londres")!!; assertEquals("Londres", c.label); assertEquals("London", english { c.label }); assertEquals("Londres", c.name)
        assertEquals("Le Caire", english { Cities.search("cairo") }.first().name); assertEquals("Le Caire", english { Cities.search("le caire") }.first().name)
        assertEquals(Cities.all.map { it.name }, english { Cities.all.map { it.name } })
    }

    @Test fun newsFitsLanguageAndCountry() {
        assertTrue("infos27.cd" in Feeds.basic(false, "NG")); assertFalse("infos27.cd" in Feeds.basic(true, "NG")); assertTrue("infos27.cd" in Feeds.basic(true, "CD"))
        assertTrue(Feeds.basic(true, "NG").all { Feeds.site(it)!!.english }); val f = Feeds.basic(true, "NG")
        assertTrue(Feeds.missing(listOf(0, 2, 3), f, true).isEmpty()); assertTrue("infos27.cd" in Feeds.missing(listOf(1), f, true)); assertEquals(listOf(3), Feeds.missing(listOf(3), listOf("infos27.cd"), true).map { Feeds.site(it)!!.zone }.distinct())
    }

    @Test fun countriesAreValid() {
        val iso = java.util.Locale.getISOCountries().toSet(); val all = Lands.africa + Lands.world
        assertEquals(emptyList<String>(), all.filter { it !in iso }); assertEquals(all.size, all.toSet().size); assertEquals(54, Lands.africa.size)
        assertTrue(all.containsAll("RW US CA FR BE DE IT PT CN NL JP KR CI GN CD".split(' ')))
    }

    /** Un nouveau texte français doit avoir sa version anglaise : il passe par tr("…", "…"). */
    @Test fun everyFrenchTextHasItsEnglish() {
        val q = '"'; val root = File("src/main/java/app/halo"); assertTrue(root.isDirectory)
        val data = setOf("Cities.kt", "Classifier.kt", "Feeds.kt", "HomeModel.kt", "Organizer.kt"); val known = listOf("français", "Français", "Pays du téléphone", "Dubaï", "|")
        val left = root.walk().filter { it.extension == "kt" && it.name !in data }.flatMap { f ->
            val s = f.readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?m)^\\s*//.*$|\\s// .*$"), "").replace(Regex("\\btr\\($q(?:[^$q\\\\]|\\\\.)*$q"), "tr(")
            Regex("$q[^$q\n]*[àâçéèêëîïôùûœÀÉÈÊÎÔ«][^$q\n]*$q").findAll(s).map { "${f.name} ${it.value}" }
        }.filter { l -> known.none(l::contains) }.toList()
        assertEquals("textes sans anglais", emptyList<String>(), left)
        // Une liste figée dans un val garderait l'ancienne langue après un changement.
        val frozen = root.walk().filter { it.extension == "kt" }.flatMap { f -> Regex("(?m)^(?: {4}(?:private )?val (?:names|all)|\\s*(?:private )?val [A-Z][A-Z_]{2,})(?:: [^=\n]+)? = [^\n]*\n[^\n]*").findAll(f.readText()).map { it.value }.filter { "get()" !in it && ("tr(" in it.substringBefore('\n') || it.substringBefore('\n').endsWith("(") && "tr(" in it) }.map { "${f.name} ${it.trim().take(60)}" } }.toList()
        assertEquals("listes figées", emptyList<String>(), frozen)
    }
}
