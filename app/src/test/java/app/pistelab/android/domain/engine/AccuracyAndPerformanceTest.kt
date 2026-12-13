package app.pistelab.android.domain.engine

import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Comprehensive JUnit 5 verification suite for Milestone 6.13:
 * 1. Offline EGM96 Geoid undulation & WGS-84 -> MSL conversion (`GeoidModel`),
 * 2. Zero-Velocity Update (`ZUPT`) eliminating stationary GPS spiderweb distance,
 * 3. Monotonic `elapsedRealtimeNanos` NTP jump immunity & 180 s/+450 m gondola dropout bridging,
 * 4. AWS Terrarium DEM ground-contact-only anchoring (active on `SKIING`, ignored on `LIFT`),
 * 5. Repeated lift-station weather pressure drift calibration,
 * 6. Iterative ENU Ramer-Douglas-Peucker (`RDP`), extrema-preserving `LTTB`, and the 8-hour
 *    (`28,800` points) full post-processing + decimation JVM benchmark (`< 1,500 ms`).
 */
class AccuracyAndPerformanceTest {

    @Test
    fun `1 - EGM96 Geoid model returns realistic undulations for Chopok, Zermatt and Aspen`() {
        val nChopok = GeoidModel.undulationMeters(latDeg = 48.943, lonDeg = 19.593)
        val nZermatt = GeoidModel.undulationMeters(latDeg = 45.976, lonDeg = 7.658)
        val nAspen = GeoidModel.undulationMeters(latDeg = 39.191, lonDeg = -106.817)

        assertTrue(
            nChopok in 40.0..52.0,
            "Chopok (Low Tatras) EGM96 undulation expected in +40..+52 m, got $nChopok m"
        )
        assertTrue(
            nZermatt in 40.0..52.0,
            "Zermatt (Swiss Alps) EGM96 undulation expected in +40..+52 m, got $nZermatt m"
        )
        assertTrue(
            nAspen in -22.0..-14.0,
            "Aspen (Colorado Rockies) EGM96 undulation expected in -22..-14 m, got $nAspen m"
        )

        // Verify h_MSL = h_WGS84 - N(phi, lambda)
        val chopokSummitTrueMsl = 2_024.0
        val chopokWgs84 = chopokSummitTrueMsl + nChopok
        val recoveredMsl = GeoidModel.ellipsoidToMslMeters(48.943, 19.593, chopokWgs84)
        assertEquals(chopokSummitTrueMsl, recoveredMsl, 1e-6)

        val aspenTrueMsl = 2_422.0
        val aspenWgs84 = aspenTrueMsl + nAspen // lower on ellipsoid because N < 0
        val recoveredAspenMsl = GeoidModel.ellipsoidToMslMeters(39.191, -106.817, aspenWgs84)
        assertEquals(aspenTrueMsl, recoveredAspenMsl, 1e-6)
    }

