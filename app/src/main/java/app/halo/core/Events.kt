package app.halo.core

/** Nature d'une activité. [priority] arbitre l'affichage ; [ttl] = 0 pour une activité en cours. */
enum class Kind(val priority: Int, val ttl: Long) {
    CALL_INCOMING(100, 0), CALL_ACTIVE(90, 0), ALARM(95, 0),
    NAVIGATION(75, 0), RECORDING(72, 0), TIMER(70, 0), STOPWATCH(60, 0),
    TRANSFER(55, 0), MEDIA(50, 0), TORCH(40, 0), HOTSPOT(30, 0),
    UNLOCK(96, 1500), LOCK(96, 1800), CODE(88, 12000), BATTERY_LOW(86, 4500), CHARGING(85, 5200),
    BLUETOOTH(84, 3600), MESSAGE(83, 6000), RINGER(82, 2000), FOCUS(81, 2200),
    NOTIFICATION(80, 4500), NETWORK(78, 2600), VOLUME(77, 1400);

    val ongoing: Boolean get() = ttl == 0L
    /** S'impose en grand format, même si une autre activité est affichée. */
    val alerting: Boolean get() = this == CALL_INCOMING || this == ALARM || !ongoing
}

enum class Role { NEUTRAL, POSITIVE, DESTRUCTIVE, REPLY }

class IslandAction(val label: String, val icon: Int = 0, val role: Role = Role.NEUTRAL, val note: String = "", val tint: Int = 0, val run: () -> Unit)

data class IslandEvent(
    val key: String,
    val kind: Kind,
    val title: String,
    val text: String = "",
    val pkg: String? = null,
    val accent: Int = 0,
    /** 0..1, ou négatif si sans objet. */
    val progress: Float = -1f,
    /** Base du chronomètre en heure murale (ms) ; 0 si aucun. */
    val clockBase: Long = 0,
    val countDown: Boolean = false,
    val paused: Boolean = false,
    val sensitive: Boolean = false,
    val actions: List<IslandAction> = emptyList(),
    /** Image ou contrôleur propre à la plateforme : opaque pour le moteur. */
    val art: Any? = null,
    val payload: Any? = null,
    val open: (() -> Unit)? = null,
)

/** Texte « 3:35 » ou « 1:02:09 ». */
fun formatClock(ms: Long): String {
    val s = (ms.coerceAtLeast(0)) / 1000
    val h = s / 3600; val m = s / 60 % 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Durée affichée ; un compte à rebours arrondit à la seconde supérieure pour finir sur 0:00. */
fun IslandEvent.elapsed(now: Long): Long = when {
    clockBase == 0L -> 0
    countDown -> (clockBase - now + 999).coerceAtLeast(0)
    else -> (now - clockBase).coerceAtLeast(0)
}
