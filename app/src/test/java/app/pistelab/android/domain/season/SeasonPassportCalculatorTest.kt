package app.pistelab.android.domain.season

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeasonPassportCalculatorTest {

    private val utc = ZoneOffset.UTC

    private fun epochOf(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        LocalDate.of(year, month, day).atTime(hour, 0).toInstant(utc).toEpochMilli()

    private fun session(
        id: String,
        startEpochMs: Long,
        resort: String? = null,
        skiDistanceMeters: Double = 10_000.0,
        descentMeters: Double = 2_000.0,
        maxSpeedMps: Float = 18.0f,
        runCount: Int = 6,
        skiDurationMs: Long = 3_600_000L,
        isRecording: Boolean = false
    ): SkiSession = SkiSession(
        id = id,
        title = "Session $id",
        resortName = resort,
        mode = SkiMode.ALPINE,
        startTimeEpochMs = startEpochMs,
        endTimeEpochMs = startEpochMs + 14_400_000L,
        isRecording = isRecording,
        skiDistanceMeters = skiDistanceMeters,
        totalDescentMeters = descentMeters,
        maxSpeedMps = maxSpeedMps,
        runCount = runCount,
        skiDurationMs = skiDurationMs
    )

    @Test
    fun `Aug-Jul winter season bucketing splits cleanly on August 1`() {
        val julyEnd = SkiSeasonKey.fromEpochMillis(epochOf(2025, 7, 31), utc)
        val augStart = SkiSeasonKey.fromEpochMillis(epochOf(2025, 8, 1), utc)
        val janMid = SkiSeasonKey.fromEpochMillis(epochOf(2026, 1, 15), utc)

        assertEquals(SkiSeasonKey(2024), julyEnd)
        assertEquals("2024/2025", julyEnd.label)
        assertEquals(SkiSeasonKey(2025), augStart)
        assertEquals("2025/2026", augStart.label)
        assertEquals(SkiSeasonKey(2025), janMid)
    }

    @Test
    fun `computes totals, monthly breakdown, and ignores active recordings`() {
        val s1 = session(
            id = "s1",
            startEpochMs = epochOf(2025, 12, 10, 9),
            resort = "Jasná",
            skiDistanceMeters = 25_000.0,
            descentMeters = 5_000.0,
            maxSpeedMps = 22.5f,
            runCount = 12,
            skiDurationMs = 5_400_000L
        )
        // Second session on the same calendar day should still count as 1 distinct ski day
        val s2 = session(
            id = "s2",
            startEpochMs = epochOf(2025, 12, 10, 14),
            resort = "Jasná",
            skiDistanceMeters = 10_000.0,
            descentMeters = 2_000.0,
            maxSpeedMps = 19.0f,
            runCount = 5,
            skiDurationMs = 1_800_000L
        )
        val s3 = session(
            id = "s3",
            startEpochMs = epochOf(2026, 2, 14, 10),
            resort = "Štrbské Pleso",
            skiDistanceMeters = 18_000.0,
            descentMeters = 3_500.0,
            maxSpeedMps = 25.0f,
            runCount = 10,
            skiDurationMs = 4_000_000L
        )
        val activeRec = session(
            id = "live",
            startEpochMs = epochOf(2026, 2, 15, 10),
            resort = "Jasná",
            skiDistanceMeters = 99_000.0,
            descentMeters = 99_000.0,
            isRecording = true
        )

        val report = SeasonPassportCalculator.compute(
            sessions = listOf(s1, s2, s3, activeRec),
            selectedSeason = SkiSeasonKey(2025),
            zoneId = utc
        )

        assertEquals(2, report.totalSkiDays)
        assertEquals(3, report.sessionCount)
        assertEquals(10_500.0, report.totalVerticalDropMeters, 1e-6)
        assertEquals(53_000.0, report.totalCleanDistanceMeters, 1e-6)
        assertEquals(27, report.totalRuns)
        assertEquals(25.0f, report.maxSpeedMps, 1e-4f)
        assertEquals(11_200_000L, report.activeSkiDurationMs)

        val decBucket = report.monthlyBreakdown.first { it.month == 12 }
        assertEquals(2025, decBucket.year)
        assertEquals(1, decBucket.skiDays)
        assertEquals(7_000.0, decBucket.verticalDropMeters, 1e-6)

        val febBucket = report.monthlyBreakdown.first { it.month == 2 }
        assertEquals(2026, febBucket.year)
        assertEquals(1, febBucket.skiDays)
        assertEquals(3_500.0, febBucket.verticalDropMeters, 1e-6)
    }

    @Test
    fun `aggregates resort passport centroids case-insensitively and ignores invalid coordinates`() {
        val s1 = session(id = "a", startEpochMs = epochOf(2026, 1, 5), resort = "Jasna", descentMeters = 4_000.0)
        val s2 = session(id = "b", startEpochMs = epochOf(2026, 1, 12), resort = "  jasna ", descentMeters = 6_000.0, maxSpeedMps = 24f)
        val s3 = session(id = "c", startEpochMs = epochOf(2026, 2, 1), resort = "Zermatt", descentMeters = 5_000.0)

        val centroids = mapOf(
            "a" to GeoCentroid(48.96, 19.58),
            "b" to GeoCentroid(48.98, 19.60),
            "c" to GeoCentroid(0.0, 0.0) // invalid zero-island coordinate must be skipped
        )

        val report = SeasonPassportCalculator.compute(
            sessions = listOf(s1, s2, s3),
            selectedSeason = SkiSeasonKey(2025),
            sessionCentroids = centroids,
            zoneId = utc
        )

        assertEquals(2, report.resortPassports.size)
        val topResort = report.resortPassports.first()
        assertEquals("jasna", topResort.resortName.lowercase())
        assertEquals(2, topResort.visitCount)
        assertEquals(10_000.0, topResort.totalVerticalDropMeters, 1e-6)
        assertEquals(24f, topResort.maxSpeedMps, 1e-4f)
        assertNotNull(topResort.centroid)
        assertEquals(48.97, topResort.centroid!!.latitude, 1e-6)
        assertEquals(19.59, topResort.centroid!!.longitude, 1e-6)

        val zermatt = report.resortPassports[1]
        assertEquals("Zermatt", zermatt.resortName)
        assertNull(zermatt.centroid)
    }

    @Test
    fun `computes season-to-season comparison deltas and calendar intensities`() {
        val prevSeasonDay = session(
            id = "prev1",
            startEpochMs = epochOf(2025, 1, 10),
            resort = "Jasná",
            skiDistanceMeters = 20_000.0,
            descentMeters = 4_000.0,
            maxSpeedMps = 20.0f
        )
        val curSeasonDay1 = session(
            id = "cur1",
            startEpochMs = epochOf(2026, 1, 10),
            resort = "Jasná",
            skiDistanceMeters = 30_000.0,
            descentMeters = 6_000.0,
            maxSpeedMps = 23.0f
        )
        val curSeasonDay2 = session(
            id = "cur2",
            startEpochMs = epochOf(2026, 1, 15),
            resort = "Jasná",
            skiDistanceMeters = 15_000.0,
            descentMeters = 3_000.0,
            maxSpeedMps = 19.0f
        )

        val report = SeasonPassportCalculator.compute(
            sessions = listOf(prevSeasonDay, curSeasonDay1, curSeasonDay2),
            selectedSeason = SkiSeasonKey(2025),
            zoneId = utc
        )

        val comp = report.comparison
        assertNotNull(comp)
        assertTrue(comp!!.hasPreviousSeasonData)
        assertEquals(SkiSeasonKey(2024), comp.previousSeason)
        assertEquals(1, comp.deltaSkiDays)
        assertEquals(5_000.0, comp.deltaVerticalDropMeters, 1e-6)
        assertEquals(25_000.0, comp.deltaCleanDistanceMeters, 1e-6)
        assertEquals(3.0f, comp.deltaMaxSpeedMps, 1e-4f)

        // Calendar intensities
        val peakDay = report.calendarDays[LocalDate.of(2026, 1, 10)]
        val lighterDay = report.calendarDays[LocalDate.of(2026, 1, 15)]
        assertNotNull(peakDay)
        assertNotNull(lighterDay)
        assertEquals(1.0f, peakDay!!.intensity, 1e-4f)
        assertTrue(lighterDay!!.intensity < peakDay.intensity)
        assertEquals("cur1", peakDay.primarySessionId)

        // Season with no previous season data
        val prevReport = SeasonPassportCalculator.compute(
            sessions = listOf(prevSeasonDay),
            selectedSeason = SkiSeasonKey(2024),
            zoneId = utc
        )
        assertFalse(prevReport.comparison!!.hasPreviousSeasonData)
    }
}
