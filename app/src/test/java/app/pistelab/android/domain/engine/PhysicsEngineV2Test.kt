package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Comprehensive JUnit 5 verification suite for Milestone 6.12 – PisteLab Physics Engine v2.
 */
class PhysicsEngineV2Test {

    @Test
    fun `1 - Per-Run Net Drop eliminates 0_6m altitude noise with 0m false climb and under 1pct error`() {
        val baseMs = 1_765_400_000_000L
        val durationSec = 180
        val startAlt = 1_950.0
        val trueDrop = 450.0
        val horizSpeed = 13.5
        val rng = Random(20261212L)

        val origin = GeoMath.EnuOrigin(48.9400, 19.5900, startAlt)
        val noisyPoints = ArrayList<TrackPoint>(durationSec + 1)

        for (sec in 0..durationSec) {
            val trueAlt = startAlt - (trueDrop * sec.toDouble() / durationSec.toDouble())
            // Persistent +/- 0.6 m high-frequency step noise that inflated old 0.5 m step deadband by ~14 %
            val altJitter = 0.60 * sin(sec * 2.3) + (rng.nextDouble() - 0.5) * 0.30
            val noisyAlt = trueAlt + altJitter
            val northMeters = horizSpeed * sec.toDouble()
            val (lat, lon, _) = origin.toWgs84(0.0, northMeters, 0.0)

            noisyPoints.add(
                TrackPoint(
                    id = (sec + 1).toLong(),
                    sessionId = "s-noise",
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = noisyAlt,
                    fusedAltitudeMeters = noisyAlt,
                    horizontalAccuracyMeters = 4.0f,
                    speedMps = if (sec == 0) 0f else hypot(horizSpeed, trueDrop / durationSec).toFloat(),
                    bearingDeg = 0f,
                    pressureHpa = null,
                    verticalSpeedMps = (-trueDrop / durationSec).toFloat(),
                    slopeDeg = 10.5f,
                    smoothedEastMeters = 0.0,
                    smoothedNorthMeters = northMeters
                )
            )
        }

        val calc = MetricsCalculator()
        val seg = calc.calculateSegment(
            id = "run-1",
            sessionId = "s-noise",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = noisyPoints,
            mode = SkiMode.ALPINE
        )

        assertEquals(0.0, seg.elevationGainMeters, 1e-6, "ALPINE run must record 0 m false climb")
        val pctError = abs(seg.elevationLossMeters - trueDrop) / trueDrop * 100.0
        assertTrue(
            pctError < 1.0,
            "Expected < 1% vertical drop error on 450 m run, got ${seg.elevationLossMeters} m ($pctError%)"
        )

        val session = calc.aggregateSession(
            baseSession = SkiSession(
                id = "s-noise",
                title = "Noise Test",
                mode = SkiMode.ALPINE,
                startTimeEpochMs = baseMs,
                endTimeEpochMs = baseMs + durationSec * 1_000L,
                isRecording = false
            ),
            points = noisyPoints,
            segments = listOf(seg)
        )
        assertEquals(0.0, session.totalAscentMeters, 1e-6)
        assertEquals(seg.elevationLossMeters, session.totalDescentMeters, 1e-6)
    }

