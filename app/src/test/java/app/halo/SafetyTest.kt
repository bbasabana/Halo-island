package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    private val g = CrashGuard()

    @Test fun `coupe apres trois plantages rapproches, pas trois etales`() {
        var h = emptyList<Long>(); val m = 60_000L
        repeat(2) { h = g.record(h, it * 1000L) }; assertFalse(g.tripped(h, 2000))
        h = g.record(h, 3000); assertTrue(g.tripped(h, 3000)); assertFalse("se rétablit seul", g.tripped(h, 10 * m))
        var slow = emptyList<Long>(); for (i in 0..5) slow = g.record(slow, i * 4 * m); assertFalse(g.tripped(slow, 20 * m))
        assertEquals(h, CrashGuard.decode(CrashGuard.encode(h))); assertEquals(emptyList<Long>(), CrashGuard.decode("x,,"))
    }

    @Test fun `aucune animation continue ecran eteint, en economie ou a chaud`() {
        assertEquals(0L, EnergyPolicy.ambientFrameMs(false, false, 0)); assertEquals(0L, EnergyPolicy.ambientFrameMs(true, true, 0))
        assertEquals(0L, EnergyPolicy.ambientFrameMs(true, false, 3)); assertTrue(EnergyPolicy.ambientFrameMs(true, false, 0) in 33..100)
    }
}
