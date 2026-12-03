package br.dev.nibus

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import br.dev.nibus.data.AddressResult
import br.dev.nibus.data.City
import br.dev.nibus.data.MetropolitanBridge
import br.dev.nibus.data.SearchHistory
import br.dev.nibus.data.SearchHistoryItem
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.notify.LeaveAlarm
import br.dev.nibus.util.LocationUtils
import br.dev.nibus.ui.HomeScreen
import br.dev.nibus.ui.MapScreen
import br.dev.nibus.ui.PlanScreen
import br.dev.nibus.ui.SettingsScreen
import br.dev.nibus.ui.SetupScreen
import br.dev.nibus.ui.Tab

private enum class Screen { Home, Plan, Setup, Map, Settings }

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val intent = (LocalContext.current as? Activity)?.intent
    val initialScreen = intent?.getStringExtra("screen")
    val planQuery = intent?.getStringExtra("planQuery")
    val planLat = intent?.getDoubleExtra("lat", Double.NaN)?.takeUnless { it.isNaN() }
        ?: intent?.getStringExtra("latS")?.toDoubleOrNull()
    val planLon = intent?.getDoubleExtra("lon", Double.NaN)?.takeUnless { it.isNaN() }
        ?: intent?.getStringExtra("lonS")?.toDoubleOrNull()
    val planAutoSelect = intent?.getBooleanExtra("autoSelect", false) ?: false
    val cityExtra = intent?.getStringExtra("city")
    androidx.compose.runtime.LaunchedEffect(cityExtra) {
        if (cityExtra != null) vm.selectCity(City.fromKey(cityExtra))
    }
    var pendingPlanQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAddress by remember { mutableStateOf<AddressResult?>(null) }
    var pendingHistory by remember { mutableStateOf<SearchHistoryItem?>(null) }
    var screen by rememberSaveable {
        mutableStateOf(
            when (initialScreen) {
                "map" -> Screen.Map
                "plan" -> Screen.Plan
                "setup" -> Screen.Setup
                "settings" -> Screen.Settings
                else -> Screen.Home
            }
        )
    }
    val context = LocalContext.current
    val store = remember { Store(context) }
    val history by SearchHistory.items.collectAsStateWithLifecycle()
    LaunchedEffect(context) { SearchHistory.init(context) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        store.permissionsAsked = true
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            vm.onLocationPermissionGranted()
        }
    }

    LaunchedEffect(Unit) {
        if (store.permissionsAsked) {
            if (LocationUtils.hasPermission(context)) {
                vm.onLocationPermissionGranted()
            }
            return@LaunchedEffect
        }
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (!LocationUtils.hasPermission(context)) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        store.permissionsAsked = true
        if (permissions.isEmpty()) {
            vm.onLocationPermissionGranted()
        } else {
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        vm.setForeground(true)
    }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
        vm.setForeground(false)
    }

    BackHandler(enabled = screen != Screen.Home) {
        if (screen == Screen.Setup &&
            (state.setupRoute != null || state.setupDirection != null)
        ) {
            vm.backSetup()
        } else {
            screen = Screen.Home
        }
    }

    val openSetup = {
        vm.startSetup()
        screen = Screen.Setup
    }

    val navigate: (Tab) -> Unit = { tab ->
        screen = when (tab) {
            Tab.Home -> Screen.Home
            Tab.Map -> Screen.Map
            Tab.Settings -> Screen.Settings
        }
    }

    when (screen) {
        Screen.Home -> HomeScreen(
            state = state,
            onSetup = openSetup,
            onSettings = { screen = Screen.Settings },
            onMap = { screen = Screen.Map },
            onPlan = { screen = Screen.Plan },
            onRefresh = vm::refresh,
            onSelectFavorite = { vm.setActive(it) },
            onSearch = { query ->
                pendingPlanQuery = query
                screen = Screen.Plan
            },
            onAddressSelected = { address ->
                pendingAddress = address
                screen = Screen.Plan
            },
            history = history,
            onHistorySelected = { item ->
                pendingHistory = item
                screen = Screen.Plan
            }
        )

        Screen.Plan -> PlanScreen(
            userLat = state.userLat,
            userLon = state.userLon,
            onLocationGranted = vm::onLocationPermissionGranted,
            onMapOption = { option ->
                vm.selectMapRoute(option.routeShort)
                screen = Screen.Map
            },
            onUse = { option ->
                if (MetropolitanBridge.isMetropolitan(option.routeId)) {
                    Toast.makeText(
                        context,
                        "A linha metropolitana E21 usa horário programado e não tem acompanhamento em tempo real.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    vm.usePlanOption(option)
                    val second = option.secondLeg
                    val third = option.thirdLeg
                    when {
                        third != null -> Toast.makeText(
                            context,
                            "Linha ${option.routeShort} ativada. Depois pegue a ${second?.routeShort} em ${option.transferName} e a ${third.routeShort} em ${option.transferName2}.",
                            Toast.LENGTH_LONG
                        ).show()
                        second != null -> Toast.makeText(
                            context,
                            "Linha ${option.routeShort} ativada. Depois pegue a ${second.routeShort} em ${option.transferName}.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    screen = Screen.Home
                }
            },
            onNavigate = navigate,
            initialQuery = pendingPlanQuery ?: planQuery,
            initialAddress = pendingAddress,
            initialHistory = pendingHistory,
            overrideLat = planLat,
            overrideLon = planLon,
            autoSelect = planAutoSelect,
            onInitialQueryConsumed = { pendingPlanQuery = null },
            onInitialAddressConsumed = { pendingAddress = null },
            onInitialHistoryConsumed = { pendingHistory = null },
            history = history
        )

        Screen.Setup -> SetupScreen(
            state = state,
            onClose = { screen = Screen.Home },
            onBackStep = vm::backSetup,
            onChooseRoute = vm::chooseSetupRoute,
            onChooseDirection = vm::chooseSetupDirection,
            onSave = vm::saveSetup,
            onRetryRoutes = vm::retryRoutes,
            onDone = { screen = Screen.Home },
            onLocationGranted = vm::onLocationPermissionGranted
        )

        Screen.Map -> MapScreen(
            state = state,
            onBack = { screen = Screen.Home },
            onRefresh = vm::refresh,
            onSelectLine = vm::selectMapRoute,
            onVehicleClick = vm::selectMapVehicle,
            onClearVehicle = vm::clearMapVehicle,
            onAlarm = {
                val next = state.next
                val favorite = state.active
                if (next == null || favorite == null) {
                    Toast.makeText(
                        context,
                        "Ainda não há uma previsão para programar o aviso.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val at = LeaveAlarm.schedule(
                        context,
                        favorite,
                        next.time,
                        state.walkMin,
                        state.bufferMin
                    )
                    Toast.makeText(
                        context,
                        "Aviso programado para ${TimeUtils.formatTime(at)}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )

        Screen.Settings -> SettingsScreen(
            state = state,
            onBack = { screen = Screen.Home },
            onSetup = openSetup,
            onSelectFavorite = {
                vm.setActive(it)
                screen = Screen.Home
            },
            onDeleteFavorite = vm::deleteFavorite,
            onWalkMin = vm::setWalkMin,
            onBufferMin = vm::setBufferMin,
            onRefreshSec = vm::setRefreshSec,
            onLocation = vm::updateLocation,
            onUseLocation = vm::setUseLocation,
            onAutoAlerts = vm::setAutoAlerts,
            onUrbsCode = vm::setUrbsCode
        )
    }
}
