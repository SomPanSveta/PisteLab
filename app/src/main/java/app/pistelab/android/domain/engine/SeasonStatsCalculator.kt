package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SkiSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
        val longestDaySessionId: String?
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
        zoneId: ZoneId = ZoneId.systemDefault()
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
            longestDaySessionId = longestSession?.id
        )
    }
}
