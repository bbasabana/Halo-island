package app.halo.service

import android.app.Notification
import android.app.Person
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.LruCache
import app.halo.Halo
import app.halo.Note
import app.halo.R
import app.halo.core.*
import app.halo.island.IslandController
import app.halo.ui.Pics

/** Transforme les notifications en activités. Rien n'est enregistré ni envoyé : tout reste en mémoire. */
class NotifService : NotificationListenerService() {
    var media: MediaSource? = null; private set
    private val icons = LruCache<String, Bitmap>(40)
    private val seen = HashMap<String, Int>()

    override fun onListenerConnected() {
        instance = this
        media = MediaSource(this, ComponentName(this, NotifService::class.java))
        replay(); app.halo.ui.SetupActivity.comeBack(this)
    }

    override fun onListenerDisconnected() {
        instance = null; media?.stop(); media = null; Halo.notes.clear(); Halo.replies.clear(); Halo.noted()
    }

    /** Relit les notifications présentes ; seules les activités en cours reviennent dans l'island. */
    fun replay() {
        media?.start()
        val list = runCatching { activeNotifications }.getOrNull().orEmpty()
        Halo.io.execute { list.forEach { runCatching { handle(it, true) } } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) { Halo.io.execute { runCatching { handle(sbn, false) } } }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Même file que l'arrivée, pour ne jamais retirer avant d'avoir ajouté.
        Halo.io.execute { seen.remove(sbn.key); Halo.ui.post { Halo.remove(sbn.key); Halo.replies.remove(sbn.key); if (Halo.notes.remove(sbn.key) != null) Halo.noted() } }
    }

    private fun handle(sbn: StatusBarNotification, old: Boolean) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification; val x = n.extras; val rank = Ranking(); currentRanking.getRanking(sbn.key, rank)
        val messages = if (Build.VERSION.SDK_INT >= 30) x.getParcelableArray(Notification.EXTRA_MESSAGES) else x.getParcelableArray(Notification.EXTRA_MESSAGES)
        val lastMsg = messages?.lastOrNull() as? Bundle
        val title = (x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: x.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty().trim()
        // Groupe : on dit aussi qui parle.
        @Suppress("DEPRECATION") val who = if (x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank()) null else (lastMsg?.getParcelable<android.app.Person>("sender_person")?.name ?: lastMsg?.getCharSequence("sender"))
        val body = (lastMsg?.getCharSequence("text") ?: x.getCharSequence(Notification.EXTRA_TEXT) ?: x.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty().trim()
        val text = if (who.isNullOrBlank()) body else "$who : $body"
        val max = x.getInt(Notification.EXTRA_PROGRESS_MAX); val endless = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val actions = n.actions.orEmpty().filter { it.title != null && it.actionIntent != null }
        val answer = pending(x, "android.answerIntent") ?: actions.firstOrNull { ANSWER.containsMatchIn(it.title) && it.remoteInputs.isNullOrEmpty() }?.actionIntent
        val decline = pending(x, "android.declineIntent") ?: pending(x, "android.hangUpIntent") ?: actions.firstOrNull { DECLINE.containsMatchIn(it.title) }?.actionIntent
        val template = x.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val telecom = getSystemService(TelecomManager::class.java)
        val isCall = n.category == Notification.CATEGORY_CALL
        val info = NotifInfo(
            sbn.packageName, n.category, title, text, sbn.isOngoing, n.flags and Notification.FLAG_GROUP_SUMMARY != 0, rank.importance,
            max > 0 && !(x.getInt(Notification.EXTRA_PROGRESS) >= max && !sbn.isOngoing) || endless && sbn.isOngoing,
            x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER), x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN), x.getInt("android.callType"),
            // Sans style d'appel, « Répondre » n'est présent que tant que ça sonne ; plein écran = appel entrant.
            isCall && (answer != null || n.fullScreenIntent != null && !x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && actions.size != 1),
            template.contains("MediaStyle"), template.contains("MessagingStyle"),
        )
        val kind = Classifier.classify(info)
        val app = icons[sbn.packageName] ?: app.halo.home.Apps.appIcon(this, sbn.packageName, ICON)?.also { icons.put(sbn.packageName, it) }
        val sensitive = n.visibility != Notification.VISIBILITY_PUBLIC
        val open = { IslandController.send(this, n.contentIntent) }

        // Pastilles de l'accueil et écran verrouillé.
        if (sbn.isClearable && !info.groupSummary && rank.importance >= 2 && (title + text).isNotEmpty()) {
            val note = Note(sbn.key, sbn.packageName, title.ifEmpty { text }, if (title.isEmpty()) "" else text, app, sbn.postTime, rank.importance >= 3 && n.category != Notification.CATEGORY_SERVICE, sensitive, open) { runCatching { cancelNotification(sbn.key) } }
            Halo.ui.post { Halo.notes[sbn.key] = note; Halo.noted() }
        }

