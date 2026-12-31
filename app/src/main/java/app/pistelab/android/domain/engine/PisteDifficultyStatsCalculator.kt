package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Aggregated SI metrics for a single normalized OSM piste difficulty bucket
 * (`"easy"`, `"intermediate"`, `"advanced"`, or `"freeride"`).
 */
data class PisteDifficultyBucketStats(
    val rawDifficultyKey: String,
    val distanceMeters: Double,
    val avgSpeedMps: Float?,
    val maxSpeedMps: Float?,
    val runCount: Int,
    val fraction: Float,
    val percentage: Int
)

/**
 * Complete piste-difficulty breakdown in SI units (`meters`, `m/s`) suitable for both
 * single-day detail and multi-session season summaries.
 */
data class PisteDifficultyDistribution(
    val totalClassifiedDistanceMeters: Double,
    val buckets: List<PisteDifficultyBucketStats>
) {
    val isEmpty: Boolean
        get() = buckets.isEmpty()
}

/**
 * Pure-Kotlin SI calculator that aggregates ski-run distance, distance-weighted average speed,
 * peak speed, and run count per normalized OSM piste difficulty bucket.
 */
object PisteDifficultyStatsCalculator {

    private const val KEY_EASY = "easy"
    private const val KEY_INTERMEDIATE = "intermediate"
    private const val KEY_ADVANCED = "advanced"
    private const val KEY_FREERIDE = "freeride"

    private val CANONICAL_ORDER = listOf(
        KEY_EASY,
        KEY_INTERMEDIATE,
        KEY_ADVANCED,
        KEY_FREERIDE
    )

    private const val MIN_BUCKET_DISTANCE_METERS = 1.0

    private class MutableBucketAcc {
        var distanceMeters: Double = 0.0
        var durationMs: Long = 0L
        var weightedSpeedSum: Double = 0.0
        var weightedSpeedDistance: Double = 0.0
        var maxSpeedMps: Float = 0f
        var runCount: Int = 0
    }

    /**
     * Normalizes a raw OSM `piste:difficulty` tag into one of the four canonical buckets,
     * or returns `null` when untagged/unrecognized.
     */
    fun normalizeBucketKey(rawDifficulty: String?): String? {
        return when (rawDifficulty?.trim()?.lowercase(Locale.ROOT)) {
            "novice", "easy" -> KEY_EASY
            "intermediate" -> KEY_INTERMEDIATE
            "advanced", "expert" -> KEY_ADVANCED
            "freeride", "extreme" -> KEY_FREERIDE
            else -> null
        }
    }

    /**
     * Computes piste difficulty distribution from valid ski-run [segments], falling back to
     * pre-aggregated session distance totals when segments lack per-run difficulty tags.
     */
    fun compute(
        segments: List<SessionSegment>,
        fallbackEasyMeters: Double = 0.0,
        fallbackIntermediateMeters: Double = 0.0,
        fallbackAdvancedMeters: Double = 0.0,
        fallbackFreerideMeters: Double = 0.0
    ): PisteDifficultyDistribution {
        val accByKey = LinkedHashMap<String, MutableBucketAcc>(4)

        for (seg in segments) {
            if (seg.type != SegmentType.SKIING || seg.runNumber == null) continue
            val key = normalizeBucketKey(seg.pisteDifficulty) ?: continue
            val dist = seg.distanceMeters.takeIf { it.isFinite() && it > 0.0 } ?: continue

            val acc = accByKey.getOrPut(key) { MutableBucketAcc() }
            acc.distanceMeters += dist
            acc.runCount += 1

            val dur = (seg.endTimeEpochMs - seg.startTimeEpochMs).coerceAtLeast(0L)
            if (dur > 0L) {
                acc.durationMs += dur
            }
            if (seg.avgSpeedMps.isFinite() && seg.avgSpeedMps > 0f) {
                acc.weightedSpeedSum += seg.avgSpeedMps.toDouble() * dist
                acc.weightedSpeedDistance += dist
            }
            if (seg.maxSpeedMps.isFinite() && seg.maxSpeedMps > acc.maxSpeedMps) {
                acc.maxSpeedMps = seg.maxSpeedMps
            }
        }

        // Backwards-compatible fallback for older sessions that only stored pre-aggregated totals.
        if (accByKey.isEmpty()) {
            val fallbacks = listOf(
                KEY_EASY to fallbackEasyMeters,
                KEY_INTERMEDIATE to fallbackIntermediateMeters,
                KEY_ADVANCED to fallbackAdvancedMeters,
                KEY_FREERIDE to fallbackFreerideMeters
            )
            for ((key, meters) in fallbacks) {
                if (meters.isFinite() && meters > MIN_BUCKET_DISTANCE_METERS) {
                    val acc = MutableBucketAcc()
                    acc.distanceMeters = meters
                    accByKey[key] = acc
                }
            }
        }

        val orderedNonEmpty = CANONICAL_ORDER.mapNotNull { key ->
            val acc = accByKey[key] ?: return@mapNotNull null
            if (acc.distanceMeters > MIN_BUCKET_DISTANCE_METERS) key to acc else null
        }

        val totalMeters = orderedNonEmpty.sumOf { it.second.distanceMeters }
        if (totalMeters <= MIN_BUCKET_DISTANCE_METERS) {
            return PisteDifficultyDistribution(
                totalClassifiedDistanceMeters = 0.0,
                buckets = emptyList()
            )
        }

        val buckets = orderedNonEmpty.map { (key, acc) ->
            val fraction = (acc.distanceMeters / totalMeters).toFloat().coerceIn(0f, 1f)
            val computedAvgSpeedMps: Float? = when {
                acc.durationMs > 0L -> (acc.distanceMeters / (acc.durationMs / 1_000.0)).toFloat()
                    .takeIf { it.isFinite() && it > 0.1f }
                acc.weightedSpeedDistance > 0.0 -> (acc.weightedSpeedSum / acc.weightedSpeedDistance).toFloat()
                    .takeIf { it.isFinite() && it > 0.1f }
                else -> null
            }
            val maxSpeedMps = acc.maxSpeedMps.takeIf { it.isFinite() && it > 0.1f }
            PisteDifficultyBucketStats(
                rawDifficultyKey = key,
                distanceMeters = acc.distanceMeters,
                avgSpeedMps = computedAvgSpeedMps,
                maxSpeedMps = maxSpeedMps,
                runCount = acc.runCount,
                fraction = fraction,
                percentage = (fraction * 100f).roundToInt()
            )
        }

        return PisteDifficultyDistribution(
            totalClassifiedDistanceMeters = totalMeters,
            buckets = buckets
        )
    }
}
