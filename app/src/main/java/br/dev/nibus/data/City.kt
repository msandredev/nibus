package br.dev.nibus.data

enum class City(
    val key: String,
    val label: String,
    val centerLat: Double,
    val centerLon: Double,
    val realtime: Boolean
) {
    SAO_JOSE(
        key = "sjp",
        label = "São José dos Pinhais",
        centerLat = -25.531,
        centerLon = -49.203,
        realtime = true
    ),
    CURITIBA(
        key = "cwb",
        label = "Curitiba",
        centerLat = -25.4284,
        centerLon = -49.2733,
        realtime = false
    );

    companion object {
        fun fromKey(key: String?): City =
            entries.firstOrNull { it.key == key } ?: SAO_JOSE

        fun nearest(lat: Double, lon: Double): City {
            fun distanceSq(city: City): Double {
                val dLat = lat - city.centerLat
                val dLon = lon - city.centerLon
                return dLat * dLat + dLon * dLon
            }
            return entries.minByOrNull { distanceSq(it) } ?: SAO_JOSE
        }
    }
}
