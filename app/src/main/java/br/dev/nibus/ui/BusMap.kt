package br.dev.nibus.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import br.dev.nibus.data.BusRoute
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.ResilientDns
import br.dev.nibus.data.Stop
import br.dev.nibus.data.Vehicle
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.modules.CantContinueException
import org.osmdroid.tileprovider.modules.IFilesystemCache
import org.osmdroid.tileprovider.modules.INetworkAvailablityCheck
import org.osmdroid.tileprovider.modules.MapTileDownloader
import org.osmdroid.tileprovider.modules.TileDownloader
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
/**
 * Esri's dark canvas is free to use with attribution and needs no API key.
 * Its URL layout is /{z}/{y}/{x}, hence the custom tile source.
 */
private val darkTiles = object : OnlineTileSourceBase(
    "EsriDark",
    0,
    16,
    256,
    "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/"),
    "© Esri, HERE, Garmin, © OpenStreetMap contributors"
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        return "${getBaseUrl()}$z/$y/$x"
    }
}

data class MapPolyline(
    val points: List<Pair<Double, Double>>,
    val color: Int,
    val width: Float = 8f,
    val shape: String? = null,
    val includeInFit: Boolean = true,
    val dashed: Boolean = false
)

@Composable
fun BusMap(
    vehicles: List<Vehicle>,
    stops: List<Stop>,
    selectedStop: Favorite?,
    routeShort: String,
    routeColor: String? = null,
    routeTextColor: String? = null,
    routes: List<BusRoute> = emptyList(),
    shape: String?,
    extraPolyline: List<Pair<Double, Double>> = emptyList(),
    polylines: List<MapPolyline> = emptyList(),
    userLat: Double?,
    userLon: Double?,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    fitKey: String = "",
    selectedVehicleId: String? = null,
    showLabels: Boolean = true,
    fitPadding: Int = 90,
    timelinePoint: Pair<Double, Double>? = null,
    timelineColor: String? = null,
    timelineLabel: String? = null,
    timelineName: String? = null,
    followPoint: Pair<Double, Double>? = null,
    onVehicleClick: ((Vehicle) -> Unit)? = null
) {
    val context = LocalContext.current
    val map = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        Configuration.getInstance().load(
            context,
            context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
        )
        val provider = ResilientTileProvider(context, darkTiles)
        MapView(context, provider).apply {
            setTileSource(darkTiles)
            setTilesScaledToDpi(true)
            setMaxZoomLevel(16.0)
            setMultiTouchControls(interactive)
            setBuiltInZoomControls(interactive)
            setBackgroundColor(AndroidColor.rgb(5, 8, 7))
            controller.setZoom(13.0)
            controller.setCenter(GeoPoint(-25.531, -49.203))
        }
    }

    val timelineMarker = remember(map) { Marker(map) }
    val timelineBackground = parseHexColor(timelineColor) ?: Lime
    val timelineContent = routeBadgeContent(timelineBackground, null)
    val timelineIcon = remember(timelineLabel, timelineName, timelineColor) {
        timelineBusIcon(
            context,
            timelineLabel ?: "",
            timelineName.orEmpty(),
            timelineBackground.toArgb(),
            timelineContent.toArgb()
        )
    }
    val currentTimelinePoint by rememberUpdatedState(timelinePoint)

    DisposableEffect(Unit) {
        map.onResume()
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }

    LaunchedEffect(interactive) {
        map.setMultiTouchControls(interactive)
        map.setBuiltInZoomControls(interactive)
    }

    var lastFit by remember { mutableStateOf("") }

    LaunchedEffect(
        vehicles, stops, selectedStop?.stopId, shape, userLat, userLon,
        selectedVehicleId, routes, routeShort, showLabels, extraPolyline, polylines,
        timelineIcon, timelineName
    ) {
        map.overlays.clear()

        val points = ArrayList<GeoPoint>()

        if (extraPolyline.size >= 2) {
            val preview = Polyline(map).apply {
                setPoints(extraPolyline.map { GeoPoint(it.first, it.second) })
                color = (parseHexColor(routeColor) ?: Lime).toArgb()
                width = 11f
            }
            map.overlays.add(preview)
            extraPolyline.forEach { points.add(GeoPoint(it.first, it.second)) }
        }

        polylines.forEach { line ->
            val decoded = line.shape?.let { decodePolyline(it) }
                ?.takeIf { pts ->
                    pts.size >= 2 && pts.all {
                        it.latitude in -26.0..-24.0 && it.longitude in -50.0..-48.0
                    }
                }
            val linePoints = decoded
                ?: line.points.takeIf { it.size >= 2 }?.map { GeoPoint(it.first, it.second) }
                ?: return@forEach
            val polyline = Polyline(map).apply {
                setPoints(linePoints)
                color = line.color
                width = line.width
                if (line.dashed) {
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 14f), 0f)
                    outlinePaint.strokeWidth = line.width
                }
            }
            map.overlays.add(polyline)
            if (line.includeInFit) points.addAll(linePoints)
        }

        val shapePoints = shape?.let { decodePolyline(it) }.orEmpty()
        if (shapePoints.isNotEmpty()) {
            points.addAll(shapePoints)
            val line = Polyline(map).apply {
                setPoints(shapePoints)
                color = 0xFFB8FF3C.toInt()
                width = 9f
            }
            map.overlays.add(line)
        }

        stops.forEach { stop ->
            val isSelected = selectedStop?.stopId == stop.id
            val marker = Marker(map).apply {
                position = GeoPoint(stop.lat, stop.lon)
                icon = stopIcon(context, selected = isSelected)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                if (isSelected) title = "Sua parada"
            }
            map.overlays.add(marker)
            if (isSelected) points.add(GeoPoint(stop.lat, stop.lon))
        }

        val activeBackground = parseHexColor(routeColor) ?: Lime
        val activeContent = routeBadgeContent(activeBackground, routeTextColor)
        vehicles.forEach { vehicle ->
            val line = vehicle.line?.takeIf { it.isNotBlank() } ?: routeShort
            val route = routes.firstOrNull { it.shortName == line }
            val background = if (line == routeShort && routeColor != null) {
                activeBackground
            } else {
                parseHexColor(route?.color) ?: Lime
            }
            val content = if (line == routeShort && routeColor != null) {
                activeContent
            } else {
                routeBadgeContent(background, route?.textColor)
            }
            val selected = selectedVehicleId == vehicle.id
            val marker = Marker(map).apply {
                position = GeoPoint(vehicle.lat, vehicle.lon)
                icon = if (showLabels || selected) {
                    vehicleIcon(
                        context,
                        line.ifBlank { "?" },
                        background.toArgb(),
                        content.toArgb(),
                        selected = selected
                    )
                } else {
                    vehicleDotIcon(context, background.toArgb(), selected = selected)
                }
                setAnchor(0.5f, 1f)
                title = "Linha ${line.ifBlank { "?" }} · veículo ${vehicle.id}"
                snippet = route?.displayName ?: ""
                if (onVehicleClick != null) {
                    setOnMarkerClickListener { _, _ ->
                        onVehicleClick.invoke(vehicle)
                        true
                    }
                }
            }
            map.overlays.add(marker)
            points.add(GeoPoint(vehicle.lat, vehicle.lon))
        }

        if (userLat != null && userLon != null) {
            val user = Marker(map).apply {
                position = GeoPoint(userLat, userLon)
                icon = userIcon(context)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            }
            map.overlays.add(user)
        }

        currentTimelinePoint?.let { point ->
            timelineMarker.position = GeoPoint(point.first, point.second)
            timelineMarker.icon = timelineIcon
            timelineMarker.setAnchor(0.5f, 1f)
            timelineMarker.title = listOfNotNull(
                timelineLabel?.takeIf { it.isNotBlank() },
                timelineName?.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { "Ônibus" }
            map.overlays.add(timelineMarker)
        }

        if (fitKey != lastFit && points.isNotEmpty()) {
            lastFit = fitKey
            try {
                val box = BoundingBox.fromGeoPoints(points)
                map.post {
                    if (points.size < 3) {
                        map.controller.animateTo(
                            GeoPoint(box.centerLatitude, box.centerLongitude),
                            15.5,
                            650L
                        )
                    } else {
                        map.zoomToBoundingBox(box, true, fitPadding)
                    }
                }
            } catch (_: Exception) {
                // Keep the default view.
            }
        }

        map.invalidate()
    }

    LaunchedEffect(timelinePoint, timelineIcon, timelineLabel, timelineName) {
        val point = timelinePoint
        if (point == null) {
            map.overlays.remove(timelineMarker)
        } else {
            timelineMarker.position = GeoPoint(point.first, point.second)
            timelineMarker.icon = timelineIcon
            timelineMarker.setAnchor(0.5f, 1f)
            timelineMarker.title = listOfNotNull(
                timelineLabel?.takeIf { it.isNotBlank() },
                timelineName?.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { "Ônibus" }
            if (!map.overlays.contains(timelineMarker)) {
                map.overlays.add(timelineMarker)
            }
        }
        map.invalidate()
    }

    LaunchedEffect(followPoint) {
        val point = followPoint ?: return@LaunchedEffect
        map.controller.animateTo(
            GeoPoint(point.first, point.second),
            15.5,
            280L
        )
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { map },
            modifier = Modifier.fillMaxSize()
        )
        Text(
            text = "© Esri · © OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.45f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
        )
    }
}

