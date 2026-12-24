package app.pistelab.wear.data

import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Header metadata written on line 1 of a standalone Wear OS NDJSON session file.
 */
data class WearStandaloneSessionHeader(
    val version: Int = WearStandaloneSessionCodec.FORMAT_VERSION,
    val sessionId: String,
    val skiMode: String = WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val isNativeMslAltitude: Boolean = false,
    val watchModel: String = ""
)

/**
 * Single 1 Hz GPS + optional barometer / heart-rate fix recorded on a standalone Wear OS watch.
 * All physical quantities are strictly in SI units (`meters`, `m/s`, `degrees`, `hPa`).
 */
data class WearStandaloneTrackPoint(
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val hasSpeed: Boolean,
    val pressureHpa: Float? = null,
    val heartRateBpm: Int? = null
)

/**
 * Complete decoded standalone watch session (header + ordered track points).
 */
data class WearStandaloneSessionPayload(
    val header: WearStandaloneSessionHeader,
    val points: List<WearStandaloneTrackPoint>
)

/**
 * Acknowledgement sent from the phone back to the watch over `/pistelab/standalone_ack`
 * after processing a transferred standalone session.
 */
data class WearStandaloneAck(
    val sessionId: String,
    val status: String
) {
    companion object {
        const val STATUS_IMPORTED = "IMPORTED"
        const val STATUS_DUPLICATE = "DUPLICATE"
        const val STATUS_FAILED = "FAILED"

        val VALID_STATUSES: Set<String> = setOf(
            STATUS_IMPORTED,
            STATUS_DUPLICATE,
            STATUS_FAILED
        )
    }
}

/**
 * Pure-Kotlin, zero-dependency NDJSON + GZIP wire codec for standalone Wear OS watch sessions.
 *
 * Line 1 is compact JSON metadata:
 * `{"v":1,"sessionId":"...","skiMode":"ALPINE","startedAtEpochMs":...,"endedAtEpochMs":...,"isNativeMslAltitude":false,"watchModel":"..."}`
 *
 * Subsequent lines are compact CSV points:
 * `tsEpochMs,lat,lon,altM,accM,speedMps,bearingDeg,hasSpeed,pressureHpa,hrBpm`
 * with empty strings for nullable `pressureHpa` / `hrBpm`.
 *
 * Kept in strict lockstep with `app.pistelab.android.domain.wear.WearStandaloneSessionCodec`.
 */
object WearStandaloneSessionCodec {

    const val FORMAT_VERSION = 1
    const val DEFAULT_MAX_UNCOMPRESSED_BYTES = 25 * 1024 * 1024 // 25 MiB zip-bomb ceiling

    private const val KEY_VERSION = "v"
    private const val KEY_SESSION_ID = "sessionId"
    private const val KEY_SKI_MODE = "skiMode"
    private const val KEY_STARTED_AT_MS = "startedAtEpochMs"
    private const val KEY_ENDED_AT_MS = "endedAtEpochMs"
    private const val KEY_IS_NATIVE_MSL = "isNativeMslAltitude"
    private const val KEY_WATCH_MODEL = "watchModel"
    private const val KEY_STATUS = "status"

    private const val GZIP_READ_CHUNK_BYTES = 8 * 1024
    private const val MIN_VALID_PRESSURE_HPA = 250f
    private const val MAX_VALID_PRESSURE_HPA = 1_200f

    fun encodeHeaderLine(header: WearStandaloneSessionHeader): String {
        val safeSessionId = header.sessionId.trim()
        val safeMode = WearSyncCodec.sanitizeSkiMode(header.skiMode)
        val safeStarted = header.startedAtEpochMs.coerceAtLeast(0L)
        val safeEnded = header.endedAtEpochMs.coerceAtLeast(0L)
        val safeModel = header.watchModel.trim().take(64)
        return buildString(192) {
            append('{')
            append('"').append(KEY_VERSION).append("\":").append(FORMAT_VERSION)
            append(",\"").append(KEY_SESSION_ID).append("\":\"")
                .append(escapeJsonString(safeSessionId)).append('"')
            append(",\"").append(KEY_SKI_MODE).append("\":\"")
                .append(escapeJsonString(safeMode)).append('"')
            append(",\"").append(KEY_STARTED_AT_MS).append("\":").append(safeStarted)
            append(",\"").append(KEY_ENDED_AT_MS).append("\":").append(safeEnded)
            append(",\"").append(KEY_IS_NATIVE_MSL).append("\":").append(header.isNativeMslAltitude)
            append(",\"").append(KEY_WATCH_MODEL).append("\":\"")
                .append(escapeJsonString(safeModel)).append('"')
            append('}')
        }
    }

