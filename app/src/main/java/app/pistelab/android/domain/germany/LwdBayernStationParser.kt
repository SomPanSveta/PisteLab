package app.pistelab.android.domain.germany

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Pure-Kotlin parser for Lawinenwarndienst Bayern 10-minute alpine weather station feeds
 * (`https://api-la-dok.bayern.de/public/weatherWeb/{stationId}`).
 *
 * Handles:
 * - `TS` timestamps (`"yyyy-MM-dd HH:mm:ss"`) in `Europe/Berlin` local time (CET/CEST),
 * - Backwards scan over the latest 6 ticks (1 hour) so paired wind+snow stations (e.g. Wendelstein
 *   `id=16`) never lose snow depth or temperature when wind arrives one tick ahead of snow/temp,
 * - 24h new snow delta `max(0, HS(latest) - HS(t - 24h))` across the rolling ~2.5-day array,
 * - SI unit normalization (`HS` cm -> `m`, `ff`/`ffBoe` already in `m/s`, `dd` degrees, `TL`/`TO` °C),
 * - Suppression of `HS` when [LwdBayernStationSpec.summerMode] is active.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object LwdBayernStationParser {

    private const val CM_TO_METERS_DIVISOR = 100f
    private const val MAX_RECENT_TICK_SCAN = 6
    private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1_000L
    private const val DELTA_WINDOW_TOLERANCE_MS = 90L * 60L * 1_000L

    private val BERLIN_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    private val TS_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class TickSample(
        val tsEpochMs: Long,
        val hsCm: Float?,
        val airTempC: Float?,
        val snowSurfaceTempC: Float?,
        val windSpeedMps: Float?,
        val windGustMps: Float?,
        val windDirDeg: Float?
    )

    /**
     * Parses a LWD Bayern `weatherWeb/{stationId}` JSON array payload into a
     * [GermanyStationReading] in SI units.
     */
    fun parseWeatherWebPayload(
        jsonPayload: String,
        spec: LwdBayernStationSpec
    ): Result<GermanyStationReading> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty LWD Bayern payload for station ${spec.stationId}"))
        }

        val array = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        if (array.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty LWD Bayern sample array for station ${spec.stationId}"))
        }

        val samples = ArrayList<TickSample>(array.size)
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val tsMs = parseBerlinTimestamp(obj.stringField("TS")) ?: continue
            val hsRaw = obj.floatField("HS") ?: obj.floatField("HS2")
            samples.add(
                TickSample(
                    tsEpochMs = tsMs,
                    hsCm = if (spec.summerMode) null else hsRaw?.takeIf { it >= 0f },
                    airTempC = obj.floatField("TL"),
                    snowSurfaceTempC = obj.floatField("TO"),
                    windSpeedMps = obj.floatField("ff")?.takeIf { it >= 0f },
                    windGustMps = obj.floatField("ffBoe")?.takeIf { it >= 0f },
                    windDirDeg = obj.floatField("dd")?.takeIf { it in 0f..360f }
                )
            )
        }

        if (samples.isEmpty()) {
            return Result.failure(IllegalArgumentException("No timestamped samples in LWD Bayern payload for station ${spec.stationId}"))
        }

        samples.sortBy { it.tsEpochMs }

        val latestTs = samples.last().tsEpochMs
        val scanStart = (samples.size - MAX_RECENT_TICK_SCAN).coerceAtLeast(0)

        var latestHsCm: Float? = null
        var latestHsTs: Long? = null
        var airTempC: Float? = null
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
            windGustMps != null

        if (!hasAnyMetric) {
            return Result.failure(IllegalArgumentException("No usable recent telemetry for LWD Bayern station ${spec.stationId}"))
        }

        val newSnow24hMeters = if (latestHsCm != null && latestHsTs != null) {
            computeNewSnow24hMeters(samples, latestHsCm, latestHsTs)
        } else {
            null
        }

        return Result.success(
            GermanyStationReading(
                stationId = "lwd_by_${spec.stationId}",
                stationName = spec.name,
                elevationMeters = spec.elevationMeters,
                latitude = spec.latitude,
                longitude = spec.longitude,
                observedAtEpochMs = latestTs,
                source = GermanyWeatherSource.LWD_BAYERN,
                temperatureC = airTempC,
                snowSurfaceTempC = snowSurfaceTempC,
                windSpeedMps = windSpeedMps,
                windGustMps = windGustMps,
                windDirectionDeg = windDirDeg,
                snowDepthMeters = latestHsCm?.let { it / CM_TO_METERS_DIVISOR },
                newSnow24hMeters = newSnow24hMeters
            )
        )
    }

    private fun computeNewSnow24hMeters(
        sortedSamples: List<TickSample>,
        latestHsCm: Float,
        latestHsTs: Long
    ): Float? {
        val targetTs = latestHsTs - TWENTY_FOUR_HOURS_MS
        var bestSample: TickSample? = null
        var bestDiff = Long.MAX_VALUE

        for (sample in sortedSamples) {
            val hs = sample.hsCm ?: continue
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

    internal fun parseBerlinTimestamp(raw: String?): Long? {
        val cleaned = raw?.trim() ?: return null
        if (cleaned.isEmpty()) return null
        return runCatching {
            LocalDateTime.parse(cleaned, TS_FORMATTER)
                .atZone(BERLIN_ZONE)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun JsonObject.stringField(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.floatField(key: String): Float? {
        val elem: JsonElement = this[key] ?: return null
        val prim = elem as? JsonPrimitive ?: return null
        val value = prim.floatOrNull ?: prim.contentOrNull?.trim()?.toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }
}
