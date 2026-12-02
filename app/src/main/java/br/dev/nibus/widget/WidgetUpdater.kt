package br.dev.nibus.widget

import android.content.Context
import br.dev.nibus.data.Departure
import br.dev.nibus.data.Favorite
import br.dev.nibus.data.NextBus
import br.dev.nibus.data.Store
import br.dev.nibus.data.TimeUtils
import org.json.JSONObject

data class WidgetSnapshot(
    val hasFavorite: Boolean,
    val routeShort: String,
    val stopName: String,
    val nextTime: Long?,
    val leaveTime: Long?,
    val live: Boolean,
    val updatedAt: Long,
    val walkMin: Int,
    val routeColor: String = "",
    val routeTextColor: String = ""
) {
    fun toJson(): String = JSONObject()
        .put("hasFavorite", hasFavorite)
        .put("routeShort", routeShort)
        .put("stopName", stopName)
        .put("nextTime", nextTime ?: JSONObject.NULL)
        .put("leaveTime", leaveTime ?: JSONObject.NULL)
        .put("live", live)
        .put("updatedAt", updatedAt)
        .put("walkMin", walkMin)
        .put("routeColor", routeColor)
        .put("routeTextColor", routeTextColor)
        .toString()

    companion object {
        fun fromJson(raw: String?): WidgetSnapshot? {
            if (raw.isNullOrBlank()) return null
            return try {
                val o = JSONObject(raw)
                WidgetSnapshot(
                    hasFavorite = o.optBoolean("hasFavorite", false),
                    routeShort = o.optString("routeShort"),
                    stopName = o.optString("stopName"),
                    nextTime = o.optLongOrNull("nextTime"),
                    leaveTime = o.optLongOrNull("leaveTime"),
                    live = o.optBoolean("live", false),
                    updatedAt = o.optLong("updatedAt", 0L),
                    walkMin = o.optInt("walkMin", 0),
                    routeColor = o.optString("routeColor"),
                    routeTextColor = o.optString("routeTextColor")
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

object WidgetUpdater {
    fun publish(
        context: Context,
        favorite: Favorite,
        next: Departure?,
        walkMin: Int,
        bufferMin: Int
    ) {
        val now = System.currentTimeMillis()
        val snapshot = WidgetSnapshot(
            hasFavorite = true,
            routeShort = favorite.routeShort,
            stopName = favorite.stopLabel,
            nextTime = next?.time,
            leaveTime = next?.let { NextBus.leaveAt(it, walkMin, bufferMin) },
            live = next?.live == true,
            updatedAt = now,
            walkMin = walkMin,
            routeColor = favorite.routeColor,
            routeTextColor = favorite.routeTextColor
        )
        Store(context).saveWidgetSnapshot(snapshot.toJson())
        NibusWidgetProvider.updateAll(context)
    }

    fun publishEmpty(context: Context) {
        Store(context).saveWidgetSnapshot(
            WidgetSnapshot(
                hasFavorite = false,
                routeShort = "",
                stopName = "",
                nextTime = null,
                leaveTime = null,
                live = false,
                updatedAt = System.currentTimeMillis(),
                walkMin = 0,
                routeColor = "",
                routeTextColor = ""
            ).toJson()
        )
        NibusWidgetProvider.updateAll(context)
    }

    fun updateAll(context: Context) {
        NibusWidgetProvider.updateAll(context)
    }

    fun renderText(snapshot: WidgetSnapshot?): Rendered {
        if (snapshot == null || !snapshot.hasFavorite) {
            return Rendered(
                line = "",
                stop = "Toque para configurar sua linha",
                nextTime = "--:--",
                leaveTime = "--:--",
                live = false,
                updated = "Abra o Nibus para começar"
            )
        }
        val next = snapshot.nextTime
        val leave = snapshot.leaveTime
        val leaveText = when {
            leave == null -> "--:--"
            leave <= System.currentTimeMillis() -> "agora"
            else -> TimeUtils.formatTime(leave)
        }
        val updatedText = if (snapshot.updatedAt > 0) {
            "Atualizado ${TimeUtils.formatTime(snapshot.updatedAt)} · toque para abrir"
        } else {
            "Toque para abrir"
        }
        return Rendered(
            line = snapshot.routeShort,
            stop = snapshot.stopName,
            nextTime = next?.let { TimeUtils.formatTime(it) } ?: "--:--",
            leaveTime = leaveText,
            live = snapshot.live,
            updated = updatedText,
            routeColor = snapshot.routeColor
        )
    }

    data class Rendered(
        val line: String,
        val stop: String,
        val nextTime: String,
        val leaveTime: String,
        val live: Boolean,
        val updated: String,
        val routeColor: String = ""
    )
}

private fun JSONObject.optLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }
}
