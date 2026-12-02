package br.dev.nibus

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.notify.LeaveAlarm
import br.dev.nibus.ui.HomeScreen
import br.dev.nibus.ui.MapScreen
import br.dev.nibus.ui.SettingsScreen
import br.dev.nibus.ui.SetupScreen

private enum class Screen { Home, Setup, Map, Settings }

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val initialScreen = (LocalContext.current as? Activity)
        ?.intent
        ?.getStringExtra("screen")
    var screen by rememberSaveable {
        mutableStateOf(
            when (initialScreen) {
                "map" -> Screen.Map
                "setup" -> Screen.Setup
                "settings" -> Screen.Settings
                else -> Screen.Home
            }
        )
    }
    val context = LocalContext.current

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

    when (screen) {
        Screen.Home -> HomeScreen(
            state = state,
            onSetup = openSetup,
            onSettings = { screen = Screen.Settings },
            onMap = { screen = Screen.Map },
            onRefresh = vm::refresh,
            onSelectFavorite = { vm.setActive(it) }
        )

        Screen.Setup -> SetupScreen(
            state = state,
            onClose = { screen = Screen.Home },
            onBackStep = vm::backSetup,
            onChooseRoute = vm::chooseSetupRoute,
            onChooseDirection = vm::chooseSetupDirection,
            onSave = vm::saveSetup,
            onRetryRoutes = vm::retryRoutes,
            onDone = { screen = Screen.Home }
        )

        Screen.Map -> MapScreen(
            state = state,
            onBack = { screen = Screen.Home },
            onRefresh = vm::refresh,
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
            onLocation = vm::updateLocation
        )
    }
}
