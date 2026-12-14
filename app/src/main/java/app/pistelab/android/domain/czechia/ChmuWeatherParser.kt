package app.pistelab.android.domain.czechia

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for ČHMÚ Open Data 10-minute station files
 * (`https://opendata.chmi.cz/meteorology/climate/now/data/10m-{WSI}-{YYYYMMDD}.json`).
 *
 * Selects the latest valid observation per meteorological element independently so an older snow
 * depth (`SCEa`) observation is never overwritten by a newer temperature (`T`) row. Strictly SI
 * units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth, `mm` 10-min precipitation) with zero
 * `android.*` imports.
 */
object ChmuWeatherParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val UTC_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE

    private const val ELEMENT_TEMPERATURE = "T"
    private const val ELEMENT_WIND_SPEED = "F"
    private const val ELEMENT_WIND_GUST = "FMAX"
    private const val ELEMENT_WIND_DIR = "D"
    private const val ELEMENT_HUMIDITY = "H"
    private const val ELEMENT_PRESSURE = "P"
    private const val ELEMENT_PRECIP_10M = "SRA10M"
    private const val ELEMENT_SNOW_DEPTH_AUTO = "SCEA"

    private data class TimestampedFloat(
        val timestampEpochMs: Long,
        val value: Float
    )

    /**
     * Returns `[todayUtcYyyyMmDd, yesterdayUtcYyyyMmDd]` in UTC (`YYYYMMDD`), supporting automatic
     * fallback across the `00:00Z–00:25Z` ČHMÚ daily file rollover window.
     */
    fun utcDateStringsForFallback(nowEpochMs: Long): List<String> {
        val todayUtc = Instant.ofEpochMilli(nowEpochMs).atZone(ZoneOffset.UTC).toLocalDate()
        val yesterdayUtc = todayUtc.minusDays(1)
        return listOf(
            todayUtc.format(UTC_DATE_FORMATTER),
            yesterdayUtc.format(UTC_DATE_FORMATTER)
        )
    }

    /**
     * Parses a ČHMÚ `10m-{WSI}-{YYYYMMDD}.json` payload for [station].
     */
    fun parseStation10mPayload(
        rawJson: String,
        station: ChmuStationSpec
    ): Result<ChmuStationReading> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ČHMÚ 10m JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }

        val outerData = rootObj["data"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing outer 'data' object in ČHMÚ payload"))
        val innerData = outerData["data"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing inner 'data.data' object in ČHMÚ payload"))

        val headerStr = (innerData["header"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val columnIndices = parseHeaderIndices(headerStr)
        val stationIdx = columnIndices["STATION"] ?: 0
        val elementIdx = columnIndices["ELEMENT"] ?: 1
        val dtIdx = columnIndices["DT"] ?: 2
        val valIdx = columnIndices["VAL"] ?: 3

        val valuesArr = innerData["values"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'data.data.values' array in ČHMÚ payload"))

        val latestByElement = HashMap<String, TimestampedFloat>(8)

        for (elem in valuesArr) {
            val row = elem as? JsonArray ?: continue
            val requiredSize = maxOf(stationIdx, elementIdx, dtIdx, valIdx) + 1
            if (row.size < requiredSize) continue

            val rowStation = (row[stationIdx] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!rowStation.isNullOrEmpty() && !rowStation.equals(station.stationWsi, ignoreCase = true)) {
                continue
            }

            val elementCode = (row[elementIdx] as? JsonPrimitive)
                ?.contentOrNull
                ?.trim()
                ?.uppercase(Locale.ROOT)
                ?: continue
            if (!isTrackedElement(elementCode)) continue

            val dtRaw = (row[dtIdx] as? JsonPrimitive)?.contentOrNull ?: continue
            val tsMs = parseUtcIsoTimestamp(dtRaw) ?: continue

            val rawFloat = (row[valIdx] as? JsonPrimitive)?.floatOrNull ?: continue
            if (!rawFloat.isFinite()) continue
            if (!isWithinSanityBounds(elementCode, rawFloat)) continue

            val existing = latestByElement[elementCode]
            if (existing == null || tsMs >= existing.timestampEpochMs) {
                latestByElement[elementCode] = TimestampedFloat(tsMs, rawFloat)
            }
        }

        if (latestByElement.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No valid ČHMÚ observations found for station ${station.stationWsi}")
            )
        }

        val maxObservedMs = latestByElement.values.maxOf { it.timestampEpochMs }
        val temperatureC = latestByElement[ELEMENT_TEMPERATURE]?.value
        val windSpeedMps = latestByElement[ELEMENT_WIND_SPEED]?.value
        val windGustMps = latestByElement[ELEMENT_WIND_GUST]?.value
        val windDirectionDeg = latestByElement[ELEMENT_WIND_DIR]?.value
        val pressureHpa = latestByElement[ELEMENT_PRESSURE]?.value
        val humidityPct = latestByElement[ELEMENT_HUMIDITY]?.value?.roundToInt()?.coerceIn(0, 100)
        val snowDepthMeters = latestByElement[ELEMENT_SNOW_DEPTH_AUTO]?.value?.let { it / 100f }
        val precip10mMm = latestByElement[ELEMENT_PRECIP_10M]?.value

        return Result.success(
            ChmuStationReading(
                stationWsi = station.stationWsi,
                stationName = station.name,
                elevationMeters = station.elevationMeters,
                latitude = station.latitude,
                longitude = station.longitude,
                observedAtEpochMs = maxObservedMs,
                temperatureC = temperatureC,
                windSpeedMps = windSpeedMps,
                windGustMps = windGustMps,
                windDirectionDeg = windDirectionDeg,
                pressureHpa = pressureHpa,
                humidityPct = humidityPct,
                snowDepthMeters = snowDepthMeters,
                precip10mMm = precip10mMm
            )
        )
    }

    private fun parseHeaderIndices(header: String): Map<String, Int> {
        if (header.isBlank()) return emptyMap()
        val out = HashMap<String, Int>(6)
        header.split(',').forEachIndexed { idx, rawCol ->
            val col = rawCol.trim().uppercase(Locale.ROOT)
            if (col.isNotEmpty()) {
                out[col] = idx
            }
        }
        return out
    }

    private fun isTrackedElement(elementCode: String): Boolean = when (elementCode) {
        ELEMENT_TEMPERATURE,
        ELEMENT_WIND_SPEED,
        ELEMENT_WIND_GUST,
        ELEMENT_WIND_DIR,
        ELEMENT_HUMIDITY,
        ELEMENT_PRESSURE,
        ELEMENT_PRECIP_10M,
        ELEMENT_SNOW_DEPTH_AUTO -> true
        else -> false
    }

    private fun isWithinSanityBounds(elementCode: String, value: Float): Boolean = when (elementCode) {
        ELEMENT_TEMPERATURE -> value in -50f..50f
        ELEMENT_WIND_SPEED, ELEMENT_WIND_GUST -> value in 0f..100f
        ELEMENT_WIND_DIR -> value in 0f..360f
        ELEMENT_HUMIDITY -> value in 0f..100f
        ELEMENT_PRESSURE -> value in 600f..1100f
        ELEMENT_SNOW_DEPTH_AUTO -> value in 0f..800f
        ELEMENT_PRECIP_10M -> value in 0f..200f
        else -> false
    }

    internal fun parseUtcIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
    }
}
