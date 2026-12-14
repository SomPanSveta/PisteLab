package app.pistelab.android.domain.austria

import app.pistelab.android.domain.engine.GeoMath
import java.text.Normalizer
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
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
 * Pure-Kotlin `kotlinx.serialization.json` parser for official LWD Tirol high-alpine weather &
 * snow stations (`https://static.avalanche.report/weather_stations/stations.geojson`).
 *
 * Filters strictly to live Tirol (`AT-07*`) stations observed within 24 hours of `nowEpochMs`
 * (excluding stale summer stations) and converts every field to strict SI units:
 * - `LT`: °C
 * - `RH`: %
 * - `LD`: hPa
 * - `WR`: degrees
 * - `WG`, `WG_BOE`: **km/h** -> divided by `3.6f` for SI `m/s`
 * - `HS`: **cm** -> divided by `100f` for SI `m`
 * - `HSD24`: **cm** -> positive new snow (`> 0.5f cm`) divided by `100f` for SI `m`
 *
 * Strictly SI units with zero `android.*` dependencies.
 */
object LwdSnowStationParser {

    const val MAX_STATION_AGE_MS: Long = 24L * 60L * 60L * 1_000L
    private const val MAX_FUTURE_SKEW_MS: Long = 15L * 60L * 1_000L
    private const val KMH_TO_MPS_DIVISOR = 3.6f
    private const val NEW_SNOW_NOISE_THRESHOLD_CM = 0.5f
    private const val TIROL_REGION_PREFIX = "AT-07"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    /**
     * Parses `stations.geojson` from `static.avalanche.report` into live Tirol (`AT-07`)
     * [AustriaStationReading] observations in strict SI units.
     */
    fun parseStationsGeoJson(
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Result<List<AustriaStationReading>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty LWD Tirol stations GeoJSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }

