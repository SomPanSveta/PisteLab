package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Random
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Deterministic 1 Hz synthetic ski-day telemetry generator for unit testing [ElevationFilter],
 * [SegmentationEngine], [MetricsCalculator], and [TrimProcessor].
 *
 * Default coordinates start at Jasná / Chopok North base (`48.9714° N, 19.5806° E`, `1050 m` ASL).
 */
class SyntheticSkiDayGenerator(
    private val sessionId: String = "synthetic-session-1",
    startEpochMs: Long = 1_765_353_600_000L,
    startLatitude: Double = 48.97140,
    startLongitude: Double = 19.58060,
    startAltitudeMeters: Double = 1_050.0,
    private val includeBarometer: Boolean = true,
    private val gpsAltitudeNoiseStdMeters: Double = 0.0,
    private val barometerDriftHpaPerHour: Double = 0.0,
    private val airTemperatureCelsius: Double = -3.0,
    seed: Long = 42L
) {

    private val random = Random(seed)
    private val initialEpochMs = startEpochMs

    var currentEpochMs: Long = startEpochMs
        private set
    var currentLat: Double = startLatitude
        private set
    var currentLon: Double = startLongitude
        private set
    var currentTrueAltMeters: Double = startAltitudeMeters
        private set

    private val rawPoints = ArrayList<TrackPoint>()
    private var nextPointId = 1L

    init {
        emitPoint(
            horizStepSpeedMps = 0.0,
            bearingDeg = 0f,
            accuracyMeters = 4.0f
        )
    }

    fun buildRawPoints(): List<TrackPoint> = rawPoints.toList()

    fun buildFilteredPoints(filter: ElevationFilter = ElevationFilter()): List<TrackPoint> =
        filter.filterAll(rawPoints)

    fun createBaseSession(title: String = "Synthetic Ski Day"): SkiSession = SkiSession(
        id = sessionId,
        title = title,
        resortName = "Jasná",
        mode = SkiMode.ALPINE,
        startTimeEpochMs = initialEpochMs,
        endTimeEpochMs = currentEpochMs,
        isRecording = false
    )

    /**
     * Appends a slow shuffle in a lift queue (`0.25 m/s` default) moving gently toward the lift
     * boarding gate within `< 60 m` of the upcoming `LIFT` start point.
     */
    fun appendQueue(
        durationSec: Int,
        creepSpeedMps: Double = 0.25,
        bearingDeg: Float = 180f
    ): SyntheticSkiDayGenerator {
        repeat(durationSec) {
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = creepSpeedMps,
                deltaAltMeters = 0.0,
                bearingDeg = bearingDeg
            )
        }
        return this
    }

    /**
     * Appends a steady chairlift / gondola ascent with an optional mid-ride lift stop (`IDLE`).
     */
    fun appendLift(
        durationSec: Int,
        elevationGainMeters: Double,
        horizSpeedMps: Double = 3.8,
        bearingDeg: Float = 180f,
        midStopAfterSec: Int? = null,
        midStopDurationSec: Int = 0
    ): SyntheticSkiDayGenerator {
        require(durationSec > 0)
        val climbRateMps = elevationGainMeters / durationSec.toDouble()

        for (sec in 1..durationSec) {
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = horizSpeedMps,
                deltaAltMeters = climbRateMps,
                bearingDeg = bearingDeg
            )
            if (midStopAfterSec != null && sec == midStopAfterSec && midStopDurationSec > 0) {
                repeat(midStopDurationSec) {
                    advancePosition(
                        dtSec = 1.0,
                        horizSpeedMps = 0.02,
                        deltaAltMeters = 0.0,
                        bearingDeg = bearingDeg
                    )
                }
            }
        }
        return this
    }

    /**
     * Appends an alpine ski descent with optional mid-run pause and optional short uphill roller.
     */
    fun appendSkiRun(
        activeDurationSec: Int,
        elevationLossMeters: Double,
        cruiseHorizSpeedMps: Double = 13.5,
        peakHorizSpeedMps: Double = cruiseHorizSpeedMps,
        bearingDeg: Float = 0f,
        midPauseAfterSec: Int? = null,
        midPauseDurationSec: Int = 0,
        uphillRollerAfterSec: Int? = null,
        uphillRollerDurationSec: Int = 0,
        uphillRollerGainMeters: Double = 0.0
    ): SyntheticSkiDayGenerator {
        require(activeDurationSec > 0)
        val totalDescentToDistribute = elevationLossMeters + uphillRollerGainMeters
        val descentRateMps = totalDescentToDistribute / activeDurationSec.toDouble()
        val peakStart = (activeDurationSec * 0.4).toInt()
        val peakEnd = (activeDurationSec * 0.55).toInt().coerceAtLeast(peakStart + 4)

        for (sec in 1..activeDurationSec) {
            val hSpeed = if (sec in peakStart..peakEnd) {
                peakHorizSpeedMps
            } else {
                cruiseHorizSpeedMps
            }
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = hSpeed,
                deltaAltMeters = -descentRateMps,
                bearingDeg = bearingDeg
            )

            if (uphillRollerAfterSec != null &&
                sec == uphillRollerAfterSec &&
                uphillRollerDurationSec > 0
            ) {
                val rollerClimbRate = uphillRollerGainMeters / uphillRollerDurationSec.toDouble()
                repeat(uphillRollerDurationSec) {
                    advancePosition(
                        dtSec = 1.0,
                        horizSpeedMps = 3.2,
                        deltaAltMeters = rollerClimbRate,
                        bearingDeg = bearingDeg
                    )
                }
            }

            if (midPauseAfterSec != null && sec == midPauseAfterSec && midPauseDurationSec > 0) {
                repeat(midPauseDurationSec) {
                    advancePosition(
                        dtSec = 1.0,
                        horizSpeedMps = 0.0,
                        deltaAltMeters = 0.0,
                        bearingDeg = bearingDeg
                    )
                }
            }
        }
        return this
    }

    /**
     * Appends a chalet / lodge rest break positioned safely outside the 100 m lift-queue radius.
     */
    fun appendLodgeBreak(
        durationSec: Int,
        walkToLodgeMeters: Double = 180.0,
        bearingDeg: Float = 90f
    ): SyntheticSkiDayGenerator {
        if (walkToLodgeMeters > 0.0) {
            val walkSpeed = 0.7
            val walkSec = (walkToLodgeMeters / walkSpeed).toInt().coerceAtLeast(1)
            val stepMeters = walkToLodgeMeters / walkSec.toDouble()
            repeat(walkSec) {
                advancePosition(
                    dtSec = 1.0,
                    horizSpeedMps = stepMeters,
                    deltaAltMeters = 0.0,
                    bearingDeg = bearingDeg
                )
            }
            val remainingRestSec = (durationSec - walkSec).coerceAtLeast(1)
            repeat(remainingRestSec) {
                advancePosition(
                    dtSec = 1.0,
                    horizSpeedMps = 0.02,
                    deltaAltMeters = 0.0,
                    bearingDeg = bearingDeg
                )
            }
        } else {
            repeat(durationSec) {
                advancePosition(
                    dtSec = 1.0,
                    horizSpeedMps = 0.02,
                    deltaAltMeters = 0.0,
                    bearingDeg = bearingDeg
                )
            }
        }
        return this
    }

    /**
     * Appends a short flat/gentle ski transfer (e.g. parking lot to ticket office, `< 25 m` drop).
     */
    fun appendShortTransfer(
        durationSec: Int,
        elevationLossMeters: Double,
        horizDistanceMeters: Double,
        bearingDeg: Float = 45f
    ): SyntheticSkiDayGenerator {
        require(durationSec > 0)
        val hSpeed = horizDistanceMeters / durationSec.toDouble()
        val dAlt = -elevationLossMeters / durationSec.toDouble()
        repeat(durationSec) {
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = hSpeed,
                deltaAltMeters = dAlt,
                bearingDeg = bearingDeg
            )
        }
        return this
    }

    /**
     * Appends a stationary pause in place (`0.0 m/s`).
     */
    fun appendStandstill(durationSec: Int): SyntheticSkiDayGenerator {
        repeat(durationSec) {
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = 0.0,
                deltaAltMeters = 0.0,
                bearingDeg = 0f
            )
        }
        return this
    }

    /**
     * Appends a high-speed car drive (`default 25 m/s = 90 km/h`) along a flat/gently sloping
     * valley road (`abs(slopeDeg) < 4°`), preceded by realistic acceleration from standstill.
     */
    fun appendCarDrive(
        durationSec: Int = 300,
        cruiseSpeedMps: Double = 25.0,
        totalElevationDropMeters: Double = 45.0,
        bearingDeg: Float = 15f,
        rampUpSec: Int = 8
    ): SyntheticSkiDayGenerator {
        require(durationSec > rampUpSec)
        val dropPerSec = totalElevationDropMeters / durationSec.toDouble()

        for (sec in 1..durationSec) {
            val fraction = if (sec <= rampUpSec) {
                sec.toDouble() / rampUpSec.toDouble()
            } else {
                1.0
            }
            val hSpeed = cruiseSpeedMps * fraction
            advancePosition(
                dtSec = 1.0,
                horizSpeedMps = hSpeed,
                deltaAltMeters = -dropPerSec * fraction,
                bearingDeg = bearingDeg
            )
        }
        return this
    }

    /**
     * Injects a raw point directly (useful for testing bad accuracy or impossible teleport jumps).
     */
    fun injectRawPoint(point: TrackPoint): SyntheticSkiDayGenerator {
        rawPoints.add(point)
        currentEpochMs = point.timestampEpochMs
        return this
    }

    private fun advancePosition(
        dtSec: Double,
        horizSpeedMps: Double,
        deltaAltMeters: Double,
        bearingDeg: Float
    ) {
        currentEpochMs += (dtSec * 1_000.0).toLong()
        currentTrueAltMeters += deltaAltMeters

        val distanceMeters = horizSpeedMps * dtSec
        if (distanceMeters > 0.0) {
            val bearingRad = Math.toRadians(bearingDeg.toDouble())
            val dNorthMeters = distanceMeters * cos(bearingRad)
            val dEastMeters = distanceMeters * sin(bearingRad)

            val metersPerDegLat = 111_194.9266
            val metersPerDegLon = metersPerDegLat * cos(Math.toRadians(currentLat))

            currentLat += dNorthMeters / metersPerDegLat
            currentLon += dEastMeters / metersPerDegLon
        }

        val speed3dMps = hypot(horizSpeedMps, deltaAltMeters / dtSec)
        emitPoint(
            horizStepSpeedMps = speed3dMps,
            bearingDeg = bearingDeg,
            accuracyMeters = 4.5f
        )
    }

    private fun emitPoint(
        horizStepSpeedMps: Double,
        bearingDeg: Float,
        accuracyMeters: Float
    ) {
        val gpsNoise = if (gpsAltitudeNoiseStdMeters > 0.0) {
            random.nextGaussian() * gpsAltitudeNoiseStdMeters
        } else {
            0.0
        }
        val noisyGpsAlt = currentTrueAltMeters + gpsNoise

        val pressureHpa = if (includeBarometer) {
            val elapsedHours = (currentEpochMs - initialEpochMs) / 3_600_000.0
            val weatherDriftHpa = barometerDriftHpaPerHour * elapsedHours
            val airTempK = airTemperatureCelsius + GeoMath.CELSIUS_TO_KELVIN_OFFSET
            (GeoMath.altitudeToHypsometricPressureHpa(currentTrueAltMeters, airTempK) + weatherDriftHpa).toFloat()
        } else {
            null
        }

        rawPoints.add(
            TrackPoint(
                id = nextPointId++,
                sessionId = sessionId,
                timestampEpochMs = currentEpochMs,
                latitude = currentLat,
                longitude = currentLon,
                gpsAltitudeMeters = noisyGpsAlt,
                fusedAltitudeMeters = noisyGpsAlt,
                horizontalAccuracyMeters = accuracyMeters,
                speedMps = horizStepSpeedMps.toFloat(),
                bearingDeg = bearingDeg,
                pressureHpa = pressureHpa,
                verticalSpeedMps = 0f,
                slopeDeg = 0f
            )
        )
    }
}