        if (kind == null) { Halo.ui.post { Halo.remove(sbn.key) }; return }
        if (!kind.ongoing) {
            val sig = title.hashCode() * 31 + text.hashCode()
            // Mise à jour muette, ancienne, ou filtrée par « Ne pas déranger ».
            if (seen.put(sbn.key, sig) == sig || old || !rank.matchesInterruptionFilter()) return
            if (seen.size > 300) seen.clear()
        }

        val large = Pics.shrink(Pics.of(icon(n, x), ICON), ICON)
        val chrono = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val clockLike = kind == Kind.TIMER || kind == Kind.STOPWATCH || kind == Kind.CALL_ACTIVE || kind == Kind.RECORDING
        val down = kind == Kind.TIMER && (x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) || !chrono)
        val base = when {
            !clockLike -> 0L
            chrono && n.`when` > 0 -> n.`when`
            else -> Classifier.parseClock("$title $text")?.let { if (down) System.currentTimeMillis() + it else System.currentTimeMillis() - it } ?: 0L
        }
        var reply: ((String) -> Unit)? = null
        val list = when (kind) {
            Kind.CALL_INCOMING -> listOf(
                IslandAction(tr("Refuser", "Decline"), R.drawable.ic_call_end, Role.DESTRUCTIVE) { if (decline != null) IslandController.send(this, decline) else @Suppress("DEPRECATION", "MissingPermission") runCatching { telecom.endCall() } },
                IslandAction(tr("Répondre", "Answer"), R.drawable.ic_call, Role.POSITIVE) { if (answer != null) IslandController.send(this, answer) else @Suppress("DEPRECATION", "MissingPermission") runCatching { telecom.acceptRingingCall() } })
            Kind.CODE -> Classifier.findCode(text)!!.let { code ->
                listOf(IslandAction(tr("Copier $code", "Copy $code"), R.drawable.ic_content_copy, Role.REPLY) { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", code)) })
            }
            else -> actions.take(3).map { a ->
                val input = a.remoteInputs?.firstOrNull { it.allowFreeFormInput }
                if (input != null) reply = { t ->
                    val i = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    RemoteInput.addResultsToIntent(a.remoteInputs, i, Bundle().apply { putCharSequence(input.resultKey, t) })
                    IslandController.send(this, a.actionIntent, i)
                }
                val end = kind == Kind.CALL_ACTIVE && DECLINE.containsMatchIn(a.title) || kind == Kind.ALARM || STOP.containsMatchIn(a.title)
                IslandAction(a.title.toString(), 0, if (input != null) Role.REPLY else if (end) Role.DESTRUCTIVE else Role.NEUTRAL) { IslandController.send(this, a.actionIntent) }
            }
        }
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault("")
        val person = kind == Kind.MESSAGE || kind == Kind.CALL_INCOMING || kind == Kind.CALL_ACTIVE
        val e = IslandEvent(
            sbn.key, kind, title = title.ifEmpty { label },
            text = when (kind) { Kind.CALL_INCOMING -> label; Kind.TIMER, Kind.STOPWATCH, Kind.RECORDING -> if (base > 0) "" else text; else -> text },
            pkg = sbn.packageName, progress = if (max > 0 && !endless) x.getInt(Notification.EXTRA_PROGRESS) / max.toFloat() else -1f,
            clockBase = base, countDown = down, sensitive = sensitive, actions = list,
            art = when { kind == Kind.CODE || kind == Kind.TIMER || kind == Kind.STOPWATCH || kind == Kind.ALARM || kind == Kind.RECORDING -> null; person -> large ?: app; kind == Kind.NAVIGATION -> large; else -> app },
            payload = if (person && large != null) app else null, open = open.takeIf { n.contentIntent != null },
        )
        Halo.ui.post { reply?.let { Halo.replies[sbn.key] = it } ?: Halo.replies.remove(sbn.key); Halo.post(e) }
    }

    @Suppress("DEPRECATION") private fun pending(x: Bundle, k: String) = x.getParcelable<android.os.Parcelable>(k) as? android.app.PendingIntent
    @Suppress("DEPRECATION") private fun icon(n: Notification, x: Bundle) = (n.getLargeIcon() ?: (x.getParcelable<android.os.Parcelable>("android.callPerson") as? Person)?.icon ?: x.getParcelable<android.os.Parcelable>(Notification.EXTRA_LARGE_ICON) as? Icon)?.let { runCatching { it.loadDrawable(this) }.getOrNull() }

    companion object {
        var instance: NotifService? = null; private set
        private const val ICON = 160
        private val ANSWER = Regex("répondre|décrocher|accepter|answer|accept", RegexOption.IGNORE_CASE)
        private val DECLINE = Regex("refuser|rejeter|raccrocher|décliner|terminer|decline|reject|hang|end", RegexOption.IGNORE_CASE)
        private val STOP = Regex("annuler|arrêter|cancel|stop", RegexOption.IGNORE_CASE)
    }
}
