package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Represents a winter ski season running from September 1 of [startYear] through August 31 of
 * `[startYear + 1]` (e.g. `WinterSeason(2026)` -> `"2026/27"`).
 */
data class WinterSeason(val startYear: Int) : Comparable<WinterSeason> {

    val endYear: Int
        get() = startYear + 1

    val label: String
        get() {
            val shortEnd = (endYear % 100).let { if (it < 0) it + 100 else it }
            return "$startYear/${shortEnd.toString().padStart(2, '0')}"
        }

    override fun compareTo(other: WinterSeason): Int = startYear.compareTo(other.startYear)

    companion object {
        private const val SEASON_START_MONTH = 9 // September

        fun fromEpochMillis(
            epochMs: Long,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): WinterSeason {
            val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
            val seasonStartYear = if (zdt.monthValue >= SEASON_START_MONTH) {
                zdt.year
            } else {
                zdt.year - 1
            }
            return WinterSeason(seasonStartYear)
        }
    }
}

/**
 * Pure-Kotlin SI aggregator for seasonal and all-time ski statistics and personal records.
 */
object SeasonStatsCalculator {

    data class PersonalBestsSummary(
        val maxSpeedMps: Float = 0f,
        val maxSpeedSessionId: String? = null,
        val longestDayDistanceMeters: Double = 0.0,
        val longestDaySessionId: String? = null,
        val maxDailyDescentMeters: Double = 0.0,
        val maxDailyDescentSessionId: String? = null,
        val maxSlopeDeg: Float = 0f,
        val maxSlopeSessionId: String? = null,
        val longestSingleRunMeters: Double = 0.0,
        val longestSingleRunSessionId: String? = null,
        val longestSingleRunPisteName: String? = null,
        val topResortName: String? = null,
        val topResortDaysCount: Int = 0
    ) {
        val hasAnyRecord: Boolean
            get() = maxSpeedSessionId != null ||
                longestDaySessionId != null ||
                maxDailyDescentSessionId != null ||
                longestSingleRunSessionId != null ||
                topResortName != null
    }

    data class DisciplineStatsSummary(
        val mode: SkiMode,
        val sessionCount: Int,
        val cleanDistanceMeters: Double,
        val verticalDropMeters: Double,
        val totalAscentMeters: Double,
        val maxSpeedMps: Float
    )

    data class SeasonSummary(
        val season: WinterSeason?,
        val sessions: List<SkiSession>,
        val skiDaysCount: Int,
        val sessionCount: Int,
        val totalSkiDistanceMeters: Double,
        val totalDescentMeters: Double,
        val totalRunCount: Int,
        val maxSpeedMps: Float,
        val maxSpeedSessionId: String?,
        val longestDayDistanceMeters: Double,
        val longestDaySessionId: String?,
        val personalBests: PersonalBestsSummary = PersonalBestsSummary(),
        val disciplineBreakdown: List<DisciplineStatsSummary> = emptyList()
    )

    /**
     * Returns all distinct winter seasons represented by completed sessions, sorted newest-first.
     * When [fallbackEpochMs] is provided and no completed sessions exist, returns the season
     * containing [fallbackEpochMs].
     */
    fun availableSeasons(
        sessions: List<SkiSession>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackEpochMs: Long? = null
    ): List<WinterSeason> {
        val distinct = sessions
            .asSequence()
            .filter { !it.isRecording }
            .map { WinterSeason.fromEpochMillis(it.startTimeEpochMs, zoneId) }
            .distinct()
            .sortedDescending()
            .toList()

        if (distinct.isNotEmpty()) return distinct
        return if (fallbackEpochMs != null) {
            listOf(WinterSeason.fromEpochMillis(fallbackEpochMs, zoneId))
        } else {
            emptyList()
        }
    }

