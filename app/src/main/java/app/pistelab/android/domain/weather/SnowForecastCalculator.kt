package app.pistelab.android.domain.weather

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Raw Open-Meteo hourly mountain forecast arrays passed into [SnowForecastCalculator].
 *
 * Units follow Open-Meteo API defaults with `wind_speed_unit=ms` and `temperature_unit=celsius`:
 * - [timeIso]: local timestamps `"yyyy-MM-dd'T'HH:mm"` in the resort's timezone (`timezone=auto`)
 * - [temperatureC]: `°C`
 * - [snowfallCm]: `cm` per hour
 * - [snowDepthMeters]: `m` on the ground (converted to `cm` by [SnowForecastCalculator])
 * - [freezingLevelMeters]: `m` above sea level
 * - [windSpeedMps], [windGustsMps]: `m/s`
 * - [weatherCode]: WMO interpretation code (`0..99`)
 * - [precipProbabilityPct]: `0..100`
 */
data class HourlySnowForecastInput(
    val timeIso: List<String>,
    val temperatureC: List<Double?> = emptyList(),
    val snowfallCm: List<Double?> = emptyList(),
    val snowDepthMeters: List<Double?> = emptyList(),
    val freezingLevelMeters: List<Double?> = emptyList(),
    val windSpeedMps: List<Double?> = emptyList(),
    val windGustsMps: List<Double?> = emptyList(),
    val weatherCode: List<Int?> = emptyList(),
    val precipProbabilityPct: List<Int?> = emptyList()
)

/**
 * Pure-Kotlin mountain snow forecast aggregator (zero `android.*` dependencies, SI units only).
 *
 * Key skier-centric rules:
 * - **Overnight snowfall** for day `D`: sum of hourly snowfall from `(D - 1) 16:00` through
 *   `D 07:59` (fresh powder accumulating after lifts close for morning first chair).
 * - **Daytime snowfall** for day `D`: sum of hourly snowfall from `D 08:00` through `D 15:59`.
 * - **Freezing level** daytime average and **summit wind/gust** maxima evaluate ski hours
 *   `08:00..16:00` (falling back to all hours of day `D` if ski-hour samples are missing).
 * - **Wind-hold risk**: `gusts >= 20 m/s` or `wind >= 15 m/s` -> [WindRiskTier.WIND_HOLD_RISK];
 *   `gusts >= 15 m/s` or `wind >= 11 m/s` -> [WindRiskTier.HIGH]; `gusts >= 10 m/s` ->
 *   [WindRiskTier.MODERATE]; else [WindRiskTier.CALM].
 * - **Powder Alert**: `overnightSnowfallCm >= 10.0 || totalSnowfallCm >= 15.0`.
 */
object SnowForecastCalculator {

    const val POWDER_ALERT_OVERNIGHT_CM = 10.0
    const val POWDER_ALERT_TOTAL_CM = 15.0

    const val WIND_HOLD_GUST_MPS = 20.0
    const val WIND_HOLD_SUSTAINED_MPS = 15.0
    const val HIGH_WIND_GUST_MPS = 15.0
    const val HIGH_WIND_SUSTAINED_MPS = 11.0
    const val MODERATE_WIND_GUST_MPS = 10.0

    private const val OVERNIGHT_START_HOUR = 16
    private const val SKI_DAY_START_HOUR = 8
    private const val DAYTIME_SNOW_END_HOUR_INCLUSIVE = 15
    private const val SKI_HOURS_END_HOUR_INCLUSIVE = 16
    private const val CM_PER_METER = 100.0
    private const val MAX_FORECAST_DAYS = 10

    private val ISO_MINUTE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    private data class ParsedHourSample(
        val dateTime: LocalDateTime,
        val date: LocalDate,
        val hour: Int,
        val temperatureC: Double?,
        val snowfallCm: Double?,
        val snowDepthMeters: Double?,
        val freezingLevelMeters: Double?,
        val windSpeedMps: Double?,
        val windGustsMps: Double?,
        val weatherCode: Int?,
        val precipProbabilityPct: Int?
    )