    fun decodeHeaderLine(line: String?): WearStandaloneSessionHeader? {
        if (line.isNullOrBlank()) return null
        val fields = MiniJsonParser(line).parseObject() ?: return null
        val version = fields[KEY_VERSION]?.asIntOrNull() ?: return null
        if (version != FORMAT_VERSION) return null

        val sessionId = fields[KEY_SESSION_ID]?.asStringOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val skiMode = WearSyncCodec.sanitizeSkiMode(fields[KEY_SKI_MODE]?.asStringOrNull())
        val startedAt = (fields[KEY_STARTED_AT_MS]?.asLongOrNull() ?: 0L).coerceAtLeast(0L)
        val endedAt = (fields[KEY_ENDED_AT_MS]?.asLongOrNull() ?: 0L).coerceAtLeast(0L)
        val isNativeMsl = fields[KEY_IS_NATIVE_MSL]?.asBooleanOrNull() ?: false
        val watchModel = fields[KEY_WATCH_MODEL]?.asStringOrNull()?.trim()?.take(64).orEmpty()

        return WearStandaloneSessionHeader(
            version = version,
            sessionId = sessionId,
            skiMode = skiMode,
            startedAtEpochMs = startedAt,
            endedAtEpochMs = endedAt,
            isNativeMslAltitude = isNativeMsl,
            watchModel = watchModel
        )
    }

    fun encodePointLine(point: WearStandaloneTrackPoint): String {
        val ts = point.timestampEpochMs.coerceAtLeast(0L)
        val lat = if (point.latitude.isFinite()) point.latitude.coerceIn(-90.0, 90.0) else 0.0
        val lon = if (point.longitude.isFinite()) point.longitude.coerceIn(-180.0, 180.0) else 0.0
        val alt = if (point.altitudeMeters.isFinite()) point.altitudeMeters else 0.0
        val acc = if (point.horizontalAccuracyMeters.isFinite() && point.horizontalAccuracyMeters >= 0f) {
            point.horizontalAccuracyMeters.toDouble()
        } else {
            0.0
        }
        val speed = if (point.speedMps.isFinite() && point.speedMps >= 0f) {
            point.speedMps.toDouble()
        } else {
            0.0
        }
        val bearing = if (point.bearingDeg.isFinite()) point.bearingDeg.toDouble() else 0.0
        val hasSpeedFlag = if (point.hasSpeed) '1' else '0'
        val validPressure = point.pressureHpa
            ?.takeIf { it.isFinite() && it in MIN_VALID_PRESSURE_HPA..MAX_VALID_PRESSURE_HPA }
        val validHr = point.heartRateBpm?.takeIf(WearSyncCodec::isValidHeartRateBpm)

        return buildString(80) {
            append(ts).append(',')
            appendFixed(lat, decimals = 6).append(',')
            appendFixed(lon, decimals = 6).append(',')
            appendFixed(alt, decimals = 2).append(',')
            appendFixed(acc, decimals = 2).append(',')
            appendFixed(speed, decimals = 3).append(',')
            appendFixed(bearing, decimals = 1).append(',')
            append(hasSpeedFlag).append(',')
            if (validPressure != null) {
                appendFixed(validPressure.toDouble(), decimals = 2)
            }
            append(',')
            if (validHr != null) {
                append(validHr)
            }
        }
    }

