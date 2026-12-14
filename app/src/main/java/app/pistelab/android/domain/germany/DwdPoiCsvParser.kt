package app.pistelab.android.domain.germany

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-Kotlin parser for official Deutscher Wetterdienst (DWD) Open Data POI CSV observations
 * (`https://opendata.dwd.de/weather/weather_reports/poi/{wmoId}-BEOB.csv`).
 *
 * Handles DWD's `;`-delimited 3-row header layout (English parameter descriptions, units, German
 * headers), German decimal commas (`-1,8`), `---` missing sentinels, UTC `dd.MM.yy;HH:mm`
 * timestamps, and SI unit conversions (`km/h -> m/s`, `cm -> m`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
object DwdPoiCsvParser {

    private const val KMH_TO_MPS_DIVISOR = 3.6f
    private const val CM_TO_METERS_DIVISOR = 100f
    private const val METEO_FALLBACK_ROWS = 3
    private const val SNOW_FALLBACK_ROWS = 12

    private val DATE_FMT_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yy", Locale.ROOT)
    private val DATE_FMT_LONG: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    private data class ColumnMap(
        val dateIdx: Int,
        val timeIdx: Int,
        val tempIdx: Int,
        val dewPointIdx: Int,
        val windSpeedIdx: Int,
        val windGustIdx: Int,
        val windDirIdx: Int,
        val pressureIdx: Int,
        val humidityIdx: Int,
        val cloudCoverIdx: Int,
        val visibilityIdx: Int,
        val snowDepthIdx: Int,
        val newSnowIdx: Int
    )

    private data class ParsedRow(
        val observedAtEpochMs: Long,
        val cols: List<String>
    )

    /**
     * Parses a DWD Open Data POI `-BEOB.csv` payload into a [GermanyStationReading] in SI units.
     */
    fun parsePoiCsv(
        csvPayload: String,
        spec: DwdStationSpec
    ): Result<GermanyStationReading> {
        val lines = csvPayload
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.size < 2) {
            return Result.failure(IllegalArgumentException("DWD POI CSV has insufficient rows for ${spec.wmoId}"))
        }

        val headerRowIndex = findGermanHeaderRowIndex(lines)
        if (headerRowIndex < 0 || headerRowIndex + 1 >= lines.size) {
            return Result.failure(IllegalArgumentException("Missing header or data rows in DWD POI CSV for ${spec.wmoId}"))
        }

        val englishHeaders = if (headerRowIndex >= 2) {
            lines[headerRowIndex - 2].split(';').map { it.trim().lowercase(Locale.ROOT) }
        } else {
            emptyList()
        }
        val germanHeaders = lines[headerRowIndex].split(';').map { it.trim().lowercase(Locale.ROOT) }
        val columns = buildColumnMap(germanHeaders, englishHeaders)

        val parsedRows = ArrayList<ParsedRow>(lines.size - headerRowIndex - 1)
        for (i in (headerRowIndex + 1) until lines.size) {
            val cols = lines[i].split(';')
            val tsMs = parseUtcTimestamp(
                dateRaw = cols.getOrNull(columns.dateIdx),
                timeRaw = cols.getOrNull(columns.timeIdx)
            ) ?: continue
            parsedRows.add(ParsedRow(observedAtEpochMs = tsMs, cols = cols))
        }

        if (parsedRows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid observation rows in DWD POI CSV for ${spec.wmoId}"))
        }

        // Ensure newest observation first regardless of upstream ordering
        parsedRows.sortByDescending { it.observedAtEpochMs }

        val latestTs = parsedRows.first().observedAtEpochMs

        val tempC = firstValidFloat(parsedRows, columns.tempIdx, METEO_FALLBACK_ROWS)
        val dewPointC = firstValidFloat(parsedRows, columns.dewPointIdx, METEO_FALLBACK_ROWS)
        val windSpeedMps = firstValidFloat(parsedRows, columns.windSpeedIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it >= 0f }
            ?.let { it / KMH_TO_MPS_DIVISOR }
        val windGustMps = firstValidFloat(parsedRows, columns.windGustIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it >= 0f }
            ?.let { it / KMH_TO_MPS_DIVISOR }
        val windDirDeg = firstValidFloat(parsedRows, columns.windDirIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it in 0f..360f }
        val pressureHpa = firstValidFloat(parsedRows, columns.pressureIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it in 500f..1100f }
        val humidityPct = firstValidFloat(parsedRows, columns.humidityIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it in 0f..100f }
            ?.toInt()
        val cloudCoverPct = firstValidFloat(parsedRows, columns.cloudCoverIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it in 0f..100f }
            ?.toInt()
        val visibilityKm = firstValidFloat(parsedRows, columns.visibilityIdx, METEO_FALLBACK_ROWS)
            ?.takeIf { it >= 0f }
        val snowDepthMeters = firstValidFloat(parsedRows, columns.snowDepthIdx, SNOW_FALLBACK_ROWS)
            ?.takeIf { it >= 0f }
            ?.let { it / CM_TO_METERS_DIVISOR }
        val newSnow24hMeters = firstValidFloat(parsedRows, columns.newSnowIdx, SNOW_FALLBACK_ROWS)
            ?.takeIf { it >= 0f }
            ?.let { it / CM_TO_METERS_DIVISOR }

        val hasAnyMetric = tempC != null ||
            windSpeedMps != null ||
            windGustMps != null ||
            snowDepthMeters != null ||
            humidityPct != null ||
            pressureHpa != null

        if (!hasAnyMetric) {
            return Result.failure(IllegalArgumentException("DWD POI CSV contained no usable telemetry for ${spec.wmoId}"))
        }

        return Result.success(
            GermanyStationReading(
                stationId = "dwd_${spec.wmoId}",
                stationName = spec.name,
                elevationMeters = spec.elevationMeters,
                latitude = spec.latitude,
                longitude = spec.longitude,
                observedAtEpochMs = latestTs,
                source = GermanyWeatherSource.DWD_OPEN_DATA,
                temperatureC = tempC,
                dewPointC = dewPointC,
                windSpeedMps = windSpeedMps,
                windGustMps = windGustMps,
                windDirectionDeg = windDirDeg,
                pressureHpa = pressureHpa,
                humidityPct = humidityPct,
                cloudCoverPct = cloudCoverPct,
                visibilityKm = visibilityKm,
                snowDepthMeters = snowDepthMeters,
                newSnow24hMeters = newSnow24hMeters
            )
        )
    }

    private fun findGermanHeaderRowIndex(lines: List<String>): Int {
        val searchLimit = minOf(lines.size, 6)
        for (i in 0 until searchLimit) {
            val lower = lines[i].lowercase(Locale.ROOT)
            if (lower.startsWith("datum;") || lower.contains(";uhrzeit")) {
                return i
            }
        }
        return -1
    }

    private fun buildColumnMap(
        germanHeaders: List<String>,
        englishHeaders: List<String>
    ): ColumnMap {
        fun findIndex(germanMatches: List<String>, englishMatches: List<String>): Int {
            for (target in germanMatches) {
                val idx = germanHeaders.indexOfFirst { it == target }
                if (idx >= 0) return idx
            }
            for (target in englishMatches) {
                val idx = englishHeaders.indexOfFirst { it == target }
                if (idx >= 0) return idx
            }
            for (target in germanMatches) {
                val idx = germanHeaders.indexOfFirst { it.contains(target) }
                if (idx >= 0) return idx
            }
            return -1
        }

        val dateIdx = findIndex(listOf("datum"), emptyList()).let { if (it >= 0) it else 0 }
        val timeIdx = findIndex(listOf("uhrzeit (utc)", "uhrzeit"), emptyList()).let { if (it >= 0) it else 1 }

        return ColumnMap(
            dateIdx = dateIdx,
            timeIdx = timeIdx,
            tempIdx = findIndex(
                listOf("temperatur (2m)"),
                listOf("dry_bulb_temperature_at_2_meter_above_ground")
            ),
            dewPointIdx = findIndex(
                listOf("taupunkttemperatur (2m)"),
                listOf("dew_point_temperature_at_2_meter_above_ground")
            ),
            windSpeedIdx = findIndex(
                listOf("windgeschwindigkeit"),
                listOf("mean_wind_speed_during last_10_min_at_10_meters_above_ground")
            ),
            windGustIdx = findIndex(
                listOf("windboen (letzte stunde)"),
                listOf("maximum_wind_speed_last_hour")
            ),
            windDirIdx = findIndex(
                listOf("windrichtung"),
                listOf("mean_wind_direction_during_last_10 min_at_10_meters_above_ground")
            ),
            pressureIdx = findIndex(
                listOf("druck (auf meereshoehe)"),
                listOf("pressure_reduced_to_mean_sea_level")
            ),
            humidityIdx = findIndex(
                listOf("relative feuchte"),
                listOf("relative_humidity")
            ),
            cloudCoverIdx = findIndex(
                listOf("wolkenbedeckung"),
                listOf("cloud_cover_total")
            ),
            visibilityIdx = findIndex(
                listOf("sichtweite"),
                listOf("horizontal_visibility")
            ),
            snowDepthIdx = findIndex(
                listOf("schneehoehe"),
                listOf("total_snow_depth")
            ),
            newSnowIdx = findIndex(
                listOf("neuschneehoehe"),
                listOf("depth_of_new_snow")
            )
        )
    }

    private fun firstValidFloat(
        rows: List<ParsedRow>,
        colIndex: Int,
        maxRows: Int
    ): Float? {
        if (colIndex < 0) return null
        val limit = minOf(rows.size, maxRows)
        for (i in 0 until limit) {
            val parsed = parseGermanFloat(rows[i].cols.getOrNull(colIndex))
            if (parsed != null) return parsed
        }
        return null
    }

    internal fun parseGermanFloat(raw: String?): Float? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed == "---" || trimmed == "-" || trimmed.equals("nan", ignoreCase = true)) {
            return null
        }
        val value = trimmed.replace(',', '.').toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    internal fun parseUtcTimestamp(dateRaw: String?, timeRaw: String?): Long? {
        val dateStr = dateRaw?.trim() ?: return null
        val timeStr = timeRaw?.trim() ?: return null
        if (dateStr.isEmpty() || timeStr.isEmpty()) return null
        val date = runCatching {
            if (dateStr.length == 10) {
                LocalDate.parse(dateStr, DATE_FMT_LONG)
            } else {
                LocalDate.parse(dateStr, DATE_FMT_SHORT)
            }
        }.getOrNull() ?: return null
        val time = runCatching { LocalTime.parse(timeStr, TIME_FMT) }.getOrNull() ?: return null
        return LocalDateTime.of(date, time).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
}
