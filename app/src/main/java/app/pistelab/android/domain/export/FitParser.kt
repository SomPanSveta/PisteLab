package app.pistelab.android.domain.export

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.TrackPoint
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.atan

class FitParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Pure-Kotlin Garmin / Suunto / Coros binary FIT Protocol 1.0 & 2.0 Activity decoder
 * (zero `android.*` imports, zero external binary SDKs).
 *
 * Parses standard and developer-extended FIT definition messages, normal and compressed-timestamp
 * record headers, little- and big-endian field layouts, semicircle GPS coordinates, enhanced
 * altitude/speed, heart rate, and sport/sub-sport classification into [ParsedGpxTrack].
 */
class FitParser @Inject constructor() {

    private data class FieldSpec(
        val fieldDefNum: Int,
        val sizeBytes: Int,
        val baseType: Int
    )

    private data class LocalMessageDef(
        val globalMsgNum: Int,
        val isBigEndian: Boolean,
        val fields: List<FieldSpec>,
        val devDataTotalBytes: Int
    )

    private data class RawFitRecord(
        val timestampEpochMs: Long,
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double,
        val speedMps: Float?,
        val heartRateBpm: Int?
    )

    fun parseBytes(
        bytes: ByteArray,
        targetSessionId: String
    ): ParsedGpxTrack {
        if (!isFitHeader(bytes)) {
            throw FitParseException("Not a valid FIT file header")
        }

        val headerSize = bytes[0].toInt() and 0xFF
        val dataSize = readUInt32LE(bytes, 4).toInt()
        if (headerSize < 12 || dataSize <= 0 || headerSize + dataSize > bytes.size) {
            throw FitParseException("Invalid FIT header/data length: header=$headerSize data=$dataSize total=${bytes.size}")
        }

        val dataEnd = (headerSize + dataSize).coerceAtMost(bytes.size)
        var cursor = headerSize
        val localDefs = arrayOfNulls<LocalMessageDef>(16)
        var lastTimestampFitSec = 0L
        var detectedMode = SkiMode.ALPINE
        val rawRecords = ArrayList<RawFitRecord>(2048)

        while (cursor < dataEnd) {
            val recordHeader = bytes[cursor++].toInt() and 0xFF

            val isCompressedTimestamp = (recordHeader and 0x80) != 0
            if (isCompressedTimestamp) {
                val localMsgType = (recordHeader shr 5) and 0x03
                val timeOffset = recordHeader and 0x1F
                val prevLow5 = (lastTimestampFitSec and 0x1FL).toInt()
                lastTimestampFitSec = if (timeOffset >= prevLow5) {
                    (lastTimestampFitSec and 0xFFFFFFE0L) + timeOffset.toLong()
                } else {
                    (lastTimestampFitSec and 0xFFFFFFE0L) + 32L + timeOffset.toLong()
                }
                val def = localDefs[localMsgType]
                    ?: throw FitParseException("Undefined compressed local message $localMsgType")
                cursor = readDataMessage(
                    bytes = bytes,
                    startOffset = cursor,
                    dataEnd = dataEnd,
                    def = def,
                    fallbackFitTimestampSec = lastTimestampFitSec,
                    onTimestampUpdate = { lastTimestampFitSec = it },
                    onSportDetected = { detectedMode = it },
                    onRecord = { rawRecords.add(it) }
                )
                continue
            }

            val isDefinition = (recordHeader and 0x40) != 0
            val hasDevData = (recordHeader and 0x20) != 0
            val localMsgType = recordHeader and 0x0F

            if (isDefinition) {
                if (cursor + 5 > dataEnd) break
                cursor++ // reserved
                val arch = bytes[cursor++].toInt() and 0xFF
                val isBigEndian = arch == 1
                val globalMsgNum = if (isBigEndian) {
                    readUInt16BE(bytes, cursor)
                } else {
                    readUInt16LE(bytes, cursor)
                }
                cursor += 2
                val numFields = bytes[cursor++].toInt() and 0xFF
                if (cursor + numFields * 3 > dataEnd) break

                val fields = ArrayList<FieldSpec>(numFields)
                for (i in 0 until numFields) {
                    val fNum = bytes[cursor++].toInt() and 0xFF
                    val fSize = bytes[cursor++].toInt() and 0xFF
                    val fType = bytes[cursor++].toInt() and 0xFF
                    fields.add(FieldSpec(fNum, fSize, fType))
                }

                var devTotalBytes = 0
                if (hasDevData && cursor < dataEnd) {
                    val numDevFields = bytes[cursor++].toInt() and 0xFF
                    if (cursor + numDevFields * 3 > dataEnd) break
                    for (i in 0 until numDevFields) {
                        cursor++ // field number
                        val dSize = bytes[cursor++].toInt() and 0xFF
                        cursor++ // dev data index
                        devTotalBytes += dSize
                    }
                }

                localDefs[localMsgType] = LocalMessageDef(
                    globalMsgNum = globalMsgNum,
                    isBigEndian = isBigEndian,
                    fields = fields,
                    devDataTotalBytes = devTotalBytes
                )
            } else {
                val def = localDefs[localMsgType]
                    ?: throw FitParseException("Undefined local message $localMsgType at offset ${cursor - 1}")
                cursor = readDataMessage(
                    bytes = bytes,
                    startOffset = cursor,
                    dataEnd = dataEnd,
                    def = def,
                    fallbackFitTimestampSec = lastTimestampFitSec,
                    onTimestampUpdate = { lastTimestampFitSec = it },
                    onSportDetected = { detectedMode = it },
                    onRecord = { rawRecords.add(it) }
                )
            }
        }

        if (rawRecords.size < 2) {
            throw FitParseException("FIT file contains fewer than 2 valid GPS record points")
        }

        val sorted = rawRecords.sortedBy { it.timestampEpochMs }
        val points = buildTrackPoints(sorted, targetSessionId)
        if (points.size < 2) {
            throw FitParseException("FIT file contains fewer than 2 valid track points")
        }

        return ParsedGpxTrack(
            title = null,
            detectedMode = detectedMode,
            points = points
        )
    }

