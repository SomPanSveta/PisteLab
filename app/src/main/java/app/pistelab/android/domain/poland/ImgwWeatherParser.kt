package app.pistelab.android.domain.poland

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for official IMGW-PIB Open Data weather feeds:
 * - Hourly synoptic stations (`/api/data/synop`)
 * - 10-minute telemetric meteo stations (`/api/data/meteo/id/{kod}`)
 *
 * Parses local timestamps in `Europe/Warsaw`, enforces SI sanity bounds (`°C`, `m/s`, `degrees`,
 * `%`, `hPa`, `mm`), filters out null-only or >48h stale `/meteo` rows, and merges overlapping
 * stations by preferring fresher `/synop` readings while enriching wind gusts from `/meteo`.
 *
 * Zero `android.*` dependencies.
 */
object ImgwWeatherParser {

    const val MAX_METEO_AGE_MS: Long = 48L * 60L * 60L * 1_000L

    private val WARSAW_ZONE: ZoneId = ZoneId.of("Europe/Warsaw")
    private val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val METEO_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Parses the bulk IMGW `/api/data/synop` JSON array, keeping only stations present in
     * [stationsBySynopId] that have at least one valid meteorological observation.
     */
    fun parseSynopPayload(
        rawJson: String,
        stationsBySynopId: Map<String, ImgwStationSpec> = PolishStationsAndWebcams.STATIONS_BY_SYNOP_ID
    ): Result<List<ImgwStationReading>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty IMGW synop JSON payload"))
        }

        val arr = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        val readings = ArrayList<ImgwStationReading>(minOf(arr.size, stationsBySynopId.size.coerceAtLeast(1)))
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val synopId = obj.stringField("id_stacji") ?: continue
            val station = stationsBySynopId[synopId] ?: continue

            val observedAtMs = parseSynopTimestamp(
                dateRaw = obj.stringField("data_pomiaru"),
                hourRaw = obj.stringField("godzina_pomiaru")
            ) ?: continue

            val tempC = obj.floatField("temperatura")?.takeIf { it in -50f..50f }
            val windMs = obj.floatField("predkosc_wiatru")?.takeIf { it in 0f..100f }
            val windDirDeg = obj.floatField("kierunek_wiatru")?.takeIf { it in 0f..360f }
            val humidityPct = obj.floatField("wilgotnosc_wzgledna")
                ?.takeIf { it in 0f..100f }
                ?.roundToInt()
            val precipMm = obj.floatField("suma_opadu")?.takeIf { it in 0f..500f }
            val pressureHpa = obj.floatField("cisnienie")?.takeIf { it in 600f..1100f }

            if (tempC == null && windMs == null && humidityPct == null && pressureHpa == null) {
                continue
            }

            readings.add(
                ImgwStationReading(
                    station = station,
                    observedAtEpochMs = observedAtMs,
                    temperatureCelsius = tempC,
                    windSpeedMs = windMs,
                    windGustMs = null,
                    windDirectionDegrees = windDirDeg,
                    relativeHumidityPercent = humidityPct,
                    pressureHpa = pressureHpa,
                    precipitationMm = precipMm
                )
            )
        }

        return Result.success(readings)
    }

    /**
     * Parses a per-station IMGW `/api/data/meteo/id/{kod}` JSON payload (1-element array or object)
     * for [station].
     *
     * Rejects null-only / precip-only rows (no temperature, wind, or humidity) and rows whose
     * newest observation is older than [maxAgeMs] relative to [nowEpochMs].
     */
    fun parseMeteoStationPayload(
        rawJson: String,
        station: ImgwStationSpec,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = MAX_METEO_AGE_MS
    ): Result<ImgwStationReading> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty IMGW meteo JSON payload for ${station.meteoCode}"))
        }

        val root: JsonElement = runCatching { lenientJson.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }

        val obj: JsonObject = when (root) {
            is JsonArray -> root.firstOrNull { it is JsonObject } as? JsonObject
            is JsonObject -> root
            else -> null
        } ?: return Result.failure(IllegalArgumentException("No station object in IMGW meteo payload for ${station.meteoCode}"))

        val tempC = obj.floatField("temperatura_powietrza")?.takeIf { it in -50f..50f }
        val windMs = obj.floatField("wiatr_srednia_predkosc")?.takeIf { it in 0f..100f }
        val windMaxMs = obj.floatField("wiatr_predkosc_maksymalna")?.takeIf { it in 0f..100f }
        val windGust10mMs = obj.floatField("wiatr_poryw_10min")?.takeIf { it in 0f..100f }
        val windGustMs = when {
            windGust10mMs != null && windMaxMs != null -> max(windGust10mMs, windMaxMs)
            windGust10mMs != null -> windGust10mMs
            else -> windMaxMs
        }
        val windDirDeg = obj.floatField("wiatr_kierunek")?.takeIf { it in 0f..360f }
        val humidityPct = obj.floatField("wilgotnosc_wzgledna")
            ?.takeIf { it in 0f..100f }
            ?.roundToInt()
        val precipMm = obj.floatField("opad_10min")?.takeIf { it in 0f..200f }

        // Filter out null-only or precip-only stations (e.g., T=null, W=null)
        if (tempC == null && windMs == null && windGustMs == null && humidityPct == null) {
            return Result.failure(
                IllegalArgumentException("IMGW meteo station ${station.meteoCode} has no temperature/wind/humidity telemetry")
            )
        }

        val timestamps = listOfNotNull(
            if (tempC != null) parseWarsawDateTime(obj.stringField("temperatura_powietrza_data")) else null,
            if (windMs != null) parseWarsawDateTime(obj.stringField("wiatr_srednia_predkosc_data")) else null,
            if (windMaxMs != null) parseWarsawDateTime(obj.stringField("wiatr_predkosc_maksymalna_data")) else null,
            if (windGust10mMs != null) parseWarsawDateTime(obj.stringField("wiatr_poryw_10min_data")) else null,
            if (windDirDeg != null) parseWarsawDateTime(obj.stringField("wiatr_kierunek_data")) else null,
            if (humidityPct != null) parseWarsawDateTime(obj.stringField("wilgotnosc_wzgledna_data")) else null,
            if (precipMm != null) parseWarsawDateTime(obj.stringField("opad_10min_data")) else null
        )

        val observedAtMs = timestamps.maxOrNull()
            ?: return Result.failure(
                IllegalArgumentException("IMGW meteo station ${station.meteoCode} has no valid observation timestamp")
            )

        if (maxAgeMs > 0L && nowEpochMs > 0L && (nowEpochMs - observedAtMs) > maxAgeMs) {
            return Result.failure(
                IllegalArgumentException("IMGW meteo station ${station.meteoCode} reading is stale (>48h)")
            )
        }

        return Result.success(
            ImgwStationReading(
                station = station,
                observedAtEpochMs = observedAtMs,
                temperatureCelsius = tempC,
                windSpeedMs = windMs,
                windGustMs = windGustMs,
                windDirectionDegrees = windDirDeg,
                relativeHumidityPercent = humidityPct,
                pressureHpa = null,
                precipitationMm = precipMm
            )
        )
    }

    /**
     * Merges `/synop` and `/meteo` readings for [targetStations] in order:
     * - On overlapping stations (e.g. Kasprowy Wierch, Śnieżka, Zakopane), prefers the fresher
     *   `/synop` reading while enriching `windGustMs` (and any null fields) from `/meteo`.
     * - If `/meteo` is strictly fresher than `/synop`, uses `/meteo` while preserving `pressureHpa`
     *   (and any null fields) from `/synop`.
     */
    fun mergeStationReadings(
        synopReadings: List<ImgwStationReading>,
        meteoReadings: List<ImgwStationReading>,
        targetStations: List<ImgwStationSpec>
    ): List<ImgwStationReading> {
        val synopById = synopReadings.associateBy { it.station.id }
        val synopBySynopId = synopReadings
            .mapNotNull { r -> r.station.synopId?.let { it to r } }
            .toMap()
        val meteoById = meteoReadings.associateBy { it.station.id }
        val meteoByCode = meteoReadings.associateBy { it.station.meteoCode }

        val merged = ArrayList<ImgwStationReading>(targetStations.size)
        for (spec in targetStations) {
            val synop = synopById[spec.id] ?: spec.synopId?.let { synopBySynopId[it] }
            val meteo = meteoById[spec.id] ?: meteoByCode[spec.meteoCode]

            val combined = when {
                synop != null && meteo != null -> mergePair(synop, meteo)
                synop != null -> synop
                meteo != null -> meteo
                else -> null
            }
            if (combined != null) {
                merged.add(combined)
            }
        }
        return merged
    }

    private fun mergePair(
        synop: ImgwStationReading,
        meteo: ImgwStationReading
    ): ImgwStationReading {
        return if (synop.observedAtEpochMs >= meteo.observedAtEpochMs) {
            synop.copy(
                temperatureCelsius = synop.temperatureCelsius ?: meteo.temperatureCelsius,
                windSpeedMs = synop.windSpeedMs ?: meteo.windSpeedMs,
                windGustMs = synop.windGustMs ?: meteo.windGustMs,
                windDirectionDegrees = synop.windDirectionDegrees ?: meteo.windDirectionDegrees,
                relativeHumidityPercent = synop.relativeHumidityPercent ?: meteo.relativeHumidityPercent,
                pressureHpa = synop.pressureHpa ?: meteo.pressureHpa,
                precipitationMm = synop.precipitationMm ?: meteo.precipitationMm
            )
        } else {
            meteo.copy(
                temperatureCelsius = meteo.temperatureCelsius ?: synop.temperatureCelsius,
                windSpeedMs = meteo.windSpeedMs ?: synop.windSpeedMs,
                windGustMs = meteo.windGustMs ?: synop.windGustMs,
                windDirectionDegrees = meteo.windDirectionDegrees ?: synop.windDirectionDegrees,
                relativeHumidityPercent = meteo.relativeHumidityPercent ?: synop.relativeHumidityPercent,
                pressureHpa = meteo.pressureHpa ?: synop.pressureHpa,
                precipitationMm = meteo.precipitationMm ?: synop.precipitationMm
            )
        }
    }

    internal fun parseSynopTimestamp(dateRaw: String?, hourRaw: String?): Long? {
        val dateText = dateRaw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hourInt = hourRaw?.trim()?.toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        return runCatching {
            val date = LocalDate.parse(dateText, ISO_DATE)
            date.atTime(hourInt, 0).atZone(WARSAW_ZONE).toInstant().toEpochMilli()
        }.getOrNull()
    }

    internal fun parseWarsawDateTime(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return runCatching {
            LocalDateTime.parse(text, METEO_DATE_TIME).atZone(WARSAW_ZONE).toInstant().toEpochMilli()
        }.getOrNull()
            ?: runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    private fun JsonObject.floatField(key: String): Float? {
        val prim = this[key] as? JsonPrimitive ?: return null
        val parsed = prim.floatOrNull
            ?: prim.contentOrNull?.trim()?.replace(',', '.')?.toFloatOrNull()
            ?: return null
        return parsed.takeIf { it.isFinite() }
    }
}
