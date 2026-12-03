package br.dev.nibus.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import br.dev.nibus.UiState
import br.dev.nibus.data.Favorite
import br.dev.nibus.widget.NibusWidgetProvider

@Composable
fun SettingsScreen(
    state: UiState,
    onBack: () -> Unit,
    onSetup: () -> Unit,
    onSelectFavorite: (Favorite) -> Unit,
    onDeleteFavorite: (Favorite) -> Unit,
    onWalkMin: (Int) -> Unit,
    onBufferMin: (Int) -> Unit,
    onRefreshSec: (Int) -> Unit,
    onLocation: () -> Boolean,
    onUseLocation: (Boolean) -> Unit,
    onAutoAlerts: (Boolean) -> Unit,
    onUrbsCode: (String) -> Unit
) {
    val context = LocalContext.current
    val locationGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            onUseLocation(true)
            onLocation()
            Toast.makeText(context, "Localização ativada", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Permissão de localização negada", Toast.LENGTH_SHORT).show()
        }
    }

    AppBackground {
        Column(modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()) {
            ScreenHeader(
                title = "Ajustes",
                subtitle = "Seu trajeto, do seu jeito",
                onBack = onBack
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SectionHeader("MINHAS LINHAS")
                    Spacer(Modifier.height(8.dp))
                    GlassCard(padding = 0.dp) {
                        if (state.favorites.isEmpty()) {
                            Text(
                                "Nenhuma linha configurada ainda.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                modifier = Modifier.padding(18.dp)
                            )
                        } else {
                            state.favorites.forEachIndexed { index, favorite ->
                                FavoriteSettingRow(
                                    favorite = favorite,
                                    active = favorite.id == state.activeId,
                                    onSelect = { onSelectFavorite(favorite) },
                                    onDelete = { onDeleteFavorite(favorite) }
                                )
                                if (index < state.favorites.size - 1) {
                                    HorizontalDivider(color = Divider, modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = Divider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onSetup)
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = Lime, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Adicionar linha",
                                style = MaterialTheme.typography.titleMedium,
                                color = Lime
                            )
                        }
                    }
                }

                item {
                    SectionHeader("LOCALIZAÇÃO")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Usar localização em tempo real",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Recalcula a caminhada enquanto você se move",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = state.useLocation,
                                onCheckedChange = { checked ->
                                    when {
                                        !checked -> onUseLocation(false)
                                        locationGranted -> onUseLocation(true)
                                        else -> permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Ink,
                                    checkedTrackColor = Lime,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
                                )
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (locationGranted) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Mint.copy(alpha = 0.08f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.MyLocation,
                                    null,
                                    tint = Mint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = if (state.distanceToStop != null) {
                                        "Parada a ${state.distanceLabel} · ${state.walkMin} min a pé"
                                    } else {
                                        "Obtendo sua localização…"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Mint
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .clickable {
                                        if (onLocation()) {
                                            Toast.makeText(
                                                context,
                                                "Localização atualizada",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "Ainda não consegui obter sua localização",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.MyLocation,
                                    null,
                                    tint = Lime,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Atualizar localização agora",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Lime.copy(alpha = 0.10f))
                                    .clickable {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.MyLocation,
                                    null,
                                    tint = Lime,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Permitir acesso à localização",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Lime
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader("AVISOS")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Avisos automáticos",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Na hora de sair para o próximo ônibus que você consegue pegar",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = state.autoAlerts,
                                onCheckedChange = onAutoAlerts,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Ink,
                                    checkedTrackColor = Lime,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
                                )
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Funciona de 5h às 23h. Com o app fechado, o Android pode atrasar o aviso; o botão “avisar” agenda um alarme pontual.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted.copy(alpha = 0.8f)
                        )
                    }
                }

                item {
                    SectionHeader("CURITIBA · TEMPO REAL (OPCIONAL)")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Text(
                            "Se você tiver um código de acesso da URBS, cole aqui para ver os veículos no mapa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "A URBS fornece o código por solicitação (Lei de Acesso à Informação). O app consulta as posições no máximo a cada 2 minutos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted.copy(alpha = 0.75f)
                        )
                        Spacer(Modifier.height(10.dp))
                        var code by remember(state.urbsCode) { mutableStateOf(state.urbsCode) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Código URBS",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextMain),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Lime.copy(alpha = 0.6f),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                    focusedContainerColor = SurfaceDark,
                                    unfocusedContainerColor = SurfaceDark,
                                    cursorColor = Lime
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Lime)
                                    .clickable {
                                        onUrbsCode(code)
                                        Toast.makeText(
                                            context,
                                            if (code.isBlank()) "Código removido" else "Código salvo",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    "Salvar",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Ink
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader("WIDGET")
                    Spacer(Modifier.height(8.dp))
                    GlassCard(padding = 0.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val manager = AppWidgetManager.getInstance(context)
                                    if (manager.isRequestPinAppWidgetSupported) {
                                        val ok = manager.requestPinAppWidget(
                                            ComponentName(context, NibusWidgetProvider::class.java),
                                            null,
                                            null
                                        )
                                        if (!ok) {
                                            Toast.makeText(
                                                context,
                                                "Adicione o widget pela tela inicial",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Adicione o widget Nibus pela tela inicial",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Widgets,
                                null,
                                tint = Lime,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(9.dp))
                            Column {
                                Text(
                                    "Adicionar à tela inicial",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Próximo ônibus e hora de sair sem abrir o app",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader("TEMPO ATÉ A PARADA")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Caminhada até o ponto",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Quanto tempo você leva a pé",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Text(
                                "${state.walkMin} min",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Lime
                            )
                        }
                        Slider(
                            value = state.walkMin.toFloat(),
                            onValueChange = { onWalkMin(it.toInt()) },
                            valueRange = 0f..30f,
                            steps = 29,
                            colors = SliderDefaults.colors(
                                thumbColor = Lime,
                                activeTrackColor = Lime,
                                inactiveTrackColor = Color.White.copy(alpha = 0.08f)
                            )
                        )
                        HorizontalDivider(color = Divider)
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Folga de segurança",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Minutos extras antes do ônibus",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Text(
                                "${state.bufferMin} min",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextMain
                            )
                        }
                        Slider(
                            value = state.bufferMin.toFloat(),
                            onValueChange = { onBufferMin(it.toInt()) },
                            valueRange = 0f..10f,
                            steps = 9,
                            colors = SliderDefaults.colors(
                                thumbColor = Lime,
                                activeTrackColor = Lime,
                                inactiveTrackColor = Color.White.copy(alpha = 0.08f)
                            )
                        )
                        if (state.distanceToStop != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Mint.copy(alpha = 0.08f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.MyLocation, null, tint = Mint, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "Sua parada está a ${state.distanceLabel} em linha reta",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Mint
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.MyLocation, null, tint = Lime, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Calcular pela minha localização",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextMain
                            )
                        }
                    }
                }

                item {
                    SectionHeader("ATUALIZAÇÃO")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Atualizar a cada",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextMain
                                )
                                Text(
                                    "Com o app aberto",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Text(
                                "${state.refreshSec}s",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Lime
                            )
                        }
                        Slider(
                            value = state.refreshSec.toFloat(),
                            onValueChange = { onRefreshSec(it.toInt()) },
                            valueRange = 10f..60f,
                            steps = 9,
                            colors = SliderDefaults.colors(
                                thumbColor = Lime,
                                activeTrackColor = Lime,
                                inactiveTrackColor = Color.White.copy(alpha = 0.08f)
                            )
                        )
                    }
                }

                item {
                    SectionHeader("SOBRE")
                    Spacer(Modifier.height(8.dp))
                    GlassCard {
                        Text(
                            "Nibus 0.9.1",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextMain
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Previsões e posições em tempo real do transporte de São José dos Pinhais e Curitiba.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "São José dos Pinhais usa a plataforma Bus2/Mobilibus (tempo real). Curitiba usa o GTFS oficial da URBS, com horários programados. A ligação entre as cidades usa a linha metropolitana E21, também com horário programado. Este é um projeto independente, não oficial, e os serviços podem mudar sem aviso.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted.copy(alpha = 0.8f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Projeto 898 · dados Mobilibus",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteSettingRow(
    favorite: Favorite,
    active: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeBackground = if (active) {
            routeBadgeBackground(favorite.routeColor)
        } else {
            Color.White.copy(alpha = 0.06f)
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(badgeBackground),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = favorite.routeShort,
                style = MaterialTheme.typography.titleMedium,
                color = if (active) {
                    routeBadgeContent(badgeBackground, favorite.routeTextColor)
                } else {
                    TextMain
                },
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = favorite.stopLabel,
                style = MaterialTheme.typography.titleMedium,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = favorite.headsign,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (active) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Lime),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, null, tint = Ink, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Remover",
                tint = Danger.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
