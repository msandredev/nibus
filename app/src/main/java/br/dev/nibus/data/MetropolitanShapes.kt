package br.dev.nibus.data

/**
 * Shapes of the AMEP metropolitan lines are not in the URBS GTFS. The Bus2
 * project used by the SJP feed also carries trips for lines such as E21/E11,
 * so its public trip DTO is used to recover those polylines.
 */
object MetropolitanShapes {
    private var cache: Map<String, String>? = null

    private val wanted: Set<String>
        get() = MetropolitanBridge.lines.map { it.shortName }.toSet()

    suspend fun all(): Map<String, String> {
        cache?.let { return it }
        val raw = runCatching {
            MobilibusApi.metropolitanShapes(wanted)
        }.getOrDefault(emptyMap())
        val filtered = raw.filterKeys { it in wanted }
        cache = filtered
        return filtered
    }

    suspend fun shape(routeShort: String): String? = all()[routeShort]
}
