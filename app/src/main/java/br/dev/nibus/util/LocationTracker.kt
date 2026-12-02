package br.dev.nibus.util

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper

/**
 * Foreground location tracker based on LocationManager (no Google Play Services
 * dependency). Requests GPS + network updates and sends the first last-known
 * fix immediately so the UI can recalculate walking time without waiting.
 */
class LocationTracker(
    private val context: Context,
    private val onLocation: (Location) -> Unit
) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var started = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onLocation(location)
        }

        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    fun start() {
        if (started || manager == null || !LocationUtils.hasPermission(context)) return
        started = true

        LocationUtils.lastKnown(context)?.let(onLocation)

        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (provider in providers) {
            try {
                if (!manager.isProviderEnabled(provider)) continue
                manager.requestLocationUpdates(
                    provider,
                    20_000L,
                    15f,
                    listener,
                    Looper.getMainLooper()
                )
            } catch (_: SecurityException) {
                // Permission can be revoked while the app is running.
            } catch (_: Exception) {
                // Provider may be unavailable; try the next one.
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            manager?.removeUpdates(listener)
        } catch (_: Exception) {
            // Nothing to do.
        }
    }
}
