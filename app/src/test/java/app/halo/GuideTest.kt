package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private val all = setOf(Step.HOME, Step.NOTIFICATIONS, Step.ISLAND, Step.CALLS, Step.ALIVE)
    private fun walk(maker: String, done: Set<Step>) = generateSequence(Step.WELCOME) { s -> if (s == Step.DONE) null else Guide.next(s, maker, done) }.toList()

    @Test fun permissionsComeFirstAndEveryPathEnds() {
        val w = walk("samsung", emptySet()); assertEquals(listOf(Step.WELCOME, Step.HOME, Step.NOTIFICATIONS, Step.ISLAND, Step.CALLS), w.take(5)); assertEquals(Step.DONE, w.last())
        for (m in listOf("samsung", "TECNO", "", "Google")) for (bits in 0 until 32) { val done = all.filterIndexed { i, _ -> bits shr i and 1 == 1 }.toSet(); val p = walk(m, done); assertEquals(Step.DONE, p.last()); assertEquals(p, p.distinct()); assertTrue(p.none { it in done }) }
        assertEquals(Step.DONE, Guide.next(Step.DONE, "samsung", emptySet()))
    }

    @Test fun usefulStepsOnly() {
        assertFalse(Step.LAYOUT in walk("samsung", emptySet())); assertFalse(Step.LOCK in walk("samsung", setOf(Step.HOME)))
        assertTrue(walk("samsung", all).containsAll(listOf(Step.THEME, Step.LAYOUT, Step.ICONS, Step.NEWS, Step.LOCK, Step.PHOTO, Step.STANDBY)))
        assertTrue(Step.ALIVE in walk("TECNO", emptySet())); assertTrue(Step.ALIVE in walk("Xiaomi ", emptySet())); assertFalse(Step.ALIVE in walk("samsung", emptySet()))
        // L'étape affichée ne disparaît pas au moment où l'autorisation est donnée.
        assertTrue(Step.ISLAND in Guide.steps("samsung", all, Step.ISLAND))
    }

    @Test fun backSkipsWhatIsDone() {
        assertNull(Guide.back(Step.WELCOME, "samsung", emptySet())); assertEquals(Step.WELCOME, Guide.back(Step.CALLS, "samsung", setOf(Step.HOME, Step.NOTIFICATIONS, Step.ISLAND)))
        assertEquals(Step.ISLAND, Guide.back(Step.CALLS, "samsung", setOf(Step.HOME)))
    }

    @Test fun blockedPhonesGoThroughAppInfoThenRetry() {
        // Fichier APK sur Android 13 ou plus : refus, infos de l'app, nouvel essai, et ainsi de suite.
        for (sdk in 33..36) for (src in listOf(0, 1, 3, 4)) { assertEquals(Ask.BLOCKED, Guide.after(Step.NOTIFICATIONS, Seen.SETTING, sdk, src, false)); assertEquals(Ask.RETRY, Guide.after(Step.NOTIFICATIONS, Seen.INFO, sdk, src, false)); assertEquals(Ask.BLOCKED, Guide.after(Step.ISLAND, Seen.SETTING, sdk, src, false)) }
        // Les notifications sont passées : le blocage est levé, Halo est seulement difficile à trouver.
        assertEquals(Ask.LOST, Guide.after(Step.ISLAND, Seen.SETTING, 36, 4, true))
        // Anciens Android et boutique : jamais bloqué.
        assertEquals(Ask.LOST, Guide.after(Step.ISLAND, Seen.SETTING, 31, 4, false)); assertEquals(Ask.LOST, Guide.after(Step.NOTIFICATIONS, Seen.SETTING, 35, Guide.STORE, false))
    }

    @Test fun shelfFollowsTheBrand() { assertEquals("Applications installées", Guide.shelf("SAMSUNG")); assertEquals("Applications téléchargées", Guide.shelf("TECNO")) }
}