fun decodePolyline(encoded: String): List<GeoPoint> {
    if (encoded.isBlank()) return emptyList()
    val poly = ArrayList<GeoPoint>()
    var index = 0
    val len = encoded.length
    var lat = 0
    var lng = 0
    while (index < len) {
        var b: Int
        var shift = 0
        var result = 0
        do {
            if (index >= len) return poly
            b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20)
        val dLat = if (result and 1 != 0) (result shr 1).inv() else result shr 1
        lat += dLat

        shift = 0
        result = 0
        do {
            if (index >= len) return poly
            b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20)
        val dLng = if (result and 1 != 0) (result shr 1).inv() else result shr 1
        lng += dLng
        poly.add(GeoPoint(lat / 1E5, lng / 1E5))
    }
    return poly
}

private fun vehicleDotIcon(
    context: Context,
    backgroundColor: Int,
    selected: Boolean = false
): BitmapDrawable {
    val size = 64
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = backgroundColor
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(7, 17, 11)
        style = Paint.Style.STROKE
        strokeWidth = if (selected) 8f else 5f
    }
    val r = size / 2f - 5f
    canvas.drawCircle(size / 2f, size / 2f, r, fill)
    canvas.drawCircle(size / 2f, size / 2f, r, stroke)
    val bus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(
        android.graphics.RectF(20f, 22f, size - 20f, size - 22f),
        6f, 6f, bus
    )
    return BitmapDrawable(context.resources, bmp)
}

