package app.pistelab.android.data.remote.group

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.pistelab.android.BuildConfig
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.repository.GroupLocationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class GroupSyncConnectionState {
    IDLE,
    CONNECTING,
    LIVE,
    OFFLINE
}

@Serializable
internal data class GroupBeaconPayload(
    val memberId: String,
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val state: String,
    val ts: Long,
    val left: Boolean = false
)

@Serializable
private data class NtfyWireMessage(
    val id: String = "",
    val event: String = "",
    val time: Long = 0L,
    val message: String = ""
)

@Serializable
private data class CustomBackendMemberPayload(
    val memberId: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val state: String,
    val updatedAtEpochMs: Long
)

/**
 * Real multi-device implementation of [GroupLocationRepository] ("Where are you?" 24-hour rooms).
 *
 * Works 100% out-of-the-box with ZERO server setup:
 * - By default, uses an **End-to-End Encrypted (AES-256-GCM) HTTPS Relay** (`https://ntfy.sh`)
 *   with SHA-256 derived topic IDs, incremental `since=<lastId>` polling, leave tombstones, and
 *   adaptive movement throttling (well within free daily quotas for an entire 8-hour ski day).
 * - When `GROUP_SYNC_URL` is configured in `local.properties` / Gradle props, switches seamlessly
 *   to the custom REST/Supabase JSON endpoint (`POST/GET /rooms/{code}/members`).
 * - Persists active room membership, display name, and stable member ID in `SharedPreferences`
 *   across app restarts until the 24-hour TTL expires or the user leaves the room.
 */
