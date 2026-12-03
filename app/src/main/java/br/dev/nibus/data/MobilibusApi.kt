package br.dev.nibus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class ApiException(message: String) : Exception(message)

object MobilibusApi {
    private const val BASE = "https://painel.mobilibus.com/public/"
    const val PROJECT_ID = 898

    private val client = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val timetableCache = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<Int, JSONArray>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<Int, JSONArray>?
            ): Boolean = size > 8
        }
    )

    private suspend fun post(endpoint: String, payload: JSONObject): JSONArray =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("data", Envelope.encrypt(payload.toString()))
            val request = Request.Builder()
                .url(BASE + endpoint)
                .header("x-envelope", "gzip")
                .header("user-agent", "Nibus/1.0 (Android)")
                .post(body.toString().toRequestBody(jsonType))
                .build()

            val response = try {
                client.newCall(request).execute()
            } catch (_: UnknownHostException) {
                throw ApiException("Sem conexão com o serviço. Verifique sua internet.")
            } catch (_: IOException) {
                throw ApiException("Falha de conexão. Tente novamente.")
            }
            response.use { result ->
                val raw = result.body?.string().orEmpty()
                if (!result.isSuccessful) {
                    throw ApiException("Serviço indisponível (${result.code})")
                }
                val json = try {
                    JSONObject(raw)
                } catch (_: Exception) {
                    throw ApiException("Resposta inesperada do serviço")
                }
                if (json.has("status") && json.optString("status") == "error") {
                    throw ApiException(json.optString("error", "Erro no serviço"))
                }
                val data = json.optString("data", "")
                if (data.isBlank()) throw ApiException("Sem dados do serviço")
                val plain = try {
                    Envelope.decrypt(data, json.optString("enc") == "gzip")
                } catch (_: Exception) {
                    throw ApiException("Não foi possível ler os dados")
                }
                try {
                    JSONArray(plain)
                } catch (_: Exception) {
                    throw ApiException("Formato de dados desconhecido")
                }
            }
        }

    suspend fun routes(): List<BusRoute> {
        val arr = post("get-routes", JSONObject().put("projectId", PROJECT_ID))
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val short = o.safeString("rsn")
                if (short.isBlank()) continue
                add(
                    BusRoute(
                        id = o.safeInt("rid"),
                        shortName = short,
                        longName = o.safeString("rln"),
                        category = o.safeString("cl"),
                        color = o.safeString("rc").ifBlank { null },
                        textColor = o.safeString("rtc").ifBlank { null }
                    )
                )
            }
        }.distinctBy { it.id }.sortedBy { it.shortName.padStart(5, '0') }
    }

    suspend fun directions(routeId: Int): List<RouteDirection> {
        val arr = post(
            "get-timetable",
            JSONObject()
                .put("routeId", routeId)
                .put("date", JSONObject.NULL)
                .put("serviceIds", JSONObject.NULL)
        )
        timetableCache[routeId] = arr
        val trips = buildList {
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
        }
        if (trips.isEmpty()) throw ApiException("Sem horários para esta linha")

        return trips.groupBy { it.safeInt("dir") }
            .map { (dir, group) ->
                val rep = group.maxByOrNull { it.optJSONArray("stops")?.length() ?: 0 } ?: group.first()
                val stopsArr = rep.optJSONArray("stops") ?: JSONArray()
                val stops = buildList {
                    for (i in 0 until stopsArr.length()) {
                        val s = stopsArr.optJSONObject(i) ?: continue
                        val lat = s.safeDouble("lat") ?: continue
                        val lon = s.safeDouble("lon") ?: continue
                        add(
                            Stop(
                                id = s.safeLong("sid"),
                                name = s.safeString("sn"),
                                street = s.safeString("st"),
                                number = s.safeString("stn"),
                                lat = lat,
                                lon = lon,
                                seq = s.safeInt("seq", i + 1),
                                scheduled = s.safeString("dt")
                            )
                        )
                    }
                }.distinctBy { it.id }.sortedBy { it.seq }

                val headsign = rep.safeString("th")
                    .ifBlank { rep.safeString("ths") }
                    .ifBlank { "Direção ${dir + 1}" }

                RouteDirection(
                    dir = dir,
                    headsign = headsign,
                    stops = stops,
                    shape = rep.safeString("sp").ifBlank { null },
                    tripIds = group.mapNotNull { it.safeLongOrNull("tid") }.toSet()
                )
            }
            .filter { it.stops.isNotEmpty() }
            .sortedBy { it.dir }
    }

    suspend fun vehicles(routeShortName: String): List<Vehicle> {
        val arr = post(
            "get-route-vehicles",
            JSONObject()
                .put("projectId", PROJECT_ID)
                .put("route", routeShortName)
        )
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lat = o.safeDouble("lat") ?: continue
                val lon = o.safeDouble("lon") ?: continue
                val id = o.safeString("vid")
                if (id.isBlank()) continue
                val updated = TimeUtils.parseIsoApi(o.safeString("pt")) ?: System.currentTimeMillis()
                add(
                    Vehicle(
                        id = id,
                        lat = lat,
                        lon = lon,
                        bearing = o.safeDouble("dir")?.toFloat() ?: 0f,
                        tripId = o.safeLong("tid"),
                        seq = o.safeIntOrNull("seq"),
                        delay = o.safeIntOrNull("dl"),
                        label = o.safeString("vl").ifBlank { null },
                        updatedAt = updated
                    )
                )
            }
        }.distinctBy { it.id }
    }

    suspend fun allVehicles(routes: List<BusRoute>): List<Vehicle> {
        val arr = post(
            "get-last-positions",
            JSONObject()
                .put("project_id", PROJECT_ID)
                .put("prefixoInicial", JSONObject.NULL)
                .put("prefixoFinal", JSONObject.NULL)
        )
        val byId = routes.associateBy { it.id }
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lat = o.safeDouble("lat") ?: continue
                val lon = o.safeDouble("lon") ?: continue
                val id = o.safeString("vid")
                if (id.isBlank()) continue
                val line = o.safeString("rid").takeUnless { it.isBlank() || it == "0" }
                    ?: o.safeString("rsn").ifBlank {
                        o.safeIntOrNull("rid")?.let { byId[it]?.shortName }.orEmpty()
                    }.ifBlank { null }
                if (line == null) continue
                val updated = o.safeLongOrNull("pt")?.takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                add(
                    Vehicle(
                        id = id,
                        lat = lat,
                        lon = lon,
                        bearing = o.safeDouble("dir")?.toFloat() ?: 0f,
                        tripId = o.safeLong("tid"),
                        seq = o.safeIntOrNull("seq"),
                        delay = o.safeIntOrNull("dl"),
                        label = o.safeString("lb").takeIf { it.length in 1..12 }
                            ?: o.safeString("vid").ifBlank { null },
                        updatedAt = updated,
                        line = line
                    )
                )
            }
        }.distinctBy { it.id }
    }

    suspend fun metropolitanShapes(wanted: Set<String>): Map<String, String> {
        val projectId = 661 // Região Metropolitana de Curitiba (Metrocard)
        val shortById = HashMap<String, String>()
        runCatching {
            val routes = post("get-routes", JSONObject().put("projectId", projectId))
            for (i in 0 until routes.length()) {
                val route = routes.optJSONObject(i) ?: continue
                val id = route.safeString("rid")
                val short = route.safeString("rsn")
                if (id.isNotBlank() && short.isNotBlank()) shortById[id] = short
            }
        }
        val arr = post("get-all-trips-dto", JSONObject().put("project_id", projectId))
        val result = HashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rid = o.safeString("rid")
            val short = o.safeString("rsn").ifBlank { shortById[rid].orEmpty() }
            val shape = o.safeString("sp")
            if (short.isBlank() || shape.isBlank() || short !in wanted) continue
            if (shape.length > (result[short]?.length ?: 0)) {
                result[short] = shape
            }
        }
        return result
    }

    suspend fun metropolitanDirections(routeShort: String): List<RouteDirection> {
        val projectId = 661
        val routes = post("get-routes", JSONObject().put("projectId", projectId))
        val route = (0 until routes.length())
            .mapNotNull { routes.optJSONObject(it) }
            .firstOrNull { it.safeString("rsn") == routeShort }
            ?: return emptyList()
        val routeId = route.safeIntOrNull("rid") ?: return emptyList()
        val arr = post(
            "get-timetable",
            JSONObject()
                .put("routeId", routeId)
                .put("date", JSONObject.NULL)
                .put("serviceIds", JSONObject.NULL)
        )
        val trips = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        if (trips.isEmpty()) return emptyList()
        return trips.groupBy { it.safeInt("dir") }.map { (dir, group) ->
            val rep = group.maxByOrNull { it.optJSONArray("stops")?.length() ?: 0 }
                ?: group.first()
            val stopsArr = rep.optJSONArray("stops") ?: JSONArray()
            val stops = buildList {
                for (i in 0 until stopsArr.length()) {
                    val stop = stopsArr.optJSONObject(i) ?: continue
                    val lat = stop.safeDouble("lat") ?: continue
                    val lon = stop.safeDouble("lon") ?: continue
                    add(
                        Stop(
                            id = stop.safeLong("sid"),
                            name = stop.safeString("sn"),
                            street = stop.safeString("st"),
                            number = stop.safeString("stn"),
                            lat = lat,
                            lon = lon,
                            seq = stop.safeInt("seq", i + 1),
                            scheduled = stop.safeString("dt")
                        )
                    )
                }
            }.distinctBy { it.id }.sortedBy { it.seq }
            if (stops.isEmpty()) return@map null
            RouteDirection(
                dir = dir,
                headsign = rep.safeString("th")
                    .ifBlank { rep.safeString("ths") }
                    .ifBlank { "Direção ${dir + 1}" },
                stops = stops,
                shape = rep.safeString("sp").ifBlank { null },
                tripIds = group.mapNotNull { it.safeLongOrNull("tid") }.toSet()
            )
        }.filterNotNull().sortedBy { it.dir }
    }

    suspend fun scheduledDepartures(
        routeId: Int,
        stopId: Long,
        after: Long
    ): List<Departure> {
        val arr = timetableCache[routeId] ?: post(
            "get-timetable",
            JSONObject()
                .put("routeId", routeId)
                .put("date", JSONObject.NULL)
                .put("serviceIds", JSONObject.NULL)
        ).also { timetableCache[routeId] = it }
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = after }
        val year = calendar.get(java.util.Calendar.YEAR)
        val month = calendar.get(java.util.Calendar.MONTH)
        val day = calendar.get(java.util.Calendar.DAY_OF_MONTH)
        val result = mutableListOf<Departure>()
        for (i in 0 until arr.length()) {
            val trip = arr.optJSONObject(i) ?: continue
            val stops = trip.optJSONArray("stops") ?: continue
            for (j in 0 until stops.length()) {
                val stop = stops.optJSONObject(j) ?: continue
                if (stop.safeLong("sid") != stopId) continue
                val timeText = stop.safeString("dt")
                val parts = timeText.split(":")
                if (parts.size < 2) continue
                val hour = parts[0].toIntOrNull() ?: continue
                val minute = parts[1].toIntOrNull() ?: continue
                val departure = java.util.Calendar.getInstance().apply {
                    set(year, month, day, hour, minute, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
                if (departure < after) continue
                val tripId = trip.safeLong("tid")
                result.add(
                    Departure(
                        id = "sched-$tripId-$stopId-$departure",
                        tripId = tripId,
                        time = departure,
                        scheduledTime = departure,
                        stopSequence = stop.safeInt("seq", j + 1),
                        vehicleId = null,
                        live = false
                    )
                )
            }
        }
        return result.sortedBy { it.time }.take(60)
    }

    suspend fun departures(
        stopId: Long,
        routeId: Int,
        routeShortName: String
    ): List<Departure> {
        val arr = post(
            "get-stop-departures",
            JSONObject()
                .put("stop_id", stopId)
                .put("project_id", PROJECT_ID)
                .put("offset", 0)
                .put("route_id", routeId)
                .put("route_short_name", routeShortName)
        )
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val apiTime = o.safeLongOrNull("time") ?: continue
                val vehicle = o.safeString("vehicle_id").ifBlank { null }
                val original = o.safeString("stop_original_departure").ifBlank { null }
                add(
                    Departure(
                        id = o.safeString("feed_id").ifBlank {
                            "${o.safeLong("trip_id")}-${apiTime}-${o.safeInt("stop_sequence")}"
                        },
                        tripId = o.safeLong("trip_id"),
                        time = TimeUtils.apiToReal(apiTime),
                        scheduledTime = o.safeLongOrNull("stop_departure_time")?.let { TimeUtils.apiToReal(it) },
                        stopSequence = o.safeInt("stop_sequence"),
                        vehicleId = vehicle,
                        live = vehicle != null || original != null
                    )
                )
            }
        }.distinctBy { it.id }
            .sortedBy { it.time }
    }
}

internal fun JSONObject.safeString(key: String): String {
    if (!has(key) || isNull(key)) return ""
    return optString(key, "").trim()
}

internal fun JSONObject.safeInt(key: String, fallback: Int = 0): Int =
    safeIntOrNull(key) ?: fallback

internal fun JSONObject.safeIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }
}

internal fun JSONObject.safeLong(key: String, fallback: Long = 0L): Long =
    safeLongOrNull(key) ?: fallback

internal fun JSONObject.safeLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }
}

internal fun JSONObject.safeDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toDouble()
        is String -> value.replace(',', '.').toDoubleOrNull()
        else -> null
    }
}
