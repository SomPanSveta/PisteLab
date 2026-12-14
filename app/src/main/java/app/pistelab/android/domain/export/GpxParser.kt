package app.pistelab.android.domain.export

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.TrackPoint
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.StringReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject
import javax.xml.parsers.SAXParserFactory
import kotlin.math.max
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

data class ParsedGpxTrack(
    val title: String?,
    val detectedMode: SkiMode,
    val points: List<TrackPoint>
)

class GpxParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Pure-Kotlin streaming GPX 1.1 / 1.0 SAX parser (`0` `android.*` imports) supporting standard
 * `<trkpt>` and fallback `<rtept>` geometries from PisteLab, Ski Tracks, Strava, Garmin, Suunto,
 * and Apple Watch exports.
 *
 * Uses [SAXParserFactory] (instead of Android DOM `DocumentBuilderFactory`, whose `setXIncludeAware`
 * throws `UnsupportedOperationException` on Android Harmony XML and allocates excessive DOM heap for
 * 10,000+ point ski days), strips leading UTF-8 BOMs, hardens against XXE, handles timezone offsets
 * (`Z`, `+01:00`, fractional seconds), and synthesizes monotonic timestamps for timeless route GPX files.
 */
class GpxParser @Inject constructor() {

    fun parseXml(
        xmlContent: String,
        targetSessionId: String,
        fallbackStartEpochMs: Long = DEFAULT_SYNTHETIC_START_EPOCH_MS
    ): ParsedGpxTrack {
        return parseStream(
            inputStream = ByteArrayInputStream(xmlContent.toByteArray(Charsets.UTF_8)),
            targetSessionId = targetSessionId,
            fallbackStartEpochMs = fallbackStartEpochMs
        )
    }

    fun parseStream(
        inputStream: InputStream,
        targetSessionId: String,
        fallbackStartEpochMs: Long = DEFAULT_SYNTHETIC_START_EPOCH_MS
    ): ParsedGpxTrack {
        val cleanStream = stripLeadingUtf8Bom(inputStream)
        val handler = GpxSaxHandler()
        try {
            val saxParser = createSecureSaxParserFactory().newSAXParser()
            saxParser.parse(cleanStream, handler)
        } catch (e: GpxParseException) {
            throw e
        } catch (e: Exception) {
            throw GpxParseException("Invalid GPX XML structure: ${e.message}", e)
        }

        val rootLocal = handler.rootElementLocalName
            ?: throw GpxParseException("Empty GPX document")
        if (!rootLocal.equals("gpx", ignoreCase = true)) {
            throw GpxParseException("Root XML element is <$rootLocal>, expected <gpx>")
        }

        val chosenSamples = if (handler.trackSamples.isNotEmpty()) {
            handler.trackSamples
        } else {
            handler.routeFallbackSamples
        }
        if (chosenSamples.size < 2) {
            throw GpxParseException("GPX file contains fewer than 2 valid track points")
        }

        val detectedMode = detectSkiMode(
            pisteLabModeRaw = handler.pisteLabModeRaw,
            trackTypeRaw = handler.trackTypeRaw,
            trackName = handler.trackName,
            metadataName = handler.metadataName
        )
        val anchorStartMs = handler.metadataTimeMs ?: fallbackStartEpochMs
        val points = normalizeSamplesToTrackPoints(
            samples = chosenSamples,
            sessionId = targetSessionId,
            fallbackStartEpochMs = anchorStartMs
        )

        if (points.size < 2) {
            throw GpxParseException("GPX file contains fewer than 2 usable coordinates")
        }

        return ParsedGpxTrack(
            title = handler.trackName ?: handler.metadataName,
            detectedMode = detectedMode,
            points = points
        )
    }

    private data class RawGpxSample(
        val latitude: Double,
        val longitude: Double,
        val elevationMeters: Double?,
        val timestampEpochMs: Long?,
        val heartRateBpm: Int?,
        val pisteLabSpeedMps: Float?,
        val explicitSpeedMps: Float?,
        val accuracyMeters: Float?,
        val pressureHpa: Float?,
        val explicitState: ActivityState
    )

    private class GpxSaxHandler : DefaultHandler() {
        var rootElementLocalName: String? = null
        var metadataName: String? = null
        var metadataTimeMs: Long? = null
        var trackName: String? = null
        var trackTypeRaw: String? = null
        var pisteLabModeRaw: String? = null

        val trackSamples = ArrayList<RawGpxSample>(1024)
        val routeFallbackSamples = ArrayList<RawGpxSample>()

        private val elementStack = ArrayList<String>(12)
        private val textBuffer = StringBuilder(64)

