package app.pistelab.android.data.remote.group

import app.pistelab.android.BuildConfig
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.repository.GroupLocationRepository
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class RemoteMemberPayload(
    val memberId: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val state: String,
    val updatedAtEpochMs: Long
)

/**
 * Production implementation of [GroupLocationRepository] ("Where are you?" 24-hour temporary rooms).
 *
 * - When `GROUP_SYNC_URL` is configured in `local.properties` / Gradle props, publishes and polls
 *   live member coordinates via lightweight HTTPS JSON endpoints (`POST /rooms/{code}/members` &
 *   `GET /rooms/{code}/members`).
 * - When `GROUP_SYNC_URL` is blank, operates seamlessly in **Local Demo Mode** with realistic nearby
 *   simulated ski buddies so the full room UX, QR code, deep link, and MapLibre pins work out of
 *   the box without external backend setup.
 */
@Singleton
class HttpGroupLocationRepository @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : GroupLocationRepository {

    private val secureRandom = SecureRandom()
    private val localMemberId: String = "me-${UUID.randomUUID().toString().take(8)}"

    val isDemoMode: Boolean
        get() = BuildConfig.GROUP_SYNC_URL.isBlank()

    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    private val _activeDisplayName = MutableStateFlow("")
    val activeDisplayName: StateFlow<String> = _activeDisplayName.asStateFlow()

    private val _roomExpiresAtEpochMs = MutableStateFlow<Long?>(null)
    val roomExpiresAtEpochMs: StateFlow<Long?> = _roomExpiresAtEpochMs.asStateFlow()

    private val roomsState = MutableStateFlow<Map<String, List<GroupLocationRepository.GroupMemberPin>>>(
        emptyMap()
    )

    override suspend fun createTemporaryRoom(displayName: String): String {
        val code = generateRoomCode()
        joinRoom(code, displayName)
        return code
    }

