package app.pistelab.android.domain.engine

/**
 * Pure-Kotlin Bluetooth SIG Heart Rate Measurement characteristic (`0x2A37`) payload parser.
 *
 * Follows Bluetooth SIG HRS v1.0 specification:
 * - Bit 0 of flags byte: `0` => UINT8 BPM at byte[1]; `1` => UINT16 LE BPM at byte[1..2].
 * - Bits 1..2 of flags byte: sensor contact feature/status (optional).
 * - Rejects implausible physiological outliers outside [MIN_VALID_BPM]..[MAX_VALID_BPM].
 */
object BleHeartRateParser {

    const val MIN_VALID_BPM: Int = 25
    const val MAX_VALID_BPM: Int = 240

    data class ParsedHeartRate(
        val bpm: Int,
        val sensorContactSupported: Boolean,
        val sensorContactDetected: Boolean
    )

    fun parseMeasurement(payload: ByteArray): ParsedHeartRate? {
        if (payload.size < 2) return null

        val flags = payload[0].toInt() and 0xFF
        val isUint16 = (flags and 0x01) != 0
        val contactBits = (flags ushr 1) and 0x03
        val contactSupported = (contactBits and 0x02) != 0
        val contactDetected = (contactBits and 0x01) != 0

        val rawBpm = if (isUint16) {
            if (payload.size < 3) return null
            val low = payload[1].toInt() and 0xFF
            val high = payload[2].toInt() and 0xFF
            low or (high shl 8)
        } else {
            payload[1].toInt() and 0xFF
        }

        if (rawBpm !in MIN_VALID_BPM..MAX_VALID_BPM) return null
        return ParsedHeartRate(
            bpm = rawBpm,
            sensorContactSupported = contactSupported,
            sensorContactDetected = !contactSupported || contactDetected
        )
    }

    fun parseBpmOrNull(payload: ByteArray): Int? = parseMeasurement(payload)?.bpm
}
