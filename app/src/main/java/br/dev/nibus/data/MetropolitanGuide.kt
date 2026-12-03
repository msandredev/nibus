package br.dev.nibus.data

import br.dev.nibus.util.LocationUtils

/**
 * Directions and stop lists for the AMEP lines, recovered from Bus2's
 * metropolitan project (661), which publishes the Metrocard network.
 */
object MetropolitanGuide {
    private val cache = mutableMapOf<String, List<RouteDirection>>()

    suspend fun directions(routeShort: String): List<RouteDirection> {
        cache[routeShort]?.let { return it }
        val dirs = runCatching {
            MobilibusApi.metropolitanDirections(routeShort)
        }.getOrDefault(emptyList())
        cache[routeShort] = dirs
        return dirs
    }

    suspend fun best(
        routeShort: String,
        from: Stop,
        to: Stop
    ): RouteDirection? {
        val dirs = directions(routeShort)
        return dirs.minByOrNull { dir ->
            val first = dir.stops.firstOrNull()
            val last = dir.stops.lastOrNull()
            val startDistance = if (first != null) {
                LocationUtils.distanceMeters(first.lat, first.lon, from.lat, from.lon)
            } else {
                Float.MAX_VALUE
            }
            val endDistance = if (last != null) {
                LocationUtils.distanceMeters(last.lat, last.lon, to.lat, to.lon)
            } else {
                Float.MAX_VALUE
            }
            startDistance + endDistance
        }?.takeIf { it.stops.size >= 2 }
    }

    fun slice(
        direction: RouteDirection,
        from: Stop,
        to: Stop
    ): List<Stop> {
        val fromIndex = direction.stops.minByOrNull {
            LocationUtils.distanceMeters(it.lat, it.lon, from.lat, from.lon)
        }?.let { direction.stops.indexOf(it) } ?: -1
        val toIndex = direction.stops.minByOrNull {
            LocationUtils.distanceMeters(it.lat, it.lon, to.lat, to.lon)
        }?.let { direction.stops.indexOf(it) } ?: -1
        return if (fromIndex >= 0 && toIndex > fromIndex) {
            direction.stops.subList(fromIndex, toIndex + 1)
        } else {
            listOf(from, to)
        }
    }
}