    override suspend fun joinRoom(roomCode: String, displayName: String) {
        val normalized = normalizeRoomCode(roomCode)
        val cleanName = displayName.trim().ifBlank { DEFAULT_DISPLAY_NAME }
        _activeRoomCode.value = normalized
        _activeDisplayName.value = cleanName
        _roomExpiresAtEpochMs.value = System.currentTimeMillis() + ROOM_TTL_MS

        if (isDemoMode) {
            seedDemoMembersIfNeeded(normalized, baseLat = DEMO_BASE_LAT, baseLon = DEMO_BASE_LON, baseAlt = DEMO_BASE_ALT)
        }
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

        val selfPin = GroupLocationRepository.GroupMemberPin(
            memberId = localMemberId,
            displayName = displayName,
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitudeMeters,
            state = state,
            updatedAtEpochMs = timestampEpochMs
        )

        if (isDemoMode) {
            updateLocalRoomPin(normalized, selfPin)
            return
        }

        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = BuildConfig.GROUP_SYNC_URL.trimEnd('/')
                val payload = RemoteMemberPayload(
                    memberId = selfPin.memberId,
                    displayName = selfPin.displayName,
                    latitude = selfPin.latitude,
                    longitude = selfPin.longitude,
                    altitudeMeters = selfPin.altitudeMeters,
                    state = selfPin.state.name,
                    updatedAtEpochMs = selfPin.updatedAtEpochMs
                )
                val body = json.encodeToString(RemoteMemberPayload.serializer(), payload)
                    .toRequestBody(JSON_MEDIA_TYPE)
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/rooms/$normalized/members")
                    .post(body)
                applyAuthHeaders(reqBuilder)
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        updateLocalRoomPin(normalized, selfPin)
                    }
                }
            }
        }
    }

    override fun observeRoomMembers(roomCode: String): Flow<List<GroupLocationRepository.GroupMemberPin>> {
        val normalized = normalizeRoomCode(roomCode)
        if (isDemoMode) {
            return roomsState.map { map ->
                map[normalized].orEmpty().sortedByDescending { it.updatedAtEpochMs }
            }
        }

        return flow {
            val baseUrl = BuildConfig.GROUP_SYNC_URL.trimEnd('/')
            while (currentCoroutineContext().isActive) {
                val fetched = withContext(Dispatchers.IO) {
                    runCatching {
                        val reqBuilder = Request.Builder()
                            .url("$baseUrl/rooms/$normalized/members")
                            .get()
                        applyAuthHeaders(reqBuilder)
                        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                            if (!resp.isSuccessful) return@use null
                            val bodyStr = resp.body?.string().orEmpty()
                            if (bodyStr.isBlank()) return@use emptyList()
                            val parsed = json.decodeFromString<List<RemoteMemberPayload>>(bodyStr)
                            parsed.map { p ->
                                GroupLocationRepository.GroupMemberPin(
                                    memberId = p.memberId,
                                    displayName = p.displayName,
                                    latitude = p.latitude,
                                    longitude = p.longitude,
                                    altitudeMeters = p.altitudeMeters,
                                    state = ActivityState.entries.firstOrNull { it.name == p.state }
                                        ?: ActivityState.IDLE,
                                    updatedAtEpochMs = p.updatedAtEpochMs
                                )
                            }
                        }
                    }.getOrNull()
                }
                if (fetched != null) {
                    roomsState.update { it + (normalized to fetched) }
                }
                emit(roomsState.value[normalized].orEmpty().sortedByDescending { it.updatedAtEpochMs })
                delay(REMOTE_POLL_INTERVAL_MS)
            }
        }
    }

    override suspend fun leaveRoom(roomCode: String) {
        val normalized = normalizeRoomCode(roomCode)
        if (_activeRoomCode.value == normalized) {
            _activeRoomCode.value = null
            _roomExpiresAtEpochMs.value = null
        }
        roomsState.update { current ->
            val filtered = current[normalized].orEmpty().filterNot { it.memberId == localMemberId }
            if (filtered.isEmpty() || isDemoMode) {
                current - normalized
            } else {
                current + (normalized to filtered)
            }
        }
    }

    fun isSelfMember(memberId: String): Boolean = memberId == localMemberId

    fun normalizeRoomCode(raw: String): String =
        raw.uppercase()
            .filter { it in ROOM_CODE_ALPHABET }
            .take(ROOM_CODE_LENGTH)
            .ifBlank { generateRoomCode() }

    private fun generateRoomCode(): String = buildString(ROOM_CODE_LENGTH) {
        repeat(ROOM_CODE_LENGTH) {
            append(ROOM_CODE_ALPHABET[secureRandom.nextInt(ROOM_CODE_ALPHABET.length)])
        }
    }

    private fun seedDemoMembersIfNeeded(
        roomCode: String,
        baseLat: Double,
        baseLon: Double,
        baseAlt: Double
    ) {
        val now = System.currentTimeMillis()
        roomsState.update { current ->
            if (current[roomCode]?.any { it.memberId.startsWith("demo-") } == true) {
                return@update current
            }
            val demoPins = listOf(
                GroupLocationRepository.GroupMemberPin(
                    memberId = "demo-matej",
                    displayName = "Matej",
                    latitude = baseLat + 0.0024,
                    longitude = baseLon + 0.0031,
                    altitudeMeters = baseAlt + 145.0,
                    state = ActivityState.SKIING,
                    updatedAtEpochMs = now - 12_000L
                ),
                GroupLocationRepository.GroupMemberPin(
                    memberId = "demo-zuzka",
                    displayName = "Zuzka",
                    latitude = baseLat - 0.0018,
                    longitude = baseLon + 0.0022,
                    altitudeMeters = baseAlt - 60.0,
                    state = ActivityState.LIFT,
                    updatedAtEpochMs = now - 25_000L
                )
            )
            current + (roomCode to (current[roomCode].orEmpty() + demoPins))
        }
    }

    private fun updateLocalRoomPin(
        roomCode: String,
        selfPin: GroupLocationRepository.GroupMemberPin
    ) {
        val now = selfPin.updatedAtEpochMs
        val angle = (now / 15_000.0) % (2.0 * Math.PI)
        roomsState.update { current ->
            val others = current[roomCode].orEmpty().filterNot { it.memberId == localMemberId }
            val updatedOthers = if (isDemoMode) {
                val baseList = if (others.isEmpty()) {
                    listOf(
                        GroupLocationRepository.GroupMemberPin(
                            memberId = "demo-matej",
                            displayName = "Matej",
                            latitude = selfPin.latitude + 0.0021,
                            longitude = selfPin.longitude + 0.0027,
                            altitudeMeters = selfPin.altitudeMeters + 120.0,
                            state = ActivityState.SKIING,
                            updatedAtEpochMs = now - 8_000L
                        ),
                        GroupLocationRepository.GroupMemberPin(
                            memberId = "demo-zuzka",
                            displayName = "Zuzka",
                            latitude = selfPin.latitude - 0.0015,
                            longitude = selfPin.longitude + 0.0019,
                            altitudeMeters = (selfPin.altitudeMeters - 55.0).coerceAtLeast(300.0),
                            state = ActivityState.LIFT,
                            updatedAtEpochMs = now - 16_000L
                        )
                    )
                } else {
                    others.mapIndexed { idx, pin ->
                        if (pin.memberId.startsWith("demo-")) {
                            val dLat = (if (idx == 0) 0.0020 else -0.0015) + 0.0003 * sin(angle + idx)
                            val dLon = (if (idx == 0) 0.0024 else 0.0018) + 0.0003 * cos(angle + idx)
                            pin.copy(
                                latitude = selfPin.latitude + dLat,
                                longitude = selfPin.longitude + dLon,
                                altitudeMeters = (selfPin.altitudeMeters + if (idx == 0) 110.0 else -45.0)
                                    .coerceAtLeast(300.0),
                                updatedAtEpochMs = now - (idx + 1) * 7_000L
                            )
                        } else {
                            pin
                        }
                    }
                }
                baseList
            } else {
                others
            }
            current + (roomCode to (listOf(selfPin) + updatedOthers))
        }
    }

    private fun applyAuthHeaders(builder: Request.Builder) {
        val apiKey = BuildConfig.GROUP_SYNC_API_KEY
        if (apiKey.isNotBlank()) {
            builder.header("apikey", apiKey)
            builder.header("Authorization", "Bearer $apiKey")
        }
    }

    companion object {
        const val ROOM_CODE_LENGTH = 6
        private const val ROOM_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        private const val ROOM_TTL_MS = 24L * 60L * 60L * 1_000L
        private const val REMOTE_POLL_INTERVAL_MS = 15_000L
        private const val DEFAULT_DISPLAY_NAME = "Skier"
        private const val DEMO_BASE_LAT = 48.9436
        private const val DEMO_BASE_LON = 19.5931
        private const val DEMO_BASE_ALT = 1670.0
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
