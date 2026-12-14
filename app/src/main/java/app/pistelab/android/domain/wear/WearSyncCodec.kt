package app.pistelab.android.domain.wear

import java.util.Locale

/**
 * Pure-domain snapshot of live ski telemetry synced from the phone app to the Wear OS companion.
 *
 * All physical quantities remain in canonical SI units (`m`, `m/s`); the companion converts them
 * for display using [unitSystem] (`"METRIC"` or `"IMPERIAL"`).
 */
data class WearLiveTelemetrySnapshot(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val activityState: String = STATE_IDLE,
    val currentSpeedMs: Double = 0.0,
    val maxSpeedMs: Double = 0.0,
    val verticalDropM: Double = 0.0,
    val cleanDistanceM: Double = 0.0,
    val runsCount: Int = 0,
    val altitudeM: Double = 0.0,
    val heartRateBpm: Int? = null,
    val currentPisteLabel: String? = null,
    val unitSystem: String = UNIT_METRIC,
    val updatedAtEpochMs: Long = 0L,
    val skiMode: String = DEFAULT_SKI_MODE,
    val safetyAlertText: String? = null,
    val safetyAlertCritical: Boolean = false
) {
    companion object {
        const val STATE_SKIING = "SKIING"
        const val STATE_LIFT = "LIFT"
        const val STATE_QUEUE = "QUEUE"
        const val STATE_IDLE = "IDLE"
        const val STATE_SKINNING = "SKINNING"

        const val UNIT_METRIC = "METRIC"
        const val UNIT_IMPERIAL = "IMPERIAL"

        const val DEFAULT_SKI_MODE = "ALPINE"

        val SUPPORTED_SKI_MODES: List<String> = listOf(
            "ALPINE",
            "SNOWBOARD",
            "TELEMARK",
            "SKITOUR",
            "CROSS_COUNTRY",
            "SNOWSHOE"
        )

        val VALID_ACTIVITY_STATES: Set<String> = setOf(
            STATE_SKIING,
            STATE_LIFT,
            STATE_QUEUE,
            STATE_IDLE,
            STATE_SKINNING
        )
    }
}

/**
 * Remote control commands sent from the Wear OS companion watch to the phone app.
 */
enum class WearControlCommand {
    START,
    PAUSE,
    RESUME,
    STOP,
    REQUEST_SYNC
}

/**
 * Live heart-rate sample streamed from the Wear OS watch optical sensor to the phone app.
 */
data class WearHeartRateSample(
    val bpm: Int,
    val timestampEpochMs: Long
)

/**
 * Pure-Kotlin, zero-dependency, deterministic compact JSON codec for Wear OS Data Layer sync.
 *
 * Designed to run with zero `android.*` imports and zero reflection so both `:app` and `:wear`
 * serialize identical payloads and safely handle missing, null, or unknown fields across versions.
 */
object WearSyncCodec {

    const val PATH_LIVE_STATE = "/pistelab/live_state"
    const val PATH_COMMAND = "/pistelab/cmd"
    const val PATH_HEART_RATE = "/pistelab/hr"
    const val PATH_STANDALONE_SESSION_PREFIX = "/pistelab/standalone_session/"
    const val PATH_STANDALONE_ACK = "/pistelab/standalone_ack"
    const val DATA_KEY_PAYLOAD = "payload"
    const val DATA_KEY_UPDATED_AT = "updatedAtEpochMs"
    const val DATA_KEY_TRACK_ASSET = "track_gzip"
    const val DATA_KEY_SESSION_ID = "session_id"

    const val MIN_VALID_HR_BPM = 30
    const val MAX_VALID_HR_BPM = 240

    private const val KEY_IS_RECORDING = "isRecording"
    private const val KEY_IS_PAUSED = "isPaused"
    private const val KEY_ACTIVITY_STATE = "activityState"
    private const val KEY_CURRENT_SPEED_MS = "currentSpeedMs"
    private const val KEY_MAX_SPEED_MS = "maxSpeedMs"
    private const val KEY_VERTICAL_DROP_M = "verticalDropM"
    private const val KEY_CLEAN_DISTANCE_M = "cleanDistanceM"
    private const val KEY_RUNS_COUNT = "runsCount"
    private const val KEY_ALTITUDE_M = "altitudeM"
    private const val KEY_HEART_RATE_BPM = "heartRateBpm"
    private const val KEY_CURRENT_PISTE_LABEL = "currentPisteLabel"
    private const val KEY_UNIT_SYSTEM = "unitSystem"
    private const val KEY_UPDATED_AT_MS = "updatedAtEpochMs"
    private const val KEY_SKI_MODE = "skiMode"
    private const val KEY_SAFETY_ALERT_TEXT = "safetyAlertText"
    private const val KEY_SAFETY_ALERT_CRITICAL = "safetyAlertCritical"

