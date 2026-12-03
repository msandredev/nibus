package br.dev.nibus.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SearchHistoryItem(
    val originLabel: String,
    val originLat: Double,
    val originLon: Double,
    val originCustom: Boolean,
    val destShortName: String,
    val destDisplayName: String,
    val destName: String?,
    val destLat: Double,
    val destLon: Double,
    val destCityName: String?,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun destinationAddress(): AddressResult = AddressResult(
        displayName = destDisplayName,
        shortName = destShortName,
        lat = destLat,
        lon = destLon,
        cityName = destCityName,
        name = destName
    )

    val label: String
        get() = destShortName.ifBlank { destDisplayName.substringBefore(',') }

    val key: String
        get() = buildString {
            append((destLat * 100_000).toInt())
            append(':')
            append((destLon * 100_000).toInt())
            append(':')
            append(originCustom)
            append(':')
            append(originLabel.lowercase())
        }
}

object SearchHistory {
    private val _items = MutableStateFlow<List<SearchHistoryItem>>(emptyList())
    val items: StateFlow<List<SearchHistoryItem>> = _items
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        _items.value = Store(context.applicationContext).searchHistory()
    }

    fun add(context: Context, item: SearchHistoryItem) {
        val current = _items.value
        val next = (listOf(item) + current.filterNot { it.key == item.key }).take(8)
        _items.value = next
        Store(context.applicationContext).saveSearchHistory(next)
    }

    fun clear(context: Context) {
        _items.value = emptyList()
        Store(context.applicationContext).saveSearchHistory(emptyList())
    }
}
