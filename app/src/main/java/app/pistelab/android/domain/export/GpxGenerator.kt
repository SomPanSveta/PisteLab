package app.pistelab.android.domain.export

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPOutputStream

enum class GpxExportMode {
    FULL_DAY,
    SKIING_ONLY
}

data class GpxDocument(
    val fileName: String,
    val xmlContent: String,
    val exportedPointCount: Int,
    val exportedSegmentCount: Int
)

data class EncodedGpxPayload(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val isGzipCompressed: Boolean
) {
    val sizeBytes: Long
        get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncodedGpxPayload) return false
        return fileName == other.fileName &&
            mimeType == other.mimeType &&
            isGzipCompressed == other.isGzipCompressed &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + isGzipCompressed.hashCode()
        return result
    }
}

class GpxPayloadTooLargeException(
    val actualBytes: Int,
    val maxBytes: Int
) : IllegalStateException("GPX payload ($actualBytes bytes) exceeds Strava limit ($maxBytes bytes)")

/**
 * Pure Kotlin GPX 1.1 generator with zero Android framework dependencies.
 *
 * Emits standard `<gpx version="1.1" creator="PisteLab Android">` documents using barometrically
 * fused `<ele>` (`fusedAltitudeMeters`), ISO-8601 UTC `<metadata><time>` and `<trkpt><time>`,
 * Strava-compatible `<trk><name>`, `<trk><desc>`, and numeric `<trk><type>` (`2` = Alpine Ski,
 * `3` = Backcountry Ski), active non-destructive trim bounds, `<extensions>` segment & sensor
 * telemetry (`pistelab:segmentType`, `pistelab:runNumber`, `pistelab:speed`, `pistelab:accuracy`,
 * `pistelab:pressure`, plus Garmin TrackPointExtension v2 `<gpxtpx:hr>` and `<gpxtpx:speed>`),
 * and multi-`<trkseg>` segmentation in [GpxExportMode.SKIING_ONLY] so external map viewers never
 * draw straight lines across chairlifts.
 */
class GpxGenerator {

    fun generate(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        mode: GpxExportMode,
        zoneId: ZoneId = ZoneId.systemDefault(),
        trackDescription: String? = null
    ): GpxDocument {
        val sortedPoints = points.sortedBy { it.timestampEpochMs }
        val minBound = session.trimStartTimeMs ?: Long.MIN_VALUE
        val maxBound = session.trimEndTimeMs ?: Long.MAX_VALUE
        val trimmedPoints = if (minBound <= maxBound) {
            sortedPoints.filter { it.timestampEpochMs in minBound..maxBound }
        } else {
            emptyList()
        }

        val orderedSegments = segments.sortedBy { it.orderIndex }
        val segmentById = orderedSegments.associateBy { it.id }

        val rawTitle = session.resortName?.takeIf { it.isNotBlank() }
            ?: session.title.takeIf { it.isNotBlank() }
            ?: DEFAULT_TRACK_NAME
        val escapedTitle = escapeXml(rawTitle)

        val rawDescription = trackDescription?.trim()?.takeIf { it.isNotEmpty() }
            ?: buildFallbackTrackDescription(session)
        val escapedDescription = escapeXml(rawDescription)

        val metadataTimeEpochMs = session.trimStartTimeMs
            ?: trimmedPoints.firstOrNull()?.timestampEpochMs
            ?: session.startTimeEpochMs
        val metadataIsoUtc = Instant.ofEpochMilli(metadataTimeEpochMs).toString()

        val trackSegmentsToWrite: List<List<Pair<TrackPoint, SessionSegment?>>> = when (mode) {
            GpxExportMode.FULL_DAY -> {
                if (trimmedPoints.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        trimmedPoints.map { point ->
                            point to resolveSegmentForPoint(point, segmentById, orderedSegments)
                        }
                    )
                }
            }

            GpxExportMode.SKIING_ONLY -> {
                val validSkiRuns = orderedSegments.filter { seg ->
                    (seg.type == SegmentType.SKIING && seg.runNumber != null) ||
                        (session.mode.isContinuousEndurance && seg.type == SegmentType.SKINNING)
                }
                validSkiRuns.mapNotNull { runSegment ->
                    val runPoints = trimmedPoints.filter { point ->
                        belongsToSegment(point, runSegment, segmentById)
                    }
                    if (runPoints.isEmpty()) {
                        null
                    } else {
                        runPoints.map { point -> point to runSegment }
                    }
                }
            }
        }

