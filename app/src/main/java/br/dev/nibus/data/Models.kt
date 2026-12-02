package br.dev.nibus.data

data class BusRoute(
    val id: Int,
    val shortName: String,
    val longName: String,
    val category: String,
    val color: String?,
    val textColor: String?
) {
    val displayName: String get() = longName.ifBlank { shortName }
    val categoryLabel: String
        get() = when {
            category.contains("CIRCULAR", true) -> "Circular"
            category.contains("ALIMENT", true) -> "Alimentadora"
            category.contains("METROP", true) -> "Metropolitana"
            category.contains("URBAN", true) -> "Urbana"
            category.contains("CONVENC", true) -> "Convencional"
            category.isBlank() -> "Linha"
            else -> "Linha"
        }
}

data class Stop(
    val id: Long,
    val name: String,
    val street: String,
    val number: String,
    val lat: Double,
    val lon: Double,
    val seq: Int,
    val scheduled: String
) {
    val title: String get() = name.ifBlank { street.ifBlank { "Parada $seq" } }
    val subtitle: String
        get() = listOf(street, number)
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Parada $seq" }
}

data class RouteDirection(
    val dir: Int,
    val headsign: String,
    val stops: List<Stop>,
    val shape: String?,
    val tripIds: Set<Long>
)

data class Vehicle(
    val id: String,
    val lat: Double,
    val lon: Double,
    val bearing: Float,
    val tripId: Long,
    val seq: Int?,
    val delay: Int?,
    val label: String?,
    val updatedAt: Long,
    val line: String? = null
)

data class Departure(
    val id: String,
    val tripId: Long,
    val time: Long,
    val scheduledTime: Long?,
    val stopSequence: Int,
    val vehicleId: String?,
    val live: Boolean
)

data class Favorite(
    val id: String,
    val routeId: Int,
    val routeShort: String,
    val routeName: String,
    val direction: Int,
    val headsign: String,
    val stopId: Long,
    val stopName: String,
    val stopStreet: String,
    val stopLat: Double,
    val stopLon: Double,
    val walkMin: Int,
    val destinationName: String = "",
    val city: String = City.SAO_JOSE.key,
    val routeColor: String = "",
    val routeTextColor: String = ""
) {
    val routeLabel: String get() = "$routeShort · $routeName"
    val stopLabel: String get() = stopName.ifBlank { stopStreet }
}
