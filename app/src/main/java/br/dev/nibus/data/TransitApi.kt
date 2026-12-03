package br.dev.nibus.data

import android.content.Context

/**
 * Single entry point for the city providers. São José dos Pinhais uses the
 * Bus2/Mobilibus live API; Curitiba uses the public URBS GTFS timetable.
 */
object TransitApi {
    suspend fun routes(context: Context, city: City): List<BusRoute> = when (city) {
        City.SAO_JOSE -> MobilibusApi.routes()
        City.CURITIBA -> CuritibaGtfs.routes(context)
    }

    suspend fun directions(
        context: Context,
        city: City,
        routeId: Int
    ): List<RouteDirection> = when (city) {
        City.SAO_JOSE -> MobilibusApi.directions(routeId)
        City.CURITIBA -> CuritibaGtfs.directions(context, routeId)
    }

    suspend fun vehicles(
        context: Context,
        city: City,
        routeShortName: String
    ): List<Vehicle> = when (city) {
        City.SAO_JOSE -> MobilibusApi.vehicles(routeShortName)
        City.CURITIBA -> CuritibaGtfs.vehicles(context, routeShortName)
    }

    suspend fun allVehicles(
        context: Context,
        city: City,
        routes: List<BusRoute>
    ): List<Vehicle> = when (city) {
        City.SAO_JOSE -> MobilibusApi.allVehicles(routes)
        City.CURITIBA -> CuritibaGtfs.allVehicles(context)
    }

    suspend fun departures(
        context: Context,
        city: City,
        stopId: Long,
        routeId: Int,
        routeShortName: String,
        after: Long = System.currentTimeMillis()
    ): List<Departure> = when (city) {
        City.SAO_JOSE -> if (
            kotlin.math.abs(after - System.currentTimeMillis()) > 120_000L
        ) {
            MobilibusApi.scheduledDepartures(routeId, stopId, after)
        } else {
            MobilibusApi.departures(stopId, routeId, routeShortName)
                .filter { it.time >= after - 45_000L }
        }
        City.CURITIBA -> CuritibaGtfs.departures(
            context,
            stopId,
            routeId,
            routeShortName,
            after
        )
    }
}
