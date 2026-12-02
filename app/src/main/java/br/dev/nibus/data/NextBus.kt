package br.dev.nibus.data

object NextBus {
    /**
     * The bus worth showing is the first one the user can still reach:
     * departure time minus walking time and safety buffer must be in the future.
     */
    fun featured(
        departures: List<Departure>,
        walkMin: Int,
        bufferMin: Int,
        now: Long
    ): Departure? {
        val leaveWindow = (walkMin + bufferMin) * 60_000L
        return departures.firstOrNull { it.time - leaveWindow > now + 10_000L }
            ?: departures.firstOrNull()
    }

    /**
     * For automatic alerts we must not cancel an alarm that is about to fire.
     * A negative offset keeps a bus whose leave time just passed, while a
     * positive offset avoids notifying for the same bus twice.
     */
    fun forAlert(
        departures: List<Departure>,
        walkMin: Int,
        bufferMin: Int,
        now: Long,
        minLeaveOffsetMs: Long = 10_000L
    ): Departure? {
        val leaveWindow = (walkMin + bufferMin) * 60_000L
        return departures.firstOrNull { it.time - leaveWindow > now + minLeaveOffsetMs }
    }

    fun leaveAt(departure: Departure, walkMin: Int, bufferMin: Int): Long =
        departure.time - (walkMin + bufferMin) * 60_000L
}
