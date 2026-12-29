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

    /** Écran de veille : intervalle entre deux images ; 0 = image fixe, refaite une fois par minute. */
    fun standbyFrameMs(plugged: Boolean, powerSave: Boolean, thermal: Int): Long = when {
        !plugged || powerSave || thermal >= 2 -> 0
        thermal == 1 -> 80
        else -> 40
    }

    /**
     * Vitesse du mouvement de veille, de 0 à 1. Pleine pendant trois minutes, puis quinze secondes
     * par minute, avec un départ et un arrêt en douceur : le reste du temps rien n'est redessiné.
     */
    fun standbySpeed(elapsedMs: Long): Float {
        if (elapsedMs < 180_000L) return 1f
        val s = elapsedMs % 60_000L / 1000f
        return (minOf(s, 15f - s) / 2.5f).coerceIn(0f, 1f)
    }
}
