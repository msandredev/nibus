package br.dev.nibus.data

import java.util.Calendar

/**
 * Metropolitan connector between São José dos Pinhais and Curitiba.
 *
 * The SJP urban feed (Bus2/Mobilibus project 898) does not include the AMEP
 * metropolitan lines. The E21 is the direct link between the SJP central
 * terminal and Curitiba's Terminal Boqueirão, and is the bridge used when the
 * origin and destination are in different cities.
 *
 * Times are the departures published by Viação São José for the E21
 * (updated 18/04/2026). They are local (America/Sao_Paulo) and can change
 * without notice; the app shows the line as scheduled, never as real-time.
 */
object MetropolitanBridge {
    const val ROUTE_ID = -2100
    const val ROUTE_SHORT = "E21"
    const val ROUTE_NAME = "Centro São José / Terminal Boqueirão"
    const val COLOR = "#F5A623"
    const val TEXT_COLOR = "#111111"
    const val RIDE_MINUTES = 16

    /** Terminal Central de São José dos Pinhais. */
    val sjpTerminal = Stop(
        id = -210001L,
        name = "Terminal Central de São José dos Pinhais",
        street = "Terminal Central",
        number = "",
        lat = -25.53080815,
        lon = -49.20481073,
        seq = 0,
        scheduled = ""
    )

    /** Terminal Boqueirão, in Curitiba. */
    val curitibaTerminal = Stop(
        id = -210002L,
        name = "Terminal Boqueirão",
        street = "Terminal Boqueirão",
        number = "",
        lat = -25.51717175,
        lon = -49.22983485,
        seq = 1,
        scheduled = ""
    )

    enum class End { SAO_JOSE, CURITIBA }

    private val weekdayFromSjp = listOf(
        "05:20",
        "05:40",
        "05:55",
        "06:06",
        "06:17",
        "06:28",
        "06:39",
        "06:50",
        "07:01",
        "07:12",
        "07:23",
        "07:34",
        "07:45",
        "07:56",
        "08:10",
        "08:25",
        "08:40",
        "09:00",
        "09:20",
        "09:40",
        "10:00",
        "10:20",
        "10:40",
        "11:00",
        "11:20",
        "11:40",
        "12:00",
        "12:20",
        "12:40",
        "13:00",
        "13:20",
        "13:40",
        "14:00",
        "14:15",
        "14:35",
        "14:55",
        "15:15",
        "15:35",
        "15:55",
        "16:15",
        "16:39",
        "16:52",
        "17:05",
        "17:18",
        "17:31",
        "17:44",
        "17:57",
        "18:10",
        "18:23",
        "18:36",
        "18:49",
        "19:02",
        "19:15",
        "19:28",
        "19:43",
        "20:00",
        "20:20",
        "20:40",
        "21:20",
        "22:00",
    )

    private val weekdayFromCuritiba = listOf(
        "05:35",
        "05:57",
        "06:07",
        "06:17",
        "06:28",
        "06:39",
        "06:50",
        "07:01",
        "07:12",
        "07:23",
        "07:34",
        "07:45",
        "08:05",
        "08:20",
        "08:35",
        "08:55",
        "09:15",
        "09:35",
        "09:55",
        "10:15",
        "10:35",
        "10:55",
        "11:15",
        "11:35",
        "11:55",
        "12:15",
        "12:35",
        "12:55",
        "13:15",
        "13:35",
        "14:00",
        "14:20",
        "14:40",
        "15:00",
        "15:20",
        "15:40",
        "16:00",
        "16:20",
        "16:40",
        "16:53",
        "17:06",
        "17:19",
        "17:32",
        "17:45",
        "17:58",
        "18:11",
        "18:24",
        "18:37",
        "18:50",
        "19:03",
        "19:16",
        "19:29",
        "19:42",
        "20:10",
        "20:25",
        "20:45",
        "21:05",
        "21:45",
    )

    private val saturdayFromSjp = listOf(
        "05:40",
        "06:00",
        "06:10",
        "06:20",
        "06:30",
        "06:40",
        "06:50",
        "07:00",
        "07:10",
        "07:20",
        "07:30",
        "07:40",
        "07:50",
        "08:00",
        "08:10",
        "08:20",
        "08:40",
        "09:00",
        "09:20",
        "09:40",
        "10:00",
        "10:20",
        "10:40",
        "11:00",
        "11:20",
        "11:40",
        "12:00",
        "12:20",
        "12:40",
        "13:00",
        "13:20",
        "13:40",
        "14:00",
        "14:20",
        "14:25",
        "14:45",
        "15:05",
        "15:25",
        "15:45",
        "16:05",
        "16:25",
        "16:45",
        "17:05",
        "17:25",
        "17:45",
        "18:05",
        "18:25",
        "18:45",
        "19:05",
        "19:25",
        "19:45",
        "20:05",
        "20:25",
        "20:45",
        "21:20",
        "21:55",
        "22:30",
        "23:05",
        "23:40",
    )

    private val saturdayFromCuritiba = listOf(
        "05:50",
        "06:10",
        "06:20",
        "06:30",
        "06:40",
        "06:50",
        "07:00",
        "07:10",
        "07:20",
        "07:30",
        "07:40",
        "07:50",
        "08:00",
        "08:10",
        "08:20",
        "08:37",
        "08:57",
        "09:17",
        "09:37",
        "09:57",
        "10:17",
        "10:37",
        "10:57",
        "11:17",
        "11:37",
        "11:57",
        "12:17",
        "12:37",
        "12:57",
        "13:17",
        "13:37",
        "13:57",
        "14:15",
        "14:35",
        "14:55",
        "15:15",
        "15:35",
        "15:55",
        "16:15",
        "16:35",
        "16:55",
        "17:15",
        "17:35",
        "17:55",
        "18:15",
        "18:35",
        "18:55",
        "19:15",
        "19:35",
        "19:55",
        "20:15",
        "20:35",
        "20:55",
        "21:12",
        "21:47",
        "22:22",
        "22:57",
        "23:32",
        "00:10",
    )

    fun nextDeparture(from: End, now: Long): Long? {
        val cal = Calendar.getInstance()
        var best: Long? = null
        // Look at today and tomorrow so a 00:xx departure is not lost.
        for (offset in 0..1) {
            cal.timeInMillis = now
            cal.add(Calendar.DAY_OF_MONTH, offset)
            val times = scheduleFor(cal, from)
            if (times.isEmpty()) continue
            val midnight = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            for (value in times) {
                val minutes = parseMinutes(value) ?: continue
                // After-midnight times belong to the following calendar day.
                val time = midnight + (minutes + if (minutes < 4 * 60) 24 * 60 else 0) *
                    60_000L
                if (time > now && (best == null || time < best)) best = time
            }
        }
        return best
    }

    private fun scheduleFor(cal: Calendar, from: End): List<String> {
        val saturday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY
        val sunday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
        if (sunday) return emptyList()
        return when (from) {
            End.SAO_JOSE -> if (saturday) saturdayFromSjp else weekdayFromSjp
            End.CURITIBA -> if (saturday) saturdayFromCuritiba else weekdayFromCuritiba
        }
    }

    private fun parseMinutes(value: String): Int? {
        val parts = value.split(':')
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return hour * 60 + minute
    }
}