    fun calculate(
        resort: FavoriteResort,
        input: HourlySnowForecastInput,
        fetchedAtEpochMs: Long,
        timezoneId: String,
        resolvedSummitElevationMeters: Int? = resort.summitElevationMeters,
        nowLocalDateTime: LocalDateTime? = null
    ): ResortSnowForecast {
        val samples = parseSamples(input)
        if (samples.isEmpty()) {
            return ResortSnowForecast(
                resort = resort,
                fetchedAtEpochMs = fetchedAtEpochMs,
                timezoneId = timezoneId.ifBlank { "UTC" },
                summitElevationMeters = resolvedSummitElevationMeters ?: resort.summitElevationMeters,
                next24hSnowfallCm = 0.0,
                next72hSnowfallCm = 0.0,
                total10DaySnowfallCm = 0.0,
                nextOvernightSnowfallCm = 0.0,
                days = emptyList(),
                isStale = false
            )
        }

        val sortedSamples = samples.sortedBy { it.dateTime }
        val samplesByDate: Map<LocalDate, List<ParsedHourSample>> = sortedSamples.groupBy { it.date }

        val referenceTime = (nowLocalDateTime ?: sortedSamples.first().dateTime)
            .truncatedTo(ChronoUnit.HOURS)
        val referenceDate = referenceTime.toLocalDate()

        // Include up to 10 forecast dates starting from referenceDate when available; if all data
        // precedes referenceDate (e.g. archived/test fixtures), preserve all distinct dates in order.
        val allDates = samplesByDate.keys.sorted()
        val futureOrTodayDates = allDates.filter { !it.isBefore(referenceDate) }
        val targetDates = (if (futureOrTodayDates.isNotEmpty()) futureOrTodayDates else allDates)
            .take(MAX_FORECAST_DAYS)

        val days = targetDates.map { date ->
            val currentDaySamples = samplesByDate[date].orEmpty()
            val previousDaySamples = samplesByDate[date.minusDays(1)].orEmpty()
            aggregateDay(
                date = date,
                currentDaySamples = currentDaySamples,
                previousDaySamples = previousDaySamples
            )
        }

        val next24h = sumSnowfallInWindow(
            samples = sortedSamples,
            startInclusive = referenceTime,
            endExclusive = referenceTime.plusHours(24L)
        )
        val next72h = sumSnowfallInWindow(
            samples = sortedSamples,
            startInclusive = referenceTime,
            endExclusive = referenceTime.plusHours(72L)
        )
        val total10Day = days.sumOf { it.totalSnowfallCm }

        // Before 08:00 local time, the active/upcoming fresh morning snow is today's overnight
        // window; once lifts open (>= 08:00), highlight tonight -> tomorrow morning's overnight.
        val nextOvernightDate = if (referenceTime.hour < SKI_DAY_START_HOUR) {
            referenceDate
        } else {
            referenceDate.plusDays(1)
        }
        val nextOvernight = days
            .firstOrNull { it.dateIso == nextOvernightDate.toString() }
            ?.overnightSnowfallCm
            ?: days.firstOrNull()?.overnightSnowfallCm
            ?: 0.0

        return ResortSnowForecast(
            resort = resort,
            fetchedAtEpochMs = fetchedAtEpochMs,
            timezoneId = timezoneId.ifBlank { "UTC" },
            summitElevationMeters = resolvedSummitElevationMeters ?: resort.summitElevationMeters,
            next24hSnowfallCm = next24h,
            next72hSnowfallCm = next72h,
            total10DaySnowfallCm = total10Day,
            nextOvernightSnowfallCm = nextOvernight,
            days = days,
            isStale = false
        )
    }

    fun classifyWindRisk(
        sustainedMaxMps: Double,
        gustMaxMps: Double
    ): WindRiskTier {
        val safeWind = if (sustainedMaxMps.isFinite()) sustainedMaxMps.coerceAtLeast(0.0) else 0.0
        val safeGust = if (gustMaxMps.isFinite()) gustMaxMps.coerceAtLeast(0.0) else 0.0
        return when {
            safeGust >= WIND_HOLD_GUST_MPS || safeWind >= WIND_HOLD_SUSTAINED_MPS -> {
                WindRiskTier.WIND_HOLD_RISK
            }
            safeGust >= HIGH_WIND_GUST_MPS || safeWind >= HIGH_WIND_SUSTAINED_MPS -> {
                WindRiskTier.HIGH
            }
            safeGust >= MODERATE_WIND_GUST_MPS -> WindRiskTier.MODERATE
            else -> WindRiskTier.CALM
        }
    }

