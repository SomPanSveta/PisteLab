package app.pistelab.android.domain.export

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.time.Instant
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource

class GpxGeneratorTest {

    private val generator = GpxGenerator()
    private val bratislavaZone = ZoneId.of("Europe/Bratislava")
    private val baseEpochMs = 1_765_353_600_000L // 2025-12-10T08:00:00Z

    @Test
    fun `generates valid GPX 1_1 XML escapes special chars and uses fusedAltitudeMeters and hr`() {
        val rawResortTitle = "Jasná & Chopok \"Sever\" <Run '1'>"
        val session = sampleSession(
            id = "s-xml",
            title = "Fallback Title",
            resortName = rawResortTitle
        )
        val pointWithHr = samplePoint(
            offsetSec = 10,
            lat = 48.9432101,
            lon = 19.5912304,
            gpsAlt = 2018.9,
            fusedAlt = 1995.4,
            rawState = ActivityState.SKIING,
            segmentId = "seg-run-1",
            heartRateBpm = 158
        )
        val pointWithoutHr = samplePoint(
            offsetSec = 20,
            lat = 48.9450000,
            lon = 19.5920000,
            gpsAlt = 1970.0,
            fusedAlt = 1962.8,
            rawState = ActivityState.SKIING,
            segmentId = "seg-run-1",
            heartRateBpm = null
        )
        val segment = sampleSegment(
            id = "seg-run-1",
            orderIndex = 0,
            type = SegmentType.SKIING,
            runNumber = 1,
            startOffsetSec = 10,
            endOffsetSec = 20
        )

        val gpx = generator.generate(
            session = session,
            points = listOf(pointWithoutHr, pointWithHr), // deliberately unsorted input
            segments = listOf(segment),
            mode = GpxExportMode.FULL_DAY,
            zoneId = bratislavaZone
        )

        assertEquals(2, gpx.exportedPointCount)
        assertEquals(1, gpx.exportedSegmentCount)
        assertTrue(gpx.xmlContent.contains("creator=\"PisteLab Android\""))
        assertTrue(gpx.xmlContent.contains("&amp;"))
        assertTrue(gpx.xmlContent.contains("&quot;"))
        assertTrue(gpx.xmlContent.contains("&lt;"))
        assertTrue(gpx.xmlContent.contains("&gt;"))
        assertTrue(gpx.xmlContent.contains("&apos;"))

        val dom = parseXml(gpx.xmlContent)
        assertEquals("gpx", dom.documentElement.localName)
        assertEquals("1.1", dom.documentElement.getAttribute("version"))
        assertEquals("PisteLab Android", dom.documentElement.getAttribute("creator"))

        val nameNodes = dom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "name")
        assertEquals(2, nameNodes.length)
        assertEquals(rawResortTitle, nameNodes.item(0).textContent)
        assertEquals(rawResortTitle, nameNodes.item(1).textContent)

        val trkpts = dom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkpt")
        assertEquals(2, trkpts.length)

        val firstPtEl = trkpts.item(0) as Element
        assertEquals("48.9432101", firstPtEl.getAttribute("lat"))
        assertEquals("19.5912304", firstPtEl.getAttribute("lon"))

        val firstEle = firstPtEl.getElementsByTagNameNS(
            "http://www.topografix.com/GPX/1/1",
            "ele"
        ).item(0).textContent
        assertEquals("1995.4", firstEle)

        val firstTime = firstPtEl.getElementsByTagNameNS(
            "http://www.topografix.com/GPX/1/1",
            "time"
        ).item(0).textContent
        assertEquals(Instant.ofEpochMilli(baseEpochMs + 10_000L).toString(), firstTime)

        val hrNodesFirst = firstPtEl.getElementsByTagNameNS(
            "http://www.garmin.com/xmlschemas/TrackPointExtension/v2",
            "hr"
        )
        assertEquals(1, hrNodesFirst.length)
        assertEquals("158", hrNodesFirst.item(0).textContent)

        val gpxtpxSpeedFirst = firstPtEl.getElementsByTagNameNS(
            "http://www.garmin.com/xmlschemas/TrackPointExtension/v2",
            "speed"
        )
        assertEquals(1, gpxtpxSpeedFirst.length)
        assertEquals("14.00", gpxtpxSpeedFirst.item(0).textContent)

        val pistelabSpeedFirst = firstPtEl.getElementsByTagNameNS(
            "https://pistelab.app/gpx/1",
            "speed"
        )
        assertEquals(1, pistelabSpeedFirst.length)
        assertEquals("14.00", pistelabSpeedFirst.item(0).textContent)

        val pistelabAccuracyFirst = firstPtEl.getElementsByTagNameNS(
            "https://pistelab.app/gpx/1",
            "accuracy"
        )
        assertEquals(1, pistelabAccuracyFirst.length)
        assertEquals("3.5", pistelabAccuracyFirst.item(0).textContent)

