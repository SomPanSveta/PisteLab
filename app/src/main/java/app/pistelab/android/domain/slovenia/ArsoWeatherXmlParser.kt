package app.pistelab.android.domain.slovenia

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure-Kotlin XML parser for ARSO (Slovenian Environment Agency) public weather station feeds:
 * - 10-minute AMS feed: `observationAms_si_latest.xml`
 * - Hourly synoptic feed: `observation_si_latest.xml` (adds `RATECE_` and `VOJSKO_`)
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `%`, `hPa`, `m` snow depth, `mm`) with zero
 * `android.*` imports and zero external XML parser vulnerabilities (XXE-safe).
 */
object ArsoWeatherXmlParser {

    private val MET_DATA_REGEX = Regex("""<metData\b[^>]*>([\s\S]*?)</metData>""", RegexOption.IGNORE_CASE)
    private val TAG_VALUE_REGEX = Regex("""<([A-Za-z0-9_:-]+)>([^<]*)</\1>""")
    private val UTC_TIMESTAMP_FORMATTERS: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ofPattern("dd.MM.yyyy H:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("d.M.yyyy H:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
    )

    /**
     * Parses an ARSO `observationAms_si_latest.xml` or `observation_si_latest.xml` payload into
     * SI-normalized [ArsoStationReading] records.
     *
     * @param rawXml Raw XML text returned by ARSO.
     * @param nowEpochMs Fallback observation timestamp if `valid_UTC` is missing or unparseable.
     * @param knownStationsOnly When `true`, filters to the 24 curated mountain stations in
     * [SlovenianStationsAndWebcams.STATIONS_BY_ID].
     */
    fun parseXml(
        rawXml: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        knownStationsOnly: Boolean = false
    ): Result<List<ArsoStationReading>> {
        val trimmed = rawXml.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ARSO XML payload"))
        }
        if (!trimmed.contains("<metData", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("ARSO XML payload contains no <metData> elements"))
        }

        val readings = ArrayList<ArsoStationReading>()
        val seenIds = HashSet<String>()

        for (match in MET_DATA_REGEX.findAll(trimmed)) {
            val block = match.groupValues[1]
            val fields = extractFields(block)

            val stationId = fields["domain_meteosiid"]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (!seenIds.add(stationId)) continue

            val curatedStation = SlovenianStationsAndWebcams.STATIONS_BY_ID[stationId]
            if (knownStationsOnly && curatedStation == null) continue

            val station = curatedStation ?: run {
                val lat = fields["domain_lat"]?.toDoubleOrNullNormalized() ?: continue
                val lon = fields["domain_lon"]?.toDoubleOrNullNormalized() ?: continue
                val alt = fields["domain_altitude"]?.toDoubleOrNullNormalized()?.roundToInt() ?: 0
                val title = fields["domain_longtitle"]
                    ?: fields["domain_shorttitle"]
                    ?: fields["domain_title"]
                    ?: stationId
                SlovenianWeatherStation(
                    id = stationId,
                    name = decodeXmlEntities(title),
                    latitude = lat,
                    longitude = lon,
                    elevationMeters = alt,
                    mountainRange = "Slovenia"
                )
            }

            val observedAtMs = parseUtcTimestamp(fields["valid_utc"])
                ?: parseUtcTimestamp(fields["tsvalid_issued_utc"])
                ?: parseUtcTimestamp(fields["tsupdated_utc"])
                ?: nowEpochMs

            val tempC = fields["t"]?.toFloatOrNullNormalized()
            val dewPointC = fields["td"]?.toFloatOrNullNormalized()
            val rhPercent = fields["rh"]?.toFloatOrNullNormalized()?.roundToInt()?.takeIf { it in 0..100 }
            val windDirDeg = fields["dd_val"]?.toFloatOrNullNormalized()?.takeIf { it in 0f..360f }
            val windSpeedMs = fields["ff_val"]?.toFloatOrNullNormalized()?.takeIf { it >= 0f }
            val windGustMs = fields["ffmax_val"]?.toFloatOrNullNormalized()?.takeIf { it >= 0f }
            val pressureHpa = (fields["msl"] ?: fields["p"])?.toFloatOrNullNormalized()?.takeIf { it in 500f..1100f }
            val snowCm = fields["snow"]?.toFloatOrNullNormalized()?.takeIf { it >= 0f }
            val snowDepthMeters = snowCm?.let { it / 100f }
            val precipMm = (fields["rr_val"] ?: fields["tp_12h_acc"] ?: fields["rr24h_val"])
                ?.toFloatOrNullNormalized()
                ?.takeIf { it >= 0f }

            readings.add(
                ArsoStationReading(
                    station = station,
                    observedAtEpochMs = observedAtMs,
                    temperatureCelsius = tempC,
                    dewPointCelsius = dewPointC,
                    relativeHumidityPercent = rhPercent,
                    windSpeedMs = windSpeedMs,
                    windGustMs = windGustMs,
                    windDirectionDegrees = windDirDeg,
                    pressureHpa = pressureHpa,
                    snowDepthMeters = snowDepthMeters,
                    precipitationMm = precipMm
                )
            )
        }