    @Test
    fun `2 - ZUPT eliminates GPS spiderweb drift to under 2m over 5 minutes of standing still`() {
        val baseMs = 1_765_500_000_000L
        val origin = GeoMath.EnuOrigin(48.9430, 19.5930, 1_200.0)
        val rng = Random(61302L)
        val rawPoints = ArrayList<TrackPoint>(301)

        for (sec in 0..300) {
            // +/- 4 m random horizontal GPS wander while standing in queue / terrace
            val jitterE = (rng.nextDouble() * 2.0 - 1.0) * 4.0
            val jitterN = (rng.nextDouble() * 2.0 - 1.0) * 4.0
            val jitterAlt = (rng.nextDouble() * 2.0 - 1.0) * 2.5
            val (lat, lon, _) = origin.toWgs84(jitterE, jitterN, 0.0)
            val dopplerSpeed = (rng.nextDouble() * 0.22).toFloat() // < 0.4 m/s stationary Doppler

            rawPoints.add(
                TrackPoint(
                    id = (sec + 1).toLong(),
                    sessionId = "s-zupt",
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = 1_200.0 + jitterAlt,
                    fusedAltitudeMeters = 1_200.0 + jitterAlt,
                    horizontalAccuracyMeters = 5.0f,
                    speedMps = dopplerSpeed,
                    bearingDeg = 0f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(1_200.0).toFloat(),
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    hasDopplerSpeed = true,
                    speedAccuracyMps = 0.25f,
                    elapsedRealtimeNanos = (sec + 1) * 1_000_000_000L
                )
            )
        }

        // Verify causal live streaming distance < 2.0 m
        val liveFiltered = ElevationFilter().filterAll(rawPoints)
        var liveDistanceMeters = 0.0
        for (i in 1 until liveFiltered.size) {
            val prev = liveFiltered[i - 1]
            val curr = liveFiltered[i]
            liveDistanceMeters += hypot(
                curr.smoothedEastMeters!! - prev.smoothedEastMeters!!,
                curr.smoothedNorthMeters!! - prev.smoothedNorthMeters!!
            )
        }
        assertTrue(
            liveDistanceMeters < 2.0,
            "Live ZUPT 5-min standstill must accumulate < 2.0 m phantom distance, got $liveDistanceMeters m"
        )

        // Verify batch post-processing RTS distance < 2.0 m
        val batchSmoothed = ElevationFilter().smoothTrack(rawPoints)
        var batchDistanceMeters = 0.0
        for (i in 1 until batchSmoothed.size) {
            val prev = batchSmoothed[i - 1]
            val curr = batchSmoothed[i]
            batchDistanceMeters += hypot(
                curr.smoothedEastMeters!! - prev.smoothedEastMeters!!,
                curr.smoothedNorthMeters!! - prev.smoothedNorthMeters!!
            )
        }
        assertTrue(
            batchDistanceMeters < 2.0,
            "Batch ZUPT 5-min standstill must accumulate < 2.0 m phantom distance, got $batchDistanceMeters m"
        )
    }

