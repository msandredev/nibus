package br.dev.nibus.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils

object AutoAlertScheduler {
    private const val REQUEST_CODE = 8801
    const val ACTION_DISABLE = "br.dev.nibus.notify.AUTO_ALERT_DISABLE"

    /**
     * Schedules a notification at the leave time for the next catchable bus.
     * Only runs between 05:00 and 22:59 to avoid waking the user at night.
     */
    fun schedule(
        context: Context,
        favorite: Favorite,
        departureTime: Long,
        walkMin: Int,
        bufferMin: Int
    ): Long? {
        val store = Store(context)
        if (!store.autoAlerts) return null
        val leaveAt = departureTime - (walkMin + bufferMin) * 60_000L
        val now = System.currentTimeMillis()
        if (leaveAt <= now + 5_000L) return null
        if (TimeUtils.hourOfDay(leaveAt) !in 5..22) return null

        val manager = context.getSystemService(AlarmManager::class.java) ?: return null
        val intent = Intent(context, AutoAlertReceiver::class.java).apply {
            putExtra("route", favorite.routeShort)
            putExtra("stop", favorite.stopLabel)
            putExtra("time", departureTime)
            putExtra("walk", walkMin)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            manager.canScheduleExactAlarms()
        if (canExact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, leaveAt, pending)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, leaveAt, pending)
        }
        return leaveAt
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, AutoAlertReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.cancel(pending)
    }
}
