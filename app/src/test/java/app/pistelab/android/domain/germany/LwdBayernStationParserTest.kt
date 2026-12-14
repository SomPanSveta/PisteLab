package app.pistelab.android.domain.germany

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LwdBayernStationParserTest {

    @Test
    fun `parses paired Wendelstein station with backwards tick scan and 24h new snow delta`() {
        // Real cadence pattern from api-la-dok.bayern.de/public/weatherWeb/16:
        // Latest tick 13:20 CET has only wind (ff/ffBoe/dd), while 13:10 CET has HS/TL/TO.
        val payload = """
            [
              {"_id":"1","TS":"2026-12-13 13:10:00","ID":"16","HS":51.6,"TL":-4.1,"TO":-5.0,"dd":270,"ff":9.5,"ffBoe":14.0},
              {"_id":"2","TS":"2026-12-14 13:00:00","ID":"16","HS":64.0,"TL":-2.2,"TO":-3.7,"dd":286,"ff":14.15,"ffBoe":18.4},
              {"_id":"3","TS":"2026-12-14 13:10:00","ID":"16","HS":64.1,"TL":-2.2,"TO":-3.6,"dd":282,"ff":13.49,"ffBoe":18.2},
              {"_id":"4","TS":"2026-12-14 13:20:00","ID":"16","dd":294,"ff":12.445,"ffBoe":16.5}
            ]
        """.trimIndent()

        val result = LwdBayernStationParser.parseWeatherWebPayload(
            payload,
            GermanStationsAndWebcams.LWD_WENDELSTEIN
        )
        assertTrue(result.isSuccess)
        val reading = result.getOrThrow()

        assertEquals("lwd_by_16", reading.stationId)
        assertEquals("Wendelstein", reading.stationName)
        assertEquals(1838, reading.elevationMeters)
        assertEquals(GermanyWeatherSource.LWD_BAYERN, reading.source)

        // 2026-12-14 13:20:00 Europe/Berlin (CET = UTC+1) -> 12:20:00Z
        assertEquals(
            Instant.parse("2026-12-14T12:20:00Z").toEpochMilli(),
            reading.observedAtEpochMs
        )
        // Latest wind from 13:20 tick (16.5 m/s gust < 18.0 m/s threshold)
        assertEquals(12.445f, reading.windSpeedMps!!, 0.001f)
        assertEquals(16.5f, reading.windGustMps!!, 0.001f)
        assertEquals(294f, reading.windDirectionDeg!!, 0.01f)
        assertFalse(reading.isWindHoldRisk)

        // Snow depth & temps recovered via backwards scan from 13:10 tick
        assertEquals(0.641f, reading.snowDepthMeters!!, 0.001f)
        assertEquals(-2.2f, reading.temperatureC!!, 0.01f)
        assertEquals(-3.6f, reading.snowSurfaceTempC!!, 0.01f)

        // 24h new snow delta: 64.1 - 51.6 = 12.5 cm -> 0.125 m
        assertEquals(0.125f, reading.newSnow24hMeters!!, 0.001f)
    }

    @Test
    fun `clamps negative 24h snow melt to zero and suppresses snow in summer mode`() {
        val meltPayload = """
            [
              {"TS":"2026-12-13 12:00:00","ID":"3","HS":130.0,"TL":-5.0,"ff":5.0,"ffBoe":8.0,"dd":180},
              {"TS":"2026-12-14 12:00:00","ID":"3","HS":122.8,"TL":-7.6,"TO":-7.3,"ff":10.0,"ffBoe":13.61,"dd":340}
            ]
        """.trimIndent()

        val zugspitzeReading = LwdBayernStationParser.parseWeatherWebPayload(
            meltPayload,
            GermanStationsAndWebcams.LWD_ZUGSPITZE
        ).getOrThrow()

        assertEquals(1.228f, zugspitzeReading.snowDepthMeters!!, 0.001f)
        assertEquals(0.0f, zugspitzeReading.newSnow24hMeters!!, 0.001f)
        assertFalse(zugspitzeReading.isWindHoldRisk)

        // Rauschberg has summerMode = true so HS must be suppressed
        val rauschbergReading = LwdBayernStationParser.parseWeatherWebPayload(
            meltPayload,
            GermanStationsAndWebcams.LWD_RAUSCHBERG
        ).getOrThrow()

        assertNull(rauschbergReading.snowDepthMeters)
        assertNull(rauschbergReading.newSnow24hMeters)
        assertEquals(-7.6f, rauschbergReading.temperatureC!!, 0.01f)
    }

    @Test
    fun `handles empty and malformed JSON gracefully`() {
        assertTrue(LwdBayernStationParser.parseWeatherWebPayload("", GermanStationsAndWebcams.LWD_ZUGSPITZE).isFailure)
        assertTrue(LwdBayernStationParser.parseWeatherWebPayload("[]", GermanStationsAndWebcams.LWD_ZUGSPITZE).isFailure)
        assertTrue(LwdBayernStationParser.parseWeatherWebPayload("{bad}", GermanStationsAndWebcams.LWD_ZUGSPITZE).isFailure)
    }
}
