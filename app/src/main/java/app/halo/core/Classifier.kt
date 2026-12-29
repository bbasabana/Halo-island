package app.halo.core

/** Résumé d'une notification sans type Android, pour que le tri soit testable. */
data class NotifInfo(
    val pkg: String,
    val category: String? = null,
    val title: String = "",
    val text: String = "",
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    val importance: Int = 3,
    val hasProgress: Boolean = false,
    val chronometer: Boolean = false,
    val countDown: Boolean = false,
    /** 1 = entrant, 2 = en cours, 3 = filtrage (Notification.CallStyle), 0 = absent. */
    val callType: Int = 0,
    val answerable: Boolean = false,
    val mediaStyle: Boolean = false,
    val messaging: Boolean = false,
)

object Classifier {
    private val clocks = listOf("clock", "deskclock", "alarm", "timer")
    private val timerWords = Regex("minuteur|timer|compte à rebours|countdown", RegexOption.IGNORE_CASE)
    private val stopwatchWords = Regex("chronom|stopwatch", RegexOption.IGNORE_CASE)
    private val recordWords = Regex("enregistre|recording|recorder", RegexOption.IGNORE_CASE)
    private val hotspotWords = Regex("point d.acc[eè]s|hotspot|tethering|partage de connexion", RegexOption.IGNORE_CASE)
    private val codeWords = Regex("code|otp|pin|vérif|verif|confirm|passcode|sécurité|security|mot de passe", RegexOption.IGNORE_CASE)
    private val codeDigits = Regex("(?<![\\d+.,/-])(\\d{3}[ -]\\d{3}|\\d{4,8})(?!\\d|/|[.,]\\d|\\s?(?:[%€$]|FC|CDF|USD|EUR|XAF|XOF|F\\b))", RegexOption.IGNORE_CASE)
    private val clock = Regex("(?<!\\d)(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?!\\d)")

    /** Null = à ne pas montrer dans l'island. */
    fun classify(n: NotifInfo): Kind? {
        if (n.groupSummary) return null
        if (n.mediaStyle || n.category == "transport") return null // géré par la session média
        val words = "${n.title} ${n.text}"
        if (n.category == "call" || n.callType > 0) {
            if (n.callType == 1 || n.callType == 3 || n.answerable) return Kind.CALL_INCOMING
            return if (n.ongoing) Kind.CALL_ACTIVE else null
        }
        val isClock = clocks.any { n.pkg.contains(it) }
        if (isClock) {
            if (n.category == "stopwatch" || stopwatchWords.containsMatchIn(words)) return if (n.ongoing) Kind.STOPWATCH else null
            if (timerWords.containsMatchIn(words) || (n.chronometer && n.countDown)) return if (n.ongoing) Kind.TIMER else Kind.NOTIFICATION
            if (n.category == "alarm" && n.ongoing && n.importance >= 4) return Kind.ALARM
            return null
        }
        if (n.category == "navigation") return Kind.NAVIGATION
        if (n.ongoing) {
            if (n.chronometer && recordWords.containsMatchIn("${n.pkg} $words")) return Kind.RECORDING
            if (n.hasProgress) return Kind.TRANSFER
            if (hotspotWords.containsMatchIn(words)) return Kind.HOTSPOT
            if (n.chronometer) return if (n.countDown) Kind.TIMER else Kind.STOPWATCH
            return null
        }
        if (n.hasProgress) return Kind.TRANSFER
        if (n.importance < 3 || (n.title.isBlank() && n.text.isBlank())) return null
        if (n.category == "service" || n.category == "sys" && n.importance < 4) return null
        if (findCode(n.text) != null) return Kind.CODE
        return if (n.messaging || n.category == "msg" || n.category == "email") Kind.MESSAGE else Kind.NOTIFICATION
    }

    /** Code de vérification d'un SMS, sans espaces, ou null. */
    fun findCode(text: String): String? {
        if (text.length > 600 || !codeWords.containsMatchIn(text)) return null
        return codeDigits.find(text)?.groupValues?.get(1)?.filter(Char::isDigit)
    }

    /** « 1:02:03 » → millisecondes. Secours quand l'horloge du fabricant n'expose pas sa base. */
    fun parseClock(text: String): Long? = clock.find(text)?.let { m ->
        val (h, min, s) = m.destructured
        if (min.toInt() > 59 && h.isNotEmpty() || s.toInt() > 59) return null
        ((h.toLongOrNull() ?: 0) * 3600 + min.toLong() * 60 + s.toLong()) * 1000
    }
}
