package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import java.util.Locale
import kotlin.math.max

/**
 * Pure-Kotlin aggregator for per-piste and per-lift day statistics, including automatic
 * `QUEUE -> LIFT` wait-time attribution. Zero `android.*` imports; exclusively SI units.
 */
object DayPisteAndLiftSummaryCalculator {

    /** Maximum gap between the end of a `QUEUE` segment and the start of the following `LIFT`. */
    const val MAX_QUEUE_TO_LIFT_GAP_MS = 120_000L

    data class PisteDaySummary(
        val key: String,
        val displayName: String,
        val rawDifficulty: String?,
        val runCount: Int,
        val totalDistanceMeters: Double,
        val totalDescentMeters: Double,
        val maxSpeedMps: Float
    )

    data class LiftDaySummary(
        val key: String,
        val displayName: String?,
        val rideCount: Int,
        val totalAscentMeters: Double,
        val totalLiftDurationMs: Long,
        val totalQueueWaitMs: Long,
        val queueEventsCount: Int
    ) {
        val avgQueueWaitMs: Long
            get() = if (queueEventsCount > 0) totalQueueWaitMs / queueEventsCount else 0L
    }

    data class DayPisteAndLiftSummary(
        val pistes: List<PisteDaySummary>,
        val lifts: List<LiftDaySummary>,
        val totalAttributedQueueMs: Long
    ) {
        val isEmpty: Boolean
            get() = pistes.isEmpty() && lifts.isEmpty()
    }

