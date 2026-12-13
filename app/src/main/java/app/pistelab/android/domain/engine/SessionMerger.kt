package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin domain engine that merges 2 or more split [SkiSession] fragments (e.g. morning +
 * afternoon recordings from the same ski day) into a single unified [SkiSession] with deduplicated
 * chronological [TrackPoint]s and recalculated [SessionSegment]s via [TrimProcessor].
 *
 * Strictly SI units and zero `android.*` dependencies.
 */
class SessionMerger(
    private val trimProcessor: TrimProcessor = TrimProcessor()
) {

    data class FragmentInput(
        val session: SkiSession,
        val trackPoints: List<TrackPoint>,
        val segments: List<SessionSegment> = emptyList()
    )

    data class MergePreview(
        val sessionCount: Int,
        val startTimeEpochMs: Long,
        val endTimeEpochMs: Long,
        val estimatedRuns: Int,
        val estimatedSkiDistanceMeters: Double,
        val estimatedDescentMeters: Double,
        val suggestedResortName: String?
    )

    data class MergedSessionResult(
        val mergedSession: SkiSession,
        val segments: List<SessionSegment>,
        val trackPoints: List<TrackPoint>,
        val replacedSessionIds: List<String>,
        val deduplicatedPointCount: Int
    )

    /**
     * Computes a lightweight instant preview of combining [sessions] for confirmation UI before
     * running the full trackpoint merge & physics recalculation pipeline.
     */
    fun previewMerge(sessions: List<SkiSession>): MergePreview? {
        if (sessions.size < 2) return null
        val ordered = sessions.sortedBy { it.startTimeEpochMs }
        val startMs = ordered.minOf { it.trimStartTimeMs ?: it.startTimeEpochMs }
        val endMs = ordered.maxOf {
            it.trimEndTimeMs ?: it.endTimeEpochMs ?: it.startTimeEpochMs
        }
        return MergePreview(
            sessionCount = ordered.size,
            startTimeEpochMs = startMs,
            endTimeEpochMs = max(startMs, endMs),
            estimatedRuns = ordered.sumOf { it.runCount },
            estimatedSkiDistanceMeters = ordered.sumOf { it.skiDistanceMeters },
            estimatedDescentMeters = ordered.sumOf { it.totalDescentMeters },
            suggestedResortName = resolveCombinedResortName(ordered)
        )
    }

    /**
     * Merges [fragments] chronologically into a single unified session identified by [mergedSessionId].
     *
     * - Respects any existing non-destructive trim bounds on individual fragments before combining.
     * - Deduplicates overlapping timestamps by keeping the higher-quality GPS/barometer sample.
     * - Re-runs [TrimProcessor] (elevation fusion, segmentation, metrics) while carrying over prior
     *   OSM piste/lift labels and IMU turn statistics for unchanged intervals.
     */
    fun merge(
        fragments: List<FragmentInput>,
        mergedSessionId: String,
        overrideTitle: String? = null,
        recomputeElevationFusion: Boolean = true,
        demLookup: DemElevationLookup? = null
    ): MergedSessionResult {
        require(fragments.size >= 2) {
            "At least 2 sessions are required to merge (received ${fragments.size})"
        }
        require(mergedSessionId.isNotBlank()) {
            "mergedSessionId must not be blank"
        }
        require(fragments.none { it.session.isRecording }) {
            "Cannot merge an actively recording session"
        }

        val orderedFragments = fragments.sortedWith(
            compareBy<FragmentInput>(
                { it.session.startTimeEpochMs },
                { it.trackPoints.minOfOrNull { pt -> pt.timestampEpochMs } ?: Long.MAX_VALUE },
                { it.session.id }
            )
        )
        val orderedSessions = orderedFragments.map { it.session }

        // 1. Collect active trackpoints per fragment (respecting each fragment's existing trim bounds)
        val rawCombined = ArrayList<TrackPoint>(
            orderedFragments.sumOf { it.trackPoints.size }
        )
        for (fragment in orderedFragments) {
            val trimStart = fragment.session.trimStartTimeMs
            val trimEnd = fragment.session.trimEndTimeMs
            for (pt in fragment.trackPoints) {
                if (trimStart != null && pt.timestampEpochMs < trimStart) continue
                if (trimEnd != null && pt.timestampEpochMs > trimEnd) continue
                rawCombined.add(
                    pt.copy(
                        id = 0L,
                        sessionId = mergedSessionId,
                        segmentId = null
                    )
                )
            }
        }

        // 2. Sort chronologically & deduplicate identical timestamps keeping the higher-quality sample
        rawCombined.sortBy { it.timestampEpochMs }
        val deduplicatedPoints = ArrayList<TrackPoint>(rawCombined.size)
        var duplicateCount = 0
        for (pt in rawCombined) {
            val prev = deduplicatedPoints.lastOrNull()
            if (prev != null && prev.timestampEpochMs == pt.timestampEpochMs) {
                duplicateCount += 1
                if (isHigherQualitySample(candidate = pt, current = prev)) {
                    deduplicatedPoints[deduplicatedPoints.lastIndex] = pt
                }
            } else {
                deduplicatedPoints.add(pt)
            }
        }

        // 3. Combine prior segments (trimmed to their fragment bounds) to preserve OSM & IMU turn stats
        val priorSegments = ArrayList<SessionSegment>(
            orderedFragments.sumOf { it.segments.size }
        )
        for (fragment in orderedFragments) {
            val trimStart = fragment.session.trimStartTimeMs
            val trimEnd = fragment.session.trimEndTimeMs
            for (seg in fragment.segments) {
                if (trimStart != null && seg.endTimeEpochMs < trimStart) continue
                if (trimEnd != null && seg.startTimeEpochMs > trimEnd) continue
                priorSegments.add(seg.copy(sessionId = mergedSessionId))
            }
        }

        val effectiveStartMs = deduplicatedPoints.firstOrNull()?.timestampEpochMs
            ?: orderedSessions.minOf { it.startTimeEpochMs }
        val effectiveEndMs = deduplicatedPoints.lastOrNull()?.timestampEpochMs
            ?: orderedSessions.maxOf { it.endTimeEpochMs ?: it.startTimeEpochMs }

        val resolvedResort = resolveCombinedResortName(orderedSessions)
        val resolvedTitle = overrideTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: resolveCombinedTitle(orderedSessions, resolvedResort)
        val resolvedMode = resolveCombinedMode(orderedFragments)
        val resolvedGearId = resolveCombinedGearId(orderedSessions)
        val resolvedSnowCondition = orderedSessions.firstNotNullOfOrNull { it.snowCondition }

        val peakTempC = orderedSessions.mapNotNull { it.peakTempC }.minOrNull()
        val valleyTempC = orderedSessions.mapNotNull { it.valleyTempC }.maxOrNull()
        val windSpeedMps = orderedSessions.mapNotNull { it.windSpeedMps }.maxOrNull()
        val weatherCode = orderedSessions.firstNotNullOfOrNull { it.weatherCode }

        val baseMergedSession = SkiSession(
            id = mergedSessionId,
            title = resolvedTitle,
            resortName = resolvedResort,
            mode = resolvedMode,
            startTimeEpochMs = effectiveStartMs,
            endTimeEpochMs = max(effectiveStartMs, effectiveEndMs),
            isRecording = false,
            peakTempC = peakTempC,
            valleyTempC = valleyTempC,
            windSpeedMps = windSpeedMps,
            weatherCode = weatherCode,
            snowCondition = resolvedSnowCondition,
            stravaActivityId = null,
            gearId = resolvedGearId,
            trimStartTimeMs = null,
            trimEndTimeMs = null,
            suggestedTrimEndTimeMs = null
        )

        val processed = trimProcessor.processSession(
            session = baseMergedSession,
            originalPoints = deduplicatedPoints,
            recomputeElevationFusion = recomputeElevationFusion,
            existingSegments = priorSegments,
            demLookup = demLookup
        )

        val finalPoints = processed.smoothedAllPoints.map { pt ->
            pt.copy(id = 0L, sessionId = mergedSessionId)
        }

        return MergedSessionResult(
            mergedSession = processed.session,
            segments = processed.segments,
            trackPoints = finalPoints,
            replacedSessionIds = orderedSessions.map { it.id },
            deduplicatedPointCount = duplicateCount
        )
    }

    private fun isHigherQualitySample(candidate: TrackPoint, current: TrackPoint): Boolean {
        val candAcc = if (candidate.horizontalAccuracyMeters > 0f && candidate.horizontalAccuracyMeters.isFinite()) {
            candidate.horizontalAccuracyMeters
        } else {
            Float.MAX_VALUE
        }
        val currAcc = if (current.horizontalAccuracyMeters > 0f && current.horizontalAccuracyMeters.isFinite()) {
            current.horizontalAccuracyMeters
        } else {
            Float.MAX_VALUE
        }
        if (candAcc < currAcc - 0.5f) return true
        if (currAcc < candAcc - 0.5f) return false

        val candRichness = sensorRichnessScore(candidate)
        val currRichness = sensorRichnessScore(current)
        return candRichness > currRichness
    }

    private fun sensorRichnessScore(point: TrackPoint): Int {
        var score = 0
        if (point.pressureHpa != null && point.pressureHpa > 10f) score += 2
        if (point.heartRateBpm != null && point.heartRateBpm > 0) score += 2
        if (point.lateralG != null) score += 1
        if (point.hasDopplerSpeed) score += 1
        return score
    }

    private fun resolveCombinedTitle(
        orderedSessions: List<SkiSession>,
        resolvedResort: String?
    ): String {
        val nonBlankTitles = orderedSessions.mapNotNull { it.title.trim().takeIf(String::isNotEmpty) }
        return nonBlankTitles.firstOrNull()
            ?: resolvedResort
            ?: "Ski Day"
    }

    private fun resolveCombinedResortName(orderedSessions: List<SkiSession>): String? {
        val candidates = orderedSessions.mapNotNull { it.resortName?.trim()?.takeIf(String::isNotEmpty) }
        if (candidates.isEmpty()) return null
        // Pick the most frequent resort name (case-insensitive), breaking ties by earliest occurrence.
        val countsByKey = LinkedHashMap<String, Pair<String, Int>>()
        for (name in candidates) {
            val key = name.lowercase()
            val prev = countsByKey[key]
            countsByKey[key] = if (prev == null) name to 1 else prev.first to (prev.second + 1)
        }
        return countsByKey.values.maxByOrNull { it.second }?.first
    }

    private fun resolveCombinedGearId(orderedSessions: List<SkiSession>): String? {
        val gearIds = orderedSessions.mapNotNull { it.gearId?.trim()?.takeIf(String::isNotEmpty) }
        if (gearIds.isEmpty()) return null
        val counts = LinkedHashMap<String, Int>()
        for (id in gearIds) {
            counts[id] = (counts[id] ?: 0) + 1
        }
        return counts.entries.maxByOrNull { it.value }?.key
    }

    private fun resolveCombinedMode(orderedFragments: List<FragmentInput>): SkiMode {
        var skiTourPoints = 0
        var alpinePoints = 0
        for (fragment in orderedFragments) {
            val weight = max(fragment.trackPoints.size, 1)
            if (fragment.session.mode == SkiMode.SKITOUR) {
                skiTourPoints += weight
            } else {
                alpinePoints += weight
            }
        }
        return if (skiTourPoints > alpinePoints) SkiMode.SKITOUR else SkiMode.ALPINE
    }
}
