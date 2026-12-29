package app.halo.core

/** Couleurs dominantes d'une petite image. */
object Palette {
    /** Couleurs les plus présentes, bien distinctes entre elles ; le noir est écarté, l'island l'est déjà. */
    fun tones(px: IntArray): IntArray {
        val count = HashMap<Int, Int>()
        for (c in px) if ((c ushr 24) > 200) { val k = c and 0xE0E0E0; if (((k shr 16) and 255) + ((k shr 8) and 255) + (k and 255) > 130) count[k] = (count[k] ?: 0) + 1 }
        val out = ArrayList<Int>()
        for ((k, _) in count.entries.sortedByDescending { it.value }) { if (out.all { o -> listOf(16, 8, 0).sumOf { s -> kotlin.math.abs(((o shr s) and 255) - ((k shr s) and 255)) } > 150 }) out.add(k or 0xFF101010.toInt()); if (out.size == 3) break }
        while (out.size < 3) out.add(out.firstOrNull() ?: 0xFFFFFFFF.toInt()); return out.toIntArray()
    }
}
