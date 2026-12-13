package app.pistelab.android.domain.season

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeasonCsvExporterTest {

    private val utc = ZoneOffset.UTC

    @Test
    fun `escapes commas, double quotes, and newlines strictly per RFC 4180`() {
        assertEquals("Jasna", SeasonCsvExporter.escapeCsvField("Jasna"))
        assertEquals("\"St. Anton, Arlberg\"", SeasonCsvExporter.escapeCsvField("St. Anton, Arlberg"))
        assertEquals("\"The \"\"Black\"\" Run\"", SeasonCsvExporter.escapeCsvField("The \"Black\" Run"))
        assertEquals("\"Line 1\nLine 2\"", SeasonCsvExporter.escapeCsvField("Line 1\nLine 2"))
        assertEquals("\"Line 1\r\nLine 2\"", SeasonCsvExporter.escapeCsvField("Line 1\r\nLine 2"))
    }

    @Test
    fun `exports header and session rows with clean US decimals, gear names, and escaped fields`() {
        val startMs = LocalDate.of(2026, 2, 20).atTime(9, 30).toInstant(utc).toEpochMilli()
        val session = SkiSession(
            id = "s-csv-1",
            title = "Powder Day",
            resortName = "Val d'Isère, \"Espace Killy\"",
            mode = SkiMode.SKITOUR,
            startTimeEpochMs = startMs,
            endTimeEpochMs = startMs + 7_200_000L,
            isRecording = false,
            skiDistanceMeters = 14_250.0,
            totalDescentMeters = 1_850.0,
            maxSpeedMps = 15.0f, // 54.0 km/h
            runCount = 4,
            skiDurationMs = 5_400_000L, // 90.0 min
            gearId = "g1",
            snowCondition = SnowCondition.POWDER
        )

        val csv = SeasonCsvExporter.export(
            sessions = listOf(session),
            gearNameById = mapOf("g1" to "Atomic Backland 95, 177cm"),
            zoneId = utc
        )

        val lines = csv.split("\r\n").filter { it.isNotEmpty() }
        assertEquals(2, lines.size)
        assertEquals(
            "Date,Resort,Mode,Runs,Clean Distance (km),Clean Distance (m),Vertical Drop (m),Max Speed (km/h),Active Duration (min),Gear,Snow Tag",
            lines[0]
        )
        assertEquals(
            "2026-02-20,\"Val d'Isère, \"\"Espace Killy\"\"\",SKITOUR,4,14.25,14250,1850,54.0,90.0,\"Atomic Backland 95, 177cm\",POWDER",
            lines[1]
        )
        assertTrue(csv.endsWith("\r\n"))
    }

    @Test
    fun `builds deterministic season csv filenames`() {
        assertEquals("pistelab_season_2025_2026.csv", SeasonCsvExporter.suggestedFileName(SkiSeasonKey(2025)))
        assertEquals("pistelab_all_seasons.csv", SeasonCsvExporter.suggestedFileName(null))
    }
}
