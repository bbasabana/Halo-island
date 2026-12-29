package app.halo.core

enum class Mode { IDLE, COMPACT, BANNER, EXPANDED, HUB }

data class IslandState(val mode: Mode, val main: IslandEvent? = null, val side: IslandEvent? = null) {
    /**
     * L'island est toujours là en portrait. En paysage (vidéo, jeu) elle s'efface, sauf appel et alarme.
     * On ne se fie pas à la barre d'état : One UI la déclare absente pour les fenêtres placées au-dessus d'elle.
     */
    fun visible(landscape: Boolean) = !landscape || main?.kind == Kind.CALL_INCOMING || main?.kind == Kind.ALARM
}

/**
 * Décide ce que montre l'island. Kotlin pur, sans horloge ni thread : l'appelant fournit
 * l'heure et rappelle [tick] à l'échéance [nextDeadline] — aucune boucle en arrière-plan.
 */
class IslandEngine(private val maxQueue: Int = 4) {
    private class Alert(var event: IslandEvent, val postedAt: Long, var shownAt: Long = 0)

    private val ongoing = LinkedHashMap<String, IslandEvent>()
    private val alerts = ArrayList<Alert>()
    /** Alertes persistantes (appel, alarme) réduites par l'utilisateur. */
    private val minimized = HashSet<String>()
    private val hidden = HashSet<String>()
    private var expandedKey: String? = null
    private var hub = false

    var state = IslandState(Mode.IDLE)
        private set
    var nextDeadline = 0L
        private set

    fun post(e: IslandEvent, now: Long): IslandState {
        if (e.kind.ongoing) {
            val old = ongoing[e.key]
            ongoing[e.key] = e
            // Une activité qui change de nature (appel entrant → en cours) redevient visible.
            if (old == null || old.kind != e.kind) { hidden.remove(e.key); minimized.remove(e.key) }
            if (e.kind.alerting && old?.kind != e.kind) { hub = false; expandedKey = null }
        } else {
            // Un téléchargement terminé devient une simple notification : l'activité en cours s'arrête.
            if (ongoing.remove(e.key) != null && expandedKey == e.key) expandedKey = null
            val current = alerts.firstOrNull { it.event.key == e.key }
            // Même clé : on remplace sur place et on relance la durée d'affichage.
            if (current != null) alerts.remove(current)
            alerts.add(Alert(e, now))
            while (alerts.size > maxQueue) alerts.remove(alerts.minWith(compareBy({ it.event.kind.priority }, { it.postedAt })))
        }
        return resolve(now)
    }

    fun remove(key: String, now: Long): IslandState {
        ongoing.remove(key); hidden.remove(key); minimized.remove(key)
        alerts.removeAll { it.event.key == key }
        if (expandedKey == key) expandedKey = null
        return resolve(now)
    }

    fun has(key: String) = ongoing.containsKey(key) || alerts.any { it.event.key == key }

    fun tick(now: Long): IslandState = resolve(now)

    /** Agrandit ce qui est affiché, ou ouvre le panneau rapide si l'island est au repos. */
    fun expand(now: Long, sideActivity: Boolean = false): IslandState {
        val target = if (sideActivity) state.side else state.main
        if (target == null) { hub = true; expandedKey = null } else { expandedKey = target.key; hub = false }
        return resolve(now)
    }

    fun openHub(now: Long): IslandState { hub = true; expandedKey = null; return resolve(now) }

    /** Réduit d'un cran : grand → compact ; une alerte ponctuelle disparaît. */
    fun collapse(now: Long): IslandState {
        hub = false
        val main = state.main
        expandedKey = null
        if (main != null) {
            if (main.kind.ongoing) { if (main.kind.alerting) minimized.add(main.key) }
            else alerts.removeAll { it.event.key == main.key }
        }
        return resolve(now)
    }

    /** Masque l'activité affichée jusqu'à ce qu'elle change de nature (balayage latéral). */
    fun hide(now: Long): IslandState {
        state.main?.let { m ->
            if (m.kind.ongoing) hidden.add(m.key) else alerts.removeAll { it.event.key == m.key }
            if (expandedKey == m.key) expandedKey = null
        }
        hub = false
        return resolve(now)
    }

    fun clear() {
        ongoing.clear(); alerts.clear(); minimized.clear(); hidden.clear()
        expandedKey = null; hub = false; nextDeadline = 0; state = IslandState(Mode.IDLE)
    }

    private fun resolve(now: Long): IslandState {
        nextDeadline = 0
        alerts.removeAll { a ->
            val pinned = a.event.key == expandedKey
            val over = a.shownAt > 0 && now - a.shownAt >= a.event.kind.ttl
            val stale = a.shownAt == 0L && now - a.postedAt > STALE_MS
            !pinned && (over || stale)
        }
        val visible = ongoing.values.filter { it.key !in hidden }.sortedByDescending { it.kind.priority }

        if (hub) return set(IslandState(Mode.HUB, visible.firstOrNull()))

        expandedKey?.let { k ->
            val e = ongoing[k] ?: alerts.firstOrNull { it.event.key == k }?.event
            if (e != null) return set(IslandState(Mode.EXPANDED, e))
            expandedKey = null
        }

        val persistent = visible.firstOrNull { it.kind.alerting && it.key !in minimized }
        val alert = alerts.maxWithOrNull(compareBy({ it.event.kind.priority }, { it.postedAt }))
        if (persistent != null && (alert == null || alert.event.kind.priority < persistent.kind.priority)) {
            return set(IslandState(Mode.BANNER, persistent))
        }
        if (alert != null) {
            if (alert.shownAt == 0L) alert.shownAt = now
            nextDeadline = alert.shownAt + alert.event.kind.ttl
            return set(IslandState(Mode.BANNER, alert.event))
        }
        if (visible.isEmpty()) return set(IslandState(Mode.IDLE))
        return set(IslandState(Mode.COMPACT, visible[0], visible.getOrNull(1)))
    }

    private fun set(s: IslandState): IslandState { state = s; return s }

    companion object { const val STALE_MS = 15_000L }
}
