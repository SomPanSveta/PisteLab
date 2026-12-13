package app.pistelab.android.domain.replay

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-domain replay timeline builder and frame interpolator (zero `android.*` imports, strictly
 * SI units).
 *
 * Converts raw [SkiSession] trackpoints (full day or single run / full-descent group) into a
 * normalized, monotonically ordered [ReplayTimeline] with smooth heading continuity across the
 * `359° -> 1°` wrap boundary, cumulative vertical drop & horizontal distance, and 2D/3D flyover
 * camera follow framing.
 */
object ReplayTimelineEngine {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val MIN_HEADING_STEP_METERS = 1.5
    private const val MIN_ALTITUDE_DROP_DEADBAND_M = 0.25
    private const val HEADING_SMOOTHING_ALPHA = 0.35f

    /**
     * Real-time base playback duration is preserved for short/normal runs (up to 60 s) and
     * normalized to a 60 s base window for multi-hour ski days so `1x`..`16x` speeds feel fluid.
     */
    const val MIN_BASE_PLAYBACK_DURATION_MS = 8_000L
    const val MAX_BASE_PLAYBACK_DURATION_MS = 60_000L

    private const val PITCH_3D_FLYOVER_DEG = 56.0
    private const val PITCH_2D_TOP_DOWN_DEG = 0.0
    private const val CAMERA_LOOKAHEAD_FRACTION_3D = 0.025f
    private const val CAMERA_FORWARD_OFFSET_METERS_3D = 65.0

    fun buildFromSession(
        session: SkiSession,
        allPoints: List<TrackPoint>,
        segments: List<SessionSegment>,
        targetSegmentId: String? = null,
        targetSegmentIds: Set<String> = emptySet()
    ): ReplayTimeline {
        val effectiveTargetIds = when {
            targetSegmentIds.isNotEmpty() -> targetSegmentIds
            !targetSegmentId.isNullOrBlank() -> setOf(targetSegmentId)
            else -> emptySet()
        }

        if (effectiveTargetIds.isNotEmpty()) {
            val matchedSegments = segments
                .filter { it.id in effectiveTargetIds }
                .sortedBy { it.startTimeEpochMs }
            if (matchedSegments.isNotEmpty()) {
                val rangeStart = matchedSegments.first().startTimeEpochMs
                val rangeEnd = matchedSegments.last().endTimeEpochMs
                val sliced = sliceTrackPoints(
                    allPoints = allPoints,
                    startEpochMs = rangeStart,
                    endEpochMs = rangeEnd
                )
                return buildTimeline(
                    rawPoints = sliced,
                    segments = matchedSegments,
                    isSingleRun = true
                )
            }
        }

        val trimStart = session.trimStartTimeMs
        val trimEnd = session.trimEndTimeMs
        val activePoints = if (trimStart != null || trimEnd != null) {
            val lo = trimStart ?: Long.MIN_VALUE
            val hi = trimEnd ?: Long.MAX_VALUE
            allPoints.filter { it.timestampEpochMs in lo..hi }
        } else {
            allPoints
        }

        return buildTimeline(
            rawPoints = activePoints,
            segments = segments,
            isSingleRun = false
        )
    }

    fun buildFromSegment(
        segment: SessionSegment,
        allPoints: List<TrackPoint>
    ): ReplayTimeline {
        val sliced = sliceTrackPoints(
            allPoints = allPoints,
            startEpochMs = segment.startTimeEpochMs,
            endEpochMs = segment.endTimeEpochMs
        )
        return buildTimeline(
            rawPoints = sliced,
            segments = listOf(segment),
            isSingleRun = true
        )
    }

    /**
     * Advances playback progress `[0f..1f]` given elapsed wall-clock milliseconds and speed.
     */
    fun advanceProgress(
        timeline: ReplayTimeline,
        currentProgress: Float,
        deltaWallMs: Long,
        speed: ReplayPlaybackSpeed
    ): Float {
        if (!timeline.isPlayable || deltaWallMs <= 0L) {
            return currentProgress.coerceIn(0f, 1f)
        }
        val baseDuration = timeline.effectiveBaseDurationMs.coerceAtLeast(1L).toDouble()
        val deltaProgress = (deltaWallMs.toDouble() * speed.multiplier.toDouble()) / baseDuration
        return (currentProgress.coerceIn(0f, 1f).toDouble() + deltaProgress)
            .toFloat()
            .coerceIn(0f, 1f)
    }