        val exportedPointCount = trackSegmentsToWrite.sumOf { it.size }
        val sb = StringBuilder(384 + exportedPointCount * 320)

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"")
            .append(CREATOR_ATTR)
            .append("\" xmlns=\"http://www.topografix.com/GPX/1/1\"")
            .append(" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"")
            .append(" xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v2\"")
            .append(" xmlns:pistelab=\"https://pistelab.app/gpx/1\"")
            .append(" xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd")
            .append(" http://www.garmin.com/xmlschemas/TrackPointExtension/v2 http://www.garmin.com/xmlschemas/TrackPointExtensionv2.xsd\">\n")

        sb.append("  <metadata>\n")
        sb.append("    <name>").append(escapedTitle).append("</name>\n")
        sb.append("    <time>").append(metadataIsoUtc).append("</time>\n")
        sb.append("  </metadata>\n")

        // Strava GPX parser recognizes numeric <type>2</type> (Alpine Ski), <type>3</type>
        // (Backcountry Ski), and named winter types (Snowboard, NordicSki, Snowshoe).
        // Per GPX 1.1 trkType XSD sequence: <name>, <desc>, <type>, <extensions>, <trkseg>.
        // <pistelab:mode> guarantees lossless round-trip across all 6 disciplines (incl. TELEMARK).
        val stravaGpxTypeCode = stravaGpxTypeFor(session.mode)
        sb.append("  <trk>\n")
        sb.append("    <name>").append(escapedTitle).append("</name>\n")
        sb.append("    <desc>").append(escapedDescription).append("</desc>\n")
        sb.append("    <type>").append(escapeXml(stravaGpxTypeCode)).append("</type>\n")
        sb.append("    <extensions>\n")
        sb.append("      <pistelab:mode>").append(escapeXml(session.mode.dbValue)).append("</pistelab:mode>\n")
        sb.append("    </extensions>\n")

        for (segmentPoints in trackSegmentsToWrite) {
            sb.append("    <trkseg>\n")
            for ((point, resolvedSegment) in segmentPoints) {
                appendTrackPoint(sb, point, resolvedSegment)
            }
            sb.append("    </trkseg>\n")
        }

        sb.append("  </trk>\n")
        sb.append("</gpx>\n")

        return GpxDocument(
            fileName = buildFileName(session = session, mode = mode, zoneId = zoneId),
            xmlContent = sb.toString(),
            exportedPointCount = exportedPointCount,
            exportedSegmentCount = trackSegmentsToWrite.size
        )
    }

    /**
     * Validates UTF-8 GPX byte size against Strava's 25 MB upload limit ([STRAVA_MAX_UPLOAD_BYTES])
     * and transparently GZIP-compresses into `.gpx.gz` (officially accepted by Strava web & API upload)
     * whenever the uncompressed XML exceeds [maxUncompressedBytes].
     */
    fun encodePayloadForStrava(
        document: GpxDocument,
        preferredFileName: String = document.fileName,
        maxUncompressedBytes: Int = STRAVA_MAX_UPLOAD_BYTES,
        maxCompressedBytes: Int = STRAVA_MAX_UPLOAD_BYTES
    ): EncodedGpxPayload {
        val cleanBaseName = preferredFileName.trim().ifEmpty { document.fileName }
        val utf8Bytes = document.xmlContent.toByteArray(Charsets.UTF_8)
        if (utf8Bytes.size <= maxUncompressedBytes) {
            return EncodedGpxPayload(
                fileName = cleanBaseName,
                mimeType = MIME_TYPE_GPX,
                bytes = utf8Bytes,
                isGzipCompressed = false
            )
        }

        val compressedBytes = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip ->
                gzip.write(utf8Bytes)
            }
            baos.toByteArray()
        }
        if (compressedBytes.size > maxCompressedBytes) {
            throw GpxPayloadTooLargeException(
                actualBytes = compressedBytes.size,
                maxBytes = maxCompressedBytes
            )
        }

        val gzName = if (cleanBaseName.endsWith(".gz", ignoreCase = true)) {
            cleanBaseName
        } else {
            "$cleanBaseName.gz"
        }
        return EncodedGpxPayload(
            fileName = gzName,
            mimeType = MIME_TYPE_GZIP,
            bytes = compressedBytes,
            isGzipCompressed = true
        )
    }

    fun buildFileName(
        session: SkiSession,
        mode: GpxExportMode,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val effectiveStartMs = session.trimStartTimeMs ?: session.startTimeEpochMs
        val localDate = Instant.ofEpochMilli(effectiveStartMs)
            .atZone(zoneId)
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        val suffix = modeSuffix(mode)
        return "pistelab_${localDate}_$suffix.gpx"
    }

    /**
     * Builds an unmistakable public Downloads filename (`PisteLab_YYYY-MM-DD_HHmm_runs.gpx` or
     * `_full.gpx`) so the file sorts cleanly and is immediately recognizable at the top of Android's
     * system file picker during Strava Web Upload.
     */
    fun buildPublicDownloadsFileName(
        session: SkiSession,
        mode: GpxExportMode,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val effectiveStartMs = session.trimStartTimeMs ?: session.startTimeEpochMs
        val timestampStamp = Instant.ofEpochMilli(effectiveStartMs)
            .atZone(zoneId)
            .format(PUBLIC_FILENAME_TIMESTAMP_FORMATTER)
        val suffix = modeSuffix(mode)
        return "PisteLab_${timestampStamp}_$suffix.gpx"
    }

    private fun modeSuffix(mode: GpxExportMode): String = when (mode) {
        GpxExportMode.FULL_DAY -> "full"
        GpxExportMode.SKIING_ONLY -> "runs"
    }

    private fun buildFallbackTrackDescription(session: SkiSession): String {
        val skiKm = String.format(Locale.US, "%.2f km", session.skiDistanceMeters / 1_000.0)
        val dropM = String.format(Locale.US, "%.0f m", session.totalDescentMeters)
        val maxKmh = String.format(Locale.US, "%.1f km/h", session.maxSpeedMps * 3.6f)
        return "Runs: ${session.runCount} | Ski: $skiKm | Drop: $dropM | Max: $maxKmh | Recorded with PisteLab"
    }

    private fun appendTrackPoint(
        sb: StringBuilder,
        point: TrackPoint,
        resolvedSegment: SessionSegment?
    ) {
        val latFormatted = String.format(Locale.US, "%.7f", point.latitude)
        val lonFormatted = String.format(Locale.US, "%.7f", point.longitude)
        val eleFormatted = String.format(Locale.US, "%.1f", point.fusedAltitudeMeters)
        val timeIsoUtc = Instant.ofEpochMilli(point.timestampEpochMs).toString()
        val effectiveType = resolvedSegment?.type?.dbValue ?: point.rawState.dbValue
        val runNumber = resolvedSegment?.takeIf { it.type == SegmentType.SKIING }?.runNumber

        sb.append("      <trkpt lat=\"")
            .append(latFormatted)
            .append("\" lon=\"")
            .append(lonFormatted)
            .append("\">\n")
        sb.append("        <ele>").append(eleFormatted).append("</ele>\n")
        sb.append("        <time>").append(timeIsoUtc).append("</time>\n")
        sb.append("        <extensions>\n")
        sb.append("          <pistelab:segmentType>")
            .append(escapeXml(effectiveType))
            .append("</pistelab:segmentType>\n")
        if (runNumber != null) {
            sb.append("          <pistelab:runNumber>")
                .append(runNumber)
                .append("</pistelab:runNumber>\n")
        }
        val validSpeedMps = point.speedMps.takeIf { it.isFinite() && it >= 0f }
        if (validSpeedMps != null) {
            sb.append("          <pistelab:speed>")
                .append(String.format(Locale.US, "%.2f", validSpeedMps))
                .append("</pistelab:speed>\n")
        }
        val validAccuracyM = point.horizontalAccuracyMeters.takeIf { it.isFinite() && it > 0f }
        if (validAccuracyM != null) {
            sb.append("          <pistelab:accuracy>")
                .append(String.format(Locale.US, "%.1f", validAccuracyM))
                .append("</pistelab:accuracy>\n")
        }
        val validPressureHpa = point.pressureHpa?.takeIf { it.isFinite() && it in 300f..1100f }
        if (validPressureHpa != null) {
            sb.append("          <pistelab:pressure>")
                .append(String.format(Locale.US, "%.2f", validPressureHpa))
                .append("</pistelab:pressure>\n")
        }
        val hr = point.heartRateBpm?.takeIf { it > 0 }
        if (hr != null || validSpeedMps != null) {
            sb.append("          <gpxtpx:TrackPointExtension>\n")
            if (hr != null) {
                sb.append("            <gpxtpx:hr>").append(hr).append("</gpxtpx:hr>\n")
            }
            if (validSpeedMps != null) {
                sb.append("            <gpxtpx:speed>")
                    .append(String.format(Locale.US, "%.2f", validSpeedMps))
                    .append("</gpxtpx:speed>\n")
            }
            sb.append("          </gpxtpx:TrackPointExtension>\n")
        }
        sb.append("        </extensions>\n")
        sb.append("      </trkpt>\n")
    }

    private fun resolveSegmentForPoint(
        point: TrackPoint,
        segmentById: Map<String, SessionSegment>,
        orderedSegments: List<SessionSegment>
    ): SessionSegment? {
        val explicitId = point.segmentId
        if (explicitId != null) {
            segmentById[explicitId]?.let { return it }
        }
        return orderedSegments.firstOrNull { seg ->
            point.timestampEpochMs in seg.startTimeEpochMs..seg.endTimeEpochMs
        }
    }

    private fun belongsToSegment(
        point: TrackPoint,
        targetSegment: SessionSegment,
        segmentById: Map<String, SessionSegment>
    ): Boolean {
        val explicitId = point.segmentId
        if (explicitId != null && segmentById.containsKey(explicitId)) {
            return explicitId == targetSegment.id
        }
        return point.timestampEpochMs in targetSegment.startTimeEpochMs..targetSegment.endTimeEpochMs
    }

    companion object {
        const val CREATOR_ATTR = "PisteLab Android"
        const val STRAVA_GPX_TYPE_ALPINE_SKI = "2"
        const val STRAVA_GPX_TYPE_BACKCOUNTRY_SKI = "3"
        const val STRAVA_GPX_TYPE_SNOWBOARD = "Snowboard"
        const val STRAVA_GPX_TYPE_NORDIC_SKI = "NordicSki"
        const val STRAVA_GPX_TYPE_SNOWSHOE = "Snowshoe"
        const val STRAVA_MAX_UPLOAD_BYTES: Int = 25 * 1024 * 1024
        const val MIME_TYPE_GPX = "application/gpx+xml"
        const val MIME_TYPE_GZIP = "application/gzip"
        private const val DEFAULT_TRACK_NAME = "PisteLab Ski Day"
        private val PUBLIC_FILENAME_TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm", Locale.US)

        fun stravaGpxTypeFor(mode: SkiMode): String = when (mode) {
            SkiMode.ALPINE -> STRAVA_GPX_TYPE_ALPINE_SKI
            SkiMode.SNOWBOARD -> STRAVA_GPX_TYPE_SNOWBOARD
            SkiMode.TELEMARK -> STRAVA_GPX_TYPE_ALPINE_SKI
            SkiMode.SKITOUR -> STRAVA_GPX_TYPE_BACKCOUNTRY_SKI
            SkiMode.CROSS_COUNTRY -> STRAVA_GPX_TYPE_NORDIC_SKI
            SkiMode.SNOWSHOE -> STRAVA_GPX_TYPE_SNOWSHOE
        }

        fun escapeXml(raw: String): String {
            if (raw.isEmpty()) return ""
            val out = StringBuilder(raw.length + 16)
            var i = 0
            while (i < raw.length) {
                val cp = Character.codePointAt(raw, i)
                val charCount = Character.charCount(cp)
                when (cp) {
                    '&'.code -> out.append("&amp;")
                    '<'.code -> out.append("&lt;")
                    '>'.code -> out.append("&gt;")
                    '"'.code -> out.append("&quot;")
                    '\''.code -> out.append("&apos;")
                    else -> {
                        val isValidXml10Char = cp == 0x09 ||
                            cp == 0x0A ||
                            cp == 0x0D ||
                            cp in 0x20..0xD7FF ||
                            cp in 0xE000..0xFFFD ||
                            cp in 0x10000..0x10FFFF
                        if (isValidXml10Char) {
                            out.appendCodePoint(cp)
                        }
                    }
                }
                i += charCount
            }
            return out.toString()
        }
    }
}
