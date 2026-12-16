package app.pistelab.android.data.remote.group

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.pistelab.android.BuildConfig
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.group.DecodedGroupPayload
import app.pistelab.android.domain.group.GroupBeaconCodec
import app.pistelab.android.domain.group.GroupBeaconPayload
import app.pistelab.android.domain.group.GroupDailyStats
import app.pistelab.android.domain.group.GroupLeaderboardCalculator
import app.pistelab.android.domain.group.GroupMeetupNavigator
import app.pistelab.android.domain.group.GroupMeetupPin
import app.pistelab.android.domain.group.GroupMeetupPinPayload
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.domain.group.GroupRoomExpiryCalculator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.repository.GroupLocationRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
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
    val updatedAtEpochMs: Long,
    val quickStatus: String? = null,
    val statusUpdatedAtMs: Long? = null,
    val dailyRunsCount: Int? = null,
    val dailyVerticalDropM: Double? = null,
    val dailyMaxSpeedMs: Float? = null,
    val dailySkiDistanceM: Double? = null,
    val meetupPin: GroupMeetupPinPayload? = null,
    val roomExpiresAtMs: Long? = null
)

/**
 * Real multi-device implementation of [GroupLocationRepository] ("Where are you?" 24-hour rooms),
 * supporting E2EE Groups v2 (Meet-up Pin, 1-Tap Quick Statuses, and Opt-In Daily Leaderboard)
 * with 100% backward compatibility with v1 beacons.
 *
 * Works 100% out-of-the-box with ZERO server setup:
 * - By default, uses an **End-to-End Encrypted (AES-256-GCM) HTTPS Relay** (`https://ntfy.sh`)
 *   with SHA-256 derived topic IDs, incremental `since=<lastId>` polling, leave tombstones, and
 *   adaptive movement throttling (well within free daily quotas for an entire 8-hour ski day).
 * - When `GROUP_SYNC_URL` is configured in `local.properties` / Gradle props, switches seamlessly
 *   to the custom REST/Supabase JSON endpoint (`POST/GET /rooms/{code}/members`).
 * - Persists active room membership, display name, opt-in daily stats preference, and stable
 *   member ID in `SharedPreferences` across app restarts until the 24-hour TTL expires or the user
 *   leaves the room.
 */
