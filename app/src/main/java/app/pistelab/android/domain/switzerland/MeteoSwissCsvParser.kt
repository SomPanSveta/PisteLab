package app.pistelab.android.domain.switzerland

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin parser for official MeteoSwiss SwissMetNet 10-minute current observations CSV
 * (`https://data.geo.admin.ch/ch.meteoschweiz.messwerte-aktuell/VQHA80.csv`) and optional daily
 * snow depth / 24h new snow GeoJSON feeds (`messwerte-gesamtschnee-1d_en.json`,
 * `messwerte-neuschnee-1d_en.json`).
 *
 * Handles:
 * - `;`-delimited CSV with header lookup (`Station/Location`, `Date`, `tre200s0`, `dkl010z0`,
 *   `fu3010z0`, `fu3010z1`, `ure200s0`, `prestas0`, `pp0qnhs0`),
 * - `yyyyMMddHHmm` UTC timestamps,
 * - `-` missing-value sentinels,
 * - SI unit normalization (`km/h -> m/s` dividing by `3.6`, GeoJSON `cm -> m` dividing by `100`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object MeteoSwissCsvParser {

    private const val KMH_TO_MPS_DIVISOR = 3.6f
    private const val CM_TO_METERS_DIVISOR = 100f

    private val DATE_UTC_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMddHHmm", Locale.ROOT)

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class ColumnMap(
        val stationIdx: Int,
        val dateIdx: Int,
        val tempIdx: Int,
        val humidityIdx: Int,
        val windDirIdx: Int,
        val windSpeedIdx: Int,
        val windGustIdx: Int,
        val pressureStationIdx: Int,
        val pressureQnhIdx: Int
    )

    /**
     * Parses a MeteoSwiss `VQHA80.csv` payload into a station-code-indexed map of
     * [SwitzerlandStationReading] in SI units for all stations present in [stationsByCode].
     */
    fun parseVqha80Csv(
        csvPayload: String,
        stationsByCode: Map<String, SwissStationSpec> = SwissStationsAndWebcams.METEOSWISS_STATIONS_BY_CODE
    ): Result<Map<String, SwitzerlandStationReading>> {
        val lines = csvPayload
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.size < 2) {
            return Result.failure(IllegalArgumentException("MeteoSwiss VQHA80 CSV has insufficient rows"))
        }

        val headerRowIndex = findHeaderRowIndex(lines)
        if (headerRowIndex < 0 || headerRowIndex + 1 >= lines.size) {
            return Result.failure(IllegalArgumentException("Missing header or data rows in MeteoSwiss VQHA80 CSV"))
        }

        val headers = lines[headerRowIndex]
            .removePrefix("\uFEFF")
            .split(';')
            .map { it.trim().lowercase(Locale.ROOT) }
        val columns = buildColumnMap(headers)

        val readings = LinkedHashMap<String, SwitzerlandStationReading>()
        for (i in (headerRowIndex + 1) until lines.size) {
            val cols = lines[i].split(';')
            val rawCode = cols.getOrNull(columns.stationIdx)?.trim()?.uppercase(Locale.ROOT)
                ?: continue
            val spec = stationsByCode[rawCode] ?: continue

            val observedAtMs = parseUtcTimestamp(cols.getOrNull(columns.dateIdx)) ?: continue

            val tempC = parseFloat(cols.getOrNull(columns.tempIdx))
            val windSpeedMps = parseFloat(cols.getOrNull(columns.windSpeedIdx))
                ?.takeIf { it >= 0f }
                ?.let { it / KMH_TO_MPS_DIVISOR }
            val windGustMps = parseFloat(cols.getOrNull(columns.windGustIdx))
                ?.takeIf { it >= 0f }
                ?.let { it / KMH_TO_MPS_DIVISOR }
            val windDirDeg = parseFloat(cols.getOrNull(columns.windDirIdx))
                ?.takeIf { it in 0f..360f }
            val humidityPct = parseFloat(cols.getOrNull(columns.humidityIdx))
                ?.takeIf { it in 0f..100f }
                ?.roundToInt()
            val pressureHpa = (parseFloat(cols.getOrNull(columns.pressureQnhIdx))
                ?: parseFloat(cols.getOrNull(columns.pressureStationIdx)))
                ?.takeIf { it in 500f..1100f }

            val hasAnyMetric = tempC != null ||
                windSpeedMps != null ||
                windGustMps != null ||
                humidityPct != null ||
                pressureHpa != null

            if (!hasAnyMetric) continue

            val existing = readings[rawCode]
            if (existing != null && existing.observedAtEpochMs >= observedAtMs) {
                continue
            }

            readings[rawCode] = SwitzerlandStationReading(
                stationId = "ms_$rawCode",
                stationName = spec.name,
                elevationMeters = spec.elevationMeters,
                latitude = spec.latitude,
                longitude = spec.longitude,
                observedAtEpochMs = observedAtMs,
                source = SwitzerlandWeatherSource.METEOSWISS,
                temperatureC = tempC,
                windSpeedMps = windSpeedMps,
                windGustMps = windGustMps,
                windDirectionDeg = windDirDeg,
                relativeHumidityPct = humidityPct,
                pressureHpa = pressureHpa
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No matching alpine station rows in MeteoSwiss VQHA80 CSV"))
        }

        return Result.success(readings)
    }

    /**
     * Parses a MeteoSwiss daily snow GeoJSON payload (`messwerte-gesamtschnee-1d_en.json` or
     * `messwerte-neuschnee-1d_en.json`) into a map of `stationCode -> snowMeters` (SI meters,
     * converting source centimeters via `/ 100`).
     */
    fun parseSnowGeoJson(jsonPayload: String): Map<String, Float> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) return emptyMap()

        val root = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrNull() ?: return emptyMap()
        val features = root["features"] as? JsonArray ?: return emptyMap()

        val result = LinkedHashMap<String, Float>()
        for (elem in features) {
            val feature = elem as? JsonObject ?: continue
            val props = feature["properties"] as? JsonObject ?: continue
            val code = (feature.stringField("id")
                ?: props.stringField("station_code")
                ?: props.stringField("station_symbol"))
                ?.uppercase(Locale.ROOT)
                ?: continue
            val valueCm = props.floatField("value")
                ?.takeIf { it >= 0f }
                ?: continue
            result[code] = valueCm / CM_TO_METERS_DIVISOR
        }
        return result
    }

    /**
     * Enriches MeteoSwiss readings with total snow depth and 24h new snow (SI meters) parsed from
     * MeteoSwiss daily snow GeoJSON feeds.
     */
    fun enrichWithSnowDepths(
        readings: Map<String, SwitzerlandStationReading>,
        totalSnowMetersByCode: Map<String, Float>,
        newSnow24hMetersByCode: Map<String, Float>
    ): Map<String, SwitzerlandStationReading> {
        if (totalSnowMetersByCode.isEmpty() && newSnow24hMetersByCode.isEmpty()) return readings
        return readings.mapValues { (code, reading) ->
            val hs = totalSnowMetersByCode[code] ?: reading.snowDepthMeters
            val hn24 = newSnow24hMetersByCode[code] ?: reading.newSnow24hMeters
            if (hs == reading.snowDepthMeters && hn24 == reading.newSnow24hMeters) {
                reading
            } else {
                reading.copy(
                    snowDepthMeters = hs,
                    newSnow24hMeters = hn24
                )
            }
        }
    }

    private fun findHeaderRowIndex(lines: List<String>): Int {
        val searchLimit = minOf(lines.size, 5)
        for (i in 0 until searchLimit) {
            val lower = lines[i].removePrefix("\uFEFF").lowercase(Locale.ROOT)
            if (lower.startsWith("station/location;") || lower.startsWith("stn;")) {
                return i
            }
        }
        return -1
    }

    private fun buildColumnMap(headers: List<String>): ColumnMap {
        fun idxOf(vararg names: String): Int {
            for (name in names) {
                val idx = headers.indexOfFirst { it == name }
                if (idx >= 0) return idx
            }
            return -1
        }
        return ColumnMap(
            stationIdx = idxOf("station/location", "stn").let { if (it >= 0) it else 0 },
            dateIdx = idxOf("date", "time").let { if (it >= 0) it else 1 },
            tempIdx = idxOf("tre200s0"),
            humidityIdx = idxOf("ure200s0"),
            windDirIdx = idxOf("dkl010z0"),
            windSpeedIdx = idxOf("fu3010z0"),
            windGustIdx = idxOf("fu3010z1"),
            pressureStationIdx = idxOf("prestas0"),
            pressureQnhIdx = idxOf("pp0qnhs0")
        )
    }

    internal fun parseFloat(raw: String?): Float? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed == "-" || trimmed == "---" || trimmed.equals("nan", ignoreCase = true)) {
            return null
        }
        val value = trimmed.replace(',', '.').toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    internal fun parseUtcTimestamp(raw: String?): Long? {
        val cleaned = raw?.trim() ?: return null
        if (cleaned.length != 12) return null
        return runCatching {
            LocalDateTime.parse(cleaned, DATE_UTC_FORMATTER)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli()
        }.getOrNull()
    }

    private fun JsonObject.stringField(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.floatField(key: String): Float? {
        val prim = this[key] as? JsonPrimitive ?: return null
        val value = prim.floatOrNull ?: parseFloat(prim.contentOrNull) ?: return null
        return value.takeIf { it.isFinite() }
    }
}
