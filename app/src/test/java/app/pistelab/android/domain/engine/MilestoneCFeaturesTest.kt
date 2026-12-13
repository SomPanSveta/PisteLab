package app.pistelab.android.domain.engine

import app.pistelab.android.data.remote.group.GroupSyncConnectionState
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.PhotoPinMatchSource
import app.pistelab.android.domain.model.TrackPoint
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MilestoneCFeaturesTest {

    private fun samplePoints(): List<TrackPoint> = listOf(
        TrackPoint(
            sessionId = "s1",
            timestampEpochMs = 1_700_000_000_000L,
            latitude = 48.9436,
            longitude = 19.5931,
            gpsAltitudeMeters = 1950.0,
            fusedAltitudeMeters = 1950.0,
            horizontalAccuracyMeters = 5f,
            speedMps = 12f,
            bearingDeg = 180f,
            verticalSpeedMps = -2f,
            slopeDeg = 18f,
            rawState = ActivityState.SKIING
        ),
        TrackPoint(
            sessionId = "s1",
            timestampEpochMs = 1_700_000_300_000L,
            latitude = 48.9520,
            longitude = 19.5980,
            gpsAltitudeMeters = 1520.0,
            fusedAltitudeMeters = 1520.0,
            horizontalAccuracyMeters = 5f,
            speedMps = 14f,
            bearingDeg = 185f,
            verticalSpeedMps = -2.5f,
            slopeDeg = 20f,
            rawState = ActivityState.SKIING
        )
    )

    @Test
    fun `SessionPhotoMatcher prefers EXIF GPS when close to track`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p1",
                    contentUri = "content://media/1",
                    exifLatitude = 48.9440,
                    exifLongitude = 19.5935,
                    exifAltitudeMeters = 1940.0,
                    takenAtEpochMs = 1_700_000_050_000L
                )
            ),
            trackPoints = points
        )

        assertEquals(1, matches.size)
        val match = matches.single()
        assertEquals(PhotoPinMatchSource.EXIF_GPS, match.matchSource)
        assertEquals(48.9440, match.latitude, 1e-5)
        assertEquals(1940.0, match.altitudeMeters!!, 0.1)
    }

    @Test
    fun `SessionPhotoMatcher falls back to nearest timestamp within 15 minutes`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p2",
                    contentUri = "content://media/2",
                    exifLatitude = null,
                    exifLongitude = null,
                    exifAltitudeMeters = null,
                    takenAtEpochMs = 1_700_000_290_000L
                )
            ),
            trackPoints = points
        )

        assertEquals(1, matches.size)
        val match = matches.single()
        assertEquals(PhotoPinMatchSource.TRACK_TIMESTAMP, match.matchSource)
        assertEquals(48.9520, match.latitude, 1e-5)
        assertEquals(1520.0, match.altitudeMeters!!, 0.1)
    }

    @Test
    fun `SessionPhotoMatcher rejects photo far from track in both space and time`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p3",
                    contentUri = "content://media/3",
                    exifLatitude = 46.5000,
                    exifLongitude = 11.3000,
                    exifAltitudeMeters = 1000.0,
                    takenAtEpochMs = 1_700_100_000_000L
                )
            ),
            trackPoints = points
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun `QrMatrixGenerator builds valid Version 2 QR with finder and timing patterns`() {
        val qr = QrMatrixGenerator.encode("pistelab://group/K7M9PX")

        // 23 UTF-8 bytes fits Version 2 (25x25, 34 data codewords)
        assertEquals(25, qr.size)
        assertEquals(25 * 25, qr.modules.size)

        // Top-left 7x7 finder outer border & 3x3 inner center
        assertTrue(qr.isDark(0, 0))
        assertTrue(qr.isDark(6, 0))
        assertTrue(qr.isDark(0, 6))
        assertTrue(qr.isDark(3, 3))
        assertFalse(qr.isDark(1, 1))

        // Top-right & bottom-left finder centers
        assertTrue(qr.isDark(25 - 4, 3))
        assertTrue(qr.isDark(3, 25 - 4))

        // Horizontal timing pattern alternating on row 6
        assertTrue(qr.isDark(8, 6))
        assertFalse(qr.isDark(9, 6))
        assertTrue(qr.isDark(10, 6))
    }

    @Test
    fun `GroupRoomCrypto encrypts with fresh IVs and rejects wrong room code or tampering`() {
        val roomCode = "K7M9PX"
        val plaintext = """{"memberId":"skier-1","displayName":"Ján Ľubomír","lat":48.9436,"lon":19.5931}"""

        val topic = GroupRoomCrypto.deriveRelayTopic(roomCode)
        assertTrue(topic.startsWith("pistelab-grp-"))
        assertFalse(topic.contains(roomCode))
        assertEquals(topic, GroupRoomCrypto.deriveRelayTopic(roomCode.lowercase()))
        assertNotEquals(topic, GroupRoomCrypto.deriveRelayTopic("A2B3C4"))

        val cipher1 = GroupRoomCrypto.encrypt(roomCode, plaintext)
        val cipher2 = GroupRoomCrypto.encrypt(roomCode, plaintext)
        assertTrue(cipher1.startsWith("pl1."))
        assertNotEquals(cipher1, cipher2, "Every beacon must use a fresh random GCM IV")
        assertFalse(cipher1.contains("48.9436"), "Relay wire payload must never expose coordinates")
        assertFalse(cipher1.contains("Ján"), "Relay wire payload must never expose member names")

        assertEquals(plaintext, GroupRoomCrypto.decrypt(roomCode, cipher1))
        assertEquals(plaintext, GroupRoomCrypto.decrypt(roomCode, cipher2))
        assertNull(GroupRoomCrypto.decrypt("WRONG9", cipher1))
        assertNull(GroupRoomCrypto.decrypt(roomCode, cipher1.dropLast(2) + "AA"))
    }

    @Test
    fun `HttpGroupLocationRepository syncs encrypted locations across two devices and removes member on leave`() = runTest {
        data class StoredMsg(val id: String, val topic: String, val body: String)

        val relayMessages = CopyOnWriteArrayList<StoredMsg>()
        val idCounter = AtomicInteger(0)
        val capturedWirePayloads = CopyOnWriteArrayList<String>()

        val fakeNtfyInterceptor = Interceptor { chain ->
            val req = chain.request()
            val segments = req.url.pathSegments
            val topic = segments.firstOrNull().orEmpty()

            if (req.method == "POST") {
                val buf = Buffer()
                req.body?.writeTo(buf)
                val rawBody = buf.readUtf8()
                capturedWirePayloads.add(rawBody)
                val msgId = "msg-${idCounter.incrementAndGet()}"
                relayMessages.add(StoredMsg(id = msgId, topic = topic, body = rawBody))
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"id":"$msgId","event":"message"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            } else {
                val since = req.url.queryParameter("since") ?: "all"
                val topicMsgs = relayMessages.filter { it.topic == topic }
                val filtered = if (since == "all") {
                    topicMsgs
                } else {
                    val idx = topicMsgs.indexOfFirst { it.id == since }
                    if (idx >= 0) topicMsgs.drop(idx + 1) else topicMsgs
                }
                val ndjson = filtered.joinToString("\n") { m ->
                    val escaped = m.body.replace("\\", "\\\\").replace("\"", "\\\"")
                    """{"id":"${m.id}","event":"message","time":1797176000,"message":"$escaped"}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(ndjson.toResponseBody("application/x-ndjson".toMediaType()))
                    .build()
            }
        }

        val sharedClient = OkHttpClient.Builder().addInterceptor(fakeNtfyInterceptor).build()
        val json = Json { ignoreUnknownKeys = true }
        var fakeNow = 1_797_176_000_000L

        val deviceA = HttpGroupLocationRepository(
            okHttpClient = sharedClient,
            json = json,
            prefs = null,
            customBackendUrlProvider = { "" },
            customBackendApiKeyProvider = { "" },
            relayBaseUrlProvider = { "https://relay.test" },
            nowEpochMsProvider = { fakeNow }
        )
        val deviceB = HttpGroupLocationRepository(
            okHttpClient = sharedClient,
            json = json,
            prefs = null,
            customBackendUrlProvider = { "" },
            customBackendApiKeyProvider = { "" },
            relayBaseUrlProvider = { "https://relay.test" },
            nowEpochMsProvider = { fakeNow }
        )

        // 1. Device A creates a 6-char room and publishes location
        val roomCode = deviceA.createTemporaryRoom("Marek")
        assertEquals(6, roomCode.length)
        deviceA.publishLocation(
            roomCode = roomCode,
            latitude = 48.9436,
            longitude = 19.5931,
            altitudeMeters = 1850.0,
            state = ActivityState.SKIING,
            timestampEpochMs = fakeNow
        )
        assertEquals(GroupSyncConnectionState.LIVE, deviceA.connectionState.value)

        // Verify wire payload is end-to-end encrypted (no plaintext coordinates or name)
        assertTrue(capturedWirePayloads.isNotEmpty())
        assertTrue(capturedWirePayloads.all { it.startsWith("pl1.") && !it.contains("Marek") && !it.contains("48.9436") })

        // 2. Device B joins the same room code and immediately sees Marek
        fakeNow += 5_000L
        deviceB.joinRoom(roomCode, "Zuzka")
        val seenByBInitial = deviceB.observeRoomMembers(roomCode).first()
        assertEquals(1, seenByBInitial.size)
        assertEquals("Marek", seenByBInitial.single().displayName)
        assertEquals(48.9436, seenByBInitial.single().latitude, 1e-5)

        // 3. Device B publishes her location; Device A polls incrementally and sees both
        fakeNow += 5_000L
        deviceB.publishLocation(
            roomCode = roomCode,
            latitude = 48.9510,
            longitude = 19.5980,
            altitudeMeters = 1620.0,
            state = ActivityState.LIFT,
            timestampEpochMs = fakeNow
        )
        assertTrue(deviceA.pollRoomOnce(roomCode))
        val seenByA = deviceA.observeRoomMembers(roomCode).first()
        assertEquals(2, seenByA.size)
        assertNotNull(seenByA.firstOrNull { it.displayName == "Marek" && deviceA.isSelfMember(it.memberId) })
        val zuzka = seenByA.firstOrNull { it.displayName == "Zuzka" && !deviceA.isSelfMember(it.memberId) }
        assertNotNull(zuzka)
        assertEquals(ActivityState.LIFT, zuzka!!.state)
        assertEquals(48.9510, zuzka.latitude, 1e-5)

        // 4. Adaptive throttle suppresses noisy 5m jitter 10s later, but publishes after state change >= 20s
        fakeNow += 10_000L
        assertFalse(
            deviceA.publishLocationIfNeeded(
                roomCode = roomCode,
                latitude = 48.94364,
                longitude = 19.59312,
                altitudeMeters = 1849.0,
                state = ActivityState.SKIING,
                timestampEpochMs = fakeNow
            )
        )
        fakeNow += 25_000L
        assertTrue(
            deviceA.publishLocationIfNeeded(
                roomCode = roomCode,
                latitude = 48.94365,
                longitude = 19.59313,
                altitudeMeters = 1848.0,
                state = ActivityState.QUEUE,
                timestampEpochMs = fakeNow
            )
        )

        // 5. Device B leaves the room -> tombstone removes her pin on Device A
        fakeNow += 5_000L
        deviceB.leaveRoom(roomCode)
        assertNull(deviceB.activeRoomCode.value)
        assertTrue(deviceA.pollRoomOnce(roomCode))
        val afterBLeft = deviceA.observeRoomMembers(roomCode).first()
        assertEquals(1, afterBLeft.size)
        assertEquals("Marek", afterBLeft.single().displayName)
    }
}
