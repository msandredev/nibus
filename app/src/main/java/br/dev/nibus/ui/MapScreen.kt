package br.dev.nibus.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.dev.nibus.MapVehicleDetails
import br.dev.nibus.UiState
import br.dev.nibus.data.MetropolitanBridge
import br.dev.nibus.data.TimeUtils

@Composable
fun MapScreen(
    state: UiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAlarm: () -> Unit,
    onSelectLine: (String?) -> Unit,
    onVehicleClick: (br.dev.nibus.data.Vehicle) -> Unit,
    onClearVehicle: () -> Unit
) {
    val filter = state.mapRouteFilter?.takeIf { it.isNotBlank() }
    val vehicles = if (filter == null) {
        state.mapVehicles
    } else {
        state.mapVehicles.filter { it.line == filter }
    }
    val selectedRoute = state.routes.firstOrNull { it.shortName == filter }
    val selectedMetro = MetropolitanBridge.lines.firstOrNull { it.shortName == filter }
    val favorite = state.active
    val direction = if (filter != null && filter == favorite?.routeShort) {
        state.mapDirection ?: state.direction
    } else {
        state.mapDirection
    }
    val details = state.mapVehicleDetails
    val lines = (state.mapVehicles.mapNotNull { it.line } + listOfNotNull(favorite?.routeShort))
        .filter { it.isNotBlank() && it != "0" }
        .distinct()
        .sortedWith(
            compareBy(
                { it != filter },
                { it.toIntOrNull() == null },
                { it.toIntOrNull() ?: 0 },
                { it }
            )
        )
        .take(40)

    Box(modifier = Modifier.fillMaxSize().background(Ink)) {
        BusMap(
            vehicles = vehicles,
            stops = direction?.stops.orEmpty(),
            selectedStop = favorite?.takeIf { filter == favorite.routeShort },
            routeShort = filter.orEmpty(),
            routeColor = selectedRoute?.color ?: favorite?.routeColor ?: selectedMetro?.color,
            routeTextColor = selectedRoute?.textColor ?: favorite?.routeTextColor
                ?: selectedMetro?.textColor,
            routes = state.routes,
            shape = direction?.shape,
            userLat = state.userLat,
            userLon = state.userLon,
            modifier = Modifier.fillMaxSize(),
            interactive = true,
            fitKey = "map-${filter.orEmpty()}-${vehicles.size}",
            fitPadding = 170,
            selectedVehicleId = details?.vehicle?.id,
            showLabels = filter != null,
            onVehicleClick = onVehicleClick
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Ink.copy(alpha = 0.96f), Ink.copy(alpha = 0.55f), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(Icons.Rounded.ArrowBack, "Voltar", onBack)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = filter ?: "Mapa ao vivo",
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (filter != null) Lime else TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        LiveBadge(live = state.city.realtime && vehicles.isNotEmpty())
                    }
                    Text(
                        text = when {
                            !state.city.realtime -> "Configure o código URBS para ver os veículos"
                            filter != null -> selectedRoute?.displayName
                                ?: selectedMetro?.name
                                ?: "${vehicles.size} veículo(s) nesta linha"
                            else -> "${vehicles.size} veículo(s) na cidade"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconAction(
                    Icons.Rounded.Refresh,
                    "Atualizar",
                    onRefresh,
                    tint = if (state.mapLoading || state.refreshing) Lime else TextMain
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    MapLineChip(
                        label = "Todos",
                        selected = filter == null,
                        onClick = { onSelectLine(null) }
                    )
                }
                items(lines) { line ->
                    MapLineChip(
                        label = line,
                        selected = filter == line,
                        onClick = { onSelectLine(line) }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .fillMaxWidth()
        ) {
            when {
                details != null -> VehicleDetailsCard(
                    details = details,
                    onClose = onClearVehicle,
                    onShowAll = { onSelectLine(null) }
                )
                favorite != null && (filter == null || filter == favorite.routeShort) -> {
                    ActiveMapCard(
                        state = state,
                        vehicleCount = vehicles.size,
                        onAlarm = onAlarm
                    )
                }
                else -> MapHintCard(
                    filter = filter,
                    vehicleCount = vehicles.size,
                    realtime = state.city.realtime
                )
            }
        }
    }
}

@Composable
private fun MapLineChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Lime else Ink.copy(alpha = 0.82f))
            .border(
                1.dp,
                if (selected) Lime else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Ink else TextMain,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ActiveMapCard(
    state: UiState,
    vehicleCount: Int,
    onAlarm: () -> Unit
) {
    val favorite = state.active ?: return
    val next = state.next
    val leaveAt = state.leaveAt
    val leaveNow = state.shouldLeaveNow
    GlassCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Place,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = favorite.stopLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (state.city.realtime) {
                        "$vehicleCount veículo(s) · ${state.walkMin} min a pé"
                    } else {
                        "Horários oficiais · ${state.walkMin} min a pé"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (leaveNow) Amber else Lime)
                    .clickable(onClick = onAlarm)
                    .padding(horizontal = 13.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.NotificationsActive,
                        contentDescription = null,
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

        if (next != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "PRÓXIMO ÔNIBUS",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = "${TimeUtils.formatTime(next.time)} · " +
                            TimeUtils.countdownLabel(next.time, state.now),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextMain
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "SAIR DE CASA",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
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
            }
        }
    }
}

@Composable
private fun VehicleDetailsCard(
    details: MapVehicleDetails,
    onClose: () -> Unit,
    onShowAll: () -> Unit
) {
    val route = details.route
    val metro = MetropolitanBridge.lines.firstOrNull {
        it.shortName == details.vehicle.line
    }
    val line = route?.shortName ?: details.vehicle.line ?: metro?.shortName ?: "?"
    val name = route?.displayName ?: metro?.name ?: "Linha $line"
    val headsign = details.direction?.headsign ?: details.vehicle.label
    val background = routeBadgeBackground(route?.color ?: metro?.color)
    val content = routeBadgeContent(background, route?.textColor ?: metro?.textColor)
    val stops = details.direction?.stops.orEmpty()
    GlassCard(padding = 0.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RouteNumber(line, background = background, contentColor = content)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("Veículo ${details.vehicle.id}")
                            if (!headsign.isNullOrBlank()) append(" · $headsign")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconAction(Icons.Rounded.Close, "Fechar", onClose)
            }

            if (stops.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${stops.first().title} → ${stops.last().title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            if (details.stop != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Place,
                        contentDescription = null,
                        tint = Mint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = details.stop.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = details.walkMin?.let { "$it min a pé" } ?: "no ponto",
                        style = MaterialTheme.typography.labelSmall,
                        color = Mint
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Divider)
            Spacer(Modifier.height(10.dp))
            Text(
                "PRÓXIMAS SAÍDAS NESTE PONTO",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            if (details.departures.isEmpty()) {
                Text(
                    text = if (metro != null) {
                        "Horário programado da linha metropolitana."
                    } else {
                        "Sem previsões neste ponto agora."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted.copy(alpha = 0.8f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    details.departures.take(4).forEach { departure ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = TimeUtils.formatTime(departure.time),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextMain
                            )
                            Text(
                                text = TimeUtils.countdownLabel(departure.time, System.currentTimeMillis()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (departure.live) Mint else TextMuted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Lime)
                        .clickable { onShowAll() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Ver todos os ônibus",
                        style = MaterialTheme.typography.labelLarge,
                        color = Ink
                    )
                }
            }
        }
    }
}

@Composable
private fun MapHintCard(
    filter: String?,
    vehicleCount: Int,
    realtime: Boolean
) {
    GlassCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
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
            Column {
                Text(
                    text = when {
                        !realtime -> "Tempo real indisponível"
                        filter != null -> "Linha $filter selecionada"
                        else -> "Toque em um ônibus"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextMain
                )
                Text(
                    text = when {
                        !realtime -> "Configure o código URBS em Ajustes para ver os veículos em Curitiba."
                        filter != null -> "$vehicleCount veículo(s) desta linha no mapa."
                        else -> "$vehicleCount veículo(s) no mapa. Toque para ver a rota e os horários."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }
        }
    }
}
