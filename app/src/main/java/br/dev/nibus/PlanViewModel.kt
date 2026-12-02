package br.dev.nibus

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.dev.nibus.data.AddressGeocoder
import br.dev.nibus.data.AddressResult
import br.dev.nibus.data.City
import br.dev.nibus.data.DestinationCandidate
import br.dev.nibus.data.IndexedDirection
import br.dev.nibus.data.NextBus
import br.dev.nibus.data.PlanLeg
import br.dev.nibus.data.PlanOption
import br.dev.nibus.data.Store
import br.dev.nibus.data.StopIndexRepository
import br.dev.nibus.data.Stop
import br.dev.nibus.data.TransitApi
import br.dev.nibus.util.LocationUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.Normalizer

data class PlanState(
    val loadingIndex: Boolean = false,
    val indexProgress: Int = 0,
    val indexTotal: Int = 0,
    val indexReady: Boolean = false,
    val indexError: String? = null,
    val query: String = "",
    val candidates: List<DestinationCandidate> = emptyList(),
    val selected: DestinationCandidate? = null,
    val options: List<PlanOption> = emptyList(),
    val loadingOptions: Boolean = false,
    val error: String? = null,
    val originLat: Double? = null,
    val originLon: Double? = null,
    val city: City = City.SAO_JOSE,
    val geocoding: Boolean = false,
    val addresses: List<AddressResult> = emptyList()
) {
    val hasLocation: Boolean get() = originLat != null && originLon != null
}

class PlanViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(
        PlanState(city = City.fromKey(Store(application).city))
    )
    val state: StateFlow<PlanState> = _state

    private var index: List<IndexedDirection> = emptyList()
    private var searchEntries: List<SearchEntry> = emptyList()
    private var searchJob: Job? = null
    private var geocodeJob: Job? = null
    private var loadJob: Job? = null
    private var indexCity: City? = null
    private var selectingAddress = false
    private var city: City = City.fromKey(Store(application).city)

    init {
        loadIndex(force = false)
    }

    fun setCity(newCity: City) {
        if (newCity == city) return
        city = newCity
        searchJob?.cancel()
        loadJob?.cancel()
        index = emptyList()
        searchEntries = emptyList()
        indexCity = null
        _state.value = _state.value.copy(
            city = newCity,
            query = "",
            candidates = emptyList(),
            selected = null,
            options = emptyList(),
            addresses = emptyList(),
            geocoding = false,
            error = null,
            indexReady = false
        )
        loadIndex(force = false)
    }

    fun loadIndex(force: Boolean) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                loadingIndex = true,
                indexError = null,
                indexProgress = 0,
                indexTotal = 0
            )
            try {
                val loaded = StopIndexRepository.load(
                    context = getApplication(),
                    city = city,
                    force = force
                ) { done, total ->
                    _state.value = _state.value.copy(
                        indexProgress = done,
                        indexTotal = total
                    )
                }
                index = loaded
                indexCity = city
                _state.value = _state.value.copy(
                    loadingIndex = false,
                    indexReady = true,
                    indexProgress = loaded.size,
                    indexTotal = loaded.size,
                    indexError = null,
                    city = city
                )
                rebuildSearchEntries()
                val q = _state.value.query
                if (q.length >= 2 && !selectingAddress) {
                    handleQuery(q)
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loadingIndex = false,
                    indexError = e.message ?: "Não foi possível mapear as linhas"
                )
            }
        }
    }

    fun retryIndex() = loadIndex(force = true)

    fun setQuery(query: String) {
        _state.value = _state.value.copy(
            query = query,
            addresses = emptyList(),
            geocoding = false
        )
        searchJob?.cancel()
        geocodeJob?.cancel()
        geocodeJob = null
        if (query.trim().length < 2) {
            _state.value = _state.value.copy(
                candidates = emptyList(),
                selected = null,
                options = emptyList(),
                error = null
            )
            return
        }
        searchJob = viewModelScope.launch {
            delay(320)
            handleQuery(query)
        }
    }

    private suspend fun handleQuery(query: String) {
        _state.value = _state.value.copy(selected = null, options = emptyList(), error = null)
        val localCount = searchLocal(query)
        val wantsAddress = shouldGeocode(query, localCount)
        if (wantsAddress && query.trim().length >= 4) {
            startGeocode(query)
        } else {
            _state.value = _state.value.copy(addresses = emptyList(), geocoding = false)
        }
    }

    private fun shouldGeocode(query: String, localCount: Int): Boolean {
        val q = query.normalize()
        return localCount == 0 ||
            q.contains("curitiba") ||
            q.contains("sao jose") ||
            q.contains("são josé") ||
            q.any { it.isDigit() }
    }

    private fun startGeocode(query: String) {
        geocodeJob?.cancel()
        geocodeJob = viewModelScope.launch {
            delay(450)
            geocode(query)
        }
    }

    private suspend fun geocode(query: String) {
        _state.value = _state.value.copy(geocoding = true, addresses = emptyList(), error = null)
        val results = AddressGeocoder.search(query)
        if (selectingAddress || _state.value.query != query) return
        _state.value = _state.value.copy(
            geocoding = false,
            addresses = results,
            error = if (results.isEmpty()) {
                "Endereço não encontrado. Tente incluir a cidade ou o bairro."
            } else {
                null
            }
        )
        if (results.size == 1) {
            selectAddress(results.first())
        }
    }

    fun selectAddress(address: AddressResult) {
        val targetCity = AddressGeocoder.detectCity(address)
        selectingAddress = true
        searchJob?.cancel()
        geocodeJob?.cancel()
        geocodeJob = null
        _state.value = _state.value.copy(
            city = targetCity,
            addresses = emptyList(),
            geocoding = false,
            selected = null,
            options = emptyList(),
            error = null
        )
        viewModelScope.launch {
            try {
                if (indexCity != targetCity) {
                    city = targetCity
                    _state.value = _state.value.copy(
                        loadingIndex = true,
                        indexProgress = 0,
                        indexTotal = 0,
                        city = targetCity
                    )
                    val loaded = StopIndexRepository.load(
                        context = getApplication(),
                        city = targetCity,
                        force = false
                    ) { done, total ->
                        _state.value = _state.value.copy(
                            indexProgress = done,
                            indexTotal = total
                        )
                    }
                    index = loaded
                    indexCity = targetCity
                    _state.value = _state.value.copy(
                        loadingIndex = false,
                        indexReady = true,
                        indexProgress = loaded.size,
                        indexTotal = loaded.size,
                        city = targetCity
                    )
                    rebuildSearchEntries()
                }
                val candidate = withContext(Dispatchers.Default) { destinationNear(address) }
                if (candidate == null) {
                    _state.value = _state.value.copy(
                        loadingIndex = false,
                        error = "Não encontrei paradas de ônibus perto desse endereço."
                    )
                } else {
                    select(candidate)
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loadingIndex = false,
                    error = e.message ?: "Não foi possível buscar esse endereço"
                )
            } finally {
                selectingAddress = false
            }
        }
    }

    private fun destinationNear(address: AddressResult): DestinationCandidate? {
        val nearby = index.asSequence()
            .flatMap { it.stops }
            .distinctBy { it.id }
            .map { stop ->
                stop to LocationUtils.distanceMeters(address.lat, address.lon, stop.lat, stop.lon)
            }
            .filter { it.second <= 1_200f }
            .sortedBy { it.second }
            .toList()
        if (nearby.isEmpty()) return null

        val nearest = nearby.first().first
        val key = nearest.title.normalize()
        val group = nearby.filter { it.first.title.normalize() == key }
        val stopIds = group.map { it.first.id }.toSet()
        val routes = index.filter { direction ->
            direction.stops.any { it.id in stopIds }
        }.map { it.routeShort }.distinct().sorted()

        return DestinationCandidate(
            stopId = nearest.id,
            name = address.shortName.ifBlank { address.displayName.substringBefore(',') },
            street = "parada ${nearest.title}",
            lat = address.lat,
            lon = address.lon,
            routes = routes,
            stopIds = stopIds.toList()
        )
    }

    fun select(candidate: DestinationCandidate) {
        _state.value = _state.value.copy(
            selected = candidate,
            options = emptyList(),
            error = null
        )
        val s = _state.value
        if (!s.hasLocation) {
            _state.value = s.copy(
                loadingOptions = false,
                error = "Ative sua localização para ver as linhas que passam perto de você."
            )
            return
        }
        loadOptions(candidate, s.originLat!!, s.originLon!!)
    }

    fun clearDestination() {
        _state.value = _state.value.copy(
            selected = null,
            options = emptyList(),
            error = null
        )
    }

    fun setOrigin(lat: Double, lon: Double) {
        val s = _state.value
        if (s.originLat == lat && s.originLon == lon) return
        _state.value = s.copy(originLat = lat, originLon = lon)
        val selected = _state.value.selected
        if (selected != null) {
            loadOptions(selected, lat, lon)
        }
    }

    private suspend fun searchLocal(query: String): Int {
        if (indexCity != city || searchEntries.isEmpty()) return 0
        val q = fastSearchNormalize(query)
        val matched = withContext(Dispatchers.Default) {
            searchEntries.filter { entry ->
                entry.title.contains(q) ||
                    entry.street.contains(q) ||
                    entry.seq == q
            }
        }
        if (matched.isEmpty()) {
            _state.value = _state.value.copy(candidates = emptyList())
            return 0
        }

        val grouped = LinkedHashMap<String, DestinationCandidate>()
        val routesByKey = HashMap<String, MutableSet<String>>()
        val stopsByKey = HashMap<String, MutableSet<Long>>()

        for (entry in matched) {
            val key = entry.title
            routesByKey.getOrPut(key) { mutableSetOf() }.add(entry.direction.routeShort)
            stopsByKey.getOrPut(key) { mutableSetOf() }.add(entry.stop.id)
            if (!grouped.containsKey(key)) {
                grouped[key] = DestinationCandidate(
                    stopId = entry.stop.id,
                    name = entry.stop.title,
                    street = entry.stop.subtitle,
                    lat = entry.stop.lat,
                    lon = entry.stop.lon,
                    routes = emptyList(),
                    stopIds = listOf(entry.stop.id)
                )
            }
        }

        val candidates = grouped.map { (key, candidate) ->
            candidate.copy(
                routes = (routesByKey[key] ?: emptySet()).sorted(),
                stopIds = (stopsByKey[key] ?: emptySet()).toList()
            )
        }.sortedWith(
            compareByDescending<DestinationCandidate> { it.routes.size }
                .thenBy { it.name }
        ).take(15)

        if (_state.value.query != query) return candidates.size
        _state.value = _state.value.copy(
            candidates = candidates,
            selected = null,
            options = emptyList(),
            error = null
        )
        return candidates.size
    }

    private suspend fun rebuildSearchEntries() {
        searchEntries = withContext(Dispatchers.Default) {
            index.flatMap { direction ->
                direction.stops.map { stop ->
                    SearchEntry(
                        stop = stop,
                        direction = direction,
                        title = fastSearchNormalize(stop.title),
                        street = fastSearchNormalize(stop.subtitle),
                        seq = stop.seq.toString()
                    )
                }
            }
        }
    }

    private fun fastSearchNormalize(value: String): String {
        val lower = value.lowercase()
        val out = StringBuilder(lower.length)
        for (ch in lower) {
            out.append(
                when (ch) {
                    'á', 'à', 'â', 'ã', 'ä' -> 'a'
                    'é', 'è', 'ê', 'ë' -> 'e'
                    'í', 'ì', 'î', 'ï' -> 'i'
                    'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
                    'ú', 'ù', 'û', 'ü' -> 'u'
                    'ç' -> 'c'
                    'ñ' -> 'n'
                    else -> ch
                }
            )
        }
        return out.toString()
    }

    private data class SearchEntry(
        val stop: Stop,
        val direction: IndexedDirection,
        val title: String,
        val street: String,
        val seq: String
    )

    private fun loadOptions(destination: DestinationCandidate, lat: Double, lon: Double) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingOptions = true, error = null, options = emptyList())
            try {
                val store = Store(getApplication())
                val buffer = store.bufferMin
                val now = System.currentTimeMillis()
                val directCandidates = withContext(Dispatchers.Default) {
                    val list = mutableListOf<OriginCandidate>()
                    for (direction in index) {
                        val destinationStop = direction.stops.firstOrNull {
                            it.id in destination.stopIds
                        } ?: continue
                        val origin = direction.stops
                            .filter { it.seq < destinationStop.seq }
                            .map { stop ->
                                stop to LocationUtils.distanceMeters(lat, lon, stop.lat, stop.lon)
                            }
                            .filter { it.second <= 2_000f }
                            .minByOrNull { it.second }
                            ?: continue
                        list.add(
                            OriginCandidate(
                                direction = direction,
                                originStop = origin.first,
                                distance = origin.second,
                                destinationStop = destinationStop
                            )
                        )
                    }
                    list
                }

                val semaphore = Semaphore(4)
                val directOptions = coroutineScope {
                    directCandidates
                        .sortedBy { it.distance }
                        .take(10)
                        .map { candidate ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    buildOption(candidate, lat, lon, buffer, now)
                                }
                            }
                        }
                        .awaitAll()
                }.filterNotNull()

                val transferOptions = buildTransferOptions(
                    destination = destination,
                    lat = lat,
                    lon = lon,
                    bufferMin = buffer,
                    now = now,
                    limit = if (city == City.SAO_JOSE) 5 else 10
                )

                val options = (directOptions + transferOptions)
                    .sortedWith(
                        compareBy<PlanOption> { it.arrivalTime ?: Long.MAX_VALUE }
                            .thenBy { if (it.secondLeg == null) 0 else 1 }
                    )
                    .take(15)

                _state.value = _state.value.copy(
                    loadingOptions = false,
                    options = options,
                    error = if (options.isEmpty()) {
                        "Nenhuma linha direta ou com uma baldeação encontrada para esse destino. Tente outro ponto."
                    } else {
                        null
                    }
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loadingOptions = false,
                    error = e.message ?: "Não foi possível calcular as opções"
                )
            }
        }
    }

    private suspend fun buildTransferOptions(
        destination: DestinationCandidate,
        lat: Double,
        lon: Double,
        bufferMin: Int,
        now: Long,
        limit: Int
    ): List<PlanOption> {
        if (index.size < 2) return emptyList()
        val allStops = index.flatMap { it.stops }.distinctBy { it.id }
        if (allStops.isEmpty()) return emptyList()

        val candidates = withContext(Dispatchers.Default) {
        val directionsByStop = HashMap<Long, MutableList<IndexedDirection>>()
        for (direction in index) {
            for (stop in direction.stops) {
                directionsByStop.getOrPut(stop.id) { mutableListOf() }.add(direction)
            }
        }
        val destinationDirections = index.mapNotNull { direction ->
            val stop = direction.stops.firstOrNull { it.id in destination.stopIds }
                ?: return@mapNotNull null
            (direction.routeId to direction.dir) to stop
        }
        val destinationKeys = destinationDirections.map { it.first }.toSet()
        val spatial = StopSpatialIndex(allStops)

        val origins = allStops
            .map { stop -> stop to LocationUtils.distanceMeters(lat, lon, stop.lat, stop.lon) }
            .filter { it.second <= 2_000f }
            .sortedBy { it.second }
            .take(8)

        val seen = HashSet<String>()
        val candidates = mutableListOf<TransferCandidate>()

        outer@ for ((originStop, originDistance) in origins) {
            val originWalk = LocationUtils.walkingMinutes(
                lat, lon, originStop.lat, originStop.lon
            )
            for (leg1 in directionsByStop[originStop.id].orEmpty()) {
                val originEntry = leg1.stops.firstOrNull { it.id == originStop.id } ?: continue
                val downstream = leg1.stops
                    .filter { it.seq > originEntry.seq }
                    .take(30)
                for (transferOut in downstream) {
                    val nearby = spatial.nearby(
                        transferOut.lat,
                        transferOut.lon,
                        350f
                    ).take(8)
                    for (transferIn in nearby) {
                        val leg2s = directionsByStop[transferIn.id].orEmpty()
                            .filter {
                                (it.routeId to it.dir) in destinationKeys &&
                                    (it.routeId != leg1.routeId || it.dir != leg1.dir)
                            }
                            .take(3)
                        for (leg2 in leg2s) {
                            val destinationStop = leg2.stops.firstOrNull {
                                it.id in destination.stopIds && it.seq > transferIn.seq
                            } ?: continue
                            val key = "${leg1.routeId}-${leg1.dir}-${transferOut.id}-" +
                                "${leg2.routeId}-${leg2.dir}-${transferIn.id}"
                            if (!seen.add(key)) continue
                            val ride1 = (transferOut.scheduledSeconds() -
                                originEntry.scheduledSeconds()).coerceAtLeast(0) / 60
                            val ride2 = (destinationStop.scheduledSeconds() -
                                transferIn.scheduledSeconds()).coerceAtLeast(0) / 60
                            val transferWalk = LocationUtils.walkingMinutes(
                                transferOut.lat,
                                transferOut.lon,
                                transferIn.lat,
                                transferIn.lon
                            )
                            candidates.add(
                                TransferCandidate(
                                    origin = NearbyStop(
                                        stop = originStop,
                                        distance = originDistance,
                                        walkMin = originWalk
                                    ),
                                    leg1 = leg1,
                                    transferOut = transferOut,
                                    transferIn = transferIn,
                                    leg2 = leg2,
                                    destinationStop = destinationStop,
                                    ride1 = ride1,
                                    ride2 = ride2,
                                    transferWalkMin = transferWalk,
                                    estimate = originWalk + ride1 + transferWalk + 2 + ride2
                                )
                            )
                            if (candidates.size >= 60) break@outer
                        }
                    }
                }
            }
        }
        candidates
        }

        val selected = candidates.sortedBy { it.estimate }.take(limit)
        val semaphore = Semaphore(4)
        return coroutineScope {
            selected.map { candidate ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        buildTransferOption(candidate, bufferMin, now)
                    }
                }
            }.awaitAll()
        }.filterNotNull()
    }

    private suspend fun buildTransferOption(
        candidate: TransferCandidate,
        bufferMin: Int,
        now: Long
    ): PlanOption? {
        val leg1Deps = runCatching {
            TransitApi.departures(
                context = getApplication(),
                city = city,
                stopId = candidate.origin.stop.id,
                routeId = candidate.leg1.routeId,
                routeShortName = candidate.leg1.routeShort
            )
        }.getOrNull().orEmpty()
            .filter { it.tripId in candidate.leg1.tripIds || candidate.leg1.tripIds.isEmpty() }
            .filter { it.time > now - 45_000 }

        val first = NextBus.featured(
            departures = leg1Deps,
            walkMin = candidate.origin.walkMin,
            bufferMin = bufferMin,
            now = now
        ) ?: return null

        val arrivalAtTransfer = first.time + candidate.ride1 * 60_000L
        val earliestLeg2 = arrivalAtTransfer +
            (candidate.transferWalkMin + 2) * 60_000L

        val leg2Deps = runCatching {
            TransitApi.departures(
                context = getApplication(),
                city = city,
                stopId = candidate.transferIn.id,
                routeId = candidate.leg2.routeId,
                routeShortName = candidate.leg2.routeShort
            )
        }.getOrNull().orEmpty()
            .filter { it.tripId in candidate.leg2.tripIds || candidate.leg2.tripIds.isEmpty() }
        val second = leg2Deps
            .filter { it.time >= earliestLeg2 }
            .minByOrNull { it.time } ?: return null

        val arrival = second.time + candidate.ride2 * 60_000L
        val leg2 = PlanLeg(
            routeId = candidate.leg2.routeId,
            routeShort = candidate.leg2.routeShort,
            routeName = candidate.leg2.routeName,
            direction = candidate.leg2.dir,
            headsign = candidate.leg2.headsign,
            fromStop = candidate.transferIn,
            toStop = candidate.destinationStop,
            departure = second.time,
            rideMinutes = candidate.ride2,
            live = second.live,
            vehicleId = second.vehicleId,
            routeColor = candidate.leg2.routeColor,
            routeTextColor = candidate.leg2.routeTextColor
        )

        return PlanOption(
            routeId = candidate.leg1.routeId,
            routeShort = candidate.leg1.routeShort,
            routeName = candidate.leg1.routeName,
            direction = candidate.leg1.dir,
            headsign = candidate.leg1.headsign,
            originStop = candidate.origin.stop,
            destinationStop = candidate.destinationStop,
            distanceMeters = candidate.origin.distance,
            walkMin = candidate.origin.walkMin,
            nextTime = first.time,
            leaveAt = NextBus.leaveAt(first, candidate.origin.walkMin, bufferMin),
            live = first.live,
            vehicleId = first.vehicleId,
            rideMinutes = candidate.ride1,
            city = city,
            routeColor = candidate.leg1.routeColor,
            routeTextColor = candidate.leg1.routeTextColor,
            secondLeg = leg2,
            transferName = candidate.transferIn.title,
            transferWalkMin = candidate.transferWalkMin,
            arrivalTime = arrival
        )
    }

    private suspend fun buildOption(
        candidate: OriginCandidate,
        lat: Double,
        lon: Double,
        bufferMin: Int,
        now: Long
    ): PlanOption? {
        val direction = candidate.direction
        val departures = runCatching {
            TransitApi.departures(
                context = getApplication(),
                city = city,
                stopId = candidate.originStop.id,
                routeId = direction.routeId,
                routeShortName = direction.routeShort
            )
        }.getOrNull().orEmpty()
        val filtered = if (direction.tripIds.isNotEmpty()) {
            departures.filter { it.tripId in direction.tripIds }
        } else {
            departures
        }.filter { it.time > now - 45_000 }

        val walkMin = LocationUtils.walkingMinutes(
            lat,
            lon,
            candidate.originStop.lat,
            candidate.originStop.lon
        )
        val next = NextBus.featured(filtered, walkMin, bufferMin, now) ?: return null
        val ride = (candidate.destinationStop.scheduledSeconds() -
            candidate.originStop.scheduledSeconds()).coerceAtLeast(0) / 60

        return PlanOption(
            routeId = direction.routeId,
            routeShort = direction.routeShort,
            routeName = direction.routeName,
            direction = direction.dir,
            headsign = direction.headsign,
            originStop = candidate.originStop,
            destinationStop = candidate.destinationStop,
            distanceMeters = candidate.distance,
            walkMin = walkMin,
            nextTime = next.time,
            leaveAt = NextBus.leaveAt(next, walkMin, bufferMin),
            live = next.live,
            vehicleId = next.vehicleId,
            rideMinutes = ride,
            city = city,
            routeColor = direction.routeColor,
            routeTextColor = direction.routeTextColor,
            arrivalTime = next.time + ride * 60_000L
        )
    }

    private data class NearbyStop(
        val stop: Stop,
        val distance: Float,
        val walkMin: Int
    )

    private data class TransferCandidate(
        val origin: NearbyStop,
        val leg1: IndexedDirection,
        val transferOut: Stop,
        val transferIn: Stop,
        val leg2: IndexedDirection,
        val destinationStop: Stop,
        val ride1: Int,
        val ride2: Int,
        val transferWalkMin: Int,
        val estimate: Int
    )

    private data class OriginCandidate(
        val direction: IndexedDirection,
        val originStop: Stop,
        val destinationStop: Stop,
        val distance: Float
    )
}