    fun decodePointLine(line: String?): WearStandaloneTrackPoint? {
        if (line.isNullOrBlank()) return null
        val parts = line.trim().split(',')
        if (parts.size < 8) return null

        val ts = parts[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
        val lat = parts[1].toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: return null
        val lon = parts[2].toDoubleOrNull()?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: return null
        val alt = parts[3].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val acc = parts[4].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: return null
        val speed = parts[5].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: return null
        val bearing = parts[6].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        val hasSpeed = when (parts[7].trim().lowercase(Locale.ROOT)) {
            "1", "true" -> true
            "0", "false" -> false
            else -> return null
        }

        val pressureRaw = parts.getOrNull(8)?.trim().orEmpty()
        val pressureHpa = if (pressureRaw.isEmpty()) {
            null
        } else {
            pressureRaw.toFloatOrNull()
                ?.takeIf { it.isFinite() && it in MIN_VALID_PRESSURE_HPA..MAX_VALID_PRESSURE_HPA }
        }

        val hrRaw = parts.getOrNull(9)?.trim().orEmpty()
        val hrBpm = if (hrRaw.isEmpty()) {
            null
        } else {
            hrRaw.toIntOrNull()?.takeIf(WearSyncCodec::isValidHeartRateBpm)
        }

        return WearStandaloneTrackPoint(
            timestampEpochMs = ts,
            latitude = lat,
            longitude = lon,
            altitudeMeters = alt,
            horizontalAccuracyMeters = acc,
            speedMps = speed,
            bearingDeg = bearing,
            hasSpeed = hasSpeed,
            pressureHpa = pressureHpa,
            heartRateBpm = hrBpm
        )
    }

    fun encodeNdjson(
        header: WearStandaloneSessionHeader,
        points: List<WearStandaloneTrackPoint>
    ): String = buildString(256 + points.size * 72) {
        append(encodeHeaderLine(header)).append('\n')
        for (point in points) {
            append(encodePointLine(point)).append('\n')
        }
    }

    fun encodeNdjson(payload: WearStandaloneSessionPayload): String =
        encodeNdjson(payload.header, payload.points)

    fun decodeNdjson(ndjson: String?): WearStandaloneSessionPayload? {
        if (ndjson.isNullOrBlank()) return null
        val reader = BufferedReader(StringReader(ndjson))
        var headerLine: String? = null
        while (true) {
            val raw = reader.readLine() ?: break
            if (raw.isNotBlank()) {
                headerLine = raw
                break
            }
        }
        val header = decodeHeaderLine(headerLine) ?: return null

        val points = ArrayList<WearStandaloneTrackPoint>()
        var malformedLineCount = 0
        while (true) {
            val raw = reader.readLine() ?: break
            if (raw.isBlank()) continue
            val parsed = decodePointLine(raw)
            if (parsed != null) {
                points.add(parsed)
            } else {
                malformedLineCount++
            }
        }

        if (points.isEmpty() && malformedLineCount > 0) {
            return null
        }

        return WearStandaloneSessionPayload(
            header = header,
            points = points
        )
    }

    fun gzipRawBytes(rawUtf8Bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(maxOf(256, rawUtf8Bytes.size / 3))
        GZIPOutputStream(out).use { gzip ->
            gzip.write(rawUtf8Bytes)
        }
        return out.toByteArray()
    }

    fun encodeToGzipBytes(
        header: WearStandaloneSessionHeader,
        points: List<WearStandaloneTrackPoint>
    ): ByteArray = gzipRawBytes(encodeNdjson(header, points).toByteArray(StandardCharsets.UTF_8))

    fun encodeToGzipBytes(payload: WearStandaloneSessionPayload): ByteArray =
        encodeToGzipBytes(payload.header, payload.points)

    /**
     * Decompresses a GZIP-encoded standalone session payload with a strict uncompressed size guard
     * ([maxUncompressedBytes], defaulting to 25 MiB) to prevent zip-bomb OOM attacks.
     *
     * Returns `null` if the input is empty, corrupted, exceeds [maxUncompressedBytes], or fails
     * header/payload validation.
     */
    fun decodeFromGzipBytes(
        bytes: ByteArray?,
        maxUncompressedBytes: Int = DEFAULT_MAX_UNCOMPRESSED_BYTES
    ): WearStandaloneSessionPayload? {
        if (bytes == null || bytes.isEmpty() || maxUncompressedBytes <= 0) return null

        val uncompressedBytes = runCatching {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(GZIP_READ_CHUNK_BYTES)
                var totalRead = 0
                while (true) {
                    val read = gzip.read(buffer)
                    if (read < 0) break
                    totalRead += read
                    if (totalRead > maxUncompressedBytes) {
                        return null
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return null

        val text = String(uncompressedBytes, StandardCharsets.UTF_8)
        return decodeNdjson(text)
    }

    fun encodeAck(ack: WearStandaloneAck): String? {
        val safeSessionId = ack.sessionId.trim()
        val safeStatus = ack.status.trim().uppercase(Locale.ROOT)
        if (safeSessionId.isEmpty() || safeStatus !in WearStandaloneAck.VALID_STATUSES) {
            return null
        }
        return buildString(96) {
            append("{\"")
            append(KEY_SESSION_ID).append("\":\"")
            append(escapeJsonString(safeSessionId)).append("\",\"")
            append(KEY_STATUS).append("\":\"")
            append(safeStatus).append("\"}")
        }
    }

    fun decodeAck(json: String?): WearStandaloneAck? {
        if (json.isNullOrBlank()) return null
        val fields = MiniJsonParser(json).parseObject() ?: return null
        val sessionId = fields[KEY_SESSION_ID]?.asStringOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val status = fields[KEY_STATUS]?.asStringOrNull()
            ?.trim()
            ?.uppercase(Locale.ROOT)
            ?.takeIf { it in WearStandaloneAck.VALID_STATUSES }
            ?: return null
        return WearStandaloneAck(
            sessionId = sessionId,
            status = status
        )
    }

    private val POW10 = longArrayOf(1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L)

    private fun StringBuilder.appendFixed(value: Double, decimals: Int): StringBuilder {
        val clean = if (!value.isFinite() || abs(value) < 1e-12) 0.0 else value
        if (decimals !in 1..6 || abs(clean) >= 1e9) {
            val formatted = String.format(Locale.US, "%.${decimals}f", clean)
            val trimmed = if (formatted.contains('.')) formatted.trimEnd('0').trimEnd('.') else formatted
            append(if (trimmed == "-0") "0" else trimmed)
            return this
        }
        val scale = POW10[decimals]
        val scaled = (abs(clean) * scale).roundToLong()
        if (scaled == 0L) {
            append('0')
            return this
        }
        if (clean < 0.0) {
            append('-')
        }
        append(scaled / scale)
        var frac = (scaled % scale).toInt()
        if (frac > 0) {
            append('.')
            var divisor = (scale / 10L).toInt()
            while (divisor > 0 && frac > 0) {
                append(('0'.code + (frac / divisor)).toChar())
                frac %= divisor
                divisor /= 10
            }
        }
        return this
    }

    private fun escapeJsonString(input: String): String {
        val sb = StringBuilder(input.length + 8)
        for (ch in input) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private sealed interface JsonVal {
        data class Str(val value: String) : JsonVal
        data class Bool(val value: Boolean) : JsonVal
        data class Num(val raw: String) : JsonVal
        data object Null : JsonVal
        data object Ignored : JsonVal

        fun asStringOrNull(): String? = (this as? Str)?.value
        fun asBooleanOrNull(): Boolean? = (this as? Bool)?.value
        fun asLongOrNull(): Long? = (this as? Num)?.raw?.let { raw ->
            raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
        }
        fun asIntOrNull(): Int? = (this as? Num)?.raw?.let { raw ->
            raw.toIntOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
        }
    }

    private class MiniJsonParser(private val text: String) {
        private var pos = 0

        fun parseObject(): Map<String, JsonVal>? {
            skipWhitespace()
            if (!consume('{')) return null
            val result = LinkedHashMap<String, JsonVal>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                skipWhitespace()
                return if (pos == text.length) result else null
            }
            while (true) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (!consume(':')) return null
                skipWhitespace()
                val value = parseValue() ?: return null
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWhitespace()
                        return if (pos == text.length) result else null
                    }
                    else -> return null
                }
            }
        }

        private fun parseValue(): JsonVal? {
            skipWhitespace()
            return when (peek()) {
                '"' -> parseString()?.let(JsonVal::Str)
                '{' -> if (skipCompound('{', '}')) JsonVal.Ignored else null
                '[' -> if (skipCompound('[', ']')) JsonVal.Ignored else null
                't' -> if (consumeLiteral("true")) JsonVal.Bool(true) else null
                'f' -> if (consumeLiteral("false")) JsonVal.Bool(false) else null
                'n' -> if (consumeLiteral("null")) JsonVal.Null else null
                '-', in '0'..'9' -> parseNumber()?.let(JsonVal::Num)
                else -> null
            }
        }

        private fun skipCompound(open: Char, close: Char): Boolean {
            if (!consume(open)) return false
            var depth = 1
            var inString = false
            var escaped = false
            while (pos < text.length && depth > 0) {
                val ch = text[pos++]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == '"') {
                        inString = false
                    }
                } else {
                    when (ch) {
                        '"' -> inString = true
                        open -> depth++
                        close -> depth--
                    }
                }
            }
            return depth == 0 && !inString
        }

        private fun parseString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) return null
                        val esc = text[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) return null
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseNumber(): String? {
            val start = pos
            if (peek() == '-') pos++
            var digits = 0
            while (pos < text.length && text[pos] in '0'..'9') {
                pos++
                digits++
            }
            if (digits == 0) return null
            if (peek() == '.') {
                pos++
                var fracDigits = 0
                while (pos < text.length && text[pos] in '0'..'9') {
                    pos++
                    fracDigits++
                }
                if (fracDigits == 0) return null
            }
            if (peek() == 'e' || peek() == 'E') {
                pos++
                if (peek() == '+' || peek() == '-') pos++
                var expDigits = 0
                while (pos < text.length && text[pos] in '0'..'9') {
                    pos++
                    expDigits++
                }
                if (expDigits == 0) return null
            }
            return text.substring(start, pos)
        }

        private fun consumeLiteral(literal: String): Boolean {
            if (text.regionMatches(pos, literal, 0, literal.length)) {
                pos += literal.length
                return true
            }
            return false
        }

        private fun consume(expected: Char): Boolean {
            if (pos < text.length && text[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        private fun peek(): Char = if (pos < text.length) text[pos] else '\u0000'

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) {
                pos++
            }
        }
    }
}
