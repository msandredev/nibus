package br.dev.nibus.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class NextBusInfo(
    val featured: Departure?,
    val nextArrival: Departure?,
    val departures: List<Departure>
)

/**
 * Shared by the background worker and the widget so they see the same
 * "next bus you can still catch" logic used by the app.
 */
object TransitService {
    suspend fun load(
        context: Context,
        favorite: Favorite,
        walkMin: Int,
        bufferMin: Int
    ): NextBusInfo = withContext(Dispatchers.IO) {
        val city = City.fromKey(favorite.city)
        val directions = TransitApi.directions(context, city, favorite.routeId)
        val direction = directions.firstOrNull { it.dir == favorite.direction }
        val all = TransitApi.departures(
            context = context,
            city = city,
            stopId = favorite.stopId,
            routeId = favorite.routeId,
            routeShortName = favorite.routeShort
        )
        val filtered = if (direction != null && direction.tripIds.isNotEmpty()) {
            all.filter { it.tripId in direction.tripIds }
        } else {
            all
        }
        val now = System.currentTimeMillis()
        val future = filtered.filter { it.time > now - 45_000 }.take(12)
        NextBusInfo(
            featured = NextBus.featured(future, walkMin, bufferMin, now),
            nextArrival = future.firstOrNull(),
            departures = future
        )
    }
}
