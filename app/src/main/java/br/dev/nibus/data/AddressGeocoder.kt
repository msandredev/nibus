package br.dev.nibus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.concurrent.TimeUnit

data class AddressResult(
    val displayName: String,
    val shortName: String,
    val lat: Double,
    val lon: Double,
    val cityName: String?,
    val name: String? = null
)

/**
 * Free-text address search using OpenStreetMap's Nominatim. The query is
 * bounded to the Curitiba metropolitan area and cached/rate-limited to respect
 * the public usage policy.
 */
object AddressGeocoder {
    private val client = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val mutex = Mutex()
    private var lastRequestAt = 0L
    private val cache = object : LinkedHashMap<String, List<AddressResult>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AddressResult>>?): Boolean =
            size > 30
    }

    suspend fun search(query: String): List<AddressResult> = withContext(Dispatchers.IO) {
        val normalized = query.trim()
        if (normalized.length < 3) return@withContext emptyList()
        cache[normalized]?.let { return@withContext it }

        mutex.withLock {
            val since = System.currentTimeMillis() - lastRequestAt
            if (since in 1..1_000) {
                kotlinx.coroutines.delay(1_000 - since)
            }
            lastRequestAt = System.currentTimeMillis()
            val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", normalized)
                .addQueryParameter("format", "jsonv2")
                .addQueryParameter("addressdetails", "1")
                .addQueryParameter("limit", "8")
                .addQueryParameter("namedetails", "1")
                .addQueryParameter("countrycodes", "br")
                .addQueryParameter("viewbox", "-49.75,-25.95,-48.75,-25.15")
                .addQueryParameter("bounded", "1")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Nibus/0.4 (Android; github.com/msandredev/nibus)")
                .header("Accept-Language", "pt-BR,pt")
                .build()

            val results = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    val body = response.body?.string().orEmpty()
                    val array = JSONArray(body)
                    buildList {
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            val lat = item.optString("lat").toDoubleOrNull() ?: continue
                            val lon = item.optString("lon").toDoubleOrNull() ?: continue
                            val display = item.optString("display_name").trim()
                            val address = item.optJSONObject("address")
                            val cityName = listOf(
                                address?.optString("city"),
                                address?.optString("town"),
                                address?.optString("municipality"),
                                address?.optString("county")
                            ).firstOrNull { !it.isNullOrBlank() }
                            val named = item.optJSONObject("namedetails")
                            val name = item.optString("name").trim()
                                .ifBlank { named?.optString("name").orEmpty().trim() }
                                .ifBlank { null }
                            val road = address?.optString("road").orEmpty().trim()
                            val houseNumber = address?.optString("house_number").orEmpty().trim()
                            // A house-number result usually has no 'name'. Show the
                            // street plus number instead of just "308".
                            val short = name
                                ?: road.takeIf { it.isNotBlank() }?.let { streetName ->
                                    if (houseNumber.isNotBlank()) {
                                        "$streetName, $houseNumber"
                                    } else {
                                        streetName
                                    }
                                }
                                ?: display.substringBefore(',').trim()
                            add(
                                AddressResult(
                                    displayName = display,
                                    shortName = short,
                                    lat = lat,
                                    lon = lon,
                                    cityName = cityName,
                                    name = name
                                )
                            )
                        }
                    }
                }
            }.getOrElse { emptyList() }

            cache[normalized] = results
            results
        }
    }

    fun detectCity(result: AddressResult): City {
        fun normalize(value: String): String =
            Normalizer.normalize(value, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase()
        val city = normalize(result.cityName.orEmpty())
        val text = normalize(result.displayName)
        return when {
            city.contains("sao jose") -> City.SAO_JOSE
            city.contains("curitiba") -> City.CURITIBA
            text.contains("sao jose") -> City.SAO_JOSE
            text.contains("curitiba") -> City.CURITIBA
            else -> City.nearest(result.lat, result.lon)
        }
    }
}
