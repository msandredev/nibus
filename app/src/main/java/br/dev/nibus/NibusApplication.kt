package br.dev.nibus

import android.app.Application
import br.dev.nibus.data.Store
import br.dev.nibus.widget.WidgetUpdater
import br.dev.nibus.work.TransitScheduler

class NibusApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        TransitScheduler.ensurePeriodic(this)
        WidgetUpdater.updateAll(this)
        if (Store(this).autoAlerts) {
            TransitScheduler.refreshNow(this)
        }
    }
}