private fun timelineBusIcon(
    context: Context,
    number: String,
    name: String,
    backgroundColor: Int,
    textColor: Int
): BitmapDrawable {
    val width = 240
    val height = 160
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = backgroundColor
    }
    val body = android.graphics.RectF(8f, 8f, width - 8f, 112f)
    canvas.drawRoundRect(body, 28f, 28f, paint)
    val pointer = Path().apply {
        moveTo(width / 2f - 15f, 110f)
        lineTo(width / 2f + 15f, 110f)
        lineTo(width / 2f, 150f)
        close()
    }
    canvas.drawPath(pointer, paint)
    val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 48f
    }
    if (name.isBlank()) {
        canvas.drawText(number, width / 2f, 78f, numberPaint)
    } else {
        canvas.drawText(number, width / 2f, 58f, numberPaint)
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 24f
        }
        val short = if (name.length > 22) name.take(21) + "…" else name
        canvas.drawText(short, width / 2f, 90f, namePaint)
    }
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    canvas.drawRoundRect(body, 28f, 28f, ring)
    return BitmapDrawable(context.resources, bmp)
}

private fun vehicleIcon(
    context: Context,
    label: String,
    backgroundColor: Int,
    textColor: Int,
    selected: Boolean = false
): BitmapDrawable {
    val size = 136
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = backgroundColor
    }
    val body = android.graphics.RectF(8f, 8f, size - 8f, size - 46f)
    canvas.drawRoundRect(body, 30f, 30f, paint)

    val pointer = Path().apply {
        moveTo(size / 2f - 15f, size - 48f)
        lineTo(size / 2f + 15f, size - 48f)
        lineTo(size / 2f, size - 10f)
        close()
    }
    canvas.drawPath(pointer, paint)

    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = if (label.length >= 3) 44f else 52f
    }
    canvas.drawText(label, size / 2f, size / 2f + 12f, text)
    if (selected) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 9f
        }
        canvas.drawRoundRect(body, 30f, 30f, ring)
    }
    return BitmapDrawable(context.resources, bmp)
}

