package app.halo.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Bundle
import android.widget.RemoteViews
import app.halo.R
import app.halo.core.WidgetType
import app.halo.home.WidgetPainter
import app.halo.ui.MainActivity

/** Les widgets Halo dans n'importe quel écran d'accueil, One UI et HiOS compris. */
abstract class HaloWidget(private val type: WidgetType) : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = ids.forEach { runCatching { draw(c, m, it) } }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) { runCatching { draw(c, m, id) } }

    private fun draw(c: Context, m: AppWidgetManager, id: Int) {
        val o = m.getAppWidgetOptions(id); val d = c.resources.displayMetrics.density.coerceAtMost(3f)
        val w = (o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).coerceIn(80, 400) * d).toInt(); val h = (o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160).coerceIn(80, 400) * d).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val side = minOf(w, h).toFloat()
        val box = if (type.w == type.h) RectF((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2) else RectF(0f, 0f, w.toFloat(), h.toFloat())
        WidgetPainter(c).draw(Canvas(b), type, box)
        val v = RemoteViews(c.packageName, R.layout.widget_image); v.setImageViewBitmap(R.id.image, b); v.setContentDescription(R.id.image, type.label)
        v.setOnClickPendingIntent(R.id.image, PendingIntent.getActivity(c, type.ordinal, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)); m.updateAppWidget(id, v)
    }
}

class BatteryWidget : HaloWidget(WidgetType.BATTERY)
class CalendarWidget : HaloWidget(WidgetType.CALENDAR)
class PhotoWidget : HaloWidget(WidgetType.PHOTO)

/** L'heure est tenue par Android lui-même : aucun réveil de l'app. */
class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = m.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.widget_clock))
}

object WidgetRefresh {
    private fun poke(c: Context, k: Class<out HaloWidget>) {
        val m = AppWidgetManager.getInstance(c) ?: return; val ids = m.getAppWidgetIds(ComponentName(c, k)); if (ids.isEmpty()) return
        c.sendBroadcast(Intent(c, k).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }
    fun battery(c: Context) { runCatching { poke(c, BatteryWidget::class.java) } }
    fun all(c: Context) { runCatching { listOf(BatteryWidget::class.java, CalendarWidget::class.java, PhotoWidget::class.java).forEach { poke(c, it) } } }
}
