package br.dev.nibus.data

import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The transit backend keeps "wall clock" times in São Paulo but serializes them
 * as if they were UTC. These helpers convert between that pseudo-UTC epoch and
 * a real epoch that can be compared with System.currentTimeMillis().
 */
object TimeUtils {
    /**
     * Brazil abolished daylight saving time in 2019. Older Android builds can
     * ship outdated tzdata that still applies DST to America/Sao_Paulo, which
     * shifts every displayed time by one hour. A fixed GMT-03:00 zone avoids
     * that entirely.
     */
    private const val OFFSET_MS = -3L * 60L * 60L * 1000L
    private val zone: TimeZone = TimeZone.getTimeZone("GMT-03:00")

    fun offset(now: Long = System.currentTimeMillis()): Int = OFFSET_MS.toInt()

    fun apiToReal(apiMillis: Long): Long = apiMillis - offset()

    fun realToApi(realMillis: Long): Long = realMillis + offset()

    fun formatTime(realMillis: Long): String {
        val fmt = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
        fmt.timeZone = zone
        return fmt.format(Date(realMillis))
    }

    fun hourOfDay(realMillis: Long): Int {
        val calendar = Calendar.getInstance(zone)
        calendar.timeInMillis = realMillis
        return calendar.get(Calendar.HOUR_OF_DAY)
    }

    fun parseIsoApi(value: String): Long? = try {
        val parsed = Instant.parse(value).toEpochMilli()
        apiToReal(parsed)
    } catch (_: Exception) {
        null
    }

    fun minutesUntil(target: Long, now: Long): Int {
        val seconds = (target - now) / 1000.0
        return kotlin.math.ceil(seconds / 60.0).toInt().coerceAtLeast(0)
    }

    fun countdownLabel(target: Long, now: Long): String {
        val diff = target - now
        if (diff <= 30_000) return "agora"
        val mins = kotlin.math.ceil(diff / 60_000.0).toInt()
        return if (mins < 60) "$mins min" else "${mins / 60}h ${(mins % 60).toString().padStart(2, '0')}"
    }
}
