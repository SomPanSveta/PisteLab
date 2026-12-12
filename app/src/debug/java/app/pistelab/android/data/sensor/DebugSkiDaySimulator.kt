package app.pistelab.android.data.sensor

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.TurnAnalyzer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive

/**
 * Debug-only 10x accelerated synthetic ski-day telemetry generator on Chopok (Jasná, Slovakia).
 * Cycles through `QUEUE -> LIFT -> SKIING -> QUEUE -> LIFT -> SKIING -> IDLE` and generates
 * physically coupled 25 Hz sinusoidal left/right carving turns (`0.52 – 0.88 G`) rotated into a
 * tilted jacket-pocket phone orientation together with phase-locked GNSS heading curvature
 * (`psi_dot = a_lat / v_h`) and winter hypsometric pressure (`-3 °C`).
 */
@Singleton
class DebugSkiDaySimulator @Inject constructor() : SkiDaySimulator {

    override val isSupported: Boolean = true

    override fun generateSimulatedDayStream(
        speedMultiplier: Int
    ): Flow<SimulatedTelemetrySample> = flow {
        val effectiveMultiplier = speedMultiplier.coerceIn(1, 50)
        val stepDelayMs = (1_000L / effectiveMultiplier.toLong()).coerceAtLeast(20L)

        var simulatedEpochMs = System.currentTimeMillis()
        var lat = 48.97140
        var lon = 19.58060
        var alt = 1_050.0
        var carvingPhaseRad = 0.0

        suspend fun emitStep(
            horizSpeedMps: Double,
            deltaAltMeters: Double,
            nominalBearingDeg: Float,
            accuracyMeters: Float = 4.0f,
            carvingPeakG: Double = 0.0
        ) {
            val prevEpochMs = simulatedEpochMs
            simulatedEpochMs += 1_000L
            alt += deltaAltMeters

            val omega = (2.0 * PI) / FULL_CARVE_CYCLE_PERIOD_SEC
            val imuBatch: List<TurnAnalyzer.ImuSample>
            val instantaneousBearingDeg: Float

            if (carvingPeakG > 0.0 && horizSpeedMps > 1.0) {
                val (batch, nextPhase) = buildSyntheticCarvingBatch(
                    windowStartEpochMs = prevEpochMs,
                    nominalBearingDeg = nominalBearingDeg,
                    horizSpeedMps = horizSpeedMps,
                    peakG = carvingPeakG,
                    initialPhaseRad = carvingPhaseRad
                )
                imuBatch = batch
                carvingPhaseRad = nextPhase
                instantaneousBearingDeg = computeCarvingBearingDegrees(
                    nominalBearingDeg = nominalBearingDeg,
                    horizSpeedMps = horizSpeedMps,
                    peakG = carvingPeakG,
                    omegaRadSec = omega,
                    phaseRad = nextPhase
                )
            } else {
                carvingPhaseRad = 0.0
                imuBatch = emptyList()
                instantaneousBearingDeg = nominalBearingDeg
            }

            if (horizSpeedMps > 0.0) {
                val rad = Math.toRadians(instantaneousBearingDeg.toDouble())
                val dNorth = horizSpeedMps * cos(rad)
                val dEast = horizSpeedMps * sin(rad)
                val metersPerDegLat = 111_194.9266
                val metersPerDegLon = metersPerDegLat * cos(Math.toRadians(lat))
                lat += dNorth / metersPerDegLat
                lon += dEast / metersPerDegLon
            }

            val pressure = GeoMath.altitudeToHypsometricPressureHpa(
                altitudeMeters = alt,
                airTempKelvin = GeoMath.WINTER_FALLBACK_AIR_TEMP_KELVIN
            ).toFloat()

            emit(
                SimulatedTelemetrySample(
                    timestampEpochMs = simulatedEpochMs,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    horizontalAccuracyMeters = accuracyMeters,
                    speedMps = horizSpeedMps.toFloat(),
                    bearingDeg = instantaneousBearingDeg,
                    pressureHpa = pressure,
                    simulatedImuSamples = imuBatch,
                    hasDopplerSpeed = true,
                    speedAccuracyMps = 0.25f,
                    verticalAccuracyMeters = 6.0f
                )
            )
            delay(stepDelayMs)
        }

        while (currentCoroutineContext().isActive) {
            // 1. Lift queue at Biela Púť / Záhradky (45 simulated seconds = 4.5 s real time)
            repeat(45) {
                emitStep(horizSpeedMps = 0.28, deltaAltMeters = 0.0, nominalBearingDeg = 180f)
            }

            // 2. Chairlift ascent: 1050 m -> 1470 m (+420 m over 160 simulated seconds = 16 s real time)
            repeat(160) {
                emitStep(horizSpeedMps = 3.9, deltaAltMeters = 420.0 / 160.0, nominalBearingDeg = 180f)
            }

            // 3. Ski Run #1: 1470 m -> 1050 m (-420 m over 140 simulated seconds, carving 0.52–0.82 G)
            for (sec in 1..140) {
                val isSteepPitch = sec in 55..80
                val hSpeed = if (isSteepPitch) 18.6 else 13.8
                val peakG = if (isSteepPitch) 0.82 else 0.52
                emitStep(
                    horizSpeedMps = hSpeed,
                    deltaAltMeters = -420.0 / 140.0,
                    nominalBearingDeg = 0f,
                    carvingPeakG = peakG
                )
            }

            // 4. Second lift queue (40 simulated seconds -> triggers Run #1 TTS announcement & notification!)
            repeat(40) {
                emitStep(horizSpeedMps = 0.25, deltaAltMeters = 0.0, nominalBearingDeg = 185f)
            }

            // 5. Gondola to Chopok peak: 1050 m -> 2004 m (+954 m over 220 simulated seconds = 22 s real time)
            repeat(220) {
                emitStep(horizSpeedMps = 5.4, deltaAltMeters = 954.0 / 220.0, nominalBearingDeg = 185f)
            }

            // 6. Ski Run #2 from Chopok summit: 2004 m -> 1050 m (-954 m over 210 simulated seconds, carving 0.56–0.88 G)
            for (sec in 1..210) {
                val isSummitHeadwall = sec in 80..110
                val hSpeed = if (isSummitHeadwall) 20.2 else 14.5
                val peakG = if (isSummitHeadwall) 0.88 else 0.56
                emitStep(
                    horizSpeedMps = hSpeed,
                    deltaAltMeters = -954.0 / 210.0,
                    nominalBearingDeg = 5f,
                    carvingPeakG = peakG
                )
            }

            // 7. Chalet break (> 100 m away, 90 simulated seconds -> triggers Run #2 TTS after 20 simulated s!)
            repeat(30) {
                emitStep(horizSpeedMps = 0.65, deltaAltMeters = 0.0, nominalBearingDeg = 90f)
            }
            repeat(60) {
                emitStep(horizSpeedMps = 0.03, deltaAltMeters = 0.0, nominalBearingDeg = 90f)
            }
        }
    }