    /**
     * Filters completed sessions to [season] (or includes all completed sessions when [season] is
     * `null`) and computes SI totals and personal records.
     */
    fun summarize(
        sessions: List<SkiSession>,
        season: WinterSeason?,
        zoneId: ZoneId = ZoneId.systemDefault(),
        allValidRuns: List<SessionSegment> = emptyList()
    ): SeasonSummary {
        val matching = sessions
            .filter { !it.isRecording }
            .filter { session ->
                season == null ||
                    WinterSeason.fromEpochMillis(session.startTimeEpochMs, zoneId) == season
            }
            .sortedByDescending { it.startTimeEpochMs }

        if (matching.isEmpty()) {
            return SeasonSummary(
                season = season,
                sessions = emptyList(),
                skiDaysCount = 0,
                sessionCount = 0,
                totalSkiDistanceMeters = 0.0,
                totalDescentMeters = 0.0,
                totalRunCount = 0,
                maxSpeedMps = 0f,
                maxSpeedSessionId = null,
                longestDayDistanceMeters = 0.0,
                longestDaySessionId = null
            )
        }

        val distinctDates = HashSet<LocalDate>(matching.size)
        var totalDistance = 0.0
        var totalDescent = 0.0
        var totalRuns = 0

        for (session in matching) {
            val localDate = Instant.ofEpochMilli(session.startTimeEpochMs)
                .atZone(zoneId)
                .toLocalDate()
            distinctDates.add(localDate)
            totalDistance += session.skiDistanceMeters
            totalDescent += session.totalDescentMeters
            totalRuns += session.runCount
        }

        val fastestSession = matching
            .filter { it.maxSpeedMps > 0f }
            .maxByOrNull { it.maxSpeedMps }
        val longestSession = matching
            .filter { it.skiDistanceMeters > 0.0 }
            .maxByOrNull { it.skiDistanceMeters }
        val biggestDescentSession = matching
            .filter { it.totalDescentMeters > 0.0 }
            .maxByOrNull { it.totalDescentMeters }
        val steepestSession = matching
            .filter { it.maxSlopeDeg > 0f }
            .maxByOrNull { it.maxSlopeDeg }

        val matchingSessionIds = matching.mapTo(HashSet(matching.size)) { it.id }
        val longestRun = allValidRuns
            .filter {
                it.type == SegmentType.SKIING &&
                    it.runNumber != null &&
                    it.sessionId in matchingSessionIds &&
                    it.distanceMeters > 0.0
            }
            .maxByOrNull { it.distanceMeters }

        // Top resort by distinct ski days
        val resortDays = LinkedHashMap<String, Pair<String, MutableSet<LocalDate>>>()
        for (session in matching) {
            val resort = session.resortName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = resort.lowercase(Locale.ROOT)
            val date = Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zoneId).toLocalDate()
            val entry = resortDays.getOrPut(key) { resort to HashSet() }
            entry.second.add(date)
        }
        val topResort = resortDays.values.maxByOrNull { it.second.size }

        val personalBests = PersonalBestsSummary(
            maxSpeedMps = fastestSession?.maxSpeedMps ?: 0f,
            maxSpeedSessionId = fastestSession?.id,
            longestDayDistanceMeters = longestSession?.skiDistanceMeters ?: 0.0,
            longestDaySessionId = longestSession?.id,
            maxDailyDescentMeters = biggestDescentSession?.totalDescentMeters ?: 0.0,
            maxDailyDescentSessionId = biggestDescentSession?.id,
            maxSlopeDeg = steepestSession?.maxSlopeDeg ?: 0f,
            maxSlopeSessionId = steepestSession?.id,
            longestSingleRunMeters = longestRun?.distanceMeters ?: 0.0,
            longestSingleRunSessionId = longestRun?.sessionId,
            longestSingleRunPisteName = longestRun?.featureName?.trim()?.takeIf { it.isNotEmpty() },
            topResortName = topResort?.first,
            topResortDaysCount = topResort?.second?.size ?: 0
        )

        val disciplineBreakdown = matching
            .groupBy { it.mode }
            .map { (mode, modeSessions) ->
                DisciplineStatsSummary(
                    mode = mode,
                    sessionCount = modeSessions.size,
                    cleanDistanceMeters = modeSessions.sumOf { it.skiDistanceMeters },
                    verticalDropMeters = modeSessions.sumOf { it.totalDescentMeters },
                    totalAscentMeters = modeSessions.sumOf { it.totalAscentMeters },
                    maxSpeedMps = modeSessions.maxOfOrNull { it.maxSpeedMps } ?: 0f
                )
            }
            .sortedWith(
                compareByDescending<DisciplineStatsSummary> { it.sessionCount }
                    .thenByDescending { it.cleanDistanceMeters }
                    .thenBy { it.mode.ordinal }
            )

        return SeasonSummary(
            season = season,
            sessions = matching,
            skiDaysCount = distinctDates.size,
            sessionCount = matching.size,
            totalSkiDistanceMeters = totalDistance,
            totalDescentMeters = totalDescent,
            totalRunCount = totalRuns,
            maxSpeedMps = fastestSession?.maxSpeedMps ?: 0f,
            maxSpeedSessionId = fastestSession?.id,
            longestDayDistanceMeters = longestSession?.skiDistanceMeters ?: 0.0,
            longestDaySessionId = longestSession?.id,
            personalBests = personalBests,
            disciplineBreakdown = disciplineBreakdown
        )
    }
}
