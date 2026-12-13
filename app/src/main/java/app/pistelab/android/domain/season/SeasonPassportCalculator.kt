package app.pistelab.android.domain.season

import app.pistelab.android.domain.model.SkiSession
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Pure-Kotlin geographic centroid in WGS84 decimal degrees.
 */
data class GeoCentroid(
    val latitude: Double,
    val longitude: Double
) {
    fun isValid(): Boolean =
        latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)
}

/**
 * Represents a winter ski season spanning August 1 of [startYear] through July 31 of
 * `[startYear + 1]` (e.g. `SkiSeasonKey(2025)` -> `"2025/2026"`).
 */
data class SkiSeasonKey(val startYear: Int) : Comparable<SkiSeasonKey> {

    val endYear: Int
        get() = startYear + 1

    val label: String
        get() = "$startYear/$endYear"

    fun previous(): SkiSeasonKey = SkiSeasonKey(startYear - 1)

    override fun compareTo(other: SkiSeasonKey): Int = startYear.compareTo(other.startYear)

    companion object {
        const val SEASON_START_MONTH: Int = 8 // August through July

        fun fromLocalDate(date: LocalDate): SkiSeasonKey {
            val seasonStartYear = if (date.monthValue >= SEASON_START_MONTH) {
                date.year
            } else {
                date.year - 1
            }
            return SkiSeasonKey(seasonStartYear)
        }

        fun fromEpochMillis(
            epochMs: Long,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): SkiSeasonKey {
            val localDate = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
            return fromLocalDate(localDate)
        }
    }
}

/**
 * Monthly aggregation bucket in SI units (`meters`, `milliseconds`).
 * When summarizing across All Seasons, [year] is `0` and buckets follow winter-cycle order (Aug–Jul).
 */
data class MonthlySeasonBucket(
    val year: Int,
    val month: Int,
    val skiDays: Int,
    val sessionCount: Int,
    val verticalDropMeters: Double,
    val cleanDistanceMeters: Double,
    val runCount: Int,
    val activeDurationMs: Long
)

/**
 * Aggregated statistics and representative GPS centroid for a visited ski resort.
 */
data class ResortPassportEntry(
    val resortName: String,
    val centroid: GeoCentroid?,
    val visitCount: Int,
    val sessionCount: Int,
    val totalVerticalDropMeters: Double,
    val totalCleanDistanceMeters: Double,
    val maxSpeedMps: Float,
    val lastVisitedEpochMs: Long,
    val latestSessionId: String
)

/**
 * Aggregated ski-day entry for a calendar date with normalized vertical intensity (`0f..1f`).
 */
data class SkiCalendarDay(
    val date: LocalDate,
    val sessionIds: List<String>,
    val primarySessionId: String,
    val totalVerticalDropMeters: Double,
    val totalCleanDistanceMeters: Double,
    val totalRuns: Int,
    val intensity: Float
)

/**
 * Season-to-season comparison between [currentSeason] and [previousSeason] in SI units.
 */
data class SeasonComparison(
    val currentSeason: SkiSeasonKey,
    val previousSeason: SkiSeasonKey,
    val hasPreviousSeasonData: Boolean,
    val previousSkiDays: Int,
    val previousVerticalDropMeters: Double,
    val previousCleanDistanceMeters: Double,
    val previousMaxSpeedMps: Float,
    val deltaSkiDays: Int,
    val deltaVerticalDropMeters: Double,
    val deltaCleanDistanceMeters: Double,
    val deltaMaxSpeedMps: Float
)

/**
 * Complete pure-domain Season Passport aggregate report in SI units.
 */
data class SeasonPassportReport(
    val selectedSeason: SkiSeasonKey?,
    val availableSeasons: List<SkiSeasonKey>,
    val sessions: List<SkiSession>,
    val totalSkiDays: Int,
    val sessionCount: Int,
    val totalVerticalDropMeters: Double,
    val totalCleanDistanceMeters: Double,
    val totalRuns: Int,
    val maxSpeedMps: Float,
    val activeSkiDurationMs: Long,
    val monthlyBreakdown: List<MonthlySeasonBucket>,
    val resortPassports: List<ResortPassportEntry>,
    val calendarDays: Map<LocalDate, SkiCalendarDay>,
    val calendarMonths: List<YearMonth>,
    val comparison: SeasonComparison?
)

/**
 * Pure-Kotlin SI calculator for Season Overview, Monthly Breakdown, Resort Passport centroids,
 * Winter Ski Calendar intensity map, and Season-to-Season comparison deltas.
 */
object SeasonPassportCalculator {

    private val WINTER_MONTH_ORDER = listOf(8, 9, 10, 11, 12, 1, 2, 3, 4, 5, 6, 7)
    private val CORE_WINTER_MONTHS = listOf(11, 12, 1, 2, 3, 4)