private class StopSpatialIndex(stops: List<Stop>) {
    private val cell = 0.005
    private val grid = HashMap<Long, MutableList<Stop>>()

    init {
        stops.forEach { stop ->
            grid.getOrPut(key(stop.lat, stop.lon)) { mutableListOf() }.add(stop)
        }
    }

    fun nearby(lat: Double, lon: Double, radiusMeters: Float): List<Stop> {
        val latRadius = Math.ceil(radiusMeters / 111_000.0 / cell).toInt().coerceAtLeast(1)
        val lonRadius = Math.ceil(radiusMeters / 95_000.0 / cell).toInt().coerceAtLeast(1)
        val latIndex = Math.floor(lat / cell).toInt()
        val lonIndex = Math.floor(lon / cell).toInt()
        val result = mutableListOf<Pair<Stop, Float>>()
        for (dx in -latRadius..latRadius) {
            for (dy in -lonRadius..lonRadius) {
                grid[keyIndex(latIndex + dx, lonIndex + dy)]?.forEach { stop ->
                    val distance = LocationUtils.distanceMeters(
                        lat, lon, stop.lat, stop.lon
                    )
                    if (distance <= radiusMeters) result.add(stop to distance)
                }
            }
        }
        return result.sortedBy { it.second }.map { it.first }
    }

    private fun key(lat: Double, lon: Double): Long =
        keyIndex(Math.floor(lat / cell).toInt(), Math.floor(lon / cell).toInt())

    private fun keyIndex(latIndex: Int, lonIndex: Int): Long =
        (latIndex.toLong() shl 32) xor (lonIndex.toLong() and 0xffffffffL)
}

internal fun String.normalize(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .trim()

internal fun Stop.scheduledSeconds(): Int {
    val parts = scheduled.split(":")
    if (parts.size < 2) return 0
    val h = parts[0].toIntOrNull() ?: 0
    val m = parts[1].toIntOrNull() ?: 0
    val s = parts.getOrNull(2)?.substringBefore('.')?.toIntOrNull() ?: 0
    return h * 3600 + m * 60 + s
}
