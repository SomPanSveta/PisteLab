package app.pistelab.android.domain.czechia

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChmuWeatherParserTest {

    @Test
    fun `parses CHMU 10m JSON independently per element with SI snow depth and wind hold risk`() {
        val rawJson = """
            {
              "zaznamID": "874a6533-1428-db4a-bd78-05dd343f9dc2",
              "datovyZdrojID": "meteorologie",
              "datovyTokID": "Open.Data.10M",
              "datumVytvoreni": "2026-12-14T09:01:03.685Z",
              "verzeDat": "1.0",
              "data": {
                "type": "DataCollection",
                "data": {
                  "header": "STATION,ELEMENT,DT,VAL,FLAG,QUALITY\r",
                  "values": [
                    ["0-203-0-11633", "T", "2026-12-14T08:30:00Z", -8.2, "", 5.0],
                    ["0-203-0-11633", "T", "2026-12-14T08:40:00Z", -8.8, "", 5.0],
                    ["0-203-0-11633", "F", "2026-12-14T08:40:00Z", 14.5, "", 5.0],
                    ["0-203-0-11633", "Fmax", "2026-12-14T08:40:00Z", 19.2, "", 5.0],
                    ["0-203-0-11633", "D", "2026-12-14T08:40:00Z", 322.0, "", 5.0],
                    ["0-203-0-11633", "H", "2026-12-14T08:40:00Z", 95.4, "", 5.0],
                    ["0-203-0-11633", "P", "2026-12-14T08:30:00Z", 846.2, "", 5.0],
                    ["0-203-0-11633", "SRA10M", "2026-12-14T08:40:00Z", 0.4, "", 5.0],
                    ["0-203-0-11633", "SCEa", "2026-12-14T07:20:00Z", 86.0, "", 5.0],
                    ["0-203-0-11633", "SCEa", "2026-12-14T08:40:00Z", null, "", 5.0],
                    ["0-203-0-11633", "Casmax", "2026-12-14T08:50:00Z", 512.0, "", 5.0]
                  ]
                }
              }
            }
        """.trimIndent()

        val result = ChmuWeatherParser.parseStation10mPayload(
            rawJson = rawJson,
            station = CzechStationsAndWebcams.STATION_LUCNI_BOUDA
        )
        assertTrue(result.isSuccess)
        val reading = result.getOrThrow()

        assertEquals("0-203-0-11633", reading.stationWsi)
        assertEquals("Luční bouda", reading.stationName)
        assertEquals(1413, reading.elevationMeters)
        // Observed timestamp is max across valid tracked elements (08:40Z, ignoring untracked Casmax 08:50Z)
        assertEquals(Instant.parse("2026-12-14T08:40:00Z").toEpochMilli(), reading.observedAtEpochMs)
        assertEquals(-8.8f, reading.temperatureC!!, 0.01f)
        assertEquals(14.5f, reading.windSpeedMps!!, 0.01f)
        assertEquals(19.2f, reading.windGustMps!!, 0.01f)
        assertEquals(19.2f, reading.peakWindMps!!, 0.01f)
        assertTrue(reading.isWindHoldRisk)
        assertEquals(322.0f, reading.windDirectionDeg!!, 0.01f)
        assertEquals(95, reading.humidityPct)
        assertEquals(846.2f, reading.pressureHpa!!, 0.01f)
        assertEquals(0.4f, reading.precip10mMm!!, 0.01f)
        // Older valid SCEa (86 cm -> 0.86 m) preserved despite newer null SCEa and newer T rows
        assertEquals(0.86f, reading.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `enforces sanity bounds and ignores newer out-of-range sensor glitches`() {
        val rawJson = """
            {
              "data": {
                "data": {
                  "header": "STATION,ELEMENT,DT,VAL,FLAG,QUALITY",
                  "values": [
                    ["0-20000-0-11653", "T", "2026-12-14T08:20:00Z", -11.5, "", 5.0],
                    ["0-20000-0-11653", "T", "2026-12-14T08:40:00Z", 99.9, "", 5.0],
                    ["0-20000-0-11653", "F", "2026-12-14T08:40:00Z", 12.0, "", 5.0],
                    ["0-20000-0-11653", "Fmax", "2026-12-14T08:40:00Z", 150.0, "", 5.0],
                    ["0-20000-0-11653", "D", "2026-12-14T08:40:00Z", 420.0, "", 5.0],
                    ["0-20000-0-11653", "H", "2026-12-14T08:40:00Z", 105.0, "", 5.0],
                    ["0-20000-0-11653", "P", "2026-12-14T08:40:00Z", 500.0, "", 5.0],
                    ["0-20000-0-11653", "SCEa", "2026-12-14T08:40:00Z", 950.0, "", 5.0],
                    ["0-20000-0-11653", "SRA10M", "2026-12-14T08:40:00Z", -1.0, "", 5.0]
                  ]
                }
              }
            }
        """.trimIndent()

        val reading = ChmuWeatherParser.parseStation10mPayload(
            rawJson = rawJson,
            station = CzechStationsAndWebcams.STATION_SNEZKA
        ).getOrThrow()

        assertEquals(-11.5f, reading.temperatureC!!, 0.01f)
        assertEquals(12.0f, reading.windSpeedMps!!, 0.01f)
        assertNull(reading.windGustMps)
        assertNull(reading.windDirectionDeg)
        assertNull(reading.humidityPct)
        assertNull(reading.pressureHpa)
        assertNull(reading.snowDepthMeters)
        assertNull(reading.precip10mMm)
        assertFalse(reading.isWindHoldRisk)
    }

    @Test
    fun `computes UTC date fallback pairs cleanly across midnight rollover`() {
        val justAfterUtcMidnight = Instant.parse("2026-12-14T00:05:00Z").toEpochMilli()
        assertEquals(
            listOf("20261214", "20261213"),
            ChmuWeatherParser.utcDateStringsForFallback(justAfterUtcMidnight)
        )

        val beforeUtcMidnight = Instant.parse("2026-12-13T23:45:00Z").toEpochMilli()
        assertEquals(
            listOf("20261213", "20261212"),
            ChmuWeatherParser.utcDateStringsForFallback(beforeUtcMidnight)
        )
    }

    @Test
    fun `rejects empty malformed or mismatched station payloads cleanly`() {
        val station = CzechStationsAndWebcams.STATION_PRADED
        assertTrue(ChmuWeatherParser.parseStation10mPayload("", station).isFailure)
        assertTrue(ChmuWeatherParser.parseStation10mPayload("{bad json", station).isFailure)
        assertTrue(
            ChmuWeatherParser.parseStation10mPayload(
                """{"data":{"data":{"header":"STATION,ELEMENT,DT,VAL","values":[]}}}""",
                station
            ).isFailure
        )
        assertTrue(
            ChmuWeatherParser.parseStation10mPayload(
                """{"data":{"data":{"header":"STATION,ELEMENT,DT,VAL","values":[["0-20000-0-99999","T","2026-12-14T08:00:00Z",-5.0]]}}}""",
                station
            ).isFailure
        )
    }
}
