package br.dev.nibus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Street-level walking geometry. Uses the public OSM.de foot router and falls
 * back to a straight line when the service is unavailable. Results are cached
 * in memory so repeated route previews do not hit the service again.
 */
object WalkingRouter {
    private val client = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val cache = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, List<Pair<Double, Double>>>(24, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, List<Pair<Double, Double>>>?
            ): Boolean = size > 24
        }
    )

    suspend fun route(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double
    ): List<Pair<Double, Double>> = withContext(Dispatchers.IO) {
        val key = String.format(
            java.util.Locale.US,
            "%.5f,%.5f;%.5f,%.5f",
            fromLat, fromLon, toLat, toLon
        )
        cache[key]?.let { return@withContext it }
        val fallback = listOf(fromLat to fromLon, toLat to toLon)
        val result = runCatching {
            val url = "https://routing.openstreetmap.de/routed-foot/route/v1/driving/" +
                "$fromLon,$fromLat;$toLon,$toLat?overview=full&geometries=geojson"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Nibus/0.16 (Android; github.com/msandredev/nibus)")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching fallback
                val root = JSONObject(response.body?.string().orEmpty())
                val routes = root.optJSONArray("routes") ?: return@runCatching fallback
                val geometry = routes.optJSONObject(0)
                    ?.optJSONObject("geometry")
                    ?.optJSONArray("coordinates")
                    ?: return@runCatching fallback
                val points = buildList {
                    for (i in 0 until geometry.length()) {
                        val pair = geometry.optJSONArray(i) ?: continue
                        val lon = pair.optDouble(0, Double.NaN)
                        val lat = pair.optDouble(1, Double.NaN)
                        if (lat.isNaN() || lon.isNaN()) continue
                        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                        add(lat to lon)
                    }
                }
                points.takeIf { it.size >= 2 } ?: fallback
            }
        }.getOrDefault(fallback)
        cache[key] = result
        result
    }
}
