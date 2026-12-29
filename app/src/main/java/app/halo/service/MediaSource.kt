package app.halo.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import app.halo.Halo
import app.halo.core.*
import app.halo.island.IslandController
import app.halo.island.MediaInfo
import app.halo.ui.Pics

/** Suit le lecteur actif, quelle que soit l'app (Spotify, YouTube, Boomplay…). */
class MediaSource(private val c: Context, private val listener: ComponentName) {
    private val msm = c.getSystemService(MediaSessionManager::class.java)
    private var ctl: MediaController? = null
    private val all = ArrayList<Pair<MediaController, MediaController.Callback>>()
    private var artFor = ""; private var art: Bitmap? = null; private var accent = 0
    private var started = false
    /** En pause depuis un moment : l'island se libère. */
    private val fade = Runnable { Halo.remove(KEY) }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { attach(it.orEmpty()) }

    fun start() {
        if (started) { publish(); return }
        runCatching { msm.addOnActiveSessionsChangedListener(sessions, listener, Halo.ui); started = true; attach(msm.getActiveSessions(listener)) }
    }

    fun stop() {
        if (started) msm.removeOnActiveSessionsChangedListener(sessions)
        started = false; detach(); Halo.ui.removeCallbacks(fade); Halo.media = null; Halo.remove(KEY); Halo.changed()
    }

    private fun detach() { all.forEach { (m, cb) -> m.unregisterCallback(cb) }; all.clear(); ctl = null }

    private fun attach(list: List<MediaController>) {
        detach()
        for (m in list) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(s: PlaybackState?) = choose()
                override fun onMetadataChanged(md: MediaMetadata?) = choose()
                override fun onSessionDestroyed() = choose()
            }
            m.registerCallback(cb, Halo.ui); all.add(m to cb)
        }
        choose()
    }

    private fun playing(m: MediaController) = m.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }

    private fun choose() {
        ctl = all.map { it.first }.let { l -> l.firstOrNull(::playing) ?: l.firstOrNull { it.sessionToken == ctl?.sessionToken } ?: l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED } }
        publish()
    }

    private fun publish() {
        val m = ctl; val md = m?.metadata; val st = m?.playbackState
        val title = md?.description?.title?.toString().orEmpty()
        if (m == null || st == null || title.isEmpty()) { Halo.media = null; Halo.remove(KEY); Halo.changed(); return }
        val artist = (md!!.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.description.subtitle?.toString()).orEmpty()
        val on = playing(m); val t = m.transportControls
        val id = "$title|$artist|${m.packageName}"
        val source = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val info = MediaInfo(on, md.getLong(MediaMetadata.METADATA_KEY_DURATION), st.position, if (st.lastPositionUpdateTime > 0) st.lastPositionUpdateTime else android.os.SystemClock.elapsedRealtime(), st.playbackSpeed.takeIf { it > 0 } ?: 1f,
            t::seekTo, t::skipToPrevious, { if (on) t.pause() else t.play() }, t::skipToNext)
        fun send() {
            val e = IslandEvent(KEY, Kind.MEDIA, title, artist, m.packageName, accent, art = art, payload = info, open = {
                m.sessionActivity?.let { IslandController.send(c, it) } ?: c.packageManager.getLaunchIntentForPackage(m.packageName)?.let { IslandController.launch(c, it) }
            })
            Halo.media = e; Halo.changed(); Halo.ui.removeCallbacks(fade)
            if (on || Halo.engine.has(KEY)) Halo.post(e)
            if (!on) Halo.ui.postDelayed(fade, 60_000)
        }
        val key = id + (source != null)
        if (key == artFor) { send(); return }
        artFor = key; art = null; accent = 0; send()
        // La pochette est réduite hors du thread d'affichage.
        if (source != null) Halo.io.execute {
            val small = Pics.shrink(source, 200); val col = Pics.accent(small)
            Halo.ui.post { if (artFor == key) { art = small; accent = col; if (ctl === m) publish() } }
        }
    }

    private companion object { const val KEY = "media" }
}