    fun isPowderAlert(
        overnightSnowfallCm: Double,
        totalSnowfallCm: Double
    ): Boolean {
        val safeOvernight = if (overnightSnowfallCm.isFinite()) overnightSnowfallCm else 0.0
        val safeTotal = if (totalSnowfallCm.isFinite()) totalSnowfallCm else 0.0
        return safeOvernight >= POWDER_ALERT_OVERNIGHT_CM || safeTotal >= POWDER_ALERT_TOTAL_CM
    }

    private fun aggregateDay(
        date: LocalDate,
        currentDaySamples: List<ParsedHourSample>,
        previousDaySamples: List<ParsedHourSample>
    ): SnowForecastDay {
        var overnightSnowCm = 0.0
        for (sample in previousDaySamples) {
            if (sample.hour >= OVERNIGHT_START_HOUR) {
                sample.snowfallCm?.let { overnightSnowCm += it }
            }
        }
        for (sample in currentDaySamples) {
            if (sample.hour < SKI_DAY_START_HOUR) {
                sample.snowfallCm?.let { overnightSnowCm += it }
            }
        }

        var daytimeSnowCm = 0.0
        for (sample in currentDaySamples) {
            if (sample.hour in SKI_DAY_START_HOUR..DAYTIME_SNOW_END_HOUR_INCLUSIVE) {
                sample.snowfallCm?.let { daytimeSnowCm += it }
            }
        }

        val totalSnowCm = overnightSnowCm + daytimeSnowCm

        val skiHourSamples = currentDaySamples.filter {
            it.hour in SKI_DAY_START_HOUR..SKI_HOURS_END_HOUR_INCLUSIVE
        }

        val temps = currentDaySamples.mapNotNull { it.temperatureC }
        val tempMinC = temps.minOrNull()
        val tempMaxC = temps.maxOrNull()

        val skiSnowDepthMeters = skiHourSamples.mapNotNull { it.snowDepthMeters }
        val allSnowDepthMeters = if (skiSnowDepthMeters.isNotEmpty()) {
            skiSnowDepthMeters
        } else {
            currentDaySamples.mapNotNull { it.snowDepthMeters }
        }
        val snowDepthCm = if (allSnowDepthMeters.isNotEmpty()) {
            allSnowDepthMeters.average() * CM_PER_METER
        } else {
            null
        }

        val allFreezing = currentDaySamples.mapNotNull { it.freezingLevelMeters }
        val skiFreezing = skiHourSamples.mapNotNull { it.freezingLevelMeters }
        val freezingMin = allFreezing.minOrNull()
        val freezingMax = allFreezing.maxOrNull()
        val freezingDayAvg = when {
            skiFreezing.isNotEmpty() -> skiFreezing.average()
            allFreezing.isNotEmpty() -> allFreezing.average()
            else -> null
        }

        val skiWind = skiHourSamples.mapNotNull { it.windSpeedMps }
        val windMax = (if (skiWind.isNotEmpty()) skiWind else currentDaySamples.mapNotNull { it.windSpeedMps })
            .maxOrNull()
            ?: 0.0

        val skiGusts = skiHourSamples.mapNotNull { it.windGustsMps }
        val gustMax = (if (skiGusts.isNotEmpty()) skiGusts else currentDaySamples.mapNotNull { it.windGustsMps })
            .maxOrNull()
            ?: 0.0

        val windRisk = classifyWindRisk(sustainedMaxMps = windMax, gustMaxMps = gustMax)

        val skiWeatherCodes = skiHourSamples.mapNotNull { it.weatherCode }
        val weatherPool = skiWeatherCodes.ifEmpty { currentDaySamples.mapNotNull { it.weatherCode } }
        val dominantWeatherCode = selectRepresentativeWeatherCode(weatherPool)

        val precipProbPct = currentDaySamples
            .mapNotNull { it.precipProbabilityPct }
            .maxOrNull()

        val powderAlert = isPowderAlert(
            overnightSnowfallCm = overnightSnowCm,
            totalSnowfallCm = totalSnowCm
        )

        return SnowForecastDay(
            dateIso = date.toString(),
            overnightSnowfallCm = overnightSnowCm,
            daytimeSnowfallCm = daytimeSnowCm,
            totalSnowfallCm = totalSnowCm,
            snowDepthCm = snowDepthCm,
            tempMinC = tempMinC,
            tempMaxC = tempMaxC,
            freezingLevelMinMeters = freezingMin,
            freezingLevelMaxMeters = freezingMax,
            freezingLevelDayAvgMeters = freezingDayAvg,
            summitWindMaxMps = windMax,
            summitGustMaxMps = gustMax,
            weatherCode = dominantWeatherCode,
            precipProbabilityPct = precipProbPct,
            windRiskTier = windRisk,
            isPowderAlert = powderAlert
        )
    }

