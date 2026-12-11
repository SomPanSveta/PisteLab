package app.pistelab.android.domain.engine

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.data.repository.DataStoreGearRepository
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.SkiMapTrackBuilder
import java.io.File
import java.nio.file.Path
import java.util.Locale
import kotlin.math.tan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class Milestone7AnalyticsTest {

    @Test
    fun `PisteLeaderboardCalculator ranks comparable runs on same osmFeatureId and excludes partial mid-piste stops`() {
        val pisteId = "way/11223344"

        val fastPr = buildSkiSegment(
            id = "run-pr",
            sessionId = "s1",
            osmFeatureId = pisteId,
            durationMs = 112_000L,
            dropMeters = 510.0,
            distanceMeters = 2_480.0
        )
        val secondPlace = buildSkiSegment(
            id = "run-2nd",
            sessionId = "s2",
            osmFeatureId = pisteId,
            durationMs = 118_400L,
            dropMeters = 505.0,
            distanceMeters = 2_450.0
        )
        val thirdPlace = buildSkiSegment(
            id = "run-3rd",
            sessionId = "s2",
            osmFeatureId = pisteId,
            durationMs = 126_000L,
            dropMeters = 498.0,
            distanceMeters = 2_430.0
        )
        // Partial run that stopped halfway down the piste (55 s, 210 m drop < 75% of 505 m median)
        val shortenedHalfRun = buildSkiSegment(
            id = "run-short",
            sessionId = "s3",
            osmFeatureId = pisteId,
            durationMs = 55_000L,
            dropMeters = 210.0,
            distanceMeters = 1_020.0
        )

        val history = listOf(fastPr, secondPlace, thirdPlace, shortenedHalfRun)

        val evalPr = PisteLeaderboardCalculator.evaluateRun(fastPr, history)
        assertNotNull(evalPr)
        assertTrue(evalPr!!.isPersonalRecord)
        assertEquals(1, evalPr.rank)
        assertEquals(3, evalPr.totalComparableRuns)
        assertEquals(0.0, evalPr.deltaToPrSec, 1e-4)

        val evalSecond = PisteLeaderboardCalculator.evaluateRun(secondPlace, history)
        assertNotNull(evalSecond)
        assertFalse(evalSecond!!.isPersonalRecord)
        assertEquals(2, evalSecond.rank)
        assertEquals(3, evalSecond.totalComparableRuns)
        assertEquals("run-pr", evalSecond.bestSegmentId)
        assertEquals(6.4, evalSecond.deltaToPrSec, 0.05)

        // Shortened partial run must return null so it never claims a fake PR
        val evalShort = PisteLeaderboardCalculator.evaluateRun(shortenedHalfRun, history)
        assertNull(evalShort)
    }

    @Test
    fun `GearServiceCalculator and DataStoreGearRepository enforce 600 km default interval custom interval and service reset`(
        @TempDir tempDir: Path
    ) = runTest {
        assertEquals(600_000.0, SkiGear.DEFAULT_SERVICE_INTERVAL_METERS, 1e-3)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val dsScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            val file = File(tempDir.toFile(), "test_gear.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { file }
            )
            val repo = DataStoreGearRepository(
                dataStore = dataStore,
                json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
            )

            // 1. Add default pair with standard 600 km (600,000 m) service interval
            val raceSkis = repo.addOrUpdateGear(
                id = null,
                name = "Atomic Redster G9",
                category = GearCategory.ALPINE,
                lengthCm = 177,
                serviceIntervalMeters = SkiGear.DEFAULT_SERVICE_INTERVAL_METERS,
                isDefault = true
            )
            assertEquals(600_000.0, raceSkis.serviceIntervalMeters, 1e-3)
            assertTrue(raceSkis.isDefault)

            // 2. Add second pair with user-customized 250 km (250,000 m) service interval
            val tourSkis = repo.addOrUpdateGear(
                id = null,
                name = "Dynafit Blacklight 88",
                category = GearCategory.SKITOUR,
                lengthCm = 172,
                serviceIntervalMeters = 250_000.0,
                isDefault = false
            )
            assertEquals(250_000.0, tourSkis.serviceIntervalMeters, 1e-3)

            val t0 = raceSkis.lastServicedAtEpochMs
            val sessions = listOf(
                SkiSession(
                    id = "day-1",
                    title = "Day 1",
                    startTimeEpochMs = t0 + 10_000L,
                    endTimeEpochMs = t0 + 50_000L,
                    isRecording = false,
                    skiDistanceMeters = 320_000.0,
                    gearId = raceSkis.id
                ),
                SkiSession(
                    id = "day-2",
                    title = "Day 2",
                    startTimeEpochMs = t0 + 100_000L,
                    endTimeEpochMs = t0 + 150_000L,
                    isRecording = false,
                    skiDistanceMeters = 295_000.0,
                    gearId = raceSkis.id
                )
            )

            // 615 km >= 600 km -> service is due!
            val beforeService = GearServiceCalculator.summarizeSingle(raceSkis, sessions)
            assertEquals(615_000.0, beforeService.totalSkiDistanceMeters, 1e-3)
            assertEquals(615_000.0, beforeService.distanceSinceServiceMeters, 1e-3)
            assertTrue(beforeService.isServiceDue)

            // 3. Record wax/edge service at t0 + 200_000L -> since-service resets to 0 km while lifetime stays 615 km
            repo.recordGearServicedNow(raceSkis.id, servicedAtEpochMs = t0 + 200_000L)
            val refreshedRace = repo.getGearList().first { it.id == raceSkis.id }
            val afterService = GearServiceCalculator.summarizeSingle(refreshedRace, sessions)
            assertEquals(615_000.0, afterService.totalSkiDistanceMeters, 1e-3)
            assertEquals(0.0, afterService.distanceSinceServiceMeters, 1e-3)
            assertFalse(afterService.isServiceDue)
            assertFalse(afterService.isServiceSoon)
        } finally {
            dsScope.cancel()
        }
    }

    @Test
    fun `SKITOUR mode detects SKINNING climb merges short breather calibrates 34 deg uphill slope VAM and MapLibre layer`() {
        assertEquals(AvalancheSlopeTier.NORMAL, AvalancheSlopeClassifier.classify(28.5f))
        assertEquals(AvalancheSlopeTier.CAUTION_30_TO_35, AvalancheSlopeClassifier.classify(32.0f))
        assertEquals(AvalancheSlopeTier.CRITICAL_OVER_35, AvalancheSlopeClassifier.classify(37.5f))

        // 600 m climb in 1 hour = 600 m/h (1,969 ft/h)
        val vamMh = AvalancheSlopeClassifier.computeVamMetersPerHour(
            elevationGainMeters = 600.0,
            durationMs = 3_600_000L
        )
        assertEquals(600.0, vamMh, 1e-3)
        assertEquals(
            "600",
            UnitFormatter.formatVam(vamMh, MeasurementSystem.METRIC, Locale.US).numericText
        )
        assertEquals(
            "1,969",
            UnitFormatter.formatVam(vamMh, MeasurementSystem.IMPERIAL, Locale.US).numericText
        )

        // Build synthetic SKITOUR trace:
        // 1) 180 s steady uphill skinning at 0.85 m/s on a 34° avalanche slope
        // 2) 40 s standing breather (< 120 s skinning merge threshold)
        // 3) 140 s continued uphill skinning at 0.85 m/s on 34°
        // 4) 60 s summit transition (skins off)
        // 5) 95 s backcountry ski descent at 11.5 m/s
        val sessionId = "skitour-test"
        val baseTime = 1_765_400_000_000L
        var tMs = baseTime
        var lat = 48.94000
        val lon = 19.59000
        var alt = 1_400.0
        val rawPoints = ArrayList<TrackPoint>()

        fun emitStep(dtSec: Int, horizSpeedMps: Double, slopeDegreesSigned: Double) {
            val grade = tan(Math.toRadians(kotlin.math.abs(slopeDegreesSigned)))
            val sign = if (slopeDegreesSigned >= 0.0) 1.0 else -1.0
            repeat(dtSec) {
                tMs += 1_000L
                lat += horizSpeedMps / 111_194.9266
                alt += sign * horizSpeedMps * grade
                rawPoints.add(
                    TrackPoint(
                        sessionId = sessionId,
                        timestampEpochMs = tMs,
                        latitude = lat,
                        longitude = lon,
                        gpsAltitudeMeters = alt,
                        fusedAltitudeMeters = alt,
                        horizontalAccuracyMeters = 4.0f,
                        speedMps = horizSpeedMps.toFloat(),
                        bearingDeg = 0f,
                        pressureHpa = GeoMath.standardAltitudeToPressureHpa(alt).toFloat(),
                        verticalSpeedMps = 0f,
                        slopeDeg = 0f
                    )
                )
            }
        }

        emitStep(dtSec = 180, horizSpeedMps = 0.85, slopeDegreesSigned = +34.0)
        emitStep(dtSec = 40, horizSpeedMps = 0.0, slopeDegreesSigned = 0.0)
        emitStep(dtSec = 140, horizSpeedMps = 0.85, slopeDegreesSigned = +34.0)
        emitStep(dtSec = 65, horizSpeedMps = 0.0, slopeDegreesSigned = 0.0)
        emitStep(dtSec = 95, horizSpeedMps = 11.5, slopeDegreesSigned = -22.0)

        val filtered = ElevationFilter().filterAll(rawPoints)
        // Extended 16s uphill skinning baseline must calibrate the ~34 deg climb slope accurately
        val steadySkinningSample = filtered[100]
        assertEquals(34.0f, steadySkinningSample.slopeDeg, 1.0f)

        val analysis = SegmentationEngine().analyze(
            points = filtered,
            sessionId = sessionId,
            mode = SkiMode.SKITOUR
        )

        val skinSegments = analysis.segments.filter { it.type == SegmentType.SKINNING }
        val skiRuns = analysis.segments.filter { it.type == SegmentType.SKIING && it.runNumber != null }

        // The 40 s breather between the two climbs must merge into 1 continuous SKINNING segment
        assertEquals(1, skinSegments.size)
        assertTrue(skinSegments.first().pausedDurationMs >= 30_000L)
        assertEquals(1, skiRuns.size)

        val aggregated = MetricsCalculator().aggregateSession(
            baseSession = SkiSession(
                id = sessionId,
                title = "Chopok Skialp",
                mode = SkiMode.SKITOUR,
                startTimeEpochMs = filtered.first().timestampEpochMs,
                endTimeEpochMs = filtered.last().timestampEpochMs,
                isRecording = false
            ),
            points = analysis.classifiedPoints,
            segments = analysis.segments,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )

        assertTrue(aggregated.totalAscentMeters > 165.0)
        assertTrue(aggregated.totalDescentMeters > 380.0)
        assertEquals(1, aggregated.runCount)

        // MapLibre layer builder must populate the green dashed skinningCollection
        val mapLayers = SkiMapTrackBuilder.build(
            allPoints = analysis.classifiedPoints,
            segments = analysis.segments,
            referenceMaxSpeedMps = aggregated.maxSpeedMps
        )
        assertFalse(mapLayers.skinningCollection.features().isNullOrEmpty())
        assertFalse(mapLayers.activeSkiCollection.features().isNullOrEmpty())
    }

    private fun buildSkiSegment(
        id: String,
        sessionId: String,
        osmFeatureId: String,
        durationMs: Long,
        dropMeters: Double,
        distanceMeters: Double
    ): SessionSegment = SessionSegment(
        id = id,
        sessionId = sessionId,
        orderIndex = 1,
        runNumber = 1,
        type = SegmentType.SKIING,
        startTimeEpochMs = 1_765_000_000_000L,
        endTimeEpochMs = 1_765_000_000_000L + durationMs,
        pausedDurationMs = 0L,
        distanceMeters = distanceMeters,
        startAltitudeMeters = 2_000.0,
        endAltitudeMeters = 2_000.0 - dropMeters,
        elevationGainMeters = 0.0,
        elevationLossMeters = dropMeters,
        maxSpeedMps = 18.5f,
        avgSpeedMps = (distanceMeters / (durationMs / 1_000.0)).toFloat(),
        maxSlopeDeg = 24.0f,
        avgSlopeDeg = 14.0f,
        osmFeatureId = osmFeatureId,
        featureName = "1a Pretekárska",
        pisteDifficulty = "advanced"
    )
}
