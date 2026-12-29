package app.halo.wallpaper

import android.content.*
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import app.halo.Halo
import app.halo.Prefs

class HaloWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Scene()

    private inner class Scene : Engine(), Choreographer.FrameCallback {
        private val scene = PhotoScene(this@HaloWallpaper); private var start = 0L; private var shift = 0f; private var queued = false; private var lastDraw = 0L; private var ready = false
        private val changed: () -> Unit = { if (isVisible) wake() }
        private val present = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (isVisible && SystemClock.uptimeMillis() - start > 2500) wake() } }

        override fun onCreate(h: SurfaceHolder) { super.onCreate(h); setOffsetNotificationsEnabled(true); Halo.watch(changed); registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT)) }
        override fun onDestroy() { stop(); Halo.unwatch(changed); runCatching { unregisterReceiver(present) }; super.onDestroy() }
        override fun onVisibilityChanged(v: Boolean) { if (v) wake() else stop() }
        override fun onSurfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { super.onSurfaceChanged(h, f, w, hh); ready = true; frame() }
        override fun onSurfaceDestroyed(h: SurfaceHolder) { ready = false; stop(); super.onSurfaceDestroyed(h) }
        override fun onOffsetsChanged(x: Float, y: Float, sx: Float, sy: Float, px: Int, py: Int) { val s = 0.5f - x; if (kotlin.math.abs(s - shift) > 0.002f) { shift = s; post() } }

        private fun calm() = getSystemService(PowerManager::class.java).isPowerSaveMode || Halo.thermal >= 2
        private fun wake() { scene.load(); start = if (calm()) SystemClock.uptimeMillis() - 60_000 else SystemClock.uptimeMillis(); post() }
        private fun post() { if (!queued && ready) { queued = true; Choreographer.getInstance().postFrameCallback(this) } }
        private fun stop() { queued = false; Choreographer.getInstance().removeFrameCallback(this) }

        override fun doFrame(ns: Long) {
            queued = false; val now = SystemClock.uptimeMillis(); val style = Prefs.wallStyle
            if (now - lastDraw >= scene.frameMs(style) - 4) { lastDraw = now; frame() }
            if (isVisible && (now - start) / 1000f < scene.duration(style)) post()
        }

        private fun frame() {
            if (!ready) return; scene.load(); val h = surfaceHolder
            val c = runCatching { h.lockHardwareCanvas() }.getOrNull() ?: return
            try { scene.draw(c, c.width.toFloat(), c.height.toFloat(), (SystemClock.uptimeMillis() - start) / 1000f, shift, Prefs.wallStyle) } finally { runCatching { h.unlockCanvasAndPost(c) } }
        }
    }
}
