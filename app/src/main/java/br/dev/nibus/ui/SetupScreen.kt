package br.dev.nibus.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import br.dev.nibus.UiState
import br.dev.nibus.data.BusRoute
import br.dev.nibus.data.RouteDirection
import br.dev.nibus.data.Stop
import br.dev.nibus.util.LocationUtils
import java.text.Normalizer

@Composable
fun SetupScreen(
    state: UiState,
    onClose: () -> Unit,
    onBackStep: () -> Unit,
    onChooseRoute: (BusRoute) -> Unit,
    onChooseDirection: (RouteDirection) -> Unit,
    onSave: (Stop) -> Unit,
    onRetryRoutes: () -> Unit,
    onDone: () -> Unit,
    onLocationGranted: () -> Unit
) {
    val context = LocalContext.current
    val locationGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            onLocationGranted()
            Toast.makeText(context, "Localização ativada", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Permissão de localização negada", Toast.LENGTH_SHORT).show()
        }
    }
    val enableLocation = {
        if (locationGranted) {
            onLocationGranted()
        } else {
            locationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }
    val route = state.setupRoute
    val direction = state.setupDirection
    val step = when {
        direction != null -> 2
        route != null -> 1
        else -> 0
    }

    AppBackground {
        Column(modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()) {
            ScreenHeader(
                title = when (step) {
                    0 -> "Escolha a linha"
                    1 -> "Escolha o sentido"
                    else -> "Escolha a parada"
                },
                subtitle = when (step) {
                    0 -> if (state.routes.isNotEmpty()) {
                        "${state.routes.size} linhas de ${state.city.label}"
                    } else {
                        "São José dos Pinhais"
                    }
                    1 -> route?.displayName.orEmpty()
                    else -> direction?.headsign.orEmpty()
                },
                onBack = {
                    when (step) {
                        0 -> onClose()
                        else -> onBackStep()
                    }
                }
            )

            StepIndicator(step = step)

            if (step == 0) {
                RouteStep(
                    state = state,
                    onChooseRoute = onChooseRoute,
                    onRetry = onRetryRoutes
                )
            }

            if (step == 1 && route != null) {
                if (state.setupLoading) {
                    LoadingBlock("Carregando sentidos…")
                } else if (state.setupError != null) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        ErrorBanner(state.setupError) { onChooseRoute(route) }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            SelectedRouteRow(route)
                            Spacer(Modifier.height(6.dp))
                        }
                        items(state.setupDirections, key = { it.dir }) { dir ->
                            DirectionCard(dir) { onChooseDirection(dir) }
                        }
                    }
                }
            }

            if (step == 2 && direction != null) {
                StopStep(
                    state = state,
                    direction = direction,
                    locationGranted = locationGranted,
                    onEnableLocation = enableLocation,
                    onSave = { stop ->
                        onSave(stop)
                        onDone()
                    }
                )
            }
        }
    }
}

@Composable
private fun StepIndicator(step: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (index <= step) Lime else Color.White.copy(alpha = 0.08f))
            )
        }
    }
}

