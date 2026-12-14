package app.pistelab.android.domain.switzerland

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeteoSwissCsvParserTest {

    private val sampleCsv = """
        Station/Location;Date;tre200s0;rre150z0;sre000z0;gre000z0;ure200s0;tde200s0;dkl010z0;fu3010z0;fu3010z1;prestas0;pp0qffs0;pp0qnhs0
        JUN;202612141320;-12.4;0.0;10;210;68;-17.2;285;54.0;79.2;652.4;-;-
        ZER;202612141320;-4.1;0.2;0;45;84;-6.4;190;10.8;18.0;834.5;-;1018.2
        WFJ;202612141320;-8.5;-;-;-;75;-;240;-;-;-;-;-
        BER;202612141320;3.2;0.0;10;150;70;-1.8;110;7.2;12.6;955.0;1020.1;1020.5
    """.trimIndent()

    @Test
    fun `parses MeteoSwiss VQHA80 CSV with SI wind conversion and missing sentinels`() {
        val result = MeteoSwissCsvParser.parseVqha80Csv(sampleCsv)
        assertTrue(result.isSuccess)
        val map = result.getOrThrow()

        // BER is not in alpine station registry and should be filtered out
        assertEquals(setOf("JUN", "ZER", "WFJ"), map.keys)

        val jun = map["JUN"]!!
        assertEquals("ms_JUN", jun.stationId)
        assertEquals("Jungfraujoch", jun.stationName)
        assertEquals(3571, jun.elevationMeters)
        assertEquals(SwitzerlandWeatherSource.METEOSWISS, jun.source)
        assertEquals(Instant.parse("2026-12-14T13:20:00Z").toEpochMilli(), jun.observedAtEpochMs)
        assertEquals(-12.4f, jun.temperatureC!!, 0.01f)
        assertEquals(68, jun.relativeHumidityPct)
        assertEquals(285f, jun.windDirectionDeg!!, 0.01f)
        // 54.0 km/h -> 15.0 m/s; 79.2 km/h -> 22.0 m/s
        assertEquals(15.0f, jun.windSpeedMps!!, 0.01f)
        assertEquals(22.0f, jun.windGustMps!!, 0.01f)
        assertEquals(652.4f, jun.pressureHpa!!, 0.01f)
        assertTrue("22 m/s gust triggers wind-hold risk", jun.isWindHoldRisk)

        val zer = map["ZER"]!!
        assertEquals(-4.1f, zer.temperatureC!!, 0.01f)
        assertEquals(3.0f, zer.windSpeedMps!!, 0.01f)
        assertEquals(5.0f, zer.windGustMps!!, 0.01f)
        assertEquals(1018.2f, zer.pressureHpa!!, 0.01f)
        assertFalse(zer.isWindHoldRisk)

        val wfj = map["WFJ"]!!
        assertEquals(-8.5f, wfj.temperatureC!!, 0.01f)
        assertNull(wfj.windSpeedMps)
        assertNull(wfj.windGustMps)
        assertNull(wfj.pressureHpa)
    }

    @Test
    fun `parses MeteoSwiss snow GeoJSON in SI meters and enriches readings`() {
        val totalSnowJson = """
            {
              "type": "FeatureCollection",
              "features": [
                { "type": "Feature", "id": "ZER", "properties": { "value": 85.0 } },
                { "type": "Feature", "id": "WFJ", "properties": { "value": "142.5" } },
                { "type": "Feature", "id": "JUN", "properties": { "value": "-" } }
              ]
            }
        """.trimIndent()
        val newSnowJson = """
            {
              "type": "FeatureCollection",
              "features": [
                { "type": "Feature", "properties": { "station_code": "WFJ", "value": 18.0 } }
              ]
            }
        """.trimIndent()

        val base = MeteoSwissCsvParser.parseVqha80Csv(sampleCsv).getOrThrow()
        val totalSnow = MeteoSwissCsvParser.parseSnowGeoJson(totalSnowJson)
        val newSnow = MeteoSwissCsvParser.parseSnowGeoJson(newSnowJson)

        assertEquals(0.85f, totalSnow["ZER"]!!, 0.001f)
        assertEquals(1.425f, totalSnow["WFJ"]!!, 0.001f)
        assertNull(totalSnow["JUN"])
        assertEquals(0.18f, newSnow["WFJ"]!!, 0.001f)

        val enriched = MeteoSwissCsvParser.enrichWithSnowDepths(base, totalSnow, newSnow)
        assertNotNull(enriched["WFJ"]?.snowDepthMeters)
        assertEquals(1.425f, enriched["WFJ"]!!.snowDepthMeters!!, 0.001f)
        assertEquals(0.18f, enriched["WFJ"]!!.newSnow24hMeters!!, 0.001f)
        assertEquals(0.85f, enriched["ZER"]!!.snowDepthMeters!!, 0.001f)
        assertNull(enriched["ZER"]!!.newSnow24hMeters)
    }

    @Test
    fun `rejects empty or unmatched CSV payloads`() {
        assertTrue(MeteoSwissCsvParser.parseVqha80Csv("").isFailure)
        assertTrue(
            MeteoSwissCsvParser.parseVqha80Csv("Station/Location;Date;tre200s0\nUNKNOWN;202612141320;1.0").isFailure
        )
    }
}
