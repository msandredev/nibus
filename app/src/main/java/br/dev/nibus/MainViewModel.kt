package br.dev.nibus

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.dev.nibus.data.BusRoute
import br.dev.nibus.data.City
import br.dev.nibus.data.Departure
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.TransitApi
import br.dev.nibus.data.MetropolitanBridge
import br.dev.nibus.data.NextBus
import br.dev.nibus.data.PlanOption
import br.dev.nibus.data.RouteDirection
import br.dev.nibus.data.Stop
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.data.Vehicle
import br.dev.nibus.notify.AutoAlertScheduler
import br.dev.nibus.notify.LeaveAlarm
import br.dev.nibus.util.LocationTracker
import br.dev.nibus.util.LocationUtils
import br.dev.nibus.widget.WidgetUpdater
import br.dev.nibus.work.TransitScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class MapVehicleDetails(
    val vehicle: Vehicle,
    val route: BusRoute? = null,
    val direction: RouteDirection? = null,
    val stop: Stop? = null,
    val walkMin: Int? = null,
    val departures: List<Departure> = emptyList()
)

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
    val mapVehicles: List<Vehicle> = emptyList(),
    val mapLoading: Boolean = false,
    val mapRouteFilter: String? = null,
    val mapDirection: RouteDirection? = null,
    val mapVehicleDetails: MapVehicleDetails? = null,
    val error: String? = null,
    val now: Long = System.currentTimeMillis(),
    val walkMin: Int = 6,
    val bufferMin: Int = 2,
    val refreshSec: Int = 15,
    val userLat: Double? = null,
    val userLon: Double? = null,
    val distanceToStop: Float? = null,
    val locationUpdatedAt: Long? = null,
    val useLocation: Boolean = true,
    val autoAlerts: Boolean = false,
    val city: City = City.SAO_JOSE,
    val urbsCode: String = "",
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
        get() = NextBus.featured(departures, walkMin, bufferMin, now)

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
    private var lastMapAttempt = 0L
    private var mapJob: kotlinx.coroutines.Job? = null
    private var city: City = City.fromKey(store.city)
    private var autoCityApplied = false

    @Volatile
    private var foreground = true
    private var locationTracker: LocationTracker? = null

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(
        UiState(
            walkMin = store.walkMin,
            bufferMin = store.bufferMin,
            refreshSec = store.refreshSec,
            useLocation = store.useLocation,
            autoAlerts = store.autoAlerts,
            city = city,
            urbsCode = store.urbsCode
        )
    )
    val state: kotlinx.coroutines.flow.StateFlow<UiState> = _state

    init {
        val saved = store.favorites()
        val active = saved.firstOrNull { it.id == store.activeId } ?: saved.firstOrNull()
        if (active != null) {
            city = City.fromKey(active.city)
            store.city = city.key
        }
        _state.value = _state.value.copy(
            city = city,
            favorites = saved,
            activeId = active?.id,
            active = active,
            walkMin = active?.walkMin ?: store.walkMin
        )
        loadRoutes()
        refreshMap()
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
                if (!current.mapLoading &&
                    current.routes.isNotEmpty() &&
                    now - lastMapAttempt >= current.refreshSec * 1_000L
                ) {
                    refreshMap()
                }
            }
        }
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) {
            startLocationTracking()
            lastAttempt = 0L
            lastMapAttempt = 0L
            _state.value = _state.value.copy(now = System.currentTimeMillis())
            refresh()
            refreshMap()
        } else {
            stopLocationTracking()
        }
    }

    fun startLocationTracking() {
        if (!LocationUtils.hasPermission(getApplication())) return
        if (locationTracker == null) {
            locationTracker = LocationTracker(getApplication()) { location ->
                applyLocation(location)
            }
        }
        // Use the cached fix right away. Waiting for a fresh GPS fix can take
        // minutes indoors and used to make the planner think there was no
        // location even though permission had already been granted.
        LocationUtils.lastKnown(getApplication())?.let { applyLocation(it) }
        locationTracker?.start()
    }

    fun stopLocationTracking() {
        locationTracker?.stop()
    }

    fun onLocationPermissionGranted() {
        startLocationTracking()
        LocationUtils.lastKnown(getApplication())?.let { applyLocation(it) }
    }

    private fun applyLocation(location: Location) {
        val s = _state.value
        val favorite = s.active
        val distance = favorite?.let {
            LocationUtils.distanceMeters(
                location.latitude,
                location.longitude,
                it.stopLat,
                it.stopLon
            )
        }
        var walk = s.walkMin
        if (s.useLocation && favorite != null) {
            walk = LocationUtils.walkingMinutes(
                location.latitude,
                location.longitude,
                favorite.stopLat,
                favorite.stopLon
            )
        }
        val updatedFavorite = if (s.useLocation && favorite != null && walk != favorite.walkMin) {
            favorite.copy(walkMin = walk)
        } else {
            favorite
        }
        val favorites = if (updatedFavorite != null && updatedFavorite != favorite) {
            s.favorites.map { if (it.id == updatedFavorite.id) updatedFavorite else it }
        } else {
            s.favorites
        }
        if (favorites != s.favorites) {
            persistCurrentFavorites(favorites)
        }
        Store(getApplication()).saveLastOrigin(
            location.latitude,
            location.longitude,
            "Minha localização"
        )
        _state.value = s.copy(
            userLat = location.latitude,
            userLon = location.longitude,
            distanceToStop = distance,
            locationUpdatedAt = System.currentTimeMillis(),
            walkMin = if (s.useLocation) walk else s.walkMin,
            active = updatedFavorite,
            favorites = favorites
        )
        if (!autoCityApplied) {
            autoCityApplied = true
            if (_state.value.active == null) {
                val detected = City.nearest(location.latitude, location.longitude)
                if (detected != city) selectCity(detected)
            }
        }
    }

    fun setUseLocation(enabled: Boolean) {
        store.useLocation = enabled
        _state.value = _state.value.copy(useLocation = enabled)
        if (enabled) {
            startLocationTracking()
            LocationUtils.lastKnown(getApplication())?.let { applyLocation(it) }
        }
    }

    fun setUrbsCode(value: String) {
        store.urbsCode = value
        _state.value = _state.value.copy(urbsCode = store.urbsCode)
        lastMapAttempt = 0L
        refreshMap()
        if (_state.value.active != null) refresh()
    }

    fun setAutoAlerts(enabled: Boolean) {
        store.autoAlerts = enabled
        _state.value = _state.value.copy(autoAlerts = enabled)
        if (!enabled) {
            AutoAlertScheduler.cancel(getApplication())
            return
        }
        val s = _state.value
        val favorite = s.active
        val next = NextBus.forAlert(
            departures = s.departures,
            walkMin = s.walkMin,
            bufferMin = s.bufferMin,
            now = System.currentTimeMillis()
        )
        if (favorite != null && next != null) {
            AutoAlertScheduler.schedule(
                getApplication(),
                favorite,
                next.time,
                s.walkMin,
                s.bufferMin
            )
        } else {
            TransitScheduler.refreshNow(getApplication())
        }
    }

    private fun loadRoutes() {
        val requestedCity = city
        viewModelScope.launch {
            try {
                val routes = TransitApi.routes(getApplication(), requestedCity)
                if (city == requestedCity) {
                    _state.value = _state.value.copy(routes = routes, loadingRoutes = false)
                    refreshMap()
                }
            } catch (e: Exception) {
                if (city == requestedCity) {
                    _state.value = _state.value.copy(
                        loadingRoutes = false,
                        error = e.message ?: "Não foi possível carregar as linhas"
                    )
                }
            }
        }
    }

    fun retryRoutes() {
        _state.value = _state.value.copy(loadingRoutes = true, error = null)
        loadRoutes()
    }

    private fun activate(favorite: Favorite) {
        val favoriteCity = City.fromKey(favorite.city)
        val cityChanged = city != favoriteCity
        if (cityChanged) {
            city = favoriteCity
            store.city = city.key
            directionCache.clear()
            loadRoutes()
        }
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
            city = city,
            active = favorite,
            activeId = favorite.id,
            departures = emptyList(),
            vehicles = emptyList(),
            direction = null,
            mapDirection = null,
            mapRouteFilter = favorite.routeShort,
            mapVehicleDetails = null,
            error = null,
            walkMin = favorite.walkMin,
            distanceToStop = distance
        )
        viewModelScope.launch {
            try {
                val dirs = directionsFor(favorite.routeId)
                val dir = dirs.firstOrNull { it.dir == favorite.direction }
                    ?: dirs.firstOrNull()
                val current = _state.value
                _state.value = current.copy(
                    direction = dir,
                    mapDirection = if (current.mapRouteFilter == favorite.routeShort) {
                        dir
                    } else {
                        current.mapDirection
                    }
                )
            } catch (_: Exception) {
                // The map/route line is optional; departures still work.
            }
            refresh()
        }
    }

    private suspend fun directionsFor(routeId: Int): List<RouteDirection> {
        directionCache[routeId]?.let { return it }
        val dirs = TransitApi.directions(getApplication(), city, routeId)
        directionCache[routeId] = dirs
        return dirs
    }

    private fun refreshMap() {
        val snapshot = _state.value
        if (snapshot.mapLoading) return
        if (mapJob?.isActive == true) return
        val requestedCity = city
        val routes = snapshot.routes
        _state.value = snapshot.copy(mapLoading = true)
        mapJob = viewModelScope.launch {
            val result = runCatching {
                TransitApi.allVehicles(getApplication(), requestedCity, routes)
            }
            if (city != requestedCity) {
                _state.value = _state.value.copy(mapLoading = false)
                return@launch
            }
            val vehicles = result.getOrDefault(emptyList())
            lastMapAttempt = System.currentTimeMillis()
            _state.value = _state.value.copy(
                mapVehicles = vehicles,
                mapLoading = false
            )
        }
    }

    fun selectMapRoute(line: String?) {
        val filter = line?.takeIf { it.isNotBlank() }
        _state.value = _state.value.copy(
            mapRouteFilter = filter,
            mapVehicleDetails = null,
            mapDirection = null
        )
        if (filter == null) return
        val route = _state.value.routes.firstOrNull { it.shortName == filter } ?: return
        viewModelScope.launch {
            val dirs = runCatching { directionsFor(route.id) }.getOrDefault(emptyList())
            val activeDir = _state.value.active
                ?.takeIf { it.routeShort == filter }
                ?.direction
            val dir = dirs.firstOrNull { it.dir == activeDir } ?: dirs.firstOrNull()
            if (_state.value.mapRouteFilter == filter) {
                _state.value = _state.value.copy(mapDirection = dir)
            }
        }
    }

    fun selectMapVehicle(vehicle: Vehicle) {
        val line = vehicle.line?.takeIf { it.isNotBlank() }
        val route = _state.value.routes.firstOrNull { it.shortName == line }
        _state.value = _state.value.copy(
            mapRouteFilter = line,
            mapDirection = null,
            mapVehicleDetails = MapVehicleDetails(vehicle = vehicle, route = route)
        )
        if (route == null) {
            val metro = MetropolitanBridge.lines.firstOrNull { it.shortName == line }
            if (metro != null) {
                val forward = city == City.SAO_JOSE
                val from = if (forward) metro.sjpTerminal else metro.cwbTerminal
                val to = if (forward) metro.cwbTerminal else metro.sjpTerminal
                val fromStop = Stop(
                    id = -220000L,
                    name = from.displayName,
                    street = "Terminal",
                    number = "",
                    lat = from.lat,
                    lon = from.lon,
                    seq = 0,
                    scheduled = ""
                )
                val toStop = Stop(
                    id = -220001L,
                    name = to.displayName,
                    street = "Terminal",
                    number = "",
                    lat = to.lat,
                    lon = to.lon,
                    seq = 1,
                    scheduled = ""
                )
                val direction = RouteDirection(
                    dir = if (forward) 0 else 1,
                    headsign = to.displayName,
                    stops = listOf(fromStop, toStop),
                    shape = null,
                    tripIds = emptySet()
                )
                val next = MetropolitanBridge.nextDeparture(
                    metro, forward, System.currentTimeMillis()
                )
                val departures = next?.let {
                    listOf(
                        Departure(
                            id = "metro-${metro.shortName}-$it",
                            tripId = 0L,
                            time = it,
                            scheduledTime = it,
                            stopSequence = 0,
                            vehicleId = null,
                            live = false
                        )
                    )
                }.orEmpty()
                val userLat = _state.value.userLat
                val userLon = _state.value.userLon
                _state.value = _state.value.copy(
                    mapDirection = direction,
                    mapVehicleDetails = MapVehicleDetails(
                        vehicle = vehicle,
                        route = null,
                        direction = direction,
                        stop = fromStop,
                        walkMin = if (userLat != null && userLon != null) {
                            LocationUtils.walkingMinutes(
                                userLat, userLon, fromStop.lat, fromStop.lon
                            )
                        } else {
                            null
                        },
                        departures = departures
                    )
                )
            }
            return
        }
        viewModelScope.launch {
            val dirs = runCatching { directionsFor(route.id) }.getOrDefault(emptyList())
            if (_state.value.mapVehicleDetails?.vehicle?.id != vehicle.id) return@launch
            val dir = if (vehicle.tripId != 0L) {
                dirs.firstOrNull { vehicle.tripId in it.tripIds } ?: dirs.firstOrNull()
            } else {
                dirs.firstOrNull()
            }
            val userLat = _state.value.userLat
            val userLon = _state.value.userLon
            val nearestStop = if (userLat != null && userLon != null) {
                dir?.stops
                    ?.map { it to LocationUtils.distanceMeters(userLat, userLon, it.lat, it.lon) }
                    ?.filter { it.second <= 2_000f }
                    ?.minByOrNull { it.second }
                    ?.first
            } else {
                null
            }
            val vehicleStop = dir?.stops?.minByOrNull {
                LocationUtils.distanceMeters(vehicle.lat, vehicle.lon, it.lat, it.lon)
            }
            val nextVehicleStop = dir?.stops?.firstOrNull {
                it.seq > (vehicleStop?.seq ?: -1)
            } ?: vehicleStop
            val targetStop = nearestStop ?: nextVehicleStop ?: dir?.stops?.firstOrNull()
            val departures = if (targetStop != null) {
                runCatching {
                    TransitApi.departures(
                        getApplication(),
                        city,
                        targetStop.id,
                        route.id,
                        route.shortName
                    )
                }.getOrDefault(emptyList())
                    .filter { dir == null || dir.tripIds.isEmpty() || it.tripId in dir.tripIds }
                    .filter { it.time > System.currentTimeMillis() - 45_000L }
                    .take(6)
            } else {
                emptyList()
            }
            if (_state.value.mapVehicleDetails?.vehicle?.id != vehicle.id) return@launch
            _state.value = _state.value.copy(
                mapDirection = dir,
                mapVehicleDetails = MapVehicleDetails(
                    vehicle = vehicle,
                    route = route,
                    direction = dir,
                    stop = targetStop,
                    walkMin = if (nearestStop != null && userLat != null && userLon != null) {
                        LocationUtils.walkingMinutes(
                            userLat, userLon, nearestStop.lat, nearestStop.lon
                        )
                    } else {
                        null
                    },
                    departures = departures
                )
            )
        }
    }

    fun clearMapVehicle() {
        _state.value = _state.value.copy(mapVehicleDetails = null)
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
                TransitApi.departures(
                    context = getApplication(),
                    city = city,
                    stopId = favorite.stopId,
                    routeId = favorite.routeId,
                    routeShortName = favorite.routeShort
                )
            }
            val vehiclesResult = runCatching {
                TransitApi.vehicles(getApplication(), city, favorite.routeShort)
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
                allVehicles.filter { it.tripId == 0L || it.tripId in dir.tripIds }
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

            if (depsResult.isSuccess) {
                val current = _state.value
                val featured = NextBus.featured(
                    departures = departures,
                    walkMin = current.walkMin,
                    bufferMin = current.bufferMin,
                    now = now
                )
                WidgetUpdater.publish(
                    context = getApplication(),
                    favorite = favorite,
                    next = featured,
                    walkMin = current.walkMin,
                    bufferMin = current.bufferMin
                )
                if (store.autoAlerts) {
                    val alertBus = NextBus.forAlert(
                        departures = departures,
                        walkMin = current.walkMin,
                        bufferMin = current.bufferMin,
                        now = now,
                        minLeaveOffsetMs = -30_000L
                    )
                    if (alertBus != null) {
                        AutoAlertScheduler.schedule(
                            context = getApplication(),
                            favorite = favorite,
                            departureTime = alertBus.time,
                            walkMin = current.walkMin,
                            bufferMin = current.bufferMin
                        )
                    }
                } else {
                    AutoAlertScheduler.cancel(getApplication())
                }
            }
        }
    }

    fun setActive(favorite: Favorite) {
        store.activeId = favorite.id
        _state.value = _state.value.copy(mapRouteFilter = favorite.routeShort)
        activate(favorite)
    }

    fun selectCity(newCity: City) {
        if (newCity == city) return
        store.city = newCity.key
        city = newCity
        directionCache.clear()
        _state.value = _state.value.copy(
            city = newCity,
            routes = emptyList(),
            loadingRoutes = true,
            direction = null,
            departures = emptyList(),
            vehicles = emptyList(),
            mapVehicles = emptyList(),
            mapLoading = false,
            mapDirection = null,
            mapRouteFilter = null,
            mapVehicleDetails = null,
            error = null,
            setupRoute = null,
            setupDirections = emptyList(),
            setupDirection = null,
            setupLoading = false,
            setupError = null
        )
        loadRoutes()
        refreshMap()
        TransitScheduler.refreshNow(getApplication())
    }

    fun deleteFavorite(favorite: Favorite) {
        LeaveAlarm.cancel(getApplication(), favorite)
        val remaining = _state.value.favorites.filterNot { it.id == favorite.id }
        persistCurrentFavorites(remaining)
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
            vehicles = if (newActive == null) emptyList() else _state.value.vehicles,
            mapRouteFilter = if (newActive == null) null else _state.value.mapRouteFilter,
            mapDirection = if (newActive == null) null else _state.value.mapDirection,
            mapVehicleDetails = if (newActive == null) null else _state.value.mapVehicleDetails
        )
        if (newActive != null) activate(newActive) else {
            _state.value = _state.value.copy(departures = emptyList(), vehicles = emptyList())
            WidgetUpdater.publishEmpty(getApplication())
            AutoAlertScheduler.cancel(getApplication())
        }
    }

    fun setWalkMin(minutes: Int) {
        val value = minutes.coerceIn(0, 45)
        store.walkMin = value
        val active = _state.value.active?.copy(walkMin = value)
        val favorites = _state.value.favorites.map {
            if (it.id == active?.id) active else it
        }
        persistCurrentFavorites(favorites)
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
            walkMin = s.walkMin,
            city = city.key,
            routeColor = route.color.orEmpty(),
            routeTextColor = route.textColor.orEmpty()
        )
        val favorites = s.favorites + favorite
        persistCurrentFavorites(favorites)
        store.activeId = favorite.id
        _state.value = s.copy(
            favorites = favorites,
            activeId = favorite.id,
            mapRouteFilter = favorite.routeShort,
            mapVehicleDetails = null,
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

    fun usePlanOption(option: PlanOption) {
        val s = _state.value
        val optionCity = option.city
        if (optionCity != city) {
            city = optionCity
            store.city = city.key
            directionCache.clear()
            loadRoutes()
        }
        val existing = s.favorites.firstOrNull {
            it.city == optionCity.key &&
                it.routeId == option.routeId &&
                it.direction == option.direction &&
                it.stopId == option.originStop.id
        }
        val favorite = Favorite(
            id = existing?.id ?: UUID.randomUUID().toString(),
            routeId = option.routeId,
            routeShort = option.routeShort,
            routeName = option.routeName,
            direction = option.direction,
            headsign = option.headsign,
            stopId = option.originStop.id,
            stopName = option.originStop.title,
            stopStreet = option.originStop.subtitle,
            stopLat = option.originStop.lat,
            stopLon = option.originStop.lon,
            walkMin = option.walkMin,
            destinationName = if (option.thirdLeg != null) {
                "2 baldeações → ${option.destinationStop.title}"
            } else if (option.secondLeg != null) {
                "baldeação em ${option.transferName} → ${option.destinationStop.title}"
            } else {
                option.destinationStop.title
            },
            city = option.city.key,
            routeColor = option.routeColor,
            routeTextColor = option.routeTextColor
        )
        val favorites = s.favorites.filterNot { it.id == favorite.id } + favorite
        persistCurrentFavorites(favorites)
        store.activeId = favorite.id
        _state.value = s.copy(
            favorites = favorites,
            activeId = favorite.id,
            mapRouteFilter = option.routeShort,
            mapVehicleDetails = null,
            setupRoute = null,
            setupDirections = emptyList(),
            setupDirection = null,
            setupLoading = false,
            setupError = null
        )
        activate(favorite)
    }

    fun updateActiveFavorite(transform: (Favorite) -> Favorite) {
        val s = _state.value
        val active = s.active ?: return
        val updated = transform(active)
        val favorites = s.favorites.map { if (it.id == updated.id) updated else it }
        persistCurrentFavorites(favorites)
        _state.value = s.copy(active = updated, favorites = favorites)
        activate(updated)
    }
    private fun persistCurrentFavorites(current: List<Favorite>) {
        store.saveFavorites(current)
    }

}
