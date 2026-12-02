package br.dev.nibus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import br.dev.nibus.MainActivity
import br.dev.nibus.R
import br.dev.nibus.data.Store
import br.dev.nibus.ui.Lime
import br.dev.nibus.ui.parseHexColor
import androidx.compose.ui.graphics.toArgb
import br.dev.nibus.work.TransitScheduler

class NibusWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val snapshot = WidgetSnapshot.fromJson(Store(context).widgetSnapshot())
        val rendered = WidgetUpdater.renderText(snapshot)
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildViews(context, rendered))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            TransitScheduler.refreshNow(context)
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, NibusWidgetProvider::class.java)
            )
            val snapshot = WidgetSnapshot.fromJson(Store(context).widgetSnapshot())
            val rendered = WidgetUpdater.renderText(snapshot).copy(updated = "Atualizando…")
            ids.forEach { id ->
                manager.updateAppWidget(id, buildViews(context, rendered))
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "br.dev.nibus.widget.REFRESH"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, NibusWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val snapshot = WidgetSnapshot.fromJson(Store(context).widgetSnapshot())
            val rendered = WidgetUpdater.renderText(snapshot)
            ids.forEach { id ->
                manager.updateAppWidget(id, buildViews(context, rendered))
            }
        }

        private fun buildViews(
            context: Context,
            rendered: WidgetUpdater.Rendered
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_nibus)
            val hasData = rendered.line.isNotBlank()
            val routeColor = parseHexColor(rendered.routeColor) ?: Lime
            views.setInt(R.id.widget_color_bar, "setBackgroundColor", routeColor.toArgb())
            views.setTextViewText(R.id.widget_line, rendered.line)
            views.setViewVisibility(
                R.id.widget_line,
                if (hasData) View.VISIBLE else View.GONE
            )
            views.setViewVisibility(
                R.id.widget_live,
                if (hasData) View.VISIBLE else View.GONE
            )
            views.setTextViewText(
                R.id.widget_live,
                if (rendered.live) "AO VIVO" else "PREVISÃO"
            )
            views.setTextColor(
                R.id.widget_live,
                if (rendered.live) 0xFF55E6A1.toInt() else 0xFF8FA79B.toInt()
            )
            views.setTextViewText(R.id.widget_stop, rendered.stop)
            views.setTextViewText(R.id.widget_next_time, rendered.nextTime)
            views.setTextViewText(R.id.widget_leave_time, rendered.leaveTime)
            views.setTextViewText(R.id.widget_updated, rendered.updated)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val open = PendingIntent.getActivity(
                context,
                700,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)

            val refreshIntent = Intent(context, NibusWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refresh = PendingIntent.getBroadcast(
                context,
                701,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh, refresh)
            return views
        }
    }
}
