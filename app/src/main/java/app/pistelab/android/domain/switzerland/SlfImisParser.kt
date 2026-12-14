package app.pistelab.android.domain.switzerland

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Pure-Kotlin parser for official WSL/SLF IMIS high-alpine snow & wind station APIs:
 * 1. Station metadata (`https://measurement-api.slf.ch/public/api/imis/stations`, ~207 stations),
 * 2. 30-minute rolling measurements (`https://measurement-api.slf.ch/public/api/imis/measurements`).
 *
 * Handles:
 * - ISO-8601 UTC `measure_date` timestamps,
 * - Backwards scan over the latest 6 ticks (3 hours) so partial snow/wind ticks never drop
 *   adjacent sensor fields,
 * - 24h new snow delta `max(0, HS(latest) - HS(t - 24h))` within ±90 minutes tolerance,
 * - SI unit normalization (`HS` cm -> `m`, `VW_30MIN_MEAN`/`VW_30MIN_MAX` already `m/s`,
 *   `DW_30MIN_MEAN` degrees, `TA_30MIN_MEAN`/`TSS_30MIN_MEAN` °C, `RH_30MIN_MEAN` %).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object SlfImisParser {

    private const val CM_TO_METERS_DIVISOR = 100f
    private const val MAX_RECENT_TICK_SCAN = 6
    private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1_000L
    private const val DELTA_WINDOW_TOLERANCE_MS = 90L * 60L * 1_000L

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class ImisTickSample(
        val tsEpochMs: Long,
        val hsCm: Float?,
        val airTempC: Float?,
        val relativeHumidityPct: Int?,
        val snowSurfaceTempC: Float?,
        val windSpeedMps: Float?,
        val windGustMps: Float?,
        val windDirDeg: Float?
    )

    /**
     * Parses `https://measurement-api.slf.ch/public/api/imis/stations` JSON array into a list of
     * [SwissStationSpec]s.
     */
    fun parseStations(jsonPayload: String): Result<List<SwissStationSpec>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SLF IMIS stations payload"))
        }

        val array = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        if (array.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SLF IMIS stations array"))
        }

        val specs = ArrayList<SwissStationSpec>(array.size)
        val seenCodes = HashSet<String>(array.size)
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("code")?.uppercase(Locale.ROOT) ?: continue
            if (!seenCodes.add(code)) continue

            val lat = obj.doubleField("lat") ?: continue
            val lon = obj.doubleField("lon") ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue

            val elevationMeters = obj.doubleField("elevation")
                ?.takeIf { it.isFinite() }
                ?.roundToInt()
                ?: continue

            val label = obj.stringField("label") ?: code
            val canton = obj.stringField("canton_code")?.uppercase(Locale.ROOT)
            val type = obj.stringField("type")?.uppercase(Locale.ROOT)

            specs.add(
                SwissStationSpec(
                    code = code,
                    name = label,
                    elevationMeters = elevationMeters,
                    latitude = lat,
                    longitude = lon,
                    cantonCode = canton,
                    source = SwitzerlandWeatherSource.SLF_IMIS,
                    stationType = type
                )
            )
        }

        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid stations parsed from SLF IMIS payload"))
        }

        return Result.success(specs)
    }

    /**
     * Parses `https://measurement-api.slf.ch/public/api/imis/measurements` JSON array into a
     * station-code-indexed map of [SwitzerlandStationReading] in SI units.
     */
    fun parseMeasurements(
        jsonPayload: String,
        stationsByCode: Map<String, SwissStationSpec>
    ): Result<Map<String, SwitzerlandStationReading>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SLF IMIS measurements payload"))
        }

        val array = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        if (array.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SLF IMIS measurements array"))
        }

        val samplesByCode = LinkedHashMap<String, ArrayList<ImisTickSample>>()
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("station_code")?.uppercase(Locale.ROOT) ?: continue
            if (code !in stationsByCode) continue

            val tsMs = parseIsoTimestamp(obj.stringField("measure_date")) ?: continue
            val sample = ImisTickSample(
                tsEpochMs = tsMs,
                hsCm = obj.floatField("HS")?.takeIf { it >= 0f },
                airTempC = obj.floatField("TA_30MIN_MEAN"),
                relativeHumidityPct = obj.floatField("RH_30MIN_MEAN")
                    ?.takeIf { it in 0f..100f }
                    ?.roundToInt(),
                snowSurfaceTempC = obj.floatField("TSS_30MIN_MEAN"),
                windSpeedMps = obj.floatField("VW_30MIN_MEAN")?.takeIf { it >= 0f },
                windGustMps = obj.floatField("VW_30MIN_MAX")?.takeIf { it >= 0f },
                windDirDeg = obj.floatField("DW_30MIN_MEAN")?.takeIf { it in 0f..360f }
            )
            samplesByCode.getOrPut(code) { ArrayList() }.add(sample)
        }

        val readings = LinkedHashMap<String, SwitzerlandStationReading>(samplesByCode.size)
        for ((code, samples) in samplesByCode) {
            val spec = stationsByCode[code] ?: continue
            if (samples.isEmpty()) continue

            samples.sortBy { it.tsEpochMs }
            val latestTs = samples.last().tsEpochMs
            val scanStart = (samples.size - MAX_RECENT_TICK_SCAN).coerceAtLeast(0)

            var latestHsCm: Float? = null
            var latestHsTs: Long? = null
            var airTempC: Float? = null
            var relativeHumidityPct: Int? = null
            var snowSurfaceTempC: Float? = null
            var windSpeedMps: Float? = null
            var windGustMps: Float? = null
            var windDirDeg: Float? = null

            for (i in samples.lastIndex downTo scanStart) {
                val s = samples[i]
                if (latestHsCm == null && s.hsCm != null) {
                    latestHsCm = s.hsCm
                    latestHsTs = s.tsEpochMs
                }
                if (airTempC == null && s.airTempC != null) {
                    airTempC = s.airTempC
                }
                if (relativeHumidityPct == null && s.relativeHumidityPct != null) {
                    relativeHumidityPct = s.relativeHumidityPct
                }
                if (snowSurfaceTempC == null && s.snowSurfaceTempC != null) {
                    snowSurfaceTempC = s.snowSurfaceTempC
                }
                if (windSpeedMps == null && s.windSpeedMps != null) {
                    windSpeedMps = s.windSpeedMps
                }
                if (windGustMps == null && s.windGustMps != null) {
                    windGustMps = s.windGustMps
                }
                if (windDirDeg == null && s.windDirDeg != null) {
                    windDirDeg = s.windDirDeg
                }
            }

            val hasAnyMetric = latestHsCm != null ||
                airTempC != null ||
                windSpeedMps != null ||
                windGustMps != null ||
                snowSurfaceTempC != null ||
                relativeHumidityPct != null

            if (!hasAnyMetric) continue

            val newSnow24hMeters = if (latestHsCm != null && latestHsTs != null) {
                computeNewSnow24hMeters(samples, latestHsCm, latestHsTs)
            } else {
                null
            }

            readings[code] = SwitzerlandStationReading(
                stationId = "slf_imis_$code",
                stationName = spec.name,
                elevationMeters = spec.elevationMeters,
                latitude = spec.latitude,
                longitude = spec.longitude,
                observedAtEpochMs = latestTs,
                source = SwitzerlandWeatherSource.SLF_IMIS,
                temperatureC = airTempC,
                windSpeedMps = windSpeedMps,
                windGustMps = windGustMps,
                windDirectionDeg = windDirDeg,
                snowDepthMeters = latestHsCm?.let { it / CM_TO_METERS_DIVISOR },
                newSnow24hMeters = newSnow24hMeters,
                snowSurfaceTempC = snowSurfaceTempC,
                relativeHumidityPct = relativeHumidityPct
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable SLF IMIS station readings parsed"))
        }

        return Result.success(readings)
    }

    private fun computeNewSnow24hMeters(
        sortedSamples: List<ImisTickSample>,
        latestHsCm: Float,
        latestHsTs: Long
    ): Float? {
        val targetTs = latestHsTs - TWENTY_FOUR_HOURS_MS
        var bestSample: ImisTickSample? = null
        var bestDiff = Long.MAX_VALUE

        for (sample in sortedSamples) {
            if (sample.hsCm == null) continue
            val diff = abs(sample.tsEpochMs - targetTs)
            if (diff <= DELTA_WINDOW_TOLERANCE_MS && diff < bestDiff) {
                bestDiff = diff
                bestSample = sample
            }
        }

        val refHsCm = bestSample?.hsCm ?: return null
        val deltaCm = (latestHsCm - refHsCm).coerceAtLeast(0f)
        return deltaCm / CM_TO_METERS_DIVISOR
    }

    internal fun parseIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private fun JsonObject.stringField(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.floatField(key: String): Float? {
        val elem: JsonElement = this[key] ?: return null
        val prim = elem as? JsonPrimitive ?: return null
        val value = prim.floatOrNull ?: prim.contentOrNull?.trim()?.toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    private fun JsonObject.doubleField(key: String): Double? {
        val elem: JsonElement = this[key] ?: return null
        val prim = elem as? JsonPrimitive ?: return null
        val value = prim.doubleOrNull ?: prim.contentOrNull?.trim()?.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }
}
