package app.pistelab.android.domain.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TurnAnalyzerTest {

    @Test
    fun `detects identical L and R turns and symmetry regardless of arbitrary 3D pocket orientation`() {
        val flatAnalyzer = TurnAnalyzer()
        val pocketAnalyzer = TurnAnalyzer()

        // Arbitrary tilted phone orientation in jacket pocket (pitch 68°, roll -43°, yaw 127°)
        val (qx, qy, qz, qw) = eulerToQuaternion(
            pitchDeg = 68.0,
            rollDeg = -43.0,
            yawDeg = 127.0
        )

        val bearingDeg = 180f // Skiing due South: right-hand lateral vector in ENU is (-1, 0, 0) = West
        val bearingRad = Math.toRadians(bearingDeg.toDouble())
        val rightEast = cos(bearingRad)
        val rightNorth = -sin(bearingRad)

        // 10 full sine cycles of 4.0 s each = 40.0 s (10 right turns + 10 left turns = 20 turns, 2.0 s each)
        val sampleRateHz = 50
        val totalSamples = 40 * sampleRateHz
        val baseMs = 1_765_353_600_000L

        for (i in 0..totalSamples) {
            val tSec = i.toDouble() / sampleRateHz.toDouble()
            val timestampMs = baseMs + (i * 20L)
            // Peak 0.65 G alternating right (+0.65 G) and left (-0.65 G)
            val lateralAccelMps2 = 0.65 * TurnAnalyzer.STANDARD_GRAVITY_MPS2 *
                sin((2.0 * PI * tSec) / 4.0)

            val worldEast = lateralAccelMps2 * rightEast
            val worldNorth = lateralAccelMps2 * rightNorth
            val worldUp = 0.0

            // Flat phone aligned with ENU (identity quaternion)
            flatAnalyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = timestampMs,
                    linearAccelX = worldEast.toFloat(),
                    linearAccelY = worldNorth.toFloat(),
                    linearAccelZ = worldUp.toFloat(),
                    quatX = 0f,
                    quatY = 0f,
                    quatZ = 0f,
                    quatW = 1f,
                    bearingDeg = bearingDeg
                )
            )

            // Pocket phone: body acceleration = inverse(q) * worldAcceleration
            val (bodyX, bodyY, bodyZ) = TurnAnalyzer.rotateBodyToWorldEnu(
                vx = worldEast,
                vy = worldNorth,
                vz = worldUp,
                qxRaw = -qx,
                qyRaw = -qy,
                qzRaw = -qz,
                qwRaw = qw
            )
            pocketAnalyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = timestampMs,
                    linearAccelX = bodyX.toFloat(),
                    linearAccelY = bodyY.toFloat(),
                    linearAccelZ = bodyZ.toFloat(),
                    quatX = qx.toFloat(),
                    quatY = qy.toFloat(),
                    quatZ = qz.toFloat(),
                    quatW = qw.toFloat(),
                    bearingDeg = bearingDeg
                )
            )
        }

        flatAnalyzer.flushPendingTurn()
        pocketAnalyzer.flushPendingTurn()

        val flatSummary = flatAnalyzer.summarizeAll()
        val pocketSummary = pocketAnalyzer.summarizeAll()

        assertEquals(20, flatSummary.turnCount)
        assertEquals(10, flatSummary.leftTurnCount)
        assertEquals(10, flatSummary.rightTurnCount)
        assertEquals(100.0f, flatSummary.turnSymmetryPct!!, 0.1f)

        assertEquals(flatSummary.turnCount, pocketSummary.turnCount)
        assertEquals(flatSummary.leftTurnCount, pocketSummary.leftTurnCount)
        assertEquals(flatSummary.rightTurnCount, pocketSummary.rightTurnCount)
        assertEquals(flatSummary.turnSymmetryPct!!, pocketSummary.turnSymmetryPct!!, 0.1f)
        assertEquals(flatSummary.maxLateralG!!, pocketSummary.maxLateralG!!, 0.01f)
        assertEquals(2.0f, pocketSummary.avgTurnDurationSec!!, 0.15f)
    }

    @Test
    fun `filters out 12 Hz high-frequency ice vibrations without counting false turns`() {
        val analyzer = TurnAnalyzer()
        val baseMs = 1_765_353_600_000L
        val sampleRateHz = 50

        // 15 seconds of 12 Hz ice chatter at 0.70 G raw amplitude while skiing straight North (0°)
        for (i in 0..(15 * sampleRateHz)) {
            val tSec = i.toDouble() / sampleRateHz.toDouble()
            val chatterMps2 = 0.70 * TurnAnalyzer.STANDARD_GRAVITY_MPS2 *
                sin(2.0 * PI * 12.0 * tSec)

            analyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = baseMs + i * 20L,
                    linearAccelX = chatterMps2.toFloat(),
                    linearAccelY = 0f,
                    linearAccelZ = 0f,
                    quatX = 0f,
                    quatY = 0f,
                    quatZ = 0f,
                    quatW = 1f,
                    bearingDeg = 0f
                )
            )
        }
        analyzer.flushPendingTurn()

        val summary = analyzer.summarizeAll()
        assertEquals(0, summary.turnCount)
        assertNull(summary.turnSymmetryPct)
    }

    @Test
    fun `computes L-R turn symmetry for asymmetric turns and drains 1s peak lateralG`() {
        val analyzer = TurnAnalyzer()
        var cursorMs = 1_765_353_600_000L

        fun feedHalfWaveTurn(sign: Int, peakG: Double, durationSec: Double) {
            val steps = (durationSec * 50.0).toInt()
            for (k in 1..steps) {
                cursorMs += 20L
                val frac = k.toDouble() / steps.toDouble()
                val g = sign * peakG * sin(PI * frac)
                val accelEast = g * TurnAnalyzer.STANDARD_GRAVITY_MPS2
                analyzer.processSample(
                    TurnAnalyzer.ImuSample(
                        timestampEpochMs = cursorMs,
                        linearAccelX = accelEast.toFloat(),
                        linearAccelY = 0f,
                        linearAccelZ = 0f,
                        quatX = 0f,
                        quatY = 0f,
                        quatZ = 0f,
                        quatW = 1f,
                        bearingDeg = 0f // Skiing North -> East (+X) is Right
                    )
                )
            }
        }

        // Feed 3 right turns (+0.60 G) interleaved with weak < 0.25 G left recoveries (-0.12 G),
        // plus 1 strong left turn (-0.60 G): total valid turns = 3 Right + 1 Left = 4 turns.
        // Symmetry = (1 - |1 - 3| / 4) * 100 = 50%
        feedHalfWaveTurn(sign = +1, peakG = 0.60, durationSec = 1.8)
        val peakWindow1 = analyzer.consumeWindowPeakLateralG()
        assertNotNull(peakWindow1)
        assertTrue(peakWindow1!! > 0.40f)
        assertNull(analyzer.consumeWindowPeakLateralG()) // drained until new IMU samples arrive

        feedHalfWaveTurn(sign = -1, peakG = 0.12, durationSec = 1.2) // below 0.25 G threshold -> ignored
        feedHalfWaveTurn(sign = +1, peakG = 0.62, durationSec = 1.8)
        feedHalfWaveTurn(sign = -1, peakG = 0.60, durationSec = 1.8) // valid left turn
        feedHalfWaveTurn(sign = +1, peakG = 0.58, durationSec = 1.8)
        // Brief opposite sign to close final lobe
        feedHalfWaveTurn(sign = -1, peakG = 0.08, durationSec = 0.4)
        analyzer.flushPendingTurn()

        val summary = analyzer.summarizeAll()
        assertEquals(4, summary.turnCount)
        assertEquals(1, summary.leftTurnCount)
        assertEquals(3, summary.rightTurnCount)
        assertEquals(50.0f, summary.turnSymmetryPct!!, 0.1f)
    }

    private fun eulerToQuaternion(
        pitchDeg: Double,
        rollDeg: Double,
        yawDeg: Double
    ): List<Double> {
        val pitch = Math.toRadians(pitchDeg) * 0.5
        val roll = Math.toRadians(rollDeg) * 0.5
        val yaw = Math.toRadians(yawDeg) * 0.5

        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val cr = cos(roll)
        val sr = sin(roll)

        val qw = cr * cp * cy + sr * sp * sy
        val qx = sr * cp * cy - cr * sp * sy
        val qy = cr * sp * cy + sr * cp * sy
        val qz = cr * cp * sy - sr * sp * cy
        return listOf(qx, qy, qz, qw)
    }
}
