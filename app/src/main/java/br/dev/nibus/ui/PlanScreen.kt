package br.dev.nibus.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.util.Calendar
import br.dev.nibus.PlanTimeMode
import br.dev.nibus.PlanViewModel
import br.dev.nibus.data.AddressGeocoder
import br.dev.nibus.data.AddressResult
import br.dev.nibus.data.DestinationCandidate
import br.dev.nibus.data.MetropolitanBridge
import br.dev.nibus.data.PlanMapLeg
import br.dev.nibus.data.PlanOption
import br.dev.nibus.data.SearchHistory
import br.dev.nibus.data.WalkingRouter
import br.dev.nibus.data.SearchHistoryItem
import br.dev.nibus.data.Stop
import br.dev.nibus.util.LocationUtils
import br.dev.nibus.data.TimeUtils

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

@Composable
fun PlanScreen(
    userLat: Double?,
    userLon: Double?,
    onLocationGranted: () -> Unit,
    onUse: (PlanOption) -> Unit,
    onMapOption: (PlanOption) -> Unit,
    onNavigate: (Tab) -> Unit,
    initialQuery: String? = null,
    initialAddress: AddressResult? = null,
    initialHistory: SearchHistoryItem? = null,
    overrideLat: Double? = null,
    overrideLon: Double? = null,
    autoSelect: Boolean = false,
    onInitialQueryConsumed: () -> Unit = {},
    onInitialAddressConsumed: () -> Unit = {},
    onInitialHistoryConsumed: () -> Unit = {},
    history: List<SearchHistoryItem> = emptyList(),
    vm: PlanViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val selected = state.selected
    val indexError = state.indexError
    var previewIndex by androidx.compose.runtime.remember { mutableStateOf(0) }
    // Reset the preview only when the destination changes. Recomputing the
    // options (GPS refresh) must not throw the user back to route 1.
    LaunchedEffect(selected?.stopId, selected?.lat, selected?.lon) { previewIndex = 0 }
    val planError = state.error
    val context = LocalContext.current
    var showOriginDialog by androidx.compose.runtime.remember { mutableStateOf(false) }
    fun pickTime(mode: PlanTimeMode) {
        val current = Calendar.getInstance().apply {
            state.planAt?.let { timeInMillis = it }
        }
        TimePickerDialog(
            context,
            { _, hour, minute ->
                val picked = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (picked.timeInMillis <= System.currentTimeMillis()) {
                    picked.add(Calendar.DAY_OF_MONTH, 1)
                }
                vm.setTimeMode(mode, picked.timeInMillis)
            },
            current.get(Calendar.HOUR_OF_DAY),
            current.get(Calendar.MINUTE),
            true
        ).show()
    }
    val dayPrefix = state.planAt?.let {
        if (!sameDay(it, System.currentTimeMillis())) "amanhã " else ""
    } ?: ""
    val timeLabel = when (state.timeMode) {
        PlanTimeMode.NOW -> "Agora"
        PlanTimeMode.DEPART -> state.planAt?.let {
            "Partir ${dayPrefix}às ${TimeUtils.formatTime(it)}"
        } ?: "Partir"
        PlanTimeMode.ARRIVE -> state.planAt?.let {
            "Chegar ${dayPrefix}até ${TimeUtils.formatTime(it)}"
        } ?: "Chegar"
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var locationGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationGranted = hasLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val ok = granted.values.any { it } || hasLocationPermission(context)
        locationGranted = ok
        if (ok) {
            onLocationGranted()
            Toast.makeText(context, "Localização ativada", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Permissão de localização negada", Toast.LENGTH_SHORT).show()
        }
    }

    // If the permission was already granted elsewhere but the location fix is
    // not available yet, ask the main view model to use the cached position.
    LaunchedEffect(locationGranted, state.hasLocation) {
        if (locationGranted && !state.hasLocation) onLocationGranted()
    }

    LaunchedEffect(userLat, userLon, overrideLat, overrideLon) {
        val lat = overrideLat ?: userLat
        val lon = overrideLon ?: userLon
        if (lat != null && lon != null) {
            vm.setOrigin(lat, lon)
        }
    }

    LaunchedEffect(initialQuery) {
        if (!initialQuery.isNullOrBlank()) {
            vm.setQuery(initialQuery)
            onInitialQueryConsumed()
        }
    }

    LaunchedEffect(initialAddress) {
        if (initialAddress != null) {
            vm.selectAddress(initialAddress)
            onInitialAddressConsumed()
        }
    }

    LaunchedEffect(initialHistory) {
        if (initialHistory != null) {
            vm.applyHistory(initialHistory)
            onInitialHistoryConsumed()
        }
    }

    LaunchedEffect(autoSelect, state.candidates, selected) {
        if (autoSelect && selected == null && state.candidates.isNotEmpty()) {
            vm.select(state.candidates.first())
        }
    }

    LaunchedEffect(autoSelect, state.addresses, selected) {
        if (autoSelect && selected == null && state.addresses.isNotEmpty()) {
            vm.selectAddress(state.addresses.first())
        }
    }

    if (selected != null && state.options.isNotEmpty()) {
        PlanMapScreen(
            destination = selected,
            options = state.options,
            originLabel = state.originLabel,
            timeLabel = timeLabel,
            timeNote = state.timeNote,
            onBack = { vm.clearDestination() },
            onUse = onUse,
            onMapOption = onMapOption,
            userLat = state.originLat ?: userLat,
            userLon = state.originLon ?: userLon
        )
        return
    }

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            ScreenHeader(
                title = "Para onde?",
                subtitle = "Linhas que passam perto de você",
                onBack = { onNavigate(Tab.Home) }
            )

            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    if (state.loadingIndex) {
                        IndexingCard(state.indexProgress, state.indexTotal, "São José dos Pinhais e Curitiba")
                    } else if (indexError != null) {
                        GlassCard {
                            Text(
                                "Não foi possível mapear as paradas",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextMain
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                indexError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Lime)
                                    .clickable { vm.retryIndex() }
                                    .padding(horizontal = 16.dp, vertical = 11.dp)
                            ) {
                                Text(
                                    "Tentar novamente",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Ink,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        OriginSelector(
                            originLabel = state.originLabel,
                            canSwap = state.selected != null && state.originCustom,
                            onEdit = { showOriginDialog = true },
                            onSwap = { vm.swapOriginDestination() }
                        )
                        Spacer(Modifier.height(8.dp))
                        SearchField(
                            value = state.query,
                            onValueChange = vm::setQuery,
                            placeholder = "Destino: endereço, lugar ou terminal"
                        )
                        Spacer(Modifier.height(8.dp))
                        TimeModeRow(
                            mode = state.timeMode,
                            timeLabel = timeLabel,
                            onNow = { vm.setTimeMode(PlanTimeMode.NOW, null) },
                            onDepart = { pickTime(PlanTimeMode.DEPART) },
                            onArrive = { pickTime(PlanTimeMode.ARRIVE) }
                        )
                    }
                }

                if (!state.hasLocation && !state.loadingIndex) {
                    item {
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.MyLocation,
                                    null,
                                    tint = Lime,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (locationGranted) {
                                            "Obtendo sua localização…"
                                        } else {
                                            "Ative sua localização"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextMain
                                    )
                                    Text(
                                        if (locationGranted) {
                                            "Já temos permissão. Usando a última posição conhecida."
                                        } else {
                                            "Precisamos dela para saber quais ônibus estão perto de você."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted
                                    )
                                }
                                if (!locationGranted) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Lime)
                                            .clickable {
                                                permissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            "Permitir",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Ink
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (selected == null) {
                    if (state.geocoding) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = Lime,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    "Buscando o endereço…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                    if (planError != null && state.addresses.isEmpty() && !state.geocoding) {
                        item { ErrorBanner(planError) }
                    }
                    if (state.addresses.isNotEmpty()) {
                        item {
                            SectionHeader("ENDEREÇOS ENCONTRADOS")
                        }
                        items(state.addresses) { address ->
                            AddressRow(address) { vm.selectAddress(address) }
                        }
                    }
                    if (state.query.trim().length >= 2 &&
                        state.candidates.isEmpty() &&
                        state.addresses.isEmpty() &&
                        !state.loadingIndex &&
                        !state.geocoding &&
                        planError == null
                    ) {
                        item {
                            Text(
                                "Nenhuma parada ou endereço encontrado. Tente incluir a cidade ou o bairro.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    items(state.candidates, key = { it.stopId }) { candidate ->
                        DestinationRow(candidate) { vm.select(candidate) }
                    }
                    if (state.query.isBlank() && history.isNotEmpty()) {
                        item {
                            SearchHistoryCard(
                                items = history,
                                onSelect = { vm.applyHistory(it) },
                                onClear = { SearchHistory.clear(context) }
                            )
                        }
                    }
                    if (state.query.isBlank() && state.indexReady) {
                        item {
                            GlassCard {
                                Icon(
                                    Icons.Rounded.AltRoute,
                                    null,
                                    tint = Lime,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Digite seu destino",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextMain
                                )
                                Text(
                                    "O Nibus procura as paradas de todos os sentidos e mostra as linhas que passam perto de você e vão até lá.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                } else {
                    item {
                        SelectedDestination(selected, onClear = vm::clearDestination)
                    }
                    if (!state.loadingOptions &&
                        state.options.isEmpty() &&
                        selected.nearbyStops.isNotEmpty()
                    ) {
                        item {
                            NearbyLinesCard(selected)
                        }
                    }
                    if (state.options.isNotEmpty()) {
                        item {
                            RoutePreviewMap(
                                options = state.options,
                                selectedIndex = previewIndex.coerceIn(0, state.options.lastIndex),
                                onSelect = { previewIndex = it },
                                userLat = state.originLat ?: userLat,
                                userLon = state.originLon ?: userLon
                            )
                        }
                    }
                    if (state.timeNote != null) {
                        item {
                            Text(
                                state.timeNote.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Amber,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Amber.copy(alpha = 0.10f))
                                    .padding(12.dp)
                            )
                        }
                    }
                    if (state.loadingOptions) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = Lime,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Procurando os ônibus perto de você…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                    if (planError != null && !state.loadingOptions) {
                        item { ErrorBanner(planError) }
                    }
                    items(state.options) { option ->
                        OptionCard(
                            option = option,
                            onUse = { onUse(option) },
                            onMap = { onMapOption(option) }
                        )
                    }
                    if (state.options.isNotEmpty()) {
                        item {
                            Text(
                                "Rotas diretas, com uma ou duas baldeações. Use “Ver no mapa” para acompanhar os veículos ou toque para ativar a linha.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted.copy(alpha = 0.75f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun IndexingCard(done: Int, total: Int, cityLabel: String) {
    GlassCard {
        Text(
            "Mapeando as linhas de $cityLabel",
            style = MaterialTheme.typography.titleMedium,
            color = TextMain
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (total > 0) "$done de $total linhas" else "Buscando os trajetos…",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
        Spacer(Modifier.height(10.dp))
        if (total > 0) {
            LinearProgressIndicator(
                progress = { done.toFloat() / total.toFloat() },
                color = Lime,
                trackColor = Color.White.copy(alpha = 0.08f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
            )
        } else {
            LinearProgressIndicator(
                color = Lime,
                trackColor = Color.White.copy(alpha = 0.08f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Isso é feito uma vez e fica salvo no aparelho.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun AddressRow(address: AddressResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Amber.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Place,
                null,
                tint = Amber,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = address.shortName.ifBlank { address.displayName.substringBefore(',') },
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = address.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DestinationRow(candidate: DestinationCandidate, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Lime.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Place,
                null,
                tint = Lime,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.label,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = candidate.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun OriginSelector(
    originLabel: String,
    canSwap: Boolean,
    onEdit: () -> Unit,
    onSwap: () -> Unit
) {
    GlassCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.MyLocation,
                contentDescription = null,
                tint = Lime,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "ORIGEM",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Text(
                    originLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canSwap) {
                Icon(
                    Icons.Rounded.SwapVert,
                    contentDescription = "Inverter origem e destino",
                    tint = TextMuted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = onSwap)
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                "alterar",
                style = MaterialTheme.typography.labelSmall,
                color = Lime,
                modifier = Modifier
                    .clickable(onClick = onEdit)
                    .padding(6.dp)
            )
        }
    }
}

@Composable
private fun TimeModeRow(
    mode: PlanTimeMode,
    timeLabel: String,
    onNow: () -> Unit,
    onDepart: () -> Unit,
    onArrive: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TimeChip("Agora", mode == PlanTimeMode.NOW, onNow, Modifier.weight(1f))
            TimeChip("Partir", mode == PlanTimeMode.DEPART, onDepart, Modifier.weight(1f))
            TimeChip("Chegar", mode == PlanTimeMode.ARRIVE, onArrive, Modifier.weight(1f))
        }
        if (mode != PlanTimeMode.NOW) {
            Spacer(Modifier.height(4.dp))
            Text(
                timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Mint
            )
        }
    }
}

@Composable
private fun TimeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Lime else SurfaceDark)
            .border(
                1.dp,
                if (selected) Lime else Divider,
                RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Ink else TextMain
        )
    }
}

@Composable
private fun OriginPickerDialog(
    userLat: Double?,
    userLon: Double?,
    onDismiss: () -> Unit,
    onCurrentLocation: () -> Unit,
    onSelect: (AddressResult) -> Unit
) {
    var query by androidx.compose.runtime.remember { mutableStateOf("") }
    var results by androidx.compose.runtime.remember { mutableStateOf(emptyList<AddressResult>()) }
    var searching by androidx.compose.runtime.remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 3) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(350)
        val found = runCatching { AddressGeocoder.search(q) }.getOrDefault(emptyList())
        if (query.trim() == q) {
            results = found
            searching = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .padding(18.dp)
            ) {
                Text(
                    "Escolher origem",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextMain
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Lime.copy(alpha = 0.08f))
                        .clickable(enabled = userLat != null && userLon != null) {
                            onCurrentLocation()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = Lime,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Usar minha localização",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (userLat != null) TextMain else TextMuted
                    )
                }
                Spacer(Modifier.height(10.dp))
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Endereço, lugar ou terminal"
                )
                Spacer(Modifier.height(8.dp))
                if (searching) {
                    Text(
                        "Buscando…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(8.dp)
                    )
                } else {
                    LazyColumn {
                        items(results.take(6)) { address ->
                            OriginAddressRow(address) { onSelect(address) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginAddressRow(address: AddressResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Place,
            contentDescription = null,
            tint = Lime,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                address.shortName,
                style = MaterialTheme.typography.titleSmall,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                address.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class TimelineStop(
    val label: String,
    val stop: Stop,
    val routeShort: String,
    val color: String
)

private enum class PlanMapMode { ROTAS, ACOMPANHAR }

private data class TimelinePointInfo(
    val label: String,
    val name: String,
    val progress: Float,
    val routeShort: String,
    val color: String
)

private fun planLegPoints(leg: PlanMapLeg): List<Pair<Double, Double>> {
    val decoded = leg.shape?.let {
        decodePolyline(it).map { point -> point.latitude to point.longitude }
    }?.takeIf { points ->
        points.size >= 2 && points.all {
            it.first in -26.0..-24.0 && it.second in -50.0..-48.0
        }
    }
    return decoded ?: leg.points
}

private fun nearestPointIndex(
    points: List<Pair<Double, Double>>,
    stop: Stop?
): Int {
    if (stop == null || points.isEmpty()) return -1
    return points.indices.minByOrNull { i ->
        LocationUtils.distanceMeters(
            points[i].first, points[i].second, stop.lat, stop.lon
        )
    } ?: -1
}

private fun legRiddenPoints(leg: PlanMapLeg): List<Pair<Double, Double>> {
    val points = planLegPoints(leg)
    if (points.size < 2) return points
    val board = nearestPointIndex(points, leg.stops.firstOrNull())
    val alight = nearestPointIndex(points, leg.stops.lastOrNull())
    return if (board >= 0 && alight > board) {
        points.subList(board, alight + 1)
    } else {
        points
    }
}

private fun legSplit(
    leg: PlanMapLeg
): Triple<List<Pair<Double, Double>>, List<Pair<Double, Double>>, List<Pair<Double, Double>>> {
    val points = planLegPoints(leg)
    if (points.size < 2) return Triple(emptyList(), points, emptyList())
    val board = nearestPointIndex(points, leg.stops.firstOrNull())
    val alight = nearestPointIndex(points, leg.stops.lastOrNull())
    if (board < 0 || alight <= board) {
        return Triple(emptyList(), points, emptyList())
    }
    return Triple(
        points.subList(0, board + 1),
        points.subList(board, alight + 1),
        points.subList(alight, points.size)
    )
}

private data class WalkSegment(
    val key: String,
    val from: Pair<Double, Double>,
    val to: Pair<Double, Double>
)

@Composable
private fun PlanMapScreen(
    destination: DestinationCandidate,
    options: List<PlanOption>,
    originLabel: String,
    timeLabel: String,
    timeNote: String?,
    onBack: () -> Unit,
    onUse: (PlanOption) -> Unit,
    onMapOption: (PlanOption) -> Unit,
    userLat: Double?,
    userLon: Double?
) {
    var selectedIndex by androidx.compose.runtime.remember { mutableStateOf(0) }
    var showItinerary by androidx.compose.runtime.remember { mutableStateOf(false) }
    var showStopsInFollow by androidx.compose.runtime.remember { mutableStateOf(false) }
    var mode by androidx.compose.runtime.remember { mutableStateOf(PlanMapMode.ROTAS) }
    var progress by androidx.compose.runtime.remember(selectedIndex) { mutableStateOf(0f) }
    var touching by androidx.compose.runtime.remember(selectedIndex) { mutableStateOf(false) }
    var playing by androidx.compose.runtime.remember(selectedIndex) { mutableStateOf(false) }
    var fitRequest by androidx.compose.runtime.remember(selectedIndex) { mutableStateOf(0) }
    val index = selectedIndex.coerceIn(0, options.lastIndex)
    LaunchedEffect(selectedIndex) {
        progress = 0f
        touching = false
        playing = false
        showStopsInFollow = false
        mode = PlanMapMode.ROTAS
    }
    LaunchedEffect(playing, selectedIndex) {
        if (!playing) return@LaunchedEffect
        while (playing && progress < 1f) {
            delay(60)
            progress = (progress + 0.006f).coerceAtMost(1f)
        }
        if (progress >= 1f) playing = false
    }
    val option = options[index]
    val legGeometries = androidx.compose.runtime.remember(index, option) {
        option.mapLegs.map { legRiddenPoints(it) }
    }
    val routePoints = androidx.compose.runtime.remember(legGeometries) {
        legGeometries.flatten().fold(mutableListOf<Pair<Double, Double>>()) { acc, point ->
            if (acc.isEmpty() || acc.last() != point) acc.add(point)
            acc
        }
    }
    val legLengths = androidx.compose.runtime.remember(legGeometries) {
        legGeometries.map { points ->
            var total = 0f
            for (i in 1 until points.size) {
                total += LocationUtils.distanceMeters(
                    points[i - 1].first,
                    points[i - 1].second,
                    points[i].first,
                    points[i].second
                )
            }
            total
        }
    }
    val currentLegIndex = androidx.compose.runtime.remember(progress, legLengths) {
        if (legLengths.isEmpty()) {
            0
        } else {
            val total = legLengths.sum()
            val target = total * progress.coerceIn(0f, 1f)
            var accumulated = 0f
            var found = legLengths.lastIndex
            for (i in legLengths.indices) {
                if (target <= accumulated + legLengths[i] || i == legLengths.lastIndex) {
                    found = i
                    break
                }
                accumulated += legLengths[i]
            }
            found
        }
    }
    val currentLeg = option.mapLegs.getOrNull(currentLegIndex)
    val walkSegments = androidx.compose.runtime.remember(option, userLat, userLon, destination) {
        buildList {
            if (userLat != null && userLon != null) {
                add(
                    WalkSegment(
                        "origin",
                        userLat to userLon,
                        option.originStop.lat to option.originStop.lon
                    )
                )
            }
            option.mapLegs.zipWithNext().forEachIndexed { index, pair ->
                val from = pair.first.stops.lastOrNull()
                val to = pair.second.stops.firstOrNull()
                if (from != null && to != null) {
                    add(
                        WalkSegment(
                            "transfer-$index",
                            from.lat to from.lon,
                            to.lat to to.lon
                        )
                    )
                }
            }
            option.mapLegs.lastOrNull()?.stops?.lastOrNull()?.let { last ->
                add(
                    WalkSegment(
                        "destination",
                        last.lat to last.lon,
                        destination.lat to destination.lon
                    )
                )
            }
        }
    }
    var walkPaths by androidx.compose.runtime.remember(walkSegments) {
        mutableStateOf<Map<String, List<Pair<Double, Double>>>>(emptyMap())
    }
    LaunchedEffect(walkSegments) {
        val result = mutableMapOf<String, List<Pair<Double, Double>>>()
        walkSegments.forEach { segment ->
            result[segment.key] = WalkingRouter.route(
                segment.from.first,
                segment.from.second,
                segment.to.first,
                segment.to.second
            )
        }
        walkPaths = result
        if (result.isNotEmpty()) fitRequest++
    }
    val cumulative = androidx.compose.runtime.remember(routePoints) {
        val distances = FloatArray(routePoints.size)
        for (i in 1 until routePoints.size) {
            distances[i] = distances[i - 1] + LocationUtils.distanceMeters(
                routePoints[i - 1].first,
                routePoints[i - 1].second,
                routePoints[i].first,
                routePoints[i].second
            )
        }
        distances
    }
    val busPoint = androidx.compose.runtime.remember(progress, routePoints, cumulative) {
        if (routePoints.isEmpty()) {
            null
        } else if (routePoints.size == 1) {
            routePoints.first()
        } else {
            val total = cumulative.last()
            val target = total * progress.coerceIn(0f, 1f)
            var segment = cumulative.indexOfFirst { it >= target }
            if (segment <= 0) segment = 1
            val previousDistance = cumulative[segment - 1]
            val segmentLength = cumulative[segment] - previousDistance
            val fraction = if (segmentLength > 0f) {
                ((target - previousDistance) / segmentLength).coerceIn(0f, 1f)
            } else {
                0f
            }
            val a = routePoints[segment - 1]
            val b = routePoints[segment]
            (a.first + (b.first - a.first) * fraction) to
                (a.second + (b.second - a.second) * fraction)
        }
    }
    val startTime = option.nextTime ?: option.leaveAt ?: System.currentTimeMillis()
    val endTime = option.arrivalTime ?: startTime
    val timelineTime = if (endTime > startTime) {
        startTime + ((endTime - startTime) * progress).toLong()
    } else {
        startTime
    }
    val timelineStops = androidx.compose.runtime.remember(option) {
        buildList {
            option.mapLegs.firstOrNull()?.let { leg ->
                leg.stops.firstOrNull()?.let {
                    add(TimelineStop("Embarque", it, leg.routeShort, leg.color))
                }
            }
            option.mapLegs.drop(1).forEachIndexed { i, leg ->
                leg.stops.firstOrNull()?.let {
                    add(
                        TimelineStop(
                            if (option.mapLegs.size > 2) "Baldeação ${i + 1}" else "Baldeação",
                            it,
                            leg.routeShort,
                            leg.color
                        )
                    )
                }
            }
            option.mapLegs.lastOrNull()?.let { leg ->
                leg.stops.lastOrNull()?.let {
                    add(TimelineStop("Desembarque", it, leg.routeShort, leg.color))
                }
            }
        }.distinctBy { it.stop.id }
    }
    val mainPoints = androidx.compose.runtime.remember(
        timelineStops, routePoints, cumulative
    ) {
        val total = cumulative.lastOrNull() ?: 0f
        timelineStops.map { item ->
            val nearest = if (routePoints.isEmpty()) {
                0
            } else {
                routePoints.indices.minByOrNull { i ->
                    LocationUtils.distanceMeters(
                        routePoints[i].first,
                        routePoints[i].second,
                        item.stop.lat,
                        item.stop.lon
                    )
                } ?: 0
            }
            TimelinePointInfo(
                label = item.label,
                name = item.stop.title,
                progress = if (total > 0f) {
                    (cumulative[nearest] / total).coerceIn(0f, 1f)
                } else {
                    0f
                },
                routeShort = item.routeShort,
                color = item.color
            )
        }
    }
    val currentStop = androidx.compose.runtime.remember(busPoint, option) {
        val point = busPoint
        if (point == null) {
            null
        } else {
            option.mapLegs.flatMap { it.stops }
                .distinctBy { it.id }
                .minByOrNull {
                    LocationUtils.distanceMeters(
                        point.first, point.second, it.lat, it.lon
                    )
                }
        }
    }
    val polylines = androidx.compose.runtime.remember(options, index, walkPaths) {
        buildList {
            option.mapLegs.forEach { leg ->
                val (before, ridden, after) = legSplit(leg)
                val base = parseHexColor(leg.color) ?: Lime
                if (before.size >= 2) {
                    add(
                        MapPolyline(
                            points = before,
                            color = base.copy(alpha = 0.20f).toArgb(),
                            width = 5f
                        )
                    )
                }
                if (ridden.size >= 2) {
                    add(
                        MapPolyline(
                            points = ridden,
                            color = base.toArgb(),
                            width = 11f
                        )
                    )
                }
                if (after.size >= 2) {
                    add(
                        MapPolyline(
                            points = after,
                            color = base.copy(alpha = 0.20f).toArgb(),
                            width = 5f
                        )
                    )
                }
            }
            walkSegments.forEach { segment ->
                val points = walkPaths[segment.key]
                    ?: listOf(segment.from, segment.to)
                if (points.size >= 2) {
                    add(
                        MapPolyline(
                            points = points,
                            color = 0xFFE8F0EA.toInt(),
                            width = 6f,
                            dashed = true
                        )
                    )
                }
            }
        }
    }
    val stops = listOfNotNull(
        option.originStop,
        option.secondLeg?.fromStop,
        option.secondLeg?.toStop,
        option.thirdLeg?.fromStop,
        option.thirdLeg?.toStop,
        option.destinationStop
    ).distinctBy { it.id }

    Box(modifier = Modifier.fillMaxSize().background(Ink)) {
        BusMap(
            vehicles = emptyList(),
            stops = stops,
            selectedStop = null,
            routeShort = option.routeShort,
            routeColor = option.routeColor,
            routeTextColor = option.routeTextColor,
            shape = null,
            polylines = polylines,
            userLat = userLat,
            userLon = userLon,
            modifier = Modifier.fillMaxSize(),
            interactive = true,
            fitKey = "plan-map-$index-${option.routeShort}-${option.destinationStop.id}-$fitRequest",
            fitPadding = 260,
            timelinePoint = if (mode == PlanMapMode.ACOMPANHAR) busPoint else null,
            timelineColor = currentLeg?.color ?: option.routeColor,
            timelineLabel = currentLeg?.routeShort ?: option.routeShort,
            timelineName = currentLeg?.routeName ?: option.routeName,
            followPoint = if (mode == PlanMapMode.ACOMPANHAR && (touching || playing)) {
                busPoint
            } else {
                null
            }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Ink.copy(alpha = 0.95f), Color.Transparent)
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.Rounded.ArrowBack, "Voltar", onBack)
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    destination.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "$originLabel → ${destination.city.label} · $timeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (mode == PlanMapMode.ROTAS) {
                Text(
                    "veículos",
                    style = MaterialTheme.typography.labelSmall,
                    color = Mint,
                    modifier = Modifier
                        .clickable { onMapOption(option) }
                        .padding(8.dp)
                )
            }
            Text(
                "trocar",
                style = MaterialTheme.typography.labelLarge,
                color = Lime,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(8.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .fillMaxWidth()
        ) {
            if (mode == PlanMapMode.ACOMPANHAR) {
            GlassCard(padding = 10.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "ACOMPANHAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = Lime
                    )
                    Text(
                        "voltar às rotas",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint,
                        modifier = Modifier
                            .clickable {
                                mode = PlanMapMode.ROTAS
                                playing = false
                                touching = false
                                fitRequest++
                            }
                            .padding(vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Lime.copy(alpha = 0.12f))
                            .clickable {
                                if (progress >= 1f) progress = 0f
                                playing = !playing
                                touching = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pausar" else "Reproduzir",
                            tint = Lime,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Slider(
                        value = progress,
                        onValueChange = {
                            progress = it
                            touching = true
                            playing = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = Lime,
                            activeTrackColor = Lime,
                            inactiveTrackColor = Color.White.copy(alpha = 0.12f)
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            TimeUtils.formatTime(timelineTime),
                            style = MaterialTheme.typography.titleMedium,
                            color = Lime
                        )
                        Text(
                            "no trajeto",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                currentLeg?.let { leg ->
                    Text(
                        text = "Linha atual: ${leg.routeShort} · ${leg.routeName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "Passando por: ${currentStop?.title ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (showStopsInFollow) {
                        "Ocultar principais paradas"
                    } else {
                        "Ver principais paradas"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Mint,
                    modifier = Modifier
                        .clickable { showStopsInFollow = !showStopsInFollow }
                        .padding(vertical = 4.dp)
                )
                if (showStopsInFollow) mainPoints.take(4).forEach { point ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                progress = point.progress
                                touching = true
                                playing = false
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(point.color) ?: Lime)
                        )
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                point.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                point.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMain,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            point.routeShort,
                            style = MaterialTheme.typography.labelSmall,
                            color = parseHexColor(point.color) ?: Lime
                        )
                    }
                }
            }
            }
            if (mode == PlanMapMode.ROTAS) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(options.take(8)) { i, item ->
                    val selected = i == index
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Lime else Ink.copy(alpha = 0.88f))
                            .border(
                                1.dp,
                                if (selected) Lime else Color.White.copy(alpha = 0.16f),
                                RoundedCornerShape(50)
                            )
                            .clickable { selectedIndex = i }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Rota ${i + 1}" +
                                (item.arrivalTime?.let { " · ${TimeUtils.formatTime(it)}" }
                                    ?: ""),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Ink else TextMain
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassCard(
                padding = 12.dp,
                modifier = Modifier.clickable { showItinerary = true }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RouteNumber(
                            option.routeShort,
                            background = routeBadgeBackground(option.routeColor),
                            contentColor = routeBadgeContent(
                                routeBadgeBackground(option.routeColor),
                                option.routeTextColor
                            )
                        )
                        option.secondLeg?.let { leg ->
                            Text(" → ", color = TextMuted)
                            RouteNumber(
                                leg.routeShort,
                                background = routeBadgeBackground(leg.routeColor),
                                contentColor = routeBadgeContent(
                                    routeBadgeBackground(leg.routeColor),
                                    leg.routeTextColor
                                )
                            )
                        }
                        option.thirdLeg?.let { leg ->
                            Text(" → ", color = TextMuted)
                            RouteNumber(
                                leg.routeShort,
                                background = routeBadgeBackground(leg.routeColor),
                                contentColor = routeBadgeContent(
                                    routeBadgeBackground(leg.routeColor),
                                    leg.routeTextColor
                                )
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            option.arrivalTime?.let { TimeUtils.formatTime(it) } ?: "--:--",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Lime
                        )
                        Text(
                            "chegada",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.DirectionsWalk,
                        contentDescription = "Caminhada até o ponto",
                        tint = TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = buildString {
                            append("Ande ${option.walkMin} min · ")
                            append(LocationUtils.formatDistance(option.distanceMeters))
                            append(" até ${option.originStop.title}")
                            val transfers = listOfNotNull(option.secondLeg, option.thirdLeg).size
                            if (transfers > 0) {
                                append(" · $transfers baldeação")
                                if (transfers > 1) append("ões")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (option.destinationWalkMin > 0) {
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.DirectionsWalk,
                            contentDescription = "Caminhada até o destino",
                            tint = Mint,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Desça e ande ${option.destinationWalkMin} min · " +
                                LocationUtils.formatDistance(
                                    option.destinationDistanceMeters
                                ) + " até ${destination.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Mint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (timeNote != null) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        timeNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = Amber
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { showItinerary = true }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Paradas",
                            style = MaterialTheme.typography.labelLarge,
                            color = Amber
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Lime)
                            .clickable {
                                mode = PlanMapMode.ACOMPANHAR
                                progress = 0f
                                touching = false
                                playing = false
                                fitRequest++
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Iniciar",
                            style = MaterialTheme.typography.labelLarge,
                            color = Ink
                        )
                    }
                }
            }
            }
        }

        AnimatedVisibility(
            visible = showItinerary,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            ItineraryOverlay(
                destination = destination,
                option = option,
                onClose = { showItinerary = false }
            )
        }
    }
}

@Composable
private fun ItineraryOverlay(
    destination: DestinationCandidate,
    option: PlanOption,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(Icons.Rounded.Close, "Fechar", onClose)
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Paradas e baldeações",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain
                    )
                    Text(
                        "Até ${destination.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    option.arrivalTime?.let { TimeUtils.formatTime(it) } ?: "--:--",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Lime
                )
            }
            HorizontalDivider(color = Divider)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                option.mapLegs.forEachIndexed { legIndex, leg ->
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (legIndex == 0) 4.dp else 14.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RouteNumber(
                                leg.routeShort,
                                background = routeBadgeBackground(leg.color),
                                contentColor = routeBadgeContent(
                                    routeBadgeBackground(leg.color),
                                    leg.textColor
                                )
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = leg.stops.firstOrNull()?.title
                                    ?.let { "Embarque em $it" } ?: "Embarque",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMain,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    itemsIndexed(leg.stops) { stopIndex, stop ->
                        val first = stopIndex == 0
                        val last = stopIndex == leg.stops.lastIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (first || last) 11.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (first || last) {
                                            parseHexColor(leg.color) ?: Lime
                                        } else {
                                            TextMuted.copy(alpha = 0.5f)
                                        }
                                    )
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stop.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (first || last) TextMain else TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (stop.subtitle.isNotBlank() && stop.subtitle != stop.title) {
                                    Text(
                                        text = stop.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (first || last) {
                                Text(
                                    text = if (first) "EMBARQUE" else "DESEMBARQUE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (first) Lime else Mint
                                )
                            }
                        }
                    }
                    val nextLeg = option.mapLegs.getOrNull(legIndex + 1)
                    if (nextLeg != null) {
                        item {
                            val transferName = if (legIndex == 0) {
                                option.transferName
                            } else {
                                option.transferName2
                            }
                            val walk = if (legIndex == 0) {
                                option.transferWalkMin
                            } else {
                                option.transferWalkMin2
                            }
                            val meters = if (legIndex == 0) {
                                option.transferDistanceMeters
                            } else {
                                option.transferDistanceMeters2
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Amber.copy(alpha = 0.10f))
                                    .border(
                                        1.dp,
                                        Amber.copy(alpha = 0.25f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "A pé",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Amber
                                )
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    text = buildString {
                                        append("Baldeação em ")
                                        append(transferName ?: nextLeg.stops.firstOrNull()?.title ?: "outro ponto")
                                        append(" · $walk min")
                                        meters?.let {
                                            append(" · ${LocationUtils.formatDistance(it)}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMain,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutePreviewMap(
    options: List<PlanOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    userLat: Double?,
    userLon: Double?
) {
    val option = options.getOrNull(selectedIndex) ?: return
    val points = buildList {
        add(option.originStop.lat to option.originStop.lon)
        option.secondLeg?.let {
            add(it.fromStop.lat to it.fromStop.lon)
            add(it.toStop.lat to it.toStop.lon)
        }
        option.thirdLeg?.let {
            add(it.fromStop.lat to it.fromStop.lon)
            add(it.toStop.lat to it.toStop.lon)
        }
        add(option.destinationStop.lat to option.destinationStop.lon)
    }.distinct()
    val previewStops = listOfNotNull(
        option.originStop,
        option.secondLeg?.fromStop,
        option.thirdLeg?.fromStop,
        option.destinationStop
    ).distinctBy { it.id }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(26.dp))
                .border(1.dp, Divider, RoundedCornerShape(26.dp))
        ) {
            BusMap(
                vehicles = emptyList(),
                stops = previewStops,
                selectedStop = null,
                routeShort = option.routeShort,
                routeColor = option.routeColor,
                routeTextColor = option.routeTextColor,
                shape = null,
                extraPolyline = points,
                userLat = userLat,
                userLon = userLon,
                modifier = Modifier.fillMaxSize(),
                interactive = false,
                fitKey = "plan-$selectedIndex-${option.routeShort}-${option.destinationStop.id}"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Ink.copy(alpha = 0.84f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    "PRÉVIA DA ROTA",
                    style = MaterialTheme.typography.labelSmall,
                    color = Lime
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(options.take(6)) { index, item ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Lime else Color.White.copy(alpha = 0.06f))
                        .border(
                            1.dp,
                            if (selected) Lime else Divider,
                            RoundedCornerShape(50)
                        )
                        .clickable { onSelect(index) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Rota ${index + 1}" +
                            (item.arrivalTime?.let { " · ${TimeUtils.formatTime(it)}" } ?: ""),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Ink else TextMain
                    )
                }
            }
        }
    }
}

@Composable
private fun NearbyLinesCard(candidate: DestinationCandidate) {
    GlassCard(padding = 16.dp) {
        Text(
            "LINHAS PERTO DO ENDEREÇO",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Não encontrei uma rota completa com os horários atuais. Estas linhas passam perto do destino:",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
        Spacer(Modifier.height(10.dp))
        candidate.nearbyStops.take(5).forEachIndexed { index, nearby ->
            if (index > 0) {
                HorizontalDivider(
                    color = Divider,
                    modifier = Modifier.padding(vertical = 9.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nearby.stop.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.DirectionsWalk,
                            contentDescription = "Caminhada",
                            tint = Mint,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${nearby.walkMin} min a pé · " +
                                LocationUtils.formatDistance(nearby.distanceMeters),
                            style = MaterialTheme.typography.labelSmall,
                            color = Mint
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = nearby.routes.take(5).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = Lime,
                    maxLines = 2,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun SelectedDestination(candidate: DestinationCandidate, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Lime.copy(alpha = 0.08f))
            .border(1.dp, Lime.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Place, null, tint = Lime, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Destino",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                candidate.label,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "trocar",
            style = MaterialTheme.typography.labelLarge,
            color = Lime,
            modifier = Modifier
                .clickable(onClick = onClear)
                .padding(8.dp)
        )
    }
}

@Composable
private fun OptionCard(
    option: PlanOption,
    onUse: () -> Unit,
    onMap: () -> Unit
) {
    val second = option.secondLeg
    val third = option.thirdLeg
    GlassCard(padding = 0.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onUse)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val badgeBackground = routeBadgeBackground(option.routeColor)
                RouteNumber(
                    option.routeShort,
                    background = badgeBackground,
                    contentColor = routeBadgeContent(badgeBackground, option.routeTextColor)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = option.routeName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "→ ${option.headsign}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (MetropolitanBridge.isMetropolitan(option.routeId)) {
                        Text(
                            text = "METROPOLITANA · HORÁRIO PROGRAMADO",
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (third != null) {
                        Pill(
                            text = "2 BALDEAÇÕES",
                            color = Amber,
                            background = Amber.copy(alpha = 0.12f)
                        )
                        Spacer(Modifier.height(4.dp))
                    } else if (second != null) {
                        Pill(
                            text = "1 BALDEAÇÃO",
                            color = Amber,
                            background = Amber.copy(alpha = 0.12f)
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    LiveBadge(live = option.live)
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = Divider)
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.DirectionsBus,
                    null,
                    tint = TextMuted,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = option.originStop.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.DirectionsWalk,
                        contentDescription = "Caminhada até o ponto",
                        tint = Mint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${option.walkMin} min · " +
                            LocationUtils.formatDistance(option.distanceMeters),
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Place,
                    null,
                    tint = TextMuted,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = option.destinationStop.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (second == null) {
                        "~${option.rideMinutes} min no ônibus"
                    } else {
                        "~${option.rideMinutes + second.rideMinutes} min total"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            if (second != null) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Divider)
                Spacer(Modifier.height(8.dp))
                Text(
                    "BALDEAÇÃO EM ${second.fromStop.title.uppercase()} · " +
                        "${option.transferWalkMin} MIN A PÉ" +
                        (option.transferDistanceMeters?.let {
                            " · ${LocationUtils.formatDistance(it)}"
                        } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val secondBackground = routeBadgeBackground(second.routeColor)
                    RouteNumber(
                        second.routeShort,
                        background = secondBackground,
                        contentColor = routeBadgeContent(secondBackground, second.routeTextColor)
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = second.routeName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "→ ${second.headsign}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (second.metropolitan) {
                            Text(
                                text = "METROPOLITANA · HORÁRIO PROGRAMADO",
                                style = MaterialTheme.typography.labelSmall,
                                color = Amber
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "EMBARQUE",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = TimeUtils.formatTime(second.departure),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextMain
                        )
                        if (second.vehicleId != null) {
                            Text(
                                "veículo ${second.vehicleId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mint
                            )
                        }
                    }
                }
                if (option.arrivalTime != null && third == null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Chega ~${TimeUtils.formatTime(option.arrivalTime)} · 1 baldeação",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint
                    )
                }
            }

            if (third != null) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Divider)
                Spacer(Modifier.height(8.dp))
                Text(
                    "BALDEAÇÃO EM ${third.fromStop.title.uppercase()} · " +
                        "${option.transferWalkMin2} MIN A PÉ" +
                        (option.transferDistanceMeters2?.let {
                            " · ${LocationUtils.formatDistance(it)}"
                        } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val thirdBackground = routeBadgeBackground(third.routeColor)
                    RouteNumber(
                        third.routeShort,
                        background = thirdBackground,
                        contentColor = routeBadgeContent(thirdBackground, third.routeTextColor)
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = third.routeName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "→ ${third.headsign}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "EMBARQUE",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = TimeUtils.formatTime(third.departure),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextMain
                        )
                        if (third.vehicleId != null) {
                            Text(
                                "veículo ${third.vehicleId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mint
                            )
                        }
                    }
                }
                if (option.arrivalTime != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Chega ~${TimeUtils.formatTime(option.arrivalTime)} · 2 baldeações",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "PRÓXIMO",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = option.nextTime?.let { TimeUtils.formatTime(it) } ?: "--:--",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextMain
                    )
                    if (option.vehicleId != null) {
                        Text(
                            "veículo ${option.vehicleId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Mint
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "SAIR DE CASA",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = when {
                            option.leaveAt == null -> "--:--"
                            option.leaveAt <= System.currentTimeMillis() -> "agora"
                            else -> TimeUtils.formatTime(option.leaveAt)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = Lime
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Ver no mapa",
                    style = MaterialTheme.typography.labelLarge,
                    color = Mint,
                    modifier = Modifier
                        .clickable(onClick = onMap)
                        .padding(vertical = 4.dp)
                )
                Text(
                    if (second == null) "Usar esta linha →" else "Usar a primeira linha →",
                    style = MaterialTheme.typography.labelLarge,
                    color = Lime,
                    modifier = Modifier
                        .clickable(onClick = onUse)
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}
