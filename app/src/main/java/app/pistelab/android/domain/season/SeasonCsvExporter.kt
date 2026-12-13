package app.pistelab.android.domain.season

import app.pistelab.android.domain.model.SkiSession
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-Kotlin RFC 4180 CSV exporter for ski seasons.
 *
 * Uses `Locale.US` decimal formatting and canonical SI / metric columns so spreadsheet apps
 * (Excel, Google Sheets, Numbers) parse every numeric field unambiguously regardless of device locale.
 */
object SeasonCsvExporter {

    private const val CRLF = "\r\n"
    private const val MPS_TO_KMH = 3.6
    private const val METERS_PER_KM = 1_000.0
    private const val MS_PER_MINUTE = 60_000.0

    val HEADERS: List<String> = listOf(
        "Date",
        "Resort",
        "Mode",
        "Runs",
        "Clean Distance (km)",
        "Clean Distance (m)",
        "Vertical Drop (m)",
        "Max Speed (km/h)",
        "Active Duration (min)",
        "Gear",
        "Snow Tag"
    )

    fun suggestedFileName(season: SkiSeasonKey?): String =
        if (season != null) {
            "pistelab_season_${season.startYear}_${season.endYear}.csv"
        } else {
            "pistelab_all_seasons.csv"
        }

    fun export(
        sessions: List<SkiSession>,
        gearNameById: Map<String, String> = emptyMap(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val sb = StringBuilder(256 + sessions.size * 96)
        appendRow(sb, HEADERS)

        val sorted = sessions
            .filter { !it.isRecording }
            .sortedBy { it.startTimeEpochMs }

        for (session in sorted) {
            val localDate = Instant.ofEpochMilli(session.startTimeEpochMs)
                .atZone(zoneId)
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)

            val resort = session.resortName?.trim().orEmpty()
            val mode = session.mode.dbValue
            val runs = session.runCount.coerceAtLeast(0).toString()
            val cleanDistMeters = session.skiDistanceMeters.coerceAtLeast(0.0)
            val cleanDistKm = String.format(Locale.US, "%.2f", cleanDistMeters / METERS_PER_KM)
            val cleanDistM = String.format(Locale.US, "%.0f", cleanDistMeters)
            val verticalDropM = String.format(Locale.US, "%.0f", session.totalDescentMeters.coerceAtLeast(0.0))
            val safeMaxSpeed = if (session.maxSpeedMps.isFinite()) session.maxSpeedMps.coerceAtLeast(0f) else 0f
            val maxSpeedKmh = String.format(Locale.US, "%.1f", safeMaxSpeed * MPS_TO_KMH)
            val activeDurationMin = String.format(
                Locale.US,
                "%.1f",
                session.skiDurationMs.coerceAtLeast(0L) / MS_PER_MINUTE
            )
            val gearName = session.gearId?.let { gearNameById[it] }.orEmpty()
            val snowTag = session.snowCondition?.dbValue.orEmpty()

            appendRow(
                sb,
                listOf(
                    localDate,
                    resort,
                    mode,
                    runs,
                    cleanDistKm,
                    cleanDistM,
                    verticalDropM,
                    maxSpeedKmh,
                    activeDurationMin,
                    gearName,
                    snowTag
                )
            )
        }

        return sb.toString()
    }

    /**
     * Escapes a single CSV field per RFC 4180: fields containing commas, double quotes, CR, or LF
     * are enclosed in double quotes with internal double quotes doubled (`""`).
     */
    fun escapeCsvField(raw: String): String {
        val needsQuoting = raw.any { ch ->
            ch == ',' || ch == '"' || ch == '\n' || ch == '\r'
        }
        if (!needsQuoting) return raw
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun appendRow(sb: StringBuilder, columns: List<String>) {
        columns.forEachIndexed { index, value ->
            if (index > 0) sb.append(',')
            sb.append(escapeCsvField(value))
        }
        sb.append(CRLF)
    }
}