    @Test
    fun `2 - Peak-to-Trough directional hysteresis preserves gentle 0_2 mps descent while rejecting oscillations`() {
        // Stationary oscillations +/- 1.8 m (Baro H=4 m) and +/- 3.5 m (GPS H=8 m) -> 0 m gain & 0 m loss
        val baroStationaryOsc = List(300) { t -> 1_600.0 + 1.8 * sin(t * 0.45) }
        val (baroStatGain, baroStatLoss) = MetricsCalculator.computeDirectionalHysteresis(
            smoothedAltitudes = baroStationaryOsc,
            thresholdMeters = MetricsCalculator.HYSTERESIS_BARO_METERS
        )
        assertEquals(0.0, baroStatGain, 1e-6)
        assertEquals(0.0, baroStatLoss, 1e-6)

        val gpsStationaryOsc = List(300) { t -> 1_600.0 + 3.5 * sin(t * 0.35) }
        val (gpsStatGain, gpsStatLoss) = MetricsCalculator.computeDirectionalHysteresis(
            smoothedAltitudes = gpsStationaryOsc,
            thresholdMeters = MetricsCalculator.HYSTERESIS_GPS_ONLY_METERS
        )
        assertEquals(0.0, gpsStatGain, 1e-6)
        assertEquals(0.0, gpsStatLoss, 1e-6)

        // Gentle 300 s slope descending at -0.2 m/s (60.0 m true drop) + +/- 1.8 m baro oscillation
        val gentleBaroDescent = List(301) { t -> 1_800.0 - 0.2 * t + 1.8 * sin(t * 0.6) }
        val (gentleBaroGain, gentleBaroLoss) = MetricsCalculator.computeDirectionalHysteresis(
            smoothedAltitudes = gentleBaroDescent,
            thresholdMeters = MetricsCalculator.HYSTERESIS_BARO_METERS
        )
        assertEquals(0.0, gentleBaroGain, 1e-6, "Oscillations < 4 m peak-to-trough must produce 0 m false climb")
        assertEquals(60.0, gentleBaroLoss, 3.6, "Gentle 60 m descent must not be lost by hysteresis")

        // Gentle 300 s slope descending at -0.2 m/s (60.0 m true drop) + +/- 3.5 m GPS oscillation
        val gentleGpsDescent = List(301) { t -> 1_800.0 - 0.2 * t + 3.5 * sin(t * 0.5) }
        val (gentleGpsGain, gentleGpsLoss) = MetricsCalculator.computeDirectionalHysteresis(
            smoothedAltitudes = gentleGpsDescent,
            thresholdMeters = MetricsCalculator.HYSTERESIS_GPS_ONLY_METERS
        )
        assertEquals(0.0, gentleGpsGain, 1e-6, "Oscillations < 8 m peak-to-trough must produce 0 m false climb")
        assertEquals(60.0, gentleGpsLoss, 7.0, "Gentle 60 m descent must not be lost by GPS hysteresis")
    }

    @Test
    fun `3 - Winter temperature compensation at -10C eliminates systematic 5-9pct ISA error`() {
        val startAlt = 1_500.0
        val endAlt = 1_000.0
        val trueDrop = 500.0
        val coldTempC = -10.0
        val coldTempK = coldTempC + GeoMath.CELSIUS_TO_KELVIN_OFFSET // 263.15 K

        // Standard ISA (+15 °C sea level -> ~+6.9 °C at 1250 m) systematically overestimates cold-air deltaAlt
        val pTop = GeoMath.altitudeToHypsometricPressureHpa(startAlt, coldTempK)
        val pBottom = GeoMath.altitudeToHypsometricPressureHpa(endAlt, coldTempK)
        val isaEstimatedDrop = GeoMath.pressureToStandardAltitudeMeters(pTop) -
            GeoMath.pressureToStandardAltitudeMeters(pBottom)
        val isaOverestimatePct = ((isaEstimatedDrop - trueDrop) / trueDrop) * 100.0
        assertTrue(
            isaOverestimatePct in 5.0..9.5,
            "Expected standard ISA to overestimate -10°C air column by 5–9%, got $isaOverestimatePct%"
        )

        // Feed a 200 s run at -10 °C with noisy GNSS (+/- 16 m) into ElevationFilter.smoothTrack
        val gen = SyntheticSkiDayGenerator(
            startAltitudeMeters = startAlt,
            includeBarometer = true,
            gpsAltitudeNoiseStdMeters = 16.0,
            airTemperatureCelsius = coldTempC,
            seed = 777L
        ).appendSkiRun(
            activeDurationSec = 200,
            elevationLossMeters = trueDrop,
            cruiseHorizSpeedMps = 13.0
        )

        val weather = ElevationFilter.AltimeterWeatherContext(
            valleyTempC = -10f,
            valleyAltitudeMeters = endAlt,
            peakTempC = -10f,
            peakAltitudeMeters = startAlt
        )
        val smoothed = ElevationFilter(weatherContext = weather).smoothTrack(gen.buildRawPoints(), weather)
        val rtsDrop = smoothed.first().fusedAltitudeMeters - smoothed.last().fusedAltitudeMeters
        val rtsErrorPct = abs(rtsDrop - trueDrop) / trueDrop * 100.0
        assertTrue(
            rtsErrorPct < 1.2,
            "Temperature-compensated RTS smoother at -10°C should be within ~1% of 500 m, got $rtsDrop m ($rtsErrorPct%)"
        )
    }