    fun availableSeasons(
        sessions: List<SkiSession>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackEpochMs: Long? = null
    ): List<SkiSeasonKey> {
        val distinct = sessions
            .asSequence()
            .filter { !it.isRecording }
            .map { SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) }
            .distinct()
            .sortedDescending()
            .toList()

        if (distinct.isNotEmpty()) return distinct
        return if (fallbackEpochMs != null) {
            listOf(SkiSeasonKey.fromEpochMillis(fallbackEpochMs, zoneId))
        } else {
            emptyList()
        }
    }

    /**
     * Computes representative arithmetic GPS centroid from raw `(latitude, longitude)` pairs,
     * discarding non-finite or `(0.0, 0.0)` coordinates.
     */
    fun computeCentroid(coordinates: List<Pair<Double, Double>>): GeoCentroid? {
        var latSum = 0.0
        var lonSum = 0.0
        var validCount = 0
        for ((lat, lon) in coordinates) {
            val candidate = GeoCentroid(lat, lon)
            if (candidate.isValid()) {
                latSum += lat
                lonSum += lon
                validCount += 1
            }
        }
        if (validCount == 0) return null
        return GeoCentroid(
            latitude = latSum / validCount,
            longitude = lonSum / validCount
        )
    }

    fun compute(
        sessions: List<SkiSession>,
        selectedSeason: SkiSeasonKey?,
        sessionCentroids: Map<String, GeoCentroid> = emptyMap(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackEpochMs: Long? = null
    ): SeasonPassportReport {
        val completed = sessions
            .filter { !it.isRecording }
            .sortedByDescending { it.startTimeEpochMs }

        val available = availableSeasons(
            sessions = completed,
            zoneId = zoneId,
            fallbackEpochMs = fallbackEpochMs
        )

        val matching = if (selectedSeason == null) {
            completed
        } else {
            completed.filter {
                SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == selectedSeason
            }
        }

        val totals = aggregateTotals(matching, zoneId)
        val monthlyBreakdown = buildMonthlyBreakdown(
            sessions = matching,
            selectedSeason = selectedSeason,
            zoneId = zoneId
        )
        val resortPassports = buildResortPassports(
            sessions = matching,
            sessionCentroids = sessionCentroids,
            zoneId = zoneId
        )
        val calendarDays = buildCalendarDays(matching, zoneId)
        val calendarMonths = buildCalendarMonths(
            selectedSeason = selectedSeason,
            availableSeasons = available,
            calendarDays = calendarDays
        )
        val comparison = selectedSeason?.let { current ->
            val previous = current.previous()
            val previousSessions = completed.filter {
                SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == previous
            }
            val prevTotals = aggregateTotals(previousSessions, zoneId)
            SeasonComparison(
                currentSeason = current,
                previousSeason = previous,
                hasPreviousSeasonData = previousSessions.isNotEmpty(),
                previousSkiDays = prevTotals.skiDays,
                previousVerticalDropMeters = prevTotals.verticalDropMeters,
                previousCleanDistanceMeters = prevTotals.cleanDistanceMeters,
                previousMaxSpeedMps = prevTotals.maxSpeedMps,
                deltaSkiDays = totals.skiDays - prevTotals.skiDays,
                deltaVerticalDropMeters = totals.verticalDropMeters - prevTotals.verticalDropMeters,
                deltaCleanDistanceMeters = totals.cleanDistanceMeters - prevTotals.cleanDistanceMeters,
                deltaMaxSpeedMps = totals.maxSpeedMps - prevTotals.maxSpeedMps
            )
        }

        return SeasonPassportReport(
            selectedSeason = selectedSeason,
            availableSeasons = available,
            sessions = matching,
            totalSkiDays = totals.skiDays,
            sessionCount = matching.size,
            totalVerticalDropMeters = totals.verticalDropMeters,
            totalCleanDistanceMeters = totals.cleanDistanceMeters,
            totalRuns = totals.totalRuns,
            maxSpeedMps = totals.maxSpeedMps,
            activeSkiDurationMs = totals.activeSkiDurationMs,
            monthlyBreakdown = monthlyBreakdown,
            resortPassports = resortPassports,
            calendarDays = calendarDays,
            calendarMonths = calendarMonths,
            comparison = comparison
        )
    }

    private data class SeasonTotals(
        val skiDays: Int,
        val verticalDropMeters: Double,
        val cleanDistanceMeters: Double,
        val totalRuns: Int,
        val maxSpeedMps: Float,
        val activeSkiDurationMs: Long
    )

    private fun aggregateTotals(sessions: List<SkiSession>, zoneId: ZoneId): SeasonTotals {
        if (sessions.isEmpty()) {
            return SeasonTotals(
                skiDays = 0,
                verticalDropMeters = 0.0,
                cleanDistanceMeters = 0.0,
                totalRuns = 0,
                maxSpeedMps = 0f,
                activeSkiDurationMs = 0L
            )
        }
        val dates = HashSet<LocalDate>(sessions.size)
        var vertical = 0.0
        var distance = 0.0
        var runs = 0
        var maxSpeed = 0f
        var activeMs = 0L

        for (session in sessions) {
            dates.add(Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zoneId).toLocalDate())
            vertical += session.totalDescentMeters.coerceAtLeast(0.0)
            distance += session.skiDistanceMeters.coerceAtLeast(0.0)
            runs += session.runCount.coerceAtLeast(0)
            if (session.maxSpeedMps.isFinite() && session.maxSpeedMps > maxSpeed) {
                maxSpeed = session.maxSpeedMps
            }
            activeMs += session.skiDurationMs.coerceAtLeast(0L)
        }

        return SeasonTotals(
            skiDays = dates.size,
            verticalDropMeters = vertical,
            cleanDistanceMeters = distance,
            totalRuns = runs,
            maxSpeedMps = maxSpeed,
            activeSkiDurationMs = activeMs
        )
    }

    private fun buildMonthlyBreakdown(
        sessions: List<SkiSession>,
        selectedSeason: SkiSeasonKey?,
        zoneId: ZoneId
    ): List<MonthlySeasonBucket> {
        val groupedByMonth = HashMap<Int, MutableList<Pair<LocalDate, SkiSession>>>()
        for (session in sessions) {
            val date = Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zoneId).toLocalDate()
            groupedByMonth.getOrPut(date.monthValue) { mutableListOf() }.add(date to session)
        }

        val activeMonths = buildSet {
            addAll(CORE_WINTER_MONTHS)
            addAll(groupedByMonth.keys)
        }

        return WINTER_MONTH_ORDER
            .filter { it in activeMonths }
            .map { month ->
                val entries = groupedByMonth[month].orEmpty()
                val year = when {
                    selectedSeason != null -> {
                        if (month >= SkiSeasonKey.SEASON_START_MONTH) {
                            selectedSeason.startYear
                        } else {
                            selectedSeason.endYear
                        }
                    }
                    else -> 0
                }
                val distinctDays = entries.mapTo(HashSet()) { it.first }.size
                MonthlySeasonBucket(
                    year = year,
                    month = month,
                    skiDays = distinctDays,
                    sessionCount = entries.size,
                    verticalDropMeters = entries.sumOf { it.second.totalDescentMeters.coerceAtLeast(0.0) },
                    cleanDistanceMeters = entries.sumOf { it.second.skiDistanceMeters.coerceAtLeast(0.0) },
                    runCount = entries.sumOf { it.second.runCount.coerceAtLeast(0) },
                    activeDurationMs = entries.sumOf { it.second.skiDurationMs.coerceAtLeast(0L) }
                )
            }
    }

    private fun buildResortPassports(
        sessions: List<SkiSession>,
        sessionCentroids: Map<String, GeoCentroid>,
        zoneId: ZoneId
    ): List<ResortPassportEntry> {
        data class MutableResortAcc(
            val displayName: String,
            val dates: MutableSet<LocalDate> = HashSet(),
            var sessionCount: Int = 0,
            var totalVerticalMeters: Double = 0.0,
            var totalDistanceMeters: Double = 0.0,
            var maxSpeedMps: Float = 0f,
            var lastVisitedEpochMs: Long = Long.MIN_VALUE,
            var latestSessionId: String = "",
            var latSum: Double = 0.0,
            var lonSum: Double = 0.0,
            var centroidCount: Int = 0
        )

        val byResortKey = LinkedHashMap<String, MutableResortAcc>()
        for (session in sessions) {
            val rawName = session.resortName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = rawName.lowercase(Locale.ROOT)
            val acc = byResortKey.getOrPut(key) { MutableResortAcc(displayName = rawName) }
            val localDate = Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zoneId).toLocalDate()
            acc.dates.add(localDate)
            acc.sessionCount += 1
            acc.totalVerticalMeters += session.totalDescentMeters.coerceAtLeast(0.0)
            acc.totalDistanceMeters += session.skiDistanceMeters.coerceAtLeast(0.0)
            if (session.maxSpeedMps.isFinite() && session.maxSpeedMps > acc.maxSpeedMps) {
                acc.maxSpeedMps = session.maxSpeedMps
            }
            if (session.startTimeEpochMs > acc.lastVisitedEpochMs) {
                acc.lastVisitedEpochMs = session.startTimeEpochMs
                acc.latestSessionId = session.id
            }
            val centroid = sessionCentroids[session.id]
            if (centroid != null && centroid.isValid()) {
                acc.latSum += centroid.latitude
                acc.lonSum += centroid.longitude
                acc.centroidCount += 1
            }
        }

        return byResortKey.values
            .map { acc ->
                val averageCentroid = if (acc.centroidCount > 0) {
                    GeoCentroid(
                        latitude = acc.latSum / acc.centroidCount,
                        longitude = acc.lonSum / acc.centroidCount
                    )
                } else {
                    null
                }
                ResortPassportEntry(
                    resortName = acc.displayName,
                    centroid = averageCentroid,
                    visitCount = acc.dates.size,
                    sessionCount = acc.sessionCount,
                    totalVerticalDropMeters = acc.totalVerticalMeters,
                    totalCleanDistanceMeters = acc.totalDistanceMeters,
                    maxSpeedMps = acc.maxSpeedMps,
                    lastVisitedEpochMs = acc.lastVisitedEpochMs,
                    latestSessionId = acc.latestSessionId
                )
            }
            .sortedWith(
                compareByDescending<ResortPassportEntry> { it.visitCount }
                    .thenByDescending { it.totalVerticalDropMeters }
                    .thenBy { it.resortName.lowercase(Locale.ROOT) }
            )
    }

    private fun buildCalendarDays(
        sessions: List<SkiSession>,
        zoneId: ZoneId
    ): Map<LocalDate, SkiCalendarDay> {
        if (sessions.isEmpty()) return emptyMap()

        val grouped = LinkedHashMap<LocalDate, MutableList<SkiSession>>()
        for (session in sessions) {
            val date = Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zoneId).toLocalDate()
            grouped.getOrPut(date) { mutableListOf() }.add(session)
        }

        val maxDailyVertical = grouped.values
            .maxOfOrNull { daySessions ->
                daySessions.sumOf { it.totalDescentMeters.coerceAtLeast(0.0) }
            }
            ?.coerceAtLeast(1.0)
            ?: 1.0

        val result = LinkedHashMap<LocalDate, SkiCalendarDay>(grouped.size)
        for ((date, daySessions) in grouped) {
            val sortedDay = daySessions.sortedByDescending { it.startTimeEpochMs }
            val primary = sortedDay.maxByOrNull { it.totalDescentMeters } ?: sortedDay.first()
            val totalVertical = sortedDay.sumOf { it.totalDescentMeters.coerceAtLeast(0.0) }
            val totalDistance = sortedDay.sumOf { it.skiDistanceMeters.coerceAtLeast(0.0) }
            val totalRuns = sortedDay.sumOf { it.runCount.coerceAtLeast(0) }
            val rawRatio = (totalVertical / maxDailyVertical).toFloat().coerceIn(0f, 1f)
            // Keep recorded ski days clearly distinguishable even on light warm-up days
            val intensity = (0.25f + 0.75f * rawRatio).coerceIn(0.25f, 1f)

            result[date] = SkiCalendarDay(
                date = date,
                sessionIds = sortedDay.map { it.id },
                primarySessionId = primary.id,
                totalVerticalDropMeters = totalVertical,
                totalCleanDistanceMeters = totalDistance,
                totalRuns = totalRuns,
                intensity = intensity
            )
        }
        return result
    }

    private fun buildCalendarMonths(
        selectedSeason: SkiSeasonKey?,
        availableSeasons: List<SkiSeasonKey>,
        calendarDays: Map<LocalDate, SkiCalendarDay>
    ): List<YearMonth> {
        if (selectedSeason != null) {
            val months = linkedSetOf(
                YearMonth.of(selectedSeason.startYear, 11),
                YearMonth.of(selectedSeason.startYear, 12),
                YearMonth.of(selectedSeason.endYear, 1),
                YearMonth.of(selectedSeason.endYear, 2),
                YearMonth.of(selectedSeason.endYear, 3),
                YearMonth.of(selectedSeason.endYear, 4)
            )
            calendarDays.keys.forEach { months.add(YearMonth.from(it)) }
            return months.sorted()
        }

        if (calendarDays.isNotEmpty()) {
            return calendarDays.keys
                .map { YearMonth.from(it) }
                .distinct()
                .sorted()
        }

        val fallback = availableSeasons.firstOrNull() ?: return emptyList()
        return listOf(
            YearMonth.of(fallback.startYear, 11),
            YearMonth.of(fallback.startYear, 12),
            YearMonth.of(fallback.endYear, 1),
            YearMonth.of(fallback.endYear, 2),
            YearMonth.of(fallback.endYear, 3),
            YearMonth.of(fallback.endYear, 4)
        )
    }
}
