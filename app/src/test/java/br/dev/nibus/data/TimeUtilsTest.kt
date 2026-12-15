package br.dev.nibus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class TimeUtilsTest {
    @Test
    fun apiToRealAplicaDeslocamentoFixoDeTresHoras() {
        assertEquals(1704121200000L, TimeUtils.apiToReal(1704110400000L))
    }

    @Test
    fun realToApiAplicaDeslocamentoFixoDeTresHoras() {
        assertEquals(1704110400000L, TimeUtils.realToApi(1704121200000L))
    }

    @Test
    fun conversoesIdaEVoltaPreservamValor() {
        val apiMillis = 1704110400000L
        val realMillis = 1704121200000L
        assertEquals(apiMillis, TimeUtils.realToApi(TimeUtils.apiToReal(apiMillis)))
        assertEquals(realMillis, TimeUtils.apiToReal(TimeUtils.realToApi(realMillis)))
    }

    @Test
    fun parseIsoApiConverteInstanteUtcParaEpochReal() {
        assertEquals(1704121200000L, TimeUtils.parseIsoApi("2024-01-01T12:00:00Z"))
    }

    @Test
    fun parseIsoApiRetornaNullParaEntradasInvalidas() {
        assertNull(TimeUtils.parseIsoApi("invalido"))
        assertNull(TimeUtils.parseIsoApi(""))
        assertNull(TimeUtils.parseIsoApi("2024-01-01"))
    }

    @Test
    fun formatTimeUsaFusoFixoGmtMenosTres() {
        assertEquals("12:00", TimeUtils.formatTime(1704121200000L))
        assertEquals("00:00", TimeUtils.formatTime(1704078000000L))
        assertEquals("23:59", TimeUtils.formatTime(1704077999000L))
    }

    @Test
    fun formatTimeIgnoraFusoPadraoDaJvm() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+05:00"))
            assertEquals("12:00", TimeUtils.formatTime(1704121200000L))
            assertEquals("00:00", TimeUtils.formatTime(1704078000000L))
            assertEquals("23:59", TimeUtils.formatTime(1704077999000L))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun hourOfDayUsaFusoFixoGmtMenosTres() {
        assertEquals(12, TimeUtils.hourOfDay(1704121200000L))
        assertEquals(0, TimeUtils.hourOfDay(1704078000000L))
        assertEquals(23, TimeUtils.hourOfDay(1704077999000L))
    }

    @Test
    fun hourOfDayIgnoraFusoPadraoDaJvm() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+05:00"))
            assertEquals(12, TimeUtils.hourOfDay(1704121200000L))
            assertEquals(0, TimeUtils.hourOfDay(1704078000000L))
            assertEquals(23, TimeUtils.hourOfDay(1704077999000L))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun minutesUntilArredondaParaCimaENuncaRetornaNegativo() {
        val now = 1_700_000_000_000L
        assertEquals(0, TimeUtils.minutesUntil(now, now))
        assertEquals(0, TimeUtils.minutesUntil(now - 1, now))
        assertEquals(1, TimeUtils.minutesUntil(now + 1, now))
        assertEquals(1, TimeUtils.minutesUntil(now + 60_000, now))
        assertEquals(2, TimeUtils.minutesUntil(now + 60_001, now))
        assertEquals(2, TimeUtils.minutesUntil(now + 90_000, now))
    }

    @Test
    fun countdownLabelTrataLimiteDeTrintaSegundos() {
        val now = 1_700_000_000_000L
        assertEquals("agora", TimeUtils.countdownLabel(now - 1, now))
        assertEquals("agora", TimeUtils.countdownLabel(now, now))
        assertEquals("agora", TimeUtils.countdownLabel(now + 30_000, now))
    }

    @Test
    fun countdownLabelArredondaMinutosParaCima() {
        val now = 1_700_000_000_000L
        assertEquals("1 min", TimeUtils.countdownLabel(now + 30_001, now))
        assertEquals("1 min", TimeUtils.countdownLabel(now + 60_000, now))
        assertEquals("2 min", TimeUtils.countdownLabel(now + 60_001, now))
    }

    @Test
    fun countdownLabelFormataHorasEMinutos() {
        val now = 1_700_000_000_000L
        assertEquals("1h 00", TimeUtils.countdownLabel(now + 3_600_000, now))
        assertEquals("1h 01", TimeUtils.countdownLabel(now + 3_600_001, now))
        assertEquals("1h 30", TimeUtils.countdownLabel(now + 5_400_000, now))
    }
}