    @Test
    fun `4 - Wind gust -1_5 hPa over 3s at 60 kmh is heavily attenuated without 12m altitude jump`() {
        val baseMs = 1_765_410_000_000L
        val startAlt = 1_900.0
        val horizSpeedMps = 16.4 // ~60 km/h 3D speed
        val vertRateMps = -3.0
        val speed3d = hypot(horizSpeedMps, vertRateMps).toFloat() // 16.67 m/s = 60.0 km/h
        val origin = GeoMath.EnuOrigin(48.9450, 19.5920, startAlt)

        val rawPoints = ArrayList<TrackPoint>()
        for (sec in 0..80) {
            val trueAlt = startAlt + vertRateMps * sec
            val basePressure = GeoMath.altitudeToHypsometricPressureHpa(trueAlt)
            // Sudden -1.5 hPa Venturi wind gust during sec = 35..37 (~+12.2 m raw barometric spike!)
            val gustOffsetHpa = if (sec in 35..37) -1.5 else 0.0
            val (lat, lon, _) = origin.toWgs84(0.0, horizSpeedMps * sec, 0.0)

            rawPoints.add(
                TrackPoint(
                    id = (sec + 1).toLong(),
                    sessionId = "s-wind",
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = trueAlt,
                    fusedAltitudeMeters = trueAlt,
                    horizontalAccuracyMeters = 4.0f,
                    speedMps = horizSpeedMps.toFloat(),
                    bearingDeg = 0f,
                    pressureHpa = (basePressure + gustOffsetHpa).toFloat(),
                    verticalSpeedMps = vertRateMps.toFloat(),
                    slopeDeg = 10.3f,
                    rawState = ActivityState.SKIING,
                    speedAccuracyMps = 0.3f,
                    verticalAccuracyMeters = 5.0f,
                    hasDopplerSpeed = true
                )
            )
        }

        val smoothed = ElevationFilter().smoothTrack(rawPoints)
        var maxAbsAltError = 0.0
        for (sec in 25..50) {
            val trueAlt = startAlt + vertRateMps * sec
            val err = abs(smoothed[sec].fusedAltitudeMeters - trueAlt)
            if (err > maxAbsAltError) maxAbsAltError = err
        }

        // Raw -1.5 hPa gust corresponds to ~12.2 m jump; wind-adaptive Kalman + RTS keeps error < 3.0 m
        assertTrue(
            maxAbsAltError < 3.0,
            "Expected wind-adaptive baro Kalman + RTS to dampen 12 m gust below 3.0 m, got $maxAbsAltError m"
        )
        assertEquals(speed3d, smoothed[20].speedMps, 0.25f)
    }

