package br.dev.nibus.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.work.TransitScheduler

class AutoAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        if (intent.action == AutoAlertScheduler.ACTION_DISABLE) {
            store.autoAlerts = false
            AutoAlertScheduler.cancel(context)
            return
        }
        if (!store.autoAlerts) return

        val route = intent.getStringExtra("route").orEmpty()
        val stop = intent.getStringExtra("stop").orEmpty()
        val time = intent.getLongExtra("time", 0L)
        store.lastAutoAlertAt = System.currentTimeMillis()
        val whenText = if (time > 0) " às ${TimeUtils.formatTime(time)}" else ""
        Notifier.showLeave(
            context = context,
            title = "Hora de sair 🚌",
            text = "Linha $route$whenText · $stop.",
            showDisableAction = true
        )
        TransitScheduler.refreshNow(context)
    }
}
