package br.dev.nibus.data

data class IndexedDirection(
    val routeId: Int,
    val routeShort: String,
    val routeName: String,
    val dir: Int,
    val headsign: String,
    val tripIds: Set<Long>,
    val stops: List<Stop>
)

data class DestinationCandidate(
    val stopId: Long,
    val name: String,
    val street: String,
    val lat: Double,
    val lon: Double,
    val routes: List<String>,
    val stopIds: List<Long> = listOf(stopId)
) {
    val label: String get() = name.ifBlank { street }
    val subtitle: String
        get() = buildList {
            if (street.isNotBlank() && street != name) add(street)
            add("${routes.size} linha(s)")
        }.joinToString(" · ")
}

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
    val rideMinutes: Int
)
