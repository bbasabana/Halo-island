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

    @Test fun standbyRestsWithoutPowerOrWhenHot() {
        assertEquals(0L, EnergyPolicy.standbyFrameMs(false, false, 0)); assertEquals(0L, EnergyPolicy.standbyFrameMs(true, true, 0)); assertEquals(0L, EnergyPolicy.standbyFrameMs(true, false, 2))
        assertTrue(EnergyPolicy.standbyFrameMs(true, false, 1) > EnergyPolicy.standbyFrameMs(true, false, 0))
        assertEquals(1f, EnergyPolicy.standbySpeed(179_999), 0f); assertEquals(0f, EnergyPolicy.standbySpeed(180_000), 0f)
        // Après trois minutes, l'image est immobile au moins les trois quarts du temps.
        val still = (0 until 3600).count { EnergyPolicy.standbySpeed(180_000L + it * 100) == 0f }; assertTrue("$still", still >= 2700)
    }

    @Test fun flagColoursAreDistinctAndNeverBlack() {
        val blue = 0xFF007FFF.toInt(); val red = 0xFFCE1021.toInt(); val gold = 0xFFF7D618.toInt()
        val t = Palette.tones(IntArray(1000) { if (it < 700) blue else if (it < 820) red else if (it < 940) gold else 0xFF000000.toInt() })
        assertEquals(3, t.toSet().size); assertTrue(t.all { it != 0xFF000000.toInt() && (it ushr 24) == 255 }); assertEquals(3, Palette.tones(IntArray(0)).size)
    }
}
