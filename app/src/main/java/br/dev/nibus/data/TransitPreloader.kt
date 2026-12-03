package br.dev.nibus.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Warms both city indexes as soon as the app starts, so typing an address does
 * not trigger a cold download/index build on the critical path.
 */
object TransitPreloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var started = false

    fun preload(context: Context) {
        if (started) return
        started = true
        val appContext = context.applicationContext
        scope.launch {
            for (city in City.entries) {
                runCatching {
                    StopIndexRepository.load(appContext, city)
                }
            }
        }
    }
}
