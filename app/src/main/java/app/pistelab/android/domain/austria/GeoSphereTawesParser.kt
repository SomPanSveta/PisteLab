package app.pistelab.android.domain.austria

import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for GeoSphere Austria Open Data Hub TAWES
 * 10-minute GeoJSON feeds (`https://dataset.api.hub.geosphere.at/v1/station/current/tawes-v1-10min`).
 *
 * Handles batched multi-timestamp responses where delayed stations cause `timestamps[]` to contain
 * multiple entries and `data[0]` to be `null` for up-to-date stations by scanning each parameter's
 * `data[]` backwards to select the last valid non-null numeric value paired with `timestamps[idx]`.
 *
 * Verified GeoSphere units:
 * - `TL`: °C
 * - `FF`, `FFX`: m/s (already SI — never divided by 3.6)
 * - `DD`: degrees
 * - `RF`: %
 * - `P`: hPa
 * - `RR`: mm (10-min precipitation)
 * - `SCHNEE`: cm -> converted to SI meters (`/ 100f`)
 *
 * Strictly SI units with zero `android.*` dependencies.
 */
object GeoSphereTawesParser {

    const val REQUESTED_PARAMETERS = "TL,FF,FFX,DD,RF,P,RR,SCHNEE"

    private const val PARAM_TEMP = "TL"
    private const val PARAM_WIND_SPEED = "FF"
    private const val PARAM_WIND_GUST = "FFX"
    private const val PARAM_WIND_DIR = "DD"
    private const val PARAM_HUMIDITY = "RF"
    private const val PARAM_PRESSURE = "P"
    private const val PARAM_PRECIP = "RR"
    private const val PARAM_SNOW_DEPTH = "SCHNEE"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class TimestampedFloat(
        val timestampEpochMs: Long,
        val value: Float
    )

    /**
     * Parses a batched GeoSphere Austria `tawes-v1-10min` GeoJSON payload into SI-unit
     * [AustriaStationReading] items.
     */
    fun parseTawesPayload(
        rawJson: String,
        stationsById: Map<String, GeoSphereStationSpec> = AustrianStationsAndWebcams.GEOSPHERE_STATIONS_BY_ID
    ): Result<List<AustriaStationReading>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty GeoSphere TAWES JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }

        val timestampsArr = rootObj["timestamps"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'timestamps' array in GeoSphere TAWES payload"))

        val parsedTimestamps = timestampsArr.map { elem ->
            val rawTs = (elem as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
            parseIsoTimestamp(rawTs)
        }
        if (parsedTimestamps.none { it != null }) {
            return Result.failure(IllegalArgumentException("No valid ISO-8601 timestamps in GeoSphere TAWES payload"))
        }

        val featuresArr = rootObj["features"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'features' array in GeoSphere TAWES payload"))

        val readings = ArrayList<AustriaStationReading>(featuresArr.size)

        for (elem in featuresArr) {
            val feature = elem as? JsonObject ?: continue
            val props = feature["properties"] as? JsonObject ?: continue
            val stationId = (props["station"] as? JsonPrimitive)
                ?.takeIf { it !is JsonNull }
                ?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: continue

            val paramsObj = props["parameters"] as? JsonObject ?: continue

            val temp = extractLastValid(paramsObj, PARAM_TEMP, parsedTimestamps)
            val windSpeed = extractLastValid(paramsObj, PARAM_WIND_SPEED, parsedTimestamps)
            val windGust = extractLastValid(paramsObj, PARAM_WIND_GUST, parsedTimestamps)
            val windDir = extractLastValid(paramsObj, PARAM_WIND_DIR, parsedTimestamps)
            val humidity = extractLastValid(paramsObj, PARAM_HUMIDITY, parsedTimestamps)
            val pressure = extractLastValid(paramsObj, PARAM_PRESSURE, parsedTimestamps)
            val precip = extractLastValid(paramsObj, PARAM_PRECIP, parsedTimestamps)
            val snowDepthCm = extractLastValid(paramsObj, PARAM_SNOW_DEPTH, parsedTimestamps)

            val allExtracted = listOfNotNull(
                temp, windSpeed, windGust, windDir, humidity, pressure, precip, snowDepthCm
            )
            if (allExtracted.isEmpty()) continue

            val observedAtEpochMs = allExtracted.maxOf { it.timestampEpochMs }

            val spec = stationsById[stationId]
            val coords = extractGeoJsonPoint(feature)
            val latitude = spec?.latitude ?: coords?.second ?: continue
            val longitude = spec?.longitude ?: coords?.first ?: continue
            val stationName = spec?.name ?: stationId
            val elevationMeters = spec?.elevationMeters ?: 0

            readings.add(
                AustriaStationReading(
                    stationId = stationId,
                    stationName = stationName,
                    elevationMeters = elevationMeters,
                    latitude = latitude,
                    longitude = longitude,
                    observedAtEpochMs = observedAtEpochMs,
                    source = AustriaWeatherSource.GEOSPHERE_TAWES,
                    temperatureC = temp?.value,
                    windSpeedMps = windSpeed?.value,
                    windGustMps = windGust?.value,
                    windDirectionDeg = windDir?.value,
                    pressureHpa = pressure?.value,
                    humidityPct = humidity?.value?.roundToInt()?.coerceIn(0, 100),
                    snowDepthMeters = snowDepthCm?.value?.let { it / 100f },
                    newSnow24hMeters = null,
                    precip10mMm = precip?.value
                )
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid GeoSphere TAWES station observations found"))
        }

        return Result.success(readings)
    }

    private fun extractLastValid(
        paramsObj: JsonObject,
        paramCode: String,
        parsedTimestamps: List<Long?>
    ): TimestampedFloat? {
        val paramObj = paramsObj[paramCode] as? JsonObject ?: return null
        val dataArr = paramObj["data"] as? JsonArray ?: return null
        val maxIdx = min(dataArr.lastIndex, parsedTimestamps.lastIndex)
        for (idx in maxIdx downTo 0) {
            val ts = parsedTimestamps[idx] ?: continue
            val prim = dataArr[idx] as? JsonPrimitive ?: continue
            if (prim is JsonNull) continue
            val rawFloat = prim.floatOrNull ?: continue
            if (!rawFloat.isFinite()) continue
            if (!isWithinSanityBounds(paramCode, rawFloat)) continue
            return TimestampedFloat(timestampEpochMs = ts, value = rawFloat)
        }
        return null
    }

    private fun isWithinSanityBounds(paramCode: String, value: Float): Boolean = when (paramCode) {
        PARAM_TEMP -> value in -50f..50f
        PARAM_WIND_SPEED, PARAM_WIND_GUST -> value in 0f..100f
        PARAM_WIND_DIR -> value in 0f..360f
        PARAM_HUMIDITY -> value in 0f..100f
        PARAM_PRESSURE -> value in 500f..1100f
        PARAM_SNOW_DEPTH -> value in 0f..800f
        PARAM_PRECIP -> value in 0f..200f
        else -> false
    }

    private fun extractGeoJsonPoint(feature: JsonObject): Pair<Double, Double>? {
        val geometry = feature["geometry"] as? JsonObject ?: return null
        val coords = geometry["coordinates"] as? JsonArray ?: return null
        if (coords.size < 2) return null
        val lon = (coords[0] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull ?: return null
        val lat = (coords[1] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull ?: return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lon to lat
    }

    internal fun parseIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
    }
}
