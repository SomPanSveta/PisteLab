package app.pistelab.android.domain.engine

import androidx.health.connect.client.records.ExerciseSessionRecord
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.data.remote.strava.StravaUploadManager
import app.pistelab.android.domain.export.FitGenerator
import app.pistelab.android.domain.export.FitParser
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.export.GpxParser
import app.pistelab.android.domain.export.SeasonBackupMapper
import app.pistelab.android.domain.export.UserPreferencesBackupDto
import app.pistelab.android.domain.health.HealthConnectRecordMapper
import app.pistelab.android.domain.health.HealthExerciseKind
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkiModeSegmentationAndMetricsTest {

    private val segmentationEngine = SegmentationEngine()
    private val metricsCalculator = MetricsCalculator()
    private val trimProcessor = TrimProcessor(
        segmentationEngine = segmentationEngine,
        metricsCalculator = metricsCalculator
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `SkiMode exposes exact pure-domain capability flags for all 6 disciplines`() {
        assertEquals(6, SkiMode.entries.size)

        for (liftServed in listOf(SkiMode.ALPINE, SkiMode.SNOWBOARD, SkiMode.TELEMARK)) {
            assertTrue(liftServed.isLiftServed, "$liftServed should be lift-served")
            assertFalse(liftServed.hasHumanPoweredAscent, "$liftServed should not be human-powered ascent")
            assertFalse(liftServed.isContinuousEndurance, "$liftServed should not be continuous endurance")
            assertFalse(liftServed.usesDirectionalHysteresis, "$liftServed should use Mode A vertical drop")
        }

        assertFalse(SkiMode.SKITOUR.isLiftServed)
        assertTrue(SkiMode.SKITOUR.hasHumanPoweredAscent)
        assertFalse(SkiMode.SKITOUR.isContinuousEndurance)
        assertTrue(SkiMode.SKITOUR.usesDirectionalHysteresis)

        for (endurance in listOf(SkiMode.CROSS_COUNTRY, SkiMode.SNOWSHOE)) {
            assertFalse(endurance.isLiftServed, "$endurance should not be lift-served")
            assertTrue(endurance.hasHumanPoweredAscent, "$endurance should track human-powered ascent")
            assertTrue(endurance.isContinuousEndurance, "$endurance should be continuous endurance")
            assertTrue(endurance.usesDirectionalHysteresis, "$endurance should use Mode B hysteresis")
        }

        // Round-trip dbValue parsing & fallback
        SkiMode.entries.forEach { mode ->
            assertEquals(mode, SkiMode.fromDbValue(mode.dbValue))
            assertEquals(mode, SkiMode.fromDbValue(mode.dbValue.lowercase()))
        }
        assertEquals(SkiMode.ALPINE, SkiMode.fromDbValue("UNKNOWN_FUTURE_MODE"))
    }

    @Test
    fun `GearCategory decodes all 8 categories and falls back cleanly on unknown values`() {
        assertEquals(8, GearCategory.entries.size)
        for (cat in GearCategory.entries) {
            val gear = SkiGear(id = "g-${cat.name}", name = "Test ${cat.name}", category = cat)
            val encoded = json.encodeToString(gear)
            val decoded = json.decodeFromString<SkiGear>(encoded)
            assertEquals(cat, decoded.category)
        }

        val unknownJson = """{"id":"legacy-1","name":"Future Skis","category":"MONOSKI_99"}"""
        val decodedFallback = json.decodeFromString<SkiGear>(unknownJson)
        assertEquals(GearCategory.ALL_MOUNTAIN, decodedFallback.category)
    }

    @Test
    fun `Snowboard and Telemark keep lift-served segmentation and Mode A vertical drop`() {
        for (mode in listOf(SkiMode.SNOWBOARD, SkiMode.TELEMARK)) {
            val gen = SyntheticSkiDayGenerator(
                sessionId = "sess-${mode.dbValue}",
                startAltitudeMeters = 1_200.0
            )
                .appendQueue(durationSec = 45)
                .appendLift(durationSec = 240, elevationGainMeters = 420.0)
                .appendSkiRun(activeDurationSec = 100, elevationLossMeters = 420.0, cruiseHorizSpeedMps = 13.0)
                .appendStandstill(durationSec = 30)

            val points = gen.buildFilteredPoints()
            val base = gen.createBaseSession("Test ${mode.dbValue}").copy(mode = mode)
            val processed = trimProcessor.processSession(base, points, recomputeElevationFusion = false)

            val skiSegs = processed.segments.filter { it.type == SegmentType.SKIING && it.runNumber != null }
            val liftSegs = processed.segments.filter { it.type == SegmentType.LIFT }
            val queueSegs = processed.segments.filter { it.type == SegmentType.QUEUE }

            assertEquals(1, skiSegs.size, "$mode should detect 1 valid downhill run")
            assertEquals(1, liftSegs.size, "$mode should detect 1 lift ride")
            assertEquals(1, queueSegs.size, "$mode should detect 1 lift queue")
            assertEquals(0.0, skiSegs.first().elevationGainMeters, 0.01, "$mode must use Mode A (0 false climb)")
            assertTrue(
                processed.session.totalDescentMeters in 390.0..450.0,
                "$mode expected ~420 m drop, got ${processed.session.totalDescentMeters}"
            )
        }
    }

    @Test
    fun `Cross-Country flat Nordic loop counts cleanly with zero drop and no false lift or queue`() {
        val points = buildFlatNordicLoopPoints(
            sessionId = "xc-flat-loop",
            durationSec = 240,
            speedMps = 3.2,
            altitudeMeters = 1_350.0
        )
        val filtered = ElevationFilter().filterAll(points)
        val base = SkiSession(
            id = "xc-flat-loop",
            title = "Štrbské Pleso Nordic Loop",
            mode = SkiMode.CROSS_COUNTRY,
            startTimeEpochMs = filtered.first().timestampEpochMs,
            endTimeEpochMs = filtered.last().timestampEpochMs,
            isRecording = false
        )

        val processed = trimProcessor.processSession(base, filtered, recomputeElevationFusion = false)
        val segments = processed.segments

        assertTrue(segments.none { it.type == SegmentType.LIFT }, "XC must not create false LIFT segments")
        assertTrue(segments.none { it.type == SegmentType.QUEUE }, "XC must not create false QUEUE segments")
        val skiSegs = segments.filter { it.type == SegmentType.SKIING }
        assertTrue(skiSegs.isNotEmpty(), "Flat Nordic loop (>= 100 m) must produce active SKIING segment")
        assertTrue(
            processed.session.skiDistanceMeters in 650.0..850.0,
            "Expected ~768 m active XC distance, got ${processed.session.skiDistanceMeters}"
        )
        assertTrue(
            processed.session.skiDurationMs >= 200_000L,
            "Expected >= 200 s active XC duration, got ${processed.session.skiDurationMs}"
        )
        assertEquals(0.0, processed.session.liftDistanceMeters, 0.01)
        assertEquals(0L, processed.session.liftDurationMs)
        assertTrue(processed.session.avgSkiSpeedMps > 2.5f)
    }

    @Test
    fun `Snowshoe sustained climb and flat trail classify as active SKINNING and SKIING without false lifts`() {
        val points = buildSnowshoeClimbAndFlatPoints(
            sessionId = "snowshoe-hike",
            climbDurationSec = 180,
            climbHorizSpeedMps = 0.72,
            climbVertSpeedMps = 0.14,
            flatDurationSec = 200,
            flatHorizSpeedMps = 0.65,
            restDurationSec = 40
        )
        val filtered = ElevationFilter().filterAll(points)
        val base = SkiSession(
            id = "snowshoe-hike",
            title = "Snowshoe Ridge Trail",
            mode = SkiMode.SNOWSHOE,
            startTimeEpochMs = filtered.first().timestampEpochMs,
            endTimeEpochMs = filtered.last().timestampEpochMs,
            isRecording = false
        )

        val processed = trimProcessor.processSession(base, filtered, recomputeElevationFusion = false)
        val segments = processed.segments

        assertTrue(segments.none { it.type == SegmentType.LIFT }, "Snowshoe must suppress LIFT detections")
        assertTrue(segments.none { it.type == SegmentType.QUEUE }, "Snowshoe must suppress QUEUE detections")
        assertTrue(
            segments.any { it.type == SegmentType.SKINNING },
            "Sustained snowshoe climb (vSpeed >= 0.07 m/s) should classify as SKINNING; got ${segments.map { it.type }}"
        )
        assertTrue(
            segments.any { it.type == SegmentType.SKIING },
            "Flat snowshoe travel (>= 0.45 m/s, >= 100 m) should classify as active SKIING; got ${segments.map { it.type }}"
        )
        assertEquals(0.0, processed.session.liftDistanceMeters, 0.01)
        assertEquals(0L, processed.session.liftDurationMs)
        assertTrue(
            processed.session.skiDistanceMeters >= 200.0,
            "Active snowshoe distance should include both climb and flat segments, got ${processed.session.skiDistanceMeters}"
        )
        assertTrue(
            processed.session.totalAscentMeters >= 18.0,
            "Snowshoe climb ascent should be captured, got ${processed.session.totalAscentMeters}"
        )
    }

    @Test
    fun `GPX generator and parser round-trip all 6 disciplines losslessly`() {
        val gpxGenerator = GpxGenerator()
        val gpxParser = GpxParser()
        val samplePoints = buildFlatNordicLoopPoints("gpx-rt", durationSec = 40, speedMps = 3.0, altitudeMeters = 1_100.0)

        val expectedStravaTypes = mapOf(
            SkiMode.ALPINE to "2",
            SkiMode.SNOWBOARD to "Snowboard",
            SkiMode.TELEMARK to "2",
            SkiMode.SKITOUR to "3",
            SkiMode.CROSS_COUNTRY to "NordicSki",
            SkiMode.SNOWSHOE to "Snowshoe"
        )

        for (mode in SkiMode.entries) {
            val session = SkiSession(
                id = "gpx-${mode.dbValue}",
                title = "Neutral Track Name",
                mode = mode,
                startTimeEpochMs = samplePoints.first().timestampEpochMs,
                endTimeEpochMs = samplePoints.last().timestampEpochMs,
                isRecording = false
            )
            val doc = gpxGenerator.generate(
                session = session,
                points = samplePoints,
                segments = emptyList(),
                mode = GpxExportMode.FULL_DAY
            )
            assertTrue(
                doc.xmlContent.contains("<type>${expectedStravaTypes[mode]}</type>"),
                "Expected Strava <type> for $mode in GPX"
            )
            assertTrue(
                doc.xmlContent.contains("<pistelab:mode>${mode.dbValue}</pistelab:mode>"),
                "Expected <pistelab:mode> for $mode in GPX"
            )

            val parsed = gpxParser.parseXml(doc.xmlContent, targetSessionId = "parsed-${mode.dbValue}")
            assertEquals(mode, parsed.detectedMode, "GPX round-trip must preserve exact discipline $mode")
        }
    }

    @Test
    fun `FIT generator and parser round-trip sport and sub_sport for winter disciplines`() {
        val fitGenerator = FitGenerator()
        val fitParser = FitParser()
        val samplePoints = buildFlatNordicLoopPoints("fit-rt", durationSec = 40, speedMps = 3.0, altitudeMeters = 1_100.0)

        val expectations = listOf(
            SkiMode.ALPINE to SkiMode.ALPINE,
            SkiMode.SNOWBOARD to SkiMode.SNOWBOARD,
            SkiMode.SKITOUR to SkiMode.SKITOUR,
            SkiMode.CROSS_COUNTRY to SkiMode.CROSS_COUNTRY,
            SkiMode.SNOWSHOE to SkiMode.SNOWSHOE,
            SkiMode.TELEMARK to SkiMode.ALPINE // FIT spec maps Telemark to alpine_skiing (13, 0)
        )

        for ((inputMode, expectedParsedMode) in expectations) {
            val session = SkiSession(
                id = "fit-${inputMode.dbValue}",
                title = "FIT Test ${inputMode.dbValue}",
                mode = inputMode,
                startTimeEpochMs = samplePoints.first().timestampEpochMs,
                endTimeEpochMs = samplePoints.last().timestampEpochMs,
                isRecording = false
            )
            val fitDoc = fitGenerator.generate(
                session = session,
                points = samplePoints,
                segments = emptyList(),
                mode = GpxExportMode.FULL_DAY
            )
            val parsed = fitParser.parseBytes(fitDoc.bytes, targetSessionId = "fit-parsed-${inputMode.dbValue}")
            assertEquals(expectedParsedMode, parsed.detectedMode, "FIT round-trip mismatch for $inputMode")
        }

        // Verify exact Garmin FIT sport/sub_sport enum numbers
        assertEquals(13 to 0, FitGenerator.fitSportCodesFor(SkiMode.ALPINE))
        assertEquals(14 to 0, FitGenerator.fitSportCodesFor(SkiMode.SNOWBOARD))
        assertEquals(13 to 0, FitGenerator.fitSportCodesFor(SkiMode.TELEMARK))
        assertEquals(13 to 37, FitGenerator.fitSportCodesFor(SkiMode.SKITOUR))
        assertEquals(12 to 0, FitGenerator.fitSportCodesFor(SkiMode.CROSS_COUNTRY))
        assertEquals(35 to 0, FitGenerator.fitSportCodesFor(SkiMode.SNOWSHOE))
    }

    @Test
    fun `Strava sport_type mapping covers all 6 winter disciplines`() {
        assertEquals("AlpineSki", StravaUploadManager.stravaSportTypeFor(SkiMode.ALPINE))
        assertEquals("Snowboard", StravaUploadManager.stravaSportTypeFor(SkiMode.SNOWBOARD))
        assertEquals("AlpineSki", StravaUploadManager.stravaSportTypeFor(SkiMode.TELEMARK))
        assertEquals("BackcountrySki", StravaUploadManager.stravaSportTypeFor(SkiMode.SKITOUR))
        assertEquals("NordicSki", StravaUploadManager.stravaSportTypeFor(SkiMode.CROSS_COUNTRY))
        assertEquals("Snowshoe", StravaUploadManager.stravaSportTypeFor(SkiMode.SNOWSHOE))
    }

    @Test
    fun `HealthConnect mapper and SDK exercise types support all 6 disciplines with realistic METs`() {
        val startMs = 1_765_353_600_000L
        val endMs = startMs + 3_600_000L // 1 hour

        val expectedKinds = mapOf(
            SkiMode.ALPINE to HealthExerciseKind.ALPINE_SKIING,
            SkiMode.SNOWBOARD to HealthExerciseKind.SNOWBOARDING,
            SkiMode.TELEMARK to HealthExerciseKind.TELEMARK_SKIING,
            SkiMode.SKITOUR to HealthExerciseKind.SKI_TOURING,
            SkiMode.CROSS_COUNTRY to HealthExerciseKind.CROSS_COUNTRY_SKIING,
            SkiMode.SNOWSHOE to HealthExerciseKind.SNOWSHOEING
        )

        val expectedSdkTypes = mapOf(
            HealthExerciseKind.ALPINE_SKIING to ExerciseSessionRecord.EXERCISE_TYPE_SKIING,
            HealthExerciseKind.SNOWBOARDING to ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING,
            HealthExerciseKind.TELEMARK_SKIING to ExerciseSessionRecord.EXERCISE_TYPE_SKIING,
            HealthExerciseKind.SKI_TOURING to ExerciseSessionRecord.EXERCISE_TYPE_SKIING,
            HealthExerciseKind.CROSS_COUNTRY_SKIING to ExerciseSessionRecord.EXERCISE_TYPE_SKIING,
            HealthExerciseKind.SNOWSHOEING to ExerciseSessionRecord.EXERCISE_TYPE_SNOWSHOEING
        )

        val caloriesByMode = mutableMapOf<SkiMode, Double>()
        for (mode in SkiMode.entries) {
            val session = SkiSession(
                id = "hc-${mode.dbValue}",
                title = "",
                mode = mode,
                startTimeEpochMs = startMs,
                endTimeEpochMs = endMs,
                isRecording = false,
                skiDistanceMeters = 10_000.0,
                skiDurationMs = 3_600_000L,
                totalAscentMeters = 600.0,
                totalDescentMeters = 1_500.0
            )
            val payload = HealthConnectRecordMapper.map(session, emptyList(), bodyWeightKg = 75.0)
            val expectedKind = expectedKinds.getValue(mode)
            assertEquals(expectedKind, payload.exerciseKind)
            assertEquals(expectedSdkTypes.getValue(expectedKind), HealthConnectManager.exerciseTypeFor(payload.exerciseKind))
            if (mode.hasHumanPoweredAscent) {
                assertEquals(600.0, payload.elevationGainedMeters, 0.01)
            } else {
                assertEquals(1_500.0, payload.elevationGainedMeters, 0.01)
            }
            caloriesByMode[mode] = payload.estimatedTotalCaloriesKcal
        }

        // Cross-Country (9.0 MET) > SkiTour (8.5 MET) > Snowshoe (7.5 MET) > Telemark (7.2 MET) > Alpine (6.8 MET) > Snowboard (6.0 MET)
        assertTrue(caloriesByMode.getValue(SkiMode.CROSS_COUNTRY) > caloriesByMode.getValue(SkiMode.SKITOUR))
        assertTrue(caloriesByMode.getValue(SkiMode.SKITOUR) > caloriesByMode.getValue(SkiMode.SNOWSHOE))
        assertTrue(caloriesByMode.getValue(SkiMode.SNOWSHOE) > caloriesByMode.getValue(SkiMode.TELEMARK))
        assertTrue(caloriesByMode.getValue(SkiMode.TELEMARK) > caloriesByMode.getValue(SkiMode.ALPINE))
        assertTrue(caloriesByMode.getValue(SkiMode.ALPINE) > caloriesByMode.getValue(SkiMode.SNOWBOARD))
    }

    @Test
    fun `SessionMerger resolves combined mode via generic weighted vote across all disciplines`() {
        val baseTime = 1_765_400_000_000L
        val smallAlpinePts = buildFlatNordicLoopPoints("m1", durationSec = 20, speedMps = 3.0, altitudeMeters = 1_000.0, startEpochMs = baseTime)
        val largerSnowboardPts = buildFlatNordicLoopPoints("m2", durationSec = 60, speedMps = 3.0, altitudeMeters = 1_000.0, startEpochMs = baseTime + 120_000L)

        val s1 = SkiSession(
            id = "m1",
            title = "Warmup",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = smallAlpinePts.first().timestampEpochMs,
            endTimeEpochMs = smallAlpinePts.last().timestampEpochMs,
            isRecording = false
        )
        val s2 = SkiSession(
            id = "m2",
            title = "Main Snowboard",
            mode = SkiMode.SNOWBOARD,
            startTimeEpochMs = largerSnowboardPts.first().timestampEpochMs,
            endTimeEpochMs = largerSnowboardPts.last().timestampEpochMs,
            isRecording = false
        )

        val merged = SessionMerger().merge(
            fragments = listOf(
                SessionMerger.FragmentInput(s1, smallAlpinePts),
                SessionMerger.FragmentInput(s2, largerSnowboardPts)
            ),
            mergedSessionId = "merged-sb",
            recomputeElevationFusion = false
        )
        assertEquals(SkiMode.SNOWBOARD, merged.mergedSession.mode)
    }

    @Test
    fun `SeasonStatsCalculator computes per-discipline breakdown sorted by session count and distance`() {
        val dec2026 = 1_797_321_600_000L // Dec 2026 -> 2026/27 season
        val sessions = listOf(
            SkiSession(
                id = "a1", title = "Alpine 1", mode = SkiMode.ALPINE,
                startTimeEpochMs = dec2026, endTimeEpochMs = dec2026 + 3_600_000L, isRecording = false,
                skiDistanceMeters = 22_000.0, totalDescentMeters = 4_500.0, totalAscentMeters = 4_500.0, maxSpeedMps = 22.0f
            ),
            SkiSession(
                id = "a2", title = "Alpine 2", mode = SkiMode.ALPINE,
                startTimeEpochMs = dec2026 + 86_400_000L, endTimeEpochMs = dec2026 + 90_000_000L, isRecording = false,
                skiDistanceMeters = 18_000.0, totalDescentMeters = 3_500.0, totalAscentMeters = 3_500.0, maxSpeedMps = 24.5f
            ),
            SkiSession(
                id = "xc1", title = "Nordic 1", mode = SkiMode.CROSS_COUNTRY,
                startTimeEpochMs = dec2026 + 172_800_000L, endTimeEpochMs = dec2026 + 176_400_000L, isRecording = false,
                skiDistanceMeters = 14_000.0, totalDescentMeters = 250.0, totalAscentMeters = 260.0, maxSpeedMps = 9.2f
            ),
            SkiSession(
                id = "ss1", title = "Snowshoe 1", mode = SkiMode.SNOWSHOE,
                startTimeEpochMs = dec2026 + 259_200_000L, endTimeEpochMs = dec2026 + 262_800_000L, isRecording = false,
                skiDistanceMeters = 6_500.0, totalDescentMeters = 420.0, totalAscentMeters = 420.0, maxSpeedMps = 2.1f
            )
        )

        val summary = SeasonStatsCalculator.summarize(sessions, season = null)
        assertEquals(3, summary.disciplineBreakdown.size)

        val alpine = summary.disciplineBreakdown[0]
        assertEquals(SkiMode.ALPINE, alpine.mode)
        assertEquals(2, alpine.sessionCount)
        assertEquals(40_000.0, alpine.cleanDistanceMeters, 0.01)
        assertEquals(8_000.0, alpine.verticalDropMeters, 0.01)
        assertEquals(8_000.0, alpine.totalAscentMeters, 0.01)
        assertEquals(24.5f, alpine.maxSpeedMps, 0.001f)

        val xc = summary.disciplineBreakdown[1]
        assertEquals(SkiMode.CROSS_COUNTRY, xc.mode)
        assertEquals(1, xc.sessionCount)
        assertEquals(14_000.0, xc.cleanDistanceMeters, 0.01)
        assertEquals(260.0, xc.totalAscentMeters, 0.01)

        val snowshoe = summary.disciplineBreakdown[2]
        assertEquals(SkiMode.SNOWSHOE, snowshoe.mode)
        assertEquals(1, snowshoe.sessionCount)
        assertEquals(6_500.0, snowshoe.cleanDistanceMeters, 0.01)
        assertEquals(420.0, snowshoe.totalAscentMeters, 0.01)
    }

    @Test
    fun `SeasonBackupSchema preserves defaultSkiMode and defaults cleanly when omitted`() {
        val prefs = UserPreferences(defaultSkiMode = SkiMode.TELEMARK)
        val dto = SeasonBackupMapper.toDto(prefs)
        assertEquals("TELEMARK", dto.defaultSkiMode)
        val encoded = json.encodeToString(dto)
        val decoded = json.decodeFromString<UserPreferencesBackupDto>(encoded)
        assertEquals(SkiMode.TELEMARK, SeasonBackupMapper.toDomain(decoded).defaultSkiMode)

        // Legacy backup JSON without defaultSkiMode field
        val legacyJson = """{"measurementSystem":"METRIC","ttsEnabled":true}"""
        val legacyDto = json.decodeFromString<UserPreferencesBackupDto>(legacyJson)
        assertEquals(SkiMode.ALPINE, SeasonBackupMapper.toDomain(legacyDto).defaultSkiMode)
    }

    private fun buildFlatNordicLoopPoints(
        sessionId: String,
        durationSec: Int,
        speedMps: Double,
        altitudeMeters: Double,
        startEpochMs: Long = 1_765_353_600_000L
    ): List<TrackPoint> {
        val centerLat = 49.1200
        val centerLon = 20.0600
        val radiusMeters = (durationSec * speedMps) / (2.0 * PI)
        val metersPerDegLat = 111_194.9266
        val metersPerDegLon = metersPerDegLat * cos(Math.toRadians(centerLat))
        val airTempK = -2.0 + GeoMath.CELSIUS_TO_KELVIN_OFFSET
        val pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(altitudeMeters, airTempK).toFloat()

        return (0..durationSec).map { sec ->
            val theta = (sec.toDouble() / durationSec.toDouble()) * 2.0 * PI
            val dNorth = radiusMeters * sin(theta)
            val dEast = radiusMeters * cos(theta)
            val lat = centerLat + dNorth / metersPerDegLat
            val lon = centerLon + dEast / metersPerDegLon
            TrackPoint(
                id = sec.toLong() + 1L,
                sessionId = sessionId,
                timestampEpochMs = startEpochMs + sec * 1_000L,
                latitude = lat,
                longitude = lon,
                gpsAltitudeMeters = altitudeMeters,
                fusedAltitudeMeters = altitudeMeters,
                horizontalAccuracyMeters = 4.0f,
                speedMps = speedMps.toFloat(),
                bearingDeg = ((Math.toDegrees(theta) + 90.0) % 360.0).toFloat(),
                pressureHpa = pressureHpa,
                verticalSpeedMps = 0f,
                slopeDeg = 0f,
                hasDopplerSpeed = true
            )
        }
    }

    private fun buildSnowshoeClimbAndFlatPoints(
        sessionId: String,
        climbDurationSec: Int,
        climbHorizSpeedMps: Double,
        climbVertSpeedMps: Double,
        flatDurationSec: Int,
        flatHorizSpeedMps: Double,
        restDurationSec: Int,
        startEpochMs: Long = 1_765_360_000_000L
    ): List<TrackPoint> {
        val out = ArrayList<TrackPoint>(climbDurationSec + flatDurationSec + restDurationSec + 1)
        var lat = 48.9500
        val lon = 19.6000
        var alt = 1_100.0
        var ts = startEpochMs
        val metersPerDegLat = 111_194.9266
        val airTempK = -4.0 + GeoMath.CELSIUS_TO_KELVIN_OFFSET
        var id = 1L

        fun emit(hSpeed: Double, vSpeed: Double) {
            val pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(alt, airTempK).toFloat()
            out.add(
                TrackPoint(
                    id = id++,
                    sessionId = sessionId,
                    timestampEpochMs = ts,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 4.0f,
                    speedMps = hSpeed.toFloat(),
                    bearingDeg = 0f,
                    pressureHpa = pressureHpa,
                    verticalSpeedMps = vSpeed.toFloat(),
                    slopeDeg = 0f,
                    hasDopplerSpeed = true
                )
            )
        }

        emit(climbHorizSpeedMps, climbVertSpeedMps)
        repeat(climbDurationSec) {
            ts += 1_000L
            lat += climbHorizSpeedMps / metersPerDegLat
            alt += climbVertSpeedMps
            emit(climbHorizSpeedMps, climbVertSpeedMps)
        }
        repeat(flatDurationSec) {
            ts += 1_000L
            lat += flatHorizSpeedMps / metersPerDegLat
            emit(flatHorizSpeedMps, 0.0)
        }
        repeat(restDurationSec) {
            ts += 1_000L
            emit(0.0, 0.0)
        }
        return out
    }
}
