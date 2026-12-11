package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin representation of a continuous top-to-bottom descent composed of one or more
 * consecutive [SegmentType.SKIING] segments that were not separated by a meaningful lift/skinning
 * ascent or a long lodge break.
 */
data class CombinedRun(
    val id: String,
    val runNumber: Int,
    val segmentIds: List<String>,
    val primarySegmentId: String,
    val constituentSegments: List<SessionSegment>,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val netDurationMs: Long,
    val distanceMeters: Double,
    val elevationLossMeters: Double,
    val elevationGainMeters: Double,
    val startAltitudeMeters: Double?,
    val endAltitudeMeters: Double?,
    val maxSpeedMps: Float,
    val avgSpeedMps: Float,
    val avgSlopeDeg: Float,
    val maxSlopeDeg: Float,
    val pisteNames: List<String>,
    val dominantPisteDifficulty: String?,
    val turnCount: Int?,
    val leftTurnCount: Int?,
    val rightTurnCount: Int?,
    val turnSymmetryPct: Float?,
    val avgTurnDurationSec: Float?,
    val maxLateralG: Float?
)

/**
 * Pure-Kotlin engine that groups fragmented [SegmentType.SKIING] segments (split by mid-run
 * pauses, flat transfers, or piste transitions) into full top-to-bottom descents.
 *
 * Zero `android.*` imports; operates exclusively in SI units.
 */
object RunGroupingEngine {

    /**
     * Minimum ascent on a `LIFT` or `SKINNING` segment to be treated as a real uphill ride that
     * starts a new descent (filters out tiny GPS bumps or short flat/uphill transfers).
     */
    const val MIN_UPHILL_BOUNDARY_GAIN_METERS = 25.0

    /**
     * Minimum altitude gain during a non-skiing gap (`IDLE`/`QUEUE`) that indicates a missed lift
     * ride and therefore starts a new top-to-bottom descent.
     */
    const val MIN_IDLE_ASCENT_BOUNDARY_METERS = 40.0

    /**
     * Maximum continuous non-skiing pause between two `SKIING` segments that still belongs to the
     * same top-to-bottom descent (longer pauses such as lunch breaks start a new descent).
     */
    const val MAX_MID_DESCENT_PAUSE_MS = 15L * 60L * 1000L

    fun groupIntoFullDescents(segments: List<SessionSegment>): List<CombinedRun> {
        if (segments.isEmpty()) return emptyList()

        val ordered = segments.sortedWith(
            compareBy<SessionSegment> { it.orderIndex }.thenBy { it.startTimeEpochMs }
        )

        val groups = ArrayList<MutableList<SessionSegment>>()
        var currentGroup: MutableList<SessionSegment>? = null
        var gapDurationMs = 0L
        var gapElevationGainMeters = 0.0
        var lastSkiEndAltitude: Double? = null

        for (seg in ordered) {
            val isValidSkiRun = seg.type == SegmentType.SKIING && seg.runNumber != null
            if (isValidSkiRun) {
                val active = currentGroup
                val altitudeClimbedSinceLastSki = if (
                    lastSkiEndAltitude != null && seg.startAltitudeMeters != null
                ) {
                    seg.startAltitudeMeters - lastSkiEndAltitude
                } else {
                    0.0
                }
                val shouldSplit = active == null ||
                    gapDurationMs >= MAX_MID_DESCENT_PAUSE_MS ||
                    gapElevationGainMeters >= MIN_IDLE_ASCENT_BOUNDARY_METERS ||
                    altitudeClimbedSinceLastSki >= MIN_IDLE_ASCENT_BOUNDARY_METERS

                if (shouldSplit) {
                    val fresh = mutableListOf(seg)
                    groups.add(fresh)
                    currentGroup = fresh
                } else {
                    active.add(seg)
                }

                gapDurationMs = 0L
                gapElevationGainMeters = 0.0
                lastSkiEndAltitude = seg.endAltitudeMeters
                continue
            }

            if (currentGroup == null) continue

            val isMeaningfulAscent = (seg.type == SegmentType.LIFT || seg.type == SegmentType.SKINNING) &&
                seg.elevationGainMeters >= MIN_UPHILL_BOUNDARY_GAIN_METERS

            if (isMeaningfulAscent) {
                currentGroup = null
                gapDurationMs = 0L
                gapElevationGainMeters = 0.0
                lastSkiEndAltitude = null
            } else {
                val segSpanMs = (seg.endTimeEpochMs - seg.startTimeEpochMs).coerceAtLeast(0L)
                gapDurationMs += max(seg.netDurationMs, segSpanMs)
                val segGain = max(
                    seg.elevationGainMeters,
                    if (seg.startAltitudeMeters != null && seg.endAltitudeMeters != null) {
                        (seg.endAltitudeMeters - seg.startAltitudeMeters).coerceAtLeast(0.0)
                    } else {
                        0.0
                    }
                )
                gapElevationGainMeters += segGain
            }
        }

        return groups.mapIndexed { idx, group ->
            buildCombinedRun(
                fullRunNumber = idx + 1,
                segments = group
            )
        }
    }