@Singleton
class HttpGroupLocationRepository internal constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val prefs: SharedPreferences?,
    private val customBackendUrlProvider: () -> String,
    private val customBackendApiKeyProvider: () -> String,
    private val relayBaseUrlProvider: () -> String,
    private val nowEpochMsProvider: () -> Long
) : GroupLocationRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        json: Json
    ) : this(
        okHttpClient = okHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build(),
        json = json,
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        customBackendUrlProvider = { BuildConfig.GROUP_SYNC_URL.trim() },
        customBackendApiKeyProvider = { BuildConfig.GROUP_SYNC_API_KEY.trim() },
        relayBaseUrlProvider = { DEFAULT_E2EE_RELAY_BASE_URL },
        nowEpochMsProvider = { System.currentTimeMillis() }
    )

    private val localMemberId: String = run {
        val stored = prefs?.getString(KEY_MEMBER_ID, null)?.takeIf { it.isNotBlank() }
        if (stored != null) {
            stored
        } else {
            val fresh = "skier-${UUID.randomUUID().toString().take(10)}"
            prefs?.edit { putString(KEY_MEMBER_ID, fresh) }
            fresh
        }
    }

    val isUsingCustomBackend: Boolean
        get() = customBackendUrlProvider().isNotBlank()

    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    private val _activeDisplayName = MutableStateFlow("")
    val activeDisplayName: StateFlow<String> = _activeDisplayName.asStateFlow()

    private val _roomExpiresAtEpochMs = MutableStateFlow<Long?>(null)
    val roomExpiresAtEpochMs: StateFlow<Long?> = _roomExpiresAtEpochMs.asStateFlow()

    private val _connectionState = MutableStateFlow(GroupSyncConnectionState.IDLE)
    val connectionState: StateFlow<GroupSyncConnectionState> = _connectionState.asStateFlow()

    private val _lastSyncEpochMs = MutableStateFlow<Long?>(null)
    val lastSyncEpochMs: StateFlow<Long?> = _lastSyncEpochMs.asStateFlow()

    // Per-room in-memory latest state per member (keyed by roomCode -> memberId -> beacon)
    private val roomBeacons = ConcurrentHashMap<String, ConcurrentHashMap<String, GroupBeaconPayload>>()
    // Incremental ntfy cursor per room so each poll downloads only strictly new messages
    private val lastRelayMessageIds = ConcurrentHashMap<String, String>()
    private val roomsPinsFlow = MutableStateFlow<Map<String, List<GroupLocationRepository.GroupMemberPin>>>(
        emptyMap()
    )
    private val manualRefreshSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    // Adaptive auto-publish throttle state
    @Volatile
    private var lastAutoPublishRoom: String? = null
    @Volatile
    private var lastAutoPublishEpochMs: Long = 0L
    @Volatile
    private var lastAutoPublishLat: Double = Double.NaN
    @Volatile
    private var lastAutoPublishLon: Double = Double.NaN
    @Volatile
    private var lastAutoPublishState: ActivityState? = null

    init {
        restorePersistedRoomIfValid()
    }

    private fun restorePersistedRoomIfValid() {
        val savedName = prefs?.getString(KEY_DISPLAY_NAME, "").orEmpty()
        _activeDisplayName.value = savedName
        val savedRoom = prefs?.getString(KEY_ACTIVE_ROOM, null)
        val expiresAt = prefs?.getLong(KEY_EXPIRES_AT, 0L) ?: 0L
        if (!savedRoom.isNullOrBlank() && expiresAt > nowEpochMsProvider()) {
            val normalized = GroupRoomCrypto.normalizeRoomCode(savedRoom)
            if (normalized.length >= MIN_JOIN_CODE_LENGTH) {
                _activeRoomCode.value = normalized
                _roomExpiresAtEpochMs.value = expiresAt
                _connectionState.value = GroupSyncConnectionState.CONNECTING
            }
        } else if (!savedRoom.isNullOrBlank()) {
            clearPersistedRoom()
        }
    }

    override suspend fun createTemporaryRoom(displayName: String): String {
        val code = GroupRoomCrypto.generateRoomCode()
        joinRoom(code, displayName)
        return code
    }

    override suspend fun joinRoom(roomCode: String, displayName: String) {
        val normalized = normalizeRoomCode(roomCode)
        val cleanName = displayName.trim().ifBlank { DEFAULT_DISPLAY_NAME }
        val expiresAt = nowEpochMsProvider() + ROOM_TTL_MS

        resetPublishThrottle()
        _activeRoomCode.value = normalized
        _activeDisplayName.value = cleanName
        _roomExpiresAtEpochMs.value = expiresAt
        _connectionState.value = GroupSyncConnectionState.CONNECTING

        prefs?.edit {
            putString(KEY_ACTIVE_ROOM, normalized)
            putString(KEY_DISPLAY_NAME, cleanName)
            putLong(KEY_EXPIRES_AT, expiresAt)
        }

        // Immediate initial fetch so joining a friend's room reveals everyone right away
        pollRoomOnce(normalized)
    }

    /**
     * Adaptive background publisher called by `TrackingSessionController` or `GroupViewModel`
     * foreground GPS updates. Publishes immediately on first fix, state transition (e.g. SKIING ->
     * LIFT/QUEUE), significant movement (>= 35 m after 45 s), or 3-minute stationary heartbeat.
     */
    suspend fun publishLocationIfNeeded(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        state: ActivityState,
        timestampEpochMs: Long = nowEpochMsProvider()
    ): Boolean {
        val normalized = normalizeRoomCode(roomCode)
        val now = timestampEpochMs
        val isFirstForRoom = lastAutoPublishRoom != normalized || lastAutoPublishEpochMs == 0L
        val elapsedMs = (now - lastAutoPublishEpochMs).coerceAtLeast(0L)
        val stateChanged = lastAutoPublishState != null && lastAutoPublishState != state
        val movedMeters = if (lastAutoPublishLat.isFinite() && lastAutoPublishLon.isFinite()) {
            GeoMath.haversineDistanceMeters(lastAutoPublishLat, lastAutoPublishLon, latitude, longitude)
        } else {
            Double.POSITIVE_INFINITY
        }

        val shouldPublish = isFirstForRoom ||
            (stateChanged && elapsedMs >= MIN_STATE_CHANGE_PUBLISH_INTERVAL_MS) ||
            (movedMeters >= MIN_MOVEMENT_PUBLISH_METERS && elapsedMs >= MIN_MOVING_PUBLISH_INTERVAL_MS) ||
            elapsedMs >= STATIONARY_HEARTBEAT_INTERVAL_MS

        if (!shouldPublish) return false

        publishLocation(
            roomCode = normalized,
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitudeMeters,
            state = state,
            timestampEpochMs = now
        )
        return true
    }

    override suspend fun publishLocation(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        state: ActivityState,
        timestampEpochMs: Long
    ) {
        val normalized = normalizeRoomCode(roomCode)
        val displayName = _activeDisplayName.value.ifBlank { DEFAULT_DISPLAY_NAME }
        val beacon = GroupBeaconPayload(
            memberId = localMemberId,
            displayName = displayName,
            lat = latitude,
            lon = longitude,
            alt = altitudeMeters,
            state = state.name,
            ts = timestampEpochMs,
            left = false
        )

        // Optimistically update local state immediately so the user sees their own live status
        applyBeaconToRoom(normalized, beacon)
        lastAutoPublishRoom = normalized
        lastAutoPublishEpochMs = timestampEpochMs
        lastAutoPublishLat = latitude
        lastAutoPublishLon = longitude
        lastAutoPublishState = state

        val ok = if (isUsingCustomBackend) {
            postToCustomBackend(normalized, beacon)
        } else {
            postToE2eeRelay(normalized, beacon)
        }

        if (ok) {
            _connectionState.value = GroupSyncConnectionState.LIVE
            _lastSyncEpochMs.value = nowEpochMsProvider()
        } else {
            _connectionState.value = GroupSyncConnectionState.OFFLINE
        }
    }

    fun triggerImmediateRefresh() {
        manualRefreshSignals.tryEmit(Unit)
    }

    override fun observeRoomMembers(roomCode: String): Flow<List<GroupLocationRepository.GroupMemberPin>> {
        val normalized = normalizeRoomCode(roomCode)
        return channelFlow {
            // Emit whatever we already have cached immediately
            send(roomsPinsFlow.value[normalized].orEmpty())

            // Forward in-memory updates immediately (e.g., optimistic self-publish or peer updates)
            val stateCollector = launch {
                roomsPinsFlow.collect { map ->
                    send(map[normalized].orEmpty())
                }
            }

            // Wake poller immediately on manual refresh button clicks
            val manualTrigger = MutableStateFlow(0)
            val signalCollector = launch {
                manualRefreshSignals.collect {
                    manualTrigger.update { it + 1 }
                }
            }

            try {
                while (currentCoroutineContext().isActive) {
                    val expiresAt = _roomExpiresAtEpochMs.value
                    if (expiresAt != null && nowEpochMsProvider() >= expiresAt) {
                        leaveRoom(normalized)
                        break
                    }
                    pollRoomOnce(normalized)

                    val seenTrigger = manualTrigger.value
                    var waitedMs = 0L
                    while (waitedMs < POLL_INTERVAL_MS && manualTrigger.value == seenTrigger) {
                        delay(500L)
                        waitedMs += 500L
                    }
                }
            } finally {
                stateCollector.cancel()
                signalCollector.cancel()
            }
        }
    }

    override suspend fun leaveRoom(roomCode: String) {
        val normalized = normalizeRoomCode(roomCode)
        val displayName = _activeDisplayName.value.ifBlank { DEFAULT_DISPLAY_NAME }

        // Notify peers with an encrypted leave tombstone before clearing local state
        if (!isUsingCustomBackend) {
            val tombstone = GroupBeaconPayload(
                memberId = localMemberId,
                displayName = displayName,
                lat = 0.0,
                lon = 0.0,
                alt = 0.0,
                state = ActivityState.IDLE.name,
                ts = nowEpochMsProvider(),
                left = true
            )
            runCatching { postToE2eeRelay(normalized, tombstone) }
        }

        if (_activeRoomCode.value == normalized) {
            _activeRoomCode.value = null
            _roomExpiresAtEpochMs.value = null
            _connectionState.value = GroupSyncConnectionState.IDLE
            clearPersistedRoom()
        }
        resetPublishThrottle()
        roomBeacons.remove(normalized)
        lastRelayMessageIds.remove(normalized)
        roomsPinsFlow.update { it - normalized }
    }

    internal suspend fun pollRoomOnce(roomCode: String): Boolean {
        val normalized = normalizeRoomCode(roomCode)
        val success = if (isUsingCustomBackend) {
            pollCustomBackend(normalized)
        } else {
            pollE2eeRelay(normalized)
        }
        if (success) {
            _connectionState.value = GroupSyncConnectionState.LIVE
            _lastSyncEpochMs.value = nowEpochMsProvider()
        } else if (_activeRoomCode.value == normalized) {
            _connectionState.value = GroupSyncConnectionState.OFFLINE
        }
        return success
    }

    fun isSelfMember(memberId: String): Boolean = memberId == localMemberId

    fun normalizeRoomCode(raw: String): String =
        GroupRoomCrypto.normalizeRoomCode(raw).ifBlank { GroupRoomCrypto.generateRoomCode() }

    private suspend fun postToE2eeRelay(roomCode: String, beacon: GroupBeaconPayload): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = relayBaseUrlProvider().trimEnd('/')
                val topic = GroupRoomCrypto.deriveRelayTopic(roomCode)
                val plaintext = json.encodeToString(GroupBeaconPayload.serializer(), beacon)
                val ciphertext = GroupRoomCrypto.encrypt(roomCode, plaintext)
                val req = Request.Builder()
                    .url("$baseUrl/$topic")
                    .post(ciphertext.toRequestBody(PLAIN_TEXT_MEDIA_TYPE))
                    .header("User-Agent", USER_AGENT)
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    resp.isSuccessful
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

    private suspend fun pollE2eeRelay(roomCode: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = relayBaseUrlProvider().trimEnd('/')
                val topic = GroupRoomCrypto.deriveRelayTopic(roomCode)
                val lastId = lastRelayMessageIds[roomCode]
                val sinceParam = if (lastId.isNullOrBlank()) "all" else lastId
                val req = Request.Builder()
                    .url("$baseUrl/$topic/json?poll=1&since=$sinceParam")
                    .get()
                    .header("User-Agent", USER_AGENT)
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    val bodyStr = resp.body?.string().orEmpty()
                    if (bodyStr.isNotBlank()) {
                        processNtfyNdjson(roomCode, bodyStr)
                    } else {
                        pruneAndPublishPins(roomCode)
                    }
                    true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

    private fun processNtfyNdjson(roomCode: String, ndjson: String) {
        var latestMsgId: String? = null
        ndjson.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                val wire = runCatching {
                    json.decodeFromString(NtfyWireMessage.serializer(), line)
                }.getOrNull() ?: return@forEach

                if (wire.id.isNotBlank()) {
                    latestMsgId = wire.id
                }
                if (wire.event != "message" || wire.message.isBlank()) return@forEach

                val decrypted = GroupRoomCrypto.decrypt(roomCode, wire.message) ?: return@forEach
                val beacon = runCatching {
                    json.decodeFromString(GroupBeaconPayload.serializer(), decrypted)
                }.getOrNull() ?: return@forEach

                applyBeaconToRoom(roomCode, beacon, emitNow = false)
            }

        if (!latestMsgId.isNullOrBlank()) {
            lastRelayMessageIds[roomCode] = latestMsgId!!
        }
        pruneAndPublishPins(roomCode)
    }

    private suspend fun postToCustomBackend(roomCode: String, beacon: GroupBeaconPayload): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = customBackendUrlProvider().trimEnd('/')
                val payload = CustomBackendMemberPayload(
                    memberId = beacon.memberId,
                    displayName = beacon.displayName,
                    latitude = beacon.lat,
                    longitude = beacon.lon,
                    altitudeMeters = beacon.alt,
                    state = beacon.state,
                    updatedAtEpochMs = beacon.ts
                )
                val body = json.encodeToString(CustomBackendMemberPayload.serializer(), payload)
                    .toRequestBody(JSON_MEDIA_TYPE)
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/rooms/$roomCode/members")
                    .post(body)
                applyCustomAuthHeaders(reqBuilder)
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    resp.isSuccessful
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

    private suspend fun pollCustomBackend(roomCode: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = customBackendUrlProvider().trimEnd('/')
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/rooms/$roomCode/members")
                    .get()
                applyCustomAuthHeaders(reqBuilder)
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    val bodyStr = resp.body?.string().orEmpty()
                    val parsed = if (bodyStr.isBlank()) {
                        emptyList()
                    } else {
                        json.decodeFromString<List<CustomBackendMemberPayload>>(bodyStr)
                    }
                    val roomMap = roomBeacons.computeIfAbsent(roomCode) { ConcurrentHashMap() }
                    roomMap.clear()
                    parsed.forEach { p ->
                        roomMap[p.memberId] = GroupBeaconPayload(
                            memberId = p.memberId,
                            displayName = p.displayName,
                            lat = p.latitude,
                            lon = p.longitude,
                            alt = p.altitudeMeters,
                            state = p.state,
                            ts = p.updatedAtEpochMs,
                            left = false
                        )
                    }
                    pruneAndPublishPins(roomCode)
                    true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

    private fun applyBeaconToRoom(
        roomCode: String,
        beacon: GroupBeaconPayload,
        emitNow: Boolean = true
    ) {
        val roomMap = roomBeacons.computeIfAbsent(roomCode) { ConcurrentHashMap() }
        val existing = roomMap[beacon.memberId]
        if (existing == null || beacon.ts >= existing.ts) {
            roomMap[beacon.memberId] = beacon
        }
        if (emitNow) {
            pruneAndPublishPins(roomCode)
        }
    }

    private fun pruneAndPublishPins(roomCode: String) {
        val roomMap = roomBeacons[roomCode] ?: return
        val cutoffMs = nowEpochMsProvider() - MAX_MEMBER_STALE_MS
        val activePins = roomMap.values
            .filter { !it.left && it.ts >= cutoffMs && it.lat.isFinite() && it.lon.isFinite() }
            .map { b ->
                GroupLocationRepository.GroupMemberPin(
                    memberId = b.memberId,
                    displayName = b.displayName,
                    latitude = b.lat,
                    longitude = b.lon,
                    altitudeMeters = b.alt,
                    state = ActivityState.entries.firstOrNull { it.name == b.state }
                        ?: ActivityState.IDLE,
                    updatedAtEpochMs = b.ts
                )
            }
            .sortedWith(
                compareByDescending<GroupLocationRepository.GroupMemberPin> { it.memberId == localMemberId }
                    .thenByDescending { it.updatedAtEpochMs }
            )
        roomsPinsFlow.update { it + (roomCode to activePins) }
    }

    private fun applyCustomAuthHeaders(builder: Request.Builder) {
        val apiKey = customBackendApiKeyProvider()
        if (apiKey.isNotBlank()) {
            builder.header("apikey", apiKey)
            builder.header("Authorization", "Bearer $apiKey")
        }
    }

    private fun clearPersistedRoom() {
        prefs?.edit {
            remove(KEY_ACTIVE_ROOM)
            remove(KEY_EXPIRES_AT)
        }
    }

    private fun resetPublishThrottle() {
        lastAutoPublishRoom = null
        lastAutoPublishEpochMs = 0L
        lastAutoPublishLat = Double.NaN
        lastAutoPublishLon = Double.NaN
        lastAutoPublishState = null
    }

    companion object {
        const val ROOM_CODE_LENGTH = GroupRoomCrypto.ROOM_CODE_LENGTH
        const val MIN_JOIN_CODE_LENGTH = 6
        const val DEFAULT_E2EE_RELAY_BASE_URL = "https://ntfy.sh"

        private const val PREFS_NAME = "pistelab_group_room_prefs"
        private const val KEY_MEMBER_ID = "local_member_id"
        private const val KEY_ACTIVE_ROOM = "active_room_code"
        private const val KEY_DISPLAY_NAME = "active_display_name"
        private const val KEY_EXPIRES_AT = "room_expires_at_ms"

        private const val ROOM_TTL_MS = 24L * 60L * 60L * 1_000L
        private const val POLL_INTERVAL_MS = 15_000L
        private const val MAX_MEMBER_STALE_MS = 4L * 60L * 60L * 1_000L

        internal const val MIN_MOVEMENT_PUBLISH_METERS = 35.0
        internal const val MIN_MOVING_PUBLISH_INTERVAL_MS = 45_000L
        internal const val MIN_STATE_CHANGE_PUBLISH_INTERVAL_MS = 20_000L
        internal const val STATIONARY_HEARTBEAT_INTERVAL_MS = 180_000L

        private const val DEFAULT_DISPLAY_NAME = "Skier"
        private const val USER_AGENT = "PisteLab-Android/1.0"
        private val PLAIN_TEXT_MEDIA_TYPE = "text/plain; charset=utf-8".toMediaType()
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