private fun stopIcon(context: Context, selected: Boolean): BitmapDrawable {
    val size = if (selected) 54 else 26
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) AndroidColor.rgb(184, 255, 60) else AndroidColor.rgb(235, 245, 239)
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(7, 17, 11)
        style = Paint.Style.STROKE
        strokeWidth = if (selected) 8f else 5f
    }
    val r = size / 2f - 5f
    canvas.drawCircle(size / 2f, size / 2f, r, fill)
    canvas.drawCircle(size / 2f, size / 2f, r, stroke)
    if (selected) {
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(7, 17, 11)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(size / 2f, size / 2f, 8f, inner)
    }
    return BitmapDrawable(context.resources, bmp)
}

private fun userIcon(context: Context): BitmapDrawable {
    val size = 44
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(60, 85, 180, 255)
    }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, glow)
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(85, 180, 255)
    }
    canvas.drawCircle(size / 2f, size / 2f, 10f, dot)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawCircle(size / 2f, size / 2f, 10f, ring)
    return BitmapDrawable(context.resources, bmp)
}

private class ResilientTileProvider(
    context: Context,
    source: ITileSource
) : MapTileProviderBasic(context, source) {
    override fun createDownloaderProvider(
        networkAvailabilityCheck: INetworkAvailablityCheck,
        tileSource: ITileSource
    ): MapTileDownloader {
        val downloader = super.createDownloaderProvider(networkAvailabilityCheck, tileSource)
        downloader.setTileDownloader(ResilientTileDownloader())
        return downloader
    }
}

private class ResilientTileDownloader : TileDownloader() {
    private val client = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun downloadTile(
        tileIndex: Long,
        flags: Int,
        url: String,
        filesystemCache: IFilesystemCache?,
        tileSource: OnlineTileSourceBase
    ): Drawable? {
        if (url.isBlank()) throw CantContinueException("URL vazia")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Nibus/1.0 (Android)")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw CantContinueException("HTTP ${response.code}")
                }
                val bytes = response.body?.bytes() ?: throw CantContinueException("Resposta vazia")
                val expiration = System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
                try {
                    filesystemCache?.saveFile(
                        tileSource,
                        tileIndex,
                        ByteArrayInputStream(bytes),
                        expiration
                    )
                } catch (_: Exception) {
                    // Cache is optional.
                }
                return tileSource.getDrawable(ByteArrayInputStream(bytes))
            }
        } catch (e: CantContinueException) {
            android.util.Log.w("NibusTile", "tile failed: $url", e)
            throw e
        } catch (e: Exception) {
            android.util.Log.w("NibusTile", "tile failed: $url", e)
            throw CantContinueException(e)
        }
    }
}
