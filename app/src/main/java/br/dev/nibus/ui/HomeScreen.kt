package br.dev.nibus.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import br.dev.nibus.UiState
import br.dev.nibus.data.AddressGeocoder
import br.dev.nibus.data.AddressResult
import br.dev.nibus.data.Departure
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.SearchHistory
import br.dev.nibus.data.SearchHistoryItem
import br.dev.nibus.data.TimeUtils
import br.dev.nibus.notify.LeaveAlarm
import androidx.compose.runtime.remember
import kotlin.math.ceil
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    state: UiState,
    onSetup: () -> Unit,
    onSettings: () -> Unit,
    onMap: () -> Unit,
    onPlan: () -> Unit,
    onRefresh: () -> Unit,
    onSelectFavorite: (Favorite) -> Unit,
    onSearch: (String) -> Unit,
    onAddressSelected: (AddressResult) -> Unit,
    history: List<SearchHistoryItem>,
    onHistorySelected: (SearchHistoryItem) -> Unit
) {
    val context = LocalContext.current
    var homeQuery by rememberSaveable { mutableStateOf("") }
    var homeSuggestions by remember { mutableStateOf(emptyList<AddressResult>()) }
    var homeSearching by remember { mutableStateOf(false) }

    LaunchedEffect(homeQuery) {
        val q = homeQuery.trim()
        if (q.length < 3) {
            homeSuggestions = emptyList()
            homeSearching = false
            return@LaunchedEffect
        }
        homeSearching = true
        delay(350)
        val results = runCatching { AddressGeocoder.search(q) }.getOrDefault(emptyList())
        if (homeQuery.trim() == q) {
            homeSuggestions = results
            homeSearching = false
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    AppBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 14.dp,
                bottom = 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HomeHeader(
                    subtitle = state.active?.routeShort?.let { "Linha $it · ${state.city.label}" } ?: state.city.label,
                    onSettings = onSettings,
                    onRefresh = onRefresh,
                    refreshing = state.refreshing
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchField(
                        value = homeQuery,
                        onValueChange = { homeQuery = it },
                        placeholder = "Para onde você vai?",
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (homeQuery.isBlank()) Color.White.copy(alpha = 0.06f) else Lime)
                            .clickable(enabled = homeQuery.isNotBlank()) {
                                onSearch(homeQuery.trim())
                            }
                            .padding(horizontal = 15.dp, vertical = 17.dp)
                    ) {
                        Text(
                            "Buscar",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (homeQuery.isBlank()) TextMuted else Ink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (homeQuery.isBlank() && history.isNotEmpty()) {
                item {
                    SearchHistoryCard(
                        items = history,
                        onSelect = onHistorySelected,
                        onClear = { SearchHistory.clear(context) }
                    )
                }
            }

            if (homeQuery.trim().length >= 3) {
                item {
                    if (homeSearching) {
                        Text(
                            "Buscando sugestões…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    } else if (homeSuggestions.isNotEmpty()) {
                        Column {
                            Text(
                                "SUGESTÕES",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                            GlassCard(padding = 0.dp) {
                                homeSuggestions.take(5).forEachIndexed { index, address ->
                                    HomeSuggestionRow(address) {
                                        homeQuery = address.shortName
                                        onAddressSelected(address)
                                    }
                                    if (index < minOf(4, homeSuggestions.size - 1)) {
                                        HorizontalDivider(
                                            color = Divider,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.error != null) {
                item { ErrorBanner(state.error, onRetry = onRefresh) }
            }

            item {
                MapPreview(
                    state = state,
                    onOpen = onMap
                )
            }

            if (state.active == null) {
                item {
                    HomeSetupHint(onSetup = onSetup)
                }
            } else {
                item {
                    ActiveRouteCard(
                        favorite = state.active,
                        onChange = onSetup
                    )
                }

                if (state.favorites.size > 1) {
                    item {
                        FavoriteStrip(
                            favorites = state.favorites,
                            activeId = state.active.id,
                            onSelect = onSelectFavorite,
                            onAdd = onSetup
                        )
                    }
                }

                item {
                    HeroCard(
                        state = state,
                        onAlarm = {
                            val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            if (needsPermission) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                Toast.makeText(
                                    context,
                                    "Autorize as notificações para receber o aviso.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                val next = state.next
                                if (next == null) {
                                    Toast.makeText(
                                        context,
                                        "Ainda não há uma previsão para programar o aviso.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    val at = LeaveAlarm.schedule(
                                        context,
                                        state.active,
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
                        }
                    )
                }

                item {
                    DeparturesList(
                        state = state
                    )
                }

                item {
                    Text(
                        text = when {
                            state.lastUpdated == null -> "Buscando dados ao vivo…"
                            else -> "Atualizado ${relativeTime(state.now - state.lastUpdated)} · toque para atualizar"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onRefresh)
                            .padding(vertical = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }

        BottomBar(
            current = Tab.Home,
            onSelect = { tab ->
                when (tab) {
                    Tab.Home -> Unit
                    Tab.Map -> onMap()
                    Tab.Settings -> onSettings()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
        )
    }
}

@Composable
private fun HomeSuggestionRow(address: AddressResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Lime.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Place,
                contentDescription = null,
                tint = Lime,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = address.shortName,
                style = MaterialTheme.typography.titleSmall,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = address.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun HomeSetupHint(onSetup: () -> Unit) {
    GlassCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Lime.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.DirectionsBus,
                    contentDescription = null,
                    tint = Lime,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Ainda não escolheu uma linha fixa",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextMain
                )
                Text(
                    "Use a busca acima para ir a um endereço ou configure uma linha e parada para acompanhar o próximo ônibus.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Escolher linha e parada →",
            style = MaterialTheme.typography.labelLarge,
            color = Lime,
            modifier = Modifier
                .clickable(onClick = onSetup)
                .padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun HomeHeader(
    subtitle: String,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulsingDot(color = Lime, size = 6.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "NIBUS",
                    style = MaterialTheme.typography.labelSmall,
                    color = Lime,
                    letterSpacing = 3.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Seu ônibus,\nao vivo.",
                style = MaterialTheme.typography.headlineLarge,
                color = TextMain,
                lineHeight = 40.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            IconAction(
                icon = Icons.Rounded.Settings,
                contentDescription = "Ajustes",
                onClick = onSettings
            )
            Spacer(Modifier.height(8.dp))
            IconAction(
                icon = Icons.Rounded.Refresh,
                contentDescription = "Atualizar",
                onClick = onRefresh,
                tint = if (refreshing) Lime else TextMuted
            )
        }
    }
}

@Composable
private fun ActiveRouteCard(
    favorite: Favorite,
    onChange: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceDark.copy(alpha = 0.9f))
            .border(1.dp, Divider, RoundedCornerShape(22.dp))
            .clickable(onClick = onChange)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeBackground = routeBadgeBackground(favorite.routeColor)
        RouteNumber(
            favorite.routeShort,
            background = badgeBackground,
            contentColor = routeBadgeContent(badgeBackground, favorite.routeTextColor)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = favorite.routeName,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (favorite.destinationName.isNotBlank()) {
                        "para ${favorite.destinationName}"
                    } else {
                        favorite.headsign
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = "trocar",
            style = MaterialTheme.typography.labelSmall,
            color = Lime
        )
    }
}

@Composable
private fun FavoriteStrip(
    favorites: List<Favorite>,
    activeId: String,
    onSelect: (Favorite) -> Unit,
    onAdd: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        favorites.forEach { favorite ->
            val selected = favorite.id == activeId
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) Lime else Color.White.copy(alpha = 0.05f))
                    .clickable { onSelect(favorite) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = favorite.routeShort,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) Ink else TextMain
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = favorite.stopLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Ink.copy(alpha = 0.7f) else TextMuted,
                    maxLines = 1,
                    modifier = Modifier.width(132.dp),
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .border(1.dp, Divider, RoundedCornerShape(50))
                .clickable(onClick = onAdd)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Add, null, tint = TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("nova", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}

@Composable
private fun HeroCard(
    state: UiState,
    onAlarm: () -> Unit
) {
    val next: Departure? = state.next
    val missedArrival = state.nextArrival
    val minutes = state.nextMinutes
    val leaveAt = state.leaveAt
    val leaveNow = state.shouldLeaveNow

    val glow = if (leaveNow) Amber.copy(alpha = 0.16f) else Lime.copy(alpha = 0.10f)
    val shape = RoundedCornerShape(30.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF17271D), Color(0xFF0C1511))
                )
            )
            .border(1.dp, Lime.copy(alpha = 0.16f), shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        listOf(glow, Color.Transparent),
                        radius = 700f
                    )
                )
                .padding(20.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiveBadge(live = next?.live == true)
                    Spacer(Modifier.width(8.dp))
                    Pill(text = "LINHA ${state.active?.routeShort ?: "--"}", color = TextMain)
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (leaveNow) Amber else Lime)
                            .clickable(onClick = onAlarm)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = "Programar aviso",
                                tint = Ink,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "avisar",
                                style = MaterialTheme.typography.labelSmall,
                                color = Ink
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (next == null) {
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.displayLarge,
                        color = TextMuted
                    )
                    Text(
                        text = "Sem previsões para esta parada agora",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMuted
                    )
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        AnimatedContent(
                            targetState = minutes ?: 0,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                            label = "minutos"
                        ) { value ->
                            Text(
                                text = if (value > 99) "99+" else "$value",
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = if (value > 99) 76.sp else 108.sp
                                ),
                                color = if (leaveNow) Amber else Lime
                            )
                        }
                        Column(
                            modifier = Modifier.padding(bottom = 14.dp, start = 6.dp)
                        ) {
                            Text(
                                text = "min",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextMuted
                            )
                            Text(
                                text = "para o ponto",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "PREVISTO",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                text = TimeUtils.formatTime(next.time),
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextMain
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val progressTarget = (minutes ?: 30).coerceIn(0, 30) / 30f
                    val progress by animateFloatAsState(
                        targetValue = progressTarget,
                        animationSpec = tween(600),
                        label = "progresso"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.07f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (leaveNow) Amber else Lime)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Place,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = state.active?.stopLabel.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val vehicle = next?.vehicleId
                        if (!vehicle.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "veículo $vehicle",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mint
                            )
                        }
                    }

                    if (state.missedNext && missedArrival != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(Amber, CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "O das ${TimeUtils.formatTime(missedArrival.time)} não dá tempo. Este é o próximo que você pega.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Amber.copy(alpha = 0.9f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Divider)
                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1.2f)) {
                        Text(
                            text = "SAIR DE CASA",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = when {
                                leaveAt == null -> "—"
                                leaveNow -> "agora"
                                else -> TimeUtils.formatTime(leaveAt)
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (leaveNow) Amber else Lime
                        )
                    }
                    StatBlock(
                        label = "A PÉ",
                        value = "${state.walkMin} min",
                        modifier = Modifier.weight(1f)
                    )
                    StatBlock(
                        label = if (state.distanceLabel != null) "DISTÂNCIA" else "FOLGA",
                        value = state.distanceLabel ?: "${state.bufferMin} min",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MapPreview(
    state: UiState,
    onOpen: () -> Unit
) {
    val favorite = state.active
    val filter = state.mapRouteFilter?.takeIf { it.isNotBlank() }
    val allVehicles = if (filter == null) {
        state.mapVehicles
    } else {
        state.mapVehicles.filter { it.line == filter }
    }
    val vehicles = allVehicles
    val selectedRoute = state.routes.firstOrNull { it.shortName == filter }
    val direction = if (filter != null && filter == favorite?.routeShort) {
        state.mapDirection ?: state.direction
    } else {
        state.mapDirection
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(26.dp))
            .clickable(onClick = onOpen)
    ) {
        Box {
            BusMap(
                vehicles = vehicles,
                stops = direction?.stops.orEmpty(),
                selectedStop = favorite?.takeIf { filter == favorite.routeShort },
                routeShort = filter.orEmpty(),
                routeColor = selectedRoute?.color ?: favorite?.routeColor,
                routeTextColor = selectedRoute?.textColor ?: favorite?.routeTextColor,
                routes = state.routes,
                shape = direction?.shape,
                userLat = state.userLat,
                userLon = state.userLon,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                interactive = false,
                fitKey = "home-${filter.orEmpty()}",
                showLabels = filter != null
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(SurfaceDark.copy(alpha = 0.86f))
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (filter != null) "MAPA DA LINHA $filter" else "MAPA AO VIVO",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Spacer(Modifier.weight(1f))
                PulsingDot(
                    color = if (vehicles.isEmpty() || !state.city.realtime) TextMuted else Mint
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        !state.city.realtime -> "configure a URBS"
                        state.mapLoading -> "atualizando"
                        vehicles.isEmpty() -> "sem veículos"
                        filter != null -> "${vehicles.size} na linha"
                        else -> "${vehicles.size} na cidade"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (vehicles.isNotEmpty() && state.city.realtime) Mint else TextMuted
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Lime.copy(alpha = 0.16f))
                        .clickable(onClick = onOpen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.OpenInFull,
                        contentDescription = "Expandir mapa",
                        tint = Lime,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DeparturesList(state: UiState) {
    Column {
        SectionHeader(
            title = "PRÓXIMOS ÔNIBUS",
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            action = {
                Text(
                    text = "toque para atualizar",
                    style = MaterialTheme.typography.labelSmall,
                    color = Lime.copy(alpha = 0.8f)
                )
            }
        )
        Spacer(Modifier.height(8.dp))
        GlassCard(padding = 0.dp) {
            if (state.departures.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.AccessTime,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Nenhuma previsão no momento",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMuted
                    )
                    Text(
                        text = "A linha pode estar fora do horário de operação.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted.copy(alpha = 0.7f)
                    )
                }
            } else {
                state.departures.take(5).forEachIndexed { index, departure ->
                    DepartureRow(
                        departure = departure,
                        now = state.now,
                        index = index
                    )
                    if (index < minOf(4, state.departures.size - 1)) {
                        HorizontalDivider(
                            color = Divider,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DepartureRow(
    departure: Departure,
    now: Long,
    index: Int
) {
    val mins = TimeUtils.minutesUntil(departure.time, now)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = TimeUtils.formatTime(departure.time),
            style = MaterialTheme.typography.titleLarge,
            color = if (index == 0) TextMain else TextMain.copy(alpha = 0.85f)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (departure.vehicleId != null) "veículo ${departure.vehicleId}" else "horário previsto",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (departure.live) {
            LiveBadge(live = true)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = TimeUtils.countdownLabel(departure.time, now),
            style = MaterialTheme.typography.labelLarge,
            color = when {
                mins <= 2 -> Amber
                index == 0 -> Lime
                else -> TextMuted
            },
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.05f))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun EmptyState(
    loading: Boolean,
    cityLabel: String,
    onSetup: () -> Unit,
    onPlan: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Lime.copy(alpha = 0.10f))
                .border(1.dp, Lime.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.DirectionsBus,
                contentDescription = null,
                tint = Lime,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Para onde você vai?",
            style = MaterialTheme.typography.headlineMedium,
            color = TextMain
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (loading) {
                "Carregando as linhas de $cityLabel…"
            } else {
                "Digite um endereço, terminal ou bairro. O Nibus mostra as linhas que passam perto de você e vão até lá."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 20.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Lime)
                .clickable(enabled = !loading, onClick = onPlan)
                .padding(horizontal = 20.dp, vertical = 13.dp)
        ) {
            Text(
                text = if (loading) "Aguarde…" else "Digitar um destino",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "ou escolher uma linha e parada fixa",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !loading, onClick = onSetup)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun relativeTime(millis: Long): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    return when {
        seconds < 5 -> "agora"
        seconds < 60 -> "há ${seconds}s"
        else -> "há ${ceil(seconds / 60.0).toInt()} min"
    }
}