@Singleton
class HttpGroupLocationRepository internal constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val prefs: SharedPreferences?,
    private val customBackendUrlProvider: () -> String,
    private val customBackendApiKeyProvider: () -> String,
    private val relayBaseUrlProvider: () -> String,
    private val nowEpochMsProvider: () -> Long,
    private val skiSessionRepository: SkiSessionRepository? = null
) : GroupLocationRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        json: Json,
        skiSessionRepository: SkiSessionRepository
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
        nowEpochMsProvider = { System.currentTimeMillis() },
        skiSessionRepository = skiSessionRepository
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

    private val _shareDailyStatsWithGroup = MutableStateFlow(
        prefs?.getBoolean(KEY_SHARE_DAILY_STATS, false) ?: false
    )
    val shareDailyStatsWithGroup: StateFlow<Boolean> = _shareDailyStatsWithGroup.asStateFlow()

    private val _localQuickStatus = MutableStateFlow(GroupQuickStatus.NONE)
    val localQuickStatus: StateFlow<GroupQuickStatus> = _localQuickStatus.asStateFlow()

    private val _localQuickStatusUpdatedAtMs = MutableStateFlow<Long?>(null)
    val localQuickStatusUpdatedAtMs: StateFlow<Long?> = _localQuickStatusUpdatedAtMs.asStateFlow()

    // Per-room in-memory latest state per member (keyed by roomCode -> memberId -> beacon)
    private val roomBeacons = ConcurrentHashMap<String, ConcurrentHashMap<String, GroupBeaconPayload>>()
    // Per-room latest merged meet-up pin record (including clear tombstones for LWW convergence)
    private val roomMeetupRecords = ConcurrentHashMap<String, GroupMeetupPinPayload>()
    // Incremental ntfy cursor per room so each poll downloads only strictly new messages
    private val lastRelayMessageIds = ConcurrentHashMap<String, String>()
    private val roomsPinsFlow = MutableStateFlow<Map<String, List<GroupLocationRepository.GroupMemberPin>>>(
        emptyMap()
    )
    private val roomsMeetupFlow = MutableStateFlow<Map<String, GroupMeetupPin?>>(emptyMap())
    private val manualRefreshSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    @Volatile
    private var cachedLocalDailyStats: GroupDailyStats? = null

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
                val savedStatus = GroupQuickStatus.fromWire(prefs?.getString(KEY_QUICK_STATUS, null))
                val savedStatusTs = prefs?.getLong(KEY_QUICK_STATUS_TS, 0L) ?: 0L
                if (savedStatus != GroupQuickStatus.NONE &&
                    savedStatusTs > 0L &&
                    nowEpochMsProvider() - savedStatusTs <= MAX_QUICK_STATUS_AGE_MS
                ) {
                    _localQuickStatus.value = savedStatus
                    _localQuickStatusUpdatedAtMs.value = savedStatusTs
                }
            }
        } else if (!savedRoom.isNullOrBlank()) {
            clearPersistedRoom()
        }
    }

    fun getLocalMemberId(): String = localMemberId

    fun setShareDailyStatsWithGroup(enabled: Boolean) {
        _shareDailyStatsWithGroup.value = enabled
        prefs?.edit { putBoolean(KEY_SHARE_DAILY_STATS, enabled) }
    }

    fun updateLocalDailyStats(stats: GroupDailyStats?) {
        cachedLocalDailyStats = stats?.sanitized()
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

        if (_activeRoomCode.value != normalized) {
            clearLocalQuickStatus()
        }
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

        // Immediate initial fetch so joining a friend's room reveals everyone & any meet-up pin right away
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
        val beacon = buildLocalBeacon(
            roomCode = normalized,
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitudeMeters,
            state = state,
            timestampEpochMs = timestampEpochMs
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
            postBeaconToE2eeRelay(normalized, beacon)
        }

        updateSyncResult(ok)
    }

    override suspend fun publishQuickStatus(
        roomCode: String,
        status: GroupQuickStatus,
        latitude: Double?,
        longitude: Double?,
        altitudeMeters: Double?,
        activityState: ActivityState,
        timestampEpochMs: Long
    ) {
        val normalized = normalizeRoomCode(roomCode)
        _localQuickStatus.value = status
        _localQuickStatusUpdatedAtMs.value = if (status == GroupQuickStatus.NONE) null else timestampEpochMs
        prefs?.edit {
            if (status == GroupQuickStatus.NONE) {
                remove(KEY_QUICK_STATUS)
                remove(KEY_QUICK_STATUS_TS)
            } else {
                putString(KEY_QUICK_STATUS, status.name)
                putLong(KEY_QUICK_STATUS_TS, timestampEpochMs)
            }
        }

        val existingSelf = roomBeacons[normalized]?.get(localMemberId)?.takeIf { !it.left }
        val effectiveLat = latitude?.takeIf { it.isFinite() } ?: existingSelf?.lat
        val effectiveLon = longitude?.takeIf { it.isFinite() } ?: existingSelf?.lon
        val effectiveAlt = altitudeMeters?.takeIf { it.isFinite() } ?: existingSelf?.alt ?: 0.0

        if (effectiveLat != null && effectiveLon != null) {
            publishLocation(
                roomCode = normalized,
                latitude = effectiveLat,
                longitude = effectiveLon,
                altitudeMeters = effectiveAlt,
                state = activityState,
                timestampEpochMs = timestampEpochMs
            )
        }
    }

    override suspend fun setMeetupPin(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        label: String,
        timestampEpochMs: Long
    ) {
        if (!latitude.isFinite() || !longitude.isFinite()) return
        val normalized = normalizeRoomCode(roomCode)
        val displayName = _activeDisplayName.value.ifBlank { DEFAULT_DISPLAY_NAME }
        val cleanLabel = label.trim().take(GroupMeetupPinPayload.MAX_MEETUP_LABEL_LENGTH)
        val payload = GroupMeetupPinPayload(
            lat = latitude,
            lon = longitude,
            label = cleanLabel,
            setByMemberId = localMemberId,
            setByName = displayName,
            updatedAtMs = timestampEpochMs,
            cleared = false
        )
        broadcastMeetupPinRecord(normalized, payload, timestampEpochMs)
    }

    override suspend fun clearMeetupPin(
        roomCode: String,
        timestampEpochMs: Long
    ) {
        val normalized = normalizeRoomCode(roomCode)
        val displayName = _activeDisplayName.value.ifBlank { DEFAULT_DISPLAY_NAME }
        val payload = GroupMeetupPinPayload(
            setByMemberId = localMemberId,
            setByName = displayName,
            updatedAtMs = timestampEpochMs,
            cleared = true
        )
        broadcastMeetupPinRecord(normalized, payload, timestampEpochMs)
    }

    private suspend fun broadcastMeetupPinRecord(
        normalizedRoomCode: String,
        payload: GroupMeetupPinPayload,
        timestampEpochMs: Long
    ) {
        applyMeetupRecord(normalizedRoomCode, payload)

        val existingSelf = roomBeacons[normalizedRoomCode]?.get(localMemberId)?.takeIf { !it.left }
        val ok = if (existingSelf != null && existingSelf.lat.isFinite() && existingSelf.lon.isFinite()) {
            val state = ActivityState.entries.firstOrNull { it.name == existingSelf.state }
                ?: ActivityState.IDLE
            val beacon = buildLocalBeacon(
                roomCode = normalizedRoomCode,
                latitude = existingSelf.lat,
                longitude = existingSelf.lon,
                altitudeMeters = existingSelf.alt,
                state = state,
                timestampEpochMs = maxOf(timestampEpochMs, existingSelf.ts + 1L)
            )
            applyBeaconToRoom(normalizedRoomCode, beacon)
            if (isUsingCustomBackend) {
                postToCustomBackend(normalizedRoomCode, beacon)
            } else {
                postBeaconToE2eeRelay(normalizedRoomCode, beacon)
            }
        } else if (!isUsingCustomBackend) {
            postMeetupEventToE2eeRelay(normalizedRoomCode, payload)
        } else {
            true
        }

        updateSyncResult(ok)
    }

    fun triggerImmediateRefresh() {
        manualRefreshSignals.tryEmit(Unit)
    }

    override suspend fun extendRoomBy24Hours(roomCode: String): Long? {
        val normalized = normalizeRoomCode(roomCode)
        if (_activeRoomCode.value != normalized) return null

        val now = nowEpochMsProvider()
        val currentExpiry = _roomExpiresAtEpochMs.value
        val newExpiresAt = GroupRoomExpiryCalculator.extendBy24Hours(
            currentExpiresAtEpochMs = currentExpiry,
            nowEpochMs = now
        )
        _roomExpiresAtEpochMs.value = newExpiresAt
        prefs?.edit { putLong(KEY_EXPIRES_AT, newExpiresAt) }

        val existingSelf = roomBeacons[normalized]?.get(localMemberId)?.takeIf { !it.left }
        val ok = if (existingSelf != null && existingSelf.lat.isFinite() && existingSelf.lon.isFinite()) {
            val state = ActivityState.entries.firstOrNull { it.name == existingSelf.state }
                ?: ActivityState.IDLE
            val beacon = buildLocalBeacon(
                roomCode = normalized,
                latitude = existingSelf.lat,
                longitude = existingSelf.lon,
                altitudeMeters = existingSelf.alt,
                state = state,
                timestampEpochMs = maxOf(now, existingSelf.ts + 1L)
            )
            applyBeaconToRoom(normalized, beacon)
            if (isUsingCustomBackend) {
                postToCustomBackend(normalized, beacon)
            } else {
                postBeaconToE2eeRelay(normalized, beacon)
            }
        } else if (!isUsingCustomBackend) {
            postRoomExtensionEventToE2eeRelay(normalized, newExpiresAt, now)
        } else {
            true
        }

        updateSyncResult(ok)
        return newExpiresAt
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

    override fun observeMeetupPin(roomCode: String): Flow<GroupMeetupPin?> {
        val normalized = normalizeRoomCode(roomCode)
        return roomsMeetupFlow
            .map { it[normalized] }
            .distinctUntilChanged()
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
            runCatching { postBeaconToE2eeRelay(normalized, tombstone) }
        }

        if (_activeRoomCode.value == normalized) {
            _activeRoomCode.value = null
            _roomExpiresAtEpochMs.value = null
            _connectionState.value = GroupSyncConnectionState.IDLE
            clearLocalQuickStatus()
            clearPersistedRoom()
        }
        resetPublishThrottle()
        roomBeacons.remove(normalized)
        roomMeetupRecords.remove(normalized)
        lastRelayMessageIds.remove(normalized)
        roomsPinsFlow.update { it - normalized }
        roomsMeetupFlow.update { it - normalized }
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

    private suspend fun buildLocalBeacon(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        state: ActivityState,
        timestampEpochMs: Long
    ): GroupBeaconPayload {
        val displayName = _activeDisplayName.value.ifBlank { DEFAULT_DISPLAY_NAME }
        val status = _localQuickStatus.value
        val statusTs = _localQuickStatusUpdatedAtMs.value
        val isStatusFresh = status != GroupQuickStatus.NONE &&
            statusTs != null &&
            (timestampEpochMs - statusTs) <= MAX_QUICK_STATUS_AGE_MS

        val dailyStats = if (_shareDailyStatsWithGroup.value) {
            resolveDailyStatsForPublish(timestampEpochMs)
        } else {
            null
        }

        val currentMeetup = roomMeetupRecords[roomCode]

        return GroupBeaconPayload(
            memberId = localMemberId,
            displayName = displayName,
            lat = latitude,
            lon = longitude,
            alt = altitudeMeters,
            state = state.name,
            ts = timestampEpochMs,
            left = false,
            quickStatus = if (isStatusFresh) status.name else null,
            statusUpdatedAtMs = if (isStatusFresh) statusTs else null,
            dailyRunsCount = dailyStats?.runsCount,
            dailyVerticalDropM = dailyStats?.verticalDropMeters,
            dailyMaxSpeedMs = dailyStats?.maxSpeedMps,
            dailySkiDistanceM = dailyStats?.skiDistanceMeters,
            meetupPin = currentMeetup,
            roomExpiresAtMs = _roomExpiresAtEpochMs.value
        )
    }

    private suspend fun resolveDailyStatsForPublish(nowEpochMs: Long): GroupDailyStats? {
        cachedLocalDailyStats?.let { return it }
        val repo = skiSessionRepository ?: return null
        val sessions = runCatching { repo.observeAllSessions().firstOrNull() }.getOrNull() ?: return null
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
        val startOfDayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfDayMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return GroupLeaderboardCalculator.computeTodayDailyStats(
            sessions = sessions,
            startOfDayEpochMs = startOfDayMs,
            endOfDayEpochMs = endOfDayMs
        )
    }

    private fun updateSyncResult(ok: Boolean) {
        if (ok) {
            _connectionState.value = GroupSyncConnectionState.LIVE
            _lastSyncEpochMs.value = nowEpochMsProvider()
        } else {
            _connectionState.value = GroupSyncConnectionState.OFFLINE
        }
    }

    private suspend fun postBeaconToE2eeRelay(roomCode: String, beacon: GroupBeaconPayload): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val ciphertext = GroupBeaconCodec.encryptBeacon(roomCode, beacon)
                postCiphertextToE2eeRelay(roomCode, ciphertext)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

    private suspend fun postMeetupEventToE2eeRelay(
        roomCode: String,
        meetupPin: GroupMeetupPinPayload
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val ciphertext = GroupBeaconCodec.encryptMeetupEvent(roomCode, meetupPin)
            postCiphertextToE2eeRelay(roomCode, ciphertext)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun postRoomExtensionEventToE2eeRelay(
        roomCode: String,
        roomExpiresAtMs: Long,
        updatedAtMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val ciphertext = GroupBeaconCodec.encryptRoomExtensionEvent(
                roomCode = roomCode,
                roomExpiresAtMs = roomExpiresAtMs,
                updatedAtMs = updatedAtMs
            )
            postCiphertextToE2eeRelay(roomCode, ciphertext)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
    }

    private fun postCiphertextToE2eeRelay(roomCode: String, ciphertext: String): Boolean {
        val baseUrl = relayBaseUrlProvider().trimEnd('/')
        val topic = GroupRoomCrypto.deriveRelayTopic(roomCode)
        val req = Request.Builder()
            .url("$baseUrl/$topic")
            .post(ciphertext.toRequestBody(PLAIN_TEXT_MEDIA_TYPE))
            .header("User-Agent", USER_AGENT)
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            resp.isSuccessful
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

                when (val decoded = GroupBeaconCodec.decryptPayload(roomCode, wire.message)) {
                    is DecodedGroupPayload.MemberBeacon -> {
                        applyBeaconToRoom(roomCode, decoded.beacon, emitNow = false)
                    }
                    is DecodedGroupPayload.MeetupEvent -> {
                        applyMeetupRecord(roomCode, decoded.meetupPin)
                    }
                    is DecodedGroupPayload.RoomExtensionEvent -> {
                        applyPeerRoomExpiryIfLonger(roomCode, decoded.roomExpiresAtMs)
                    }
                    null -> Unit
                }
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
                    updatedAtEpochMs = beacon.ts,
                    quickStatus = beacon.quickStatus,
                    statusUpdatedAtMs = beacon.statusUpdatedAtMs,
                    dailyRunsCount = beacon.dailyRunsCount,
                    dailyVerticalDropM = beacon.dailyVerticalDropM,
                    dailyMaxSpeedMs = beacon.dailyMaxSpeedMs,
                    dailySkiDistanceM = beacon.dailySkiDistanceM,
                    meetupPin = beacon.meetupPin,
                    roomExpiresAtMs = beacon.roomExpiresAtMs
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
                            left = false,
                            quickStatus = p.quickStatus,
                            statusUpdatedAtMs = p.statusUpdatedAtMs,
                            dailyRunsCount = p.dailyRunsCount,
                            dailyVerticalDropM = p.dailyVerticalDropM,
                            dailyMaxSpeedMs = p.dailyMaxSpeedMs,
                            dailySkiDistanceM = p.dailySkiDistanceM,
                            meetupPin = p.meetupPin,
                            roomExpiresAtMs = p.roomExpiresAtMs
                        )
                        p.meetupPin?.let { applyMeetupRecord(roomCode, it) }
                        applyPeerRoomExpiryIfLonger(roomCode, p.roomExpiresAtMs)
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
        beacon.meetupPin?.let { applyMeetupRecord(roomCode, it) }
        applyPeerRoomExpiryIfLonger(roomCode, beacon.roomExpiresAtMs)
        if (emitNow) {
            pruneAndPublishPins(roomCode)
        }
    }

    private fun applyPeerRoomExpiryIfLonger(roomCode: String, incomingExpiresAtMs: Long?) {
        if (_activeRoomCode.value != roomCode) return
        val merged = GroupRoomExpiryCalculator.mergePeerExpiry(
            localExpiresAtEpochMs = _roomExpiresAtEpochMs.value,
            peerExpiresAtEpochMs = incomingExpiresAtMs,
            nowEpochMs = nowEpochMsProvider()
        ) ?: return
        _roomExpiresAtEpochMs.value = merged
        prefs?.edit { putLong(KEY_EXPIRES_AT, merged) }
    }

    private fun applyMeetupRecord(roomCode: String, incoming: GroupMeetupPinPayload) {
        val merged = roomMeetupRecords.compute(roomCode) { _, existing ->
            GroupMeetupNavigator.mergeMeetupRecord(existing, incoming)
        }
        val activePin = merged?.toDomainOrNull()
        roomsMeetupFlow.update { it + (roomCode to activePin) }
    }

    private fun pruneAndPublishPins(roomCode: String) {
        val roomMap = roomBeacons[roomCode] ?: return
        val now = nowEpochMsProvider()
        val cutoffMs = now - MAX_MEMBER_STALE_MS
        val statusCutoffMs = now - MAX_QUICK_STATUS_AGE_MS
        val activePins = roomMap.values
            .filter { !it.left && it.ts >= cutoffMs && it.lat.isFinite() && it.lon.isFinite() }
            .map { b ->
                val rawStatus = b.extractQuickStatus()
                val effectiveStatusTs = b.statusUpdatedAtMs ?: b.ts
                val isStatusFresh = rawStatus != GroupQuickStatus.NONE && effectiveStatusTs >= statusCutoffMs
                GroupLocationRepository.GroupMemberPin(
                    memberId = b.memberId,
                    displayName = b.displayName,
                    latitude = b.lat,
                    longitude = b.lon,
                    altitudeMeters = b.alt,
                    state = ActivityState.entries.firstOrNull { it.name == b.state }
                        ?: ActivityState.IDLE,
                    updatedAtEpochMs = b.ts,
                    quickStatus = if (isStatusFresh) rawStatus else GroupQuickStatus.NONE,
                    statusUpdatedAtEpochMs = if (isStatusFresh) effectiveStatusTs else null,
                    dailyStats = b.extractDailyStats()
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

    private fun clearLocalQuickStatus() {
        _localQuickStatus.value = GroupQuickStatus.NONE
        _localQuickStatusUpdatedAtMs.value = null
        prefs?.edit {
            remove(KEY_QUICK_STATUS)
            remove(KEY_QUICK_STATUS_TS)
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
        private const val KEY_SHARE_DAILY_STATS = "share_daily_stats_with_group"
        private const val KEY_QUICK_STATUS = "local_quick_status"
        private const val KEY_QUICK_STATUS_TS = "local_quick_status_ts"

        private const val ROOM_TTL_MS = GroupRoomExpiryCalculator.DEFAULT_ROOM_TTL_MS
        private const val POLL_INTERVAL_MS = 15_000L
        private const val MAX_MEMBER_STALE_MS = 4L * 60L * 60L * 1_000L
        private const val MAX_QUICK_STATUS_AGE_MS = 4L * 60L * 60L * 1_000L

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