    private fun buildCombinedRun(
        fullRunNumber: Int,
        segments: List<SessionSegment>
    ): CombinedRun {
        val first = segments.first()
        val last = segments.last()

        val totalNetDurationMs = segments.sumOf { it.netDurationMs }
        val totalDistanceMeters = segments.sumOf { it.distanceMeters }
        val totalElevationLossMeters = segments.sumOf { it.elevationLossMeters }
        val totalElevationGainMeters = segments.sumOf { it.elevationGainMeters }
        val maxSpeedMps = segments.maxOf { it.maxSpeedMps }
        val avgSpeedMps = if (totalNetDurationMs > 0L) {
            (totalDistanceMeters / (totalNetDurationMs / 1000.0)).toFloat()
        } else {
            0f
        }
        val avgSlopeDeg = if (totalDistanceMeters > 1.0) {
            (segments.sumOf { it.avgSlopeDeg.toDouble() * it.distanceMeters } / totalDistanceMeters).toFloat()
        } else {
            segments.map { it.avgSlopeDeg }.average().toFloat()
        }
        val maxSlopeDeg = segments.maxOf { it.maxSlopeDeg }

        val pisteNames = segments
            .mapNotNull { it.featureName?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()

        val dominantDifficulty = segments
            .filter { !it.pisteDifficulty.isNullOrBlank() }
            .groupBy { it.pisteDifficulty.orEmpty() }
            .maxByOrNull { (_, segs) -> segs.sumOf { it.distanceMeters } }
            ?.key

        val primarySegmentId = segments.maxByOrNull { it.distanceMeters }?.id ?: first.id

        val turnCounts = segments.mapNotNull { it.turnCount?.takeIf { c -> c > 0 } }
        val totalTurns = turnCounts.takeIf { it.isNotEmpty() }?.sum()
        val totalLeft = segments.mapNotNull { it.leftTurnCount }.takeIf { it.isNotEmpty() }?.sum()
        val totalRight = segments.mapNotNull { it.rightTurnCount }.takeIf { it.isNotEmpty() }?.sum()
        val symmetryPct = if (totalTurns != null && totalTurns > 0 && totalLeft != null && totalRight != null) {
            (100.0 * (1.0 - abs(totalLeft - totalRight).toDouble() / totalTurns.toDouble()))
                .toFloat()
                .coerceIn(0f, 100f)
        } else {
            null
        }
        val weightedTurnDurNum = segments.sumOf { seg ->
            val cnt = seg.turnCount?.takeIf { it > 0 } ?: 0
            val dur = seg.avgTurnDurationSec?.toDouble() ?: 0.0
            cnt * dur
        }
        val weightedTurnDurDen = segments.sumOf { seg ->
            if (seg.avgTurnDurationSec != null) (seg.turnCount?.takeIf { it > 0 } ?: 0) else 0
        }
        val avgTurnDurationSec = if (weightedTurnDurDen > 0) {
            (weightedTurnDurNum / weightedTurnDurDen).toFloat()
        } else {
            null
        }
        val maxLateralG = segments.mapNotNull { it.maxLateralG?.takeIf { g -> g > 0f } }.maxOrNull()

        return CombinedRun(
            id = "full_run_${fullRunNumber}_${first.id}",
            runNumber = fullRunNumber,
            segmentIds = segments.map { it.id },
            primarySegmentId = primarySegmentId,
            constituentSegments = segments,
            startTimeEpochMs = first.startTimeEpochMs,
            endTimeEpochMs = last.endTimeEpochMs,
            netDurationMs = totalNetDurationMs,
            distanceMeters = totalDistanceMeters,
            elevationLossMeters = totalElevationLossMeters,
            elevationGainMeters = totalElevationGainMeters,
            startAltitudeMeters = first.startAltitudeMeters,
            endAltitudeMeters = last.endAltitudeMeters,
            maxSpeedMps = maxSpeedMps,
            avgSpeedMps = avgSpeedMps,
            avgSlopeDeg = avgSlopeDeg,
            maxSlopeDeg = maxSlopeDeg,
            pisteNames = pisteNames,
            dominantPisteDifficulty = dominantDifficulty,
            turnCount = totalTurns,
            leftTurnCount = totalLeft,
            rightTurnCount = totalRight,
            turnSymmetryPct = symmetryPct,
            avgTurnDurationSec = avgTurnDurationSec,
            maxLateralG = maxLateralG
        )
    }
}
