package app.pistelab.android.domain.switzerland

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlfImisParserTest {

    private val stationsJson = """
        [
          {
            "code": "WFJ2",
            "label": "Weissfluhjoch",
            "lat": 46.8296,
            "lon": 9.8093,
            "elevation": 2540,
            "canton_code": "GR",
            "type": "SNOW"
          },
          {
            "code": "ZER2",
            "label": "Zermatt - Riffelalp",
            "lat": 46.0012,
            "lon": 7.7564,
            "elevation": 2610,
            "canton_code": "VS",
            "type": "SNOW"
          }
        ]
    """.trimIndent()

    @Test
    fun `parses SLF IMIS stations metadata accurately`() {
        val result = SlfImisParser.parseStations(stationsJson)
        assertTrue(result.isSuccess)
        val stations = result.getOrThrow()
        assertEquals(2, stations.size)

        val wfj = stations[0]
        assertEquals("WFJ2", wfj.code)
        assertEquals("Weissfluhjoch", wfj.name)
        assertEquals(2540, wfj.elevationMeters)
        assertEquals("GR", wfj.cantonCode)
        assertEquals("SNOW", wfj.stationType)
        assertEquals(SwitzerlandWeatherSource.SLF_IMIS, wfj.source)
    }

    @Test
    fun `parses SLF IMIS measurements with backwards scan and 24h new snow delta in SI units`() {
        val stationsByCode = SlfImisParser.parseStations(stationsJson).getOrThrow().associateBy { it.code }

        val measurementsJson = """
            [
              {
                "station_code": "WFJ2",
                "measure_date": "2026-12-13T13:00:00Z",
                "HS": 115.0,
                "TA_30MIN_MEAN": -7.2,
                "RH_30MIN_MEAN": 82.0,
                "TSS_30MIN_MEAN": -9.5,
                "VW_30MIN_MEAN": 4.2,
                "VW_30MIN_MAX": 7.8,
                "DW_30MIN_MEAN": 260.0
              },
              {
                "station_code": "WFJ2",
                "measure_date": "2026-12-14T13:00:00Z",
                "HS": 137.0,
                "TA_30MIN_MEAN": -9.1,
                "RH_30MIN_MEAN": 78.4,
                "TSS_30MIN_MEAN": -12.3,
                "VW_30MIN_MEAN": 8.5,
                "VW_30MIN_MAX": 14.2,
                "DW_30MIN_MEAN": 295.0
              },
              {
                "station_code": "WFJ2",
                "measure_date": "2026-12-14T13:30:00Z",
                "HS": null,
                "TA_30MIN_MEAN": null,
                "RH_30MIN_MEAN": null,
                "TSS_30MIN_MEAN": null,
                "VW_30MIN_MEAN": 11.0,
                "VW_30MIN_MAX": 18.6,
                "DW_30MIN_MEAN": 300.0
              },
              {
                "station_code": "ZER2",
                "measure_date": "2026-12-13T13:30:00Z",
                "HS": 95.0,
                "TA_30MIN_MEAN": -5.0
              },
              {
                "station_code": "ZER2",
                "measure_date": "2026-12-14T13:30:00Z",
                "HS": 90.0,
                "TA_30MIN_MEAN": -3.5
              }
            ]
        """.trimIndent()

        val result = SlfImisParser.parseMeasurements(measurementsJson, stationsByCode)
        assertTrue(result.isSuccess)
        val map = result.getOrThrow()
        assertEquals(setOf("WFJ2", "ZER2"), map.keys)

        val wfj = map["WFJ2"]!!
        assertEquals("slf_imis_WFJ2", wfj.stationId)
        assertEquals(Instant.parse("2026-12-14T13:30:00Z").toEpochMilli(), wfj.observedAtEpochMs)
        // Latest tick wind values
        assertEquals(11.0f, wfj.windSpeedMps!!, 0.01f)
        assertEquals(18.6f, wfj.windGustMps!!, 0.01f)
        assertEquals(300.0f, wfj.windDirectionDeg!!, 0.01f)
        assertTrue("18.6 m/s gust triggers wind-hold risk", wfj.isWindHoldRisk)
        // Backwards-scanned snow & temp from 13:00Z tick
        assertEquals(1.37f, wfj.snowDepthMeters!!, 0.001f)
        assertEquals(0.22f, wfj.newSnow24hMeters!!, 0.001f)
        assertEquals(-9.1f, wfj.temperatureC!!, 0.01f)
        assertEquals(-12.3f, wfj.snowSurfaceTempC!!, 0.01f)
        assertEquals(78, wfj.relativeHumidityPct)

        // Settling snow (95 cm -> 90 cm) clamps 24h new snow delta to 0.0 m
        val zer = map["ZER2"]!!
        assertEquals(0.90f, zer.snowDepthMeters!!, 0.001f)
        assertEquals(0.0f, zer.newSnow24hMeters!!, 0.001f)
        assertEquals(-3.5f, zer.temperatureC!!, 0.01f)
    }

    @Test
    fun `rejects empty SLF IMIS payloads`() {
        assertTrue(SlfImisParser.parseStations("").isFailure)
        assertTrue(SlfImisParser.parseStations("[]").isFailure)
        assertTrue(SlfImisParser.parseMeasurements("[]", emptyMap()).isFailure)
    }
}
