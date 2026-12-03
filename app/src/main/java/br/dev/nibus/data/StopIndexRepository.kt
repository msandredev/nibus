package br.dev.nibus.data

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Builds a local index of every stop of every route/direction. The public API
 * has no global stop list, so the first run fetches each route timetable once
 * and caches the result. Subsequent searches are instant and offline.
 */
object StopIndexRepository {
    private const val MAX_AGE_MS = 30L * 24L * 60L * 60L * 1000L
    private val memory = java.util.concurrent.ConcurrentHashMap<String, List<IndexedDirection>>()
    private val loadMutex = Mutex()

    suspend fun load(
        context: Context,
        city: City,
        force: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<IndexedDirection> = withContext(Dispatchers.IO) {
        if (!force) {
            memory[city.key]?.let {
                onProgress(it.size, it.size)
                return@withContext it
            }
        }
        loadMutex.withLock {
            if (!force) {
                memory[city.key]?.let {
                    onProgress(it.size, it.size)
                    return@withLock it
                }
            }
            val file = File(context.filesDir, "stop_index_${city.key}.tsv")
            if (!force && file.exists()) {
                val cached = read(file)
                if (cached != null) {
                    memory[city.key] = cached
                    return@withLock cached
                }
            }

        val routes = TransitApi.routes(context, city)
        val total = routes.size
        onProgress(0, total)
        val done = AtomicInteger(0)
        val semaphore = Semaphore(6)

        val results = coroutineScope {
            routes.map { route ->
                async {
                    semaphore.withPermit {
                        val directions = runCatching {
                            TransitApi.directions(context, city, route.id)
                        }.getOrNull()
                        val value = done.incrementAndGet()
                        onProgress(value, total)
                        route to directions
                    }
                }
            }.awaitAll()
        }

        val indexed = buildList {
            results.forEach { (route, directions) ->
                directions.orEmpty().forEach { direction ->
                    if (direction.stops.isEmpty()) return@forEach
                    add(
                        IndexedDirection(
                            routeId = route.id,
                            routeShort = route.shortName,
                            routeName = route.displayName,
                            dir = direction.dir,
                            headsign = direction.headsign,
                            tripIds = direction.tripIds,
                            stops = direction.stops,
                            routeColor = route.color.orEmpty(),
                            routeTextColor = route.textColor.orEmpty(),
                            city = city,
                            shape = direction.shape
                        )
                    )
                }
            }
        }
        if (indexed.isEmpty()) {
            throw ApiException("Não foi possível mapear as paradas agora.")
        }
        write(file, indexed)
        memory[city.key] = indexed
        indexed
        }
    }

    private fun read(file: File): List<IndexedDirection>? = try {
        val city = City.fromKey(
            file.name.removePrefix("stop_index_").removeSuffix(".tsv")
        )
        file.bufferedReader().use { reader ->
            val header = reader.readLine() ?: return null
            if (header != "NIBUS5") return null
            val builtAt = reader.readLine()?.toLongOrNull() ?: return null
            if (System.currentTimeMillis() - builtAt > MAX_AGE_MS) return null

            val result = ArrayList<IndexedDirection>()
            var meta: List<String>? = null
            var stops = ArrayList<Stop>()

            fun flush() {
                val m = meta ?: return
                if (m.size < 7) return
                val tripIds = m[6].split(',')
                    .mapNotNull { it.toLongOrNull() }
                    .toSet()
                result.add(
                    IndexedDirection(
                        routeId = m[1].toIntOrNull() ?: 0,
                        routeShort = m[2],
                        routeName = m[3],
                        dir = m[4].toIntOrNull() ?: 0,
                        headsign = m[5],
                        tripIds = tripIds,
                        stops = stops,
                        routeColor = m.getOrNull(7).orEmpty(),
                        routeTextColor = m.getOrNull(8).orEmpty(),
                        city = city,
                        shape = m.getOrNull(9)?.takeIf { it.isNotBlank() }?.let {
                            runCatching {
                                String(Base64.decode(it, Base64.NO_WRAP))
                            }.getOrNull()
                        }
                    )
                )
            }

            reader.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val parts = line.split('|')
                when (parts.firstOrNull()) {
                    "R" -> {
                        flush()
                        meta = parts
                        stops = ArrayList()
                    }
                    "S" -> {
                        if (parts.size >= 9) {
                            val lat = parts[3].toDoubleOrNull() ?: return@forEachLine
                            val lon = parts[4].toDoubleOrNull() ?: return@forEachLine
                            stops.add(
                                Stop(
                                    id = parts[1].toLongOrNull() ?: 0L,
                                    seq = parts[2].toIntOrNull() ?: 0,
                                    lat = lat,
                                    lon = lon,
                                    name = parts[5],
                                    street = parts[6],
                                    number = parts[7],
                                    scheduled = parts[8]
                                )
                            )
                        }
                    }
                }
            }
            flush()
            result.ifEmpty { null }
        }
    } catch (e: Exception) {
        Log.w("NibusIndex", "cache parse failed", e)
        null
    }

    private fun write(file: File, directions: List<IndexedDirection>) {
        file.bufferedWriter().use { writer ->
            writer.write("NIBUS5")
            writer.newLine()
            writer.write(System.currentTimeMillis().toString())
            writer.newLine()
            directions.forEach { direction ->
                writer.write(
                    listOf(
                        "R",
                        direction.routeId.toString(),
                        escape(direction.routeShort),
                        escape(direction.routeName),
                        direction.dir.toString(),
                        escape(direction.headsign),
                        direction.tripIds.joinToString(","),
                        escape(direction.routeColor),
                        escape(direction.routeTextColor),
                        Base64.encodeToString(
                            direction.shape.orEmpty().toByteArray(),
                            Base64.NO_WRAP
                        )
                    ).joinToString("|")
                )
                writer.newLine()
                direction.stops.forEach { stop ->
                    writer.write(
                        listOf(
                            "S",
                            stop.id.toString(),
                            stop.seq.toString(),
                            stop.lat.toString(),
                            stop.lon.toString(),
                            escape(stop.name),
                            escape(stop.street),
                            escape(stop.number),
                            escape(stop.scheduled)
                        ).joinToString("|")
                    )
                    writer.newLine()
                }
            }
        }
    }

    private fun escape(value: String): String =
        value.replace('|', '/').replace('\n', ' ').replace('\r', ' ')

}
