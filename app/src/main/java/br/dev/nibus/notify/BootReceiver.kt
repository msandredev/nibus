package br.dev.nibus.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import br.dev.nibus.data.Store
import br.dev.nibus.widget.WidgetUpdater
import br.dev.nibus.work.TransitScheduler

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        TransitScheduler.ensurePeriodic(context)
        WidgetUpdater.updateAll(context)
        if (Store(context).autoAlerts) {
            TransitScheduler.refreshNow(context)
        }
    }
}
