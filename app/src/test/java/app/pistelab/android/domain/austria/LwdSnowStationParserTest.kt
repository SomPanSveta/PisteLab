package app.pistelab.android.domain.austria

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LwdSnowStationParserTest {

    private val nowMs: Long = Instant.parse("2026-12-14T10:30:00Z").toEpochMilli()

    @Test
    fun `parses Tirol AT-07 stations converting WG kmh to mps and HS HSD24 cm to meters`() {
        val geoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "id": "SCHAUFELJOCH",
                  "geometry": { "type": "Point", "coordinates": [11.1130, 46.9860, 3160] },
                  "properties": {
                    "name": "Stubaier Gletscher - Schaufeljoch",
                    "operator": "LWD Tirol",
                    "LWD-Region": "AT-07-22 Stubaier Alpen Mitte",
                    "date": "2026-12-14T10:50:00+01:00",
                    "LT": -10.7,
                    "RH": 68,
                    "LD": 692.4,
                    "WR": 240,
                    "WG": 19.44,
                    "WG_BOE": 52.56,
                    "HS": 186.4,
                    "HSD24": 12.4
                  }
                },
                {
                  "type": "Feature",
                  "id": "SETTLING_STATION",
                  "geometry": { "type": "Point", "coordinates": [10.8790, 46.9270, 2837] },
                  "properties": {
                    "name": "Pitztaler Gletscher",
                    "operator": "LWD Tirol",
                    "LWD-Region": "AT-07-19 Ötztaler Alpen",
                    "date": "2026-12-14T10:40:00+01:00",
                    "LT": -8.2,
                    "HS": 140.0,
                    "HSD24": -3.5
                  }
                },
                {
                  "type": "Feature",
                  "id": "NOISE_NEW_SNOW",
                  "geometry": { "type": "Point", "coordinates": [10.2900, 47.0100, 2491] },
                  "properties": {
                    "name": "Serfaus Masner",
                    "operator": "LWD Tirol",
                    "LWD-Region": "AT-07-11 Samnaungruppe",
                    "date": "2026-12-14T10:40:00+01:00",
                    "HS": 118.3,
                    "HSD24": 0.4
                  }
                },
                {
                  "type": "Feature",
                  "id": "ITALY_STATION",
                  "geometry": { "type": "Point", "coordinates": [11.3500, 46.7000, 2400] },
                  "properties": {
                    "name": "South Tyrol Station",
                    "LWD-Region": "IT-32-BZ-01 Ortler",
                    "date": "2026-12-14T10:50:00+01:00",
                    "LT": -5.0,
                    "HS": 80.0
                  }
                },
                {
                  "type": "Feature",
                  "id": "STALE_SUMMER",
                  "geometry": { "type": "Point", "coordinates": [11.4000, 47.2000, 2200] },
                  "properties": {
                    "name": "Stale Summer Sensor",
                    "LWD-Region": "AT-07-15 Tuxer Alpen",
                    "date": "2026-08-24T10:00:00+02:00",
                    "LT": 12.0,
                    "HS": 0.0
                  }
                }
              ]
            }
        """.trimIndent()

        val readings = LwdSnowStationParser.parseStationsGeoJson(geoJson, nowEpochMs = nowMs).getOrThrow()
        // Only the 3 live AT-07 stations survive (IT-32 and stale summer station excluded)
        assertEquals(3, readings.size)

        val schaufeljoch = readings.first { it.stationName.contains("Schaufeljoch") }
        assertEquals(AustriaWeatherSource.LWD_TIROL, schaufeljoch.source)
        assertEquals(3160, schaufeljoch.elevationMeters)
        assertEquals(-10.7f, schaufeljoch.temperatureC!!, 0.001f)
        assertEquals(68, schaufeljoch.humidityPct)
        assertEquals(692.4f, schaufeljoch.pressureHpa!!, 0.001f)
        assertEquals(240f, schaufeljoch.windDirectionDeg!!, 0.001f)
        // 19.44 km/h / 3.6 = 5.4 m/s ; 52.56 km/h / 3.6 = 14.6 m/s
        assertEquals(5.4f, schaufeljoch.windSpeedMps!!, 0.01f)
        assertEquals(14.6f, schaufeljoch.windGustMps!!, 0.01f)
        assertEquals(1.864f, schaufeljoch.snowDepthMeters!!, 0.001f)
        assertEquals(0.124f, schaufeljoch.newSnow24hMeters!!, 0.001f)

        val settling = readings.first { it.stationName == "Pitztaler Gletscher" }
        assertEquals(1.40f, settling.snowDepthMeters!!, 0.001f)
        // Negative HSD24 (snowpack settling) must yield null newSnow24hMeters
        assertNull(settling.newSnow24hMeters)

        val noise = readings.first { it.stationName == "Serfaus Masner" }
        assertNotNull(noise.snowDepthMeters)
        // <= 0.5 cm noise must yield null newSnow24hMeters
        assertNull(noise.newSnow24hMeters)
    }

    @Test
    fun `selectNearestStations prioritizes alpine snow or wind stations and enforces radius and maxCount`() {
        val soeldenLat = 46.965
        val soeldenLon = 11.007

        val valleyTempOnly = AustriaStationReading(
            stationId = "lwd_valley",
            stationName = "Valley Temp Only",
            elevationMeters = 1350,
            latitude = 46.966,
            longitude = 11.008, // ~0.15 km away, but NO snow/wind!
            observedAtEpochMs = nowMs,
            source = AustriaWeatherSource.LWD_TIROL,
            temperatureC = -1.0f
        )
        val summitWindNear = AustriaStationReading(
            stationId = "lwd_schwarze_schneid",
            stationName = "Schwarze Schneid",
            elevationMeters = 3370,
            latitude = 46.925,
            longitude = 10.945, // ~6.5 km away, has wind
            observedAtEpochMs = nowMs,
            source = AustriaWeatherSource.LWD_TIROL,
            temperatureC = -12.8f,
            windSpeedMps = 8.3f,
            windGustMps = 11.8f
        )
        val summitSnowMid = AustriaStationReading(
            stationId = "lwd_pitztaler",
            stationName = "Pitztaler Gletscher",
            elevationMeters = 2837,
            latitude = 46.927,
            longitude = 10.879, // ~10.6 km away, has snow + new snow
            observedAtEpochMs = nowMs,
            source = AustriaWeatherSource.LWD_TIROL,
            temperatureC = -9.5f,
            snowDepthMeters = 1.86f,
            newSnow24hMeters = 0.12f
        )
        val farStation = AustriaStationReading(
            stationId = "lwd_kitzbuehel",
            stationName = "Kitzbüheler Horn",
            elevationMeters = 1710,
            latitude = 47.475,
            longitude = 12.430, // >120 km away (outside 25 km radius)
            observedAtEpochMs = nowMs,
            source = AustriaWeatherSource.LWD_TIROL,
            snowDepthMeters = 0.91f
        )

        val selected = LwdSnowStationParser.selectNearestStations(
            readings = listOf(farStation, valleyTempOnly, summitSnowMid, summitWindNear),
            latitude = soeldenLat,
            longitude = soeldenLon,
            maxRadiusMeters = 25_000.0,
            maxCount = 2
        )

        assertEquals(2, selected.size)
        assertEquals("lwd_schwarze_schneid", selected[0].stationId)
        assertEquals("lwd_pitztaler", selected[1].stationId)
    }

    @Test
    fun `rejects empty malformed or all-stale payloads`() {
        assertTrue(LwdSnowStationParser.parseStationsGeoJson("", nowMs).isFailure)
        assertTrue(LwdSnowStationParser.parseStationsGeoJson("not-json", nowMs).isFailure)
        assertTrue(
            LwdSnowStationParser.parseStationsGeoJson(
                """{"type":"FeatureCollection","features":[]}""",
                nowMs
            ).isFailure
        )
    }
}
