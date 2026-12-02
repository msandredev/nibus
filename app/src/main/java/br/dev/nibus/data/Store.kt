package br.dev.nibus.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("nibus", Context.MODE_PRIVATE)

    fun favorites(): List<Favorite> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        Favorite(
                            id = o.safeString("id"),
                            routeId = o.safeInt("routeId"),
                            routeShort = o.safeString("routeShort"),
                            routeName = o.safeString("routeName"),
                            direction = o.safeInt("direction"),
                            headsign = o.safeString("headsign"),
                            stopId = o.safeLong("stopId"),
                            stopName = o.safeString("stopName"),
                            stopStreet = o.safeString("stopStreet"),
                            stopLat = o.safeDouble("stopLat") ?: 0.0,
                            stopLon = o.safeDouble("stopLon") ?: 0.0,
                            walkMin = o.safeInt("walkMin", 6)
                        )
                    )
                }
            }.filter { it.id.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveFavorites(list: List<Favorite>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("routeId", f.routeId)
                    .put("routeShort", f.routeShort)
                    .put("routeName", f.routeName)
                    .put("direction", f.direction)
                    .put("headsign", f.headsign)
                    .put("stopId", f.stopId)
                    .put("stopName", f.stopName)
                    .put("stopStreet", f.stopStreet)
                    .put("stopLat", f.stopLat)
                    .put("stopLon", f.stopLon)
                    .put("walkMin", f.walkMin)
            )
        }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    var activeId: String?
        get() = prefs.getString(KEY_ACTIVE, null)
        set(value) = prefs.edit().putString(KEY_ACTIVE, value).apply()

    var walkMin: Int
        get() = prefs.getInt(KEY_WALK, 6)
        set(value) = prefs.edit().putInt(KEY_WALK, value.coerceIn(0, 45)).apply()

    var bufferMin: Int
        get() = prefs.getInt(KEY_BUFFER, 2)
        set(value) = prefs.edit().putInt(KEY_BUFFER, value.coerceIn(0, 15)).apply()

    var refreshSec: Int
        get() = prefs.getInt(KEY_REFRESH, 15)
        set(value) = prefs.edit().putInt(KEY_REFRESH, value.coerceIn(10, 60)).apply()

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_ACTIVE = "active"
        const val KEY_WALK = "walk"
        const val KEY_BUFFER = "buffer"
        const val KEY_REFRESH = "refresh"
    }
}
