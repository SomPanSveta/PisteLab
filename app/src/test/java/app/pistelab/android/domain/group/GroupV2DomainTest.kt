package app.pistelab.android.domain.group

import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.GroupLocationRepository
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroupV2DomainTest {

    @Serializable
    private data class LegacyV1BeaconDto(
        val memberId: String,
        val displayName: String,
        val lat: Double,
        val lon: Double,
        val alt: Double,
        val state: String,
        val ts: Long,
        val left: Boolean = false
    )

    @Test
    fun `v1 beacon JSON decodes into v2 payload with null optional fields and v2 beacon decodes on v1 clients`() {
        // 1. Legacy v1 beacon decoded by v2 codec
        val legacyV1Json =
            """{"memberId":"skier-v1","displayName":"Peter","lat":48.9436,"lon":19.5931,"alt":1820.5,"state":"SKIING","ts":1797176000000,"left":false}"""
        val decodedV1 = GroupBeaconCodec.decodePayload(legacyV1Json)
        assertTrue(decodedV1 is DecodedGroupPayload.MemberBeacon)
        val v1Beacon = (decodedV1 as DecodedGroupPayload.MemberBeacon).beacon
        assertEquals("skier-v1", v1Beacon.memberId)
        assertEquals("Peter", v1Beacon.displayName)
        assertEquals(48.9436, v1Beacon.lat, 1e-6)
        assertEquals(19.5931, v1Beacon.lon, 1e-6)
        assertEquals(GroupQuickStatus.NONE, v1Beacon.extractQuickStatus())
        assertNull(v1Beacon.statusUpdatedAtMs)
        assertNull(v1Beacon.extractDailyStats())
        assertNull(v1Beacon.meetupPin)

        // 2. Full v2 beacon decoded by legacy v1 client (ignoreUnknownKeys = true)
        val v2Beacon = GroupBeaconPayload(
            memberId = "skier-v2",
            displayName = "Marek",
            lat = 48.9501,
            lon = 19.6012,
            alt = 1950.0,
            state = ActivityState.LIFT.name,
            ts = 1797176123000L,
            left = false,
            quickStatus = GroupQuickStatus.COFFEE_BREAK.name,
            statusUpdatedAtMs = 1797176120000L,
            dailyRunsCount = 14,
            dailyVerticalDropM = 4820.5,
            dailyMaxSpeedMs = 23.4f,
            dailySkiDistanceM = 31250.0,
            meetupPin = GroupMeetupPinPayload(
                lat = 48.9412,
                lon = 19.5904,
                label = "Chata Kosodrevina",
                setByMemberId = "skier-v2",
                setByName = "Marek",
                updatedAtMs = 1797176100000L,
                cleared = false
            )
        )
        val v2WireJson = GroupBeaconCodec.encodeBeacon(v2Beacon)
        val v1JsonParser = Json { ignoreUnknownKeys = true }
        val legacyParsed = v1JsonParser.decodeFromString(LegacyV1BeaconDto.serializer(), v2WireJson)
        assertEquals("skier-v2", legacyParsed.memberId)
        assertEquals("Marek", legacyParsed.displayName)
        assertEquals(48.9501, legacyParsed.lat, 1e-6)
        assertEquals(19.6012, legacyParsed.lon, 1e-6)
        assertEquals(1950.0, legacyParsed.alt, 1e-6)
        assertEquals("LIFT", legacyParsed.state)
        assertEquals(1797176123000L, legacyParsed.ts)
        assertFalse(legacyParsed.left)
    }

    @Test
    fun `AES-256-GCM round-trip preserves meet-up pin, quick status, and daily stats while hiding plaintext`() {
        val roomCode = "K7M9PX"
        val beacon = GroupBeaconPayload(
            memberId = "skier-42",
            displayName = "Zuzka",
            lat = 48.9482,
            lon = 19.5944,
            alt = 1675.0,
            state = ActivityState.SKIING.name,
            ts = 1797180000000L,
            quickStatus = GroupQuickStatus.HEADING_TO_MEETUP.name,
            statusUpdatedAtMs = 1797179990000L,
            dailyRunsCount = 9,
            dailyVerticalDropM = 3250.0,
            dailyMaxSpeedMs = 19.8f,
            dailySkiDistanceM = 21400.0,
            meetupPin = GroupMeetupPinPayload(
                lat = 48.9395,
                lon = 19.5888,
                label = "Top Station",
                setByMemberId = "skier-42",
                setByName = "Zuzka",
                updatedAtMs = 1797179980000L,
                cleared = false
            )
        )

        val encrypted = GroupBeaconCodec.encryptBeacon(roomCode, beacon)
        assertTrue(encrypted.startsWith("pl1."))
        assertFalse(encrypted.contains("Zuzka"))
        assertFalse(encrypted.contains("Top Station"))
        assertFalse(encrypted.contains("HEADING_TO_MEETUP"))
        assertFalse(encrypted.contains("3250"))

        val decrypted = GroupBeaconCodec.decryptPayload(roomCode, encrypted)
        assertTrue(decrypted is DecodedGroupPayload.MemberBeacon)
        val roundTripped = (decrypted as DecodedGroupPayload.MemberBeacon).beacon
        assertEquals(GroupQuickStatus.HEADING_TO_MEETUP, roundTripped.extractQuickStatus())
        assertEquals(1797179990000L, roundTripped.statusUpdatedAtMs)
        val stats = roundTripped.extractDailyStats()
        assertNotNull(stats)
        assertEquals(9, stats!!.runsCount)
        assertEquals(3250.0, stats.verticalDropMeters, 1e-4)
        assertEquals(19.8f, stats.maxSpeedMps, 1e-4f)
        assertEquals(21400.0, stats.skiDistanceMeters, 1e-4)
        val pin = roundTripped.meetupPin?.toDomainOrNull()
        assertNotNull(pin)
        assertEquals("Top Station", pin!!.label)
        assertEquals("Zuzka", pin.setByName)

        // Wrong room code must fail GCM auth
        assertNull(GroupBeaconCodec.decryptPayload("WRONG9", encrypted))

        // Standalone meet-up event round-trip (used when no GPS fix yet)
        val standalone = GroupMeetupPinPayload(
            lat = 48.9400,
            lon = 19.5900,
            label = "Apres-ski bar",
            setByMemberId = "skier-42",
            setByName = "Zuzka",
            updatedAtMs = 1797180500000L,
            cleared = false
        )
        val encEvent = GroupBeaconCodec.encryptMeetupEvent(roomCode, standalone)
        assertFalse(encEvent.contains("Apres-ski"))
        val decEvent = GroupBeaconCodec.decryptPayload(roomCode, encEvent)
        assertTrue(decEvent is DecodedGroupPayload.MeetupEvent)
        assertEquals("Apres-ski bar", (decEvent as DecodedGroupPayload.MeetupEvent).meetupPin.label)
    }

    @Test
    fun `GroupMeetupNavigator calculates accurate distance, bearing, cardinal octants, and LWW merge`() {
        // Due North (~11.1 km)
        val north = GroupMeetupNavigator.calculateVector(48.90, 19.50, 49.00, 19.50)
        assertNotNull(north)
        assertEquals(11_119.5, north!!.distanceMeters, 30.0)
        assertEquals(0f, north.bearingDegrees, 0.5f)
        assertEquals(CompassCardinal.N, north.cardinal)

        // Due East
        val east = GroupMeetupNavigator.calculateVector(48.90, 19.50, 48.90, 19.60)
        assertNotNull(east)
        assertTrue(east!!.distanceMeters in 7_200.0..7_450.0)
        assertEquals(90f, east.bearingDegrees, 1.0f)
        assertEquals(CompassCardinal.E, east.cardinal)

        // Due South
        val south = GroupMeetupNavigator.calculateVector(49.00, 19.50, 48.90, 19.50)
        assertNotNull(south)
        assertEquals(180f, south!!.bearingDegrees, 0.5f)
        assertEquals(CompassCardinal.S, south.cardinal)

        // Due West
        val west = GroupMeetupNavigator.calculateVector(48.90, 19.60, 48.90, 19.50)
        assertNotNull(west)
        assertEquals(270f, west!!.bearingDegrees, 1.0f)
        assertEquals(CompassCardinal.W, west.cardinal)

        // All 8 octants + wraparound
        assertEquals(CompassCardinal.N, GroupMeetupNavigator.bearingToCardinal(359.5f))
        assertEquals(CompassCardinal.N, GroupMeetupNavigator.bearingToCardinal(22.4f))
        assertEquals(CompassCardinal.NE, GroupMeetupNavigator.bearingToCardinal(22.6f))
        assertEquals(CompassCardinal.E, GroupMeetupNavigator.bearingToCardinal(90f))
        assertEquals(CompassCardinal.SE, GroupMeetupNavigator.bearingToCardinal(135f))
        assertEquals(CompassCardinal.S, GroupMeetupNavigator.bearingToCardinal(180f))
        assertEquals(CompassCardinal.SW, GroupMeetupNavigator.bearingToCardinal(225f))
        assertEquals(CompassCardinal.W, GroupMeetupNavigator.bearingToCardinal(270f))
        assertEquals(CompassCardinal.NW, GroupMeetupNavigator.bearingToCardinal(315f))
        assertEquals(CompassCardinal.W, GroupMeetupNavigator.bearingToCardinal(-90f))

        // Invalid coords return null
        assertNull(GroupMeetupNavigator.calculateVector(Double.NaN, 19.5, 48.9, 19.6))
        assertNull(GroupMeetupNavigator.calculateVector(95.0, 19.5, 48.9, 19.6))

        // LWW timestamp merge
        val older = GroupMeetupPinPayload(lat = 48.9, lon = 19.5, label = "Old", updatedAtMs = 1000L)
        val newer = GroupMeetupPinPayload(lat = 48.95, lon = 19.55, label = "New", updatedAtMs = 2000L)
        val clearSameTs = GroupMeetupPinPayload(updatedAtMs = 2000L, cleared = true)
        val resurrected = GroupMeetupPinPayload(lat = 48.96, lon = 19.56, label = "Back", updatedAtMs = 3000L)

        assertEquals(newer, GroupMeetupNavigator.mergeMeetupRecord(older, newer))
        assertEquals(newer, GroupMeetupNavigator.mergeMeetupRecord(newer, older))
        val cleared = GroupMeetupNavigator.mergeMeetupRecord(newer, clearSameTs)
        assertTrue(cleared!!.cleared)
        assertNull(cleared.toDomainOrNull())
        val afterResurrect = GroupMeetupNavigator.mergeMeetupRecord(cleared, resurrected)
        assertEquals("Back", afterResurrect!!.toDomainOrNull()!!.label)
    }

    @Test
    fun `GroupLeaderboardCalculator ranks opted-in members by vertical, runs, and max speed with ties`() {
        val members = listOf(
            GroupLocationRepository.GroupMemberPin(
                memberId = "m1",
                displayName = "Alice",
                latitude = 48.9,
                longitude = 19.5,
                altitudeMeters = 1800.0,
                state = ActivityState.SKIING,
                updatedAtEpochMs = 10_000L,
                dailyStats = GroupDailyStats(runsCount = 12, verticalDropMeters = 4500.0, maxSpeedMps = 21.0f, skiDistanceMeters = 28_000.0)
            ),
            GroupLocationRepository.GroupMemberPin(
                memberId = "m2",
                displayName = "Bob",
                latitude = 48.9,
                longitude = 19.5,
                altitudeMeters = 1750.0,
                state = ActivityState.LIFT,
                updatedAtEpochMs = 10_000L,
                dailyStats = GroupDailyStats(runsCount = 16, verticalDropMeters = 4500.0, maxSpeedMps = 18.5f, skiDistanceMeters = 30_000.0)
            ),
            GroupLocationRepository.GroupMemberPin(
                memberId = "m3",
                displayName = "Carla",
                latitude = 48.9,
                longitude = 19.5,
                altitudeMeters = 1600.0,
                state = ActivityState.SKIING,
                updatedAtEpochMs = 10_000L,
                dailyStats = GroupDailyStats(runsCount = 8, verticalDropMeters = 3100.0, maxSpeedMps = 26.2f, skiDistanceMeters = 19_000.0)
            ),
            GroupLocationRepository.GroupMemberPin(
                memberId = "m4",
                displayName = "PrivateSkier",
                latitude = 48.9,
                longitude = 19.5,
                altitudeMeters = 1700.0,
                state = ActivityState.IDLE,
                updatedAtEpochMs = 10_000L,
                dailyStats = null // Not opted in -> must be excluded
            )
        )

        // Vertical drop: Bob & Alice tied at 4500m (Bob ordered first on runs tie-breaker, both rank #1; Carla rank #3)
        val byVertical = GroupLeaderboardCalculator.rankMembers(members, localMemberId = "m1", metric = GroupLeaderboardMetric.VERTICAL_DROP)
        assertEquals(3, byVertical.size)
        assertEquals(listOf("m2", "m1", "m3"), byVertical.map { it.memberId })
        assertEquals(listOf(1, 1, 3), byVertical.map { it.rank })
        assertTrue(byVertical[1].isSelf)
        assertFalse(byVertical[0].isSelf)

        // Runs: Bob (16) -> Alice (12) -> Carla (8)
        val byRuns = GroupLeaderboardCalculator.rankMembers(members, localMemberId = "m1", metric = GroupLeaderboardMetric.RUNS)
        assertEquals(listOf("m2", "m1", "m3"), byRuns.map { it.memberId })
        assertEquals(listOf(1, 2, 3), byRuns.map { it.rank })

        // Max Speed: Carla (26.2) -> Alice (21.0) -> Bob (18.5)
        val bySpeed = GroupLeaderboardCalculator.rankMembers(members, localMemberId = "m1", metric = GroupLeaderboardMetric.MAX_SPEED)
        assertEquals(listOf("m3", "m1", "m2"), bySpeed.map { it.memberId })
        assertEquals(listOf(1, 2, 3), bySpeed.map { it.rank })
    }

    @Test
    fun `computeTodayDailyStats sums today sessions plus active snapshot without double-counting`() {
        val dayStart = 1_700_000_000_000L
        val dayEnd = dayStart + 86_400_000L
        val sessions = listOf(
            // Yesterday -> excluded
            SkiSession(
                id = "yesterday",
                title = "Yesterday",
                mode = SkiMode.ALPINE,
                startTimeEpochMs = dayStart - 3_600_000L,
                endTimeEpochMs = dayStart - 1_800_000L,
                isRecording = false,
                skiDistanceMeters = 40_000.0,
                totalDescentMeters = 7_000.0,
                maxSpeedMps = 30f,
                runCount = 20
            ),
            // Today morning completed session -> included
            SkiSession(
                id = "morning",
                title = "Morning",
                mode = SkiMode.ALPINE,
                startTimeEpochMs = dayStart + 3_600_000L,
                endTimeEpochMs = dayStart + 7_200_000L,
                isRecording = false,
                skiDistanceMeters = 12_500.0,
                totalDescentMeters = 2_100.0,
                maxSpeedMps = 22.5f,
                runCount = 6
            ),
            // Currently active session row in Room -> skipped because live snapshot supplies it
            SkiSession(
                id = "active-now",
                title = "Afternoon",
                mode = SkiMode.ALPINE,
                startTimeEpochMs = dayStart + 14_400_000L,
                endTimeEpochMs = null,
                isRecording = true,
                skiDistanceMeters = 500.0,
                totalDescentMeters = 100.0,
                maxSpeedMps = 10f,
                runCount = 1
            )
        )

        val stats = GroupLeaderboardCalculator.computeTodayDailyStats(
            sessions = sessions,
            startOfDayEpochMs = dayStart,
            endOfDayEpochMs = dayEnd,
            activeSessionId = "active-now",
            isRecordingOrPaused = true,
            activeRunsCount = 4,
            activeVerticalDropMeters = 1_400.0,
            activeMaxSpeedMps = 24.0f,
            activeSkiDistanceMeters = 8_500.0
        )

        assertEquals(10, stats.runsCount)
        assertEquals(3_500.0, stats.verticalDropMeters, 1e-4)
        assertEquals(24.0f, stats.maxSpeedMps, 1e-4f)
        assertEquals(21_000.0, stats.skiDistanceMeters, 1e-4)
    }

    @Test
    fun `HttpGroupLocationRepository syncs v2 meet-up pin, quick statuses, daily leaderboard, and v1 peers end-to-end`() = runTest {
        data class StoredMsg(val id: String, val topic: String, val body: String)

        val relayMessages = CopyOnWriteArrayList<StoredMsg>()
        val idCounter = AtomicInteger(0)
        val capturedWirePayloads = CopyOnWriteArrayList<String>()

        val fakeNtfyInterceptor = Interceptor { chain ->
            val req = chain.request()
            val topic = req.url.pathSegments.firstOrNull().orEmpty()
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
        var fakeNow = 1_797_200_000_000L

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

        val roomCode = deviceA.createTemporaryRoom("Marek")
        // Opt-in daily stats on Device A
        deviceA.setShareDailyStatsWithGroup(true)
        deviceA.updateLocalDailyStats(
            GroupDailyStats(runsCount = 11, verticalDropMeters = 4100.0, maxSpeedMps = 22.0f, skiDistanceMeters = 26_000.0)
        )
        deviceA.publishQuickStatus(
            roomCode = roomCode,
            status = GroupQuickStatus.COFFEE_BREAK,
            latitude = 48.9436,
            longitude = 19.5931,
            altitudeMeters = 1850.0,
            activityState = ActivityState.IDLE,
            timestampEpochMs = fakeNow
        )

        fakeNow += 2_000L
        deviceA.setMeetupPin(
            roomCode = roomCode,
            latitude = 48.9400,
            longitude = 19.5900,
            label = "Chata Kosodrevina",
            timestampEpochMs = fakeNow
        )

        // Inject a raw legacy v1 encrypted beacon into the relay to verify v1 coexistence
        val legacyTopic = GroupRoomCrypto.deriveRelayTopic(roomCode)
        val legacyPlain =
            """{"memberId":"legacy-c","displayName":"V1Skier","lat":48.9520,"lon":19.6010,"alt":1700.0,"state":"SKIING","ts":$fakeNow,"left":false}"""
        relayMessages.add(
            StoredMsg(
                id = "msg-${idCounter.incrementAndGet()}",
                topic = legacyTopic,
                body = GroupRoomCrypto.encrypt(roomCode, legacyPlain)
            )
        )

        // Device B joins and sees Device A (with v2 fields), Device C (legacy v1), AND the Meet-up Pin
        fakeNow += 3_000L
        deviceB.joinRoom(roomCode, "Zuzka")
        val membersOnB = deviceB.observeRoomMembers(roomCode).first()
        assertEquals(2, membersOnB.size)

        val marekOnB = membersOnB.first { it.displayName == "Marek" }
        assertEquals(GroupQuickStatus.COFFEE_BREAK, marekOnB.quickStatus)
        assertNotNull(marekOnB.dailyStats)
        assertEquals(4100.0, marekOnB.dailyStats!!.verticalDropMeters, 1e-4)

        val v1OnB = membersOnB.first { it.displayName == "V1Skier" }
        assertEquals(GroupQuickStatus.NONE, v1OnB.quickStatus)
        assertNull(v1OnB.dailyStats)

        val meetupOnB = deviceB.observeMeetupPin(roomCode).first()
        assertNotNull(meetupOnB)
        assertEquals("Chata Kosodrevina", meetupOnB!!.label)
        assertEquals("Marek", meetupOnB.setByName)

        // Device B moves meet-up pin (even before publishing a GPS location!) -> Device A sees update
        fakeNow += 5_000L
        deviceB.setMeetupPin(
            roomCode = roomCode,
            latitude = 48.9600,
            longitude = 19.6100,
            label = "Top Station",
            timestampEpochMs = fakeNow
        )
        assertTrue(deviceA.pollRoomOnce(roomCode))
        val updatedMeetupOnA = deviceA.observeMeetupPin(roomCode).first()
        assertNotNull(updatedMeetupOnA)
        assertEquals("Top Station", updatedMeetupOnA!!.label)
        assertEquals("Zuzka", updatedMeetupOnA.setByName)

        // Device A clears meet-up pin & opts out of daily stats -> Device B sees both cleared
        fakeNow += 5_000L
        deviceA.setShareDailyStatsWithGroup(false)
        deviceA.clearMeetupPin(roomCode = roomCode, timestampEpochMs = fakeNow)
        assertTrue(deviceB.pollRoomOnce(roomCode))
        assertNull(deviceB.observeMeetupPin(roomCode).first())
        val marekAfterOptOut = deviceB.observeRoomMembers(roomCode).first().first { it.displayName == "Marek" }
        assertNull(marekAfterOptOut.dailyStats)

        // Every wire message must remain E2EE ciphertext with zero plaintext leakage
        assertTrue(capturedWirePayloads.isNotEmpty())
        assertTrue(
            capturedWirePayloads.all {
                it.startsWith("pl1.") &&
                    !it.contains("Kosodrevina") &&
                    !it.contains("Top Station") &&
                    !it.contains("COFFEE_BREAK") &&
                    !it.contains("4100")
            }
        )
    }

    @Test
    fun `GroupRoomExpiryCalculator extends by 24h, caps at 7 days, and merges peer expiry monotonically`() {
        val now = 1_797_300_000_000L
        val dayMs = GroupRoomExpiryCalculator.DEFAULT_ROOM_TTL_MS

        // Extending a freshly created 24h room moves expiry to 48h
        val afterFirst = GroupRoomExpiryCalculator.extendBy24Hours(now + dayMs, now)
        assertEquals(now + 2 * dayMs, afterFirst)
        assertTrue(GroupRoomExpiryCalculator.canExtend(afterFirst, now))

        // Extending an already-expired room extends 24h from now
        val fromExpired = GroupRoomExpiryCalculator.extendBy24Hours(now - 60_000L, now)
        assertEquals(now + dayMs, fromExpired)

        // Repeatedly extending caps cleanly at 7 days from now
        var cursor: Long? = now + dayMs
        repeat(10) {
            cursor = GroupRoomExpiryCalculator.extendBy24Hours(cursor, now)
        }
        assertEquals(now + 7 * dayMs, cursor)
        assertFalse(GroupRoomExpiryCalculator.canExtend(cursor, now))

        // Peer merge is monotonic and clamps malformed far-future timestamps
        val local = now + dayMs
        assertNull(GroupRoomExpiryCalculator.mergePeerExpiry(local, now + dayMs / 2, now))
        assertNull(GroupRoomExpiryCalculator.mergePeerExpiry(local, local, now))
        assertEquals(now + 2 * dayMs, GroupRoomExpiryCalculator.mergePeerExpiry(local, now + 2 * dayMs, now))
        assertEquals(now + 7 * dayMs, GroupRoomExpiryCalculator.mergePeerExpiry(local, now + 365 * dayMs, now))
    }

    @Test
    fun `extendRoomBy24Hours encrypts and propagates new expiry to all joined peers`() = runTest {
        data class StoredMsg(val id: String, val topic: String, val body: String)

        val relayMessages = CopyOnWriteArrayList<StoredMsg>()
        val idCounter = AtomicInteger(0)

        val fakeNtfyInterceptor = Interceptor { chain ->
            val req = chain.request()
            val topic = req.url.pathSegments.firstOrNull().orEmpty()
            if (req.method == "POST") {
                val buf = Buffer()
                req.body?.writeTo(buf)
                val rawBody = buf.readUtf8()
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
        var fakeNow = 1_797_300_000_000L
        val dayMs = GroupRoomExpiryCalculator.DEFAULT_ROOM_TTL_MS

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

        val roomCode = deviceA.createTemporaryRoom("Marek")
        deviceB.joinRoom(roomCode, "Zuzka")
        assertEquals(fakeNow + dayMs, deviceA.roomExpiresAtEpochMs.value)
        assertEquals(fakeNow + dayMs, deviceB.roomExpiresAtEpochMs.value)

        // Extend BEFORE any GPS fix -> broadcasts standalone encrypted RoomExtensionEvent
        fakeNow += 10_000L
        val extendedOnce = deviceA.extendRoomBy24Hours(roomCode)
        assertEquals(1_797_300_000_000L + 2 * dayMs, extendedOnce)
        assertEquals(extendedOnce, deviceA.roomExpiresAtEpochMs.value)

        assertTrue(deviceB.pollRoomOnce(roomCode))
        assertEquals(extendedOnce, deviceB.roomExpiresAtEpochMs.value)

        // Extend again AFTER publishing a GPS fix -> embeds updated roomExpiresAtMs in beacon
        fakeNow += 10_000L
        deviceB.publishLocation(
            roomCode = roomCode,
            latitude = 48.9436,
            longitude = 19.5931,
            altitudeMeters = 1850.0,
            state = ActivityState.SKIING,
            timestampEpochMs = fakeNow
        )
        val extendedTwice = deviceB.extendRoomBy24Hours(roomCode)
        assertEquals(1_797_300_000_000L + 3 * dayMs, extendedTwice)

        assertTrue(deviceA.pollRoomOnce(roomCode))
        assertEquals(extendedTwice, deviceA.roomExpiresAtEpochMs.value)

        // Verify all relay payloads remain encrypted
        assertTrue(relayMessages.all { it.body.startsWith("pl1.") && !it.body.contains("room_extension") })
    }
}
