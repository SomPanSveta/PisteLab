package app.pistelab.android.domain.austria

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GeoSphereTawesParserTest {

    @Test
    fun `parses batched multi-timestamp GeoJSON with delayed station and null data0`() {
        val payload = """
            {
              "timestamps": [
                "2026-12-14T08:40+00:00",
                "2026-12-14T10:00+00:00"
              ],
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [10.86167, 46.91278] },
                  "properties": {
                    "station": "11318",
                    "parameters": {
                      "TL": { "name": "Air temperature", "unit": "°C", "data": [null, -11.4] },
                      "FF": { "name": "Wind speed", "unit": "m/s", "data": [null, 12.5] },
                      "FFX": { "name": "Wind gust", "unit": "m/s", "data": [null, 18.2] },
                      "DD": { "name": "Wind direction", "unit": "°", "data": [null, 275.0] },
                      "RF": { "name": "Relative humidity", "unit": "%", "data": [null, 78.4] },
                      "P": { "name": "Air pressure", "unit": "hPa", "data": [null, 658.3] },
                      "RR": { "name": "Precipitation", "unit": "mm", "data": [null, 0.4] },
                      "SCHNEE": { "name": "Snow depth", "unit": "cm", "data": [null, null] }
                    }
                  }
                },
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [10.87917, 46.92694] },
                  "properties": {
                    "station": "11316",
                    "parameters": {
                      "TL": { "name": "Air temperature", "unit": "°C", "data": [-8.1, null] },
                      "FF": { "name": "Wind speed", "unit": "m/s", "data": [6.0, null] },
                      "FFX": { "name": "Wind gust", "unit": "m/s", "data": [9.5, null] },
                      "SCHNEE": { "name": "Snow depth", "unit": "cm", "data": [142.0, null] }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val readings = GeoSphereTawesParser.parseTawesPayload(payload).getOrThrow()
        assertEquals(2, readings.size)

        val brunnenkogel = readings.first { it.stationId == "11318" }
        assertEquals("Brunnenkogel / Ötztaler Alpen", brunnenkogel.stationName)
        assertEquals(3437, brunnenkogel.elevationMeters)
        assertEquals(AustriaWeatherSource.GEOSPHERE_TAWES, brunnenkogel.source)
        assertEquals(Instant.parse("2026-12-14T10:00:00Z").toEpochMilli(), brunnenkogel.observedAtEpochMs)
        assertEquals(-11.4f, brunnenkogel.temperatureC!!, 0.001f)
        // FF and FFX MUST remain in m/s (NOT divided by 3.6)
        assertEquals(12.5f, brunnenkogel.windSpeedMps!!, 0.001f)
        assertEquals(18.2f, brunnenkogel.windGustMps!!, 0.001f)
        assertEquals(18.2f, brunnenkogel.peakWindMps!!, 0.001f)
        assertTrue(brunnenkogel.isWindHoldRisk)
        assertEquals(275.0f, brunnenkogel.windDirectionDeg!!, 0.001f)
        assertEquals(78, brunnenkogel.humidityPct)
        assertEquals(658.3f, brunnenkogel.pressureHpa!!, 0.001f)
        assertEquals(0.4f, brunnenkogel.precip10mMm!!, 0.001f)
        assertNull(brunnenkogel.snowDepthMeters)
        assertNull(brunnenkogel.newSnow24hMeters)

        val pitztaler = readings.first { it.stationId == "11316" }
        assertEquals("Pitztaler Gletscher", pitztaler.stationName)
        assertEquals(2864, pitztaler.elevationMeters)
        assertEquals(Instant.parse("2026-12-14T08:40:00Z").toEpochMilli(), pitztaler.observedAtEpochMs)
        assertEquals(-8.1f, pitztaler.temperatureC!!, 0.001f)
        assertEquals(6.0f, pitztaler.windSpeedMps!!, 0.001f)
        assertEquals(9.5f, pitztaler.windGustMps!!, 0.001f)
        assertFalse(pitztaler.isWindHoldRisk)
        // SCHNEE cm -> SI meters
        assertEquals(1.42f, pitztaler.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `enforces sanity bounds and falls back to earlier valid timestamp when latest is corrupted`() {
        val payload = """
            {
              "timestamps": [
                "2026-12-14T09:50+00:00",
                "2026-12-14T10:00+00:00"
              ],
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [13.55972, 47.24889] },
                  "properties": {
                    "station": "11149",
                    "parameters": {
                      "TL": { "data": [-4.5, 99.0] },
                      "FF": { "data": [-2.0, 150.0] },
                      "DD": { "data": [180.0, 420.0] },
                      "RF": { "data": [85.0, 130.0] },
                      "P": { "data": [815.0, 450.0] },
                      "SCHNEE": { "data": [95.0, 999.0] },
                      "RR": { "data": [1.2, -5.0] }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val readings = GeoSphereTawesParser.parseTawesPayload(payload).getOrThrow()
        assertEquals(1, readings.size)
        val r = readings.single()
        assertEquals(Instant.parse("2026-12-14T09:50:00Z").toEpochMilli(), r.observedAtEpochMs)
        assertEquals(-4.5f, r.temperatureC!!, 0.001f)
        assertNull(r.windSpeedMps)
        assertEquals(180.0f, r.windDirectionDeg!!, 0.001f)
        assertEquals(85, r.humidityPct)
        assertEquals(815.0f, r.pressureHpa!!, 0.001f)
        assertEquals(0.95f, r.snowDepthMeters!!, 0.001f)
        assertEquals(1.2f, r.precip10mMm!!, 0.001f)
    }

    @Test
    fun `observedAtEpochMs uses max valid timestamp across mixed parameter delays`() {
        val payload = """
            {
              "timestamps": [
                "2026-12-14T09:30+00:00",
                "2026-12-14T10:00+00:00"
              ],
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [12.95750, 47.05417] },
                  "properties": {
                    "station": "11343",
                    "parameters": {
                      "TL": { "data": [-12.0, -11.8] },
                      "SCHNEE": { "data": [210.0, null] }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val reading = GeoSphereTawesParser.parseTawesPayload(payload).getOrThrow().single()
        assertEquals(Instant.parse("2026-12-14T10:00:00Z").toEpochMilli(), reading.observedAtEpochMs)
        assertEquals(-11.8f, reading.temperatureC!!, 0.001f)
        assertEquals(2.10f, reading.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `falls back to GeoJSON coordinates for unknown station ID and rejects malformed JSON`() {
        val payload = """
            {
              "timestamps": ["2026-12-14T10:00+00:00"],
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [12.35, 47.42] },
                  "properties": {
                    "station": "8989044",
                    "parameters": {
                      "SCHNEE": { "data": [52.0] }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val reading = GeoSphereTawesParser.parseTawesPayload(payload).getOrThrow().single()
        assertEquals("8989044", reading.stationId)
        assertEquals("8989044", reading.stationName)
        assertEquals(47.42, reading.latitude, 0.0001)
        assertEquals(12.35, reading.longitude, 0.0001)
        assertNotNull(reading.snowDepthMeters)
        assertEquals(0.52f, reading.snowDepthMeters!!, 0.001f)

        assertTrue(GeoSphereTawesParser.parseTawesPayload("").isFailure)
        assertTrue(GeoSphereTawesParser.parseTawesPayload("{bad json").isFailure)
        assertTrue(GeoSphereTawesParser.parseTawesPayload("""{"timestamps":[],"features":[]}""").isFailure)
    }
}
