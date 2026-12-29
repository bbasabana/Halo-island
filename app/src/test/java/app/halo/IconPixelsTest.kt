package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class IconPixelsTest {
    private val n = 60
    private val white = 0xFFFFFFFF.toInt(); private val red = 0xFFE02020.toInt(); private val green = 0xFF25D366.toInt()
    private fun img(f: (Int, Int) -> Int) = IntArray(n * n) { f(it % n, it / n) }
    private fun disc(x: Int, y: Int, r: Int) = (x - 30) * (x - 30) + (y - 30) * (y - 30) <= r * r

    @Test fun `la plaque blanche disparait et le logo reste`() {
        val px = img { x, y -> if (disc(x, y, 14)) red else white }
        val p = IconPixels.plate(px, n)!!; assertTrue(IconPixels.light(p))
        val cut = IconPixels.cutout(px, n, p)!!
        assertEquals(0, cut[0]); assertEquals(0, cut[30 * n + 8]); assertEquals(red, cut[30 * n + 30])
    }

    @Test fun `une plaque verte n est pas claire`() {
        val p = IconPixels.plate(img { x, y -> if (disc(x, y, 14)) white else green }, n)!!
        assertFalse(IconPixels.light(p)); assertTrue(IconPixels.colorful(p))
    }

    /** Horloge et Appareil photo Samsung : plaque blanche en dégradé, impossible à détourer proprement. */
    @Test fun `plaque en degrade refusee puis passee en mode nuit`() {
        val px = img { x, y -> if (disc(x, y, 14)) 0xFF101010.toInt() else (255 - y * y / 60).let { (0xFF shl 24) or (it shl 16) or (it shl 8) or it } }
        assertNull(IconPixels.cutout(px, n, IconPixels.plate(px, n)!!))
        val night = IconPixels.night(px)
        assertTrue("fond sombre", night[0] and 255 < 60); assertTrue("motif clair", night[30 * n + 30] and 255 > 220)
    }

    @Test fun `le mode nuit garde les couleurs`() = assertEquals(red, IconPixels.night(intArrayOf(red))[0])

    /** Le « f » de Facebook touche le bas de l'icône. */
    @Test fun `un logo qui touche le bord se detoure`() {
        val blue = 0xFF0866FF.toInt()
        val cut = IconPixels.cutout(img { x, y -> if (x in 26..36 && y > 20) white else blue }, n, blue)!!
        assertEquals(white, cut[59 * n + 30]); assertEquals(0, cut[0])
    }

    @Test fun `un detourage sale est refuse`() =
        assertNull(IconPixels.cutout(img { x, y -> if (y > 45) 0xFFC0C0C0.toInt() else if (disc(x, y, 12)) red else white }, n, white))

    @Test fun `aucun lisere clair autour du logo`() {
        val pink = 0xFFF09090.toInt()
        val cut = IconPixels.cutout(img { x, y -> if (disc(x, y, 14)) red else if (disc(x, y, 15)) pink else white }, n, white)!!
        for (p in cut) if (p ushr 24 > 128) assertTrue("reste clair", p and 255 < 110)
    }

    @Test fun `un degrade n a pas de plaque`() = assertNull(IconPixels.plate(img { x, y -> (0xFF shl 24) or (x * 4 shl 16) or (y * 4 shl 8) or 90 }, n))

    @Test fun `icone deja decoupee par Samsung`() {
        val b = IconPixels.bounds(img { x, y -> if (disc(x, y, 27)) green else 0 }, n)!!
        assertTrue(b.shaped(n)); assertTrue(b.w in 53..56)
        // Un logo fin et libre n'est pas une plaque.
        assertFalse(IconPixels.bounds(img { x, y -> if (x in 26..33 || y in 26..33) red else 0 }, n)!!.shaped(n))
    }

    @Test fun `image vide ou unie sans plantage`() {
        assertNull(IconPixels.bounds(IntArray(n * n), n)); assertNull(IconPixels.plate(IntArray(n * n), n))
        assertNull(IconPixels.cutout(img { _, _ -> white }, n, white))
    }
}
