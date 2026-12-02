package br.dev.nibus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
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
import br.dev.nibus.UiState
import br.dev.nibus.data.TimeUtils

@Composable
fun MapScreen(
    state: UiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAlarm: () -> Unit
) {
    val favorite = state.active
    val next = state.next
    val leaveAt = state.leaveAt
    val leaveNow = state.shouldLeaveNow
    if (favorite == null) {
        AppBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(20.dp)
            ) {
                IconAction(Icons.Rounded.ArrowBack, "Voltar", onBack)
                Spacer(Modifier.height(40.dp))
                Text(
                    "Nenhuma linha selecionada",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextMain
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Ink)) {
        BusMap(
            vehicles = state.vehicles,
            stops = state.direction?.stops.orEmpty(),
            selectedStop = favorite,
            routeShort = favorite.routeShort,
            routeColor = favorite.routeColor,
            routeTextColor = favorite.routeTextColor,
            shape = state.direction?.shape,
            userLat = state.userLat,
            userLon = state.userLon,
            modifier = Modifier.fillMaxSize(),
            interactive = true,
            fitKey = "${favorite.id}-${state.direction?.dir}"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Ink.copy(alpha = 0.92f), Color.Transparent)
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.Rounded.ArrowBack, "Voltar", onBack)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = favorite.routeShort,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Lime
                    )
                    Spacer(Modifier.width(8.dp))
                    LiveBadge(live = state.vehicles.isNotEmpty())
                }
                Text(
                    text = favorite.routeName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconAction(
                Icons.Rounded.Refresh,
                "Atualizar",
                onRefresh,
                tint = if (state.refreshing) Lime else TextMain
            )
        }

        GlassCard(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .fillMaxWidth(),
            padding = 16.dp
        ) {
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
                            "${state.vehicles.size} veículo(s) na linha · ${state.walkMin} min a pé"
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
                        .background(if (state.shouldLeaveNow) Amber else Lime)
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
                            text = "${TimeUtils.formatTime(next.time)} · ${TimeUtils.countdownLabel(next.time, state.now)}",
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
}
