package app.pistelab.android.domain.export

import app.pistelab.android.domain.engine.GeoMath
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
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class FitDocument(
    val fileName: String,
    val bytes: ByteArray,
    val exportedPointCount: Int,
    val exportedLapCount: Int
) {
    val sizeBytes: Long
        get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FitDocument) return false
        return fileName == other.fileName &&
            exportedPointCount == other.exportedPointCount &&
            exportedLapCount == other.exportedLapCount &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + exportedPointCount
        result = 31 * result + exportedLapCount
        return result
    }
}

/**
 * Pure-Kotlin Garmin / Strava binary FIT Protocol 2.0 Activity encoder (zero `android.*` imports).
 *
 * Emits a spec-compliant `.fit` binary with:
 * - 14-byte FIT 2.0 header + header CRC-16 + trailing file CRC-16
 * - `file_id` (`type = activity`, `manufacturer = development`)
 * - `device_info` flagging an integrated barometric altimeter so Strava & Garmin Connect preserve
 *   PisteLab's Kalman/RTS/DEM-fused elevation instead of overwriting it with coarse elevation lookup
 * - `event` timer start / stop markers
 * - 1 Hz `record` messages (`position_lat`, `position_long` in semicircles, `enhanced_altitude`,
 *   `enhanced_speed`, `distance`, `grade`, `heart_rate`, `temperature`)
 * - Native `lap` messages for every valid `SKIING` run (or single session lap if none)
 * - `session` (`sport = alpine_skiing (13)`, `sub_sport = backcountry` for `SKITOUR`) and `activity`
 */
class FitGenerator {

    fun generate(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        mode: GpxExportMode,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): FitDocument {
        val sortedPoints = points.sortedBy { it.timestampEpochMs }
        val minBound = session.trimStartTimeMs ?: Long.MIN_VALUE
        val maxBound = session.trimEndTimeMs ?: Long.MAX_VALUE
        val trimmedPoints = sortedPoints.filter { it.timestampEpochMs in minBound..maxBound }

        val validSkiRuns = segments
            .filter {
                ((it.type == SegmentType.SKIING && it.runNumber != null) ||
                    (session.mode.isContinuousEndurance && it.type == SegmentType.SKINNING)) &&
                    it.endTimeEpochMs >= minBound &&
                    it.startTimeEpochMs <= maxBound
            }
            .sortedBy { it.startTimeEpochMs }

        val exportedPoints: List<TrackPoint> = when (mode) {
            GpxExportMode.FULL_DAY -> trimmedPoints
            GpxExportMode.SKIING_ONLY -> {
                if (validSkiRuns.isEmpty()) {
                    emptyList()
                } else {
                    val runBuckets = validSkiRuns.flatMap { run ->
                        trimmedPoints.filter { pt ->
                            pt.segmentId == run.id ||
                                pt.timestampEpochMs in run.startTimeEpochMs..run.endTimeEpochMs
                        }
                    }
                    runBuckets.distinctBy { it.timestampEpochMs }.sortedBy { it.timestampEpochMs }
                }
            }
        }

        val startMs = exportedPoints.firstOrNull()?.timestampEpochMs
            ?: session.trimStartTimeMs
            ?: session.startTimeEpochMs
        if (exportedPoints.isEmpty()) {
            return FitDocument(
                fileName = buildFileName(session, mode, zoneId),
                bytes = ByteArray(0),
                exportedPointCount = 0,
                exportedLapCount = 0
            )
        }
        val endMs = exportedPoints.lastOrNull()?.timestampEpochMs
            ?: session.trimEndTimeMs
            ?: session.endTimeEpochMs
            ?: startMs

        val startFitTs = epochMsToFitTimestamp(startMs)
        val endFitTs = epochMsToFitTimestamp(endMs).coerceAtLeast(startFitTs)
        val hasBaro = exportedPoints.any { (it.pressureHpa ?: 0f) > 10f }

        val dataOut = ByteArrayOutputStream(exportedPoints.size * 36 + 1024)

        // 1. file_id (local msg 0, global msg 0)
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_FILE_ID,
            globalMsgNum = MESG_FILE_ID,
            fields = listOf(
                FieldDef(0, 1, BASE_ENUM),      // type: 4 = activity
                FieldDef(1, 2, BASE_UINT16),    // manufacturer: 255 = development
                FieldDef(2, 2, BASE_UINT16),    // product: 1001 = PisteLab
                FieldDef(3, 4, BASE_UINT32Z),   // serial_number
                FieldDef(4, 4, BASE_UINT32)     // time_created
            )
        )
        writeDataHeader(dataOut, LOCAL_FILE_ID)
        dataOut.write(FILE_TYPE_ACTIVITY)
        writeUInt16LE(dataOut, MANUFACTURER_DEVELOPMENT)
        writeUInt16LE(dataOut, PRODUCT_PISTELAB)
        writeUInt32LE(dataOut, session.id.hashCode().toLong() and 0xFFFF_FFFFL)
        writeUInt32LE(dataOut, startFitTs)