    private fun readDataMessage(
        bytes: ByteArray,
        startOffset: Int,
        dataEnd: Int,
        def: LocalMessageDef,
        fallbackFitTimestampSec: Long,
        onTimestampUpdate: (Long) -> Unit,
        onSportDetected: (SkiMode) -> Unit,
        onRecord: (RawFitRecord) -> Unit
    ): Int {
        var cursor = startOffset
        val isRecord = def.globalMsgNum == MESG_RECORD
        val isSession = def.globalMsgNum == MESG_SESSION || def.globalMsgNum == MESG_SPORT

        var fitTsSec: Long? = null
        var latSemi: Int? = null
        var lonSemi: Int? = null
        var rawAlt16: Int? = null
        var enhancedAlt32: Long? = null
        var rawSpeed16: Int? = null
        var enhancedSpeed32: Long? = null
        var heartRate: Int? = null
        var sport: Int? = null
        var subSport: Int? = null

        for (field in def.fields) {
            if (cursor + field.sizeBytes > dataEnd) {
                return dataEnd
            }
            if (isRecord) {
                when (field.fieldDefNum) {
                    FIELD_TIMESTAMP -> if (field.sizeBytes == 4) {
                        val v = readUInt32(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_UINT32) fitTsSec = v
                    }
                    FIELD_POSITION_LAT -> if (field.sizeBytes == 4) {
                        val v = readSInt32(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_SINT32) latSemi = v
                    }
                    FIELD_POSITION_LONG -> if (field.sizeBytes == 4) {
                        val v = readSInt32(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_SINT32) lonSemi = v
                    }
                    FIELD_ALTITUDE -> if (field.sizeBytes == 2) {
                        val v = readUInt16(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_UINT16) rawAlt16 = v
                    }
                    FIELD_ENHANCED_ALTITUDE -> if (field.sizeBytes == 4) {
                        val v = readUInt32(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_UINT32) enhancedAlt32 = v
                    }
                    FIELD_SPEED -> if (field.sizeBytes == 2) {
                        val v = readUInt16(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_UINT16) rawSpeed16 = v
                    }
                    FIELD_ENHANCED_SPEED -> if (field.sizeBytes == 4) {
                        val v = readUInt32(bytes, cursor, def.isBigEndian)
                        if (v != INVALID_UINT32) enhancedSpeed32 = v
                    }
                    FIELD_HEART_RATE -> if (field.sizeBytes == 1) {
                        val v = bytes[cursor].toInt() and 0xFF
                        if (v in 30..240) heartRate = v
                    }
                }
            } else if (isSession) {
                if (def.globalMsgNum == MESG_SESSION && field.sizeBytes == 1) {
                    val value = bytes[cursor].toInt() and 0xFF
                    if (value != INVALID_ENUM) {
                        when (field.fieldDefNum) {
                            FIELD_SESSION_SPORT -> sport = value
                            FIELD_SESSION_SUB_SPORT -> subSport = value
                        }
                    }
                } else if (def.globalMsgNum == MESG_SPORT && field.sizeBytes == 1) {
                    val value = bytes[cursor].toInt() and 0xFF
                    if (value != INVALID_ENUM) {
                        when (field.fieldDefNum) {
                            FIELD_SPORT_SPORT -> sport = value
                            FIELD_SPORT_SUB_SPORT -> subSport = value
                        }
                    }
                }
            }
            cursor += field.sizeBytes
        }

        cursor = (cursor + def.devDataTotalBytes).coerceAtMost(dataEnd)

        if (isSession && (sport != null || subSport != null)) {
            resolveSkiModeFromFit(sport = sport, subSport = subSport)?.let(onSportDetected)
        }

        if (isRecord) {
            val resolvedFitTs = fitTsSec ?: fallbackFitTimestampSec
            if (fitTsSec != null) onTimestampUpdate(fitTsSec)

            if (latSemi != null && lonSemi != null && resolvedFitTs > 0L) {
                val latDeg = latSemi.toDouble() * SEMICIRCLES_TO_DEGREES
                val lonDeg = lonSemi.toDouble() * SEMICIRCLES_TO_DEGREES
                if (latDeg in -90.0..90.0 && lonDeg in -180.0..180.0 &&
                    (abs(latDeg) > 1e-6 || abs(lonDeg) > 1e-6)
                ) {
                    val altMeters = when {
                        enhancedAlt32 != null -> (enhancedAlt32.toDouble() / 5.0) - 500.0
                        rawAlt16 != null -> (rawAlt16.toDouble() / 5.0) - 500.0
                        else -> 0.0
                    }
                    val speedMps = when {
                        enhancedSpeed32 != null -> (enhancedSpeed32.toDouble() / 1_000.0).toFloat()
                        rawSpeed16 != null -> (rawSpeed16.toDouble() / 1_000.0).toFloat()
                        else -> null
                    }?.takeIf { it.isFinite() && it in 0f..55f }

                    onRecord(
                        RawFitRecord(
                            timestampEpochMs = (resolvedFitTs + FIT_EPOCH_OFFSET_SECONDS) * 1_000L,
                            latitude = latDeg,
                            longitude = lonDeg,
                            altitudeMeters = altMeters,
                            speedMps = speedMps,
                            heartRateBpm = heartRate
                        )
                    )
                }
            }
        }

        return cursor
    }