    /**
     * Computes an interpolated [ReplayFrame] at any normalized [progress] in `0f..1f`.
     */
    fun sampleAt(
        timeline: ReplayTimeline,
        progress: Float,
        is3dFlyover: Boolean = true
    ): ReplayFrame? {
        val samples = timeline.samples
        if (samples.isEmpty()) return null

        val p = progress.coerceIn(0f, 1f)
        if (samples.size == 1) {
            val only = samples.first()
            return ReplayFrame(
                progress = p,
                elapsedMs = 0L,
                timestampEpochMs = only.timestampEpochMs,
                latitude = only.latitude,
                longitude = only.longitude,
                altitudeMeters = only.altitudeMeters,
                speedMps = only.speedMps,
                headingDeg = only.headingDeg,
                lateralG = only.lateralG,
                heartRateBpm = only.heartRateBpm,
                cumulativeVerticalDropMeters = only.cumulativeVerticalDropMeters,
                cumulativeDistanceMeters = only.cumulativeDistanceMeters,
                activityState = only.activityState,
                activeTrailIndex = 0,
                cameraTarget = computeCameraTarget(
                    latitude = only.latitude,
                    longitude = only.longitude,
                    headingDeg = only.headingDeg,
                    speedMps = only.speedMps,
                    isSingleRun = timeline.isSingleRun,
                    is3dFlyover = is3dFlyover
                )
            )
        }

        // Binary search for bracketing samples where samples[idx].normalizedProgress <= p
        val lowerIdx = findLowerSampleIndex(samples, p)
        val upperIdx = min(lowerIdx + 1, samples.lastIndex)
        val a = samples[lowerIdx]
        val b = samples[upperIdx]

        val span = b.normalizedProgress - a.normalizedProgress
        val t = if (span <= 1e-7f || lowerIdx == upperIdx) {
            0f
        } else {
            ((p - a.normalizedProgress) / span).coerceIn(0f, 1f)
        }

        val lat = lerpDouble(a.latitude, b.latitude, t)
        val lon = lerpDouble(a.longitude, b.longitude, t)
        val alt = lerpDouble(a.altitudeMeters, b.altitudeMeters, t)
        val speed = lerpFloat(a.speedMps, b.speedMps, t)
        val heading = interpolateAngleDegrees(a.headingDeg, b.headingDeg, t)
        val elapsedMs = lerpLong(a.elapsedMs, b.elapsedMs, t)
        val timestampMs = lerpLong(a.timestampEpochMs, b.timestampEpochMs, t)
        val cumDrop = lerpDouble(a.cumulativeVerticalDropMeters, b.cumulativeVerticalDropMeters, t)
        val cumDist = lerpDouble(a.cumulativeDistanceMeters, b.cumulativeDistanceMeters, t)
        val lateralG = interpolateNullableFloat(a.lateralG, b.lateralG, t)
        val heartRate = interpolateNullableInt(a.heartRateBpm, b.heartRateBpm, t)
        val state = if (t < 0.5f) a.activityState else b.activityState

        // Look slightly ahead for smoother 3D camera bearing anticipation on turns
        val cameraHeading = if (is3dFlyover) {
            val aheadProgress = (p + CAMERA_LOOKAHEAD_FRACTION_3D).coerceAtMost(1f)
            val aheadIdx = findLowerSampleIndex(samples, aheadProgress)
            val aheadHeading = samples[aheadIdx].headingDeg
            interpolateAngleDegrees(heading, aheadHeading, 0.45f)
        } else {
            0f
        }

        val cameraTarget = computeCameraTarget(
            latitude = lat,
            longitude = lon,
            headingDeg = cameraHeading,
            speedMps = speed,
            isSingleRun = timeline.isSingleRun,
            is3dFlyover = is3dFlyover
        )

        return ReplayFrame(
            progress = p,
            elapsedMs = elapsedMs,
            timestampEpochMs = timestampMs,
            latitude = lat,
            longitude = lon,
            altitudeMeters = alt,
            speedMps = speed,
            headingDeg = heading,
            lateralG = lateralG,
            heartRateBpm = heartRate,
            cumulativeVerticalDropMeters = cumDrop,
            cumulativeDistanceMeters = cumDist,
            activityState = state,
            activeTrailIndex = lowerIdx,
            cameraTarget = cameraTarget
        )
    }

