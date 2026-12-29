package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class GeometryTest {
    // Largeur dp, poinçon dp, hauteur barre d'état : écrans typiques.
    private val phones = mapOf(
        "S20" to Geometry(360f, Box(165f, 4f, 195f, 30f), 32f), "S24 Ultra FHD+" to Geometry(384f, Box(176f, 5f, 208f, 34f), 36f),
        "S24 Ultra zoom" to Geometry(480f, Box(227f, 5f, 253f, 30f), 36f), "Tecno" to Geometry(392f, Box(183f, 8f, 209f, 34f), 40f),
        "sans poinçon" to Geometry(360f, null, 24f), "poinçon à gauche" to Geometry(360f, Box(12f, 6f, 40f, 34f), 40f),
    )

    /** Valeurs lues sur un vrai SM-S928U : 1440 px, densité 3,75, poinçon (686,0)-(754,128). */
    @Test fun `vrai S24 Ultra`() {
        val g = Geometry(384f, Box(182.9f, 0f, 201.1f, 34.1f), 34.1f)
        assertTrue("assez haute : ${g.pillH}", g.pillH in 30f..33f)
        assertTrue("caméra entièrement couverte", g.top <= 17.07f - 9.1f && g.top + g.pillH >= 17.07f + 9.1f)
        assertTrue("caméra : ${g.cameraBottom}", g.cameraBottom in 20f..30f)
    }

    @Test fun `tient dans l'ecran et couvre la camera`() = phones.forEach { (name, g) ->
        assertTrue(name, g.top >= 1f)
        assertTrue(name, g.centerX - g.bannerW / 2 >= 0 && g.centerX + g.bannerW / 2 <= g.screenW)
        assertTrue(name, g.idleW < g.compactW(false) && g.compactW(true) < g.bannerW)
        assertTrue("$name : 85 dp libres de chaque côté", (g.screenW - g.compactW(true)) / 2 >= 85f)
        assertTrue("$name : contenu sous la caméra", g.contentTop >= g.cameraBottom)
    }

    @Test fun `avec une bulle, la camera reste couverte et le reseau visible`() = phones.forEach { (name, g) ->
        val right = g.centerX + g.sideShift + g.compactW(true, true) / 2
        assertTrue("$name : caméra", right > g.centerX + g.pillH)
        assertTrue("$name : réseau", g.screenW - (right + 4 + g.pillH) >= 60f)
    }

    @Test fun `reglages extremes restent sains`() {
        for (s in listOf(0.7f, 1.4f)) for (w in listOf(-80f, 200f)) for (y in listOf(-40f, 40f)) {
            val g = Geometry(360f, Box(165f, 4f, 195f, 30f), 32f, IslandPrefs(s, w, y, 20f))
            assertTrue(g.idleW >= g.pillH && g.top >= 1f && g.bannerW <= 360f)
        }
    }
}
