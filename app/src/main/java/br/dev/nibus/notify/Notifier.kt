package br.dev.nibus.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.dev.nibus.MainActivity
import br.dev.nibus.R
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.TimeUtils
import kotlin.math.max

object Notifier {
    const val CHANNEL_ID = "hora_de_sair"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Hora de sair",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Aviso para você não perder o ônibus"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showLeave(
        context: Context,
        title: String,
        text: String,
        showDisableAction: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            9001,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(open)

        if (showDisableAction) {
            val disableIntent = Intent(context, AutoAlertReceiver::class.java).apply {
                action = AutoAlertScheduler.ACTION_DISABLE
            }
            val disable = PendingIntent.getBroadcast(
                context,
                9002,
                disableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Desativar avisos", disable)
        }

        context.getSystemService(NotificationManager::class.java)
            .notify((System.currentTimeMillis() % 100000).toInt(), builder.build())
    }
}

class LeaveAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val route = intent.getStringExtra("route").orEmpty()
        val stop = intent.getStringExtra("stop").orEmpty()
        val time = intent.getLongExtra("time", 0L)
        val whenText = if (time > 0) " às ${TimeUtils.formatTime(time)}" else ""
        Notifier.showLeave(
            context,
            "Hora de sair 🚌",
            "Linha $route$whenText · $stop. Vai perder esse não!"
        )
    }
}

object LeaveAlarm {
    fun schedule(
        context: Context,
        favorite: Favorite,
        departureTime: Long,
        walkMin: Int,
        bufferMin: Int
    ): Long {
        val leaveAt = max(
            System.currentTimeMillis() + 5_000,
            departureTime - (walkMin + bufferMin) * 60_000L
        )
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, LeaveAlarmReceiver::class.java).apply {
            putExtra("route", favorite.routeShort)
            putExtra("stop", favorite.stopLabel)
            putExtra("time", departureTime)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            favorite.id.hashCode(),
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

    fun cancel(context: Context, favorite: Favorite) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, LeaveAlarmReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            favorite.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.cancel(pending)
    }
}
