package com.ejl191.weather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.ejl191.weather.MainActivity
import com.ejl191.weather.R
import com.ejl191.weather.WeatherApp
import com.ejl191.weather.core.Units

class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { redraw(context, manager, it) }
        RefreshWorker.now(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        redraw(context, manager, id)

    override fun onDeleted(context: Context, ids: IntArray) {
        val store = (context.applicationContext as WeatherApp).store
        ids.forEach(store::removeWidget)
    }

    companion object {
        fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, WeatherWidget::class.java))

        fun redrawAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { redraw(context, manager, it) }
        }

        fun redraw(context: Context, manager: AppWidgetManager, id: Int) {
            val store = (context.applicationContext as WeatherApp).store
            val config = store.widget(id)
            val units = Units(store.saved.value.units)
            val report = (config.place ?: store.saved.value.here)?.let(store::report)
            val renderer = WidgetRenderer(context)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val o = manager.getAppWidgetOptions(id)
            // Two bitmaps travel in one update, so cap the density to stay inside the system's limit.
            val scale = context.resources.displayMetrics.density.coerceAtMost(3f)
            fun views(widthKey: String, heightKey: String): RemoteViews {
                val w = o.getInt(widthKey).takeIf { it > 0 } ?: 320
                val h = o.getInt(heightKey).takeIf { it > 0 } ?: 160
                return RemoteViews(context.packageName, R.layout.widget).apply {
                    setImageViewBitmap(R.id.art, renderer.render(report, config, units, w.toFloat(), h.toFloat(), scale))
                    setContentDescription(R.id.art, WidgetRenderer.describe(report, units))
                    setOnClickPendingIntent(R.id.art, open)
                }
            }
            val portrait = views(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val landscape = views(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            manager.updateAppWidget(id, RemoteViews(landscape, portrait))
        }
    }
}