        // 2. device_info (local msg 1, global msg 23) — signals barometric altimeter hardware
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_DEVICE_INFO,
            globalMsgNum = MESG_DEVICE_INFO,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp
                FieldDef(0, 1, BASE_UINT8),     // device_index (0 = creator)
                FieldDef(1, 1, BASE_UINT8),     // device_type
                FieldDef(2, 2, BASE_UINT16),    // manufacturer
                FieldDef(4, 2, BASE_UINT16),    // product
                FieldDef(5, 2, BASE_UINT16),    // software_version (x100)
                FieldDef(25, 1, BASE_ENUM)      // source_type (5 = local)
            )
        )
        writeDataHeader(dataOut, LOCAL_DEVICE_INFO)
        writeUInt32LE(dataOut, startFitTs)
        dataOut.write(0) // creator device index
        dataOut.write(if (hasBaro) DEVICE_TYPE_BAROMETER_ALTIMETER else 0)
        writeUInt16LE(dataOut, MANUFACTURER_DEVELOPMENT)
        writeUInt16LE(dataOut, PRODUCT_PISTELAB)
        writeUInt16LE(dataOut, 70) // v0.7.0 -> 70
        dataOut.write(SOURCE_TYPE_LOCAL)

        // 3. event (local msg 2, global msg 21) — TIMER START
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_EVENT,
            globalMsgNum = MESG_EVENT,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp
                FieldDef(0, 1, BASE_ENUM),      // event (0 = timer)
                FieldDef(1, 1, BASE_ENUM),      // event_type (0 = start, 4 = stop_all)
                FieldDef(4, 1, BASE_UINT8)      // event_group
            )
        )
        writeTimerEvent(dataOut, startFitTs, EVENT_TYPE_START)

        // 4. record (local msg 3, global msg 20)
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_RECORD,
            globalMsgNum = MESG_RECORD,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp
                FieldDef(0, 4, BASE_SINT32),    // position_lat (semicircles)
                FieldDef(1, 4, BASE_SINT32),    // position_long (semicircles)
                FieldDef(5, 4, BASE_UINT32),    // distance (cm = m * 100)
                FieldDef(78, 4, BASE_UINT32),   // enhanced_altitude ((m + 500) * 5)
                FieldDef(73, 4, BASE_UINT32),   // enhanced_speed (mm/s = m/s * 1000)
                FieldDef(9, 2, BASE_SINT16),    // grade (% * 100)
                FieldDef(3, 1, BASE_UINT8),     // heart_rate (bpm)
                FieldDef(13, 1, BASE_SINT8)     // temperature (°C)
            )
        )

        var cumulativeDistanceMeters = 0.0
        var prevPoint: TrackPoint? = null
        val fallbackTempC: Int? = resolveSessionTemperatureC(session)
        var hrSum = 0L
        var hrCount = 0
        var hrMax = 0
        var totalAscentM = 0.0
        var totalDescentM = 0.0

        exportedPoints.forEach { pt ->
            val prev = prevPoint
            if (prev != null) {
                val dtSec = (pt.timestampEpochMs - prev.timestampEpochMs) / 1_000.0
                if (dtSec in 0.001..15.0) {
                    val horiz = GeoMath.haversineDistanceMeters(
                        prev.latitude,
                        prev.longitude,
                        pt.latitude,
                        pt.longitude
                    )
                    val dAlt = pt.fusedAltitudeMeters - prev.fusedAltitudeMeters
                    cumulativeDistanceMeters += kotlin.math.hypot(horiz, dAlt)
                    if (dAlt > 0.0) totalAscentM += dAlt else totalDescentM += -dAlt
                }
            }
            prevPoint = pt

            val hr = pt.heartRateBpm?.takeIf { it in 25..240 }
            if (hr != null) {
                hrSum += hr
                hrCount++
                if (hr > hrMax) hrMax = hr
            }

            val interpolatedTempC = interpolateTempCelsius(session, pt.fusedAltitudeMeters) ?: fallbackTempC

            writeDataHeader(dataOut, LOCAL_RECORD)
            writeUInt32LE(dataOut, epochMsToFitTimestamp(pt.timestampEpochMs))
            writeSInt32LE(dataOut, degreesToSemicircles(pt.latitude))
            writeSInt32LE(dataOut, degreesToSemicircles(pt.longitude))
            writeUInt32LE(dataOut, (cumulativeDistanceMeters * 100.0).roundToLong().coerceAtLeast(0L))
            writeUInt32LE(dataOut, encodeEnhancedAltitude(pt.fusedAltitudeMeters))
            writeUInt32LE(dataOut, encodeEnhancedSpeed(pt.speedMps.toDouble()))
            writeSInt16LE(dataOut, encodeGradePercent(pt.slopeDeg, pt.verticalSpeedMps))
            dataOut.write(hr ?: UINT8_INVALID)
            dataOut.write(encodeTempSInt8(interpolatedTempC))
        }

        // 5. event — TIMER STOP
        writeTimerEvent(dataOut, endFitTs, EVENT_TYPE_STOP_ALL)

        // 6. lap (local msg 4, global msg 19) — one native Lap per valid ski run
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_LAP,
            globalMsgNum = MESG_LAP,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp (end)
                FieldDef(2, 4, BASE_UINT32),    // start_time
                FieldDef(7, 4, BASE_UINT32),    // total_elapsed_time (ms)
                FieldDef(8, 4, BASE_UINT32),    // total_timer_time (ms)
                FieldDef(9, 4, BASE_UINT32),    // total_distance (cm)
                FieldDef(21, 2, BASE_UINT16),   // total_ascent (m)
                FieldDef(22, 2, BASE_UINT16),   // total_descent (m)
                FieldDef(110, 4, BASE_UINT32),  // enhanced_avg_speed (mm/s)
                FieldDef(111, 4, BASE_UINT32),  // enhanced_max_speed (mm/s)
                FieldDef(15, 1, BASE_UINT8),    // avg_heart_rate
                FieldDef(16, 1, BASE_UINT8),    // max_heart_rate
                FieldDef(25, 1, BASE_ENUM),     // sport
                FieldDef(39, 1, BASE_ENUM),     // sub_sport
                FieldDef(0, 1, BASE_ENUM),      // event (9 = lap)
                FieldDef(1, 1, BASE_ENUM)       // event_type (1 = stop)
            )
        )

        val (sportCode, subSportCode) = fitSportCodesFor(session.mode)

        val lapCount: Int
        if (validSkiRuns.isNotEmpty()) {
            lapCount = validSkiRuns.size
            validSkiRuns.forEach { run ->
                val runPts = exportedPoints.filter { pt ->
                    pt.segmentId == run.id ||
                        pt.timestampEpochMs in run.startTimeEpochMs..run.endTimeEpochMs
                }
                val runHrs = runPts.mapNotNull { it.heartRateBpm?.takeIf { hr -> hr in 25..240 } }
                val runAvgHr = if (runHrs.isNotEmpty()) runHrs.average().roundToInt() else UINT8_INVALID
                val runMaxHr = runHrs.maxOrNull() ?: UINT8_INVALID

                val elapsedMs = (run.endTimeEpochMs - run.startTimeEpochMs).coerceAtLeast(1_000L)
                val timerMs = run.netDurationMs.coerceAtLeast(1_000L)
                writeDataHeader(dataOut, LOCAL_LAP)
                writeUInt32LE(dataOut, epochMsToFitTimestamp(run.endTimeEpochMs))
                writeUInt32LE(dataOut, epochMsToFitTimestamp(run.startTimeEpochMs))
                writeUInt32LE(dataOut, elapsedMs)
                writeUInt32LE(dataOut, timerMs)
                writeUInt32LE(dataOut, (run.distanceMeters * 100.0).roundToLong().coerceAtLeast(0L))
                writeUInt16LE(dataOut, run.elevationGainMeters.roundToInt().coerceIn(0, 65_534))
                writeUInt16LE(dataOut, run.elevationLossMeters.roundToInt().coerceIn(0, 65_534))
                writeUInt32LE(dataOut, encodeEnhancedSpeed(run.avgSpeedMps.toDouble()))
                writeUInt32LE(dataOut, encodeEnhancedSpeed(run.maxSpeedMps.toDouble()))
                dataOut.write(runAvgHr)
                dataOut.write(runMaxHr)
                dataOut.write(sportCode)
                dataOut.write(subSportCode)
                dataOut.write(EVENT_LAP)
                dataOut.write(EVENT_TYPE_STOP)
            }
        } else {
            lapCount = 1
            val elapsedMs = (endMs - startMs).coerceAtLeast(1_000L)
            val avgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else UINT8_INVALID
            val maxHr = if (hrMax > 0) hrMax else UINT8_INVALID
            writeDataHeader(dataOut, LOCAL_LAP)
            writeUInt32LE(dataOut, endFitTs)
            writeUInt32LE(dataOut, startFitTs)
            writeUInt32LE(dataOut, elapsedMs)
            writeUInt32LE(dataOut, elapsedMs)
            writeUInt32LE(dataOut, (cumulativeDistanceMeters * 100.0).roundToLong().coerceAtLeast(0L))
            writeUInt16LE(dataOut, totalAscentM.roundToInt().coerceIn(0, 65_534))
            writeUInt16LE(dataOut, totalDescentM.roundToInt().coerceIn(0, 65_534))
            writeUInt32LE(dataOut, encodeEnhancedSpeed(session.avgSkiSpeedMps.toDouble()))
            writeUInt32LE(dataOut, encodeEnhancedSpeed(session.maxSpeedMps.toDouble()))
            dataOut.write(avgHr)
            dataOut.write(maxHr)
            dataOut.write(sportCode)
            dataOut.write(subSportCode)
            dataOut.write(EVENT_LAP)
            dataOut.write(EVENT_TYPE_STOP)
        }

        // 7. session (local msg 5, global msg 18)
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_SESSION,
            globalMsgNum = MESG_SESSION,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp
                FieldDef(2, 4, BASE_UINT32),    // start_time
                FieldDef(7, 4, BASE_UINT32),    // total_elapsed_time (ms)
                FieldDef(8, 4, BASE_UINT32),    // total_timer_time (ms)
                FieldDef(9, 4, BASE_UINT32),    // total_distance (cm)
                FieldDef(22, 2, BASE_UINT16),   // total_ascent (m)
                FieldDef(23, 2, BASE_UINT16),   // total_descent (m)
                FieldDef(124, 4, BASE_UINT32),  // enhanced_avg_speed (mm/s)
                FieldDef(125, 4, BASE_UINT32),  // enhanced_max_speed (mm/s)
                FieldDef(16, 1, BASE_UINT8),    // avg_heart_rate
                FieldDef(17, 1, BASE_UINT8),    // max_heart_rate
                FieldDef(5, 1, BASE_ENUM),      // sport
                FieldDef(6, 1, BASE_ENUM),      // sub_sport
                FieldDef(25, 2, BASE_UINT16),   // first_lap_index
                FieldDef(26, 2, BASE_UINT16),   // num_laps
                FieldDef(0, 1, BASE_ENUM),      // event (8 = session)
                FieldDef(1, 1, BASE_ENUM)       // event_type (1 = stop)
            )
        )
        val totalElapsedMs = (endMs - startMs).coerceAtLeast(1_000L)
        val totalTimerMs = when (mode) {
            GpxExportMode.SKIING_ONLY -> session.skiDurationMs.takeIf { it > 0L } ?: totalElapsedMs
            GpxExportMode.FULL_DAY -> totalElapsedMs
        }
        val sessionDistanceMeters = when (mode) {
            GpxExportMode.SKIING_ONLY -> session.skiDistanceMeters.takeIf { it > 0.0 } ?: cumulativeDistanceMeters
            GpxExportMode.FULL_DAY -> cumulativeDistanceMeters.takeIf { it > 0.0 }
                ?: (session.skiDistanceMeters + session.liftDistanceMeters)
        }
        val sessionAscent = (session.totalAscentMeters.takeIf { it > 0.0 } ?: totalAscentM)
            .roundToInt().coerceIn(0, 65_534)
        val sessionDescent = (session.totalDescentMeters.takeIf { it > 0.0 } ?: totalDescentM)
            .roundToInt().coerceIn(0, 65_534)
        val sessionAvgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else UINT8_INVALID
        val sessionMaxHr = if (hrMax > 0) hrMax else UINT8_INVALID

        writeDataHeader(dataOut, LOCAL_SESSION)
        writeUInt32LE(dataOut, endFitTs)
        writeUInt32LE(dataOut, startFitTs)
        writeUInt32LE(dataOut, totalElapsedMs)
        writeUInt32LE(dataOut, totalTimerMs)
        writeUInt32LE(dataOut, (sessionDistanceMeters * 100.0).roundToLong().coerceAtLeast(0L))
        writeUInt16LE(dataOut, sessionAscent)
        writeUInt16LE(dataOut, sessionDescent)
        writeUInt32LE(dataOut, encodeEnhancedSpeed(session.avgSkiSpeedMps.toDouble()))
        writeUInt32LE(dataOut, encodeEnhancedSpeed(session.maxSpeedMps.toDouble()))
        dataOut.write(sessionAvgHr)
        dataOut.write(sessionMaxHr)
        dataOut.write(sportCode)
        dataOut.write(subSportCode)
        writeUInt16LE(dataOut, 0)
        writeUInt16LE(dataOut, lapCount)
        dataOut.write(EVENT_SESSION)
        dataOut.write(EVENT_TYPE_STOP)

        // 8. activity (local msg 6, global msg 34)
        writeDefinition(
            out = dataOut,
            localMsgType = LOCAL_ACTIVITY,
            globalMsgNum = MESG_ACTIVITY,
            fields = listOf(
                FieldDef(253, 4, BASE_UINT32),  // timestamp
                FieldDef(0, 4, BASE_UINT32),    // total_timer_time (ms)
                FieldDef(1, 2, BASE_UINT16),    // num_sessions
                FieldDef(2, 1, BASE_ENUM),      // type (0 = manual)
                FieldDef(3, 1, BASE_ENUM),      // event (26 = activity)
                FieldDef(4, 1, BASE_ENUM)       // event_type (1 = stop)
            )
        )
        writeDataHeader(dataOut, LOCAL_ACTIVITY)
        writeUInt32LE(dataOut, endFitTs)
        writeUInt32LE(dataOut, totalTimerMs)
        writeUInt16LE(dataOut, 1)
        dataOut.write(0)
        dataOut.write(EVENT_ACTIVITY)
        dataOut.write(EVENT_TYPE_STOP)

        val dataBytes = dataOut.toByteArray()
        val header = buildFitHeader(dataBytes.size)
        val fileCrc = computeFitCrc16(dataBytes, initial = computeFitCrc16(header))

        val finalOut = ByteArrayOutputStream(header.size + dataBytes.size + 2)
        finalOut.write(header)
        finalOut.write(dataBytes)
        writeUInt16LE(finalOut, fileCrc)

        return FitDocument(
            fileName = buildFileName(session, mode, zoneId),
            bytes = finalOut.toByteArray(),
            exportedPointCount = exportedPoints.size,
            exportedLapCount = lapCount
        )
    }

    private fun buildFitHeader(dataSize: Int): ByteArray {
        val headerOut = ByteArrayOutputStream(FIT_HEADER_SIZE)
        headerOut.write(FIT_HEADER_SIZE)
        headerOut.write(FIT_PROTOCOL_VERSION_20)
        writeUInt16LE(headerOut, FIT_PROFILE_VERSION)
        writeUInt32LE(headerOut, dataSize.toLong() and 0xFFFF_FFFFL)
        headerOut.write('.'.code)
        headerOut.write('F'.code)
        headerOut.write('I'.code)
        headerOut.write('T'.code)
        val headerWithoutCrc = headerOut.toByteArray()
        val headerCrc = computeFitCrc16(headerWithoutCrc)
        writeUInt16LE(headerOut, headerCrc)
        return headerOut.toByteArray()
    }

    private fun writeTimerEvent(out: ByteArrayOutputStream, fitTs: Long, eventType: Int) {
        writeDataHeader(out, LOCAL_EVENT)
        writeUInt32LE(out, fitTs)
        out.write(EVENT_TIMER)
        out.write(eventType)
        out.write(0)
    }

    private fun writeDefinition(
        out: ByteArrayOutputStream,
        localMsgType: Int,
        globalMsgNum: Int,
        fields: List<FieldDef>
    ) {
        out.write(0x40 or (localMsgType and 0x0F)) // Definition header
        out.write(0)                               // Reserved
        out.write(0)                               // Little-endian architecture
        writeUInt16LE(out, globalMsgNum)
        out.write(fields.size)
        fields.forEach { f ->
            out.write(f.fieldNum)
            out.write(f.sizeBytes)
            out.write(f.baseType)
        }
    }

    private fun writeDataHeader(out: ByteArrayOutputStream, localMsgType: Int) {
        out.write(localMsgType and 0x0F)
    }

    private fun writeUInt16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeSInt16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeUInt32LE(out: ByteArrayOutputStream, value: Long) {
        out.write((value and 0xFFL).toInt())
        out.write(((value ushr 8) and 0xFFL).toInt())
        out.write(((value ushr 16) and 0xFFL).toInt())
        out.write(((value ushr 24) and 0xFFL).toInt())
    }

    private fun writeSInt32LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }

    private fun buildFileName(
        session: SkiSession,
        mode: GpxExportMode,
        zoneId: ZoneId
    ): String {
        val dateStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
            .withZone(zoneId)
            .format(Instant.ofEpochMilli(session.startTimeEpochMs))
        val slug = (session.resortName ?: session.title)
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifEmpty { "ski_day" }
        val modeSuffix = if (mode == GpxExportMode.SKIING_ONLY) "runs" else "full"
        return "PisteLab_${dateStamp}_${slug}_${modeSuffix}.fit"
    }

    private fun resolveSessionTemperatureC(session: SkiSession): Int? {
        val peak = session.peakTempC
        val valley = session.valleyTempC
        return when {
            peak != null && valley != null -> ((peak + valley) * 0.5f).roundToInt()
            peak != null -> peak.roundToInt()
            valley != null -> valley.roundToInt()
            else -> null
        }
    }

    private fun interpolateTempCelsius(session: SkiSession, altitudeMeters: Double): Int? {
        val peak = session.peakTempC ?: return session.valleyTempC?.roundToInt()
        val valley = session.valleyTempC ?: return peak.roundToInt()
        val span = session.maxAltitudeMeters - session.minAltitudeMeters
        if (span < 10.0) return ((peak + valley) * 0.5f).roundToInt()
        val fraction = ((altitudeMeters - session.minAltitudeMeters) / span).coerceIn(0.0, 1.0)
        return (valley + (peak - valley) * fraction).roundToInt()
    }

    private data class FieldDef(
        val fieldNum: Int,
        val sizeBytes: Int,
        val baseType: Int
    )

    companion object {
        const val FIT_MIME_TYPE: String = "application/vnd.ant.fit"

        /** FIT epoch starts at 1989-12-31T00:00:00Z (631065600 seconds after Unix epoch). */
        const val FIT_EPOCH_OFFSET_SECONDS: Long = 631_065_600L

        private const val FIT_HEADER_SIZE = 14
        private const val FIT_PROTOCOL_VERSION_20 = 0x20
        private const val FIT_PROFILE_VERSION = 21126

        private const val LOCAL_FILE_ID = 0
        private const val LOCAL_DEVICE_INFO = 1
        private const val LOCAL_EVENT = 2
        private const val LOCAL_RECORD = 3
        private const val LOCAL_LAP = 4
        private const val LOCAL_SESSION = 5
        private const val LOCAL_ACTIVITY = 6

        private const val MESG_FILE_ID = 0
        private const val MESG_SESSION = 18
        private const val MESG_LAP = 19
        private const val MESG_RECORD = 20
        private const val MESG_EVENT = 21
        private const val MESG_DEVICE_INFO = 23
        private const val MESG_ACTIVITY = 34

        private const val BASE_ENUM = 0x00
        private const val BASE_SINT8 = 0x01
        private const val BASE_UINT8 = 0x02
        private const val BASE_SINT16 = 0x83
        private const val BASE_UINT16 = 0x84
        private const val BASE_SINT32 = 0x85
        private const val BASE_UINT32 = 0x86
        private const val BASE_UINT32Z = 0x8C

        private const val FILE_TYPE_ACTIVITY = 4
        private const val MANUFACTURER_DEVELOPMENT = 255
        private const val PRODUCT_PISTELAB = 1001
        private const val DEVICE_TYPE_BAROMETER_ALTIMETER = 1
        private const val SOURCE_TYPE_LOCAL = 5

        const val SPORT_CROSS_COUNTRY_SKIING = 12
        const val SPORT_ALPINE_SKIING = 13
        const val SPORT_SNOWBOARDING = 14
        const val SPORT_SNOWSHOEING = 35
        const val SUB_SPORT_GENERIC = 0
        const val SUB_SPORT_BACKCOUNTRY = 37

        fun fitSportCodesFor(mode: SkiMode): Pair<Int, Int> = when (mode) {
            SkiMode.ALPINE -> SPORT_ALPINE_SKIING to SUB_SPORT_GENERIC
            SkiMode.SNOWBOARD -> SPORT_SNOWBOARDING to SUB_SPORT_GENERIC
            SkiMode.TELEMARK -> SPORT_ALPINE_SKIING to SUB_SPORT_GENERIC
            SkiMode.SKITOUR -> SPORT_ALPINE_SKIING to SUB_SPORT_BACKCOUNTRY
            SkiMode.CROSS_COUNTRY -> SPORT_CROSS_COUNTRY_SKIING to SUB_SPORT_GENERIC
            SkiMode.SNOWSHOE -> SPORT_SNOWSHOEING to SUB_SPORT_GENERIC
        }

        private const val EVENT_TIMER = 0
        private const val EVENT_SESSION = 8
        private const val EVENT_LAP = 9
        private const val EVENT_ACTIVITY = 26

        private const val EVENT_TYPE_START = 0
        private const val EVENT_TYPE_STOP = 1
        private const val EVENT_TYPE_STOP_ALL = 4

        private const val UINT8_INVALID = 0xFF
        private const val SINT8_INVALID = 0x7F
        private const val SINT16_INVALID = 0x7FFF

        private val CRC_TABLE = intArrayOf(
            0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
            0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400
        )

        fun epochMsToFitTimestamp(epochMs: Long): Long =
            ((epochMs / 1_000L) - FIT_EPOCH_OFFSET_SECONDS).coerceAtLeast(0L)

        fun degreesToSemicircles(degrees: Double): Int {
            if (!degrees.isFinite()) return Int.MAX_VALUE
            val scaled = degrees * (2_147_483_648.0 / 180.0)
            return scaled.roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        }

        fun encodeEnhancedAltitude(altitudeMeters: Double): Long {
            if (!altitudeMeters.isFinite()) return 0xFFFF_FFFFL
            return ((altitudeMeters + 500.0) * 5.0).roundToLong().coerceIn(0L, 0xFFFF_FFFEL)
        }

        fun encodeEnhancedSpeed(speedMps: Double): Long {
            if (!speedMps.isFinite() || speedMps < 0.0) return 0xFFFF_FFFFL
            return (speedMps * 1_000.0).roundToLong().coerceIn(0L, 0xFFFF_FFFEL)
        }

        fun encodeGradePercent(slopeDeg: Float, verticalSpeedMps: Float): Int {
            if (!slopeDeg.isFinite()) return SINT16_INVALID
            val clampedDeg = slopeDeg.toDouble().coerceIn(0.0, 75.0)
            val sign = if (verticalSpeedMps < -0.05f) -1.0 else 1.0
            val pct = sign * kotlin.math.tan(Math.toRadians(clampedDeg)) * 100.0
            return (pct * 100.0).roundToInt().coerceIn(-32_767, 32_766)
        }

        fun encodeTempSInt8(tempC: Int?): Int {
            if (tempC == null) return SINT8_INVALID
            return tempC.coerceIn(-127, 126) and 0xFF
        }

        fun computeFitCrc16(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size, initial: Int = 0): Int {
            var crc = initial and 0xFFFF
            for (i in offset until (offset + length)) {
                val b = bytes[i].toInt() and 0xFF
                var tmp = CRC_TABLE[crc and 0x0F]
                crc = (crc ushr 4) and 0x0FFF
                crc = crc xor tmp xor CRC_TABLE[b and 0x0F]

                tmp = CRC_TABLE[crc and 0x0F]
                crc = (crc ushr 4) and 0x0FFF
                crc = crc xor tmp xor CRC_TABLE[(b ushr 4) and 0x0F]
            }
            return crc and 0xFFFF
        }
    }
}
