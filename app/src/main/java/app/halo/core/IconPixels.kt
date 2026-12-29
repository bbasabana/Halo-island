package app.halo.core

import kotlin.math.abs
import kotlin.math.max

/** Analyse d'icônes sur des pixels ARGB bruts : aucune dépendance Android, donc testable. */
object IconPixels {
    private fun a(p: Int) = p ushr 24
    private fun r(p: Int) = p shr 16 and 255
    private fun g(p: Int) = p shr 8 and 255
    private fun b(p: Int) = p and 255
    private fun gap(p: Int, q: Int) = max(abs(r(p) - r(q)), max(abs(g(p) - g(q)), abs(b(p) - b(q))))

    class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int, /** Part opaque du cadre. */ val cover: Float) {
        val w get() = right - left
        val h get() = bottom - top
        /** Icône déjà découpée (rond, carré arrondi) plutôt qu'un logo libre. */
        fun shaped(size: Int) = cover > 0.74f && w > size * 0.5f && h > size * 0.5f && w * 100 / h in 86..116
    }

    fun bounds(px: IntArray, n: Int): Bounds? {
        var l = n; var t = n; var ri = -1; var bo = -1; var full = 0
        for (y in 0 until n) for (x in 0 until n) if (a(px[y * n + x]) > 200) { if (x < l) l = x; if (x > ri) ri = x; if (y < t) t = y; if (y > bo) bo = y; full++ }
        return if (ri < l) null else Bounds(l, t, ri + 1, bo + 1, full / ((ri + 1 - l) * (bo + 1 - t)).toFloat())
    }

    /** Couleur dominante du pourtour, ou null si le bord est un dégradé ou une photo. */
    fun plate(px: IntArray, n: Int): Int? {
        val i0 = (n * 0.05f).toInt(); val i1 = n - 1 - i0; val s = ArrayList<Int>()
        // Les coins sont ignorés : c'est là que les icônes déjà arrondies diffèrent.
        for (k in (n * 0.25f).toInt()..(n * 0.75f).toInt()) { s += px[i0 * n + k]; s += px[i1 * n + k]; s += px[k * n + i0]; s += px[k * n + i1] }
        s.removeAll { a(it) < 200 }
        if (s.isEmpty()) return null
        val best = s.groupBy { it shr 4 and 0x0F0F0F }.maxBy { it.value.size }.value.let { it[it.size / 2] }
        return if (s.count { gap(it, best) <= 26 } >= s.size * 0.7f) best else null
    }

    fun light(p: Int) = minOf(r(p), g(p), b(p)) > 205
    fun colorful(p: Int) = maxOf(r(p), g(p), b(p)) - minOf(r(p), g(p), b(p)) > 60

    /** Logo détaché de sa plaque : la couleur du bord est retirée de proche en proche. null si le résultat n'est pas net. */
    fun cutout(px: IntArray, n: Int, plate: Int): IntArray? {
        val gone = BooleanArray(n * n); val q = IntArray(n * n); var head = 0; var tail = 0
        fun add(i: Int) { if (!gone[i] && (a(px[i]) < 128 || gap(px[i], plate) <= NEAR)) { gone[i] = true; q[tail++] = i } }
        for (k in 0 until n) { add(k); add((n - 1) * n + k); add(k * n); add(k * n + n - 1) }
        while (head < tail) {
            val i = q[head++]; val x = i % n; val y = i / n
            if (x > 0) add(i - 1); if (x < n - 1) add(i + 1); if (y > 0) add(i - n); if (y < n - 1) add(i + n)
        }
        // Il reste de la plaque au bord (dégradé) : détourage sale, refusé. Un logo qui touche le bord, lui, est normal.
        var rim = 0; fun left(i: Int) { if (!gone[i] && gap(px[i], plate) <= FAR) rim++ }
        for (k in 0 until n) { left(k); left((n - 1) * n + k); left(k * n); left(k * n + n - 1) }
        if (rim > n * 4 * 0.03f) return null
        val out = IntArray(n * n); var left = 0
        for (y in 0 until n) for (x in 0 until n) {
            val i = y * n + x; if (gone[i]) continue
            val p = px[i]; var edge = false; var peak = 1
            for (v in maxOf(0, y - 2)..minOf(n - 1, y + 2)) for (u in maxOf(0, x - 2)..minOf(n - 1, x + 2)) {
                val j = v * n + u
                if (gone[j]) { if (abs(u - x) <= 1 && abs(v - y) <= 1) edge = true } else peak = max(peak, gap(px[j], plate))
            }
            if (!edge) { out[i] = p; left++; continue }
            // Bord lissé : on rend la transparence et la couleur d'origine du logo, sans liseré clair.
            val k = (gap(p, plate) / peak.toFloat()).coerceIn(0f, 1f)
            fun un(c: Int, o: Int) = (o + (c - o) / k.coerceAtLeast(0.2f)).toInt().coerceIn(0, 255)
            out[i] = ((255 * k).toInt() shl 24) or (un(r(p), r(plate)) shl 16) or (un(g(p), g(plate)) shl 8) or un(b(p), b(plate))
            if (k > 0.5f) left++
        }
        return if (left / (n * n).toFloat() in 0.015f..0.9f) out else null
    }

    /** Mode sombre : le blanc devient graphite, le noir devient blanc, les couleurs ne bougent pas. */
    fun night(px: IntArray): IntArray = IntArray(px.size) { i ->
        val p = px[i]; val hi = max(r(p), max(g(p), b(p))); val lo = minOf(r(p), g(p), b(p))
        val w = 1f - ((hi - lo - 24) / 50f).coerceIn(0f, 1f); val grey = 246f - (hi + lo) / 2f / 255f * 208f
        fun ch(c: Int, tint: Float) = (c + (grey + tint - c) * w).toInt().coerceIn(0, 255)
        (a(p) shl 24) or (ch(r(p), 0f) shl 16) or (ch(g(p), 0f) shl 8) or ch(b(p), 4f)
    }

    /** Luminosité moyenne (0..1) et part de pixels colorés. */
    fun tone(px: IntArray): Pair<Float, Float> {
        var lum = 0f; var col = 0; var n = 0
        for (p in px) if (a(p) > 128) { lum += (0.3f * r(p) + 0.59f * g(p) + 0.11f * b(p)) / 255f; if (colorful(p)) col++; n++ }
        return if (n == 0) 1f to 0f else lum / n to col / n.toFloat()
    }

    private const val NEAR = 22
    private const val FAR = 80
}
