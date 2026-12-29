package app.halo.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import app.halo.Halo
import java.io.File

/** Photo choisie par l'utilisateur, recopiée à la taille de l'écran dans l'espace privé de l'app. */
object Photos {
    private var small: Bitmap? = null
    private var tried = false
    var version = 0; private set
    fun file(c: Context) = File(c.filesDir, "photo.jpg")

    fun save(c: Context, uri: Uri, done: (Boolean) -> Unit) {
        val app = c.applicationContext
        Halo.io.execute {
            val ok = runCatching {
                val m = app.resources.displayMetrics; val side = maxOf(m.widthPixels, m.heightPixels) * 1.12f
                val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = side / maxOf(info.size.width, info.size.height)
                    if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                }
                val tmp = File(app.filesDir, "photo.tmp")
                tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                tmp.renameTo(file(app))
            }.getOrDefault(false)
            Halo.ui.post { if (ok) { small = null; tried = false; version++; Halo.changed() }; done(ok) }
        }
    }

    fun full(c: Context): Bitmap? = runCatching { file(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()

    fun thumb(c: Context): Bitmap? {
        if (small == null && !tried) { tried = true; small = runCatching { file(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull() }
        return small
    }
}