@Composable
private fun RouteStep(
    state: UiState,
    onChooseRoute: (BusRoute) -> Unit,
    onRetry: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }

    if (state.loadingRoutes) {
        LoadingBlock("Carregando linhas…")
        return
    }

    if (state.routes.isEmpty()) {
        Column(modifier = Modifier.padding(20.dp)) {
            ErrorBanner(
                state.error ?: "Não foi possível carregar as linhas",
                onRetry = onRetry
            )
        }
        return
    }

    val filtered = remember(query, state.routes) {
        val q = query.normalize()
        state.routes.filter {
            q.isBlank() ||
                it.shortName.contains(q) ||
                it.longName.normalize().contains(q) ||
                it.categoryLabel.normalize().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Número ou nome da linha",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { route ->
                RouteRow(route) { onChooseRoute(route) }
            }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        text = "Nenhuma linha encontrada",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteRow(route: BusRoute, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeBackground = routeBadgeBackground(route.color)
        RouteNumber(
            route.shortName,
            background = badgeBackground,
            contentColor = routeBadgeContent(badgeBackground, route.textColor)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = route.longName,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = route.categoryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SelectedRouteRow(route: BusRoute) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Lime.copy(alpha = 0.08f))
            .border(1.dp, Lime.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeBackground = routeBadgeBackground(route.color)
        RouteNumber(
            route.shortName,
            background = badgeBackground,
            contentColor = routeBadgeContent(badgeBackground, route.textColor)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = route.longName,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = route.categoryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun DirectionCard(direction: RouteDirection, onClick: () -> Unit) {
    val first = direction.stops.firstOrNull()
    val last = direction.stops.lastOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Lime.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.DirectionsBus,
                contentDescription = null,
                tint = Lime,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = direction.headsign,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${direction.stops.size} paradas · ${first?.title.orEmpty()} → ${last?.title.orEmpty()}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StopStep(
    state: UiState,
    direction: RouteDirection,
    locationGranted: Boolean,
    onEnableLocation: () -> Unit,
    onSave: (Stop) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var nearby by rememberSaveable { mutableStateOf(true) }

    val entries = remember(query, direction, state.userLat, state.userLon) {
        val q = query.normalize()
        direction.stops
            .filter { stop ->
                q.isBlank() ||
                    stop.title.normalize().contains(q) ||
                    stop.subtitle.normalize().contains(q) ||
                    stop.seq.toString() == q
            }
            .map { stop ->
                val distance = if (state.userLat != null && state.userLon != null) {
                    LocationUtils.distanceMeters(
                        state.userLat,
                        state.userLon,
                        stop.lat,
                        stop.lon
                    )
                } else {
                    null
                }
                stop to distance
            }
    }
    val sorted = remember(entries, nearby, state.userLat) {
        if (nearby && state.userLat != null) {
            entries.sortedBy { it.second ?: Float.MAX_VALUE }
        } else {
            entries
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Rua, bairro ou ponto de referência",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        if (!locationGranted) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Lime.copy(alpha = 0.08f))
                    .clickable(onClick = onEnableLocation)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.MyLocation,
                    null,
                    tint = Lime,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Usar minha localização",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMain
                    )
                    Text(
                        "Para mostrar as paradas mais próximas primeiro",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            }
        } else if (state.userLat != null) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 2.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (nearby) Lime else Color.White.copy(alpha = 0.05f))
                        .clickable { nearby = true }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Perto de mim",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (nearby) Ink else TextMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (!nearby) Lime else Color.White.copy(alpha = 0.05f))
                        .clickable { nearby = false }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Ordem da linha",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (!nearby) Ink else TextMuted
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sorted, key = { it.first.id }) { (stop, distance) ->
                StopRow(
                    stop = stop,
                    distanceMeters = distance,
                    nearest = nearby && state.userLat != null && stop.id == sorted.firstOrNull()?.first?.id,
                    onClick = { onSave(stop) }
                )
            }
            if (sorted.isEmpty()) {
                item {
                    Text(
                        text = "Nenhuma parada encontrada",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StopRow(
    stop: Stop,
    distanceMeters: Float?,
    nearest: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceDark)
            .border(1.dp, Divider, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${stop.seq}",
                style = MaterialTheme.typography.labelLarge,
                color = Lime
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stop.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stop.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (distanceMeters != null) {
                Text(
                    text = LocationUtils.formatDistance(distanceMeters),
                    style = MaterialTheme.typography.labelSmall,
                    color = Mint
                )
            }
            if (nearest) {
                Spacer(Modifier.height(3.dp))
                Pill(
                    text = "MAIS PRÓXIMA",
                    color = Ink,
                    background = Lime
                )
            }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = {
            Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = TextMuted)
        },
        leadingIcon = {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted)
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextMain),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Lime.copy(alpha = 0.6f),
            unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
            focusedContainerColor = SurfaceDark,
            unfocusedContainerColor = SurfaceDark,
            cursorColor = Lime
        )
    )
}

@Composable
private fun LoadingBlock(message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            color = Lime,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted
        )
    }
}

private fun String.normalize(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .trim()