    @Test
    fun `5 - 3D distance and 3D Doppler speed on 30 deg slope with Savitzky-Golay peak preservation`() {
        val baseMs = 1_765_420_000_000L
        val slopeDeg = 30.0
        val tan30 = tan(Math.toRadians(slopeDeg))
        val cos30 = cos(Math.toRadians(slopeDeg))
        val durationSec = 80
        val startAlt = 2_100.0
        val origin = GeoMath.EnuOrigin(47.0000, 12.6000, startAlt)

        var northMeters = 0.0
        var trueAlt = startAlt
        val rawPoints = ArrayList<TrackPoint>()

        // Smooth parabolic speed sprint peaking at t = 40 s (v_3D_peak = 24.0 m/s, v_h_peak = 24*cos(30°))
        // plus an unphysical single-point 46.0 m/s GNSS Doppler glitch at t = 20 s
        for (sec in 0..durationSec) {
            val dt = sec - 40.0
            val trueSpeed3d = (24.0 - 0.025 * dt * dt).coerceAtLeast(12.0)
            val trueHorizSpeed = trueSpeed3d * cos30
            if (sec > 0) {
                northMeters += trueHorizSpeed
                trueAlt -= trueHorizSpeed * tan30
            }
            val (lat, lon, _) = origin.toWgs84(0.0, northMeters, 0.0)
            val reportedHorizDoppler = if (sec == 20) 46.0f else trueHorizSpeed.toFloat()
            val noisyGpsAlt = trueAlt + 0.7 * sin(sec * 1.9)

            rawPoints.add(
                TrackPoint(
                    id = (sec + 1).toLong(),
                    sessionId = "s-30deg",
                    timestampEpochMs = baseMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = noisyGpsAlt,
                    fusedAltitudeMeters = noisyGpsAlt,
                    horizontalAccuracyMeters = 3.5f,
                    speedMps = if (sec == 0) 0f else reportedHorizDoppler,
                    bearingDeg = 0f,
                    pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(trueAlt).toFloat(),
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    rawState = ActivityState.SKIING,
                    speedAccuracyMps = 0.2f,
                    verticalAccuracyMeters = 4.5f,
                    hasDopplerSpeed = sec > 0
                )
            )
        }

        val smoothed = ElevationFilter().smoothTrack(rawPoints)
        val seg = MetricsCalculator().calculateSegment(
            id = "seg-30",
            sessionId = "s-30deg",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = smoothed
        )

        // Expected 3D distance = northMeters / cos(30°) (~1.1547x 2D horizontal distance)
        val expected3dMeters = northMeters / cos30
        val distRatio = seg.distanceMeters / northMeters
        assertEquals(1.0 / cos30, distRatio, 0.015, "3D/2D distance ratio on 30° slope should be ~1.1547")
        assertEquals(expected3dMeters, seg.distanceMeters, expected3dMeters * 0.015)

        // Savitzky-Golay preserves quadratic peak (24.0 m/s 3D) while rejecting the 46 m/s single-point spike
        assertEquals(24.0f, seg.maxSpeedMps, 0.45f)
    }

    @Test
    fun `6 - 25m spatial chord slope stays invariant across slow 2 mps fast 20 mps and wide S-turns`() {
        val targetSlopeDeg = 26.0
        val grade = tan(Math.toRadians(targetSlopeDeg))
        val calc = MetricsCalculator()

        fun measureMaxSlope(horizDownhillSpeedMps: Double, lateralWeaveAmplitudeMeters: Double, seconds: Int): Float {
            val baseMs = 1_765_430_000_000L
            val startAlt = 2_000.0
            val origin = GeoMath.EnuOrigin(46.9900, 12.5800, startAlt)
            val pts = ArrayList<TrackPoint>()
            for (sec in 0..seconds) {
                val north = horizDownhillSpeedMps * sec
                val east = if (lateralWeaveAmplitudeMeters > 0.0) {
                    lateralWeaveAmplitudeMeters * sin((2.0 * PI * north) / 70.0)
                } else {
                    0.0
                }
                // Plane inclined purely along +North fall line at 26.0°
                val alt = startAlt - north * grade
                val (lat, lon, _) = origin.toWgs84(east, north, 0.0)
                pts.add(
                    TrackPoint(
                        id = (sec + 1).toLong(),
                        sessionId = "s-slope",
                        timestampEpochMs = baseMs + sec * 1_000L,
                        latitude = lat,
                        longitude = lon,
                        gpsAltitudeMeters = alt,
                        fusedAltitudeMeters = alt,
                        horizontalAccuracyMeters = 3.0f,
                        speedMps = horizDownhillSpeedMps.toFloat(),
                        bearingDeg = 0f,
                        pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(alt).toFloat(),
                        verticalSpeedMps = (-horizDownhillSpeedMps * grade).toFloat(),
                        slopeDeg = 0f,
                        smoothedEastMeters = east,
                        smoothedNorthMeters = north
                    )
                )
            }
            return calc.computeRollingMaxSlopeDeg(SegmentType.SKIING, pts)
        }

        val slowSlope = measureMaxSlope(horizDownhillSpeedMps = 2.0, lateralWeaveAmplitudeMeters = 0.0, seconds = 35)
        val fastSlope = measureMaxSlope(horizDownhillSpeedMps = 20.0, lateralWeaveAmplitudeMeters = 0.0, seconds = 12)
        val carvingSlope = measureMaxSlope(horizDownhillSpeedMps = 11.0, lateralWeaveAmplitudeMeters = 8.0, seconds = 25)

        assertEquals(26.0f, slowSlope, 0.5f, "2 m/s slow descent must measure 26° over 25 m spatial chord")
        assertEquals(26.0f, fastSlope, 0.5f, "20 m/s fast descent must measure 26° via 25 m spatial interpolation")
        assertEquals(26.0f, carvingSlope, 2.0f, "Wide S-turns must recover ~26° fall-line piste slope via chord")
    }

