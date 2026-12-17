package app.pistelab.android.domain.croatia

import java.io.StringReader
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * Pure-Kotlin XXE-safe XML parser for official DHMZ (Croatian Meteorological and Hydrological
 * Service — `vrijeme.hr`) public weather and snow feeds:
 * - Hourly weather observations: `https://vrijeme.hr/hrvatska_n.xml`
 * - Daily snow depth observations: `https://vrijeme.hr/snijeg_n.xml`
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `%`, `hPa`, `m` snow depth) with zero `android.*`
 * dependencies.
 */
object DhmzWeatherXmlParser {

    private val ZAGREB_ZONE: ZoneId = ZoneId.of("Europe/Zagreb")
    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)

    /**
     * Parsed daily snow depth reading from `snijeg_n.xml` in SI meters.
     */
    data class DhmzSnowReading(
        val stationName: String,
        val snowDepthMeters: Double?,
        val newSnow24hMeters: Double?
    )

    /**
     * Parses `hrvatska_n.xml` into SI-normalized [DhmzStationReading] records.
     *
     * @param rawXml Raw UTF-8 XML payload returned by DHMZ `hrvatska_n.xml`.
     * @param nowEpochMs Fallback timestamp if `<DatumTermin>` is missing or unparseable.
     * @param knownStationsOnly When `true`, filters to curated stations in
     * [CroatianStationsAndWebcams].
     */
    fun parseHourlyWeatherXml(
        rawXml: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        knownStationsOnly: Boolean = false
    ): Result<List<DhmzStationReading>> {
        val trimmed = rawXml.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty DHMZ hourly XML payload"))
        }

        val doc = runCatching { parseXmlSafely(trimmed) }
            .getOrElse { return Result.failure(it) }

        val gradNodes = doc.getElementsByTagName("Grad")
        if (gradNodes.length == 0) {
            return Result.failure(IllegalArgumentException("DHMZ hourly XML payload contains no <Grad> elements"))
        }

        val observedAtMs = parseDatumTermin(doc.documentElement) ?: nowEpochMs
        val readings = ArrayList<DhmzStationReading>(gradNodes.length)
        val seenKeys = HashSet<String>()

        for (i in 0 until gradNodes.length) {
            val gradEl = gradNodes.item(i) as? Element ?: continue
            val isAutomatic = gradEl.getAttribute("autom").trim() == "1"
            val gradIme = gradEl.childText("GradIme")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val normKey = CroatianStationsAndWebcams.normalizeStationKey(gradIme)
            if (normKey.isEmpty() || !seenKeys.add(normKey)) continue

            val curated = CroatianStationsAndWebcams.findByDhmzName(gradIme)
            if (knownStationsOnly && curated == null) continue

            val station = curated ?: run {
                val lat = gradEl.childText("Lat")?.toDoubleOrNullNormalized() ?: continue
                val lon = gradEl.childText("Lon")?.toDoubleOrNullNormalized() ?: continue
                CroatianWeatherStation(
                    id = "hr_dhmz_${normKey.replace(' ', '_')}",
                    dhmzName = gradIme,
                    name = gradIme,
                    latitude = lat,
                    longitude = lon,
                    elevationMeters = 0,
                    mountainRange = "Croatia"
                )
            }

            val podatciEl = gradEl.firstChildElement("Podatci")
            val tempC = podatciEl?.childText("Temp")?.toDoubleOrNullNormalized()
            val rawHumidity = podatciEl?.childText("Vlaga")?.toDoubleOrNullNormalized()?.toInt()
            val humidityPercent = when {
                rawHumidity == null -> null
                isAutomatic && rawHumidity == 0 -> null
                rawHumidity in 0..100 -> rawHumidity
                else -> null
            }
            val pressureHpa = podatciEl?.childText("Tlak")
                ?.stripStationPressureMarker()
                ?.toDoubleOrNullNormalized()
                ?.takeIf { it in 500.0..1100.0 }
            val windDirDeg = parseCompassDirectionDegrees(podatciEl?.childText("VjetarSmjer"))
            val windSpeedMs = podatciEl?.childText("VjetarBrzina")
                ?.toDoubleOrNullNormalized()
                ?.takeIf { it >= 0.0 }
            val weatherCondition = podatciEl?.childText("Vrijeme")
                ?.trim()
                ?.takeIf { it.isNotEmpty() && it != "-" }

            readings.add(
                DhmzStationReading(
                    station = station,
                    temperatureC = tempC,
                    windSpeedMs = windSpeedMs,
                    windDirectionDeg = windDirDeg,
                    humidityPercent = humidityPercent,
                    pressureHpa = pressureHpa,
                    snowDepthMeters = null,
                    newSnow24hMeters = null,
                    weatherCondition = weatherCondition,
                    observedAtEpochMs = observedAtMs
                )
            )
        }

        return Result.success(readings)
    }

    /**
     * Parses `snijeg_n.xml` into daily snow depth readings with `cm -> m` SI conversion (`/ 100.0`).
     */
    fun parseSnowDepthXml(rawXml: String): Result<List<DhmzSnowReading>> {
        val trimmed = rawXml.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty DHMZ snow XML payload"))
        }

        val doc = runCatching { parseXmlSafely(trimmed) }
            .getOrElse { return Result.failure(it) }

        val rootName = doc.documentElement?.tagName?.lowercase(Locale.ROOT)
        if (rootName != "visine_snijega") {
            return Result.failure(
                IllegalArgumentException("Unexpected DHMZ snow XML root element: $rootName")
            )
        }

        val gradNodes = doc.getElementsByTagName("grad")
        val snowReadings = ArrayList<DhmzSnowReading>(gradNodes.length)
        val seenKeys = HashSet<String>()

        for (i in 0 until gradNodes.length) {
            val gradEl = gradNodes.item(i) as? Element ?: continue
            val name = gradEl.childText("ime")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val normKey = CroatianStationsAndWebcams.normalizeStationKey(name)
            if (normKey.isEmpty() || !seenKeys.add(normKey)) continue

            val totalCm = gradEl.childText("snijeg")?.toDoubleOrNullNormalized()?.takeIf { it >= 0.0 }
            val new24hCm = gradEl.childText("novi_snijeg")?.toDoubleOrNullNormalized()?.takeIf { it >= 0.0 }

            snowReadings.add(
                DhmzSnowReading(
                    stationName = name,
                    snowDepthMeters = totalCm?.let { it / 100.0 },
                    newSnow24hMeters = new24hCm?.let { it / 100.0 }
                )
            )
        }

        return Result.success(snowReadings)
    }

    /**
     * Merges hourly weather readings from `hrvatska_n.xml` with daily snow depth readings from
     * `snijeg_n.xml` by normalized station name (`GradIme` / `ime`).
     *
     * When [targetStations] is non-null, results are filtered and ordered to match [targetStations].
     */
    fun mergeWeatherAndSnow(
        hourlyReadings: List<DhmzStationReading>,
        snowReadings: List<DhmzSnowReading>,
        targetStations: List<CroatianWeatherStation>? = null
    ): List<DhmzStationReading> {
        val snowByNormName = snowReadings.associateBy {
            CroatianStationsAndWebcams.normalizeStationKey(it.stationName)
        }

        val enriched = hourlyReadings.map { reading ->
            val normKey = CroatianStationsAndWebcams.normalizeStationKey(reading.station.dhmzName)
            val snow = snowByNormName[normKey]
            if (snow != null) {
                reading.copy(
                    snowDepthMeters = snow.snowDepthMeters ?: reading.snowDepthMeters,
                    newSnow24hMeters = snow.newSnow24hMeters ?: reading.newSnow24hMeters
                )
            } else {
                reading
            }
        }

        if (targetStations == null) return enriched

        val byId = enriched.associateBy { it.station.id }
        return targetStations.mapNotNull { target -> byId[target.id] }
    }

    internal fun parseCompassDirectionDegrees(raw: String?): Int? {
        val cleaned = raw?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when (cleaned) {
            "C", "-", "--", "CALM" -> null
            "N" -> 0
            "NNE", "SSI" -> 23
            "NE", "SI" -> 45
            "ENE", "ISI" -> 68
            "E", "I" -> 90
            "ESE", "IJI" -> 113
            "SE", "JI" -> 135
            "SSE", "JJI" -> 158
            "S", "J" -> 180
            "SSW", "JJZ" -> 203
            "SW", "JZ" -> 225
            "WSW", "ZJZ" -> 248
            "W", "Z" -> 270
            "WNW", "ZSZ" -> 293
            "NW", "SZ" -> 315
            "NNW", "SSZ" -> 338
            else -> cleaned.toIntOrNull()?.takeIf { it in 0..360 }?.let { if (it == 360) 0 else it }
        }
    }

    internal fun parseDatumTerminEpochMs(rawDate: String?, rawHour: String?): Long? {
        val dateText = rawDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hourInt = rawHour?.trim()?.toIntOrNull()?.takeIf { it in 0..24 } ?: return null
        return runCatching {
            val baseDate = LocalDate.parse(dateText, DATE_FORMATTER)
            val (effectiveDate, effectiveTime) = if (hourInt == 24) {
                baseDate.plusDays(1) to LocalTime.MIDNIGHT
            } else {
                baseDate to LocalTime.of(hourInt, 0)
            }
            ZonedDateTime.of(effectiveDate, effectiveTime, ZAGREB_ZONE).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun parseDatumTermin(root: Element): Long? {
        val datumTermin = root.firstChildElement("DatumTermin") ?: return null
        return parseDatumTerminEpochMs(
            rawDate = datumTermin.childText("Datum"),
            rawHour = datumTermin.childText("Termin")
        )
    }

    private fun parseXmlSafely(rawXml: String): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isXIncludeAware = false
            isExpandEntityReferences = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(StringReader(rawXml)))
    }

    private fun Element.firstChildElement(tagName: String): Element? {
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node.nodeName.equals(tagName, ignoreCase = true)) {
                return node as Element
            }
        }
        return null
    }

    private fun Element.childText(tagName: String): String? =
        firstChildElement(tagName)?.textContent

    private fun String.stripStationPressureMarker(): String =
        trim().removeSuffix("*").trim()

    private fun String.toDoubleOrNullNormalized(): Double? {
        val cleaned = trim()
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "--") return null
        return cleaned.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
