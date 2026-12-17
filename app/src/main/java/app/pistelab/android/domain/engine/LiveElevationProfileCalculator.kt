package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Pure-Kotlin SI summary of the live ski day's elevation profile, min/max altitude, and max slope.
 * Strictly zero `android.*` dependencies.
 */
data class LiveDayProfileSummary(
    val minAltitudeMeters: Double? = null,
    val maxAltitudeMeters: Double? = null,
    val maxSlopeDegrees: Float? = null,
    val elevationSamplesMeters: List<Float> = emptyList()
)

object LiveElevationProfileCalculator {

    private const val DEFAULT_MAX_SAMPLES = 72
    private const val MIN_HORIZ_METERS_FOR_SLOPE = 8.0
    private const val MIN_DT_MS_FOR_SLOPE = 1_000L
    private const val MAX_DT_MS_FOR_SLOPE = 15_000L
    private const val MAX_REALISTIC_SLOPE_DEG = 65.0
    private const val MIN_VALID_ALTITUDE_METERS = -500.0
    private const val MAX_VALID_ALTITUDE_METERS = 9_000.0

    fun calculate(
        points: List<TrackPoint>,
        currentAltitudeMeters: Double? = null,
        currentSlopeDeg: Float? = null,
        maxSamples: Int = DEFAULT_MAX_SAMPLES
    ): LiveDayProfileSummary {
        var minAlt = Double.POSITIVE_INFINITY
        var maxAlt = Double.NEGATIVE_INFINITY
        val validAltitudes = ArrayList<Float>(points.size + 1)

        for (p in points) {
            val alt = p.fusedAltitudeMeters
            if (isValidAltitude(alt)) {
                if (alt < minAlt) minAlt = alt
                if (alt > maxAlt) maxAlt = alt
                validAltitudes.add(alt.toFloat())
            }
        }

        if (currentAltitudeMeters != null && isValidAltitude(currentAltitudeMeters)) {
            if (currentAltitudeMeters < minAlt) minAlt = currentAltitudeMeters
            if (currentAltitudeMeters > maxAlt) maxAlt = currentAltitudeMeters
            if (validAltitudes.isEmpty()) {
                validAltitudes.add(currentAltitudeMeters.toFloat())
            }
        }

        var maxSlope = currentSlopeDeg
            ?.takeIf { it.isFinite() && it > 0f && it <= MAX_REALISTIC_SLOPE_DEG.toFloat() }
            ?: 0f

        var prev: TrackPoint? = null
        for (p in points) {
            val pointSlope = abs(p.slopeDeg)
            if (pointSlope.isFinite() && pointSlope <= MAX_REALISTIC_SLOPE_DEG.toFloat() && pointSlope > maxSlope) {
                maxSlope = pointSlope
            }
            val last = prev
            if (last != null && isValidAltitude(last.fusedAltitudeMeters) && isValidAltitude(p.fusedAltitudeMeters)) {
                val dtMs = p.timestampEpochMs - last.timestampEpochMs
                if (dtMs in MIN_DT_MS_FOR_SLOPE..MAX_DT_MS_FOR_SLOPE) {
                    val horizMeters = GeoMath.haversineDistanceMeters(
                        last.latitude,
                        last.longitude,
                        p.latitude,
                        p.longitude
                    )
                    if (horizMeters >= MIN_HORIZ_METERS_FOR_SLOPE) {
                        val dAlt = abs(p.fusedAltitudeMeters - last.fusedAltitudeMeters)
                        val slopeDeg = atan2(dAlt, horizMeters) * (180.0 / PI)
                        if (slopeDeg.isFinite() && slopeDeg <= MAX_REALISTIC_SLOPE_DEG) {
                            val slopeFloat = slopeDeg.toFloat()
                            if (slopeFloat > maxSlope) {
                                maxSlope = slopeFloat
                            }
                        }
                    }
                }
            }
            prev = p
        }

        val samples = downsamplePreservingExtrema(validAltitudes, maxSamples.coerceAtLeast(2))

        return LiveDayProfileSummary(
            minAltitudeMeters = minAlt.takeIf { it.isFinite() },
            maxAltitudeMeters = maxAlt.takeIf { it.isFinite() },
            maxSlopeDegrees = maxSlope.takeIf { it >= 1f },
            elevationSamplesMeters = samples
        )
    }

    private fun isValidAltitude(meters: Double): Boolean =
        meters.isFinite() && meters in MIN_VALID_ALTITUDE_METERS..MAX_VALID_ALTITUDE_METERS

    /**
     * Downsamples [values] to at most [maxSamples] while preserving the first point, last point,
     * and local lift-peak / valley-floor extrema so the sawtooth ski-day profile stays crisp.
     */
    private fun downsamplePreservingExtrema(values: List<Float>, maxSamples: Int): List<Float> {
        if (values.size <= maxSamples) return values
        val out = ArrayList<Float>(maxSamples)
        out.add(values.first())

        val innerSlots = (maxSamples - 2).coerceAtLeast(1)
        val bucketCount = (innerSlots / 2).coerceAtLeast(1)
        val innerSize = values.size - 2

        for (b in 0 until bucketCount) {
            val startIdx = 1 + ((b.toLong() * innerSize) / bucketCount).toInt()
            val endIdx = (1 + (((b + 1).toLong() * innerSize) / bucketCount).toInt())
                .coerceAtMost(values.size - 1)
            if (startIdx >= endIdx) continue

            var minIdx = startIdx
            var maxIdx = startIdx
            var minVal = values[startIdx]
            var maxVal = values[startIdx]
            for (i in (startIdx + 1) until endIdx) {
                val v = values[i]
                if (v < minVal) {
                    minVal = v
                    minIdx = i
                }
                if (v > maxVal) {
                    maxVal = v
                    maxIdx = i
                }
            }
            if (minIdx == maxIdx) {
                out.add(values[minIdx])
            } else if (minIdx < maxIdx) {
                out.add(values[minIdx])
                out.add(values[maxIdx])
            } else {
                out.add(values[maxIdx])
                out.add(values[minIdx])
            }
        }

        out.add(values.last())
        return if (out.size > maxSamples) {
            val step = (out.size - 1).toDouble() / (maxSamples - 1)
            List(maxSamples) { i -> out[(i * step).roundToInt().coerceIn(0, out.lastIndex)] }
        } else {
            out
        }
    }
}
