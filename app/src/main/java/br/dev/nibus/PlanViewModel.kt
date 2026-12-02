package br.dev.nibus

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.dev.nibus.data.DestinationCandidate
import br.dev.nibus.data.IndexedDirection
import br.dev.nibus.data.MobilibusApi
import br.dev.nibus.data.NextBus
import br.dev.nibus.data.PlanOption
import br.dev.nibus.data.StopIndexRepository
import br.dev.nibus.data.Stop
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
    val originLon: Double? = null
) {
    val hasLocation: Boolean get() = originLat != null && originLon != null
}

class PlanViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(PlanState())
    val state: StateFlow<PlanState> = _state

    private var index: List<IndexedDirection> = emptyList()
    private var searchJob: Job? = null
    private var loadJob: Job? = null

    init {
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
                    force = force
                ) { done, total ->
                    _state.value = _state.value.copy(
                        indexProgress = done,
                        indexTotal = total
                    )
                }
                index = loaded
                _state.value = _state.value.copy(
                    loadingIndex = false,
                    indexReady = true,
                    indexProgress = loaded.size,
                    indexTotal = loaded.size,
                    indexError = null
                )
                if (_state.value.query.length >= 2) {
                    search(_state.value.query)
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
        _state.value = _state.value.copy(query = query)
        searchJob?.cancel()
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
            delay(280)
            search(query)
        }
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

    private suspend fun search(query: String) {
        val q = query.normalize()
        val grouped = LinkedHashMap<String, DestinationCandidate>()
        val routesByKey = HashMap<String, MutableSet<String>>()
        val stopsByKey = HashMap<String, MutableSet<Long>>()

        for (direction in index) {
            for (stop in direction.stops) {
                if (!stop.title.normalize().contains(q) &&
                    !stop.subtitle.normalize().contains(q) &&
                    !stop.name.normalize().contains(q)
                ) {
                    continue
                }
                val key = stop.title.normalize()
                routesByKey.getOrPut(key) { mutableSetOf() }.add(direction.routeShort)
                stopsByKey.getOrPut(key) { mutableSetOf() }.add(stop.id)
                val existing = grouped[key]
                if (existing == null) {
                    grouped[key] = DestinationCandidate(
                        stopId = stop.id,
                        name = stop.title,
                        street = stop.subtitle,
                        lat = stop.lat,
                        lon = stop.lon,
                        routes = emptyList(),
                        stopIds = listOf(stop.id)
                    )
                }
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

        _state.value = _state.value.copy(
            candidates = candidates,
            selected = null,
            options = emptyList(),
            error = null
        )
    }

    private fun loadOptions(destination: DestinationCandidate, lat: Double, lon: Double) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingOptions = true, error = null, options = emptyList())
            try {
                val buffer = br.dev.nibus.data.Store(getApplication()).bufferMin
                val now = System.currentTimeMillis()
                val candidates = mutableListOf<OriginCandidate>()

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
                    candidates.add(
                        OriginCandidate(
                            direction = direction,
                            originStop = origin.first,
                            distance = origin.second,
                            destinationStop = destinationStop
                        )
                    )
                }

                val semaphore = Semaphore(5)
                val options = coroutineScope {
                    candidates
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
                    .sortedWith(
                        compareBy<PlanOption> { it.leaveAt ?: Long.MAX_VALUE }
                            .thenBy { it.distanceMeters }
                    )

                _state.value = _state.value.copy(
                    loadingOptions = false,
                    options = options,
                    error = if (options.isEmpty()) {
                        "Nenhuma linha direta com previsão encontrada para esse destino. Tente outro ponto."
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

    private suspend fun buildOption(
        candidate: OriginCandidate,
        lat: Double,
        lon: Double,
        bufferMin: Int,
        now: Long
    ): PlanOption? {
        val direction = candidate.direction
        val departures = runCatching {
            MobilibusApi.departures(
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
            rideMinutes = ride
        )
    }

    private data class OriginCandidate(
        val direction: IndexedDirection,
        val originStop: Stop,
        val destinationStop: Stop,
        val distance: Float
    )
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