    @Test
    fun `7 - Slow flat run-out to lift is trimmed off SKIING so average run speed is not diluted`() {
        val baseMs = 1_765_440_000_000L
        val startAlt = 1_650.0
        val origin = GeoMath.EnuOrigin(48.9500, 19.5850, startAlt)
        val rawPoints = ArrayList<TrackPoint>()
        var north = 0.0
        var alt = startAlt
        var secCursor = 0

        fun push(seconds: Int, horizSpeed: Double, vertRate: Double) {
            repeat(seconds) {
                secCursor += 1
                north += horizSpeed
                alt += vertRate
                val (lat, lon, _) = origin.toWgs84(0.0, north, 0.0)
                rawPoints.add(
                    TrackPoint(
                        id = secCursor.toLong(),
                        sessionId = "s-runout",
                        timestampEpochMs = baseMs + secCursor * 1_000L,
                        latitude = lat,
                        longitude = lon,
                        gpsAltitudeMeters = alt,
                        fusedAltitudeMeters = alt,
                        horizontalAccuracyMeters = 3.5f,
                        speedMps = hypot(horizSpeed, vertRate).toFloat(),
                        bearingDeg = 0f,
                        pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(alt).toFloat(),
                        verticalSpeedMps = vertRate.toFloat(),
                        slopeDeg = GeoMath.slopeDegrees(vertRate, horizSpeed)
                    )
                )
            }
        }

        // 100 s of brisk skiing at 14.0 m/s horizontal, -3.0 m/s vertical (~14.32 m/s 3D)
        push(seconds = 100, horizSpeed = 14.0, vertRate = -3.0)
        // 25 s of slow flat skating toward turnstile (1.1 m/s < 1.8 m/s, ~0.5° < 2° slope)
        push(seconds = 25, horizSpeed = 1.1, vertRate = -0.01)
        // 45 s lift queue shuffle (0.2 m/s) + 120 s chairlift ascent
        push(seconds = 45, horizSpeed = 0.2, vertRate = 0.0)
        push(seconds = 120, horizSpeed = 3.6, vertRate = 2.5)

        val smoothed = ElevationFilter().smoothTrack(rawPoints)
        val analysis = SegmentationEngine().analyze(smoothed, "s-runout", SkiMode.ALPINE)

        val skiRun = analysis.segments.single { it.type == SegmentType.SKIING }
        assertTrue(
            skiRun.netDurationMs <= 105_000L,
            "Slow 25 s flat run-out must be trimmed off SKIING duration, got ${skiRun.netDurationMs} ms"
        )
        assertTrue(
            skiRun.avgSpeedMps >= 13.6f,
            "Average run speed must remain >= 13.6 m/s (undiluted by slow flat run-out), got ${skiRun.avgSpeedMps}"
        )
    }

