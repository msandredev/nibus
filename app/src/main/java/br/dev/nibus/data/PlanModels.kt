package br.dev.nibus.data

data class IndexedDirection(
    val routeId: Int,
    val routeShort: String,
    val routeName: String,
    val dir: Int,
    val headsign: String,
    val tripIds: Set<Long>,
    val stops: List<Stop>,
    val routeColor: String = "",
    val routeTextColor: String = "",
    val city: City = City.SAO_JOSE,
    val shape: String? = null
)

data class NearbyStopInfo(
    val stop: Stop,
    val distanceMeters: Float,
    val walkMin: Int,
    val routes: List<String>
)

data class DestinationCandidate(
    val stopId: Long,
    val name: String,
    val street: String,
    val lat: Double,
    val lon: Double,
    val routes: List<String>,
    val stopIds: List<Long> = listOf(stopId),
    val city: City = City.SAO_JOSE,
    val nearbyStops: List<NearbyStopInfo> = emptyList()
) {
    val label: String get() = name.ifBlank { street }
    val subtitle: String
        get() = buildList {
            add(city.label)
            if (street.isNotBlank() && street != name) add(street)
            add("${routes.size} linha(s)")
        }.joinToString(" · ")
}

data class PlanLeg(
    val routeId: Int,
    val routeShort: String,
    val routeName: String,
    val direction: Int,
    val headsign: String,
    val fromStop: Stop,
    val toStop: Stop,
    val departure: Long,
    val rideMinutes: Int,
    val live: Boolean,
    val vehicleId: String? = null,
    val routeColor: String = "",
    val routeTextColor: String = "",
    val metropolitan: Boolean = false
)

data class PlanMapLeg(
    val routeShort: String,
    val routeName: String = "",
    val color: String,
    val textColor: String,
    val points: List<Pair<Double, Double>>,
    val shape: String? = null,
    val stops: List<Stop> = emptyList()
)

data class PlanOption(
    val routeId: Int,
    val routeShort: String,
    val routeName: String,
    val direction: Int,
    val headsign: String,
    val originStop: Stop,
    val destinationStop: Stop,
    val distanceMeters: Float,
    val walkMin: Int,
    val nextTime: Long?,
    val leaveAt: Long?,
    val live: Boolean,
    val rideMinutes: Int,
    val vehicleId: String? = null,
    val city: City = City.SAO_JOSE,
    val routeColor: String = "",
    val routeTextColor: String = "",
    val secondLeg: PlanLeg? = null,
    val transferName: String? = null,
    val transferWalkMin: Int = 0,
    val transferDistanceMeters: Float? = null,
    val thirdLeg: PlanLeg? = null,
    val transferName2: String? = null,
    val transferWalkMin2: Int = 0,
    val transferDistanceMeters2: Float? = null,
    val arrivalTime: Long? = null,
    val destinationWalkMin: Int = 0,
    val destinationDistanceMeters: Float = 0f,
    val mapLegs: List<PlanMapLeg> = emptyList()
)
