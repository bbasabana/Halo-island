package app.halo.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.ui.MainActivity

/** Minuteur de Halo : une seule alarme système, aucun processus maintenu éveillé. */
object TimerCenter {
    private const val KEY = "halo.timer"
    private var ring: Ringtone? = null
    private val quiet = Runnable { stopRing() }

    private fun pending(c: Context) = PendingIntent.getBroadcast(c, 1, Intent(c, TimerReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun start(c: Context, ms: Long) {
        val end = System.currentTimeMillis() + ms
        val am = c.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(end, show), pending(c))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending(c))
        }
        Prefs.sp.edit().putLong("timerEnd", end).putLong("timerLeft", 0).apply(); show()
    }

    /** Réaffiche le minuteur après un redémarrage de l'island. */
    fun show() {
        if (ring != null) { alarm(); return }
        val end = Prefs.sp.getLong("timerEnd", 0); val left = Prefs.sp.getLong("timerLeft", 0)
        if (left > 0) { event(tr("Minuteur en pause", "Timer paused"), 0, formatClock(left), IslandAction(tr("Reprendre", "Resume"), R.drawable.ic_play_arrow, Role.POSITIVE) { start(Halo.app, left) }); return }
        if (end <= System.currentTimeMillis()) return
        event(tr("Minuteur", "Timer"), end, "", IslandAction("Pause", R.drawable.ic_pause) { pause() })
    }

    private fun event(title: String, end: Long, text: String, first: IslandAction) = Halo.post(
        IslandEvent(KEY, Kind.TIMER, title, text, clockBase = end, countDown = true, actions = listOf(first, IslandAction(tr("Annuler", "Cancel"), R.drawable.ic_close, Role.DESTRUCTIVE) { cancel() }))
    )

    private fun pause() {
        val left = Prefs.sp.getLong("timerEnd", 0) - System.currentTimeMillis(); if (left <= 0) return
        Halo.app.getSystemService(AlarmManager::class.java).cancel(pending(Halo.app))
        Prefs.sp.edit().putLong("timerEnd", 0).putLong("timerLeft", left).apply(); show()
    }

    fun cancel() {
        Halo.app.getSystemService(AlarmManager::class.java).cancel(pending(Halo.app))
        Prefs.sp.edit().putLong("timerEnd", 0).putLong("timerLeft", 0).apply(); stopRing(); Halo.remove(KEY)
    }

    fun finished(c: Context) {
        Prefs.sp.edit().putLong("timerEnd", 0).putLong("timerLeft", 0).apply()
        Halo.remove(KEY)
        alarm()
        stopRing()
        ring = runCatching {
            RingtoneManager.getRingtone(c.applicationContext, RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                ?.apply { audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(); play() }
        }.getOrNull()
        Halo.ui.postDelayed(quiet, 30_000)
    }

    private fun alarm() = Halo.post(IslandEvent(KEY, Kind.ALARM, tr("Minuteur terminé", "Timer done"), tr("C'est l'heure", "Time's up"), actions = listOf(IslandAction(tr("Arrêter", "Stop"), R.drawable.ic_close, Role.DESTRUCTIVE) { cancel() })))

    private fun stopRing() { Halo.ui.removeCallbacks(quiet); runCatching { ring?.stop() }; ring = null }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = TimerCenter.finished(c)
}