    private const val KEY_COMMAND = "cmd"
    private const val KEY_BPM = "bpm"
    private const val KEY_TIMESTAMP_MS = "timestampEpochMs"

    private val SKI_MODE_REGEX = Regex("^[A-Z0-9_]{1,24}$")

    fun standaloneSessionPath(sessionId: String): String =
        "$PATH_STANDALONE_SESSION_PREFIX${sessionId.trim()}"

    fun isValidHeartRateBpm(bpm: Int): Boolean = bpm in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM

    fun sanitizeSkiMode(raw: String?): String {
        val normalized = raw?.trim()?.uppercase(Locale.ROOT) ?: return WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE
        return if (SKI_MODE_REGEX.matches(normalized)) {
            normalized
        } else {
            WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE
        }
    }

    fun sanitizeActivityState(raw: String?): String {
        val normalized = raw?.trim()?.uppercase(Locale.ROOT)
        return if (normalized in WearLiveTelemetrySnapshot.VALID_ACTIVITY_STATES) {
            normalized!!
        } else {
            WearLiveTelemetrySnapshot.STATE_IDLE
        }
    }

    fun sanitizeUnitSystem(raw: String?): String {
        return if (raw?.trim()?.equals(WearLiveTelemetrySnapshot.UNIT_IMPERIAL, ignoreCase = true) == true) {
            WearLiveTelemetrySnapshot.UNIT_IMPERIAL
        } else {
            WearLiveTelemetrySnapshot.UNIT_METRIC
        }
    }

    fun encodeSnapshot(snapshot: WearLiveTelemetrySnapshot): String {
        val safeHr = snapshot.heartRateBpm?.takeIf(::isValidHeartRateBpm)
        val safePiste = snapshot.currentPisteLabel?.trim()?.takeIf { it.isNotEmpty() }
        val safeAlertText = snapshot.safetyAlertText?.trim()?.takeIf { it.isNotEmpty() }
        return buildString(256) {
            append('{')
            append('"').append(KEY_IS_RECORDING).append("\":").append(snapshot.isRecording)
            append(",\"").append(KEY_IS_PAUSED).append("\":").append(snapshot.isPaused)
            append(",\"").append(KEY_ACTIVITY_STATE).append("\":\"")
                .append(escapeJsonString(sanitizeActivityState(snapshot.activityState))).append('"')
            append(",\"").append(KEY_CURRENT_SPEED_MS).append("\":")
                .append(formatCompactDouble(sanitizeNonNegativeDouble(snapshot.currentSpeedMs)))
            append(",\"").append(KEY_MAX_SPEED_MS).append("\":")
                .append(formatCompactDouble(sanitizeNonNegativeDouble(snapshot.maxSpeedMs)))
            append(",\"").append(KEY_VERTICAL_DROP_M).append("\":")
                .append(formatCompactDouble(sanitizeNonNegativeDouble(snapshot.verticalDropM)))
            append(",\"").append(KEY_CLEAN_DISTANCE_M).append("\":")
                .append(formatCompactDouble(sanitizeNonNegativeDouble(snapshot.cleanDistanceM)))
            append(",\"").append(KEY_RUNS_COUNT).append("\":").append(snapshot.runsCount.coerceAtLeast(0))
            append(",\"").append(KEY_ALTITUDE_M).append("\":")
                .append(formatCompactDouble(sanitizeFiniteDouble(snapshot.altitudeM)))
            if (safeHr != null) {
                append(",\"").append(KEY_HEART_RATE_BPM).append("\":").append(safeHr)
            }
            if (safePiste != null) {
                append(",\"").append(KEY_CURRENT_PISTE_LABEL).append("\":\"")
                    .append(escapeJsonString(safePiste)).append('"')
            }
            append(",\"").append(KEY_UNIT_SYSTEM).append("\":\"")
                .append(sanitizeUnitSystem(snapshot.unitSystem)).append('"')
            append(",\"").append(KEY_UPDATED_AT_MS).append("\":")
                .append(snapshot.updatedAtEpochMs.coerceAtLeast(0L))
            append(",\"").append(KEY_SKI_MODE).append("\":\"")
                .append(escapeJsonString(sanitizeSkiMode(snapshot.skiMode))).append('"')
            if (safeAlertText != null) {
                append(",\"").append(KEY_SAFETY_ALERT_TEXT).append("\":\"")
                    .append(escapeJsonString(safeAlertText)).append('"')
            }
            if (snapshot.safetyAlertCritical) {
                append(",\"").append(KEY_SAFETY_ALERT_CRITICAL).append("\":true")
            }
            append('}')
        }
    }

