package br.dev.nibus

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.dev.nibus.data.AddressGeocoder
import br.dev.nibus.data.AddressResult
import br.dev.nibus.data.City
import br.dev.nibus.data.DestinationCandidate
import br.dev.nibus.data.IndexedDirection
import br.dev.nibus.data.MetropolitanBridge
import br.dev.nibus.data.MetropolitanGuide
import br.dev.nibus.data.MetropolitanShapes
import br.dev.nibus.data.MetropolitanLine
import br.dev.nibus.data.NearbyStopInfo
import br.dev.nibus.data.NextBus
import br.dev.nibus.data.PlanLeg
import br.dev.nibus.data.PlanMapLeg
import br.dev.nibus.data.PlanOption
import br.dev.nibus.data.SearchHistory
import br.dev.nibus.data.SearchHistoryItem
import br.dev.nibus.data.Store
import br.dev.nibus.data.StopIndexRepository
import br.dev.nibus.data.Stop
import br.dev.nibus.data.TransitApi
import br.dev.nibus.data.TimeUtils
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

enum class PlanTimeMode { NOW, DEPART, ARRIVE }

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
    val originLabel: String = "Minha localização",
    val originCustom: Boolean = false,
    val timeMode: PlanTimeMode = PlanTimeMode.NOW,
    val planAt: Long? = null,
    val timeNote: String? = null,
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
    private var optionsJob: Job? = null
    private var selectingAddress = false
    private var city: City = City.fromKey(Store(application).city)

    init {
        // Reuse the last known position immediately. A fresh GPS fix can take
        // a long time (especially indoors) and used to leave the planner with
        // no origin even after the location permission was granted.
        runCatching {
            val store = Store(application)
            val saved = store.lastOrigin()
            val origin = saved ?: store.searchHistory()
                .firstOrNull { it.originLat != 0.0 && it.originLon != 0.0 }
                ?.let {
                    Store.LastOrigin(
                        lat = it.originLat,
                        lon = it.originLon,
                        label = it.originLabel.ifBlank { "Última localização" },
                        savedAt = it.createdAt
                    ).also { candidate ->
                        store.saveLastOrigin(candidate.lat, candidate.lon, candidate.label)
                    }
                }
            origin?.let {
                val fresh = System.currentTimeMillis() - it.savedAt < 10L * 60L * 1000L
                _state.value = _state.value.copy(
                    originLat = it.lat,
                    originLon = it.lon,
                    originLabel = if (fresh) "Minha localização" else "Última localização",
                    originCustom = false
                )
            }
        }
        loadJob = viewModelScope.launch {
            runCatching { ensureIndexes(force = false) }
        }
    }

    private suspend fun ensureIndexes(force: Boolean = false) {
        if (!force && index.isNotEmpty()) return
        _state.value = _state.value.copy(
            loadingIndex = true,
            indexError = null,
            indexProgress = 0,
            indexTotal = 0
        )
        val combined = mutableListOf<IndexedDirection>()
        var lastError: String? = null
        for (target in City.entries) {
            try {
                combined += StopIndexRepository.load(
                    context = getApplication(),
                    city = target,
                    force = force
                ) { done, total ->
                    _state.value = _state.value.copy(
                        indexProgress = done,
                        indexTotal = total
                    )
                }
            } catch (e: Exception) {
                lastError = e.message
            }
        }
        if (combined.isEmpty()) {
            _state.value = _state.value.copy(
                loadingIndex = false,
                indexError = lastError ?: "Não foi possível mapear as linhas"
            )
            return
        }
        index = combined
        _state.value = _state.value.copy(
            loadingIndex = false,
            indexReady = true,
            indexProgress = combined.size,
            indexTotal = combined.size,
            indexError = null
        )
        rebuildSearchEntries()
        val q = _state.value.query
        if (q.length >= 2 && !selectingAddress) {
            handleQuery(q)
        }
    }

    fun retryIndex() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            runCatching { ensureIndexes(force = true) }
        }
    }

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

    private fun shouldGeocode(query: String, localCount: Int): Boolean =
        query.trim().length >= 4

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
    }

    fun selectAddress(address: AddressResult) {
        val targetCity = AddressGeocoder.detectCity(address)
        selectingAddress = true
        searchJob?.cancel()
        geocodeJob?.cancel()
        geocodeJob = null
        _state.value = _state.value.copy(
            city = targetCity,
            geocoding = false,
            selected = null,
            options = emptyList(),
            error = null
        )
        viewModelScope.launch {
            try {
                city = targetCity
                _state.value = _state.value.copy(city = targetCity)
                ensureIndexes(force = false)
                val candidate = withContext(Dispatchers.Default) { destinationNear(address) }
                if (candidate == null) {
                    _state.value = _state.value.copy(
                        loadingIndex = false,
                        error = "Não encontrei paradas de ônibus perto desse endereço."
                    )
                } else {
                    SearchHistory.add(getApplication(), historyItem(candidate, address))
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
            .filter { it.second <= 2_500f }
            .sortedBy { it.second }
            .toList()
        if (nearby.isEmpty()) return null

        val nearest = nearby.first().first
        val stopIds = nearby
            .filter { it.second <= 2_000f }
            .map { it.first.id }
            .toSet()
        val routes = index.filter { direction ->
            direction.stops.any { it.id in stopIds }
        }.map { it.routeShort }.distinct().sorted()
        val nearbyStops = nearby.take(8).map { (stop, distance) ->
            NearbyStopInfo(
                stop = stop,
                distanceMeters = distance,
                walkMin = LocationUtils.walkingMinutes(
                    address.lat, address.lon, stop.lat, stop.lon
                ),
                routes = index.filter { direction ->
                    direction.stops.any { it.id == stop.id }
                }.map { it.routeShort }.distinct().sorted()
            )
        }

        return DestinationCandidate(
            stopId = nearest.id,
            name = address.shortName.ifBlank { address.displayName.substringBefore(',') },
            street = "parada ${nearest.title}",
            lat = address.lat,
            lon = address.lon,
            routes = routes,
            stopIds = stopIds.toList(),
            city = AddressGeocoder.detectCity(address),
            nearbyStops = nearbyStops
        )
    }

    fun select(candidate: DestinationCandidate) {
        if (!selectingAddress) {
            SearchHistory.add(getApplication(), historyItem(candidate, null))
        }
        _state.value = _state.value.copy(
            selected = candidate,
            options = emptyList(),
            error = null
        )
        var s = _state.value
        if (!s.hasLocation) {
            val fixed = currentOrLastKnown()
            if (fixed != null) {
                s = s.copy(
                    originLat = fixed.lat,
                    originLon = fixed.lon,
                    originLabel = fixed.label
                )
                _state.value = s
            }
        }
        if (!s.hasLocation) {
            _state.value = s.copy(
                loadingOptions = false,
                error = "Não consegui obter sua localização. Verifique se o GPS está ligado ou escolha uma origem manualmente."
            )
            return
        }
        loadOptions(candidate, s.originLat!!, s.originLon!!)
    }

    fun applyHistory(item: SearchHistoryItem) {
        val s = _state.value
        val useStoredOrigin = item.originCustom
        val lat = if (useStoredOrigin) item.originLat else (s.originLat ?: item.originLat)
        val lon = if (useStoredOrigin) item.originLon else (s.originLon ?: item.originLon)
        _state.value = s.copy(
            originLat = lat,
            originLon = lon,
            originLabel = if (useStoredOrigin) item.originLabel else "Minha localização",
            originCustom = useStoredOrigin,
            timeMode = PlanTimeMode.NOW,
            planAt = null,
            timeNote = null,
            error = null
        )
        selectAddress(item.destinationAddress())
    }

    private fun historyItem(
        candidate: DestinationCandidate,
        address: AddressResult?
    ): SearchHistoryItem {
        val s = _state.value
        return SearchHistoryItem(
            originLabel = s.originLabel,
            originLat = s.originLat ?: candidate.lat,
            originLon = s.originLon ?: candidate.lon,
            originCustom = s.originCustom,
            destShortName = address?.shortName ?: candidate.name,
            destDisplayName = address?.displayName
                ?: listOf(candidate.name, candidate.street)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
            destName = address?.name,
            destLat = candidate.lat,
            destLon = candidate.lon,
            destCityName = address?.cityName ?: candidate.city.label
        )
    }

    fun clearDestination() {
        _state.value = _state.value.copy(
            selected = null,
            options = emptyList(),
            error = null
        )
    }

    private data class ResolvedOrigin(
        val lat: Double,
        val lon: Double,
        val label: String
    )

    private fun currentOrLastKnown(): ResolvedOrigin? {
        if (LocationUtils.hasPermission(getApplication())) {
            LocationUtils.lastKnown(getApplication())?.let { location ->
                Store(getApplication()).saveLastOrigin(
                    location.latitude,
                    location.longitude,
                    "Minha localização"
                )
                return ResolvedOrigin(
                    location.latitude,
                    location.longitude,
                    "Minha localização"
                )
            }
        }
        return Store(getApplication()).lastOrigin()?.let {
            ResolvedOrigin(it.lat, it.lon, it.label)
        }
    }

    fun setOrigin(lat: Double, lon: Double) {
        val s = _state.value
        if (s.originCustom) return
        val moved = if (s.originLat != null && s.originLon != null) {
            LocationUtils.distanceMeters(s.originLat!!, s.originLon!!, lat, lon)
        } else {
            Float.MAX_VALUE
        }
        if (moved < 2f) return
        Store(getApplication()).saveLastOrigin(lat, lon, "Minha localização")
        _state.value = s.copy(
            originLat = lat,
            originLon = lon,
            originLabel = "Minha localização",
            originCustom = false
        )
        val selected = _state.value.selected
        // GPS jitter should not rebuild the whole plan and reset the map.
        if (selected != null && moved >= 60f) {
            loadOptions(selected, lat, lon)
        }
    }

    fun useCurrentLocation(lat: Double, lon: Double) {
        val s = _state.value
        Store(getApplication()).saveLastOrigin(lat, lon, "Minha localização")
        _state.value = s.copy(
            originLat = lat,
            originLon = lon,
            originLabel = "Minha localização",
            originCustom = false,
            error = null
        )
        val selected = _state.value.selected
        if (selected != null) loadOptions(selected, lat, lon)
    }

    fun setOriginAddress(address: AddressResult) {
        val s = _state.value
        _state.value = s.copy(
            originLat = address.lat,
            originLon = address.lon,
            originLabel = address.shortName.ifBlank {
                address.displayName.substringBefore(',')
            },
            originCustom = true,
            error = null
        )
        val selected = _state.value.selected
        if (selected != null) loadOptions(selected, address.lat, address.lon)
    }

    fun swapOriginDestination() {
        val s = _state.value
        val destination = s.selected ?: return
        val oldOriginLabel = s.originLabel
        _state.value = s.copy(
            originLat = destination.lat,
            originLon = destination.lon,
            originLabel = destination.label,
            originCustom = true,
            selected = null,
            options = emptyList(),
            query = oldOriginLabel,
            candidates = emptyList(),
            addresses = emptyList(),
            error = null,
            timeNote = null
        )
        setQuery(oldOriginLabel)
    }

    fun setTimeMode(mode: PlanTimeMode, at: Long?) {
        val s = _state.value
        _state.value = s.copy(
            timeMode = mode,
            planAt = if (mode == PlanTimeMode.NOW) null else at,
            timeNote = null,
            error = null
        )
        val selected = s.selected
        val lat = s.originLat
        val lon = s.originLon
        if (selected != null && lat != null && lon != null) {
            loadOptions(selected, lat, lon)
        }
    }

    private suspend fun searchLocal(query: String): Int {
        if (searchEntries.isEmpty()) return 0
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
            val key = "${entry.direction.city.key}|${entry.title}"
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
                    stopIds = listOf(entry.stop.id),
                    city = entry.direction.city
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
        optionsJob?.cancel()
        optionsJob = viewModelScope.launch {
            // Keep the previous options on screen while recalculating so the
            // map does not disappear and the selected route does not reset.
            _state.value = _state.value.copy(loadingOptions = true, error = null)
            try {
                val store = Store(getApplication())
                val buffer = store.bufferMin
                val wallNow = System.currentTimeMillis()
                val target = _state.value.planAt
                val now = when (_state.value.timeMode) {
                    PlanTimeMode.NOW -> wallNow
                    PlanTimeMode.DEPART -> target ?: wallNow
                    PlanTimeMode.ARRIVE -> (target ?: wallNow) - 4L * 60L * 60L * 1000L
                }
                val originCity = withContext(Dispatchers.Default) {
                    nearestIndexedCity(lat, lon)
                }
                val directCandidates = withContext(Dispatchers.Default) {
                    val list = mutableListOf<OriginCandidate>()
                    for (direction in index) {
                        val destinationStop = direction.stops
                            .filter { it.id in destination.stopIds }
                            .minByOrNull {
                                LocationUtils.distanceMeters(
                                    it.lat, it.lon, destination.lat, destination.lon
                                )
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
                    limit = 8
                )

                val crossCityOptions = if (originCity != null) {
                    buildCrossCityOptions(
                        destination = destination,
                        lat = lat,
                        lon = lon,
                        originCity = originCity,
                        bufferMin = buffer,
                        now = now
                    )
                } else {
                    emptyList()
                }

                var options = (directOptions + transferOptions + crossCityOptions)
                    .map { option ->
                        val meters = LocationUtils.distanceMeters(
                            option.destinationStop.lat,
                            option.destinationStop.lon,
                            destination.lat,
                            destination.lon
                        )
                        option.copy(
                            destinationDistanceMeters = meters,
                            destinationWalkMin = if (meters < 30f) {
                                0
                            } else {
                                LocationUtils.walkingMinutes(
                                    option.destinationStop.lat,
                                    option.destinationStop.lon,
                                    destination.lat,
                                    destination.lon
                                )
                            }
                        )
                    }
                    .sortedWith(
                        compareBy<PlanOption> {
                            (it.arrivalTime ?: Long.MAX_VALUE) +
                                it.destinationWalkMin * 60_000L
                        }
                            .thenBy { if (it.thirdLeg != null) 2 else if (it.secondLeg != null) 1 else 0 }
                    )
                val closeOptions = options
                    .filter { it.destinationDistanceMeters in 0f..500f }
                    .take(3)
                if (closeOptions.isNotEmpty()) {
                    options = (closeOptions + options).distinct().take(15)
                } else {
                    options = options.take(15)
                }
                var timeNote: String? = null
                if (_state.value.timeMode == PlanTimeMode.ARRIVE && target != null) {
                    val deadline = target + 2L * 60L * 1000L
                    val before = options.filter {
                        it.arrivalTime != null && it.arrivalTime <= deadline
                    }
                    if (before.isNotEmpty()) {
                        options = before
                    } else if (options.isNotEmpty()) {
                        timeNote = "Nenhuma opção chega até " +
                            TimeUtils.formatTime(target) +
                            "; mostrando as mais próximas."
                    }
                }

                _state.value = _state.value.copy(
                    loadingOptions = false,
                    options = options,
                    timeNote = timeNote,
                    error = if (options.isEmpty()) {
                        if (destination.nearbyStops.isNotEmpty()) {
                            null
                        } else if (originCity != null && originCity != destination.city) {
                            "Não encontrei uma ligação de ${originCity.label} até ${destination.city.label}. Tente um ponto próximo a um terminal."
                        } else {
                            "Nenhuma rota encontrada para esse destino. Tente um ponto mais próximo de uma parada."
                        }
                    } else {
                        null
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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
            val stop = direction.stops
                .filter { it.id in destination.stopIds }
                .minByOrNull {
                    LocationUtils.distanceMeters(
                        it.lat, it.lon, destination.lat, destination.lon
                    )
                } ?: return@mapNotNull null
            (direction.routeId to direction.dir) to stop
        }
        val destinationKeys = destinationDirections.map { it.first }.toSet()
        val destinationStopByKey = destinationDirections.toMap()
        val spatial = StopSpatialIndex(allStops)

        val origins = allStops
            .map { stop -> stop to LocationUtils.distanceMeters(lat, lon, stop.lat, stop.lon) }
            .filter { it.second <= 2_000f }
            .sortedBy { it.second }
            .take(12)

        val seen = HashSet<String>()
        val perLeg1 = HashMap<String, Int>()
        val candidates = mutableListOf<TransferCandidate>()

        outer@ for ((originStop, originDistance) in origins) {
            val originWalk = LocationUtils.walkingMinutes(
                lat, lon, originStop.lat, originStop.lon
            )
            for (leg1 in directionsByStop[originStop.id].orEmpty()) {
                val originEntry = leg1.stops.firstOrNull { it.id == originStop.id } ?: continue
                val downstream = leg1.stops
                    .filter { it.seq > originEntry.seq }
                    .take(48)
                for (transferOut in downstream) {
                    val nearby = spatial.nearby(
                        transferOut.lat,
                        transferOut.lon,
                        800f
                    ).take(24)
                    for (transferIn in nearby) {
                        val leg2s = directionsByStop[transferIn.id].orEmpty()
                            .filter {
                                (it.routeId to it.dir) in destinationKeys &&
                                    (it.routeId != leg1.routeId || it.dir != leg1.dir)
                            }
                            // At busy terminals there can be many platforms.
                            // Prefer the lines that actually get closest to the
                            // destination instead of the first three found.
                            .sortedBy { direction ->
                                destinationStopByKey[direction.routeId to direction.dir]
                                    ?.let {
                                        LocationUtils.distanceMeters(
                                            it.lat, it.lon,
                                            destination.lat, destination.lon
                                        )
                                    } ?: Float.MAX_VALUE
                            }
                            .take(6)
                        for (leg2 in leg2s) {
                            val leg1Key = "${leg1.routeId}-${leg1.dir}"
                            if ((perLeg1[leg1Key] ?: 0) >= 120) continue
                            val destinationStop = leg2.stops
                                .filter {
                                    it.id in destination.stopIds && it.seq > transferIn.seq
                                }
                                .minByOrNull {
                                    LocationUtils.distanceMeters(
                                        it.lat, it.lon,
                                        destination.lat, destination.lon
                                    )
                                } ?: continue
                            val key = "${leg1.routeId}-${leg1.dir}-${transferOut.id}-" +
                                "${leg2.routeId}-${leg2.dir}-${transferIn.id}"
                            if (!seen.add(key)) continue
                            perLeg1[leg1Key] = (perLeg1[leg1Key] ?: 0) + 1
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
                        }
                    }
                }
            }
        }
        candidates
        }

        // Prefer candidates that leave the passenger closer to the address.
        // A faster bus that drops 1 km away is usually worse than a slightly
        // slower one that drops within 500 m, so the final walk is part of the
        // score. Keep a couple of close candidates even if they are not the
        // absolute fastest, otherwise the top-N cut can discard every option
        // that would avoid a long final walk.
        fun finalMeters(candidate: TransferCandidate): Float =
            LocationUtils.distanceMeters(
                candidate.destinationStop.lat,
                candidate.destinationStop.lon,
                destination.lat,
                destination.lon
            )

        fun finalWalk(candidate: TransferCandidate): Int =
            LocationUtils.walkingMinutes(
                candidate.destinationStop.lat,
                candidate.destinationStop.lon,
                destination.lat,
                destination.lon
            )

        val ranked = candidates.sortedBy { it.estimate + finalWalk(it) }
        val close = ranked.filter { finalMeters(it) <= 500f }.take(2)
        val selected = (close + ranked).distinct().take(limit + close.size)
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
                city = candidate.leg1.city,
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
                city = candidate.leg2.city,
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
            city = candidate.leg1.city,
            routeColor = candidate.leg1.routeColor,
            routeTextColor = candidate.leg1.routeTextColor,
            secondLeg = leg2,
            transferName = candidate.transferIn.title,
            transferWalkMin = candidate.transferWalkMin,
            transferDistanceMeters = LocationUtils.distanceMeters(
                candidate.transferOut.lat,
                candidate.transferOut.lon,
                candidate.transferIn.lat,
                candidate.transferIn.lon
            ),
            arrivalTime = arrival,
            mapLegs = listOf(
                PlanMapLeg(
                    routeShort = candidate.leg1.routeShort,
                    routeName = candidate.leg1.routeName,
                    color = candidate.leg1.routeColor,
                    textColor = candidate.leg1.routeTextColor,
                    points = legPoints(candidate.leg1, candidate.origin.stop, candidate.transferOut),
                    shape = candidate.leg1.shape,
                    stops = legStops(candidate.leg1, candidate.origin.stop, candidate.transferOut)
                ),
                PlanMapLeg(
                    routeShort = candidate.leg2.routeShort,
                    routeName = candidate.leg2.routeName,
                    color = candidate.leg2.routeColor,
                    textColor = candidate.leg2.routeTextColor,
                    points = legPoints(candidate.leg2, candidate.transferIn, candidate.destinationStop),
                    shape = candidate.leg2.shape,
                    stops = legStops(candidate.leg2, candidate.transferIn, candidate.destinationStop)
                )
            )
        )
    }

    private fun nearestIndexedCity(lat: Double, lon: Double): City? {
        var best: City? = null
        var bestDistance = Float.MAX_VALUE
        for (direction in index) {
            for (stop in direction.stops) {
                val distance = LocationUtils.distanceMeters(lat, lon, stop.lat, stop.lon)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = direction.city
                }
            }
        }
        return if (bestDistance <= 5_000f) best else null
    }

    private fun terminalStops(city: City, name: String): List<Stop> =
        index.asSequence()
            .filter { it.city == city }
            .flatMap { it.stops.asSequence() }
            .filter { stop ->
                stop.name.contains(name, ignoreCase = true) ||
                    stop.street.contains(name, ignoreCase = true)
            }
            .distinctBy { it.id }
            .toList()

    /**
     * Cross-city trips need the AMEP metropolitan bridge E21, which is not in
     * the SJP urban feed. This builds options with three legs:
     * local bus to the terminal -> E21 -> local bus in the other city.
     */
    private suspend fun buildCrossCityOptions(
        destination: DestinationCandidate,
        lat: Double,
        lon: Double,
        originCity: City,
        bufferMin: Int,
        now: Long
    ): List<PlanOption> {
        if (originCity == destination.city) return emptyList()
        val forward = originCity == City.SAO_JOSE && destination.city == City.CURITIBA
        val reverse = originCity == City.CURITIBA && destination.city == City.SAO_JOSE
        if (!forward && !reverse) return emptyList()

        val firstCache = HashMap<String, List<PlanOption>>()
        val lastCache = HashMap<String, List<LastLegCandidate>>()
        val out = mutableListOf<PlanOption>()
        for (line in MetropolitanBridge.lines) {
            out += buildBridgeOptions(
                line = line,
                forward = forward,
                destination = destination,
                lat = lat,
                lon = lon,
                originCity = originCity,
                bufferMin = bufferMin,
                now = now,
                firstCache = firstCache,
                lastCache = lastCache
            )
        }
        return out
            .sortedBy { it.arrivalTime ?: Long.MAX_VALUE }
            .take(40)
    }

    private suspend fun buildBridgeOptions(
        line: MetropolitanLine,
        forward: Boolean,
        destination: DestinationCandidate,
        lat: Double,
        lon: Double,
        originCity: City,
        bufferMin: Int,
        now: Long,
        firstCache: MutableMap<String, List<PlanOption>>,
        lastCache: MutableMap<String, List<LastLegCandidate>>
    ): List<PlanOption> {
        val fromCity = originCity
        val toCity = destination.city
        val fromTerminal = if (forward) line.sjpTerminal else line.cwbTerminal
        val toTerminal = if (forward) line.cwbTerminal else line.sjpTerminal
        val fromStops = terminalStops(fromCity, fromTerminal.matchName)
        val toStops = terminalStops(toCity, toTerminal.matchName)
        if (fromStops.isEmpty() || toStops.isEmpty()) return emptyList()
        val fromStop = fromStops.minByOrNull {
            LocationUtils.distanceMeters(
                fromTerminal.lat, fromTerminal.lon, it.lat, it.lon
            )
        } ?: return emptyList()
        val toStop = toStops.minByOrNull {
            LocationUtils.distanceMeters(
                toTerminal.lat, toTerminal.lon, it.lat, it.lon
            )
        } ?: return emptyList()

        val firstKey = "${fromCity.key}|${fromTerminal.key}"
        val firstOptions = firstCache[firstKey] ?: run {
            val fromPlatforms = fromStops.filter {
                LocationUtils.distanceMeters(
                    fromStop.lat, fromStop.lon, it.lat, it.lon
                ) <= 350f
            }
            val fromPlatformIds = fromPlatforms.map { it.id }.toSet()
            val firstCandidates = withContext(Dispatchers.Default) {
                index.asSequence()
                    .filter { it.city == fromCity }
                    .mapNotNull { direction ->
                        val terminalStop = direction.stops.firstOrNull {
                            it.id in fromPlatformIds
                        } ?: return@mapNotNull null
                        val origin = direction.stops.asSequence()
                            .filter { it.seq < terminalStop.seq }
                            .map { stop ->
                                stop to LocationUtils.distanceMeters(
                                    lat, lon, stop.lat, stop.lon
                                )
                            }
                            .filter { it.second <= 2_000f }
                            .minByOrNull { it.second } ?: return@mapNotNull null
                        OriginCandidate(
                            direction,
                            origin.first,
                            terminalStop,
                            origin.second
                        )
                    }
                    .sortedBy { it.distance }
                    .take(6)
                    .toList()
            }
            val built = coroutineScope {
                val semaphore = Semaphore(4)
                firstCandidates.map { candidate ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            buildOption(candidate, lat, lon, bufferMin, now)
                        }
                    }
                }.awaitAll()
            }.filterNotNull()
            firstCache[firstKey] = built
            built
        }

        val lastKey = "${toCity.key}|${toTerminal.key}"
        val lastCandidates = lastCache[lastKey] ?: run {
            val toPlatforms = toStops.filter {
                LocationUtils.distanceMeters(
                    toStop.lat, toStop.lon, it.lat, it.lon
                ) <= 350f
            }
            val toPlatformIds = toPlatforms.map { it.id }.toSet()
            val built = withContext(Dispatchers.Default) {
                index.asSequence()
                    .filter { it.city == toCity }
                    .mapNotNull { direction ->
                        val board = direction.stops.firstOrNull {
                            it.id in toPlatformIds
                        } ?: return@mapNotNull null
                        val target = direction.stops
                            .filter { it.id in destination.stopIds && it.seq > board.seq }
                            .minByOrNull {
                                LocationUtils.distanceMeters(
                                    it.lat, it.lon, destination.lat, destination.lon
                                )
                            } ?: return@mapNotNull null
                        val ride = (target.scheduledSeconds() -
                            board.scheduledSeconds()).coerceAtLeast(0) / 60
                        LastLegCandidate(direction, board, target, ride)
                    }
                    .sortedBy { it.rideMinutes }
                    .take(8)
                    .toList()
            }
            lastCache[lastKey] = built
            built
        }

        val out = mutableListOf<PlanOption>()
        val seen = HashSet<String>()

        suspend fun combine(
            first: PlanOption?,
            bridgeDeparture: Long,
            terminalWalkMin: Int,
            homeWalkMin: Int,
            homeWalkMeters: Float
        ) {
            val bridgeLeg = PlanLeg(
                routeId = line.routeId,
                routeShort = line.shortName,
                routeName = line.name,
                direction = if (forward) 0 else 1,
                headsign = toTerminal.displayName,
                fromStop = fromStop,
                toStop = toStop,
                departure = bridgeDeparture,
                rideMinutes = line.rideMinutes,
                live = false,
                routeColor = line.color,
                routeTextColor = line.textColor,
                metropolitan = true
            )
            val bridgeArrival = bridgeDeparture + line.rideMinutes * 60_000L
            val lastLegs = coroutineScope {
                val semaphore = Semaphore(4)
                lastCandidates.map { candidate ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            buildCrossCityLastLeg(candidate, toStop, bridgeArrival)
                        }
                    }
                }.awaitAll()
            }.filterNotNull()
            val last = lastLegs.minByOrNull {
                it.departure + it.rideMinutes * 60_000L
            } ?: return
            val lastWalk = LocationUtils.walkingMinutes(
                toStop.lat, toStop.lon, last.fromStop.lat, last.fromStop.lon
            )
            val lastWalkMeters = LocationUtils.distanceMeters(
                toStop.lat, toStop.lon, last.fromStop.lat, last.fromStop.lon
            )
            val key = listOf(
                line.shortName,
                first?.routeShort ?: "-",
                first?.nextTime ?: bridgeDeparture,
                bridgeDeparture,
                last.routeShort,
                last.departure
            ).joinToString("-")
            if (!seen.add(key)) return
            val arrival = last.departure + last.rideMinutes * 60_000L
            val lastCandidate = lastCandidates.firstOrNull {
                it.direction.routeId == last.routeId &&
                    it.fromStop.id == last.fromStop.id &&
                    it.toStop.id == last.toStop.id
            }
            val lastPoints = lastCandidate?.let {
                legPoints(it.direction, it.fromStop, it.toStop)
            } ?: listOf(
                last.fromStop.lat to last.fromStop.lon,
                last.toStop.lat to last.toStop.lon
            )
            val bridgeDirection = MetropolitanGuide.best(line.shortName, fromStop, toStop)
            val bridgeShape = bridgeDirection?.shape
                ?: MetropolitanShapes.shape(line.shortName)
            val bridgeStops = bridgeDirection?.let {
                MetropolitanGuide.slice(it, fromStop, toStop)
            } ?: listOf(fromStop, toStop)
            val bridgeMapLeg = PlanMapLeg(
                routeShort = line.shortName,
                routeName = line.name,
                color = line.color,
                textColor = line.textColor,
                points = listOf(
                    fromStop.lat to fromStop.lon,
                    toStop.lat to toStop.lon
                ),
                stops = bridgeStops,
                shape = bridgeShape
            )
            val lastMapLeg = PlanMapLeg(
                routeShort = last.routeShort,
                routeName = lastCandidate?.direction?.routeName ?: last.routeName,
                color = last.routeColor,
                textColor = last.routeTextColor,
                points = lastPoints,
                shape = lastCandidate?.direction?.shape,
                stops = lastCandidate?.let {
                    legStops(it.direction, it.fromStop, it.toStop)
                } ?: listOf(last.fromStop, last.toStop)
            )
            out.add(
                if (first != null) {
                    PlanOption(
                        routeId = first.routeId,
                        routeShort = first.routeShort,
                        routeName = first.routeName,
                        direction = first.direction,
                        headsign = first.headsign,
                        originStop = first.originStop,
                        destinationStop = last.toStop,
                        distanceMeters = first.distanceMeters,
                        walkMin = first.walkMin,
                        nextTime = first.nextTime,
                        leaveAt = first.leaveAt,
                        live = first.live,
                        rideMinutes = first.rideMinutes,
                        vehicleId = first.vehicleId,
                        city = first.city,
                        routeColor = first.routeColor,
                        routeTextColor = first.routeTextColor,
                        secondLeg = bridgeLeg,
                        transferName = fromStop.title,
                        transferWalkMin = terminalWalkMin,
                        transferDistanceMeters = LocationUtils.distanceMeters(
                            first.destinationStop.lat,
                            first.destinationStop.lon,
                            fromStop.lat,
                            fromStop.lon
                        ),
                        thirdLeg = last,
                        transferName2 = last.fromStop.title,
                        transferWalkMin2 = lastWalk,
                        transferDistanceMeters2 = lastWalkMeters,
                        arrivalTime = arrival,
                        mapLegs = first.mapLegs + bridgeMapLeg + lastMapLeg
                    )
                } else {
                    PlanOption(
                        routeId = line.routeId,
                        routeShort = line.shortName,
                        routeName = line.name,
                        direction = bridgeLeg.direction,
                        headsign = bridgeLeg.headsign,
                        originStop = fromStop,
                        destinationStop = last.toStop,
                        distanceMeters = homeWalkMeters,
                        walkMin = homeWalkMin,
                        nextTime = bridgeDeparture,
                        leaveAt = bridgeDeparture -
                            (homeWalkMin + bufferMin) * 60_000L,
                        live = false,
                        rideMinutes = line.rideMinutes,
                        city = fromCity,
                        routeColor = line.color,
                        routeTextColor = line.textColor,
                        secondLeg = last,
                        transferName = toStop.title,
                        transferWalkMin = lastWalk,
                        transferDistanceMeters = lastWalkMeters,
                        arrivalTime = arrival,
                        mapLegs = listOf(bridgeMapLeg, lastMapLeg)
                    )
                }
            )
        }

        for (first in firstOptions) {
            val arrival = first.arrivalTime ?: continue
            val walk = LocationUtils.walkingMinutes(
                first.destinationStop.lat,
                first.destinationStop.lon,
                fromStop.lat,
                fromStop.lon
            )
            val earliest = arrival + (walk + 2) * 60_000L
            val bridgeDeparture = MetropolitanBridge.nextDeparture(
                line, forward, earliest
            ) ?: continue
            combine(first, bridgeDeparture, walk, first.walkMin, first.distanceMeters)
        }

        val walkMeters = LocationUtils.distanceMeters(
            lat, lon, fromStop.lat, fromStop.lon
        )
        if (walkMeters <= 1_200f) {
            val walkMin = LocationUtils.walkingMinutes(
                lat, lon, fromStop.lat, fromStop.lon
            )
            val earliest = now + (walkMin + bufferMin) * 60_000L
            val bridgeDeparture = MetropolitanBridge.nextDeparture(
                line, forward, earliest
            )
            if (bridgeDeparture != null) {
                combine(null, bridgeDeparture, walkMin, walkMin, walkMeters)

                // E21/E11/E12/E32 + up to two CWB lines. This gives options that
                // drop the passenger closer to the address when a direct bus
                // from the terminal would leave a long final walk.
                val bridgeDirection = MetropolitanGuide.best(
                    line.shortName, fromStop, toStop
                )
                val bridgeShape = bridgeDirection?.shape
                    ?: MetropolitanShapes.shape(line.shortName)
                val bridgeStops = bridgeDirection?.let {
                    MetropolitanGuide.slice(it, fromStop, toStop)
                } ?: listOf(fromStop, toStop)
                val bridgeLeg = PlanLeg(
                    routeId = line.routeId,
                    routeShort = line.shortName,
                    routeName = line.name,
                    direction = if (forward) 0 else 1,
                    headsign = toTerminal.displayName,
                    fromStop = fromStop,
                    toStop = toStop,
                    departure = bridgeDeparture,
                    rideMinutes = line.rideMinutes,
                    live = false,
                    routeColor = line.color,
                    routeTextColor = line.textColor,
                    metropolitan = true
                )
                val bridgeMapLeg = PlanMapLeg(
                    routeShort = line.shortName,
                    routeName = line.name,
                    color = line.color,
                    textColor = line.textColor,
                    points = listOf(
                        fromStop.lat to fromStop.lon,
                        toStop.lat to toStop.lon
                    ),
                    stops = bridgeStops,
                    shape = bridgeShape
                )
                val bridgeArrival = bridgeDeparture + line.rideMinutes * 60_000L
                val cwbOptions = buildTransferOptions(
                    destination = destination,
                    lat = toStop.lat,
                    lon = toStop.lon,
                    bufferMin = bufferMin,
                    now = bridgeArrival,
                    limit = 4
                )
                for (cwb in cwbOptions) {
                    val cwbSecond = cwb.secondLeg ?: continue
                    val cwbFirstTo = cwb.mapLegs.firstOrNull()
                        ?.stops?.lastOrNull()
                        ?: cwbSecond.fromStop
                    val cwbFirst = PlanLeg(
                        routeId = cwb.routeId,
                        routeShort = cwb.routeShort,
                        routeName = cwb.routeName,
                        direction = cwb.direction,
                        headsign = cwb.headsign,
                        fromStop = cwb.originStop,
                        toStop = cwbFirstTo,
                        departure = cwb.nextTime ?: bridgeArrival,
                        rideMinutes = cwb.rideMinutes,
                        live = cwb.live,
                        vehicleId = cwb.vehicleId,
                        routeColor = cwb.routeColor,
                        routeTextColor = cwb.routeTextColor
                    )
                    out.add(
                        PlanOption(
                            routeId = line.routeId,
                            routeShort = line.shortName,
                            routeName = line.name,
                            direction = bridgeLeg.direction,
                            headsign = bridgeLeg.headsign,
                            originStop = fromStop,
                            destinationStop = cwb.destinationStop,
                            distanceMeters = walkMeters,
                            walkMin = walkMin,
                            nextTime = bridgeDeparture,
                            leaveAt = bridgeDeparture -
                                (walkMin + bufferMin) * 60_000L,
                            live = false,
                            rideMinutes = line.rideMinutes,
                            city = fromCity,
                            routeColor = line.color,
                            routeTextColor = line.textColor,
                            secondLeg = cwbFirst,
                            transferName = toStop.title,
                            transferWalkMin = cwb.walkMin,
                            transferDistanceMeters = LocationUtils.distanceMeters(
                                toStop.lat, toStop.lon,
                                cwb.originStop.lat, cwb.originStop.lon
                            ),
                            thirdLeg = cwbSecond,
                            transferName2 = cwb.transferName,
                            transferWalkMin2 = cwb.transferWalkMin,
                            transferDistanceMeters2 = cwb.transferDistanceMeters,
                            arrivalTime = cwb.arrivalTime,
                            mapLegs = listOf(bridgeMapLeg) + cwb.mapLegs
                        )
                    )
                }
            }
        }

        return out
    }

    private suspend fun buildCrossCityLastLeg(
        candidate: LastLegCandidate,
        bridgeStop: Stop,
        bridgeArrival: Long
    ): PlanLeg? {
        val walkMin = LocationUtils.walkingMinutes(
            bridgeStop.lat,
            bridgeStop.lon,
            candidate.fromStop.lat,
            candidate.fromStop.lon
        )
        val earliest = bridgeArrival + (walkMin + 2) * 60_000L
        val departures = runCatching {
            TransitApi.departures(
                context = getApplication(),
                city = candidate.direction.city,
                stopId = candidate.fromStop.id,
                routeId = candidate.direction.routeId,
                routeShortName = candidate.direction.routeShort,
                after = earliest
            )
        }.getOrNull().orEmpty()
            .filter {
                it.tripId in candidate.direction.tripIds ||
                    candidate.direction.tripIds.isEmpty()
            }
            .filter { it.time >= earliest }
        val next = departures.minByOrNull { it.time } ?: return null
        val ride = (candidate.toStop.scheduledSeconds() -
            candidate.fromStop.scheduledSeconds()).coerceAtLeast(0) / 60
        return PlanLeg(
            routeId = candidate.direction.routeId,
            routeShort = candidate.direction.routeShort,
            routeName = candidate.direction.routeName,
            direction = candidate.direction.dir,
            headsign = candidate.direction.headsign,
            fromStop = candidate.fromStop,
            toStop = candidate.toStop,
            departure = next.time,
            rideMinutes = ride,
            live = next.live,
            vehicleId = next.vehicleId,
            routeColor = candidate.direction.routeColor,
            routeTextColor = candidate.direction.routeTextColor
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
                city = direction.city,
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
            city = direction.city,
            routeColor = direction.routeColor,
            routeTextColor = direction.routeTextColor,
            arrivalTime = next.time + ride * 60_000L,
            mapLegs = listOf(
                PlanMapLeg(
                    routeShort = direction.routeShort,
                    routeName = direction.routeName,
                    color = direction.routeColor,
                    textColor = direction.routeTextColor,
                    points = legPoints(direction, candidate.originStop, candidate.destinationStop),
                    shape = direction.shape,
                    stops = legStops(direction, candidate.originStop, candidate.destinationStop)
                )
            )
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

    private fun legStops(
        direction: IndexedDirection,
        from: Stop,
        to: Stop
    ): List<Stop> {
        val fromIndex = direction.stops.indexOfFirst { it.id == from.id }
        val toIndex = direction.stops.indexOfFirst { it.id == to.id }
        return if (fromIndex >= 0 && toIndex >= fromIndex) {
            direction.stops.subList(fromIndex, toIndex + 1)
        } else {
            listOf(from, to)
        }
    }

    private fun legPoints(
        direction: IndexedDirection,
        from: Stop,
        to: Stop
    ): List<Pair<Double, Double>> =
        legStops(direction, from, to).map { it.lat to it.lon }

    private data class LastLegCandidate(
        val direction: IndexedDirection,
        val fromStop: Stop,
        val toStop: Stop,
        val rideMinutes: Int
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
