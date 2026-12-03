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
                            walkMin = o.safeInt("walkMin", 6),
                            destinationName = o.safeString("destinationName"),
                            city = o.safeString("city").ifBlank { City.SAO_JOSE.key },
                            routeColor = o.safeString("routeColor"),
                            routeTextColor = o.safeString("routeTextColor")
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
                    .put("destinationName", f.destinationName)
                    .put("city", f.city)
                    .put("routeColor", f.routeColor)
                    .put("routeTextColor", f.routeTextColor)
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

    var useLocation: Boolean
        get() = prefs.getBoolean(KEY_USE_LOCATION, true)
        set(value) = prefs.edit().putBoolean(KEY_USE_LOCATION, value).apply()

    var autoAlerts: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ALERTS, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ALERTS, value).apply()

    var lastAutoAlertAt: Long
        get() = prefs.getLong(KEY_LAST_AUTO_ALERT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_AUTO_ALERT, value).apply()

    var city: String
        get() = prefs.getString(KEY_CITY, City.SAO_JOSE.key) ?: City.SAO_JOSE.key
        set(value) = prefs.edit().putString(KEY_CITY, value).apply()

    var urbsCode: String
        get() = prefs.getString(KEY_URBS_CODE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_URBS_CODE, value.trim()).apply()

    var permissionsAsked: Boolean
        get() = prefs.getBoolean(KEY_PERMISSIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_PERMISSIONS_ASKED, value).apply()

    data class LastOrigin(
        val lat: Double,
        val lon: Double,
        val label: String,
        val savedAt: Long
    )

    fun saveLastOrigin(lat: Double, lon: Double, label: String) {
        prefs.edit()
            .putLong(KEY_LAST_ORIGIN_LAT, java.lang.Double.doubleToRawLongBits(lat))
            .putLong(KEY_LAST_ORIGIN_LON, java.lang.Double.doubleToRawLongBits(lon))
            .putString(KEY_LAST_ORIGIN_LABEL, label)
            .putLong(KEY_LAST_ORIGIN_AT, System.currentTimeMillis())
            .apply()
    }

    fun lastOrigin(): LastOrigin? {
        if (!prefs.contains(KEY_LAST_ORIGIN_LAT) || !prefs.contains(KEY_LAST_ORIGIN_LON)) {
            return null
        }
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_ORIGIN_LAT, 0L))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_ORIGIN_LON, 0L))
        if (lat.isNaN() || lon.isNaN() || lat == 0.0 || lon == 0.0) return null
        return LastOrigin(
            lat = lat,
            lon = lon,
            label = prefs.getString(KEY_LAST_ORIGIN_LABEL, null)
                ?.takeIf { it.isNotBlank() }
                ?: "Última localização",
            savedAt = prefs.getLong(KEY_LAST_ORIGIN_AT, 0L)
        )
    }

    fun searchHistory(): List<SearchHistoryItem> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SearchHistoryItem(
                            originLabel = o.safeString("originLabel")
                                .ifBlank { "Minha localização" },
                            originLat = o.safeDouble("originLat") ?: 0.0,
                            originLon = o.safeDouble("originLon") ?: 0.0,
                            originCustom = o.optBoolean("originCustom", false),
                            destShortName = o.safeString("destShortName"),
                            destDisplayName = o.safeString("destDisplayName"),
                            destName = o.safeString("destName").ifBlank { null },
                            destLat = o.safeDouble("destLat") ?: 0.0,
                            destLon = o.safeDouble("destLon") ?: 0.0,
                            destCityName = o.safeString("destCityName").ifBlank { null },
                            createdAt = o.safeLong("createdAt", 0L)
                        )
                    )
                }
            }.filter { it.destDisplayName.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSearchHistory(list: List<SearchHistoryItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("originLabel", item.originLabel)
                    .put("originLat", item.originLat)
                    .put("originLon", item.originLon)
                    .put("originCustom", item.originCustom)
                    .put("destShortName", item.destShortName)
                    .put("destDisplayName", item.destDisplayName)
                    .put("destName", item.destName ?: "")
                    .put("destLat", item.destLat)
                    .put("destLon", item.destLon)
                    .put("destCityName", item.destCityName ?: "")
                    .put("createdAt", item.createdAt)
            )
        }
        prefs.edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
    }

    fun widgetSnapshot(): String? = prefs.getString(KEY_WIDGET, null)

    fun saveWidgetSnapshot(json: String?) {
        prefs.edit().putString(KEY_WIDGET, json).apply()
    }

    fun activeFavorite(): Favorite? {
        val list = favorites()
        return list.firstOrNull { it.id == activeId } ?: list.firstOrNull()
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_ACTIVE = "active"
        const val KEY_WALK = "walk"
        const val KEY_BUFFER = "buffer"
        const val KEY_REFRESH = "refresh"
        const val KEY_USE_LOCATION = "use_location"
        const val KEY_AUTO_ALERTS = "auto_alerts"
        const val KEY_LAST_AUTO_ALERT = "last_auto_alert"
        const val KEY_WIDGET = "widget_snapshot"
        const val KEY_CITY = "city"
        const val KEY_URBS_CODE = "urbs_code"
        const val KEY_PERMISSIONS_ASKED = "permissions_asked"
        const val KEY_SEARCH_HISTORY = "search_history"
        const val KEY_LAST_ORIGIN_LAT = "last_origin_lat"
        const val KEY_LAST_ORIGIN_LON = "last_origin_lon"
        const val KEY_LAST_ORIGIN_LABEL = "last_origin_label"
        const val KEY_LAST_ORIGIN_AT = "last_origin_at"
    }
}