    fun decodeSnapshot(json: String?): WearLiveTelemetrySnapshot? {
        if (json.isNullOrBlank()) return null
        val fields = parseFlatJsonObject(json) ?: return null
        val hrRaw = fields[KEY_HEART_RATE_BPM]?.asIntOrNull()
        val pisteRaw = fields[KEY_CURRENT_PISTE_LABEL]?.asStringOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val safetyAlertRaw = fields[KEY_SAFETY_ALERT_TEXT]?.asStringOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return WearLiveTelemetrySnapshot(
            isRecording = fields[KEY_IS_RECORDING]?.asBooleanOrNull() ?: false,
            isPaused = fields[KEY_IS_PAUSED]?.asBooleanOrNull() ?: false,
            activityState = sanitizeActivityState(fields[KEY_ACTIVITY_STATE]?.asStringOrNull()),
            currentSpeedMs = sanitizeNonNegativeDouble(
                fields[KEY_CURRENT_SPEED_MS]?.asDoubleOrNull() ?: 0.0
            ),
            maxSpeedMs = sanitizeNonNegativeDouble(
                fields[KEY_MAX_SPEED_MS]?.asDoubleOrNull() ?: 0.0
            ),
            verticalDropM = sanitizeNonNegativeDouble(
                fields[KEY_VERTICAL_DROP_M]?.asDoubleOrNull() ?: 0.0
            ),
            cleanDistanceM = sanitizeNonNegativeDouble(
                fields[KEY_CLEAN_DISTANCE_M]?.asDoubleOrNull() ?: 0.0
            ),
            runsCount = (fields[KEY_RUNS_COUNT]?.asIntOrNull() ?: 0).coerceAtLeast(0),
            altitudeM = sanitizeFiniteDouble(
                fields[KEY_ALTITUDE_M]?.asDoubleOrNull() ?: 0.0
            ),
            heartRateBpm = hrRaw?.takeIf(::isValidHeartRateBpm),
            currentPisteLabel = pisteRaw,
            unitSystem = sanitizeUnitSystem(fields[KEY_UNIT_SYSTEM]?.asStringOrNull()),
            updatedAtEpochMs = (fields[KEY_UPDATED_AT_MS]?.asLongOrNull() ?: 0L).coerceAtLeast(0L),
            skiMode = sanitizeSkiMode(fields[KEY_SKI_MODE]?.asStringOrNull()),
            safetyAlertText = safetyAlertRaw,
            safetyAlertCritical = fields[KEY_SAFETY_ALERT_CRITICAL]?.asBooleanOrNull() ?: false
        )
    }

    fun encodeCommand(command: WearControlCommand): String =
        "{\"$KEY_COMMAND\":\"${command.name}\"}"

    fun decodeCommand(payload: String?): WearControlCommand? {
        if (payload.isNullOrBlank()) return null
        val trimmed = payload.trim()
        val rawName = if (trimmed.startsWith("{")) {
            val fields = parseFlatJsonObject(trimmed) ?: return null
            fields[KEY_COMMAND]?.asStringOrNull()
        } else {
            trimmed.trim('"')
        } ?: return null

        val normalized = rawName.trim().uppercase(Locale.ROOT)
        return WearControlCommand.entries.firstOrNull { it.name == normalized }
    }

    fun encodeHeartRateSample(sample: WearHeartRateSample): String? {
        if (!isValidHeartRateBpm(sample.bpm)) return null
        val ts = sample.timestampEpochMs.coerceAtLeast(0L)
        return "{\"$KEY_BPM\":${sample.bpm},\"$KEY_TIMESTAMP_MS\":$ts}"
    }

    fun decodeHeartRateSample(json: String?): WearHeartRateSample? {
        if (json.isNullOrBlank()) return null
        val fields = parseFlatJsonObject(json) ?: return null
        val bpm = fields[KEY_BPM]?.asIntOrNull() ?: return null
        if (!isValidHeartRateBpm(bpm)) return null
        val timestamp = (fields[KEY_TIMESTAMP_MS]?.asLongOrNull()
            ?: fields["ts"]?.asLongOrNull()
            ?: 0L).coerceAtLeast(0L)
        return WearHeartRateSample(
            bpm = bpm,
            timestampEpochMs = timestamp
        )
    }

    private fun sanitizeFiniteDouble(value: Double): Double =
        if (value.isFinite()) value else 0.0

    private fun sanitizeNonNegativeDouble(value: Double): Double =
        if (value.isFinite() && value > 0.0) value else 0.0

    private fun formatCompactDouble(value: Double): String {
        val rounded = kotlin.math.round(value * 100.0) / 100.0
        val clean = if (rounded == -0.0) 0.0 else rounded
        val asLong = clean.toLong()
        return if (clean == asLong.toDouble()) {
            asLong.toString()
        } else {
            String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
        }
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
        fun asDoubleOrNull(): Double? = (this as? Num)?.raw?.toDoubleOrNull()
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

    private fun parseFlatJsonObject(raw: String): Map<String, JsonVal>? =
        MiniJsonParser(raw).parseObject()
}
