package br.dev.nibus

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.dev.nibus.data.BusRoute
import br.dev.nibus.data.Departure
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.MobilibusApi
import br.dev.nibus.data.RouteDirection
import br.dev.nibus.data.Stop
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.data.Vehicle
import br.dev.nibus.notify.LeaveAlarm
import br.dev.nibus.util.LocationUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class UiState(
    val loadingRoutes: Boolean = true,
    val refreshing: Boolean = false,
    val routes: List<BusRoute> = emptyList(),
    val favorites: List<Favorite> = emptyList(),
    val activeId: String? = null,
    val active: Favorite? = null,
    val direction: RouteDirection? = null,
    val departures: List<Departure> = emptyList(),
    val vehicles: List<Vehicle> = emptyList(),
    val error: String? = null,
    val now: Long = System.currentTimeMillis(),
    val walkMin: Int = 6,
    val bufferMin: Int = 2,
    val refreshSec: Int = 15,
    val userLat: Double? = null,
    val userLon: Double? = null,
    val distanceToStop: Float? = null,
    val lastUpdated: Long? = null,
    val setupRoute: BusRoute? = null,
    val setupDirections: List<RouteDirection> = emptyList(),
    val setupDirection: RouteDirection? = null,
    val setupLoading: Boolean = false,
    val setupError: String? = null
) {
    val nextArrival: Departure? get() = departures.firstOrNull()

    /**
     * The bus worth showing is the first one the user can still reach:
     * departure time minus walking time and safety buffer must be in the future.
     */
    val next: Departure?
        get() {
            val leaveWindow = (walkMin + bufferMin) * 60_000L
            return departures.firstOrNull { it.time - leaveWindow > now + 10_000L }
                ?: nextArrival
        }

    val missedNext: Boolean
        get() {
            val arrival = nextArrival ?: return false
            val featured = next ?: return false
            return featured.id != arrival.id
        }

    val nextMinutes: Int?
        get() = next?.let { TimeUtils.minutesUntil(it.time, now) }

    val leaveAt: Long?
        get() = next?.let { it.time - (walkMin + bufferMin) * 60_000L }

    val shouldLeaveNow: Boolean
        get() = leaveAt?.let { it <= now } ?: false

    val distanceLabel: String?
        get() = distanceToStop?.let { LocationUtils.formatDistance(it) }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = Store(application)
    private val directionCache = mutableMapOf<Int, List<RouteDirection>>()
    private var lastAttempt = 0L

    @Volatile
    private var foreground = true

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(
        UiState(
            walkMin = store.walkMin,
            bufferMin = store.bufferMin,
            refreshSec = store.refreshSec
        )
    )
    val state: kotlinx.coroutines.flow.StateFlow<UiState> = _state

    init {
        val saved = store.favorites()
        val active = saved.firstOrNull { it.id == store.activeId } ?: saved.firstOrNull()
        _state.value = _state.value.copy(
            favorites = saved,
            activeId = active?.id,
            active = active,
            walkMin = active?.walkMin ?: store.walkMin
        )
        loadRoutes()
        if (active != null) {
            store.activeId = active.id
            activate(active)
        }
        viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                if (!foreground) continue
                val now = System.currentTimeMillis()
                _state.value = _state.value.copy(now = now)
                val current = _state.value
                if (current.active != null &&
                    !current.refreshing &&
                    now - lastAttempt >= current.refreshSec * 1_000L
                ) {
                    refresh()
                }
            }
        }
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) {
            lastAttempt = 0L
            _state.value = _state.value.copy(now = System.currentTimeMillis())
            refresh()
        }
    }

    private fun loadRoutes() {
        viewModelScope.launch {
            try {
                val routes = MobilibusApi.routes()
                _state.value = _state.value.copy(routes = routes, loadingRoutes = false)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loadingRoutes = false,
                    error = e.message ?: "Não foi possível carregar as linhas"
                )
            }
        }
    }

    fun retryRoutes() {
        _state.value = _state.value.copy(loadingRoutes = true, error = null)
        loadRoutes()
    }

    private fun activate(favorite: Favorite) {
        val s = _state.value
        val distance = if (s.userLat != null && s.userLon != null) {
            LocationUtils.distanceMeters(
                s.userLat,
                s.userLon,
                favorite.stopLat,
                favorite.stopLon
            )
        } else {
            null
        }
        _state.value = s.copy(
            active = favorite,
            activeId = favorite.id,
            departures = emptyList(),
            vehicles = emptyList(),
            direction = null,
            error = null,
            walkMin = favorite.walkMin,
            distanceToStop = distance
        )
        viewModelScope.launch {
            try {
                val dirs = directionsFor(favorite.routeId)
                val dir = dirs.firstOrNull { it.dir == favorite.direction }
                    ?: dirs.firstOrNull()
                _state.value = _state.value.copy(direction = dir)
            } catch (_: Exception) {
                // The map/route line is optional; departures still work.
            }
            refresh()
        }
    }

    private suspend fun directionsFor(routeId: Int): List<RouteDirection> {
        directionCache[routeId]?.let { return it }
        val dirs = MobilibusApi.directions(routeId)
        directionCache[routeId] = dirs
        return dirs
    }

    fun refresh() {
        val snapshot = _state.value
        val favorite = snapshot.active ?: return
        if (snapshot.refreshing) return
        lastAttempt = System.currentTimeMillis()
        _state.value = snapshot.copy(refreshing = true)

        viewModelScope.launch {
            val currentDir = _state.value.direction
            val depsResult = runCatching {
                MobilibusApi.departures(
                    stopId = favorite.stopId,
                    routeId = favorite.routeId,
                    routeShortName = favorite.routeShort
                )
            }
            val vehiclesResult = runCatching {
                MobilibusApi.vehicles(favorite.routeShort)
            }

            val now = System.currentTimeMillis()
            val allDepartures = depsResult.getOrNull().orEmpty()
            val dir = currentDir ?: _state.value.direction
            val filtered = if (dir != null && dir.tripIds.isNotEmpty()) {
                allDepartures.filter { it.tripId in dir.tripIds }
            } else {
                allDepartures
            }
            val departures = filtered
                .filter { it.time > now - 45_000 }
                .take(12)

            val allVehicles = vehiclesResult.getOrNull().orEmpty()
            val vehicles = if (dir != null && dir.tripIds.isNotEmpty()) {
                allVehicles.filter { it.tripId in dir.tripIds }
            } else {
                allVehicles
            }

            val error = when {
                depsResult.isFailure && vehiclesResult.isFailure ->
                    depsResult.exceptionOrNull()?.message ?: "Falha ao atualizar"
                depsResult.isFailure ->
                    "Previsões indisponíveis: ${depsResult.exceptionOrNull()?.message.orEmpty()}"
                else -> null
            }

            _state.value = _state.value.copy(
                refreshing = false,
                departures = departures,
                vehicles = if (vehicles.isEmpty()) allVehicles else vehicles,
                error = error,
                lastUpdated = if (depsResult.isSuccess) now else _state.value.lastUpdated
            )
        }
    }

    fun setActive(favorite: Favorite) {
        store.activeId = favorite.id
        activate(favorite)
    }

    fun deleteFavorite(favorite: Favorite) {
        LeaveAlarm.cancel(getApplication(), favorite)
        val remaining = _state.value.favorites.filterNot { it.id == favorite.id }
        store.saveFavorites(remaining)
        val newActive = when {
            _state.value.activeId != favorite.id -> remaining.firstOrNull { it.id == _state.value.activeId }
            else -> remaining.firstOrNull()
        }
        store.activeId = newActive?.id
        _state.value = _state.value.copy(
            favorites = remaining,
            activeId = newActive?.id,
            active = newActive,
            departures = if (newActive == null) emptyList() else _state.value.departures,
            vehicles = if (newActive == null) emptyList() else _state.value.vehicles
        )
        if (newActive != null) activate(newActive) else {
            _state.value = _state.value.copy(departures = emptyList(), vehicles = emptyList())
        }
    }

    fun setWalkMin(minutes: Int) {
        val value = minutes.coerceIn(0, 45)
        store.walkMin = value
        val active = _state.value.active?.copy(walkMin = value)
        val favorites = _state.value.favorites.map {
            if (it.id == active?.id) active else it
        }
        store.saveFavorites(favorites)
        _state.value = _state.value.copy(walkMin = value, active = active, favorites = favorites)
    }

    fun setBufferMin(minutes: Int) {
        val value = minutes.coerceIn(0, 15)
        store.bufferMin = value
        _state.value = _state.value.copy(bufferMin = value)
    }

    fun setRefreshSec(seconds: Int) {
        val value = seconds.coerceIn(10, 60)
        store.refreshSec = value
        _state.value = _state.value.copy(refreshSec = value)
    }

    fun updateLocation(): Boolean {
        val location = LocationUtils.lastKnown(getApplication()) ?: return false
        val active = _state.value.active
        val distance = active?.let {
            LocationUtils.distanceMeters(location.latitude, location.longitude, it.stopLat, it.stopLon)
        }
        val walk = active?.let {
            LocationUtils.walkingMinutes(location.latitude, location.longitude, it.stopLat, it.stopLon)
        }
        _state.value = _state.value.copy(
            userLat = location.latitude,
            userLon = location.longitude,
            distanceToStop = distance
        )
        if (walk != null) setWalkMin(walk)
        return true
    }

    fun clearLocation() {
        _state.value = _state.value.copy(userLat = null, userLon = null, distanceToStop = null)
    }

    // ---------- Setup flow ----------

    fun startSetup() {
        _state.value = _state.value.copy(
            setupRoute = null,
            setupDirections = emptyList(),
            setupDirection = null,
            setupLoading = false,
            setupError = null
        )
    }

    fun chooseSetupRoute(route: BusRoute) {
        _state.value = _state.value.copy(
            setupRoute = route,
            setupDirections = emptyList(),
            setupDirection = null,
            setupLoading = true,
            setupError = null
        )
        viewModelScope.launch {
            try {
                val dirs = directionsFor(route.id)
                _state.value = _state.value.copy(
                    setupDirections = dirs,
                    setupLoading = false,
                    setupError = if (dirs.isEmpty()) "Nenhuma direção encontrada" else null
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    setupLoading = false,
                    setupError = e.message ?: "Falha ao carregar os horários"
                )
            }
        }
    }

    fun chooseSetupDirection(direction: RouteDirection) {
        _state.value = _state.value.copy(setupDirection = direction)
    }

    fun backSetup() {
        val s = _state.value
        _state.value = when {
            s.setupDirection != null -> s.copy(setupDirection = null)
            s.setupRoute != null -> s.copy(
                setupRoute = null,
                setupDirections = emptyList(),
                setupError = null
            )
            else -> s
        }
    }

    fun saveSetup(stop: Stop) {
        val s = _state.value
        val route = s.setupRoute ?: return
        val direction = s.setupDirection ?: return
        val favorite = Favorite(
            id = UUID.randomUUID().toString(),
            routeId = route.id,
            routeShort = route.shortName,
            routeName = route.displayName,
            direction = direction.dir,
            headsign = direction.headsign,
            stopId = stop.id,
            stopName = stop.title,
            stopStreet = stop.subtitle,
            stopLat = stop.lat,
            stopLon = stop.lon,
            walkMin = s.walkMin
        )
        val favorites = s.favorites + favorite
        store.saveFavorites(favorites)
        store.activeId = favorite.id
        _state.value = s.copy(
            favorites = favorites,
            activeId = favorite.id,
            setupRoute = null,
            setupDirections = emptyList(),
            setupDirection = null,
            setupLoading = false,
            setupError = null
        )
        activate(favorite)
        if (s.userLat != null && s.userLon != null) {
            val walk = LocationUtils.walkingMinutes(
                s.userLat, s.userLon, stop.lat, stop.lon
            )
            setWalkMin(walk)
        }
    }

    fun updateActiveFavorite(transform: (Favorite) -> Favorite) {
        val s = _state.value
        val active = s.active ?: return
        val updated = transform(active)
        val favorites = s.favorites.map { if (it.id == updated.id) updated else it }
        store.saveFavorites(favorites)
        _state.value = s.copy(active = updated, favorites = favorites)
        activate(updated)
    }
}