    private fun buildSyntheticCarvingBatch(
        windowStartEpochMs: Long,
        nominalBearingDeg: Float,
        horizSpeedMps: Double,
        peakG: Double,
        initialPhaseRad: Double
    ): Pair<List<TurnAnalyzer.ImuSample>, Double> {
        val samples = ArrayList<TurnAnalyzer.ImuSample>(IMU_HZ)
        val dtSec = 1.0 / IMU_HZ.toDouble()
        val omega = (2.0 * PI) / FULL_CARVE_CYCLE_PERIOD_SEC

        var phase = initialPhaseRad
        for (idx in 1..IMU_HZ) {
            phase += omega * dtSec
            val frameEpochMs = windowStartEpochMs + idx * (1_000L / IMU_HZ.toLong())
            val frameBearingDeg = computeCarvingBearingDegrees(
                nominalBearingDeg = nominalBearingDeg,
                horizSpeedMps = horizSpeedMps,
                peakG = peakG,
                omegaRadSec = omega,
                phaseRad = phase
            )
            val bearingRad = Math.toRadians(frameBearingDeg.toDouble())
            val rightUnitEast = cos(bearingRad)
            val rightUnitNorth = -sin(bearingRad)

            val lateralAccelMps2 = peakG * TurnAnalyzer.STANDARD_GRAVITY_MPS2 * sin(phase)
            val worldEast = lateralAccelMps2 * rightUnitEast
            val worldNorth = lateralAccelMps2 * rightUnitNorth
            val worldUp = 0.0

            // Rotate world ENU acceleration into tilted jacket-pocket phone body frame (inverse = conjugate quaternion)
            val (bodyX, bodyY, bodyZ) = TurnAnalyzer.rotateBodyToWorldEnu(
                vx = worldEast,
                vy = worldNorth,
                vz = worldUp,
                qxRaw = -POCKET_QUAT_X,
                qyRaw = -POCKET_QUAT_Y,
                qzRaw = -POCKET_QUAT_Z,
                qwRaw = POCKET_QUAT_W
            )

            samples.add(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = frameEpochMs,
                    linearAccelX = bodyX.toFloat(),
                    linearAccelY = bodyY.toFloat(),
                    linearAccelZ = bodyZ.toFloat(),
                    quatX = POCKET_QUAT_X.toFloat(),
                    quatY = POCKET_QUAT_Y.toFloat(),
                    quatZ = POCKET_QUAT_Z.toFloat(),
                    quatW = POCKET_QUAT_W.toFloat(),
                    bearingDeg = frameBearingDeg,
                    horizontalSpeedMps = horizSpeedMps.toFloat()
                )
            )
        }
        return samples to (phase % (2.0 * PI))
    }

    private fun computeCarvingBearingDegrees(
        nominalBearingDeg: Float,
        horizSpeedMps: Double,
        peakG: Double,
        omegaRadSec: Double,
        phaseRad: Double
    ): Float {
        // psi_dot = a_lat / v_h = (peakG * g_0 / v_h) * sin(phase)
        // -> psi(phase) = psi_0 - (peakG * g_0 / (v_h * omega)) * cos(phase)
        val peakAccelMps2 = peakG * TurnAnalyzer.STANDARD_GRAVITY_MPS2
        val maxYawSwingRad = (peakAccelMps2 / (horizSpeedMps.coerceAtLeast(3.0) * omegaRadSec))
            .coerceIn(0.0, 0.70)
        val deltaDeg = -Math.toDegrees(maxYawSwingRad * cos(phaseRad))
        val wrapped = ((nominalBearingDeg.toDouble() + deltaDeg) % 360.0 + 360.0) % 360.0
        return wrapped.toFloat()
    }

    companion object {
        private const val IMU_HZ = 25
        private const val FULL_CARVE_CYCLE_PERIOD_SEC = 4.4

        // Arbitrary tilted jacket-pocket unit quaternion (~38° pitch, -24° roll, 52° yaw)
        private const val POCKET_QUAT_X = 0.2887
        private const val POCKET_QUAT_Y = -0.1443
        private const val POCKET_QUAT_Z = 0.4082
        private const val POCKET_QUAT_W = 0.8539
    }
}
