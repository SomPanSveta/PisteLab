package app.pistelab.android.domain.italy

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

private val ITALY_ZONE: ZoneId = ZoneId.of("Europe/Rome")

private val LENIENT_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private const val CM_TO_METERS_DIVISOR = 100f
private const val KMH_TO_MPS_DIVISOR = 3.6f

/**
 * Pure-Kotlin parser for Open Data Hub (ODH) South Tyrol & MeteoTrentino official feeds:
 * - ODH Mobility v2 `MeteoStation/&#42;/latest` JSON (`SIAG` BZ + `meteotrentino` TN)
 * - ODH Tourism v1 `Weather/Measuringpoint` JSON (South Tyrol ski area snow points)
 * - MeteoTrentino `listaStazioniJson`, `listaCampiNeveJson`, and `tuttiUltimiRilieviNeve` XML
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`°C`, `m/s`, `m`, `hPa`, `%`, `degrees`).
 */
object OdhSouthTyrolStationParser {

    private val ODH_SPACE_OFFSET_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSZ", Locale.ROOT)
    private val ODH_SPACE_OFFSET_NO_MILLIS: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssZ", Locale.ROOT)
    private val TRENTINO_DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)

    private val RILIEVO_BLOCK_REGEX =
        Regex("""<rilievo_neve\b[^>]*>(.*?)</rilievo_neve>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    private class MutableOdhStation(
        val code: String,
        var name: String,
        var latitude: Double,
        var longitude: Double,
        var elevationMeters: Int,
        var source: ItalyWeatherSource,
        var observedAtEpochMs: Long = 0L,
        var tempC: Float? = null,
        var tempTs: Long = Long.MIN_VALUE,
        var windSpeedMps: Float? = null,
        var windSpeedTs: Long = Long.MIN_VALUE,
        var windGustMps: Float? = null,
        var windGustTs: Long = Long.MIN_VALUE,
        var windDirDeg: Float? = null,
        var windDirTs: Long = Long.MIN_VALUE,
        var snowDepthMeters: Float? = null,
        var snowDepthTs: Long = Long.MIN_VALUE,
        var relativeHumidityPct: Int? = null,
        var humidityTs: Long = Long.MIN_VALUE,
        var pressureHpa: Float? = null,
        var pressureTs: Long = Long.MIN_VALUE
    )

    /**
     * Parses ODH Mobility v2 `MeteoStation/&#42;/latest` flat JSON into a station-code-indexed
     * map of [ItalyStationReading] in strict SI units.
     *
     * @param elevationByCode Optional map of station code (uppercase) -> elevation in meters
     *   (e.g. from MeteoTrentino `listaStazioniJson` or anchor station metadata).
     */
    fun parseMobilityLatest(
        jsonPayload: String,
        elevationByCode: Map<String, Int> = emptyMap()
    ): Result<Map<String, ItalyStationReading>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ODH Mobility payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val dataArray: JsonArray = when (root) {
            is JsonObject -> root["data"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'data' array in ODH Mobility payload"))
            is JsonArray -> root
            else -> return Result.failure(IllegalArgumentException("Unexpected ODH Mobility JSON root"))
        }

        val normalizedElevations = elevationByCode.entries.associate { (k, v) ->
            k.trim().uppercase(Locale.ROOT) to v
        }
        val stations = LinkedHashMap<String, MutableOdhStation>()

        for (elem in dataArray) {
            val obj = elem as? JsonObject ?: continue
            if (obj.booleanField("sactive") == false) continue

            val rawCode = obj.stringField("scode") ?: continue
            val codeKey = rawCode.uppercase(Locale.ROOT)
            val coord = obj["scoordinate"] as? JsonObject ?: continue
            val lon = coord.doubleField("x") ?: continue
            val lat = coord.doubleField("y") ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue

            val tname = obj.stringField("tname")?.lowercase(Locale.ROOT) ?: continue
            val mvalue = obj.floatField("mvalue") ?: continue
            val tsMs = parseFlexibleTimestamp(obj.stringField("mvalidtime"))
                ?: parseFlexibleTimestamp(obj.stringField("_timestamp"))
                ?: continue

            val sorigin = obj.stringField("sorigin")?.lowercase(Locale.ROOT).orEmpty()
            val source = if (sorigin.contains("trentino")) {
                ItalyWeatherSource.METEO_TRENTINO
            } else {
                ItalyWeatherSource.ODH_SOUTH_TYROL
            }

            val smetadata = obj["smetadata"] as? JsonObject
            val metaElevation = smetadata?.doubleField("altitude")?.roundToInt()
                ?: smetadata?.doubleField("elevation")?.roundToInt()
                ?: smetadata?.doubleField("quota")?.roundToInt()
                ?: normalizedElevations[codeKey]
                ?: normalizedElevations[rawCode.substringAfter('_').uppercase(Locale.ROOT)]
                ?: 0

            val stationName = obj.stringField("sname") ?: rawCode
            val acc = stations.getOrPut(codeKey) {
                MutableOdhStation(
                    code = rawCode,
                    name = stationName,
                    latitude = lat,
                    longitude = lon,
                    elevationMeters = metaElevation,
                    source = source
                )
            }
            if (acc.elevationMeters <= 0 && metaElevation > 0) {
                acc.elevationMeters = metaElevation
            }

            when (tname) {
                "air-temperature", "air_temperature" -> {
                    if (mvalue in -60f..60f && tsMs >= acc.tempTs) {
                        acc.tempC = mvalue
                        acc.tempTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "wind-speed", "wind10m_speed" -> {
                    if (mvalue in 0f..120f && tsMs >= acc.windSpeedTs) {
                        val unit = obj.stringField("tunit")?.lowercase(Locale.ROOT).orEmpty()
                        val mps = if (unit.contains("km/h") || unit.contains("kmh")) {
                            mvalue / KMH_TO_MPS_DIVISOR
                        } else {
                            mvalue
                        }
                        acc.windSpeedMps = mps
                        acc.windSpeedTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "wind-gust-speed", "wind10m_gust", "wind-speed-max" -> {
                    if (mvalue in 0f..150f && tsMs >= acc.windGustTs) {
                        val unit = obj.stringField("tunit")?.lowercase(Locale.ROOT).orEmpty()
                        val mps = if (unit.contains("km/h") || unit.contains("kmh")) {
                            mvalue / KMH_TO_MPS_DIVISOR
                        } else {
                            mvalue
                        }
                        acc.windGustMps = mps
                        acc.windGustTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "wind-direction", "wind10m_direction" -> {
                    if (mvalue in 0f..360f && tsMs >= acc.windDirTs) {
                        acc.windDirDeg = mvalue
                        acc.windDirTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "snow-level", "snow_depth" -> {
                    if (mvalue in 0f..1_500f && tsMs >= acc.snowDepthTs) {
                        val unit = obj.stringField("tunit")?.lowercase(Locale.ROOT).orEmpty()
                        val meters = if (unit == "m") mvalue else mvalue / CM_TO_METERS_DIVISOR
                        acc.snowDepthMeters = meters
                        acc.snowDepthTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "air-humidity", "relative_humidity" -> {
                    if (mvalue in 0f..100f && tsMs >= acc.humidityTs) {
                        acc.relativeHumidityPct = mvalue.roundToInt()
                        acc.humidityTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                "atmospheric-pressure-reduced", "air-pressure", "atmospheric-pressure" -> {
                    if (mvalue in 500f..1_100f && tsMs >= acc.pressureTs) {
                        acc.pressureHpa = mvalue
                        acc.pressureTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
            }
        }

        val readings = LinkedHashMap<String, ItalyStationReading>(stations.size)
        for ((codeKey, acc) in stations) {
            val hasMetric = acc.tempC != null ||
                acc.windSpeedMps != null ||
                acc.windGustMps != null ||
                acc.snowDepthMeters != null ||
                acc.relativeHumidityPct != null ||
                acc.pressureHpa != null
            if (!hasMetric || acc.observedAtEpochMs <= 0L) continue

            val idPrefix = if (acc.source == ItalyWeatherSource.METEO_TRENTINO) {
                "it_tn_"
            } else {
                "it_odh_"
            }
            readings[codeKey] = ItalyStationReading(
                stationId = "$idPrefix${acc.code}",
                stationName = acc.name,
                elevationMeters = acc.elevationMeters,
                latitude = acc.latitude,
                longitude = acc.longitude,
                observedAtEpochMs = acc.observedAtEpochMs,
                source = acc.source,
                temperatureC = acc.tempC,
                windSpeedMps = acc.windSpeedMps,
                windGustMps = acc.windGustMps,
                windDirectionDeg = acc.windDirDeg,
                snowDepthMeters = acc.snowDepthMeters,
                relativeHumidityPct = acc.relativeHumidityPct,
                pressureHpa = acc.pressureHpa
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable ODH Mobility station readings parsed"))
        }
        return Result.success(readings)
    }

    /**
     * Parses ODH Tourism v1 `Weather/Measuringpoint` JSON (`Items[]`) into ski-area snow &
     * temperature readings in SI units (`m` snow depth / 24h new snow, `°C` temperature).
     */
    fun parseTourismMeasuringPoints(jsonPayload: String): Result<Map<String, ItalyStationReading>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ODH Tourism Measuringpoint payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val items: JsonArray = when (root) {
            is JsonObject -> root["Items"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'Items' array in ODH Measuringpoint payload"))
            is JsonArray -> root
            else -> return Result.failure(IllegalArgumentException("Unexpected ODH Measuringpoint JSON root"))
        }

        val readings = LinkedHashMap<String, ItalyStationReading>()
        for (elem in items) {
            val obj = elem as? JsonObject ?: continue
            if (obj.booleanField("Active") == false) continue

            val id = obj.stringField("Id") ?: continue
            val gps = extractMeasuringPointGps(obj) ?: continue
            val (lat, lon, altitudeMeters) = gps

            val snowCm = obj.floatField("SnowHeight")?.takeIf { it in 0f..1_500f }
            val newSnowCm = (obj.floatField("newSnowHeight") ?: obj.floatField("NewSnowHeight"))
                ?.takeIf { it in 0f..500f }
            val tempC = obj.floatField("Temperature")?.takeIf { it in -60f..60f }
            if (snowCm == null && newSnowCm == null && tempC == null) continue

            val detailTitle = ((obj["Detail"] as? JsonObject)?.get("en") as? JsonObject)
                ?.stringField("Title")
            val name = detailTitle ?: obj.stringField("Shortname") ?: id

            val metaLastUpdate = (obj["_Meta"] as? JsonObject)?.stringField("LastUpdate")
            val tsMs = parseFlexibleTimestamp(obj.stringField("LastUpdate"))
                ?: parseFlexibleTimestamp(obj.stringField("LastChange"))
                ?: parseFlexibleTimestamp(metaLastUpdate)
                ?: 0L

            val key = "MP_${id.uppercase(Locale.ROOT)}"
            readings[key] = ItalyStationReading(
                stationId = "it_odh_mp_$id",
                stationName = name,
                elevationMeters = altitudeMeters,
                latitude = lat,
                longitude = lon,
                observedAtEpochMs = tsMs,
                source = ItalyWeatherSource.ODH_SOUTH_TYROL,
                temperatureC = tempC,
                snowDepthMeters = snowCm?.let { it / CM_TO_METERS_DIVISOR },
                newSnow24hMeters = newSnowCm?.let { it / CM_TO_METERS_DIVISOR }
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable ODH Tourism Measuringpoint readings parsed"))
        }
        return Result.success(readings)
    }

    /**
     * Parses MeteoTrentino `listaStazioniJson` (`{"sites":[...]}`) into a station-code-indexed
     * metadata map (used to supply exact `quota` elevations for Trentino stations).
     */
    fun parseMeteoTrentinoStationList(jsonPayload: String): Result<Map<String, ItalyStationSpec>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty MeteoTrentino listaStazioniJson payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val sites: JsonArray = when (root) {
            is JsonObject -> root["sites"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'sites' array in MeteoTrentino listaStazioniJson"))
            is JsonArray -> root
            else -> return Result.failure(IllegalArgumentException("Unexpected MeteoTrentino listaStazioniJson root"))
        }

        val specs = LinkedHashMap<String, ItalyStationSpec>(sites.size)
        for (elem in sites) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("codice")?.uppercase(Locale.ROOT) ?: continue
            val endDate = obj.stringField("fine")
            // Skip decommissioned stations when an active entry already exists or no end date is absent
            if (endDate != null && code in specs) continue

            val lat = obj.doubleField("latitudine") ?: obj.doubleField("lat") ?: continue
            val lon = obj.doubleField("longitudine") ?: obj.doubleField("lon") ?: continue
            val quota = obj.doubleField("quota")?.roundToInt() ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue

            val name = obj.stringField("nome") ?: obj.stringField("nomebreve") ?: code
            if (endDate == null || code !in specs) {
                specs[code] = ItalyStationSpec(
                    code = code,
                    name = name,
                    elevationMeters = quota,
                    latitude = lat,
                    longitude = lon,
                    provinceCode = "TN",
                    source = ItalyWeatherSource.METEO_TRENTINO
                )
            }
        }

        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid stations parsed from MeteoTrentino listaStazioniJson"))
        }
        return Result.success(specs)
    }

    /**
     * Parses MeteoTrentino `listaCampiNeveJson` (`{"listacampineve":[...]}`) into a snow-field
     * metadata map keyed by uppercase `codice` (e.g. `"23MC"` for Madonna di Campiglio).
     */
    fun parseMeteoTrentinoSnowFieldsList(jsonPayload: String): Result<Map<String, ItalyStationSpec>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty MeteoTrentino listaCampiNeveJson payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val fields: JsonArray = when (root) {
            is JsonObject -> root["listacampineve"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'listacampineve' array in MeteoTrentino snow fields JSON"))
            is JsonArray -> root
            else -> return Result.failure(IllegalArgumentException("Unexpected MeteoTrentino listaCampiNeveJson root"))
        }

        val specs = LinkedHashMap<String, ItalyStationSpec>(fields.size)
        for (elem in fields) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("codice")?.uppercase(Locale.ROOT) ?: continue
            val lat = obj.doubleField("lat") ?: obj.doubleField("latitudine") ?: continue
            val lon = obj.doubleField("lon") ?: obj.doubleField("longitudine") ?: continue
            val quota = obj.doubleField("quota")?.roundToInt() ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue

            val name = obj.stringField("nome") ?: obj.stringField("nomebreve") ?: code
            specs[code] = ItalyStationSpec(
                code = code,
                name = name,
                elevationMeters = quota,
                latitude = lat,
                longitude = lon,
                provinceCode = "TN",
                source = ItalyWeatherSource.METEO_TRENTINO
            )
        }

        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid snow fields parsed from MeteoTrentino listaCampiNeveJson"))
        }
        return Result.success(specs)
    }

    /**
     * Parses MeteoTrentino `tuttiUltimiRilieviNeve` XML (`<rilievo_neve>` elements) joined with
     * [stationsByCode] (from `listaCampiNeveJson` or `listaStazioniJson`) into SI-unit readings
     * (`hs`/`hn` `cm -> m`, `ta` `°C`).
     */
    fun parseMeteoTrentinoSnowObservationsXml(
        xmlPayload: String,
        stationsByCode: Map<String, ItalyStationSpec>
    ): Result<Map<String, ItalyStationReading>> {
        val trimmed = xmlPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty MeteoTrentino tuttiUltimiRilieviNeve XML payload"))
        }

        val readings = LinkedHashMap<String, ItalyStationReading>()
        for (match in RILIEVO_BLOCK_REGEX.findAll(trimmed)) {
            val block = match.groupValues[1]
            val code = extractXmlTag(block, "codStaz")?.uppercase(Locale.ROOT) ?: continue
            val spec = stationsByCode[code] ?: continue

            val hsCm = parseTrentinoNumeric(extractXmlTag(block, "hs"))?.takeIf { it in 0f..1_500f }
            val hnCm = parseTrentinoNumeric(extractXmlTag(block, "hn"))?.takeIf { it in 0f..500f }
            val taC = parseTrentinoNumeric(extractXmlTag(block, "ta"))?.takeIf { it in -60f..60f }
            if (hsCm == null && hnCm == null && taC == null) continue

            val tsMs = parseTrentinoObsTimestamp(
                dateStr = extractXmlTag(block, "dataMis"),
                oraDb = extractXmlTag(block, "oraDB")
            ) ?: 0L

            val existing = readings[code]
            if (existing != null && existing.observedAtEpochMs > tsMs) continue

            readings[code] = ItalyStationReading(
                stationId = "it_tn_snow_$code",
                stationName = spec.name,
                elevationMeters = spec.elevationMeters,
                latitude = spec.latitude,
                longitude = spec.longitude,
                observedAtEpochMs = tsMs,
                source = ItalyWeatherSource.METEO_TRENTINO,
                temperatureC = taC,
                snowDepthMeters = hsCm?.let { it / CM_TO_METERS_DIVISOR },
                newSnow24hMeters = hnCm?.let { it / CM_TO_METERS_DIVISOR }
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable MeteoTrentino snow observations parsed"))
        }
        return Result.success(readings)
    }

    private fun extractMeasuringPointGps(obj: JsonObject): Triple<Double, Double, Int>? {
        val gpsArr = obj["GpsInfo"] as? JsonArray
        val fromArr = gpsArr?.firstOrNull() as? JsonObject
        val fromPoints = (obj["GpsPoints"] as? JsonObject)?.get("position") as? JsonObject
        val gps = fromArr ?: fromPoints ?: return null

        val lat = gps.doubleField("Latitude") ?: return null
        val lon = gps.doubleField("Longitude") ?: return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        val alt = gps.doubleField("Altitude")?.takeIf { it.isFinite() }?.roundToInt() ?: 0
        return Triple(lat, lon, alt)
    }

    private fun extractXmlTag(block: String, tagName: String): String? {
        val open = "<$tagName>"
        val close = "</$tagName>"
        val start = block.indexOf(open, ignoreCase = true)
        if (start < 0) return null
        val valueStart = start + open.length
        val end = block.indexOf(close, valueStart, ignoreCase = true)
        if (end < 0) return null
        return block.substring(valueStart, end).trim().takeIf { it.isNotEmpty() }
    }

    private fun parseTrentinoNumeric(raw: String?): Float? {
        val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (cleaned.contains('/')) return null
        return cleaned.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
    }

    private fun parseTrentinoObsTimestamp(dateStr: String?, oraDb: String?): Long? {
        val datePart = dateStr?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() } ?: return null
        val date = runCatching { LocalDate.parse(datePart, TRENTINO_DATE_FORMATTER) }.getOrNull()
            ?: runCatching { LocalDate.parse(datePart) }.getOrNull()
            ?: return null

        val hhmm = oraDb?.trim()?.filter { it.isDigit() }
        val time = if (!hhmm.isNullOrEmpty()) {
            val padded = hhmm.padStart(4, '0')
            val hh = padded.take(2).toIntOrNull()?.coerceIn(0, 23) ?: 9
            val mm = padded.drop(2).take(2).toIntOrNull()?.coerceIn(0, 59) ?: 0
            LocalTime.of(hh, mm)
        } else {
            LocalTime.of(9, 0)
        }
        return LocalDateTime.of(date, time).atZone(ITALY_ZONE).toInstant().toEpochMilli()
    }

    internal fun parseFlexibleTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text, ODH_SPACE_OFFSET_FORMATTER).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text, ODH_SPACE_OFFSET_NO_MILLIS).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).atZone(ITALY_ZONE).toInstant().toEpochMilli() }.getOrNull()
    }
}

/**
 * Pure-Kotlin parser for Centro Funzionale Valle d'Aosta (`cf.regione.vda.it/app3r/`) CSV feeds:
 * - `stazioni_anagrafica.csv`: station registry (`CODSTAZ`, `DENOMINAZIONE`, `LAT`, `LON`, `QUOTA`)
 * - `stazioni_dati.csv`: 3-day rolling 30-minute telemetry (`T`, `RH`, `VV`/`VVR` `km/h -> m/s`,
 *   `DD`/`DDR`, `HS` `cm -> m`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object VdaCentroFunzionaleStationParser {

    /**
     * Parses `stazioni_anagrafica.csv` into a station-code-indexed map of [ItalyStationSpec].
     */
    fun parseStationRegistryCsv(csvPayload: String): Result<Map<String, ItalyStationSpec>> {
        val lines = csvPayload.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.size < 2) {
            return Result.failure(IllegalArgumentException("Empty VdA stazioni_anagrafica.csv"))
        }

        val header = parseCsvRow(lines.first()).mapIndexed { idx, name ->
            name.trim().uppercase(Locale.ROOT) to idx
        }.toMap()

        val codeIdx = header["CODSTAZ"] ?: return Result.failure(IllegalArgumentException("Missing CODSTAZ column"))
        val nameIdx = header["DENOMINAZIONE"] ?: return Result.failure(IllegalArgumentException("Missing DENOMINAZIONE column"))
        val latIdx = header["LAT"] ?: return Result.failure(IllegalArgumentException("Missing LAT column"))
        val lonIdx = header["LON"] ?: return Result.failure(IllegalArgumentException("Missing LON column"))
        val quotaIdx = header["QUOTA"] ?: return Result.failure(IllegalArgumentException("Missing QUOTA column"))
        val provIdx = header["SIGLA_PROVINCIA"]

        val specs = LinkedHashMap<String, ItalyStationSpec>()
        for (i in 1 until lines.size) {
            val cols = parseCsvRow(lines[i])
            val code = cols.getOrNull(codeIdx)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val lat = cols.getOrNull(latIdx)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            val lon = cols.getOrNull(lonIdx)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            val quota = cols.getOrNull(quotaIdx)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()
                ?: continue
            val name = cols.getOrNull(nameIdx)?.trim()?.takeIf { it.isNotEmpty() } ?: code
            val prov = provIdx?.let { cols.getOrNull(it)?.trim()?.takeIf { p -> p.isNotEmpty() } } ?: "AO"

            specs[code] = ItalyStationSpec(
                code = code,
                name = name,
                elevationMeters = quota,
                latitude = lat,
                longitude = lon,
                provinceCode = prov,
                source = ItalyWeatherSource.VDA_CENTRO_FUNZIONALE
            )
        }

        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid VdA stations parsed from anagrafica CSV"))
        }
        return Result.success(specs)
    }

    /**
     * Parses `stazioni_dati.csv` joined with [stationsByCode], selecting the latest valid reading
     * per station and converting `VV`/`VVR` (`km/h -> m/s`) and `HS` (`cm -> m`) to SI units.
     */
    fun parseStationDataCsv(
        csvPayload: String,
        stationsByCode: Map<String, ItalyStationSpec>
    ): Result<Map<String, ItalyStationReading>> {
        val lines = csvPayload.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.size < 2) {
            return Result.failure(IllegalArgumentException("Empty VdA stazioni_dati.csv"))
        }

        val header = parseCsvRow(lines.first()).mapIndexed { idx, name ->
            name.trim().uppercase(Locale.ROOT) to idx
        }.toMap()

        val codeIdx = header["CODSTAZ"] ?: return Result.failure(IllegalArgumentException("Missing CODSTAZ column"))
        val dateIdx = header["DATA"] ?: return Result.failure(IllegalArgumentException("Missing DATA column"))
        val timeIdx = header["ORA"] ?: return Result.failure(IllegalArgumentException("Missing ORA column"))
        val tIdx = header["T"]
        val rhIdx = header["RH"]
        val vvIdx = header["VV"]
        val ddIdx = header["DD"]
        val vvrIdx = header["VVR"]
        val ddrIdx = header["DDR"]
        val hsIdx = header["HS"]

        class LatestAcc(
            val spec: ItalyStationSpec,
            var latestTs: Long = Long.MIN_VALUE,
            var tempC: Float? = null,
            var tempTs: Long = Long.MIN_VALUE,
            var rhPct: Int? = null,
            var rhTs: Long = Long.MIN_VALUE,
            var windMps: Float? = null,
            var windTs: Long = Long.MIN_VALUE,
            var gustMps: Float? = null,
            var gustTs: Long = Long.MIN_VALUE,
            var windDirDeg: Float? = null,
            var dirTs: Long = Long.MIN_VALUE,
            var snowMeters: Float? = null,
            var snowTs: Long = Long.MIN_VALUE
        )

        val accByCode = LinkedHashMap<String, LatestAcc>()
        for (i in 1 until lines.size) {
            val cols = parseCsvRow(lines[i])
            val code = cols.getOrNull(codeIdx)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val spec = stationsByCode[code] ?: continue

            val dateStr = cols.getOrNull(dateIdx)?.trim() ?: continue
            val timeStr = cols.getOrNull(timeIdx)?.trim() ?: continue
            val tsMs = parseVdaDateTime(dateStr, timeStr) ?: continue

            val temp = tIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in -60f..60f } }
            val rh = rhIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..100f }?.roundToInt() }
            val vvKmh = vvIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..400f } }
            val vvrKmh = vvrIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..500f } }
            val dd = ddIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..360f } }
            val ddr = ddrIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..360f } }
            val hsCm = hsIdx?.let { cols.getOrNull(it)?.toFiniteFloat()?.takeIf { v -> v in 0f..1_500f } }

            if (temp == null && rh == null && vvKmh == null && vvrKmh == null && hsCm == null) continue

            val acc = accByCode.getOrPut(code) { LatestAcc(spec) }
            if (tsMs > acc.latestTs) acc.latestTs = tsMs
            if (temp != null && tsMs >= acc.tempTs) {
                acc.tempC = temp
                acc.tempTs = tsMs
            }
            if (rh != null && tsMs >= acc.rhTs) {
                acc.rhPct = rh
                acc.rhTs = tsMs
            }
            if (vvKmh != null && tsMs >= acc.windTs) {
                acc.windMps = vvKmh / KMH_TO_MPS_DIVISOR
                acc.windTs = tsMs
            }
            if (vvrKmh != null && tsMs >= acc.gustTs) {
                acc.gustMps = vvrKmh / KMH_TO_MPS_DIVISOR
                acc.gustTs = tsMs
            }
            val effectiveDir = dd ?: ddr
            if (effectiveDir != null && tsMs >= acc.dirTs) {
                acc.windDirDeg = effectiveDir
                acc.dirTs = tsMs
            }
            if (hsCm != null && tsMs >= acc.snowTs) {
                acc.snowMeters = hsCm / CM_TO_METERS_DIVISOR
                acc.snowTs = tsMs
            }
        }

        val readings = LinkedHashMap<String, ItalyStationReading>(accByCode.size)
        for ((code, acc) in accByCode) {
            if (acc.latestTs <= 0L) continue
            readings[code] = ItalyStationReading(
                stationId = "it_vda_$code",
                stationName = acc.spec.name,
                elevationMeters = acc.spec.elevationMeters,
                latitude = acc.spec.latitude,
                longitude = acc.spec.longitude,
                observedAtEpochMs = acc.latestTs,
                source = ItalyWeatherSource.VDA_CENTRO_FUNZIONALE,
                temperatureC = acc.tempC,
                windSpeedMps = acc.windMps,
                windGustMps = acc.gustMps,
                windDirectionDeg = acc.windDirDeg,
                snowDepthMeters = acc.snowMeters,
                relativeHumidityPct = acc.rhPct
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable VdA station readings parsed from CSV"))
        }
        return Result.success(readings)
    }

    private fun parseVdaDateTime(dateStr: String, timeStr: String): Long? {
        val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return null
        val time = runCatching { LocalTime.parse(timeStr) }.getOrNull() ?: return null
        return LocalDateTime.of(date, time).atZone(ITALY_ZONE).toInstant().toEpochMilli()
    }

    private fun String.toFiniteFloat(): Float? =
        trim().takeIf { it.isNotEmpty() }?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() }

    internal fun parseCsvRow(line: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}

/**
 * Pure-Kotlin parser for ARPA Lombardia Socrata Open Data JSON feeds:
 * - `nf78-nj6b`: sensor registry linking `idsensore` -> `idstazione`, `nomestazione`, `quota`,
 *   `lat`, `lng`, `tipologia`, `unit_dimisura`
 * - `647i-nhxk`: 10-minute sensor observations (`idsensore`, `data`, `valore`, `stato`).
 *
 * Filters `stato == "VA"`, rejects `-999` sentinel values, keeps `Velocità Vento` in SI `m/s`,
 * and converts `Altezza Neve` from `cm` to SI `m`.
 */
object ArpaLombardiaStationParser {

    private const val SENTINEL_INVALID_THRESHOLD = -990f

    /**
     * Parses `nf78-nj6b` sensor registry JSON into a list of active alpine meteorological/snow
     * [ArpaLombardiaSensorMeta] entries.
     */
    fun parseSensorRegistry(jsonPayload: String): Result<List<ArpaLombardiaSensorMeta>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ARPA Lombardia sensor registry payload"))
        }

        val array = runCatching { LENIENT_JSON.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        val sensors = ArrayList<ArpaLombardiaSensorMeta>()
        val seenIds = HashSet<String>()
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val storico = obj.stringField("storico")?.uppercase(Locale.ROOT)
            if (storico == "S") continue

            val sensorId = obj.stringField("idsensore") ?: continue
            if (!seenIds.add(sensorId)) continue

            val stationId = obj.stringField("idstazione") ?: continue
            val stationName = obj.stringField("nomestazione") ?: stationId
            val tipologia = obj.stringField("tipologia") ?: continue
            if (!isSupportedSensorType(tipologia)) continue

            val lat = obj.doubleField("lat") ?: continue
            val lon = obj.doubleField("lng") ?: obj.doubleField("lon") ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue

            val quota = obj.doubleField("quota")?.takeIf { it.isFinite() }?.roundToInt() ?: 0
            val unit = obj.stringField("unit_dimisura")
            val prov = obj.stringField("provincia")?.uppercase(Locale.ROOT)

            sensors.add(
                ArpaLombardiaSensorMeta(
                    sensorId = sensorId,
                    stationId = stationId,
                    stationName = stationName,
                    sensorType = tipologia,
                    unit = unit,
                    elevationMeters = quota,
                    latitude = lat,
                    longitude = lon,
                    provinceCode = prov
                )
            )
        }

        if (sensors.isEmpty()) {
            return Result.failure(IllegalArgumentException("No active meteorological sensors parsed from ARPA Lombardia registry"))
        }
        return Result.success(sensors)
    }

    /**
     * Parses `647i-nhxk` sensor values JSON joined with [sensorsById], filtering `stato == "VA"`
     * and rejecting `-999` sentinel values, aggregating sensors per station into SI-unit
     * [ItalyStationReading]s keyed by `stationId`.
     */
    fun parseSensorValues(
        jsonPayload: String,
        sensorsById: Map<String, ArpaLombardiaSensorMeta>
    ): Result<Map<String, ItalyStationReading>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ARPA Lombardia sensor values payload"))
        }

        val array = runCatching { LENIENT_JSON.parseToJsonElement(trimmed).jsonArray }
            .getOrElse { return Result.failure(it) }

        class StationAcc(
            val stationId: String,
            val stationName: String,
            val elevationMeters: Int,
            val latitude: Double,
            val longitude: Double,
            var observedAtEpochMs: Long = 0L,
            var tempC: Float? = null,
            var tempTs: Long = Long.MIN_VALUE,
            var windMps: Float? = null,
            var windTs: Long = Long.MIN_VALUE,
            var gustMps: Float? = null,
            var gustTs: Long = Long.MIN_VALUE,
            var windDirDeg: Float? = null,
            var dirTs: Long = Long.MIN_VALUE,
            var snowMeters: Float? = null,
            var snowTs: Long = Long.MIN_VALUE,
            var rhPct: Int? = null,
            var rhTs: Long = Long.MIN_VALUE
        )

        val stations = LinkedHashMap<String, StationAcc>()
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val stato = obj.stringField("stato")?.uppercase(Locale.ROOT)
            if (stato != "VA") continue

            val sensorId = obj.stringField("idsensore") ?: continue
            val meta = sensorsById[sensorId] ?: continue

            val value = obj.floatField("valore") ?: continue
            if (value <= SENTINEL_INVALID_THRESHOLD) continue

            val tsMs = OdhSouthTyrolStationParser.parseFlexibleTimestamp(obj.stringField("data"))
                ?: continue

            val acc = stations.getOrPut(meta.stationId) {
                StationAcc(
                    stationId = meta.stationId,
                    stationName = meta.stationName,
                    elevationMeters = meta.elevationMeters,
                    latitude = meta.latitude,
                    longitude = meta.longitude
                )
            }

            val normType = meta.sensorType.lowercase(Locale.ROOT)
            val normUnit = meta.unit?.lowercase(Locale.ROOT).orEmpty()

            when {
                normType.contains("temperatura") -> {
                    if (value in -60f..60f && tsMs >= acc.tempTs) {
                        acc.tempC = value
                        acc.tempTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                normType.contains("raffica") -> {
                    if (value in 0f..150f && tsMs >= acc.gustTs) {
                        val mps = if (normUnit.contains("km/h")) value / KMH_TO_MPS_DIVISOR else value
                        acc.gustMps = mps
                        acc.gustTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                normType.contains("velocit") && normType.contains("vento") -> {
                    if (value in 0f..120f && tsMs >= acc.windTs) {
                        val mps = if (normUnit.contains("km/h")) value / KMH_TO_MPS_DIVISOR else value
                        acc.windMps = mps
                        acc.windTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                normType.contains("direzione") && normType.contains("vento") -> {
                    if (value in 0f..360f && tsMs >= acc.dirTs) {
                        acc.windDirDeg = value
                        acc.dirTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                normType.contains("altezza neve") || normType.contains("neve") -> {
                    if (value in 0f..1_500f && tsMs >= acc.snowTs) {
                        val meters = if (normUnit == "m") value else value / CM_TO_METERS_DIVISOR
                        acc.snowMeters = meters
                        acc.snowTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
                normType.contains("umidit") -> {
                    if (value in 0f..100f && tsMs >= acc.rhTs) {
                        acc.rhPct = value.roundToInt()
                        acc.rhTs = tsMs
                        acc.observedAtEpochMs = maxOf(acc.observedAtEpochMs, tsMs)
                    }
                }
            }
        }

        val readings = LinkedHashMap<String, ItalyStationReading>(stations.size)
        for ((stationId, acc) in stations) {
            val hasMetric = acc.tempC != null ||
                acc.windMps != null ||
                acc.gustMps != null ||
                acc.snowMeters != null ||
                acc.rhPct != null
            if (!hasMetric || acc.observedAtEpochMs <= 0L) continue

            readings[stationId] = ItalyStationReading(
                stationId = "it_lom_$stationId",
                stationName = acc.stationName,
                elevationMeters = acc.elevationMeters,
                latitude = acc.latitude,
                longitude = acc.longitude,
                observedAtEpochMs = acc.observedAtEpochMs,
                source = ItalyWeatherSource.ARPA_LOMBARDIA,
                temperatureC = acc.tempC,
                windSpeedMps = acc.windMps,
                windGustMps = acc.gustMps,
                windDirectionDeg = acc.windDirDeg,
                snowDepthMeters = acc.snowMeters,
                relativeHumidityPct = acc.rhPct
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid ARPA Lombardia station readings parsed"))
        }
        return Result.success(readings)
    }

    private fun isSupportedSensorType(tipologia: String): Boolean {
        val t = tipologia.lowercase(Locale.ROOT)
        return t.contains("temperatura") ||
            t.contains("umidit") ||
            t.contains("velocit") && t.contains("vento") ||
            t.contains("direzione") && t.contains("vento") ||
            t.contains("raffica") ||
            t.contains("altezza neve")
    }
}

/**
 * Pure-Kotlin parser for ARPA Piemonte Realtime REST JSON API (`utility.arpa.piemonte.it/api_realtime/`):
 * - `pie_anag`: station metadata (`station_code`, `name`, `lat`, `lng`, `quote`)
 * - `data_pie`: hourly telemetry (`air_temperature`, `humidity`, `wind`/`gust_of_wind` `km/h -> m/s`,
 *   `wind_direction`, `snow_height` `cm -> m`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object ArpaPiemonteStationParser {

    /**
     * Parses `pie_anag` JSON array into a station-code-indexed map of [ItalyStationSpec].
     */
    fun parseStationRegistry(jsonPayload: String): Result<Map<String, ItalyStationSpec>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ARPA Piemonte pie_anag payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> root["data"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'data' array in ARPA Piemonte pie_anag"))
            else -> return Result.failure(IllegalArgumentException("Unexpected ARPA Piemonte pie_anag JSON root"))
        }

        val specs = LinkedHashMap<String, ItalyStationSpec>(array.size)
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("station_code") ?: continue
            val lat = obj.doubleField("lat") ?: continue
            val lon = obj.doubleField("lng") ?: obj.doubleField("lon") ?: continue
            if (!lat.isFinite() || !lon.isFinite()) continue
            val quota = obj.doubleField("quote")?.takeIf { it.isFinite() }?.roundToInt() ?: continue
            val name = obj.stringField("name") ?: code
            val prov = obj.stringField("province_code")?.uppercase(Locale.ROOT)

            specs[code] = ItalyStationSpec(
                code = code,
                name = name,
                elevationMeters = quota,
                latitude = lat,
                longitude = lon,
                provinceCode = prov,
                source = ItalyWeatherSource.ARPA_PIEMONTE
            )
        }

        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid stations parsed from ARPA Piemonte pie_anag"))
        }
        return Result.success(specs)
    }

    /**
     * Parses `data_pie` JSON (`{"data":[...]}` or raw array) joined with [stationsByCode],
     * keeping the latest reading per station and converting `wind`/`gust_of_wind` (`km/h -> m/s`)
     * and `snow_height` (`cm -> m`) to SI units.
     */
    fun parseStationData(
        jsonPayload: String,
        stationsByCode: Map<String, ItalyStationSpec>
    ): Result<Map<String, ItalyStationReading>> {
        val trimmed = jsonPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty ARPA Piemonte data_pie payload"))
        }

        val root = runCatching { LENIENT_JSON.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }
        val array: JsonArray = when (root) {
            is JsonObject -> root["data"]?.let { runCatching { it.jsonArray }.getOrNull() }
                ?: return Result.failure(IllegalArgumentException("Missing 'data' array in ARPA Piemonte data_pie"))
            is JsonArray -> root
            else -> return Result.failure(IllegalArgumentException("Unexpected ARPA Piemonte data_pie JSON root"))
        }

        class LatestPieAcc(
            val spec: ItalyStationSpec,
            var latestTs: Long = Long.MIN_VALUE,
            var tempC: Float? = null,
            var tempTs: Long = Long.MIN_VALUE,
            var rhPct: Int? = null,
            var rhTs: Long = Long.MIN_VALUE,
            var windMps: Float? = null,
            var windTs: Long = Long.MIN_VALUE,
            var gustMps: Float? = null,
            var gustTs: Long = Long.MIN_VALUE,
            var windDirDeg: Float? = null,
            var dirTs: Long = Long.MIN_VALUE,
            var snowMeters: Float? = null,
            var snowTs: Long = Long.MIN_VALUE
        )

        val accByCode = LinkedHashMap<String, LatestPieAcc>()
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("station_code") ?: continue
            val spec = stationsByCode[code] ?: continue
            val tsMs = OdhSouthTyrolStationParser.parseFlexibleTimestamp(obj.stringField("date"))
                ?: continue

            val temp = obj.floatField("air_temperature")?.takeIf { it in -60f..60f }
            val rh = obj.floatField("humidity")?.takeIf { it in 0f..100f }?.roundToInt()
            val windKmh = obj.floatField("wind")?.takeIf { it in 0f..400f }
            val gustKmh = obj.floatField("gust_of_wind")?.takeIf { it in 0f..500f }
            val dirDeg = (obj.floatField("wind_direction") ?: obj.floatField("gust_direction"))
                ?.takeIf { it in 0f..360f }
            val snowCm = (obj.floatField("snow_height") ?: obj.floatField("validated_snow_height"))
                ?.takeIf { it in 0f..1_500f }

            if (temp == null && rh == null && windKmh == null && gustKmh == null && snowCm == null) continue

            val acc = accByCode.getOrPut(code) { LatestPieAcc(spec) }
            if (tsMs > acc.latestTs) acc.latestTs = tsMs
            if (temp != null && tsMs >= acc.tempTs) {
                acc.tempC = temp
                acc.tempTs = tsMs
            }
            if (rh != null && tsMs >= acc.rhTs) {
                acc.rhPct = rh
                acc.rhTs = tsMs
            }
            if (windKmh != null && tsMs >= acc.windTs) {
                acc.windMps = windKmh / KMH_TO_MPS_DIVISOR
                acc.windTs = tsMs
            }
            if (gustKmh != null && tsMs >= acc.gustTs) {
                acc.gustMps = gustKmh / KMH_TO_MPS_DIVISOR
                acc.gustTs = tsMs
            }
            if (dirDeg != null && tsMs >= acc.dirTs) {
                acc.windDirDeg = dirDeg
                acc.dirTs = tsMs
            }
            if (snowCm != null && tsMs >= acc.snowTs) {
                acc.snowMeters = snowCm / CM_TO_METERS_DIVISOR
                acc.snowTs = tsMs
            }
        }

        val readings = LinkedHashMap<String, ItalyStationReading>(accByCode.size)
        for ((code, acc) in accByCode) {
            if (acc.latestTs <= 0L) continue
            readings[code] = ItalyStationReading(
                stationId = "it_pie_$code",
                stationName = acc.spec.name,
                elevationMeters = acc.spec.elevationMeters,
                latitude = acc.spec.latitude,
                longitude = acc.spec.longitude,
                observedAtEpochMs = acc.latestTs,
                source = ItalyWeatherSource.ARPA_PIEMONTE,
                temperatureC = acc.tempC,
                windSpeedMps = acc.windMps,
                windGustMps = acc.gustMps,
                windDirectionDeg = acc.windDirDeg,
                snowDepthMeters = acc.snowMeters,
                relativeHumidityPct = acc.rhPct
            )
        }

        if (readings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable ARPA Piemonte station readings parsed"))
        }
        return Result.success(readings)
    }
}

private fun JsonObject.stringField(key: String): String? {
    val prim = this[key] as? JsonPrimitive ?: return null
    return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

private fun JsonObject.booleanField(key: String): Boolean? {
    val prim = this[key] as? JsonPrimitive ?: return null
    return prim.booleanOrNull ?: prim.contentOrNull?.trim()?.lowercase(Locale.ROOT)?.let {
        when (it) {
            "true", "1" -> true
            "false", "0" -> false
            else -> null
        }
    }
}

private fun JsonObject.floatField(key: String): Float? {
    val elem: JsonElement = this[key] ?: return null
    val prim = elem as? JsonPrimitive ?: return null
    val value = prim.floatOrNull ?: prim.contentOrNull?.trim()?.replace(',', '.')?.toFloatOrNull()
        ?: return null
    return value.takeIf { it.isFinite() }
}

private fun JsonObject.doubleField(key: String): Double? {
    val elem: JsonElement = this[key] ?: return null
    val prim = elem as? JsonPrimitive ?: return null
    val value = prim.doubleOrNull ?: prim.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull()
        ?: return null
    return value.takeIf { it.isFinite() }
}
