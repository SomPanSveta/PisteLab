package app.pistelab.android.domain.slovakia

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin parser for SHMÚ Open Data directory indices and 1-minute AWS JSON payloads
 * (`https://opendata.shmu.sk/meteorology/climate/now/data/YYYYMMDD/aws1min*.json`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth, `m` visibility) and zero
 * `android.*` imports.
 */
object ShmuWeatherParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val DATE_DIR_REGEX = Regex("""href\s*=\s*["'](\d{8})/?["']""", RegexOption.IGNORE_CASE)
    private val JSON_FILE_REGEX = Regex("""href\s*=\s*["']([^"']*aws1min[^"']*\.json)["']""", RegexOption.IGNORE_CASE)

    /**
     * Extracts all `YYYYMMDD` subdirectory names sorted newest-first from the SHMÚ `/now/data/`
     * HTML index (supports graceful fallback across midnight CET directory rollovers).
     */
    fun extractDateDirectoriesDescending(indexHtml: String): List<String> {
        if (indexHtml.isBlank()) return emptyList()
        return DATE_DIR_REGEX.findAll(indexHtml)
            .map { it.groupValues[1] }
            .distinct()
            .sortedDescending()
            .toList()
    }

    /**
     * Extracts the latest `YYYYMMDD` subdirectory name from the SHMÚ `/now/data/` HTML index.
     */
    fun extractLatestDateDirectory(indexHtml: String): String? =
        extractDateDirectoriesDescending(indexHtml).firstOrNull()

    /**
     * Extracts the newest `aws1min*.json` href from a SHMÚ daily folder HTML index.
     */
    fun extractLatestJsonHref(dayIndexHtml: String): String? {
        if (dayIndexHtml.isBlank()) return null
        return JSON_FILE_REGEX.findAll(dayIndexHtml)
            .map { it.groupValues[1] }
            .distinct()
            .maxByOrNull { it.replace("%20", " ") }
    }

    /**
     * Parses a SHMÚ `aws1min` JSON payload and extracts the latest reading per requested station in
     * [targetStations]. When a sensor field (such as snow depth or visibility) is temporarily `null`
     * in the very latest minute row, falls back to the newest non-null measurement within the same
     * 5-minute batch for that station.
     */
    fun parseStationsPayload(
        rawJson: String,
        targetStations: List<ShmuStationSpec> = SlovakResortCatalog.ALL_SHMU_STATIONS,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<List<ShmuStationReading>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SHMÚ JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }
        val dataArr = rootObj["data"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'data' array in SHMÚ payload"))

        val targetById = targetStations.associateBy { it.stationId }
        val rowsByStation = LinkedHashMap<Int, MutableList<Pair<Long, JsonObject>>>()

        for (elem in dataArr) {
            val row = elem as? JsonObject ?: continue
            val stationId = (row["ind_kli"] as? JsonPrimitive)?.intOrNull ?: continue
            if (stationId !in targetById) continue
            val minutaMs = parseShmuUtcTimestamp((row["minuta"] as? JsonPrimitive)?.content) ?: fetchedAtEpochMs
            rowsByStation.getOrPut(stationId) { ArrayList(6) }.add(minutaMs to row)
        }

        val readings = ArrayList<ShmuStationReading>(targetStations.size)
        for (spec in targetStations) {
            val stationRows = rowsByStation[spec.stationId] ?: continue
            if (stationRows.isEmpty()) continue
            val orderedDesc = stationRows.sortedByDescending { it.first }
            val latestTs = orderedDesc.first().first

            val tempC = firstFiniteFloat(orderedDesc, "t")
                ?.takeIf { it in -60f..60f }
            val windMps = (firstFiniteFloat(orderedDesc, "vie_pr_rych")
                ?: firstFiniteFloat(orderedDesc, "vie_vp_rych"))
                ?.takeIf { it in 0f..120f }
            val gustMps = firstFiniteFloat(orderedDesc, "vie_max_rych")
                ?.takeIf { it in 0f..150f }
            val windDirDeg = (firstFiniteFloat(orderedDesc, "vie_pr_smer")
                ?: firstFiniteFloat(orderedDesc, "vie_vp_smer"))
                ?.let { ((it % 360f) + 360f) % 360f }
            val pressureHpa = firstFiniteFloat(orderedDesc, "tlak")
                ?.takeIf { it in 550f..1100f }
            val humidityPct = firstFiniteFloat(orderedDesc, "vlh_rel")
                ?.takeIf { it in 0f..100f }
                ?.roundToInt()
            val snowDepthMeters = firstFiniteFloat(orderedDesc, "sneh_pokr")
                ?.takeIf { it in 0f..1000f }
                ?.let { it / 100f }
            val visibilityMeters = firstFiniteFloat(orderedDesc, "dohl")
                ?.takeIf { it in 0f..100_000f }

            if (tempC == null && windMps == null && gustMps == null && snowDepthMeters == null && pressureHpa == null) {
                continue
            }

            readings.add(
                ShmuStationReading(
                    stationId = spec.stationId,
                    stationName = spec.name,
                    elevationMeters = spec.elevationMeters,
                    latitude = spec.latitude,
                    longitude = spec.longitude,
                    observedAtEpochMs = latestTs,
                    temperatureC = tempC,
                    windSpeedMps = windMps,
                    windGustMps = gustMps,
                    windDirectionDeg = windDirDeg,
                    pressureHpa = pressureHpa,
                    humidityPct = humidityPct,
                    snowDepthMeters = snowDepthMeters,
                    visibilityMeters = visibilityMeters
                )
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No matching SHMÚ stations found in payload"))
        }
        return Result.success(readings)
    }

    private fun firstFiniteFloat(rowsDesc: List<Pair<Long, JsonObject>>, key: String): Float? {
        for ((_, obj) in rowsDesc) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            val value = prim.floatOrNull
            if (value != null && value.isFinite()) return value
        }
        return null
    }

    /**
     * SHMÚ `aws1min` JSON `minuta` values (`"2026-12-14T07:10:00"`) are reported in UTC without a
     * trailing `Z` suffix; parses ISO UTC/offset timestamps cleanly.
     */
    internal fun parseShmuUtcTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }
}