        return Result.success(readings)
    }

    /**
     * Merges 10-minute AMS readings with hourly Synoptic readings by station ID.
     *
     * Prefers AMS values for 10-minute freshness, fills any missing fields from Synoptic, and
     * includes Synoptic-only stations (such as `RATECE_` and `VOJSKO_`). When [targetStations] is
     * non-null, results are ordered to match [targetStations].
     */
    fun mergeFeeds(
        amsReadings: List<ArsoStationReading>,
        synopReadings: List<ArsoStationReading>,
        targetStations: List<SlovenianWeatherStation>? = null
    ): List<ArsoStationReading> {
        val amsById = amsReadings.associateBy { it.station.id }
        val synopById = synopReadings.associateBy { it.station.id }

        val orderedIds: List<String> = if (targetStations != null) {
            targetStations.map { it.id }.distinct()
        } else {
            (amsById.keys + synopById.keys).distinct()
        }

        val merged = ArrayList<ArsoStationReading>(orderedIds.size)
        for (id in orderedIds) {
            val ams = amsById[id]
            val synop = synopById[id]
            when {
                ams != null && synop != null -> merged.add(
                    ams.copy(
                        temperatureCelsius = ams.temperatureCelsius ?: synop.temperatureCelsius,
                        dewPointCelsius = ams.dewPointCelsius ?: synop.dewPointCelsius,
                        relativeHumidityPercent = ams.relativeHumidityPercent ?: synop.relativeHumidityPercent,
                        windSpeedMs = ams.windSpeedMs ?: synop.windSpeedMs,
                        windGustMs = ams.windGustMs ?: synop.windGustMs,
                        windDirectionDegrees = ams.windDirectionDegrees ?: synop.windDirectionDegrees,
                        pressureHpa = ams.pressureHpa ?: synop.pressureHpa,
                        snowDepthMeters = ams.snowDepthMeters ?: synop.snowDepthMeters,
                        precipitationMm = ams.precipitationMm ?: synop.precipitationMm
                    )
                )
                ams != null -> merged.add(ams)
                synop != null -> merged.add(synop)
            }
        }
        return merged
    }

    internal fun parseUtcTimestamp(raw: String?): Long? {
        val cleaned = raw
            ?.trim()
            ?.removeSuffix("UTC")
            ?.removeSuffix("Z")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        for (formatter in UTC_TIMESTAMP_FORMATTERS) {
            val parsed = runCatching {
                LocalDateTime.parse(cleaned, formatter).toInstant(ZoneOffset.UTC).toEpochMilli()
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun extractFields(block: String): Map<String, String> {
        val map = HashMap<String, String>(32)
        for (tagMatch in TAG_VALUE_REGEX.findAll(block)) {
            val key = tagMatch.groupValues[1].lowercase(Locale.ROOT)
            val value = tagMatch.groupValues[2].trim()
            if (value.isNotEmpty()) {
                map[key] = value
            }
        }
        return map
    }

    private fun decodeXmlEntities(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")

    private fun String.toFloatOrNullNormalized(): Float? =
        trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }

    private fun String.toDoubleOrNullNormalized(): Double? =
        trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}
