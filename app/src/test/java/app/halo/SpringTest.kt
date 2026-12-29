package app.halo

import app.halo.core.Spring
import org.junit.Assert.*
import org.junit.Test

class SpringTest {
    private fun settle(s: Spring, dt: Float): Float { var t = 0f; while (s.step(dt) && t < 10f) t += dt; return t }

    @Test fun `se pose exactement sur la cible et s'arrete`() {
        for (hz in listOf(30, 60, 120)) {
            val s = Spring(0f).apply { target = 300f }
            assertTrue(settle(s, 1f / hz) < 1.5f)
            assertEquals(300f, s.value, 0f)
            assertTrue(s.atRest)
            assertFalse("au repos, plus aucune image demandée", s.step(1f / hz))
        }
    }

    @Test fun `meme trajectoire a 60 et 120 Hz`() {
        val a = Spring(0f).apply { target = 100f }; val b = Spring(0f).apply { target = 100f }
        repeat(6) { a.step(1 / 60f) }; repeat(12) { b.step(1 / 120f) }
        assertEquals(a.value, b.value, 0.05f)
    }

    @Test fun `une image perdue ne fait pas exploser le ressort`() {
        for (d in listOf(0.5f, 1f, 1.4f)) {
            val s = Spring(0f, 900f, d).apply { target = 100f }
            s.step(5f); assertTrue(s.value.isFinite()); assertEquals(100f, s.value, 1f)
        }
    }

    @Test fun `depasse un peu puis revient quand il est souple`() {
        val s = Spring(0f, 300f, 0.6f).apply { target = 100f }
        var max = 0f; repeat(200) { s.step(1 / 120f); max = maxOf(max, s.value) }
        assertTrue(max > 101f && max < 125f)
    }
}
