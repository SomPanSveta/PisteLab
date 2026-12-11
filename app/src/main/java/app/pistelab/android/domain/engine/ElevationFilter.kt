package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.max

/**
 * Stateful & batch elevation fusion and calibrated terrain-slope filter implementing
 * `docs/SEGMENTATION_ENGINE.md` Sections 1 & 2:
 * 1. Rejects poor GPS fixes (`horizontalAccuracyMeters > 25.0f`, except the very first fix) and
 *    physically impossible speed jumps (`> 50.0 m/s`, i.e., 180 km/h).
 * 2. Fuses barometric pressure deltas (`pressureHpa`) with rate-limited GPS drift correction
 *    (`alpha = 0.02`, applied only when a genuine 3D GPS altitude fix is present).
 * 3. Falls back to a sliding median + exponential moving average (`alpha = 0.25`) when barometer
 *    data is unavailable.
 * 4. Computes calibrated terrain slope (`slopeDeg`) over a rolling 5-second spatial-temporal baseline
 *    requiring real horizontal ground displacement (`>= 8.0 m`) and forward speed (`>= 1.2 m/s`),
 *    eliminating false slope spikes (such as 1200% grade) when moving or gripping the phone in hand.
 */
class ElevationFilter(
    private val config: Config = Config()
) {

    data class Config(
        val maxHorizontalAccuracyMeters: Float = 25.0f,
        val maxFirstFixAccuracyMeters: Float = 100.0f,
        val maxSpeedJumpMps: Float = 50.0f,
        val baroGpsDriftAlpha: Double = 0.02,
        val maxGpsDriftStepPerSecondMeters: Double = 0.60,
        val maxBaroVerticalRateMps: Double = 25.0,
        val maxGpsVerticalRateMps: Double = 25.0,
        val goodGpsAccuracyForDriftCorrectionMeters: Float = 15.0f,
        val gpsFallbackMedianWindowSize: Int = 5,
        val gpsFallbackEmaAlpha: Double = 0.25,
        val slopeRollingWindowMs: Long = 5_000L,
        val slopeExtendedSkinningWindowMs: Long = 16_000L,
        val minSlopeHorizontalDistanceMeters: Double = 8.0,
        val minSlopeHorizontalSpeedMps: Double = 1.2,
        val minSkinningSlopeHorizontalSpeedMps: Double = 0.45,
        val minSkinningSlopeGainMeters: Double = 2.0,
        val maxTerrainSlopeDeg: Float = 60.0f,
        val slopeEmaAlpha: Float = 0.45f
    )

    private var lastAcceptedPoint: TrackPoint? = null
    private var currentFusedAltitudeMeters: Double = 0.0
    private var lastBaroStandardAltitudeMeters: Double? = null
    private var hasInitializedAltitude: Boolean = false
    private var initializedFromBaroOnly: Boolean = false
    private val recentGpsAltitudes = ArrayDeque<Double>()
    private val slopeWindowPoints = ArrayDeque<TrackPoint>()
    private var smoothedSlopeDeg: Float = 0f
    private var hasActiveSlopeMotion: Boolean = false

    fun reset() {
        lastAcceptedPoint = null
        currentFusedAltitudeMeters = 0.0
        lastBaroStandardAltitudeMeters = null
        hasInitializedAltitude = false
        initializedFromBaroOnly = false
        recentGpsAltitudes.clear()
        slopeWindowPoints.clear()
        smoothedSlopeDeg = 0f
        hasActiveSlopeMotion = false
    }

    fun filterAll(rawPoints: List<TrackPoint>): List<TrackPoint> {
        reset()
        if (rawPoints.isEmpty()) return emptyList()
        val sorted = if (isStrictlyIncreasing(rawPoints)) {
            rawPoints
        } else {
            rawPoints.sortedBy { it.timestampEpochMs }
        }
        val accepted = ArrayList<TrackPoint>(sorted.size)
        for (point in sorted) {
            val hasValidGpsAlt = point.gpsAltitudeMeters != 0.0
            val filtered = process(point, hasValidGpsAltitude = hasValidGpsAlt)
            if (filtered != null) {
                accepted.add(filtered)
            }
        }
        return accepted
    }

    fun process(
        rawPoint: TrackPoint,
        hasValidGpsAltitude: Boolean = true
    ): TrackPoint? {
        if (!isValidNumericSample(rawPoint)) return null

        val prev = lastAcceptedPoint
        val dtSec: Double
        val stepHorizMeters: Double

        if (prev == null) {
            if (rawPoint.horizontalAccuracyMeters > config.maxFirstFixAccuracyMeters) {
                return null
            }
            if (rawPoint.speedMps > config.maxSpeedJumpMps) {
                return null
            }
            dtSec = 1.0
            stepHorizMeters = 0.0
        } else {
            if (rawPoint.timestampEpochMs <= prev.timestampEpochMs) {
                return null
            }
            if (rawPoint.horizontalAccuracyMeters > config.maxHorizontalAccuracyMeters) {
                return null
            }
            if (rawPoint.speedMps > config.maxSpeedJumpMps) {
                return null
            }

            dtSec = (rawPoint.timestampEpochMs - prev.timestampEpochMs) / 1_000.0
            stepHorizMeters = GeoMath.haversineDistanceMeters(
                lat1 = prev.latitude,
                lon1 = prev.longitude,
                lat2 = rawPoint.latitude,
                lon2 = rawPoint.longitude
            )
            val impliedGroundSpeedMps = stepHorizMeters / dtSec
            if (impliedGroundSpeedMps > config.maxSpeedJumpMps) {
                return null
            }
        }

        val wasAltitudeInitializedBefore = hasInitializedAltitude
        val wasBaroOnlyBefore = initializedFromBaroOnly
        val fusedAltitude = computeFusedAltitude(
            point = rawPoint,
            dtSec = dtSec,
            hasValidGpsAltitude = hasValidGpsAltitude
        )

        val enriched = if (prev == null) {
            rawPoint.copy(
                fusedAltitudeMeters = fusedAltitude,
                speedMps = rawPoint.speedMps.coerceAtLeast(0f),
                verticalSpeedMps = 0f,
                slopeDeg = 0f
            )
        } else {
            // If 3D altitude only initialized or re-anchored from baro-only ISA on this step, suppress fake delta
            val reanchoredFromBaroOnly = wasBaroOnlyBefore && !initializedFromBaroOnly
            val deltaAlt = if ((!wasAltitudeInitializedBefore && hasInitializedAltitude) || reanchoredFromBaroOnly) {
                0.0
            } else {
                fusedAltitude - prev.fusedAltitudeMeters
            }
            val vSpeedMps = (deltaAlt / dtSec).toFloat()
            val effectiveSpeedMps = if (rawPoint.speedMps > 0f) {
                rawPoint.speedMps
            } else {
                (stepHorizMeters / dtSec).toFloat()
            }
            val calibratedSlopeDeg = computeCalibratedSlopeDegrees(
                timestampEpochMs = rawPoint.timestampEpochMs,
                latitude = rawPoint.latitude,
                longitude = rawPoint.longitude,
                fusedAltitudeMeters = fusedAltitude,
                wasAltitudeInitializedBefore = wasAltitudeInitializedBefore
            )
            val effectiveBearing = if (rawPoint.bearingDeg == 0f && stepHorizMeters > 0.5) {
                GeoMath.bearingDegrees(
                    prev.latitude,
                    prev.longitude,
                    rawPoint.latitude,
                    rawPoint.longitude
                )
            } else {
                rawPoint.bearingDeg
            }

            rawPoint.copy(
                fusedAltitudeMeters = fusedAltitude,
                speedMps = effectiveSpeedMps,
                bearingDeg = effectiveBearing,
                verticalSpeedMps = vSpeedMps,
                slopeDeg = calibratedSlopeDeg
            )
        }

        lastAcceptedPoint = enriched
        pushSlopeWindowPoint(enriched)
        return enriched
    }

    private fun computeCalibratedSlopeDegrees(
        timestampEpochMs: Long,
        latitude: Double,
        longitude: Double,
        fusedAltitudeMeters: Double,
        wasAltitudeInitializedBefore: Boolean
    ): Float {
        if (!wasAltitudeInitializedBefore || !hasInitializedAltitude) {
            resetSlopeMotion()
            return 0f
        }

        // Evict points older than the extended skinning baseline window (16s)
        while (slopeWindowPoints.size > 1 &&
            timestampEpochMs - slopeWindowPoints.first().timestampEpochMs > config.slopeExtendedSkinningWindowMs
        ) {
            slopeWindowPoints.removeFirst()
        }
        if (slopeWindowPoints.size == 1 &&
            timestampEpochMs - slopeWindowPoints.first().timestampEpochMs > 20_000L
        ) {
            slopeWindowPoints.clear()
        }

        if (slopeWindowPoints.isEmpty()) {
            resetSlopeMotion()
            return 0f
        }

        // Primary 5-second anchor for skiing / fast movement
        val primaryStartIndex = run {
            var idx = slopeWindowPoints.size - 1
            for (i in slopeWindowPoints.indices) {
                if (timestampEpochMs - slopeWindowPoints[i].timestampEpochMs <= config.slopeRollingWindowMs) {
                    idx = i
                    break
                }
            }
            idx
        }
        val primaryAnchor = slopeWindowPoints[primaryStartIndex]
        val primaryDtSec = (timestampEpochMs - primaryAnchor.timestampEpochMs) / 1_000.0
        val primaryChordMeters = if (primaryDtSec > 0.0) {
            GeoMath.haversineDistanceMeters(
                lat1 = primaryAnchor.latitude,
                lon1 = primaryAnchor.longitude,
                lat2 = latitude,
                lon2 = longitude
            )
        } else {
            0.0
        }
        val primarySpeedMps = if (primaryDtSec > 0.0) primaryChordMeters / primaryDtSec else 0.0

        val selectedStartIndex: Int
        val netChordHorizMeters: Double

        if (primaryDtSec > 0.0 &&
            primaryChordMeters >= config.minSlopeHorizontalDistanceMeters &&
            primarySpeedMps >= config.minSlopeHorizontalSpeedMps
        ) {
            selectedStartIndex = primaryStartIndex
            netChordHorizMeters = primaryChordMeters
        } else {
            // Extended 16-second uphill skinning baseline (>= 8 m displacement, >= 0.45 m/s, >= +2 m climb)
            val skinAnchor = slopeWindowPoints.first()
            val skinDtSec = (timestampEpochMs - skinAnchor.timestampEpochMs) / 1_000.0
            val skinChordMeters = if (skinDtSec > 0.0) {
                GeoMath.haversineDistanceMeters(
                    lat1 = skinAnchor.latitude,
                    lon1 = skinAnchor.longitude,
                    lat2 = latitude,
                    lon2 = longitude
                )
            } else {
                0.0
            }
            val skinSpeedMps = if (skinDtSec > 0.0) skinChordMeters / skinDtSec else 0.0
            val skinAltGain = fusedAltitudeMeters - skinAnchor.fusedAltitudeMeters
            if (skinDtSec > 0.0 &&
                skinChordMeters >= config.minSlopeHorizontalDistanceMeters &&
                skinSpeedMps >= config.minSkinningSlopeHorizontalSpeedMps &&
                skinAltGain >= config.minSkinningSlopeGainMeters
            ) {
                selectedStartIndex = 0
                netChordHorizMeters = skinChordMeters
            } else {
                resetSlopeMotion()
                return 0f
            }
        }

        val anchor = slopeWindowPoints[selectedStartIndex]
        var pathHorizMeters = 0.0
        var prevPt: TrackPoint = anchor
        for (idx in (selectedStartIndex + 1) until slopeWindowPoints.size) {
            val pt = slopeWindowPoints[idx]
            pathHorizMeters += GeoMath.haversineDistanceMeters(
                prevPt.latitude,
                prevPt.longitude,
                pt.latitude,
                pt.longitude
            )
            prevPt = pt
        }
        pathHorizMeters += GeoMath.haversineDistanceMeters(
            prevPt.latitude,
            prevPt.longitude,
            latitude,
            longitude
        )
        val effectiveHorizMeters = max(pathHorizMeters, netChordHorizMeters)
        val windowDeltaAlt = fusedAltitudeMeters - anchor.fusedAltitudeMeters

        val rawSlopeDeg = GeoMath.slopeDegrees(
            deltaAltMeters = windowDeltaAlt,
            horizontalDistanceMeters = effectiveHorizMeters
        ).coerceIn(0f, config.maxTerrainSlopeDeg)

        smoothedSlopeDeg = if (!hasActiveSlopeMotion) {
            hasActiveSlopeMotion = true
            rawSlopeDeg
        } else {
            val alpha = config.slopeEmaAlpha
            (alpha * rawSlopeDeg + (1f - alpha) * smoothedSlopeDeg)
                .coerceIn(0f, config.maxTerrainSlopeDeg)
        }
        return smoothedSlopeDeg
    }

    private fun pushSlopeWindowPoint(point: TrackPoint) {
        slopeWindowPoints.addLast(point)
        while (slopeWindowPoints.size > 1 &&
            point.timestampEpochMs - slopeWindowPoints.first().timestampEpochMs > config.slopeExtendedSkinningWindowMs
        ) {
            slopeWindowPoints.removeFirst()
        }
    }

    private fun resetSlopeMotion() {
        hasActiveSlopeMotion = false
        smoothedSlopeDeg = 0f
    }

    private fun computeFusedAltitude(
        point: TrackPoint,
        dtSec: Double,
        hasValidGpsAltitude: Boolean
    ): Double {
        if (hasValidGpsAltitude) {
            pushRecentGpsAltitude(point.gpsAltitudeMeters)
        }

        val pressure = point.pressureHpa
        if (pressure != null && pressure > 0f && pressure.isFinite()) {
            val baroStandardAlt = GeoMath.pressureToStandardAltitudeMeters(pressure.toDouble())
            if (!hasInitializedAltitude) {
                currentFusedAltitudeMeters = if (hasValidGpsAltitude) {
                    initializedFromBaroOnly = false
                    point.gpsAltitudeMeters
                } else {
                    initializedFromBaroOnly = true
                    baroStandardAlt
                }
                lastBaroStandardAltitudeMeters = baroStandardAlt
                hasInitializedAltitude = true
                return currentFusedAltitudeMeters
            }

            // Re-anchor cleanly once the first good 3D GPS fix arrives after a 2D baro-only start
            if (initializedFromBaroOnly &&
                hasValidGpsAltitude &&
                point.horizontalAccuracyMeters <= config.goodGpsAccuracyForDriftCorrectionMeters
            ) {
                currentFusedAltitudeMeters = point.gpsAltitudeMeters
                lastBaroStandardAltitudeMeters = baroStandardAlt
                initializedFromBaroOnly = false
                return currentFusedAltitudeMeters
            }

            val prevBaroAlt = lastBaroStandardAltitudeMeters
            val clampedDelta: Double
            val predictedAlt = if (prevBaroAlt != null) {
                val maxBaroStep = max(3.0, config.maxBaroVerticalRateMps * dtSec.coerceAtLeast(0.25))
                clampedDelta = (baroStandardAlt - prevBaroAlt).coerceIn(-maxBaroStep, maxBaroStep)
                currentFusedAltitudeMeters + clampedDelta
            } else {
                clampedDelta = 0.0
                currentFusedAltitudeMeters
            }
            lastBaroStandardAltitudeMeters = if (prevBaroAlt != null) {
                prevBaroAlt + clampedDelta
            } else {
                baroStandardAlt
            }

            currentFusedAltitudeMeters = if (
                hasValidGpsAltitude &&
                point.horizontalAccuracyMeters <= config.goodGpsAccuracyForDriftCorrectionMeters
            ) {
                val rawDriftPull = config.baroGpsDriftAlpha * (point.gpsAltitudeMeters - predictedAlt)
                val maxDriftStep = max(1.0, config.maxGpsDriftStepPerSecondMeters * dtSec.coerceAtLeast(1.0))
                predictedAlt + rawDriftPull.coerceIn(-maxDriftStep, maxDriftStep)
            } else {
                predictedAlt
            }
            return currentFusedAltitudeMeters
        }

        // Fallback when barometer is missing: sliding median + EMA (alpha = 0.25) over valid 3D GPS fixes
        lastBaroStandardAltitudeMeters = null
        if (!hasValidGpsAltitude && recentGpsAltitudes.isEmpty()) {
            return currentFusedAltitudeMeters
        }

        val medianGpsAlt = computeMedian(recentGpsAltitudes)
        if (!hasInitializedAltitude) {
            currentFusedAltitudeMeters = medianGpsAlt
            hasInitializedAltitude = true
        } else if (hasValidGpsAltitude) {
            val alpha = config.gpsFallbackEmaAlpha
            val rawTarget = alpha * medianGpsAlt + (1.0 - alpha) * currentFusedAltitudeMeters
            val maxGpsStep = max(3.0, config.maxGpsVerticalRateMps * dtSec.coerceAtLeast(0.25))
            val clampedStep = (rawTarget - currentFusedAltitudeMeters)
                .coerceIn(-maxGpsStep, maxGpsStep)
            currentFusedAltitudeMeters += clampedStep
        }
        return currentFusedAltitudeMeters
    }

    private fun pushRecentGpsAltitude(gpsAlt: Double) {
        if (recentGpsAltitudes.size >= config.gpsFallbackMedianWindowSize) {
            recentGpsAltitudes.removeFirst()
        }
        recentGpsAltitudes.addLast(gpsAlt)
    }

    private fun computeMedian(values: Collection<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            0.5 * (sorted[mid - 1] + sorted[mid])
        }
    }

    private fun isValidNumericSample(point: TrackPoint): Boolean {
        return point.latitude.isFinite() &&
            point.longitude.isFinite() &&
            point.latitude in -90.0..90.0 &&
            point.longitude in -180.0..180.0 &&
            point.gpsAltitudeMeters.isFinite() &&
            point.horizontalAccuracyMeters.isFinite() &&
            point.horizontalAccuracyMeters >= 0f &&
            point.speedMps.isFinite()
    }

    private fun isStrictlyIncreasing(points: List<TrackPoint>): Boolean {
        for (i in 1 until points.size) {
            if (points[i].timestampEpochMs < points[i - 1].timestampEpochMs) {
                return false
            }
        }
        return true
    }
}