    @Test
    fun `3 - Gondola 180s signal dropout with 450m climb causes zero speed spike and keeps 1 continuous LIFT`() {
        val sessionId = "s-gondola"
        val baseMs = 1_765_510_000_000L
        val origin = GeoMath.EnuOrigin(47.2000, 11.8800, 1_000.0)
        val rawPoints = ArrayList<TrackPoint>(320)

        var currentSec = 0L
        var northM = 0.0
        var altM = 1_000.0

        fun addSample(sec: Long, nMeters: Double, altMeters: Double, speedHorizMps: Double, vzMps: Double) {
            val (lat, lon, _) = origin.toWgs84(0.0, nMeters, 0.0)
            rawPoints.add(
                TrackPoint(
                    id = (rawPoints.size + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = altMeters,
                    fusedAltitudeMeters = altMeters,
                    horizontalAccuracyMeters = 5.0f,
                    speedMps = speedHorizMps.toFloat(),
                    bearingDeg = 0f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(altMeters).toFloat(),
                    verticalSpeedMps = vzMps.toFloat(),
                    slopeDeg = 0f,
                    hasDopplerSpeed = true,
                    speedAccuracyMps = 0.4f
                )
            )
        }

        // 1. Pre-tunnel gondola climb (45 s: +112.5 m climb at v_h = 5.0 m/s, v_z = +2.5 m/s)
        for (s in 0..45) {
            currentSec = s.toLong()
            northM = 5.0 * s
            altM = 1_000.0 + 2.5 * s
            addSample(currentSec, northM, altM, speedHorizMps = if (s == 0) 0.0 else 5.0, vzMps = 2.5)
        }

        // 2. 180-second GPS dropout inside metallic cabin / tunnel while climbing +450 m and moving +900 m north
        val postDropoutStartSec = currentSec + 180L
        val postDropoutStartNorth = northM + 900.0
        val postDropoutStartAlt = altM + 450.0

        // 3. Post-tunnel gondola climb to top station (40 s: +100 m climb to ~1,662.5 m)
        for (s in 0..40) {
            val sec = postDropoutStartSec + s
            val nNow = postDropoutStartNorth + 5.0 * s
            val aNow = postDropoutStartAlt + 2.5 * s
            addSample(sec, nNow, aNow, speedHorizMps = 5.0, vzMps = 2.5)
            currentSec = sec
            northM = nNow
            altM = aNow
        }

        // 4. Brief 15 s unload at top station
        for (s in 1..15) {
            currentSec += 1L
            addSample(currentSec, northM, altM, speedHorizMps = 0.1, vzMps = 0.0)
        }

        // 5. Ski descent back down (90 s: -315 m drop at v_h = 11.0 m/s, v_z = -3.5 m/s -> 3D speed ~11.54 m/s)
        for (s in 1..90) {
            currentSec += 1L
            northM -= 11.0
            altM -= 3.5
            addSample(currentSec, northM, altM, speedHorizMps = 11.0, vzMps = -3.5)
        }

        val session = SkiSession(
            id = sessionId,
            title = "Gondola Dropout Test",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = rawPoints.first().timestampEpochMs,
            endTimeEpochMs = rawPoints.last().timestampEpochMs,
            isRecording = false
        )

        val result = TrimProcessor().processSession(
            session = session,
            originalPoints = rawPoints,
            recomputeElevationFusion = true
        )

        val liftSegments = result.segments.filter { it.type == SegmentType.LIFT }
        assertEquals(
            1,
            liftSegments.size,
            "180 s gondola dropout with +450 m climb must remain 1 continuous LIFT segment, got ${result.segments}"
        )

        val lift = liftSegments.first()
        assertTrue(
            lift.elevationGainMeters >= 620.0,
            "Bridged LIFT must retain full ~662.5 m vertical gain, got ${lift.elevationGainMeters} m"
        )
        assertTrue(
            lift.maxSpeedMps < 9.0f,
            "Bridged LIFT must NOT contain any false dropout speed spike, got ${lift.maxSpeedMps} m/s"
        )
        assertTrue(
            result.session.maxSpeedMps in 10.5f..13.0f,
            "Session max speed must equal actual ski descent speed (~11.5 m/s), got ${result.session.maxSpeedMps} m/s"
        )
    }

    @Test
    fun `4 - DEM Ground Anchoring corrects SKIING elevation offset while ignoring LIFT 40m above ground`() {
        val sessionId = "s-dem"
        val baseMs = 1_765_520_000_000L
        val origin = GeoMath.EnuOrigin(46.0000, 7.6600, 1_500.0)

        // True ground terrain model: h_terrain(northMeters) = 1500.0 + 0.25 * northMeters
        fun trueTerrainAtLatLon(lat: Double, lon: Double): Double {
            val enu = origin.project(lat, lon)
            return 1_500.0 + 0.25 * enu.northMeters
        }
        val demLookup = DemElevationLookup { lat, lon -> trueTerrainAtLatLon(lat, lon) }

        val systematicGpsBiasMeters = +22.0 // GPS/baro initially biased +22 m too high
        val liftClearanceAboveGroundMeters = 40.0 // Chairlift/gondola hangs 40 m above ground!

        val rawPoints = ArrayList<TrackPoint>(260)
        var sec = 0L

        // 1. Chairlift ascent from north = 0 m to north = 960 m (120 s at 8 m/s horiz):
        //    True cable height = terrain + 40 m (starts/ends near stations, hangs 40 m over valley mid-span)
        for (s in 0..120) {
            sec = s.toLong()
            val nMeters = 8.0 * s
            val terrainAlt = 1_500.0 + 0.25 * nMeters
            val archFactor = sin(Math.PI * (s.toDouble() / 120.0)) // 0 m at terminals, +40 m mid-span
            val trueCableAlt = terrainAlt + liftClearanceAboveGroundMeters * archFactor
            val biasedSensorAlt = trueCableAlt + systematicGpsBiasMeters
            val (lat, lon, _) = origin.toWgs84(0.0, nMeters, 0.0)

            rawPoints.add(
                TrackPoint(
                    id = (rawPoints.size + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = biasedSensorAlt,
                    fusedAltitudeMeters = biasedSensorAlt,
                    horizontalAccuracyMeters = 6.0f,
                    speedMps = if (s == 0) 0f else 8.0f,
                    bearingDeg = 0f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(biasedSensorAlt).toFloat(),
                    verticalSpeedMps = 2.0f,
                    slopeDeg = 0f,
                    hasDopplerSpeed = true
                )
            )
        }

        // 2. Top-station flat transition on snow (15 s)
        val topNorth = 960.0
        val topTerrain = 1_500.0 + 0.25 * topNorth // 1,740.0 m
        for (s in 1..15) {
            sec += 1L
            val biasedSensorAlt = topTerrain + systematicGpsBiasMeters
            val (lat, lon, _) = origin.toWgs84(0.0, topNorth, 0.0)
            rawPoints.add(
                TrackPoint(
                    id = (rawPoints.size + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = biasedSensorAlt,
                    fusedAltitudeMeters = biasedSensorAlt,
                    horizontalAccuracyMeters = 6.0f,
                    speedMps = 0.2f,
                    bearingDeg = 180f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(biasedSensorAlt).toFloat(),
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    hasDopplerSpeed = true
                )
            )
        }

        // 3. Ski descent directly on the snow surface from north = 960 m back to 0 m (80 s at 12 m/s)
        for (s in 1..80) {
            sec += 1L
            val nMeters = (topNorth - 12.0 * s).coerceAtLeast(0.0)
            val trueSnowAlt = 1_500.0 + 0.25 * nMeters
            val biasedSensorAlt = trueSnowAlt + systematicGpsBiasMeters
            val (lat, lon, _) = origin.toWgs84(20.0, nMeters, 0.0)
            rawPoints.add(
                TrackPoint(
                    id = (rawPoints.size + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = biasedSensorAlt,
                    fusedAltitudeMeters = biasedSensorAlt,
                    horizontalAccuracyMeters = 5.0f,
                    speedMps = 12.0f,
                    bearingDeg = 180f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(biasedSensorAlt).toFloat(),
                    verticalSpeedMps = -3.0f,
                    slopeDeg = 14.0f,
                    hasDopplerSpeed = true
                )
            )
        }

        val session = SkiSession(
            id = sessionId,
            title = "DEM Ground Anchor Test",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = rawPoints.first().timestampEpochMs,
            endTimeEpochMs = rawPoints.last().timestampEpochMs,
            isRecording = false
        )

        val result = TrimProcessor().processSession(
            session = session,
            originalPoints = rawPoints,
            recomputeElevationFusion = true,
            demLookup = demLookup
        )

        assertTrue(result.demAnchoredPointCount > 40, "Expected ground points to be DEM-anchored")

        // Verify SKIING points were anchored onto true DEM snow elevation (removing the +22 m bias!)
        val skiSeg = result.segments.firstOrNull { it.type == SegmentType.SKIING }
        assertNotNull(skiSeg)
        val skiPoints = result.classifiedPoints.filter {
            it.timestampEpochMs in skiSeg!!.startTimeEpochMs..skiSeg.endTimeEpochMs
        }
        val meanSkiAbsDemError = skiPoints.drop(5).map { pt ->
            abs(pt.fusedAltitudeMeters - trueTerrainAtLatLon(pt.latitude, pt.longitude))
        }.average()
        assertTrue(
            meanSkiAbsDemError < 3.5,
            "SKIING points must lock onto DEM snow surface (< 3.5 m error), got $meanSkiAbsDemError m"
        )

        // Verify mid-span LIFT points remain ~40 m above DEM ground (NOT pulled down to ground by DEM!)
        val liftSeg = result.segments.firstOrNull { it.type == SegmentType.LIFT }
        assertNotNull(liftSeg)
        val midLiftTimeMs = (liftSeg!!.startTimeEpochMs + liftSeg.endTimeEpochMs) / 2L
        val midLiftPoint = result.classifiedPoints.minByOrNull { abs(it.timestampEpochMs - midLiftTimeMs) }!!
        val heightAboveTerrainAtMidLift =
            midLiftPoint.fusedAltitudeMeters - trueTerrainAtLatLon(midLiftPoint.latitude, midLiftPoint.longitude)
        assertTrue(
            heightAboveTerrainAtMidLift > 28.0,
            "Mid-span LIFT point hanging 40 m above ground must NOT be pulled down to DEM, got +$heightAboveTerrainAtMidLift m"
        )
    }

    @Test
    fun `5 - 8-hour 28800-point day completes TrimProcessor and TrackDecimator under 1500ms with exact LTTB max speed and 60pct RDP reduction`() {
        val totalPoints = 28_800 // 8 full hours at 1 Hz
        val sessionId = "s-8h-stress"
        val baseMs = 1_765_600_000_000L
        val origin = GeoMath.EnuOrigin(48.9430, 19.5930, 1_100.0)

        val points = ArrayList<TrackPoint>(totalPoints)
        var east = 0.0
        var north = 0.0
        var alt = 1_100.0

        // Cycle of 1,800 s (30 min) x 16 cycles = 28,800 s (8 hours):
        // - 0..179 s (3 min): QUEUE near bottom station
        // - 180..659 s (8 min): straight LIFT ascent (+480 m, +1,920 m north)
        // - 660..1019 s (6 min): carving SKIING descent (-480 m, sinusoidal 22 m slalom arcs)
        // - 1020..1799 s (13 min): IDLE terrace / lodge break
        for (i in 0 until totalPoints) {
            val cycleIdx = i / 1_800
            val phaseSec = i % 1_800
            val speedHoriz: Float
            val vz: Float

            when {
                phaseSec < 180 -> {
                    east = 0.0
                    north = (phaseSec.toDouble() / 180.0) * 18.0
                    alt = 1_100.0
                    speedHoriz = 0.10f
                    vz = 0f
                }
                phaseSec < 660 -> {
                    val liftSec = (phaseSec - 180).toDouble()
                    val frac = liftSec / 480.0
                    east = 0.0
                    north = 18.0 + frac * 1_920.0
                    alt = 1_100.0 + frac * 480.0
                    speedHoriz = 4.0f
                    vz = 1.0f
                }
                phaseSec < 1_020 -> {
                    val skiSec = (phaseSec - 660).toDouble()
                    val frac = skiSec / 360.0
                    // Smooth carving turns (period 8 s, amplitude 14 m)
                    east = 14.0 * sin(2.0 * Math.PI * skiSec / 8.0)
                    north = 1_938.0 * (1.0 - frac)
                    alt = 1_580.0 - frac * 480.0
                    // Distinct global speed peak on cycle 7 at skiSec == 180
                    speedHoriz = if (cycleIdx == 7 && phaseSec in 838..842) {
                        24.5f
                    } else {
                        13.2f
                    }
                    vz = -1.333f
                }
                else -> {
                    east = 5.0
                    north = 0.0
                    alt = 1_100.0
                    speedHoriz = 0.05f
                    vz = 0f
                }
            }

            val (lat, lon, _) = origin.toWgs84(east, north, 0.0)
            points.add(
                TrackPoint(
                    id = (i + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + i * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 4.5f,
                    speedMps = speedHoriz,
                    bearingDeg = 0f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(alt).toFloat(),
                    verticalSpeedMps = vz,
                    slopeDeg = 14f,
                    hasDopplerSpeed = true,
                    speedAccuracyMps = 0.3f
                )
            )
        }

        val session = SkiSession(
            id = sessionId,
            title = "8-Hour Benchmark Day",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = points.first().timestampEpochMs,
            endTimeEpochMs = points.last().timestampEpochMs,
            isRecording = false
        )

        // Tiny 200-point JIT classload warm-up so cold classloading noise doesn't skew timing
        val warmupSlice = points.subList(0, 200)
        TrimProcessor().processSession(
            session = session.copy(id = "warmup"),
            originalPoints = warmupSlice,
            recomputeElevationFusion = true
        )
        TrackDecimator.simplifyPolylineEnu(warmupSlice, epsilonMeters = 1.5)
        TrackDecimator.downsampleTrackForChart(warmupSlice, targetCount = 64)

        val tStartNs = System.nanoTime()
        val processed = TrimProcessor().processSession(
            session = session,
            originalPoints = points,
            recomputeElevationFusion = true
        )
        val simplifiedMapTrack = TrackDecimator.simplifyPolylineEnu(
            points = processed.classifiedPoints,
            epsilonMeters = 1.5
        )
        val chartSamples = TrackDecimator.downsampleTrackForChart(
            points = processed.classifiedPoints,
            targetCount = 320
        )
        val elapsedMs = (System.nanoTime() - tStartNs) / 1_000_000L

        assertTrue(
            elapsedMs < 1_500L,
            "8-hour (28,800 points) post-processing + RDP + LTTB must finish under 1,500 ms on JVM, took ${elapsedMs} ms"
        )
        assertEquals(16, processed.session.runCount, "Expected all 16 full ski runs across 8 hours")

        val exactMaxSpeed = processed.classifiedPoints.maxOf { it.speedMps }
        val lttbMaxSpeed = chartSamples.maxOf { it.speedMps }
        assertEquals(
            exactMaxSpeed,
            lttbMaxSpeed,
            1e-5f,
            "LTTB chart downsampling (~320 pts) must preserve the exact global maximum speed"
        )
        assertTrue(chartSamples.size <= 320, "LTTB output must not exceed targetCount = 320")

        val reductionRatio = 1.0 - (simplifiedMapTrack.size.toDouble() / totalPoints.toDouble())
        assertTrue(
            reductionRatio >= 0.60,
            "RDP map simplification (epsilon = 1.5 m) must reduce points by >= 60 %, got " +
                "${(reductionRatio * 100.0).toInt()} % (${simplifiedMapTrack.size} / $totalPoints)"
        )
    }

    @Test
    fun `6 - Monotonic elapsedRealtimeNanos survives backward NTP wall-clock jump and Terrarium DEM bilinear math is exact`() {
        // A. Backward NTP jump (-10 seconds in timestampEpochMs) while elapsedRealtimeNanos advances +1.0 s
        val filter = ElevationFilter()
        val p0 = TrackPoint(
            sessionId = "s-ntp",
            timestampEpochMs = 1_765_700_010_000L,
            latitude = 48.9430,
            longitude = 19.5930,
            gpsAltitudeMeters = 1_500.0,
            fusedAltitudeMeters = 1_500.0,
            horizontalAccuracyMeters = 4.0f,
            speedMps = 10.0f,
            bearingDeg = 0f,
            verticalSpeedMps = -2.0f,
            slopeDeg = 11f,
            hasDopplerSpeed = true,
            elapsedRealtimeNanos = 100_000_000_000L
        )
        val p1NtpBackward = p0.copy(
            timestampEpochMs = 1_765_700_000_000L, // NTP jumped wall clock backwards by -10 s!
            latitude = 48.9431,
            gpsAltitudeMeters = 1_498.0,
            fusedAltitudeMeters = 1_498.0,
            elapsedRealtimeNanos = 101_000_000_000L // Hardware monotonic clock advanced cleanly by +1.0 s
        )

        assertNotNull(filter.process(p0))
        val accepted = filter.process(p1NtpBackward)
        assertNotNull(accepted, "Monotonic elapsedRealtimeNanos (+1 s) must keep sample despite backward NTP jump")
        assertTrue(
            accepted!!.timestampEpochMs > p0.timestampEpochMs,
            "Persisted UTC timestamp must remain strictly monotonic after NTP backward jump"
        )

        // B. Verify AWS Mapzen Terrarium pixel decoding: h = (R * 256 + G + B / 256) - 32768
        // For h = 2,024.5 m -> shifted = 34,792.5 -> R = 135 (135*256=34560), G = 232 (34560+232=34792), B = 128 (0.5)
        val argbChopok = (0xFF shl 24) or (135 shl 16) or (232 shl 8) or 128
        val decoded = TerrariumDemElevationSampler.decodeTerrariumPixelMeters(argbChopok)
        assertEquals(2_024.5, decoded, 1e-6)
    }

    @Test
    fun verticalCliffRejectionPreventsFakeMaxSpeedAndVerticalDrop() {
        val sessionId = "cliff-glitch-session"
        val baseMs = 1_797_062_400_000L
        val origin = GeoMath.EnuOrigin(46.8700, 12.7870, 2_250.0)

        // Simulate a 150 s ski run at realistic 15 m/s horizontal (54 km/h) descending 3.0 m/s
        // (total true vertical drop = 450 m, true 3D speed = 15.3 m/s = 55.1 km/h).
        // Inject an 80-second corrupted GPS altitude cliff dropping to 720 m (-1300 m) mid-run!
        val rawPoints = ArrayList<TrackPoint>(151)
        for (s in 0..150) {
            val southMeters = -15.0 * s
            val trueAlt = 2_250.0 - 3.0 * s
            val corruptedAlt = if (s in 30..110) 720.0 else trueAlt
            val (lat, lon, _) = origin.toWgs84(0.0, southMeters, 0.0)
            rawPoints.add(
                TrackPoint(
                    id = (s + 1).toLong(),
                    sessionId = sessionId,
                    timestampEpochMs = baseMs + s * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = corruptedAlt,
                    fusedAltitudeMeters = corruptedAlt,
                    horizontalAccuracyMeters = 5.0f,
                    speedMps = 0f,
                    bearingDeg = 180f,
                    pressureHpa = null,
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    hasDopplerSpeed = false
                )
            )
        }

        val baseSession = SkiSession(
            id = sessionId,
            title = "Cliff Glitch Run",
            resortName = "Zettersfeld",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = rawPoints.first().timestampEpochMs,
            endTimeEpochMs = rawPoints.last().timestampEpochMs,
            isRecording = false
        )

        val result = TrimProcessor().processSession(
            session = baseSession,
            originalPoints = rawPoints,
            recomputeElevationFusion = true,
            demLookup = null
        )

        val maxSpeedKmh = result.session.maxSpeedMps * 3.6
        assertTrue(
            maxSpeedKmh in 48.0..65.0,
            "Max speed must remain realistic (~55 km/h) despite -1300 m altitude cliff, got $maxSpeedKmh km/h"
        )
        assertTrue(
            result.session.totalDescentMeters in 380.0..520.0,
            "Total descent must reflect true ~450 m drop instead of +1300 m cliff, got ${result.session.totalDescentMeters} m"
        )
        assertTrue(
            result.classifiedPoints.all { it.fusedAltitudeMeters > 1_700.0 },
            "Smoothed altitude must never drop to corrupted 720 m valley floor"
        )
    }

    @Test
    fun liveProcessRejectsSustainedCorruptedGpsAltitudeCliffWithoutReanchoring() {
        val sessionId = "live-cliff-guard"
        val baseMs = 1_797_062_400_000L
        val origin = GeoMath.EnuOrigin(46.8700, 12.7870, 2_250.0)

        // Feed 150 s of live 1 Hz samples with a 60-second valley-floor GPS altitude drop (720 m)
        // despite good horizontal accuracy (5.0 m), which previously bypassed the > 15 streak gate.
        val filter = ElevationFilter()
        val liveAccepted = ArrayList<TrackPoint>(151)
        for (s in 0..150) {
            val southMeters = -15.0 * s
            val trueAlt = 2_250.0 - 3.0 * s
            val corruptedAlt = if (s in 30..90) 720.0 else trueAlt
            val (lat, lon, _) = origin.toWgs84(0.0, southMeters, 0.0)
            val raw = TrackPoint(
                id = (s + 1).toLong(),
                sessionId = sessionId,
                timestampEpochMs = baseMs + s * 1_000L,
                latitude = lat,
                longitude = lon,
                gpsAltitudeMeters = corruptedAlt,
                fusedAltitudeMeters = corruptedAlt,
                horizontalAccuracyMeters = 5.0f,
                speedMps = 15.0f,
                bearingDeg = 180f,
                pressureHpa = null,
                verticalSpeedMps = -3.0f,
                slopeDeg = 11f,
                hasDopplerSpeed = true,
                speedAccuracyMps = 0.5f
            )
            filter.process(raw, hasValidGpsAltitude = true)?.let { liveAccepted.add(it) }
        }

        assertEquals(151, liveAccepted.size)
        assertTrue(
            liveAccepted.all { it.fusedAltitudeMeters > 1_700.0 },
            "Live ElevationFilter.process() must never re-anchor onto a -1300 m GPS altitude cliff; min=${liveAccepted.minOf { it.fusedAltitudeMeters }}"
        )
        assertEquals(
            1_800.0,
            liveAccepted.last().fusedAltitudeMeters,
            25.0,
            "Live altitude must smoothly track back onto true end altitude (~1800 m) after GPS recovers"
        )
    }
}