    @Test
    fun `8 - IMU 2nd-order Butterworth and GNSS yaw-rate reject 15Hz ice chatter and jacket bump while computing lean and radius`() {
        val baseMs = 1_765_450_000_000L
        val fs = 50
        val straightSpeedMps = 12.0f

        // Part A: Skiing straight North (bearing = 0° constant, vh = 12 m/s > 4 m/s) with
        // 15 Hz ice vibrations (0.85 G) + a strong 1.4 s, 0.70 G lateral jacket bump at t = 4.0..5.4 s
        val straightAnalyzer = TurnAnalyzer()
        for (sec in 0..10) {
            straightAnalyzer.updateGnssKinematics(
                timestampEpochMs = baseMs + sec * 1_000L,
                horizontalSpeedMps = straightSpeedMps,
                bearingDeg = 0f,
                speed3dMps = straightSpeedMps
            )
            if (sec < 10) {
                for (m in 1..fs) {
                    val frameMs = baseMs + sec * 1_000L + m * 20L
                    val tSec = (frameMs - baseMs) / 1_000.0
                    val iceChatterG = 0.85 * sin(2.0 * PI * 15.0 * tSec)
                    val jacketBumpG = if (tSec in 4.0..5.4) {
                        0.70 * sin(PI * (tSec - 4.0) / 1.4)
                    } else {
                        0.0
                    }
                    val accelEast = (iceChatterG + jacketBumpG) * TurnAnalyzer.STANDARD_GRAVITY_MPS2
                    straightAnalyzer.processSample(
                        TurnAnalyzer.ImuSample(
                            timestampEpochMs = frameMs,
                            linearAccelX = accelEast.toFloat(),
                            linearAccelY = 0f,
                            linearAccelZ = 0f,
                            quatX = 0f,
                            quatY = 0f,
                            quatZ = 0f,
                            quatW = 1f,
                            bearingDeg = 0f,
                            horizontalSpeedMps = straightSpeedMps
                        )
                    )
                }
            }
        }
        straightAnalyzer.flushPendingTurn()
        assertEquals(
            0,
            straightAnalyzer.summarizeAll().turnCount,
            "15 Hz ice chatter and straight-line jacket bump (0° yaw change at 12 m/s) must produce 0 turns"
        )

        // Part B: Genuine sinusoidal carving turns (T = 4.0 s -> 2.0 s per turn, peak = 0.60 G, v_3D = 15.0 m/s)
        val carveAnalyzer = TurnAnalyzer()
        val vHoriz = 14.5
        val v3d = 15.0
        val peakG = 0.60
        val cycleSec = 4.0
        val omega = (2.0 * PI) / cycleSec
        val maxYawRad = (peakG * TurnAnalyzer.STANDARD_GRAVITY_MPS2) / (vHoriz * omega)

        for (i in 0..(20 * fs)) {
            val tSec = i.toDouble() / fs.toDouble()
            val frameMs = baseMs + i * 20L
            val phase = omega * tSec
            val headingDeg = ((-Math.toDegrees(maxYawRad * cos(phase)) % 360.0) + 360.0) % 360.0

            if (i % fs == 0) {
                carveAnalyzer.updateGnssKinematics(
                    timestampEpochMs = frameMs,
                    horizontalSpeedMps = vHoriz.toFloat(),
                    bearingDeg = headingDeg.toFloat(),
                    speed3dMps = v3d.toFloat()
                )
            }

            val latAccel = peakG * TurnAnalyzer.STANDARD_GRAVITY_MPS2 * sin(phase)
            val hRad = Math.toRadians(headingDeg)
            val aEast = latAccel * cos(hRad)
            val aNorth = -latAccel * sin(hRad)

            carveAnalyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = frameMs,
                    linearAccelX = aEast.toFloat(),
                    linearAccelY = aNorth.toFloat(),
                    linearAccelZ = 0f,
                    quatX = 0f,
                    quatY = 0f,
                    quatZ = 0f,
                    quatW = 1f,
                    bearingDeg = headingDeg.toFloat(),
                    horizontalSpeedMps = vHoriz.toFloat(),
                    speed3dMps = v3d.toFloat()
                )
            )
        }
        carveAnalyzer.flushPendingTurn()

        val summary = carveAnalyzer.summarizeAll()
        assertEquals(10, summary.turnCount)
        assertEquals(5, summary.leftTurnCount)
        assertEquals(5, summary.rightTurnCount)
        assertNotNull(summary.gSymmetryPct)
        assertTrue(summary.gSymmetryPct!! >= 95.0f, "Expected ~100% G-symmetry, got ${summary.gSymmetryPct}")

        // Note: 2nd-order Butterworth with fc=1.5 Hz at f=0.25 Hz has gain ~0.999 -> peakG ~ 0.60 G
        val expectedLeanDeg = Math.toDegrees(atan(peakG)).toFloat() // ~30.96°
        assertNotNull(summary.avgLeanAngleDeg)
        assertEquals(expectedLeanDeg, summary.avgLeanAngleDeg!!, 2.0f)

        val expectedRadiusMeters = ((v3d * v3d) / (peakG * TurnAnalyzer.STANDARD_GRAVITY_MPS2)).toFloat() // ~38.2 m
        assertNotNull(summary.avgTurnRadiusMeters)
        assertEquals(expectedRadiusMeters, summary.avgTurnRadiusMeters!!, 4.0f)
    }
}
