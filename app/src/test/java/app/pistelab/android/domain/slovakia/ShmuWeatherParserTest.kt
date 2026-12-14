package app.pistelab.android.domain.slovakia

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShmuWeatherParserTest {

    @Test
    fun `extracts latest YYYYMMDD directory and latest aws1min JSON file from SHMU Apache index`() {
        val rootHtml = """
            <html><body>
            <a href="20261212/">20261212/</a>
            <a href="20261214/">20261214/</a>
            <a href="20261213/">20261213/</a>
            </body></html>
        """.trimIndent()
        assertEquals("20261214", ShmuWeatherParser.extractLatestDateDirectory(rootHtml))
        assertEquals(
            listOf("20261214", "20261213", "20261212"),
            ShmuWeatherParser.extractDateDirectoriesDescending(rootHtml)
        )

        val dayHtml = """
            <html><body>
            <a href="aws1min%20-%202026-12-14%2008-00-00.json">file1</a>
            <a href="aws1min%20-%202026-12-14%2008-15-00.json">file3</a>
            <a href="aws1min%20-%202026-12-14%2008-10-00.json">file2</a>
            </body></html>
        """.trimIndent()
        assertEquals(
            "aws1min%20-%202026-12-14%2008-15-00.json",
            ShmuWeatherParser.extractLatestJsonHref(dayHtml)
        )

        assertNull(ShmuWeatherParser.extractLatestDateDirectory(""))
        assertNull(ShmuWeatherParser.extractLatestJsonHref("<html>no files</html>"))
    }

    @Test
    fun `parses real SHMU aws1min JSON with UTC timestamp SI units wind hold risk and batch null fallback`() {
        val rawJson = """
            {
              "dataset": "Automatic stations",
              "data": [
                {"ind_kli":11916,"minuta":"2026-12-14T07:04:00","t":-6.5,"tlak":787.2,"vie_pr_rych":15.2,"vie_max_rych":18.4,"vie_pr_smer":315.0,"vlh_rel":89.0,"dohl":1200.0,"sneh_pokr":null},
                {"ind_kli":11916,"minuta":"2026-12-14T07:05:00","t":-6.7,"tlak":787.5,"vie_pr_rych":16.7,"vie_max_rych":19.6,"vie_pr_smer":318.8,"vlh_rel":90.0,"dohl":null,"sneh_pokr":null},
                {"ind_kli":11930,"minuta":"2026-12-14T07:08:00","t":-11.2,"tlak":725.0,"vie_pr_rych":5.0,"vie_max_rych":9.5,"vie_pr_smer":327.1,"vlh_rel":84.5,"dohl":null,"sneh_pokr":35.0},
                {"ind_kli":11933,"minuta":"2026-12-14T07:08:00","t":-2.6,"tlak":858.5,"vie_pr_rych":0.6,"vie_max_rych":1.1,"vie_pr_smer":196.2,"vlh_rel":90.2,"dohl":840.0,"sneh_pokr":50.4}
              ]
            }
        """.trimIndent()

        val result = ShmuWeatherParser.parseStationsPayload(
            rawJson = rawJson,
            targetStations = listOf(
                SlovakResortCatalog.STATION_CHOPOK,
                SlovakResortCatalog.STATION_LOMNICKY_STIT,
                SlovakResortCatalog.STATION_STRBSKE_PLESO
            )
        )
        assertTrue(result.isSuccess)
        val readings = result.getOrThrow()
        assertEquals(3, readings.size)

        // Chopok: latest minute 07:05 UTC used, visibility 1200 m recovered from 07:04 batch row!
        val chopok = readings[0]
        assertEquals(11916, chopok.stationId)
        assertEquals("Chopok", chopok.stationName)
        assertEquals(Instant.parse("2026-12-14T07:05:00Z").toEpochMilli(), chopok.observedAtEpochMs)
        assertEquals(-6.7f, chopok.temperatureC!!, 0.01f)
        assertEquals(16.7f, chopok.windSpeedMps!!, 0.01f)
        assertEquals(19.6f, chopok.windGustMps!!, 0.01f)
        assertEquals(318.8f, chopok.windDirectionDeg!!, 0.1f)
        assertEquals(787.5f, chopok.pressureHpa!!, 0.1f)
        assertEquals(90, chopok.humidityPct)
        assertEquals(1200f, chopok.visibilityMeters!!, 0.1f)
        assertNull(chopok.snowDepthMeters)
        assertTrue(chopok.isWindHoldRisk)

        // Štrbské Pleso: SI snow depth (50.4 cm -> 0.504 m) & calm wind
        val sp = readings[2]
        assertEquals(11933, sp.stationId)
        assertEquals(0.504f, sp.snowDepthMeters!!, 0.001f)
        assertEquals(840f, sp.visibilityMeters!!, 0.1f)
        assertFalse(sp.isWindHoldRisk)
    }

    @Test
    fun `rejects empty malformed or non-matching SHMU JSON cleanly`() {
        assertTrue(ShmuWeatherParser.parseStationsPayload("").isFailure)
        assertTrue(ShmuWeatherParser.parseStationsPayload("{not valid json").isFailure)
        assertTrue(ShmuWeatherParser.parseStationsPayload("""{"data":[]}""").isFailure)
        assertTrue(
            ShmuWeatherParser.parseStationsPayload(
                """{"data":[{"ind_kli":99999,"minuta":"2026-12-14T07:00:00","t":1.0}]}"""
            ).isFailure
        )
    }
}
