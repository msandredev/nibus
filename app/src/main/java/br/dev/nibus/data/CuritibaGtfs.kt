package br.dev.nibus.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Curitiba uses the public URBS GTFS feed for stops, routes and schedules.
 * The official real-time endpoint requires a personal URBS access code, so this
 * provider works with the published timetable (no vehicle positions yet).
 */
object CuritibaGtfs {
    private const val DB_NAME = "curitiba_gtfs.db"
    private const val GTFS_URL =
        "https://files.urbs.curitiba.pr.gov.br/google/google_transit.zip"
    private const val CACHE_MS = 30L * 24L * 60L * 60L * 1000L
    private const val SCHEMA_VERSION = 2

    private val mutex = Mutex()
    private val zone: TimeZone = TimeZone.getTimeZone("GMT-03:00")
    private fun dateKey(now: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = zone
        }.format(Date(now))

    private val client = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun isImported(context: Context): Boolean = withContext(Dispatchers.IO) {
        val file = context.getDatabasePath(DB_NAME)
        if (!file.exists()) return@withContext false
        try {
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                val imported = meta(db, "imported_at")
                val schema = meta(db, "schema_version")
                schema >= SCHEMA_VERSION &&
                    imported > 0 &&
                    System.currentTimeMillis() - imported < CACHE_MS
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun ensureImported(context: Context, force: Boolean = false) {
        mutex.withLock {
            if (!force && isImported(context)) return
            withContext(Dispatchers.IO) {
                importFeed(context)
            }
        }
    }

    suspend fun routes(context: Context): List<BusRoute> = withContext(Dispatchers.IO) {
        ensureImported(context)
        open(context).use { db ->
            buildList {
                db.rawQuery(
                    "SELECT route_id, short_name, long_name, color, text_color, type " +
                        "FROM routes ORDER BY short_name",
                    null
                ).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)?.toIntOrNull() ?: continue
                        add(
                            BusRoute(
                                id = id,
                                shortName = c.getString(1).orEmpty(),
                                longName = c.getString(2).orEmpty(),
                                category = "Linha",
                                color = c.getString(3),
                                textColor = c.getString(4)
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun directions(context: Context, routeId: Int): List<RouteDirection> =
        withContext(Dispatchers.IO) {
            ensureImported(context)
            open(context).use { db ->
                val services = activeServices(db, System.currentTimeMillis())
                if (services.isEmpty()) return@withContext emptyList()
                val inClause = services.joinToString(",")
                val result = mutableListOf<RouteDirection>()

                db.rawQuery(
                    "SELECT DISTINCT direction FROM trips WHERE route_id=?",
                    arrayOf(routeId.toString())
                ).use { dirs ->
                    while (dirs.moveToNext()) {
                        val direction = dirs.getInt(0)
                        db.rawQuery(
                            "SELECT t.trip_id, t.headsign, t.shape_id, COUNT(st.stop_id) AS c " +
                                "FROM trips t JOIN stop_times st ON st.trip_id=t.trip_id " +
                                "WHERE t.route_id=? AND t.direction=? " +
                                "AND t.service_id IN ($inClause) " +
                                "GROUP BY t.trip_id, t.headsign " +
                                "ORDER BY c DESC, t.trip_id LIMIT 1",
                            arrayOf(routeId.toString(), direction.toString())
                        ).use { trip ->
                            if (!trip.moveToFirst()) return@use
                            val tripId = trip.getLong(0)
                            val headsign = trip.getString(1).orEmpty()
                            val shapeId = trip.getString(2).orEmpty()
                            val stops = mutableListOf<Stop>()
                            db.rawQuery(
                                "SELECT st.stop_id, st.seq, st.departure, " +
                                    "s.name, s.code, s.lat, s.lon " +
                                    "FROM stop_times st JOIN stops s ON s.stop_id=st.stop_id " +
                                    "WHERE st.trip_id=? ORDER BY st.seq",
                                arrayOf(tripId.toString())
                            ).use { rows ->
                                while (rows.moveToNext()) {
                                    stops.add(
                                        Stop(
                                            id = rows.getLong(0),
                                            name = rows.getString(3).orEmpty(),
                                            street = "",
                                            number = rows.getString(4).orEmpty(),
                                            lat = rows.getDouble(5),
                                            lon = rows.getDouble(6),
                                            seq = rows.getInt(1),
                                            scheduled = formatSeconds(rows.getInt(2))
                                        )
                                    )
                                }
                            }
                            if (stops.isEmpty()) return@use

                            val tripIds = mutableSetOf<Long>()
                            db.rawQuery(
                                "SELECT trip_id FROM trips WHERE route_id=? " +
                                    "AND direction=? AND service_id IN ($inClause)",
                                arrayOf(routeId.toString(), direction.toString())
                            ).use { ids ->
                                while (ids.moveToNext()) tripIds.add(ids.getLong(0))
                            }

                            val shapePoints = mutableListOf<Pair<Double, Double>>()
                            if (shapeId.isNotBlank()) {
                                db.rawQuery(
                                    "SELECT lat, lon FROM shapes WHERE shape_id=? " +
                                        "ORDER BY seq",
                                    arrayOf(shapeId)
                                ).use { points ->
                                    while (points.moveToNext()) {
                                        shapePoints.add(
                                            points.getDouble(0) to points.getDouble(1)
                                        )
                                    }
                                }
                            }
                            result.add(
                                RouteDirection(
                                    dir = direction,
                                    headsign = headsign.ifBlank { "Direção ${direction + 1}" },
                                    stops = stops,
                                    shape = shapePoints.takeIf { it.size >= 2 }
                                        ?.let { encodePolyline(it) },
                                    tripIds = tripIds
                                )
                            )
                        }
                    }
                }
                result.sortedBy { it.dir }
            }
        }

    suspend fun departures(
        context: Context,
        stopId: Long,
        routeId: Int,
        routeShortName: String,
        after: Long = System.currentTimeMillis()
    ): List<Departure> = withContext(Dispatchers.IO) {
        ensureImported(context)
        open(context).use { db ->
            val services = activeServices(db, after)
            if (services.isEmpty()) return@withContext emptyList()
            val inClause = services.joinToString(",")
            val nowSeconds = secondsOfDay(after)
            val base = startOfDay(after)

            buildList {
                db.rawQuery(
                    "SELECT st.trip_id, st.departure, st.seq " +
                        "FROM stop_times st JOIN trips t ON t.trip_id=st.trip_id " +
                        "WHERE st.stop_id=? AND t.route_id=? " +
                        "AND t.service_id IN ($inClause) " +
                        "AND st.departure > ? AND st.departure < 86400 " +
                        "ORDER BY st.departure LIMIT 30",
                    arrayOf(stopId.toString(), routeId.toString(), nowSeconds.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        val tripId = c.getLong(0)
                        val departure = c.getInt(1)
                        val time = base + departure * 1000L
                        add(
                            Departure(
                                id = "$tripId-$stopId-$departure",
                                tripId = tripId,
                                time = time,
                                scheduledTime = time,
                                stopSequence = c.getInt(2),
                                vehicleId = null,
                                live = false
                            )
                        )
                    }
                }
            }
        }
    }

    private var urbsCacheAt = 0L
    private var urbsCache: List<Vehicle> = emptyList()

    suspend fun allVehicles(context: Context): List<Vehicle> = withContext(Dispatchers.IO) {
        val code = Store(context).urbsCode.trim()
        if (code.isBlank()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        if (now - urbsCacheAt >= 110_000L) {
            urbsCache = fetchUrbsVehicles(code, now)
            urbsCacheAt = now
        }
        urbsCache
    }

    suspend fun vehicles(context: Context, routeShortName: String): List<Vehicle> =
        allVehicles(context).filter { it.line == routeShortName.trim() }

    private fun fetchUrbsVehicles(code: String, now: Long): List<Vehicle> {
        val url = "https://transporteservico.urbs.curitiba.pr.gov.br/getVeiculos.php" +
            "?c=" + java.net.URLEncoder.encode(code, "UTF-8")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Nibus/0.4 (Android)")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val root = JSONObject(response.body?.string().orEmpty())
                val result = mutableListOf<Vehicle>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = root.optJSONObject(key) ?: continue
                    val line = item.optString("CODIGOLINHA").trim()
                    if (line.isBlank() || line == "REC") continue
                    val refresh = item.optString("REFRESH").trim()
                    if (refresh.isBlank()) continue
                    val lat = item.optString("LAT").toDoubleOrNull() ?: continue
                    val lon = item.optString("LON").toDoubleOrNull() ?: continue
                    if (lat !in -25.95..-25.10 || lon !in -49.65..-48.90) continue
                    result.add(
                        Vehicle(
                            id = item.optString("COD").trim().ifBlank { key },
                            lat = lat,
                            lon = lon,
                            bearing = 0f,
                            tripId = 0L,
                            seq = null,
                            delay = null,
                            label = item.optString("SENT").ifBlank { null },
                            updatedAt = now,
                            line = line
                        )
                    )
                }
                result
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun open(context: Context): SQLiteDatabase =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_NAME).path,
            null,
            SQLiteDatabase.OPEN_READONLY
        )

    private fun importFeed(context: Context) {
        val dbFile = context.getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()
        val zip = File(context.cacheDir, "curitiba_gtfs.zip")
        try {
            if (zip.exists()) zip.delete()
            download(zip)

            if (dbFile.exists()) dbFile.delete()
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            try {
                db.execSQL("PRAGMA synchronous=OFF")
                createSchema(db)
                db.beginTransaction()
                try {
                    parseZip(zip, db)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                createIndexes(db)
                putMeta(db, "imported_at", System.currentTimeMillis().toString())
                putMeta(db, "schema_version", SCHEMA_VERSION.toString())
                db.execSQL("PRAGMA synchronous=NORMAL")
            } catch (e: Exception) {
                android.util.Log.e("NibusCwb", "import failed", e)
                db.close()
                dbFile.delete()
                throw ApiException("Não foi possível importar os horários de Curitiba.")
            } finally {
                try {
                    db.close()
                } catch (_: Exception) {
                    // Already closed.
                }
            }
        } finally {
            zip.delete()
        }
    }

    private fun download(target: File) {
        val request = Request.Builder()
            .url(GTFS_URL)
            .header("User-Agent", "Nibus/0.3 (Android)")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ApiException("GTFS de Curitiba indisponível (${response.code})")
                }
                val body = response.body ?: throw ApiException("GTFS vazio")
                target.outputStream().use { output ->
                    body.byteStream().copyTo(output)
                }
            }
        } catch (e: ApiException) {
            throw e
        } catch (_: Exception) {
            throw ApiException("Falha ao baixar os horários de Curitiba.")
        }
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE routes(route_id INTEGER PRIMARY KEY, short_name TEXT, long_name TEXT, color TEXT, text_color TEXT, type INTEGER)")
        db.execSQL("CREATE TABLE stops(stop_id INTEGER PRIMARY KEY, code TEXT, name TEXT, lat REAL, lon REAL)")
        db.execSQL("CREATE TABLE trips(trip_id INTEGER PRIMARY KEY, route_id INTEGER, service_id INTEGER, direction INTEGER, headsign TEXT, shape_id TEXT)")
        db.execSQL("CREATE TABLE shapes(shape_id TEXT, seq INTEGER, lat REAL, lon REAL)")
        db.execSQL("CREATE TABLE stop_times(trip_id INTEGER, stop_id INTEGER, seq INTEGER, departure INTEGER)")
        db.execSQL("CREATE TABLE calendar(service_id INTEGER PRIMARY KEY, mon INTEGER, tue INTEGER, wed INTEGER, thu INTEGER, fri INTEGER, sat INTEGER, sun INTEGER, start_date TEXT, end_date TEXT)")
        db.execSQL("CREATE TABLE calendar_dates(service_id INTEGER, date TEXT, exception INTEGER)")
        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT)")
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX idx_st_trip ON stop_times(trip_id, seq)")
        db.execSQL("CREATE INDEX idx_st_stop ON stop_times(stop_id, departure)")
        db.execSQL("CREATE INDEX idx_trips_route ON trips(route_id, direction, service_id)")
        db.execSQL("CREATE INDEX idx_shapes_id ON shapes(shape_id, seq)")
    }

    private fun parseZip(zip: File, db: SQLiteDatabase) {
        ZipInputStream(FileInputStream(zip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.substringAfterLast('/')
                if (name in setOf(
                        "stops.txt", "routes.txt", "trips.txt",
                        "stop_times.txt", "calendar.txt", "calendar_dates.txt",
                        "shapes.txt"
                    )
                ) {
                    val reader = BufferedReader(InputStreamReader(zis, Charsets.UTF_8))
                    val header = readHeader(reader)
                    when (name) {
                        "stops.txt" -> importStops(db, reader, header)
                        "routes.txt" -> importRoutes(db, reader, header)
                        "trips.txt" -> importTrips(db, reader, header)
                        "stop_times.txt" -> importStopTimes(db, reader, header)
                        "calendar.txt" -> importCalendar(db, reader, header)
                        "calendar_dates.txt" -> importCalendarDates(db, reader, header)
                        "shapes.txt" -> importShapes(db, reader, header)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun readHeader(reader: BufferedReader): Map<String, Int> {
        val line = reader.readLine() ?: return emptyMap()
        return parseCsv(line.trimStart('\uFEFF'))
            .mapIndexed { index, value -> value.trim() to index }
            .toMap()
    }

    private fun importStops(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO stops(stop_id, code, name, lat, lon) VALUES(?,?,?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val id = row.getOrNull(h["stop_id"] ?: -1)?.toLongOrNull() ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, id)
            stmt.bindString(2, row.getOrNull(h["stop_code"] ?: -1).orEmpty())
            stmt.bindString(3, row.getOrNull(h["stop_name"] ?: -1).orEmpty())
            stmt.bindDouble(4, row.getOrNull(h["stop_lat"] ?: -1)?.toDoubleOrNull() ?: 0.0)
            stmt.bindDouble(5, row.getOrNull(h["stop_lon"] ?: -1)?.toDoubleOrNull() ?: 0.0)
            stmt.executeInsert()
        }
    }

    private fun importRoutes(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO routes(route_id, short_name, long_name, color, text_color, type) VALUES(?,?,?,?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val id = row.getOrNull(h["route_id"] ?: -1)?.toIntOrNull() ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, id.toLong())
            stmt.bindString(2, row.getOrNull(h["route_short_name"] ?: -1).orEmpty())
            stmt.bindString(3, row.getOrNull(h["route_long_name"] ?: -1).orEmpty())
            stmt.bindString(4, row.getOrNull(h["route_color"] ?: -1).orEmpty())
            stmt.bindString(5, row.getOrNull(h["route_text_color"] ?: -1).orEmpty())
            stmt.bindLong(6, row.getOrNull(h["route_type"] ?: -1)?.toLongOrNull() ?: 3L)
            stmt.executeInsert()
        }
    }

    private fun importTrips(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO trips(trip_id, route_id, service_id, direction, headsign, shape_id) VALUES(?,?,?,?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val tripId = row.getOrNull(h["trip_id"] ?: -1)?.toLongOrNull() ?: return@forEachLineNoClose
            val routeId = row.getOrNull(h["route_id"] ?: -1)?.toIntOrNull() ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, tripId)
            stmt.bindLong(2, routeId.toLong())
            stmt.bindLong(3, row.getOrNull(h["service_id"] ?: -1)?.toLongOrNull() ?: 0L)
            stmt.bindLong(4, row.getOrNull(h["direction_id"] ?: -1)?.toIntOrNull()?.toLong() ?: 0L)
            stmt.bindString(5, row.getOrNull(h["trip_headsign"] ?: -1).orEmpty())
            stmt.bindString(6, row.getOrNull(h["shape_id"] ?: -1).orEmpty())
            stmt.executeInsert()
        }
    }

    private fun importStopTimes(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO stop_times(trip_id, stop_id, seq, departure) VALUES(?,?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val tripId = row.getOrNull(h["trip_id"] ?: -1)?.toLongOrNull() ?: return@forEachLineNoClose
            val stopId = row.getOrNull(h["stop_id"] ?: -1)?.toLongOrNull() ?: return@forEachLineNoClose
            val departure = parseTime(row.getOrNull(h["departure_time"] ?: -1)) ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, tripId)
            stmt.bindLong(2, stopId)
            stmt.bindLong(3, row.getOrNull(h["stop_sequence"] ?: -1)?.toIntOrNull()?.toLong() ?: 0L)
            stmt.bindLong(4, departure.toLong())
            stmt.executeInsert()
        }
    }

    private fun importShapes(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement(
            "INSERT INTO shapes(shape_id, seq, lat, lon) VALUES(?,?,?,?)"
        )
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val shapeId = row.getOrNull(h["shape_id"] ?: -1)?.trim().orEmpty()
            if (shapeId.isBlank()) return@forEachLineNoClose
            val lat = row.getOrNull(h["shape_pt_lat"] ?: -1)?.toDoubleOrNull()
                ?: return@forEachLineNoClose
            val lon = row.getOrNull(h["shape_pt_lon"] ?: -1)?.toDoubleOrNull()
                ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindString(1, shapeId)
            stmt.bindLong(2, row.getOrNull(h["shape_pt_sequence"] ?: -1)?.toIntOrNull()?.toLong() ?: 0L)
            stmt.bindDouble(3, lat)
            stmt.bindDouble(4, lon)
            stmt.executeInsert()
        }
    }

    private fun importCalendar(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO calendar(service_id, mon, tue, wed, thu, fri, sat, sun, start_date, end_date) VALUES(?,?,?,?,?,?,?,?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val service = row.getOrNull(h["service_id"] ?: -1)?.toIntOrNull() ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, service.toLong())
            listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
                .forEachIndexed { index, key ->
                    stmt.bindLong(index + 2, row.getOrNull(h[key] ?: -1)?.toIntOrNull()?.toLong() ?: 0L)
                }
            stmt.bindString(9, row.getOrNull(h["start_date"] ?: -1).orEmpty())
            stmt.bindString(10, row.getOrNull(h["end_date"] ?: -1).orEmpty())
            stmt.executeInsert()
        }
    }

    private fun importCalendarDates(db: SQLiteDatabase, reader: BufferedReader, h: Map<String, Int>) {
        val stmt = db.compileStatement("INSERT INTO calendar_dates(service_id, date, exception) VALUES(?,?,?)")
        reader.forEachLineNoClose { line ->
            val row = parseCsv(line)
            val service = row.getOrNull(h["service_id"] ?: -1)?.toIntOrNull() ?: return@forEachLineNoClose
            stmt.clearBindings()
            stmt.bindLong(1, service.toLong())
            stmt.bindString(2, row.getOrNull(h["date"] ?: -1).orEmpty())
            stmt.bindLong(3, row.getOrNull(h["exception_type"] ?: -1)?.toIntOrNull()?.toLong() ?: 0L)
            stmt.executeInsert()
        }
    }

    private fun encodePolyline(points: List<Pair<Double, Double>>): String {
        val sb = StringBuilder()
        var lastLat = 0
        var lastLon = 0
        points.forEach { (lat, lon) ->
            val ilat = Math.round(lat * 1e5).toInt()
            val ilon = Math.round(lon * 1e5).toInt()
            encodeValue(ilat - lastLat, sb)
            encodeValue(ilon - lastLon, sb)
            lastLat = ilat
            lastLon = ilon
        }
        return sb.toString()
    }

    private fun encodeValue(value: Int, sb: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else (value shl 1)
        while (v >= 0x20) {
            sb.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v shr 5
        }
        sb.append((v + 63).toChar())
    }

    private fun activeServices(db: SQLiteDatabase, now: Long): Set<Int> {
        val calendar = Calendar.getInstance(zone).apply { timeInMillis = now }
        val dayColumn = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "mon"
            Calendar.TUESDAY -> "tue"
            Calendar.WEDNESDAY -> "wed"
            Calendar.THURSDAY -> "thu"
            Calendar.FRIDAY -> "fri"
            Calendar.SATURDAY -> "sat"
            else -> "sun"
        }
        val today = dateKey(now)
        val services = mutableSetOf<Int>()
        db.rawQuery(
            "SELECT service_id, $dayColumn, start_date, end_date FROM calendar",
            null
        ).use { c ->
            while (c.moveToNext()) {
                if (c.getInt(1) == 1 &&
                    today >= c.getString(2) &&
                    today <= c.getString(3)
                ) {
                    services.add(c.getInt(0))
                }
            }
        }
        db.rawQuery(
            "SELECT service_id, exception FROM calendar_dates WHERE date=?",
            arrayOf(today)
        ).use { c ->
            while (c.moveToNext()) {
                when (c.getInt(1)) {
                    1 -> services.add(c.getInt(0))
                    2 -> services.remove(c.getInt(0))
                }
            }
        }
        return services
    }

