package app.pistelab.android.ui.group

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.group.GroupSyncConnectionState
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.sensor.LocationDataSource
import app.pistelab.android.data.sensor.RawLocationFix
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.engine.QrMatrixGenerator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.LiveUserLocationMarker
import app.pistelab.android.ui.map.MapAnnotationPin
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class GroupMemberRowUi(
    val memberId: String,
    val displayName: String,
    val isSelf: Boolean,
    val latitude: Double,
    val longitude: Double,
    val state: ActivityState,
    val stateLabel: UiText,
    val altitude: FormattedQuantity,
    val distanceFromMe: FormattedQuantity?,
    val updatedTimeText: String
)

@Immutable
data class GroupUiState(
    val displayNameInput: String = "",
    val joinCodeInput: String = "",
    val activeRoomCode: String? = null,
    val inviteDeepLink: String = "",
    val qrMatrix: QrMatrixGenerator.QrMatrix? = null,
    val connectionState: GroupSyncConnectionState = GroupSyncConnectionState.IDLE,
    val lastSyncTimeText: String? = null,
    val hasLocationPermission: Boolean = false,
    val liveUserLocation: LiveUserLocationMarker? = null,
    val mapPins: List<MapAnnotationPin> = emptyList(),
    val members: List<GroupMemberRowUi> = emptyList(),
    val isBusy: Boolean = false,
    val isRefreshing: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val groupRepository: HttpGroupLocationRepository,
    private val trackingSessionController: TrackingSessionController,
    private val locationDataSource: LocationDataSource,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val initialCode = GroupRoomCrypto.normalizeRoomCode(
        savedStateHandle.get<String>("initialRoomCode").orEmpty()
    )

    private val displayNameFlow = MutableStateFlow(groupRepository.activeDisplayName.value)
    private val joinCodeFlow = MutableStateFlow(initialCode)
    private val isBusyFlow = MutableStateFlow(false)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val isScreenResumedFlow = MutableStateFlow(false)
    private val hasLocationPermissionFlow = MutableStateFlow(locationDataSource.hasLocationPermission())
    private val previewFixFlow = MutableStateFlow<RawLocationFix?>(null)

    private val activeMembersFlow = groupRepository.activeRoomCode.flatMapLatest { code ->
        if (code.isNullOrBlank()) flowOf(emptyList()) else groupRepository.observeRoomMembers(code)
    }

    init {
        observeForegroundLocationWhenNotRecording()
    }

    private fun observeForegroundLocationWhenNotRecording() {
        viewModelScope.launch {
            combine(
                isScreenResumedFlow,
                hasLocationPermissionFlow,
                groupRepository.activeRoomCode,
                trackingSessionController.snapshot
            ) { resumed, hasPerm, roomCode, snap ->
                val isRecording = snap.status == RecordingLifecycleStatus.RECORDING
                resumed && hasPerm && !roomCode.isNullOrBlank() && !isRecording
            }
                .distinctUntilChanged()
                .collectLatest { shouldStreamPreview ->
                    if (!shouldStreamPreview) return@collectLatest
                    locationDataSource.observeForegroundPreviewLocations().collect { fix ->
                        previewFixFlow.value = fix
                        val activeCode = groupRepository.activeRoomCode.value ?: return@collect
                        groupRepository.publishLocationIfNeeded(
                            roomCode = activeCode,
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            altitudeMeters = fix.gpsAltitudeMeters,
                            state = ActivityState.IDLE,
                            timestampEpochMs = System.currentTimeMillis()
                        )
                    }
                }
        }
    }

    private data class InputSlice(
        val displayName: String,
        val joinCode: String,
        val isBusy: Boolean,
        val isRefreshing: Boolean,
        val hasPermission: Boolean
    )

    private data class SyncSlice(
        val activeRoomCode: String?,
        val connectionState: GroupSyncConnectionState,
        val lastSyncEpochMs: Long?,
        val previewFix: RawLocationFix?
    )

    private val inputSliceFlow = combine(
        displayNameFlow,
        joinCodeFlow,
        isBusyFlow,
        isRefreshingFlow,
        hasLocationPermissionFlow
    ) { name, code, busy, refreshing, hasPerm ->
        InputSlice(name, code, busy, refreshing, hasPerm)
    }

    private val syncSliceFlow = combine(
        groupRepository.activeRoomCode,
        groupRepository.connectionState,
        groupRepository.lastSyncEpochMs,
        previewFixFlow
    ) { roomCode, connState, lastSyncMs, previewFix ->
        SyncSlice(roomCode, connState, lastSyncMs, previewFix)
    }

    val uiState: StateFlow<GroupUiState> = combine(
        inputSliceFlow,
        syncSliceFlow,
        activeMembersFlow,
        trackingSessionController.snapshot,
        userPreferencesRepository.userPreferences
    ) { input, sync, rawMembers, snap, prefs ->
        val system = prefs.measurementSystem
        val activeCode = sync.activeRoomCode

        val effectiveLat = snap.latestLatitude ?: sync.previewFix?.latitude
        val effectiveLon = snap.latestLongitude ?: sync.previewFix?.longitude
        val effectiveBearing = snap.latestBearingDeg ?: sync.previewFix?.bearingDeg
        val effectiveAccuracy = snap.horizontalAccuracyMeters ?: sync.previewFix?.horizontalAccuracyMeters ?: 12f
        val effectiveSpeed = if (snap.status == RecordingLifecycleStatus.RECORDING) {
            snap.currentSpeedMps
        } else {
            sync.previewFix?.speedMps ?: 0f
        }

        val liveUserMarker = if (effectiveLat != null && effectiveLon != null) {
            LiveUserLocationMarker(
                latitude = effectiveLat,
                longitude = effectiveLon,
                horizontalAccuracyMeters = effectiveAccuracy,
                bearingDeg = effectiveBearing,
                isMoving = effectiveSpeed > 1.2f
            )
        } else {
            null
        }

        val deepLink = if (!activeCode.isNullOrBlank()) {
            GroupRoomCrypto.buildInviteUrl(activeCode)
        } else {
            ""
        }
        val qrMatrix = if (deepLink.isNotEmpty()) QrMatrixGenerator.encode(deepLink) else null

        val rows = rawMembers.map { pin ->
            val isSelf = groupRepository.isSelfMember(pin.memberId)
            val dist = if (!isSelf && effectiveLat != null && effectiveLon != null) {
                val meters = GeoMath.haversineDistanceMeters(effectiveLat, effectiveLon, pin.latitude, pin.longitude)
                UnitFormatter.formatDistance(meters, system)
            } else {
                null
            }
            GroupMemberRowUi(
                memberId = pin.memberId,
                displayName = pin.displayName,
                isSelf = isSelf,
                latitude = pin.latitude,
                longitude = pin.longitude,
                state = pin.state,
                stateLabel = activityStateUiText(pin.state),
                altitude = UnitFormatter.formatAltitude(pin.altitudeMeters, system),
                distanceFromMe = dist,
                updatedTimeText = UnitFormatter.formatTime(pin.updatedAtEpochMs, is24Hour = true)
            )
        }

        val pins = rawMembers
            .filterNot { groupRepository.isSelfMember(it.memberId) }
            .map { member ->
                val accent = when (member.state) {
                    ActivityState.SKIING -> "#00E5FF"
                    ActivityState.SKINNING -> "#2BD97A"
                    ActivityState.LIFT -> "#FFB300"
                    ActivityState.QUEUE -> "#A855F7"
                    ActivityState.IDLE,
                    ActivityState.UNKNOWN -> "#F97316"
                }
                MapAnnotationPin(
                    id = member.memberId,
                    latitude = member.latitude,
                    longitude = member.longitude,
                    label = member.displayName.take(12),
                    accentHex = accent
                )
            }

        GroupUiState(
            displayNameInput = input.displayName,
            joinCodeInput = input.joinCode,
            activeRoomCode = activeCode,
            inviteDeepLink = deepLink,
            qrMatrix = qrMatrix,
            connectionState = sync.connectionState,
            lastSyncTimeText = sync.lastSyncEpochMs?.let { UnitFormatter.formatTime(it, is24Hour = true) },
            hasLocationPermission = input.hasPermission,
            liveUserLocation = liveUserMarker,
            mapPins = pins,
            members = rows,
            isBusy = input.isBusy,
            isRefreshing = input.isRefreshing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = GroupUiState(
            displayNameInput = groupRepository.activeDisplayName.value,
            joinCodeInput = initialCode,
            activeRoomCode = groupRepository.activeRoomCode.value,
            connectionState = groupRepository.connectionState.value,
            hasLocationPermission = hasLocationPermissionFlow.value
        )
    )

    fun onScreenResumedChanged(resumed: Boolean) {
        isScreenResumedFlow.value = resumed
        if (resumed) {
            hasLocationPermissionFlow.value = locationDataSource.hasLocationPermission()
            if (!groupRepository.activeRoomCode.value.isNullOrBlank()) {
                groupRepository.triggerImmediateRefresh()
            }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        hasLocationPermissionFlow.value = granted || locationDataSource.hasLocationPermission()
        if (hasLocationPermissionFlow.value) {
            val activeCode = groupRepository.activeRoomCode.value
            if (!activeCode.isNullOrBlank()) {
                viewModelScope.launch {
                    publishImmediateFixIfAvailable(activeCode)
                }
            }
        }
    }

    fun onDisplayNameChanged(value: String) {
        displayNameFlow.value = value.take(24)
    }

    fun onJoinCodeChanged(value: String) {
        joinCodeFlow.value = GroupRoomCrypto.normalizeRoomCode(value)
    }

    fun onCreateRoomClicked() {
        viewModelScope.launch {
            isBusyFlow.value = true
            try {
                val code = groupRepository.createTemporaryRoom(displayNameFlow.value)
                publishImmediateFixIfAvailable(code)
            } finally {
                isBusyFlow.value = false
            }
        }
    }

    fun onJoinRoomClicked() {
        val code = GroupRoomCrypto.normalizeRoomCode(joinCodeFlow.value)
        if (code.length < HttpGroupLocationRepository.MIN_JOIN_CODE_LENGTH) return
        viewModelScope.launch {
            isBusyFlow.value = true
            try {
                groupRepository.joinRoom(code, displayNameFlow.value)
                val normalized = groupRepository.activeRoomCode.value ?: code
                publishImmediateFixIfAvailable(normalized)
            } finally {
                isBusyFlow.value = false
            }
        }
    }

    fun onRefreshAndPublishNowClicked() {
        val active = groupRepository.activeRoomCode.value ?: return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            try {
                publishImmediateFixIfAvailable(active)
                groupRepository.pollRoomOnce(active)
                groupRepository.triggerImmediateRefresh()
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    fun onLeaveRoomClicked() {
        val active = groupRepository.activeRoomCode.value ?: return
        viewModelScope.launch {
            isBusyFlow.value = true
            try {
                groupRepository.leaveRoom(active)
            } finally {
                isBusyFlow.value = false
            }
        }
    }

    private suspend fun publishImmediateFixIfAvailable(roomCode: String) {
        val snap = trackingSessionController.snapshot.value
        val snapLat = snap.latestLatitude
        val snapLon = snap.latestLongitude
        if (snapLat != null && snapLon != null) {
            groupRepository.publishLocation(
                roomCode = roomCode,
                latitude = snapLat,
                longitude = snapLon,
                altitudeMeters = snap.currentAltitudeMeters ?: 1200.0,
                state = snap.activityState,
                timestampEpochMs = System.currentTimeMillis()
            )
            return
        }

        if (!locationDataSource.hasLocationPermission()) return
        val fix = runCatching { locationDataSource.getCurrentOrLastLocation() }.getOrNull() ?: return
        previewFixFlow.value = fix
        groupRepository.publishLocation(
            roomCode = roomCode,
            latitude = fix.latitude,
            longitude = fix.longitude,
            altitudeMeters = fix.gpsAltitudeMeters,
            state = ActivityState.IDLE,
            timestampEpochMs = System.currentTimeMillis()
        )
    }

    private fun activityStateUiText(state: ActivityState): UiText = when (state) {
        ActivityState.SKIING -> UiText.StringResource(R.string.state_badge_skiing)
        ActivityState.SKINNING -> UiText.StringResource(R.string.state_badge_skinning)
        ActivityState.LIFT -> UiText.StringResource(R.string.state_badge_lift)
        ActivityState.QUEUE -> UiText.StringResource(R.string.state_badge_queue)
        ActivityState.IDLE,
        ActivityState.UNKNOWN -> UiText.StringResource(R.string.state_badge_idle)
    }
}
