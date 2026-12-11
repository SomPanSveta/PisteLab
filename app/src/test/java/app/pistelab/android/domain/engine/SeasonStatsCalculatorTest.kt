package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SkiSession
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SeasonStatsCalculatorTest {

    private val cetZone: ZoneId = ZoneId.of("Europe/Bratislava")

    @Test
    fun `maps September through August boundary dates to exact winter season labels`() {
        val aug31End = ZonedDateTime.of(2026, 8, 31, 23, 59, 59, 0, cetZone)
            .toInstant()
            .toEpochMilli()
        val sep1Start = ZonedDateTime.of(2026, 9, 1, 0, 0, 0, 0, cetZone)
            .toInstant()
            .toEpochMilli()
        val jan15MidWinter = ZonedDateTime.of(2027, 1, 15, 9, 30, 0, 0, cetZone)
            .toInstant()
            .toEpochMilli()
        val singleDigitEndYear = ZonedDateTime.of(2008, 12, 20, 10, 0, 0, 0, cetZone)
            .toInstant()
            .toEpochMilli()

        val prevSeason = WinterSeason.fromEpochMillis(aug31End, cetZone)
        assertEquals(2025, prevSeason.startYear)
        assertEquals("2025/26", prevSeason.label)

        val currentSeasonStart = WinterSeason.fromEpochMillis(sep1Start, cetZone)
        assertEquals(2026, currentSeasonStart.startYear)
        assertEquals("2026/27", currentSeasonStart.label)

        val currentSeasonJan = WinterSeason.fromEpochMillis(jan15MidWinter, cetZone)
        assertEquals(WinterSeason(2026), currentSeasonJan)
        assertEquals("2026/27", currentSeasonJan.label)

        val paddedSeason = WinterSeason.fromEpochMillis(singleDigitEndYear, cetZone)
        assertEquals("2008/09", paddedSeason.label)
    }

    @Test
    fun `aggregates seasonal totals distinct ski days and personal records while ignoring active recordings`() {
        val dec12Morning = epoch(2026, 12, 12, 9, 0)
        val dec12Afternoon = epoch(2026, 12, 12, 13, 30)
        val feb10EpicDay = epoch(2027, 2, 10, 8, 45)
        val prevSeasonJan = epoch(2026, 1, 20, 9, 0)
        val activeLiveRecording = epoch(2027, 3, 1, 10, 0)

        val sessions = listOf(
            createSession(
                id = "s-2627-1a",
                startMs = dec12Morning,
                skiDistanceMeters = 14_500.0,
                descentMeters = 2_800.0,
                runCount = 8,
                maxSpeedMps = 21.5f
            ),
            createSession(
                id = "s-2627-1b",
                startMs = dec12Afternoon,
                skiDistanceMeters = 9_500.0,
                descentMeters = 1_900.0,
                runCount = 5,
                maxSpeedMps = 24.8f // Season 2026-27 speed record
            ),
            createSession(
                id = "s-2627-2",
                startMs = feb10EpicDay,
                skiDistanceMeters = 38_200.0, // Season 2026-27 longest day record
                descentMeters = 7_400.0,
                runCount = 19,
                maxSpeedMps = 23.0f
            ),
            createSession(
                id = "s-2526-1",
                startMs = prevSeasonJan,
                skiDistanceMeters = 41_000.0,
                descentMeters = 8_100.0,
                runCount = 22,
                maxSpeedMps = 26.2f
            ),
            createSession(
                id = "s-active",
                startMs = activeLiveRecording,
                skiDistanceMeters = 50_000.0,
                descentMeters = 9_999.0,
                runCount = 30,
                maxSpeedMps = 30.0f,
                isRecording = true
            )
        )

        val available = SeasonStatsCalculator.availableSeasons(sessions, cetZone)
        assertEquals(listOf(WinterSeason(2026), WinterSeason(2025)), available)

        val summary2627 = SeasonStatsCalculator.summarize(
            sessions = sessions,
            season = WinterSeason(2026),
            zoneId = cetZone
        )
        // 3 sessions recorded across 2 distinct calendar days (Dec 12 and Feb 10)
        assertEquals(3, summary2627.sessionCount)
        assertEquals(2, summary2627.skiDaysCount)
        assertEquals(62_200.0, summary2627.totalSkiDistanceMeters, 0.01)
        assertEquals(12_100.0, summary2627.totalDescentMeters, 0.01)
        assertEquals(32, summary2627.totalRunCount)
        assertEquals(24.8f, summary2627.maxSpeedMps, 0.001f)
        assertEquals("s-2627-1b", summary2627.maxSpeedSessionId)
        assertEquals(38_200.0, summary2627.longestDayDistanceMeters, 0.01)
        assertEquals("s-2627-2", summary2627.longestDaySessionId)

        val emptySeason = SeasonStatsCalculator.summarize(
            sessions = sessions,
            season = WinterSeason(2020),
            zoneId = cetZone
        )
        assertEquals(0, emptySeason.skiDaysCount)
        assertNull(emptySeason.maxSpeedSessionId)
        assertNull(emptySeason.longestDaySessionId)
    }

    private fun epoch(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, cetZone)
            .toInstant()
            .toEpochMilli()

    private fun createSession(
        id: String,
        startMs: Long,
        skiDistanceMeters: Double,
        descentMeters: Double,
        runCount: Int,
        maxSpeedMps: Float,
        isRecording: Boolean = false
    ): SkiSession = SkiSession(
        id = id,
        title = "Chopok",
        resortName = "Jasná",
        startTimeEpochMs = startMs,
        endTimeEpochMs = if (isRecording) null else startMs + 14_400_000L,
        isRecording = isRecording,
        skiDistanceMeters = skiDistanceMeters,
        totalDescentMeters = descentMeters,
        runCount = runCount,
        maxSpeedMps = maxSpeedMps
    )
}
