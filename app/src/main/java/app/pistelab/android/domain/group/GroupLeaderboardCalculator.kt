package app.pistelab.android.domain.group

import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.GroupLocationRepository
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin opt-in daily group leaderboard ranking and daily telemetry aggregation (SI units).
 */
object GroupLeaderboardCalculator {

    private const val DOUBLE_TIE_EPSILON = 0.05
    private const val FLOAT_TIE_EPSILON = 0.01f

    /**
     * Ranks group members who opted in to share daily stats (`dailyStats != null`) by [metric].
     * Uses standard competition ranking (`1, 1, 3` on exact primary metric ties) with deterministic
     * secondary tie-breakers.
     */
    fun rankMembers(
        members: List<GroupLocationRepository.GroupMemberPin>,
        localMemberId: String,
        metric: GroupLeaderboardMetric = GroupLeaderboardMetric.VERTICAL_DROP
    ): List<GroupLeaderboardEntry> {
        val eligible = members.mapNotNull { pin ->
            val stats = pin.dailyStats?.sanitized() ?: return@mapNotNull null
            pin to stats
        }
        if (eligible.isEmpty()) return emptyList()

        val comparator = when (metric) {
            GroupLeaderboardMetric.VERTICAL_DROP -> compareByDescending<Pair<GroupLocationRepository.GroupMemberPin, GroupDailyStats>> {
                it.second.verticalDropMeters
            }.thenByDescending { it.second.runsCount }
                .thenByDescending { it.second.maxSpeedMps }
                .thenByDescending { it.second.skiDistanceMeters }
                .thenBy { it.first.displayName.lowercase() }
                .thenBy { it.first.memberId }

            GroupLeaderboardMetric.RUNS -> compareByDescending<Pair<GroupLocationRepository.GroupMemberPin, GroupDailyStats>> {
                it.second.runsCount
            }.thenByDescending { it.second.verticalDropMeters }
                .thenByDescending { it.second.maxSpeedMps }
                .thenByDescending { it.second.skiDistanceMeters }
                .thenBy { it.first.displayName.lowercase() }
                .thenBy { it.first.memberId }

            GroupLeaderboardMetric.MAX_SPEED -> compareByDescending<Pair<GroupLocationRepository.GroupMemberPin, GroupDailyStats>> {
                it.second.maxSpeedMps
            }.thenByDescending { it.second.verticalDropMeters }
                .thenByDescending { it.second.runsCount }
                .thenByDescending { it.second.skiDistanceMeters }
                .thenBy { it.first.displayName.lowercase() }
                .thenBy { it.first.memberId }
        }

        val sorted = eligible.sortedWith(comparator)
        val result = ArrayList<GroupLeaderboardEntry>(sorted.size)
        var currentRank = 1

        sorted.forEachIndexed { index, (pin, stats) ->
            if (index > 0) {
                val prevStats = sorted[index - 1].second
                if (!isTiedOnPrimaryMetric(prevStats, stats, metric)) {
                    currentRank = index + 1
                }
            }
            result.add(
                GroupLeaderboardEntry(
                    rank = currentRank,
                    memberId = pin.memberId,
                    displayName = pin.displayName,
                    isSelf = pin.memberId == localMemberId,
                    runsCount = stats.runsCount,
                    verticalDropMeters = stats.verticalDropMeters,
                    maxSpeedMps = stats.maxSpeedMps,
                    skiDistanceMeters = stats.skiDistanceMeters,
                    updatedAtEpochMs = pin.updatedAtEpochMs
                )
            )
        }
        return result
    }

    /**
     * Computes today's cumulative SI ski stats by summing today's stored sessions (excluding the
     * currently active session to avoid double-counting) and adding the live active recording
     * snapshot when [isRecordingOrPaused] is true.
     */
    fun computeTodayDailyStats(
        sessions: List<SkiSession>,
        startOfDayEpochMs: Long,
        endOfDayEpochMs: Long,
        activeSessionId: String? = null,
        isRecordingOrPaused: Boolean = false,
        activeRunsCount: Int = 0,
        activeVerticalDropMeters: Double = 0.0,
        activeMaxSpeedMps: Float = 0f,
        activeSkiDistanceMeters: Double = 0.0
    ): GroupDailyStats {
        var totalRuns = 0
        var totalVerticalM = 0.0
        var maxSpeedMps = 0f
        var totalSkiDistM = 0.0

        for (session in sessions) {
            if (isRecordingOrPaused && activeSessionId != null && session.id == activeSessionId) {
                continue
            }
            val sessionTime = session.startTimeEpochMs
            if (sessionTime in startOfDayEpochMs until endOfDayEpochMs) {
                totalRuns += session.runCount.coerceAtLeast(0)
                if (session.totalDescentMeters.isFinite()) {
                    totalVerticalM += session.totalDescentMeters.coerceAtLeast(0.0)
                }
                if (session.maxSpeedMps.isFinite()) {
                    maxSpeedMps = max(maxSpeedMps, session.maxSpeedMps.coerceAtLeast(0f))
                }
                if (session.skiDistanceMeters.isFinite()) {
                    totalSkiDistM += session.skiDistanceMeters.coerceAtLeast(0.0)
                }
            }
        }

        if (isRecordingOrPaused) {
            totalRuns += activeRunsCount.coerceAtLeast(0)
            if (activeVerticalDropMeters.isFinite()) {
                totalVerticalM += activeVerticalDropMeters.coerceAtLeast(0.0)
            }
            if (activeMaxSpeedMps.isFinite()) {
                maxSpeedMps = max(maxSpeedMps, activeMaxSpeedMps.coerceAtLeast(0f))
            }
            if (activeSkiDistanceMeters.isFinite()) {
                totalSkiDistM += activeSkiDistanceMeters.coerceAtLeast(0.0)
            }
        }

        return GroupDailyStats(
            runsCount = totalRuns,
            verticalDropMeters = totalVerticalM,
            maxSpeedMps = maxSpeedMps,
            skiDistanceMeters = totalSkiDistM
        ).sanitized()
    }

    private fun isTiedOnPrimaryMetric(
        a: GroupDailyStats,
        b: GroupDailyStats,
        metric: GroupLeaderboardMetric
    ): Boolean = when (metric) {
        GroupLeaderboardMetric.VERTICAL_DROP ->
            abs(a.verticalDropMeters - b.verticalDropMeters) <= DOUBLE_TIE_EPSILON
        GroupLeaderboardMetric.RUNS ->
            a.runsCount == b.runsCount
        GroupLeaderboardMetric.MAX_SPEED ->
            abs(a.maxSpeedMps - b.maxSpeedMps) <= FLOAT_TIE_EPSILON
    }
}