    private fun sumSnowfallInWindow(
        samples: List<ParsedHourSample>,
        startInclusive: LocalDateTime,
        endExclusive: LocalDateTime
    ): Double {
        var sum = 0.0
        for (sample in samples) {
            if (!sample.dateTime.isBefore(startInclusive) && sample.dateTime.isBefore(endExclusive)) {
                sample.snowfallCm?.let { sum += it }
            }
        }
        return sum
    }

    private fun parseSamples(input: HourlySnowForecastInput): List<ParsedHourSample> {
        val count = input.timeIso.size
        if (count == 0) return emptyList()
        val result = ArrayList<ParsedHourSample>(count)
        for (idx in 0 until count) {
            val rawTime = input.timeIso[idx]
            val ldt = parseIsoLocalDateTime(rawTime) ?: continue
            result.add(
                ParsedHourSample(
                    dateTime = ldt,
                    date = ldt.toLocalDate(),
                    hour = ldt.hour,
                    temperatureC = input.temperatureC.getOrNull(idx)?.takeIf { it.isFinite() },
                    snowfallCm = input.snowfallCm.getOrNull(idx)
                        ?.takeIf { it.isFinite() }
                        ?.coerceAtLeast(0.0),
                    snowDepthMeters = input.snowDepthMeters.getOrNull(idx)
                        ?.takeIf { it.isFinite() }
                        ?.coerceAtLeast(0.0),
                    freezingLevelMeters = input.freezingLevelMeters.getOrNull(idx)
                        ?.takeIf { it.isFinite() },
                    windSpeedMps = input.windSpeedMps.getOrNull(idx)
                        ?.takeIf { it.isFinite() }
                        ?.coerceAtLeast(0.0),
                    windGustsMps = input.windGustsMps.getOrNull(idx)
                        ?.takeIf { it.isFinite() }
                        ?.coerceAtLeast(0.0),
                    weatherCode = input.weatherCode.getOrNull(idx)?.takeIf { it in 0..99 },
                    precipProbabilityPct = input.precipProbabilityPct.getOrNull(idx)
                        ?.coerceIn(0, 100)
                )
            )
        }
        return result
    }

    private fun parseIsoLocalDateTime(raw: String): LocalDateTime? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            LocalDateTime.parse(trimmed, ISO_MINUTE_FORMATTER)
        }.recoverCatching {
            LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        }.getOrNull()
    }

    /**
     * Picks the most ski-relevant WMO weather code during ski hours, prioritizing storms and
     * snowfall over morning fog or clear intervals.
     */
    private fun selectRepresentativeWeatherCode(codes: List<Int>): Int? {
        if (codes.isEmpty()) return null
        return codes.maxByOrNull { weatherSeverityRank(it) }
    }

    private fun weatherSeverityRank(code: Int): Int = when (code) {
        in 95..99 -> 900 + code
        75 -> 860
        86 -> 850
        73 -> 840
        85 -> 830
        71, 77 -> 820
        65, 67, 82 -> 750
        63, 66, 81 -> 740
        61, 80 -> 730
        in 51..57 -> 710
        45, 48 -> 500
        3 -> 300
        2 -> 200
        1 -> 150
        0 -> 100
        else -> 50
    }
}