        val pistelabPressureFirst = firstPtEl.getElementsByTagNameNS(
            "https://pistelab.app/gpx/1",
            "pressure"
        )
        assertEquals(1, pistelabPressureFirst.length)
        assertEquals("845.00", pistelabPressureFirst.item(0).textContent)

        val secondPtEl = trkpts.item(1) as Element
        val hrNodesSecond = secondPtEl.getElementsByTagNameNS(
            "http://www.garmin.com/xmlschemas/TrackPointExtension/v2",
            "hr"
        )
        assertEquals(0, hrNodesSecond.length)
        val gpxtpxSpeedSecond = secondPtEl.getElementsByTagNameNS(
            "http://www.garmin.com/xmlschemas/TrackPointExtension/v2",
            "speed"
        )
        assertEquals(1, gpxtpxSpeedSecond.length)
        assertEquals("14.00", gpxtpxSpeedSecond.item(0).textContent)
    }

    @Test
    fun `FULL_DAY exports single trkseg whereas SKIING_ONLY writes separate trkseg per valid run`() {
        val session = sampleSession(id = "s-modes")
        val segments = listOf(
            sampleSegment("seg-queue", 0, SegmentType.QUEUE, null, 0, 10),
            sampleSegment("seg-lift-1", 1, SegmentType.LIFT, null, 20, 40),
            sampleSegment("seg-run-1", 2, SegmentType.SKIING, 1, 50, 70),
            sampleSegment("seg-lift-2", 3, SegmentType.LIFT, null, 80, 100),
            sampleSegment("seg-run-2", 4, SegmentType.SKIING, 2, 110, 130),
            sampleSegment("seg-short-transfer", 5, SegmentType.SKIING, null, 140, 145),
            sampleSegment("seg-lodge", 6, SegmentType.IDLE, null, 150, 160)
        )

        val points = listOf(
            samplePoint(offsetSec = 5, fusedAlt = 1100.0, segmentId = "seg-queue", rawState = ActivityState.QUEUE),
            samplePoint(offsetSec = 25, fusedAlt = 1400.0, segmentId = "seg-lift-1", rawState = ActivityState.LIFT),
            samplePoint(offsetSec = 35, fusedAlt = 1800.0, segmentId = "seg-lift-1", rawState = ActivityState.LIFT),
            samplePoint(offsetSec = 55, fusedAlt = 1790.0, segmentId = "seg-run-1", rawState = ActivityState.SKIING),
            samplePoint(offsetSec = 65, fusedAlt = 1350.0, segmentId = "seg-run-1", rawState = ActivityState.SKIING),
            samplePoint(offsetSec = 90, fusedAlt = 1750.0, segmentId = "seg-lift-2", rawState = ActivityState.LIFT),
            samplePoint(offsetSec = 115, fusedAlt = 1740.0, segmentId = "seg-run-2", rawState = ActivityState.SKIING),
            samplePoint(offsetSec = 125, fusedAlt = 1250.0, segmentId = "seg-run-2", rawState = ActivityState.SKIING),
            samplePoint(offsetSec = 142, fusedAlt = 1245.0, segmentId = "seg-short-transfer", rawState = ActivityState.SKIING),
            samplePoint(offsetSec = 155, fusedAlt = 1245.0, segmentId = "seg-lodge", rawState = ActivityState.IDLE)
        )

        val fullDoc = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.FULL_DAY,
            zoneId = bratislavaZone
        )
        assertEquals(1, fullDoc.exportedSegmentCount)
        assertEquals(10, fullDoc.exportedPointCount)
        val fullDom = parseXml(fullDoc.xmlContent)
        assertEquals(
            1,
            fullDom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkseg").length
        )

        val runsDoc = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.SKIING_ONLY,
            zoneId = bratislavaZone
        )
        assertEquals(2, runsDoc.exportedSegmentCount)
        assertEquals(4, runsDoc.exportedPointCount)

        val runsDom = parseXml(runsDoc.xmlContent)
        val trksegs = runsDom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkseg")
        assertEquals(2, trksegs.length)

        val firstSegPts = (trksegs.item(0) as Element)
            .getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkpt")
        val secondSegPts = (trksegs.item(1) as Element)
            .getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkpt")
        assertEquals(2, firstSegPts.length)
        assertEquals(2, secondSegPts.length)

        assertFalse(runsDoc.xmlContent.contains("<pistelab:segmentType>LIFT</pistelab:segmentType>"))
        assertFalse(runsDoc.xmlContent.contains("<pistelab:segmentType>QUEUE</pistelab:segmentType>"))
        assertFalse(runsDoc.xmlContent.contains("<pistelab:segmentType>IDLE</pistelab:segmentType>"))
    }

    @Test
    fun `respects active trimStartTimeMs and trimEndTimeMs and builds deterministic filenames`() {
        val trimStart = baseEpochMs + 20_000L
        val trimEnd = baseEpochMs + 80_000L
        val session = sampleSession(
            id = "s-trim",
            trimStartTimeMs = trimStart,
            trimEndTimeMs = trimEnd
        )

        val segments = listOf(
            sampleSegment("seg-run-1", 0, SegmentType.SKIING, 1, 10, 50),
            sampleSegment("seg-car-end", 1, SegmentType.SKIING, 2, 70, 120)
        )
        val points = listOf(
            samplePoint(offsetSec = 10, fusedAlt = 1900.0, segmentId = "seg-run-1"),
            samplePoint(offsetSec = 20, fusedAlt = 1850.0, segmentId = "seg-run-1"),
            samplePoint(offsetSec = 45, fusedAlt = 1600.0, segmentId = "seg-run-1"),
            samplePoint(offsetSec = 75, fusedAlt = 1200.0, segmentId = "seg-car-end"),
            samplePoint(offsetSec = 95, fusedAlt = 900.0, segmentId = "seg-car-end"),
            samplePoint(offsetSec = 115, fusedAlt = 880.0, segmentId = "seg-car-end")
        )

        val fullTrimmed = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.FULL_DAY,
            zoneId = bratislavaZone
        )
        assertEquals(3, fullTrimmed.exportedPointCount)
        assertEquals("pistelab_2025-12-10_full.gpx", fullTrimmed.fileName)

        val runsTrimmed = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.SKIING_ONLY,
            zoneId = bratislavaZone
        )
        assertEquals(3, runsTrimmed.exportedPointCount)
        assertEquals(2, runsTrimmed.exportedSegmentCount)
        assertEquals("pistelab_2025-12-10_runs.gpx", runsTrimmed.fileName)

        val dom = parseXml(fullTrimmed.xmlContent)
        val timeNodes = dom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "time")
        // Index 0 is <metadata><time>, remaining are <trkpt><time>
        assertEquals(Instant.ofEpochMilli(trimStart).toString(), timeNodes.item(0).textContent)
        for (idx in 1 until timeNodes.length) {
            val ptEpochMs = Instant.parse(timeNodes.item(idx).textContent).toEpochMilli()
            assertTrue(ptEpochMs in trimStart..trimEnd)
        }
    }

    @Test
    fun `emits Strava numeric type codes 2 for ALPINE and 3 for SKITOUR plus trk name desc and metadata time`() {
        val points = listOf(
            samplePoint(offsetSec = 5, fusedAlt = 1800.0),
            samplePoint(offsetSec = 25, fusedAlt = 1650.0)
        )
        val seg = sampleSegment("seg-1", 0, SegmentType.SKIING, 1, 0, 30)

        val alpineSession = sampleSession(
            id = "s-alpine",
            title = "Jasná Chopok",
            resortName = "Jasná & Chopok"
        ).copy(mode = SkiMode.ALPINE)

        val alpineDoc = generator.generate(
            session = alpineSession,
            points = points,
            segments = listOf(seg),
            mode = GpxExportMode.SKIING_ONLY,
            zoneId = bratislavaZone,
            trackDescription = "Ski distance: 12.40 km & <Drop 2450 m>"
        )
        val alpineDom = parseXml(alpineDoc.xmlContent)
        val trkEl = alpineDom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trk").item(0) as Element
        assertEquals(
            "Jasná & Chopok",
            trkEl.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "name").item(0).textContent
        )
        assertEquals(
            "Ski distance: 12.40 km & <Drop 2450 m>",
            trkEl.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "desc").item(0).textContent
        )
        assertEquals(
            "2",
            trkEl.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "type").item(0).textContent
        )
        val metadataEl = alpineDom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "metadata").item(0) as Element
        assertEquals(
            Instant.ofEpochMilli(baseEpochMs + 5_000L).toString(),
            metadataEl.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "time").item(0).textContent
        )
        assertEquals(
            "PisteLab_2025-12-10_0900_runs.gpx",
            generator.buildPublicDownloadsFileName(alpineSession, GpxExportMode.SKIING_ONLY, bratislavaZone)
        )
        assertEquals(
            "PisteLab_2025-12-10_0900_full.gpx",
            generator.buildPublicDownloadsFileName(alpineSession, GpxExportMode.FULL_DAY, bratislavaZone)
        )

        val skitourSession = alpineSession.copy(id = "s-tour", mode = SkiMode.SKITOUR)
        val skitourDoc = generator.generate(
            session = skitourSession,
            points = points,
            segments = listOf(seg),
            mode = GpxExportMode.FULL_DAY,
            zoneId = bratislavaZone
        )
        val skitourDom = parseXml(skitourDoc.xmlContent)
        val skitourTrk = skitourDom.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trk").item(0) as Element
        assertEquals(
            "3",
            skitourTrk.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "type").item(0).textContent
        )
        // Round-trip GpxParser mode recognition for <type>3</type>
        assertEquals(
            SkiMode.SKITOUR,
            GpxParser().parseXml(skitourDoc.xmlContent, targetSessionId = "rt").detectedMode
        )
    }

    @Test
    fun `encodePayloadForStrava keeps plain GPX under limit and auto GZIP compresses when exceeding limit`() {
        val session = sampleSession(id = "s-gzip")
        val points = (1..25).map { idx ->
            samplePoint(offsetSec = idx * 2L, fusedAlt = 2000.0 - idx * 5.0)
        }
        val doc = generator.generate(
            session = session,
            points = points,
            segments = emptyList(),
            mode = GpxExportMode.FULL_DAY,
            zoneId = bratislavaZone
        )

        val plainPayload = generator.encodePayloadForStrava(
            document = doc,
            preferredFileName = "PisteLab_2025-12-10_0900_full.gpx"
        )
        assertFalse(plainPayload.isGzipCompressed)
        assertEquals("PisteLab_2025-12-10_0900_full.gpx", plainPayload.fileName)
        assertEquals(GpxGenerator.MIME_TYPE_GPX, plainPayload.mimeType)

        // Force gzip threshold below document UTF-8 byte length
        val gzPayload = generator.encodePayloadForStrava(
            document = doc,
            preferredFileName = "PisteLab_2025-12-10_0900_full.gpx",
            maxUncompressedBytes = 256
        )
        assertTrue(gzPayload.isGzipCompressed)
        assertEquals("PisteLab_2025-12-10_0900_full.gpx.gz", gzPayload.fileName)
        assertEquals(GpxGenerator.MIME_TYPE_GZIP, gzPayload.mimeType)
        assertTrue(gzPayload.bytes.size < plainPayload.bytes.size)

        val decompressedXml = GZIPInputStream(ByteArrayInputStream(gzPayload.bytes))
            .bufferedReader(Charsets.UTF_8)
            .readText()
        assertEquals(doc.xmlContent, decompressedXml)

        assertThrows(GpxPayloadTooLargeException::class.java) {
            generator.encodePayloadForStrava(
                document = doc,
                maxUncompressedBytes = 64,
                maxCompressedBytes = 32
            )
        }
    }

    private fun parseXml(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    }

    private fun sampleSession(
        id: String,
        title: String = "Chopok Ski Day",
        resortName: String? = null,
        trimStartTimeMs: Long? = null,
        trimEndTimeMs: Long? = null
    ) = SkiSession(
        id = id,
        title = title,
        resortName = resortName,
        startTimeEpochMs = baseEpochMs,
        endTimeEpochMs = baseEpochMs + 3_600_000L,
        isRecording = false,
        trimStartTimeMs = trimStartTimeMs,
        trimEndTimeMs = trimEndTimeMs
    )

    private fun samplePoint(
        offsetSec: Long,
        lat: Double = 48.94321,
        lon: Double = 19.59123,
        gpsAlt: Double = 1500.0,
        fusedAlt: Double = 1500.0,
        rawState: ActivityState = ActivityState.SKIING,
        segmentId: String? = null,
        heartRateBpm: Int? = null
    ) = TrackPoint(
        sessionId = "s",
        timestampEpochMs = baseEpochMs + offsetSec * 1_000L,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = gpsAlt,
        fusedAltitudeMeters = fusedAlt,
        horizontalAccuracyMeters = 3.5f,
        speedMps = 14.0f,
        bearingDeg = 180f,
        pressureHpa = 845f,
        verticalSpeedMps = -2.5f,
        slopeDeg = 18f,
        rawState = rawState,
        segmentId = segmentId,
        heartRateBpm = heartRateBpm
    )

    private fun sampleSegment(
        id: String,
        orderIndex: Int,
        type: SegmentType,
        runNumber: Int?,
        startOffsetSec: Long,
        endOffsetSec: Long
    ) = SessionSegment(
        id = id,
        sessionId = "s",
        orderIndex = orderIndex,
        runNumber = runNumber,
        type = type,
        startTimeEpochMs = baseEpochMs + startOffsetSec * 1_000L,
        endTimeEpochMs = baseEpochMs + endOffsetSec * 1_000L,
        distanceMeters = 1_200.0,
        elevationGainMeters = 0.0,
        elevationLossMeters = 320.0,
        maxSpeedMps = 21.0f,
        avgSpeedMps = 13.5f,
        maxSlopeDeg = 26f,
        avgSlopeDeg = 16f
    )
}