    private fun buildTrackPoints(
        records: List<RawFitRecord>,
        sessionId: String
    ): List<TrackPoint> {
        val out = ArrayList<TrackPoint>(records.size)
        var chordAnchorIdx = 0
        var lastTimestamp = Long.MIN_VALUE

        for (i in records.indices) {
            val curr = records[i]
            val ts = if (curr.timestampEpochMs <= lastTimestamp) lastTimestamp + 100L else curr.timestampEpochMs
            lastTimestamp = ts

            var bearingDeg = 0f
            var verticalSpeedMps = 0f
            var slopeDeg = 0f
            var derivedSpeedMps = curr.speedMps ?: 0f

            if (i > 0) {
                val prev = records[i - 1]
                val dtSec = ((ts - out.last().timestampEpochMs) / 1_000.0).coerceAtLeast(0.05)
                val horiz = GeoMath.haversineDistanceMeters(
                    prev.latitude,
                    prev.longitude,
                    curr.latitude,
                    curr.longitude
                )
                val dAlt = curr.altitudeMeters - prev.altitudeMeters
                verticalSpeedMps = (dAlt / dtSec).toFloat().coerceIn(-30f, 30f)
                if (horiz >= 1.5) {
                    bearingDeg = GeoMath.bearingDegrees(
                        prev.latitude,
                        prev.longitude,
                        curr.latitude,
                        curr.longitude
                    )
                    slopeDeg = Math.toDegrees(atan(abs(dAlt) / horiz)).toFloat().coerceIn(0f, 65f)
                }

                if (curr.speedMps == null) {
                    while (chordAnchorIdx + 1 < i &&
                        (ts - out[chordAnchorIdx + 1].timestampEpochMs) >= 1_000L
                    ) {
                        chordAnchorIdx++
                    }
                    val anchor = out[chordAnchorIdx]
                    val chordDtSec = (ts - anchor.timestampEpochMs) / 1_000.0
                    derivedSpeedMps = if (chordDtSec in 1.0..15.0) {
                        val chordHoriz = GeoMath.haversineDistanceMeters(
                            anchor.latitude,
                            anchor.longitude,
                            curr.latitude,
                            curr.longitude
                        )
                        (chordHoriz / chordDtSec).toFloat().coerceIn(0f, 45f)
                    } else {
                        0f
                    }
                }
            }

            out.add(
                TrackPoint(
                    sessionId = sessionId,
                    timestampEpochMs = ts,
                    latitude = curr.latitude,
                    longitude = curr.longitude,
                    gpsAltitudeMeters = curr.altitudeMeters,
                    fusedAltitudeMeters = curr.altitudeMeters,
                    horizontalAccuracyMeters = 5.0f,
                    speedMps = derivedSpeedMps,
                    hasDopplerSpeed = curr.speedMps != null,
                    bearingDeg = bearingDeg,
                    verticalSpeedMps = verticalSpeedMps,
                    slopeDeg = slopeDeg,
                    heartRateBpm = curr.heartRateBpm,
                    rawState = ActivityState.UNKNOWN
                )
            )
        }
        return out
    }

