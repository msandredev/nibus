package br.dev.nibus.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import br.dev.nibus.data.Store
import br.dev.nibus.data.TransitService
import br.dev.nibus.notify.AutoAlertScheduler
import br.dev.nibus.widget.WidgetUpdater

class TransitWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = Store(applicationContext)
        val favorite = store.activeFavorite()?.takeIf { it.city == store.city }
        if (favorite == null) {
            WidgetUpdater.publishEmpty(applicationContext)
            AutoAlertScheduler.cancel(applicationContext)
            return Result.success()
        }

        return try {
            val info = TransitService.load(
                context = applicationContext,
                favorite = favorite,
                walkMin = favorite.walkMin,
                bufferMin = store.bufferMin
            )
            WidgetUpdater.publish(
                context = applicationContext,
                favorite = favorite,
                next = info.featured,
                walkMin = favorite.walkMin,
                bufferMin = store.bufferMin
            )
            val featured = info.featured
            if (store.autoAlerts) {
                val now = System.currentTimeMillis()
                val justAlerted = now - store.lastAutoAlertAt < 2 * 60_000L
                val alertBus = br.dev.nibus.data.NextBus.forAlert(
                    departures = info.departures,
                    walkMin = favorite.walkMin,
                    bufferMin = store.bufferMin,
                    now = now,
                    minLeaveOffsetMs = if (justAlerted) 10_000L else -30_000L
                )
                if (alertBus != null) {
                    AutoAlertScheduler.schedule(
                        context = applicationContext,
                        favorite = favorite,
                        departureTime = alertBus.time,
                        walkMin = favorite.walkMin,
                        bufferMin = store.bufferMin
                    )
                }
            } else {
                AutoAlertScheduler.cancel(applicationContext)
            }
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
