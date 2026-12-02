package br.dev.nibus.ui

import android.Manifest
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.dev.nibus.UiState
import br.dev.nibus.data.Favorite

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
    onLocation: () -> Boolean
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            if (onLocation()) {
                Toast.makeText(context, "Tempo a pé atualizado", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Não consegui obter sua localização", Toast.LENGTH_SHORT).show()
            }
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
                            "Nibus 0.1",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextMain
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Previsões e posições em tempo real do transporte de São José dos Pinhais.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Os dados vêm da plataforma Bus2/Mobilibus, a mesma usada pelo app oficial VEM. Este é um projeto independente, não oficial, e o serviço pode mudar sem aviso.",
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
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) Lime else Color.White.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = favorite.routeShort,
                style = MaterialTheme.typography.titleMedium,
                color = if (active) Ink else TextMain,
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
