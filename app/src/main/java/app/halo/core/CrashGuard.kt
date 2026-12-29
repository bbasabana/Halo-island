package app.halo.core

/**
 * Coupe-circuit : après [limit] plantages en [windowMs], l'app démarre en mode sûr
 * (sans island ni widgets tiers) au lieu de boucler et de gêner le téléphone.
 */
class CrashGuard(private val limit: Int = 3, private val windowMs: Long = 5 * 60_000L) {
    fun record(history: List<Long>, now: Long): List<Long> = (history + now).filter { it in (now - windowMs)..now }.takeLast(10)
    fun tripped(history: List<Long>, now: Long): Boolean = history.count { it in (now - windowMs)..now } >= limit

    companion object {
        fun encode(h: List<Long>) = h.joinToString(",")
        fun decode(s: String?) = s.orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    }
}

/** Budget d'animation continue : diminue avec la chaleur et l'économie d'énergie. */
object EnergyPolicy {
    /** Intervalle en ms entre deux images des animations permanentes (barres de musique), 0 = figé. */
    fun ambientFrameMs(screenOn: Boolean, powerSave: Boolean, thermal: Int): Long = when {
        !screenOn || powerSave || thermal >= 3 -> 0
        thermal == 2 -> 200
        else -> 66
    }
}