        val featuresArr = rootObj["features"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'features' array in LWD Tirol GeoJSON"))

        val readings = ArrayList<AustriaStationReading>()

        for (elem in featuresArr) {
            val feature = elem as? JsonObject ?: continue
            val props = feature["properties"] as? JsonObject ?: continue

            val region = stringOrNull(props["LWD-Region"]) ?: continue
            if (!region.startsWith(TIROL_REGION_PREFIX, ignoreCase = true)) continue

            val observedAtMs = parseIsoTimestamp(stringOrNull(props["date"])) ?: continue
            val ageMs = nowEpochMs - observedAtMs
            if (ageMs > MAX_STATION_AGE_MS || observedAtMs > nowEpochMs + MAX_FUTURE_SKEW_MS) {
                continue
            }

            val name = stringOrNull(props["name"]) ?: continue
            val coords = extractPoint3d(feature) ?: continue
            val (lon, lat, elevMeters) = coords

            val temperatureC = floatOrNull(props["LT"])?.takeIf { it in -50f..50f }
            val humidityPct = floatOrNull(props["RH"])
                ?.takeIf { it in 0f..100f }
                ?.roundToInt()
                ?.coerceIn(0, 100)
            val pressureHpa = floatOrNull(props["LD"])?.takeIf { it in 500f..1100f }
            val windDirectionDeg = floatOrNull(props["WR"])?.takeIf { it in 0f..360f }
            val windSpeedMps = floatOrNull(props["WG"])
                ?.takeIf { it in 0f..360f }
                ?.div(KMH_TO_MPS_DIVISOR)
            val windGustMps = floatOrNull(props["WG_BOE"])
                ?.takeIf { it in 0f..360f }
                ?.div(KMH_TO_MPS_DIVISOR)
            val snowDepthMeters = floatOrNull(props["HS"])
                ?.takeIf { it in 0f..800f }
                ?.div(100f)
            val newSnow24hMeters = floatOrNull(props["HSD24"])
                ?.takeIf { it > NEW_SNOW_NOISE_THRESHOLD_CM && it <= 300f }
                ?.div(100f)

            val hasAnyMetric = temperatureC != null ||
                windSpeedMps != null ||
                windGustMps != null ||
                snowDepthMeters != null ||
                newSnow24hMeters != null ||
                humidityPct != null ||
                pressureHpa != null
            if (!hasAnyMetric) continue

            val stationId = resolveStationId(feature, props, name)

            readings.add(
                AustriaStationReading(
                    stationId = stationId,
                    stationName = name,
                    elevationMeters = elevMeters,
                    latitude = lat,
                    longitude = lon,
                    observedAtEpochMs = observedAtMs,
                    source = AustriaWeatherSource.LWD_TIROL,
                    temperatureC = temperatureC,
                    windSpeedMps = windSpeedMps,
                    windGustMps = windGustMps,
                    windDirectionDeg = windDirectionDeg,
                    pressureHpa = pressureHpa,
                    humidityPct = humidityPct,
                    snowDepthMeters = snowDepthMeters,
                    newSnow24hMeters = newSnow24hMeters,
                    precip10mMm = null
                )
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No live Tirol (AT-07) LWD stations found"))
        }

        return Result.success(readings)
    }

    /**
     * Selects up to [maxCount] nearest live LWD Tirol stations within [maxRadiusMeters] of
     * ([latitude], [longitude]), prioritizing alpine stations that report snow depth (`HS`) or
     * wind (`WG`/`WG_BOE`) over temperature-only valley sensors, then sorting by distance
     * ascending and elevation descending.
     */
    fun selectNearestStations(
        readings: List<AustriaStationReading>,
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double = 25_000.0,
        maxCount: Int = 2
    ): List<AustriaStationReading> {
        if (readings.isEmpty() || maxCount <= 0 || maxRadiusMeters <= 0.0) return emptyList()
        if (!latitude.isFinite() || !longitude.isFinite()) return emptyList()

        data class Candidate(
            val reading: AustriaStationReading,
            val distanceMeters: Double,
            val hasSnowOrWind: Boolean
        )

        return readings
            .mapNotNull { reading ->
                val dist = GeoMath.haversineDistanceMeters(
                    lat1 = latitude,
                    lon1 = longitude,
                    lat2 = reading.latitude,
                    lon2 = reading.longitude
                )
                if (!dist.isFinite() || dist > maxRadiusMeters) {
                    null
                } else {
                    Candidate(
                        reading = reading,
                        distanceMeters = dist,
                        hasSnowOrWind = reading.snowDepthMeters != null || reading.peakWindMps != null
                    )
                }
            }
            .sortedWith(
                compareBy<Candidate>(
                    { !it.hasSnowOrWind },
                    { it.distanceMeters },
                    { -it.reading.elevationMeters },
                    { it.reading.stationId }
                )
            )
            .distinctBy { it.reading.stationId }
            .take(maxCount)
            .map { it.reading }
    }

    private fun resolveStationId(
        feature: JsonObject,
        props: JsonObject,
        name: String
    ): String {
        val rawId = stringOrNull(feature["id"])
            ?: stringOrNull(props["id"])
            ?: stringOrNull(props["plot"])
            ?: slugify(name)
        val normalized = slugify(rawId).ifEmpty { "station" }
        return if (normalized.startsWith("lwd_")) normalized else "lwd_$normalized"
    }

    private fun slugify(raw: String): String {
        val expanded = raw
            .replace("ß", "ss")
            .replace("ẞ", "ss")
        val ascii = Normalizer.normalize(expanded, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.ROOT)
        return NON_ALNUM_REGEX.replace(ascii, "_").trim('_')
    }

    private fun extractPoint3d(feature: JsonObject): Triple<Double, Double, Int>? {
        val geometry = feature["geometry"] as? JsonObject ?: return null
        val coords = geometry["coordinates"] as? JsonArray ?: return null
        if (coords.size < 2) return null
        val lon = (coords[0] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull ?: return null
        val lat = (coords[1] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull ?: return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val elev = if (coords.size >= 3) {
            (coords[2] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
                ?.takeIf { it.isFinite() && it in 0.0..5000.0 }
                ?.roundToInt()
                ?: 0
        } else {
            0
        }
        return Triple(lon, lat, elev)
    }

    private fun stringOrNull(element: kotlinx.serialization.json.JsonElement?): String? {
        val prim = element as? JsonPrimitive ?: return null
        if (prim is JsonNull) return null
        return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun floatOrNull(element: kotlinx.serialization.json.JsonElement?): Float? {
        val prim = element as? JsonPrimitive ?: return null
        if (prim is JsonNull) return null
        return prim.floatOrNull?.takeIf { it.isFinite() }
    }

    internal fun parseIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
    }
}
