package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.max
import kotlin.math.roundToInt

enum class HeartRateZone(val number: Int, val minPct: Int, val maxPct: Int) {
    Z1_RECOVERY(1, 0, 60),
    Z2_ENDURANCE(2, 60, 70),
    Z3_TEMPO(3, 70, 80),
    Z4_THRESHOLD(4, 80, 90),
    Z5_PEAK(5, 90, 100)
}

data class HeartRateZoneBucket(
    val zone: HeartRateZone,
    val minBpm: Int,
    val maxBpm: Int,
    val durationMs: Long,
    val fraction: Float,
    val percentage: Int
)

data class HeartRateZonesSummary(
    val referenceMaxHrBpm: Int,
    val avgHrBpm: Int,
    val maxHrBpm: Int,
    val avgSkiingHrBpm: Int?,
    val avgLiftHrBpm: Int?,
    val totalTrackedHrDurationMs: Long,
    val buckets: List<HeartRateZoneBucket>
)

/**
 * Pure-Kotlin 5-zone Heart Rate analyzer for BLE chest-strap and GPX/FIT HR telemetry.
 * Zero `android.*` imports.
 */
object HeartRateZoneCalculator {

    const val DEFAULT_REFERENCE_MAX_HR_BPM = 190
    private const val MIN_VALID_HR_BPM = 30
    private const val MAX_VALID_HR_BPM = 240
    private const val MAX_STEP_DURATION_MS = 10_000L

    fun calculate(
        points: List<TrackPoint>,
        segments: List<SessionSegment> = emptyList(),
        configuredMaxHrBpm: Int? = null
    ): HeartRateZonesSummary? {
        if (points.isEmpty()) return null

        val sorted = points.sortedBy { it.timestampEpochMs }
        val sortedSegments = segments.sortedBy { it.startTimeEpochMs }
        var segCursor = 0

        var validCount = 0
        var hrSum = 0L
        var observedMax = 0
        var skiHrSum = 0L
        var skiHrCount = 0
        var liftHrSum = 0L
        var liftHrCount = 0

        for (pt in sorted) {
            val bpm = pt.heartRateBpm ?: continue
            if (bpm !in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM) continue
            validCount++
            hrSum += bpm
            if (bpm > observedMax) observedMax = bpm

            while (segCursor < sortedSegments.size &&
                sortedSegments[segCursor].endTimeEpochMs < pt.timestampEpochMs
            ) {
                segCursor++
            }
            val matchedSeg = sortedSegments.getOrNull(segCursor)?.takeIf {
                pt.timestampEpochMs in it.startTimeEpochMs..it.endTimeEpochMs
            }
            val state = when (matchedSeg?.type) {
                SegmentType.SKIING -> ActivityState.SKIING
                SegmentType.LIFT -> ActivityState.LIFT
                SegmentType.SKINNING -> ActivityState.SKINNING
                SegmentType.QUEUE -> ActivityState.QUEUE
                SegmentType.IDLE -> ActivityState.IDLE
                null -> pt.rawState
            }
            if (state == ActivityState.SKIING || state == ActivityState.SKINNING) {
                skiHrSum += bpm
                skiHrCount++
            } else if (state == ActivityState.LIFT) {
                liftHrSum += bpm
                liftHrCount++
            }
        }

        if (validCount < 2 || observedMax <= 0) return null

        val refMaxHr = max(
            (configuredMaxHrBpm ?: DEFAULT_REFERENCE_MAX_HR_BPM).coerceIn(130, 230),
            observedMax
        )

        val zoneDurationMs = LongArray(HeartRateZone.entries.size)
        var totalDurationMs = 0L

        var prevValidPt: TrackPoint? = null
        for (pt in sorted) {
            val bpm = pt.heartRateBpm
            if (bpm == null || bpm !in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM) {
                continue
            }
            val prev = prevValidPt
            if (prev != null) {
                val rawDt = (pt.timestampEpochMs - prev.timestampEpochMs).coerceAtLeast(0L)
                val dt = rawDt.coerceAtMost(MAX_STEP_DURATION_MS)
                if (dt > 0L) {
                    val midBpm = ((prev.heartRateBpm ?: bpm) + bpm) * 0.5
                    val zone = classifyZone(midBpm, refMaxHr)
                    zoneDurationMs[zone.ordinal] += dt
                    totalDurationMs += dt
                }
            }
            prevValidPt = pt
        }

        if (totalDurationMs <= 0L) {
            // Fallback when all valid HR samples share the same timestamp
            for (pt in sorted) {
                val bpm = pt.heartRateBpm ?: continue
                if (bpm !in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM) continue
                val zone = classifyZone(bpm.toDouble(), refMaxHr)
                zoneDurationMs[zone.ordinal] += 1_000L
                totalDurationMs += 1_000L
            }
        }

        val buckets = HeartRateZone.entries.map { zone ->
            val dur = zoneDurationMs[zone.ordinal]
            val frac = if (totalDurationMs > 0L) (dur.toDouble() / totalDurationMs.toDouble()).toFloat() else 0f
            HeartRateZoneBucket(
                zone = zone,
                minBpm = (refMaxHr * (zone.minPct / 100.0)).roundToInt(),
                maxBpm = (refMaxHr * (zone.maxPct / 100.0)).roundToInt(),
                durationMs = dur,
                fraction = frac.coerceIn(0f, 1f),
                percentage = (frac * 100f).roundToInt().coerceIn(0, 100)
            )
        }

        return HeartRateZonesSummary(
            referenceMaxHrBpm = refMaxHr,
            avgHrBpm = (hrSum.toDouble() / validCount.toDouble()).roundToInt(),
            maxHrBpm = observedMax,
            avgSkiingHrBpm = if (skiHrCount > 0) (skiHrSum.toDouble() / skiHrCount.toDouble()).roundToInt() else null,
            avgLiftHrBpm = if (liftHrCount > 0) (liftHrSum.toDouble() / liftHrCount.toDouble()).roundToInt() else null,
            totalTrackedHrDurationMs = totalDurationMs,
            buckets = buckets
        )
    }

    fun classifyZone(bpm: Double, referenceMaxHrBpm: Int): HeartRateZone {
        val pct = (bpm / referenceMaxHrBpm.coerceAtLeast(1).toDouble()) * 100.0
        return when {
            pct < 60.0 -> HeartRateZone.Z1_RECOVERY
            pct < 70.0 -> HeartRateZone.Z2_ENDURANCE
            pct < 80.0 -> HeartRateZone.Z3_TEMPO
            pct < 90.0 -> HeartRateZone.Z4_THRESHOLD
            else -> HeartRateZone.Z5_PEAK
        }
    }
}
