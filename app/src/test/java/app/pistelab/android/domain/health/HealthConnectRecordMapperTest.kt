package app.pistelab.android.domain.health

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HealthConnectRecordMapperTest {

    private fun baseSession(
        id: String = "sess-42",
        mode: SkiMode = SkiMode.ALPINE,
        startMs: Long = 1_700_000_000_000L,
        endMs: Long? = 1_700_014_400_000L, // +4 hours
        skiDistanceMeters: Double = 28_500.0,
        descentMeters: Double = 5_200.0,
        ascentMeters: Double = 1_200.0,
        skiDurationMs: Long = 5_400_000L // 1.5 hours active skiing
    ): SkiSession = SkiSession(
        id = id,
        title = "Chopok Day",
        resortName = "Jasná",
        mode = mode,
        startTimeEpochMs = startMs,
        endTimeEpochMs = endMs,
        isRecording = false,
        skiDistanceMeters = skiDistanceMeters,
        totalDescentMeters = descentMeters,
        totalAscentMeters = ascentMeters,
        skiDurationMs = skiDurationMs,
        runCount = 14
    )

    private fun trackPoint(
        timestampMs: Long,
        hrBpm: Int?
    ): TrackPoint = TrackPoint(
        sessionId = "sess-42",
        timestampEpochMs = timestampMs,
        latitude = 48.94,
        longitude = 19.59,
        gpsAltitudeMeters = 1_500.0,
        fusedAltitudeMeters = 1_500.0,
        horizontalAccuracyMeters = 5f,
        speedMps = 10f,
        bearingDeg = 180f,
        verticalSpeedMps = -2f,
        slopeDeg = 18f,
        heartRateBpm = hrBpm
    )

    @Test
    fun `generates idempotent clientRecordId and maps Alpine vs SkiTour modes`() {
        val alpinePayload = HealthConnectRecordMapper.map(
            session = baseSession(id = "abc-123", mode = SkiMode.ALPINE),
            trackPoints = emptyList()
        )
        assertEquals("pistelab-session-abc-123", alpinePayload.clientRecordId)
        assertEquals("pistelab-session-abc-123:distance", alpinePayload.distanceClientRecordId)
        assertEquals("pistelab-session-abc-123:calories", alpinePayload.caloriesClientRecordId)
        assertEquals("pistelab-session-abc-123:elevation", alpinePayload.elevationClientRecordId)
        assertEquals("pistelab-session-abc-123:hr", alpinePayload.heartRateClientRecordId)
        assertEquals(HealthExerciseKind.ALPINE_SKIING, alpinePayload.exerciseKind)
        assertEquals(5_200.0, alpinePayload.elevationGainedMeters, 1e-6)

        val tourPayload = HealthConnectRecordMapper.map(
            session = baseSession(id = "tour-9", mode = SkiMode.SKITOUR, ascentMeters = 1_450.0, descentMeters = 1_400.0),
            trackPoints = emptyList()
        )
        assertEquals("pistelab-session-tour-9", tourPayload.clientRecordId)
        assertEquals(HealthExerciseKind.SKI_TOURING, tourPayload.exerciseKind)
        assertEquals(1_450.0, tourPayload.elevationGainedMeters, 1e-6)
    }

    @Test
    fun `estimates higher MET calories for Ski Touring than Alpine for equal duration`() {
        val alpineKcal = HealthConnectRecordMapper.estimateCaloriesKcal(
            mode = SkiMode.ALPINE,
            activeSkiDurationMs = 3_600_000L, // 1h active
            totalSessionDurationMs = 7_200_000L, // 2h total (1h lift/rest)
            bodyWeightKg = 75.0
        )
        val tourKcal = HealthConnectRecordMapper.estimateCaloriesKcal(
            mode = SkiMode.SKITOUR,
            activeSkiDurationMs = 3_600_000L,
            totalSessionDurationMs = 7_200_000L,
            bodyWeightKg = 75.0
        )

        // Alpine: 6.8 * 75 * 1 + 1.8 * 75 * 1 = 510 + 135 = 645 kcal
        assertEquals(645.0, alpineKcal, 1e-4)
        // SkiTour: 8.5 * 75 * 1 + 1.8 * 75 * 1 = 637.5 + 135 = 772.5 kcal
        assertEquals(772.5, tourKcal, 1e-4)
        assertTrue(tourKcal > alpineKcal)

        // Fallback when skiDurationMs is 0 still produces valid positive calories
        val fallbackKcal = HealthConnectRecordMapper.estimateCaloriesKcal(
            mode = SkiMode.ALPINE,
            activeSkiDurationMs = 0L,
            totalSessionDurationMs = 3_600_000L,
            bodyWeightKg = 80.0
        )
        assertEquals(400.0, fallbackKcal, 1e-4)
    }

    @Test
    fun `filters physiological HR samples within interval and deduplicates timestamps`() {
        val start = 1_700_000_000_000L
        val end = start + 60_000L
        val points = listOf(
            trackPoint(start - 5_000L, 120), // before start -> excluded
            trackPoint(start + 1_000L, 20),  // too low (<30) -> excluded
            trackPoint(start + 2_000L, 260), // too high (>240) -> excluded
            trackPoint(start + 3_000L, null), // null -> excluded
            trackPoint(start + 10_000L, 145),
            trackPoint(start + 10_000L, 148), // duplicate timestamp -> keep latest
            trackPoint(start + 5_000L, 132),  // out of order -> sorted ascending
            trackPoint(end + 1_000L, 150)     // after end -> excluded
        )

        val payload = HealthConnectRecordMapper.map(
            session = baseSession(startMs = start, endMs = end),
            trackPoints = points
        )

        assertEquals(2, payload.heartRateSamples.size)
        assertEquals(HealthHeartRateSample(start + 5_000L, 132), payload.heartRateSamples[0])
        assertEquals(HealthHeartRateSample(start + 10_000L, 148), payload.heartRateSamples[1])
    }

    @Test
    fun `enforces strictly positive time intervals and honors trim bounds`() {
        val start = 1_700_000_000_000L
        // Corrupt session where endTime <= startTime
        val inverted = baseSession(startMs = start, endMs = start - 5_000L)
        val payloadInverted = HealthConnectRecordMapper.map(inverted, emptyList())
        assertTrue(payloadInverted.endTimeEpochMs > payloadInverted.startTimeEpochMs)

        // Trimmed session uses trimStartTimeMs..trimEndTimeMs
        val trimmed = baseSession(startMs = start, endMs = start + 100_000L).copy(
            trimStartTimeMs = start + 10_000L,
            trimEndTimeMs = start + 80_000L
        )
        val payloadTrimmed = HealthConnectRecordMapper.map(trimmed, emptyList())
        assertEquals(start + 10_000L, payloadTrimmed.startTimeEpochMs)
        assertEquals(start + 80_000L, payloadTrimmed.endTimeEpochMs)
    }
}