    private fun readUInt16(bytes: ByteArray, offset: Int, isBigEndian: Boolean): Int =
        if (isBigEndian) readUInt16BE(bytes, offset) else readUInt16LE(bytes, offset)

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt16BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readUInt32(bytes: ByteArray, offset: Int, isBigEndian: Boolean): Long =
        if (isBigEndian) readUInt32BE(bytes, offset) else readUInt32LE(bytes, offset)

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    private fun readSInt32(bytes: ByteArray, offset: Int, isBigEndian: Boolean): Int =
        readUInt32(bytes, offset, isBigEndian).toInt()

    companion object {
        private const val FIT_EPOCH_OFFSET_SECONDS = 631_065_600L // 1989-12-31T00:00:00Z
        private const val SEMICIRCLES_TO_DEGREES = 180.0 / 2_147_483_648.0

        private const val MESG_SPORT = 12
        private const val MESG_SESSION = 18
        private const val MESG_RECORD = 20

        private const val FIELD_TIMESTAMP = 253
        private const val FIELD_POSITION_LAT = 0
        private const val FIELD_POSITION_LONG = 1
        private const val FIELD_ALTITUDE = 2
        private const val FIELD_HEART_RATE = 3
        private const val FIELD_SPEED = 6
        private const val FIELD_ENHANCED_SPEED = 73
        private const val FIELD_ENHANCED_ALTITUDE = 78
        private const val FIELD_SPORT_SPORT = 0
        private const val FIELD_SPORT_SUB_SPORT = 1
        private const val FIELD_SESSION_SPORT = 5
        private const val FIELD_SESSION_SUB_SPORT = 6

        private const val SPORT_CROSS_COUNTRY_SKIING = 12
        private const val SPORT_ALPINE_SKIING = 13
        private const val SPORT_SNOWBOARDING = 14
        private const val SPORT_SNOWSHOEING = 35
        private const val SUB_SPORT_BACKCOUNTRY = 37

        private const val INVALID_ENUM = 0xFF
        private const val INVALID_UINT16 = 0xFFFF
        private const val INVALID_UINT32 = 0xFFFF_FFFFL
        private const val INVALID_SINT32 = 0x7FFF_FFFF

        internal fun resolveSkiModeFromFit(sport: Int?, subSport: Int?): SkiMode? = when {
            subSport == SUB_SPORT_BACKCOUNTRY -> SkiMode.SKITOUR
            sport == SPORT_SNOWBOARDING -> SkiMode.SNOWBOARD
            sport == SPORT_CROSS_COUNTRY_SKIING -> SkiMode.CROSS_COUNTRY
            sport == SPORT_SNOWSHOEING -> SkiMode.SNOWSHOE
            sport == SPORT_ALPINE_SKIING -> SkiMode.ALPINE
            else -> null
        }

        fun isFitHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 14) return false
            val headerSize = bytes[0].toInt() and 0xFF
            if (headerSize != 12 && headerSize != 14) return false
            return bytes[8] == '.'.code.toByte() &&
                bytes[9] == 'F'.code.toByte() &&
                bytes[10] == 'I'.code.toByte() &&
                bytes[11] == 'T'.code.toByte()
        }
    }
}