    fun calculate(segments: List<SessionSegment>): DayPisteAndLiftSummary {
        if (segments.isEmpty()) {
            return DayPisteAndLiftSummary(emptyList(), emptyList(), 0L)
        }

        val ordered = segments.sortedWith(
            compareBy<SessionSegment> { it.orderIndex }.thenBy { it.startTimeEpochMs }
        )

        // 1. Attribute QUEUE segments directly to the immediately following LIFT segment
        val attributedQueueMsByLiftSegmentId = HashMap<String, Long>()
        val attributedQueueEventsByLiftSegmentId = HashMap<String, Int>()
        var totalAttributedQueueMs = 0L

        for (i in ordered.indices) {
            val seg = ordered[i]
            if (seg.type != SegmentType.QUEUE) continue
            val waitMs = max(seg.netDurationMs, (seg.endTimeEpochMs - seg.startTimeEpochMs).coerceAtLeast(0L))
            if (waitMs <= 0L) continue

            // Scan forward for the next LIFT before any SKIING/SKINNING occurs
            var targetLift: SessionSegment? = null
            var prevEndMs = seg.endTimeEpochMs
            for (j in (i + 1) until ordered.size) {
                val next = ordered[j]
                if (next.type == SegmentType.SKIING || next.type == SegmentType.SKINNING) break
                val gapMs = (next.startTimeEpochMs - prevEndMs).coerceAtLeast(0L)
                if (gapMs > MAX_QUEUE_TO_LIFT_GAP_MS) break
                if (next.type == SegmentType.LIFT) {
                    targetLift = next
                    break
                }
                prevEndMs = max(prevEndMs, next.endTimeEpochMs)
            }

            if (targetLift != null) {
                attributedQueueMsByLiftSegmentId[targetLift.id] =
                    (attributedQueueMsByLiftSegmentId[targetLift.id] ?: 0L) + waitMs
                attributedQueueEventsByLiftSegmentId[targetLift.id] =
                    (attributedQueueEventsByLiftSegmentId[targetLift.id] ?: 0) + 1
                totalAttributedQueueMs += waitMs
            }
        }

        // 2. Group named SKIING runs by normalized piste name (or OSM ID)
        class PisteAccumulator(
            val key: String,
            val displayName: String,
            var difficulty: String?,
            var runCount: Int = 0,
            var totalDist: Double = 0.0,
            var totalDescent: Double = 0.0,
            var maxSpeed: Float = 0f
        )

        val pisteMap = LinkedHashMap<String, PisteAccumulator>()
        for (seg in ordered) {
            if (seg.type != SegmentType.SKIING || seg.runNumber == null) continue
            val name = seg.featureName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = normalizeGroupKey(name)
            val acc = pisteMap.getOrPut(key) {
                PisteAccumulator(
                    key = key,
                    displayName = name,
                    difficulty = seg.pisteDifficulty?.takeIf { it.isNotBlank() }
                )
            }
            if (acc.difficulty == null && !seg.pisteDifficulty.isNullOrBlank()) {
                acc.difficulty = seg.pisteDifficulty
            }
            acc.runCount += 1
            acc.totalDist += seg.distanceMeters
            acc.totalDescent += seg.elevationLossMeters
            if (seg.maxSpeedMps > acc.maxSpeed) acc.maxSpeed = seg.maxSpeedMps
        }

        val pistes = pisteMap.values
            .map {
                PisteDaySummary(
                    key = it.key,
                    displayName = it.displayName,
                    rawDifficulty = it.difficulty,
                    runCount = it.runCount,
                    totalDistanceMeters = it.totalDist,
                    totalDescentMeters = it.totalDescent,
                    maxSpeedMps = it.maxSpeed
                )
            }
            .sortedWith(
                compareByDescending<PisteDaySummary> { it.runCount }
                    .thenByDescending { it.totalDistanceMeters }
            )

        // 3. Group LIFT segments by normalized lift name (preferring named lifts; include unnamed only if queue/lift rides exist)
        class LiftAccumulator(
            val key: String,
            val displayName: String?,
            var rideCount: Int = 0,
            var totalAscent: Double = 0.0,
            var totalLiftMs: Long = 0L,
            var totalQueueMs: Long = 0L,
            var queueEvents: Int = 0
        )

        val liftMap = LinkedHashMap<String, LiftAccumulator>()
        for (seg in ordered) {
            if (seg.type != SegmentType.LIFT) continue
            val name = seg.featureName?.trim()?.takeIf { it.isNotEmpty() }
            val key = if (name != null) normalizeGroupKey(name) else UNNAMED_LIFT_KEY
            val acc = liftMap.getOrPut(key) { LiftAccumulator(key = key, displayName = name) }
            acc.rideCount += 1
            acc.totalAscent += seg.elevationGainMeters
            acc.totalLiftMs += max(seg.netDurationMs, (seg.endTimeEpochMs - seg.startTimeEpochMs).coerceAtLeast(0L))
            acc.totalQueueMs += attributedQueueMsByLiftSegmentId[seg.id] ?: 0L
            acc.queueEvents += attributedQueueEventsByLiftSegmentId[seg.id] ?: 0
        }

        // Only keep unnamed lifts bucket if we have no named lifts at all OR it has attributed queue waits
        val hasNamedLifts = liftMap.keys.any { it != UNNAMED_LIFT_KEY }
        val lifts = liftMap.values
            .filter { acc ->
                acc.displayName != null || !hasNamedLifts || acc.totalQueueMs > 0L
            }
            .map {
                LiftDaySummary(
                    key = it.key,
                    displayName = it.displayName,
                    rideCount = it.rideCount,
                    totalAscentMeters = it.totalAscent,
                    totalLiftDurationMs = it.totalLiftMs,
                    totalQueueWaitMs = it.totalQueueMs,
                    queueEventsCount = it.queueEvents
                )
            }
            .sortedWith(
                compareByDescending<LiftDaySummary> { it.displayName != null }
                    .thenByDescending { it.rideCount }
                    .thenByDescending { it.totalQueueWaitMs }
            )

        return DayPisteAndLiftSummary(
            pistes = pistes,
            lifts = lifts,
            totalAttributedQueueMs = totalAttributedQueueMs
        )
    }

    private fun normalizeGroupKey(rawName: String): String =
        rawName.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

    private const val UNNAMED_LIFT_KEY = "__unnamed_lift__"
    private val WHITESPACE_REGEX = Regex("""\s+""")
}