        // Active <trkpt> or <rtept> builder state
        private var inPoint = false
        private var pointIsRoute = false
        private var ptLat = Double.NaN
        private var ptLon = Double.NaN
        private var ptEle: Double? = null
        private var ptTimeMs: Long? = null
        private var ptDirectSpeed: Float? = null
        private var ptPisteLabSpeed: Float? = null
        private var ptExtSpeed: Float? = null
        private var ptAccuracyMeters: Float? = null
        private var ptPressureHpa: Float? = null
        private var ptHeartRate: Int? = null
        private var ptRawState: ActivityState = ActivityState.UNKNOWN
        private var extensionsDepth = 0

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource {
            // Hardening against external entity resolution (XXE) on all XML engines
            return InputSource(StringReader(""))
        }

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes?
        ) {
            val tag = resolveLocalName(localName, qName)
            if (rootElementLocalName == null) {
                rootElementLocalName = tag
            }
            elementStack.add(tag)
            textBuffer.setLength(0)

            val depth = elementStack.size
            val parentTag = if (depth >= 2) elementStack[depth - 2] else null

            if ((tag == "trkpt" && parentTag == "trkseg") || (tag == "rtept" && parentTag == "rte")) {
                inPoint = true
                pointIsRoute = (tag == "rtept")
                ptLat = parseAttributeDouble(attributes, "lat")
                ptLon = parseAttributeDouble(attributes, "lon")
                ptEle = null
                ptTimeMs = null
                ptDirectSpeed = null
                ptPisteLabSpeed = null
                ptExtSpeed = null
                ptAccuracyMeters = null
                ptPressureHpa = null
                ptHeartRate = null
                ptRawState = ActivityState.UNKNOWN
                extensionsDepth = 0
            } else if (inPoint && tag == "extensions") {
                extensionsDepth += 1
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (length > 0) {
                textBuffer.append(ch, start, length)
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = resolveLocalName(localName, qName)
            val text = textBuffer.toString().trim()
            val depth = elementStack.size
            val parentTag = if (depth >= 2) elementStack[depth - 2] else null

            if (inPoint) {
                when {
                    (tag == "trkpt" && !pointIsRoute) || (tag == "rtept" && pointIsRoute) -> {
                        if (ptLat.isFinite() &&
                            ptLon.isFinite() &&
                            ptLat in -90.0..90.0 &&
                            ptLon in -180.0..180.0
                        ) {
                            val sample = RawGpxSample(
                                latitude = ptLat,
                                longitude = ptLon,
                                elevationMeters = ptEle,
                                timestampEpochMs = ptTimeMs,
                                heartRateBpm = ptHeartRate,
                                pisteLabSpeedMps = ptPisteLabSpeed,
                                explicitSpeedMps = ptDirectSpeed ?: ptExtSpeed,
                                accuracyMeters = ptAccuracyMeters,
                                pressureHpa = ptPressureHpa,
                                explicitState = ptRawState
                            )
                            if (pointIsRoute) {
                                routeFallbackSamples.add(sample)
                            } else {
                                trackSamples.add(sample)
                            }
                        }
                        inPoint = false
                        extensionsDepth = 0
                    }

                    tag == "extensions" && extensionsDepth > 0 -> {
                        extensionsDepth -= 1
                    }

                    extensionsDepth > 0 && text.isNotEmpty() -> {
                        val isPisteLabNs = uri.equals(PISTELAB_GPX_NAMESPACE, ignoreCase = true) ||
                            qName?.startsWith("pistelab:", ignoreCase = true) == true
                        when (tag) {
                            "hr", "heartrate" -> {
                                if (ptHeartRate == null) {
                                    ptHeartRate = text.toIntOrNull()?.takeIf { it in 25..260 }
                                }
                            }
                            "speed" -> {
                                val parsed = text.toFloatOrNull()
                                    ?.takeIf { it.isFinite() && it in 0f..MAX_EXPLICIT_GPX_SPEED_MPS }
                                if (parsed != null) {
                                    if (isPisteLabNs) {
                                        ptPisteLabSpeed = parsed
                                    } else if (ptExtSpeed == null) {
                                        ptExtSpeed = parsed
                                    }
                                }
                            }
                            "accuracy", "hacc" -> {
                                val parsed = text.toFloatOrNull()
                                    ?.takeIf { it.isFinite() && it in MIN_GPX_ACCURACY_METERS..MAX_GPX_ACCURACY_METERS }
                                if (parsed != null && (isPisteLabNs || ptAccuracyMeters == null)) {
                                    ptAccuracyMeters = parsed
                                }
                            }
                            "pressure" -> {
                                val parsed = text.toFloatOrNull()
                                    ?.takeIf { it.isFinite() && it in MIN_GPX_PRESSURE_HPA..MAX_GPX_PRESSURE_HPA }
                                if (parsed != null && (isPisteLabNs || ptPressureHpa == null)) {
                                    ptPressureHpa = parsed
                                }
                            }
                            "segmenttype" -> {
                                if (ptRawState == ActivityState.UNKNOWN) {
                                    ptRawState = ActivityState.fromDbValue(text)
                                }
                            }
                        }
                    }

                    extensionsDepth == 0 && (parentTag == "trkpt" || parentTag == "rtept") && text.isNotEmpty() -> {
                        when (tag) {
                            "ele" -> ptEle = text.toDoubleOrNull()?.takeIf { it.isFinite() }
                            "time" -> ptTimeMs = parseIsoEpochMillisOrNull(text)
                            "speed" -> ptDirectSpeed = text.toFloatOrNull()
                                ?.takeIf { it.isFinite() && it in 0f..MAX_EXPLICIT_GPX_SPEED_MPS }
                        }
                    }
                }
            } else if (text.isNotEmpty()) {
                val grandParentTag = if (depth >= 3) elementStack[depth - 3] else null
                when (parentTag) {
                    "metadata" -> {
                        if (tag == "name" && metadataName == null) {
                            metadataName = text
                        } else if (tag == "time" && metadataTimeMs == null) {
                            metadataTimeMs = parseIsoEpochMillisOrNull(text)
                        }
                    }
                    "trk" -> {
                        if (tag == "name" && trackName == null) {
                            trackName = text
                        } else if (tag == "type" && trackTypeRaw == null) {
                            trackTypeRaw = text
                        }
                    }
                    "rte" -> {
                        if (tag == "name" && trackName == null) {
                            trackName = text
                        }
                    }
                    "extensions" -> {
                        val isPisteLabNs = uri.equals(PISTELAB_GPX_NAMESPACE, ignoreCase = true) ||
                            qName?.startsWith("pistelab:", ignoreCase = true) == true
                        if (tag == "mode" &&
                            pisteLabModeRaw == null &&
                            (isPisteLabNs || grandParentTag == "trk" || grandParentTag == "metadata")
                        ) {
                            pisteLabModeRaw = text
                        }
                    }
                }
            }

            if (elementStack.isNotEmpty()) {
                elementStack.removeAt(elementStack.lastIndex)
            }
            textBuffer.setLength(0)
        }

        private fun resolveLocalName(localName: String?, qName: String?): String {
            val raw = when {
                !localName.isNullOrBlank() -> localName
                !qName.isNullOrBlank() -> qName.substringAfter(':', qName)
                else -> ""
            }
            return raw.lowercase(Locale.ROOT)
        }

        private fun parseAttributeDouble(attributes: Attributes?, name: String): Double {
            if (attributes == null) return Double.NaN
            val direct = attributes.getValue(name) ?: attributes.getValue("", name)
            return direct?.trim()?.toDoubleOrNull() ?: Double.NaN
        }
    }

    private fun stripLeadingUtf8Bom(inputStream: InputStream): InputStream {
        val buffered = if (inputStream.markSupported()) inputStream else BufferedInputStream(inputStream)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        val b2 = buffered.read()
        if (b0 == 0xEF && b1 == 0xBB && b2 == 0xBF) {
            return buffered
        }
        buffered.reset()
        return buffered
    }

    private fun createSecureSaxParserFactory(): SAXParserFactory {
        return SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isXIncludeAware = false }
        }
    }

    private fun normalizeSamplesToTrackPoints(
        samples: List<RawGpxSample>,
        sessionId: String,
        fallbackStartEpochMs: Long
    ): List<TrackPoint> {
        val firstValidElevation = samples.firstNotNullOfOrNull { it.elevationMeters } ?: 0.0
        val hasTimestamps = samples.count { it.timestampEpochMs != null } >= samples.size / 2

        val working = if (hasTimestamps) {
            samples.filter { it.timestampEpochMs != null }
                .sortedBy { it.timestampEpochMs }
        } else {
            samples
        }

        if (working.isEmpty()) return emptyList()

        val out = ArrayList<TrackPoint>(working.size)
        var lastTimestampMs = working.first().timestampEpochMs ?: fallbackStartEpochMs
        var lastElevation = working.first().elevationMeters ?: firstValidElevation
        var blockStartIdx = 0
        var kinematicAnchorIdx = 0

        for (idx in working.indices) {
            val s = working[idx]
            val ele = s.elevationMeters ?: lastElevation
            lastElevation = ele
            val resolvedAccuracyM = s.accuracyMeters ?: DEFAULT_IMPORTED_ACCURACY_METERS

            if (idx == 0) {
                val explicitSpeed = s.pisteLabSpeedMps ?: s.explicitSpeedMps
                val hasExternalDoppler = s.pisteLabSpeedMps == null && s.explicitSpeedMps != null
                out.add(
                    TrackPoint(
                        sessionId = sessionId,
                        timestampEpochMs = lastTimestampMs,
                        latitude = s.latitude,
                        longitude = s.longitude,
                        gpsAltitudeMeters = ele,
                        fusedAltitudeMeters = ele,
                        horizontalAccuracyMeters = resolvedAccuracyM,
                        speedMps = explicitSpeed ?: 0f,
                        bearingDeg = 0f,
                        pressureHpa = s.pressureHpa,
                        verticalSpeedMps = 0f,
                        slopeDeg = 0f,
                        rawState = s.explicitState,
                        heartRateBpm = s.heartRateBpm,
                        hasDopplerSpeed = hasExternalDoppler
                    )
                )
                continue
            }

            val prev = out.last()
            val horizMeters = GeoMath.haversineDistanceMeters(
                prev.latitude,
                prev.longitude,
                s.latitude,
                s.longitude
            )
            val deltaAlt = ele - prev.gpsAltitudeMeters

            val resolvedTimestampMs: Long = if (hasTimestamps && s.timestampEpochMs != null) {
                val candidate = s.timestampEpochMs
                if (candidate <= lastTimestampMs) {
                    // Duplicate timestamp in external GPX export -> skip duplicate fix
                    continue
                }
                candidate
            } else {
                // Timeless static route GPX -> estimate realistic ski/ascent dt from 3D displacement
                val syntheticSpeedMps = when {
                    deltaAlt < -0.3 -> 9.0 // Downhill skiing ~32.4 km/h
                    deltaAlt > 0.3 -> 3.0 // Chairlift / climb
                    else -> 4.5
                }
                val dist3d = GeoMath.distance3dMeters(horizMeters, prev.gpsAltitudeMeters, ele)
                val stepMs = max(1_000L, ((dist3d / syntheticSpeedMps) * 1_000.0).toLong())
                lastTimestampMs + stepMs
            }

            val stepDtMs = resolvedTimestampMs - lastTimestampMs
            val dtSec = (stepDtMs / 1_000.0).coerceAtLeast(0.1)

            // Compute fallback kinematic GPX speed strictly from horizontal 2D displacement over a
            // >= 1.0 s window (immune to raw <ele> glitches and sub-second GPS jitter amplification);
            // true 3D slope-tangent speed is refined later by ElevationFilter RTS.
            val kinematicSpeedMps: Float = when {
                stepDtMs > MAX_KINEMATIC_GAP_MS -> 0f
                stepDtMs >= MIN_KINEMATIC_SPEED_WINDOW_MS -> {
                    kinematicAnchorIdx = out.lastIndex
                    (horizMeters / dtSec).toFloat()
                }
                else -> {
                    if (kinematicAnchorIdx < blockStartIdx) {
                        kinematicAnchorIdx = blockStartIdx
                    }
                    while (kinematicAnchorIdx + 1 < out.size &&
                        resolvedTimestampMs - out[kinematicAnchorIdx + 1].timestampEpochMs >= MIN_KINEMATIC_SPEED_WINDOW_MS
                    ) {
                        kinematicAnchorIdx += 1
                    }
                    val anchor = out[kinematicAnchorIdx]
                    val anchorDtMs = resolvedTimestampMs - anchor.timestampEpochMs
                    if (anchorDtMs in MIN_KINEMATIC_SPEED_WINDOW_MS..MAX_KINEMATIC_GAP_MS) {
                        val chordMeters = GeoMath.haversineDistanceMeters(
                            anchor.latitude,
                            anchor.longitude,
                            s.latitude,
                            s.longitude
                        )
                        (chordMeters / (anchorDtMs / 1_000.0)).toFloat()
                    } else {
                        prev.speedMps.coerceIn(0f, MAX_EXPLICIT_GPX_SPEED_MPS)
                    }
                }
            }

            val speedMps = s.pisteLabSpeedMps ?: s.explicitSpeedMps ?: kinematicSpeedMps
            val hasExternalDoppler = s.pisteLabSpeedMps == null && s.explicitSpeedMps != null
            val bearing = if (horizMeters > 0.3) {
                GeoMath.bearingDegrees(prev.latitude, prev.longitude, s.latitude, s.longitude)
            } else {
                prev.bearingDeg
            }

            lastTimestampMs = resolvedTimestampMs
            out.add(
                TrackPoint(
                    sessionId = sessionId,
                    timestampEpochMs = resolvedTimestampMs,
                    latitude = s.latitude,
                    longitude = s.longitude,
                    gpsAltitudeMeters = ele,
                    fusedAltitudeMeters = ele,
                    horizontalAccuracyMeters = resolvedAccuracyM,
                    speedMps = speedMps,
                    bearingDeg = bearing,
                    pressureHpa = s.pressureHpa,
                    verticalSpeedMps = (deltaAlt / dtSec).toFloat(),
                    slopeDeg = 0f,
                    rawState = s.explicitState,
                    heartRateBpm = s.heartRateBpm,
                    hasDopplerSpeed = hasExternalDoppler
                )
            )
            if (stepDtMs > MAX_KINEMATIC_GAP_MS) {
                blockStartIdx = out.lastIndex
                kinematicAnchorIdx = blockStartIdx
            }
        }

        return out
    }

    private fun detectSkiMode(
        pisteLabModeRaw: String?,
        trackTypeRaw: String?,
        trackName: String?,
        metadataName: String?
    ): SkiMode {
        val explicitPisteLab = pisteLabModeRaw?.trim()
        if (!explicitPisteLab.isNullOrEmpty()) {
            val matched = SkiMode.entries.firstOrNull {
                it.dbValue.equals(explicitPisteLab, ignoreCase = true)
            }
            if (matched != null) return matched
        }

        val normalizedType = trackTypeRaw?.trim()?.lowercase(Locale.ROOT)
        when (normalizedType) {
            GpxGenerator.STRAVA_GPX_TYPE_BACKCOUNTRY_SKI,
            "backcountryski", "backcountry_ski", "backcountry ski", "skitour", "ski_tour" -> {
                return SkiMode.SKITOUR
            }
            "snowboard", "snowboarding" -> return SkiMode.SNOWBOARD
            "telemark", "telemarkski", "telemark_ski" -> return SkiMode.TELEMARK
            "nordicski", "nordic_ski", "nordic ski", "cross_country", "cross_country_skiing",
            "crosscountry", "xc_ski", "xcski" -> return SkiMode.CROSS_COUNTRY
            "snowshoe", "snowshoeing" -> return SkiMode.SNOWSHOE
            GpxGenerator.STRAVA_GPX_TYPE_ALPINE_SKI,
            "alpineski", "alpine_ski", "alpine ski", "alpine" -> return SkiMode.ALPINE
        }

        val combined = listOfNotNull(trackTypeRaw, trackName, metadataName)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        return when {
            listOf("snowboard").any { combined.contains(it) } -> SkiMode.SNOWBOARD
            listOf("telemark").any { combined.contains(it) } -> SkiMode.TELEMARK
            listOf("snowshoe").any { combined.contains(it) } -> SkiMode.SNOWSHOE
            listOf("nordic", "cross-country", "cross country", "cross_country", "xc ski")
                .any { combined.contains(it) } -> SkiMode.CROSS_COUNTRY
            listOf("backcountry", "skitour", "ski_tour", "skialp", "randonn", "skinning")
                .any { combined.contains(it) } -> SkiMode.SKITOUR
            else -> SkiMode.ALPINE
        }
    }

    companion object {
        private const val PISTELAB_GPX_NAMESPACE = "https://pistelab.app/gpx/1"
        private const val DEFAULT_IMPORTED_ACCURACY_METERS = 5.0f
        private const val DEFAULT_SYNTHETIC_START_EPOCH_MS = 1_738_396_800_000L
        private const val MIN_KINEMATIC_SPEED_WINDOW_MS = 1_000L
        private const val MAX_KINEMATIC_GAP_MS = 15_000L
        private const val MAX_EXPLICIT_GPX_SPEED_MPS = 50.0f
        private const val MIN_GPX_ACCURACY_METERS = 0.5f
        private const val MAX_GPX_ACCURACY_METERS = 500.0f
        private const val MIN_GPX_PRESSURE_HPA = 300.0f
        private const val MAX_GPX_PRESSURE_HPA = 1_100.0f

        internal fun parseIsoEpochMillisOrNull(rawText: String): Long? {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return null
            runCatching { return Instant.parse(trimmed).toEpochMilli() }
            runCatching { return OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
            runCatching {
                return LocalDateTime.parse(trimmed).toInstant(ZoneOffset.UTC).toEpochMilli()
            }
            return null
        }
    }
}