    private fun meta(db: SQLiteDatabase, key: String): Long =
        db.rawQuery("SELECT value FROM meta WHERE key=?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0)?.toLongOrNull() ?: 0L else 0L
        }

    private fun putMeta(db: SQLiteDatabase, key: String, value: String) {
        db.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", key)
                put("value", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun secondsOfDay(now: Long): Int {
        val cal = Calendar.getInstance(zone).apply { timeInMillis = now }
        return cal.get(Calendar.HOUR_OF_DAY) * 3600 +
            cal.get(Calendar.MINUTE) * 60 +
            cal.get(Calendar.SECOND)
    }

    private fun startOfDay(now: Long): Long {
        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun parseTime(value: String?): Int? {
        if (value.isNullOrBlank()) return null
        val parts = value.split(':')
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return h * 3600 + m * 60 + s
    }

    private fun formatSeconds(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private inline fun BufferedReader.forEachLineNoClose(action: (String) -> Unit) {
        while (true) {
            val line = readLine() ?: break
            action(line)
        }
    }

    /** Minimal CSV parser with quoted-field support (GTFS files use UTF-8). */
    private fun parseCsv(line: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        quoted = false
                    }
                } else {
                    current.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> quoted = true
                    ',' -> {
                        result.add(current.toString())
                        current.setLength(0)
                    }
                    else -> current.append(ch)
                }
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
