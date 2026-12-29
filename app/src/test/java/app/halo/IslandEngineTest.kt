package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class IslandEngineTest {
    private val e = IslandEngine()
    private fun ev(k: Kind, key: String = k.name, title: String = key) = IslandEvent(key, k, title)

    @Test fun `au repos par defaut`() = assertEquals(Mode.IDLE, e.tick(0).mode)

    @Test fun `la musique s'affiche en compact`() = assertEquals(Mode.COMPACT, e.post(ev(Kind.MEDIA), 0).mode)

    @Test fun `deux activites se partagent l'island`() {
        e.post(ev(Kind.MEDIA), 0); val s = e.post(ev(Kind.TIMER), 1)
        assertEquals(Kind.TIMER, s.main?.kind); assertEquals(Kind.MEDIA, s.side?.kind)
    }

    @Test fun `un message s'affiche puis rend la place a la musique`() {
        e.post(ev(Kind.MEDIA), 0)
        val s = e.post(ev(Kind.MESSAGE), 100)
        assertEquals(Mode.BANNER, s.mode); assertEquals(100 + Kind.MESSAGE.ttl, e.nextDeadline)
        assertEquals(Mode.BANNER, e.tick(e.nextDeadline - 1).mode)
        val after = e.tick(100 + Kind.MESSAGE.ttl)
        assertEquals(Mode.COMPACT, after.mode); assertEquals(Kind.MEDIA, after.main?.kind); assertEquals(0L, e.nextDeadline)
    }

    @Test fun `un appel entrant passe devant tout et reste`() {
        e.post(ev(Kind.MESSAGE), 0); e.post(ev(Kind.CALL_INCOMING, "call"), 10)
        val s = e.tick(60_000)
        assertEquals(Mode.BANNER, s.mode); assertEquals(Kind.CALL_INCOMING, s.main?.kind)
    }

    @Test fun `appel reduit reste compact puis redevient visible au decroche`() {
        e.post(ev(Kind.CALL_INCOMING, "call"), 0)
        assertEquals(Mode.COMPACT, e.collapse(1).mode)
        assertEquals("une mise à jour ne le ré-agrandit pas", Mode.COMPACT, e.post(ev(Kind.CALL_INCOMING, "call", "Paul"), 2).mode)
        assertEquals(Kind.CALL_ACTIVE, e.post(ev(Kind.CALL_ACTIVE, "call"), 3).main?.kind)
        assertEquals(Mode.IDLE, e.remove("call", 4).mode)
    }

    @Test fun `un appel ferme la vue agrandie de la musique`() {
        e.post(ev(Kind.MEDIA), 0); assertEquals(Mode.EXPANDED, e.expand(1).mode)
        assertEquals(Kind.CALL_INCOMING, e.post(ev(Kind.CALL_INCOMING), 2).main?.kind)
    }

    @Test fun `un message ouvert ne disparait pas pendant la lecture`() {
        e.post(ev(Kind.MESSAGE), 0); e.expand(1)
        assertEquals(Mode.EXPANDED, e.tick(120_000).mode)
        assertEquals(Mode.IDLE, e.collapse(120_001).mode)
    }

    @Test fun `le panneau rapide s'ouvre au repos et se ferme`() {
        assertEquals(Mode.HUB, e.expand(0).mode); assertEquals(Mode.IDLE, e.collapse(1).mode)
    }

    @Test fun `une activite masquee le reste malgre les mises a jour`() {
        e.post(ev(Kind.MEDIA), 0); assertEquals(Mode.IDLE, e.hide(1).mode)
        assertEquals(Mode.IDLE, e.post(ev(Kind.MEDIA), 2).mode)
        e.remove("MEDIA", 3); assertEquals(Mode.COMPACT, e.post(ev(Kind.MEDIA), 4).mode)
    }

    @Test fun `une rafale de notifications reste bornee et se vide`() {
        repeat(500) { e.post(ev(Kind.NOTIFICATION, "n$it"), it.toLong()) }
        var now = 500L; var steps = 0
        while (e.state.mode != Mode.IDLE && steps++ < 50) { now = maxOf(now + 1, e.nextDeadline); e.tick(now) }
        assertEquals(Mode.IDLE, e.state.mode); assertTrue(steps <= 6)
    }

    @Test fun `un transfert termine devient une alerte qui s'efface`() {
        e.post(ev(Kind.TRANSFER, "dl"), 0); assertEquals(Mode.BANNER, e.post(ev(Kind.NOTIFICATION, "dl"), 1).mode)
        assertEquals(Mode.IDLE, e.tick(60_000).mode)
    }

    @Test fun `le plus recent des messages est montre`() {
        e.post(ev(Kind.MESSAGE, "a"), 0); assertEquals("b", e.post(ev(Kind.MESSAGE, "b"), 5).main?.key)
    }

    @Test fun `chronometres`() {
        assertEquals("3:35", formatClock(215_000)); assertEquals("1:02:09", formatClock(3_729_000)); assertEquals("0:00", formatClock(-5))
        val t = IslandEvent("t", Kind.TIMER, "", clockBase = 10_000, countDown = true)
        assertEquals("0:10", formatClock(t.elapsed(0))); assertEquals("0:00", formatClock(t.elapsed(10_000)))
    }

    /** Panne vue sur le S24 Ultra : seul l'appel s'affichait. */
    @Test fun `toujours visible en portrait, au repos comme en activite`() {
        assertTrue(IslandState(Mode.IDLE).visible(false))
        for (k in Kind.entries) assertTrue("$k", IslandState(Mode.BANNER, IslandEvent("a", k, "x")).visible(false))
        assertFalse(IslandState(Mode.IDLE).visible(true))
        assertFalse(IslandState(Mode.COMPACT, IslandEvent("a", Kind.MEDIA, "x")).visible(true))
        assertTrue(IslandState(Mode.BANNER, IslandEvent("a", Kind.CALL_INCOMING, "x")).visible(true))
    }
}