    /**
     * Shortest-arc angular interpolation in degrees `[0f, 360f)` so `359° -> 1°` passes smoothly
     * through `0°` rather than spinning backwards through `180°`.
     */
    fun interpolateAngleDegrees(fromDeg: Float, toDeg: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        val start = normalizeAngleDegrees(fromDeg)
        val end = normalizeAngleDegrees(toDeg)
        val delta = shortestAngleDeltaDegrees(start, end)
        return normalizeAngleDegrees(start + delta * t)
    }

    fun shortestAngleDeltaDegrees(fromDeg: Float, toDeg: Float): Float {
        val raw = (normalizeAngleDegrees(toDeg) - normalizeAngleDegrees(fromDeg) + 540f) % 360f - 180f
        return if (raw == -180f) 180f else raw
    }

    fun normalizeAngleDegrees(deg: Float): Float {
        if (!deg.isFinite()) return 0f
        val mod = deg % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    fun computeCameraTarget(
        latitude: Double,
        longitude: Double,
        headingDeg: Float,
        speedMps: Float,
        isSingleRun: Boolean,
        is3dFlyover: Boolean
    ): ReplayCameraTarget {
        val clampedSpeed = speedMps.coerceIn(0f, 40f)
        val speedZoomOffset = (clampedSpeed / 40f) * 0.65
        val baseZoom = when {
            isSingleRun && is3dFlyover -> 15.6 - speedZoomOffset
            isSingleRun && !is3dFlyover -> 14.8 - speedZoomOffset * 0.5
            is3dFlyover -> 14.6 - speedZoomOffset
            else -> 13.8 - speedZoomOffset * 0.5
        }.coerceIn(11.5, 16.5)

        if (!is3dFlyover) {
            return ReplayCameraTarget(
                latitude = latitude,
                longitude = longitude,
                bearingDeg = 0.0,
                pitchDeg = PITCH_2D_TOP_DOWN_DEG,
                zoom = baseZoom
            )
        }

        val normalizedHeading = normalizeAngleDegrees(headingDeg).toDouble()
        val (offsetLat, offsetLon) = offsetCoordinate(
            latitude = latitude,
            longitude = longitude,
            bearingDeg = normalizedHeading,
            distanceMeters = if (isSingleRun) CAMERA_FORWARD_OFFSET_METERS_3D else CAMERA_FORWARD_OFFSET_METERS_3D * 1.35
        )
        return ReplayCameraTarget(
            latitude = offsetLat,
            longitude = offsetLon,
            bearingDeg = normalizedHeading,
            pitchDeg = PITCH_3D_FLYOVER_DEG,
            zoom = baseZoom
        )
    }

    private fun buildTimeline(
        rawPoints: List<TrackPoint>,
        segments: List<SessionSegment>,
        isSingleRun: Boolean
    ): ReplayTimeline {
        val validSorted = rawPoints
            .filter { it.latitude.isFinite() && it.longitude.isFinite() }
            .sortedBy { it.timestampEpochMs }
            .deduplicateByTimestamp()

        if (validSorted.isEmpty()) {
            return ReplayTimeline(
                samples = emptyList(),
                totalDurationMs = 0L,
                effectiveBaseDurationMs = MIN_BASE_PLAYBACK_DURATION_MS,
                totalDistanceMeters = 0.0,
                totalVerticalDropMeters = 0.0,
                maxSpeedMps = 0f,
                maxAltitudeMeters = 0.0,
                minAltitudeMeters = 0.0,
                hasLateralG = false,
                hasHeartRate = false,
                isSingleRun = isSingleRun
            )
        }

        val sortedSegments = segments.sortedBy { it.startTimeEpochMs }
        val firstTs = validSorted.first().timestampEpochMs
        val lastTs = validSorted.last().timestampEpochMs
        val totalDurationMs = (lastTs - firstTs).coerceAtLeast(0L)

        // Compute raw headings from GPS geometry where displacement is meaningful
        val rawHeadings = FloatArray(validSorted.size)
        for (i in validSorted.indices) {
            val pt = validSorted[i]
            val fallback = normalizeAngleDegrees(pt.bearingDeg)
            val computed = when {
                i < validSorted.lastIndex -> {
                    val next = validSorted[i + 1]
                    val dist = haversineMeters(pt.latitude, pt.longitude, next.latitude, next.longitude)
                    if (dist >= MIN_HEADING_STEP_METERS) {
                        computeBearingDegrees(pt.latitude, pt.longitude, next.latitude, next.longitude)
                    } else if (i > 0) {
                        rawHeadings[i - 1]
                    } else {
                        fallback
                    }
                }
                i > 0 -> rawHeadings[i - 1]
                else -> fallback
            }
            rawHeadings[i] = computed
        }

        // Smooth headings with shortest-arc EMA so 3D camera rotation glides cleanly through turns
        val smoothedHeadings = FloatArray(validSorted.size)
        smoothedHeadings[0] = rawHeadings[0]
        for (i in 1 until validSorted.size) {
            smoothedHeadings[i] = interpolateAngleDegrees(
                fromDeg = smoothedHeadings[i - 1],
                toDeg = rawHeadings[i],
                fraction = HEADING_SMOOTHING_ALPHA
            )
        }

        val samples = ArrayList<ReplaySamplePoint>(validSorted.size)
        var cumDistance = 0.0
        var cumVerticalDrop = 0.0
        var maxSpeed = 0f
        var maxAlt = Double.NEGATIVE_INFINITY
        var minAlt = Double.POSITIVE_INFINITY
        var hasLateralG = false
        var hasHeartRate = false
        var segmentCursor = 0

        for (i in validSorted.indices) {
            val pt = validSorted[i]
            val alt = sanitizeAltitude(pt)
            if (i > 0) {
                val prev = validSorted[i - 1]
                val prevAlt = sanitizeAltitude(prev)
                val stepDist = haversineMeters(prev.latitude, prev.longitude, pt.latitude, pt.longitude)
                if (stepDist.isFinite() && stepDist >= 0.0) {
                    cumDistance += stepDist
                }
                val drop = prevAlt - alt
                if (drop.isFinite() && drop > MIN_ALTITUDE_DROP_DEADBAND_M) {
                    cumVerticalDrop += drop
                }
            }

            val cleanSpeed = if (pt.speedMps.isFinite()) pt.speedMps.coerceAtLeast(0f) else 0f
            if (cleanSpeed > maxSpeed) maxSpeed = cleanSpeed
            if (alt > maxAlt) maxAlt = alt
            if (alt < minAlt) minAlt = alt

            val cleanLateralG = pt.lateralG?.takeIf { it.isFinite() && it >= 0f }
            if (cleanLateralG != null) hasLateralG = true
            val cleanHr = pt.heartRateBpm?.takeIf { it in 30..240 }
            if (cleanHr != null) hasHeartRate = true

            // Advance segment cursor linearly
            while (segmentCursor < sortedSegments.size &&
                sortedSegments[segmentCursor].endTimeEpochMs < pt.timestampEpochMs
            ) {
                segmentCursor++
            }
            val matchedSeg = sortedSegments.getOrNull(segmentCursor)
                ?.takeIf { pt.timestampEpochMs in it.startTimeEpochMs..it.endTimeEpochMs }
            val state = matchedSeg?.type?.toActivityState() ?: pt.rawState

            val elapsed = (pt.timestampEpochMs - firstTs).coerceAtLeast(0L)
            val normProgress = if (totalDurationMs > 0L) {
                (elapsed.toDouble() / totalDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
            } else if (validSorted.size > 1) {
                i.toFloat() / (validSorted.size - 1).toFloat()
            } else {
                0f
            }

            samples.add(
                ReplaySamplePoint(
                    normalizedProgress = normProgress,
                    elapsedMs = elapsed,
                    timestampEpochMs = pt.timestampEpochMs,
                    latitude = pt.latitude,
                    longitude = pt.longitude,
                    altitudeMeters = alt,
                    speedMps = cleanSpeed,
                    headingDeg = smoothedHeadings[i],
                    lateralG = cleanLateralG,
                    heartRateBpm = cleanHr,
                    cumulativeVerticalDropMeters = cumVerticalDrop,
                    cumulativeDistanceMeters = cumDistance,
                    activityState = state
                )
            )
        }

        val effectiveBaseDuration = when {
            totalDurationMs <= 0L -> MIN_BASE_PLAYBACK_DURATION_MS
            totalDurationMs < MIN_BASE_PLAYBACK_DURATION_MS -> MIN_BASE_PLAYBACK_DURATION_MS
            totalDurationMs > MAX_BASE_PLAYBACK_DURATION_MS -> MAX_BASE_PLAYBACK_DURATION_MS
            else -> totalDurationMs
        }

        return ReplayTimeline(
            samples = samples,
            totalDurationMs = totalDurationMs,
            effectiveBaseDurationMs = effectiveBaseDuration,
            totalDistanceMeters = cumDistance,
            totalVerticalDropMeters = cumVerticalDrop,
            maxSpeedMps = maxSpeed,
            maxAltitudeMeters = if (maxAlt.isFinite()) maxAlt else 0.0,
            minAltitudeMeters = if (minAlt.isFinite()) minAlt else 0.0,
            hasLateralG = hasLateralG,
            hasHeartRate = hasHeartRate,
            isSingleRun = isSingleRun
        )
    }

    private fun sliceTrackPoints(
        allPoints: List<TrackPoint>,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPoint> {
        if (allPoints.isEmpty() || startEpochMs > endEpochMs) return emptyList()
        return allPoints.filter { it.timestampEpochMs in startEpochMs..endEpochMs }
    }

    private fun List<TrackPoint>.deduplicateByTimestamp(): List<TrackPoint> {
        if (size <= 1) return this
        val out = ArrayList<TrackPoint>(size)
        var lastTs = Long.MIN_VALUE
        for (pt in this) {
            if (pt.timestampEpochMs != lastTs) {
                out.add(pt)
                lastTs = pt.timestampEpochMs
            }
        }
        return out
    }

    private fun sanitizeAltitude(point: TrackPoint): Double {
        return when {
            point.fusedAltitudeMeters.isFinite() -> point.fusedAltitudeMeters
            point.gpsAltitudeMeters.isFinite() -> point.gpsAltitudeMeters
            else -> 0.0
        }
    }

    private fun findLowerSampleIndex(samples: List<ReplaySamplePoint>, progress: Float): Int {
        if (progress <= samples.first().normalizedProgress) return 0
        if (progress >= samples.last().normalizedProgress) return samples.lastIndex

        var low = 0
        var high = samples.lastIndex
        var result = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (samples[mid].normalizedProgress <= progress) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    private fun SegmentType.toActivityState(): ActivityState = when (this) {
        SegmentType.SKIING -> ActivityState.SKIING
        SegmentType.LIFT -> ActivityState.LIFT
        SegmentType.SKINNING -> ActivityState.SKINNING
        SegmentType.QUEUE -> ActivityState.QUEUE
        SegmentType.IDLE -> ActivityState.IDLE
    }

    private fun haversineMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinLat = sin(dLat * 0.5)
        val sinLon = sin(dLon * 0.5)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLon * sinLon
        val c = 2.0 * asin(min(1.0, sqrt(max(0.0, a))))
        return EARTH_RADIUS_METERS * c
    }

    private fun computeBearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val deg = Math.toDegrees(atan2(y, x)).toFloat()
        return normalizeAngleDegrees(deg)
    }

    private fun offsetCoordinate(
        latitude: Double,
        longitude: Double,
        bearingDeg: Double,
        distanceMeters: Double
    ): Pair<Double, Double> {
        val bearingRad = Math.toRadians(bearingDeg)
        val dNorth = cos(bearingRad) * distanceMeters
        val dEast = sin(bearingRad) * distanceMeters
        val dLat = (dNorth / EARTH_RADIUS_METERS) * (180.0 / PI)
        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(1e-4)
        val dLon = (dEast / (EARTH_RADIUS_METERS * cosLat)) * (180.0 / PI)
        val outLat = (latitude + dLat).coerceIn(-85.0, 85.0)
        val outLon = ((longitude + dLon + 540.0) % 360.0) - 180.0
        return outLat to outLon
    }

    private fun lerpDouble(a: Double, b: Double, t: Float): Double = a + (b - a) * t.toDouble()

    private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpLong(a: Long, b: Long, t: Float): Long =
        a + ((b - a).toDouble() * t.toDouble()).toLong()

    private fun interpolateNullableFloat(a: Float?, b: Float?, t: Float): Float? = when {
        a != null && b != null -> lerpFloat(a, b, t)
        a != null -> if (t < 0.5f) a else null
        b != null -> if (t >= 0.5f) b else null
        else -> null
    }

    private fun interpolateNullableInt(a: Int?, b: Int?, t: Float): Int? = when {
        a != null && b != null -> lerpFloat(a.toFloat(), b.toFloat(), t).roundToInt()
        a != null -> if (t < 0.5f) a else null
        b != null -> if (t >= 0.5f) b else null
        else -> null
    }
}
