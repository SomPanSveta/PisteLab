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
import app.pistelab.android.domain.group.GroupLeaderboardCalculator
import app.pistelab.android.domain.group.GroupLeaderboardMetric
import app.pistelab.android.domain.group.GroupMeetupPin
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.domain.group.GroupRoomExpiryCalculator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.repository.GroupLocationRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.LiveUserLocationMarker
import app.pistelab.android.ui.map.MapAnnotationPin
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class GroupPanelTab {
    MEMBERS,
    LEADERBOARD
}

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
    val updatedTimeText: String,
    val freshnessText: UiText,
    val quickStatus: GroupQuickStatus = GroupQuickStatus.NONE,
    val quickStatusLabel: UiText? = null,
    val quickStatusFreshness: UiText? = null
)

@Immutable
data class GroupLeaderboardRowUi(
    val rank: Int,
    val memberId: String,
    val displayName: String,
    val isSelf: Boolean,
    val runsCount: Int,
    val runsText: UiText,
    val verticalDrop: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val skiDistance: FormattedQuantity,
    val primaryMetricText: UiText,
    val freshnessText: UiText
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
    val selectedTab: GroupPanelTab = GroupPanelTab.MEMBERS,
    val activeQuickStatus: GroupQuickStatus = GroupQuickStatus.NONE,
    val meetupBanner: GroupMeetupBannerUi? = null,
    val isPickingMeetupOnMap: Boolean = false,
    val shareDailyStatsWithGroup: Boolean = false,
    val leaderboardMetric: GroupLeaderboardMetric = GroupLeaderboardMetric.VERTICAL_DROP,
    val leaderboardEntries: List<GroupLeaderboardRowUi> = emptyList(),
    val isBusy: Boolean = false,
    val isRefreshing: Boolean = false,
    val isExtendingRoom: Boolean = false,
    val roomRemainingText: UiText? = null,
    val isRoomExpiringSoon: Boolean = false,
    val canExtendRoom: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val groupRepository: HttpGroupLocationRepository,
    private val trackingSessionController: TrackingSessionController,
    private val locationDataSource: LocationDataSource,
    private val skiSessionRepository: SkiSessionRepository,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val initialCode = GroupRoomCrypto.normalizeRoomCode(
        savedStateHandle.get<String>("initialRoomCode").orEmpty()
    )

    private val displayNameFlow = MutableStateFlow(groupRepository.activeDisplayName.value)
    private val joinCodeFlow = MutableStateFlow(initialCode)
    private val isBusyFlow = MutableStateFlow(false)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val isExtendingRoomFlow = MutableStateFlow(false)
    private val _snackbarEvents = MutableSharedFlow<UiText>(extraBufferCapacity = 2)
    val snackbarEvents: SharedFlow<UiText> = _snackbarEvents.asSharedFlow()
    private val isScreenResumedFlow = MutableStateFlow(false)
    private val hasLocationPermissionFlow = MutableStateFlow(locationDataSource.hasLocationPermission())
    private val previewFixFlow = MutableStateFlow<RawLocationFix?>(null)
    private val selectedTabFlow = MutableStateFlow(GroupPanelTab.MEMBERS)
    private val leaderboardMetricFlow = MutableStateFlow(GroupLeaderboardMetric.VERTICAL_DROP)
    private val isPickingMeetupOnMapFlow = MutableStateFlow(false)
    private var pendingMeetupLabel: String = ""

    private val nowTickerFlow = isScreenResumedFlow.flatMapLatest { resumed ->
        flow {
            emit(System.currentTimeMillis())
            while (resumed) {
                delay(30_000L)
                emit(System.currentTimeMillis())
            }
        }
    }

    private val activeMembersFlow = groupRepository.activeRoomCode.flatMapLatest { code ->
        if (code.isNullOrBlank()) flowOf(emptyList()) else groupRepository.observeRoomMembers(code)
    }

    private val activeMeetupPinFlow = groupRepository.activeRoomCode.flatMapLatest { code ->
        if (code.isNullOrBlank()) flowOf(null) else groupRepository.observeMeetupPin(code)
    }

    init {
        observeForegroundLocationWhenNotRecording()
        observeTodayDailyStatsForGroup()
    }

    private fun observeTodayDailyStatsForGroup() {
        viewModelScope.launch {
            combine(
                groupRepository.shareDailyStatsWithGroup,
                skiSessionRepository.observeAllSessions(),
                trackingSessionController.snapshot
            ) { shareEnabled, sessions, snap ->
                if (!shareEnabled) {
                    null
                } else {
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
                    val startOfDayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
                    val endOfDayMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val isActive = snap.status == RecordingLifecycleStatus.RECORDING ||
                        snap.status == RecordingLifecycleStatus.PAUSED
                    GroupLeaderboardCalculator.computeTodayDailyStats(
                        sessions = sessions,
                        startOfDayEpochMs = startOfDayMs,
                        endOfDayEpochMs = endOfDayMs,
                        activeSessionId = snap.activeSessionId,
                        isRecordingOrPaused = isActive,
                        activeRunsCount = snap.runCount,
                        activeVerticalDropMeters = snap.totalDescentMeters,
                        activeMaxSpeedMps = snap.maxSpeedMps,
                        activeSkiDistanceMeters = snap.skiDistanceMeters
                    )
                }
            }.distinctUntilChanged().collect { stats ->
                groupRepository.updateLocalDailyStats(stats)
            }
        }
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
        val isExtendingRoom: Boolean,
        val hasPermission: Boolean
    )

    private data class SyncSlice(
        val activeRoomCode: String?,
        val roomExpiresAtEpochMs: Long?,
        val connectionState: GroupSyncConnectionState,
        val lastSyncEpochMs: Long?,
        val previewFix: RawLocationFix?,
        val nowEpochMs: Long
    )

    private data class V2ControlsSlice(
        val selectedTab: GroupPanelTab,
        val leaderboardMetric: GroupLeaderboardMetric,
        val isPickingMeetupOnMap: Boolean,
        val activeQuickStatus: GroupQuickStatus,
        val shareDailyStats: Boolean
    )

    private data class RoomLiveSlice(
        val members: List<GroupLocationRepository.GroupMemberPin>,
        val meetupPin: GroupMeetupPin?,
        val controls: V2ControlsSlice
    )

    private val busyFlagsFlow = combine(
        isBusyFlow,
        isRefreshingFlow,
        isExtendingRoomFlow
    ) { busy, refreshing, extending ->
        Triple(busy, refreshing, extending)
    }

    private val inputSliceFlow = combine(
        displayNameFlow,
        joinCodeFlow,
        busyFlagsFlow,
        hasLocationPermissionFlow
    ) { name, code, flags, hasPerm ->
        InputSlice(name, code, flags.first, flags.second, flags.third, hasPerm)
    }

    private val roomIdentityFlow = combine(
        groupRepository.activeRoomCode,
        groupRepository.roomExpiresAtEpochMs
    ) { roomCode, expiresAtMs ->
        roomCode to expiresAtMs
    }

    private val syncSliceFlow = combine(
        roomIdentityFlow,
        groupRepository.connectionState,
        groupRepository.lastSyncEpochMs,
        previewFixFlow,
        nowTickerFlow
    ) { roomIdentity, connState, lastSyncMs, previewFix, nowMs ->
        SyncSlice(roomIdentity.first, roomIdentity.second, connState, lastSyncMs, previewFix, nowMs)
    }

    private val v2ControlsFlow = combine(
        selectedTabFlow,
        leaderboardMetricFlow,
        isPickingMeetupOnMapFlow,
        groupRepository.localQuickStatus,
        groupRepository.shareDailyStatsWithGroup
    ) { tab, metric, picking, quickStatus, shareStats ->
        V2ControlsSlice(tab, metric, picking, quickStatus, shareStats)
    }

    private val roomLiveFlow = combine(
        activeMembersFlow,
        activeMeetupPinFlow,
        v2ControlsFlow
    ) { members, meetupPin, controls ->
        RoomLiveSlice(members, meetupPin, controls)
    }

    val uiState: StateFlow<GroupUiState> = combine(
        inputSliceFlow,
        syncSliceFlow,
        roomLiveFlow,
        trackingSessionController.snapshot,
        userPreferencesRepository.userPreferences
    ) { input, sync, roomLive, snap, prefs ->
        val system = prefs.measurementSystem
        val activeCode = sync.activeRoomCode
        val rawMembers = roomLive.members
        val meetupPin = roomLive.meetupPin
        val controls = roomLive.controls
        val nowMs = sync.nowEpochMs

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
                UnitFormatter.formatDistance(meters, system, allowSubKilometerMeters = true)
            } else {
                null
            }
            val statusFreshness = pin.statusUpdatedAtEpochMs?.let { ts ->
                if (pin.quickStatus != GroupQuickStatus.NONE) formatFreshnessUiText(ts, nowMs) else null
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
                updatedTimeText = UnitFormatter.formatTime(pin.updatedAtEpochMs, is24Hour = true),
                freshnessText = formatFreshnessUiText(pin.updatedAtEpochMs, nowMs),
                quickStatus = pin.quickStatus,
                quickStatusLabel = pin.quickStatus.toUiText(),
                quickStatusFreshness = statusFreshness
            )
        }

        val peerPins = rawMembers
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
                    accentHex = accent,
                    secondaryLabel = member.quickStatus.toMapSymbolTag()
                )
            }
        val pins = if (meetupPin != null) {
            peerPins + buildMeetupMapPin(meetupPin)
        } else {
            peerPins
        }

        val meetupBanner = buildMeetupBannerUi(
            pin = meetupPin,
            userLat = effectiveLat,
            userLon = effectiveLon,
            measurementSystem = system,
            nowEpochMs = nowMs
        )

        val rankedEntries = GroupLeaderboardCalculator.rankMembers(
            members = rawMembers,
            localMemberId = groupRepository.getLocalMemberId(),
            metric = controls.leaderboardMetric
        ).map { entry ->
            val verticalFormatted = UnitFormatter.formatAltitude(entry.verticalDropMeters, system)
            val maxSpeedFormatted = UnitFormatter.formatDetailSpeed(entry.maxSpeedMps, system)
            val distanceFormatted = UnitFormatter.formatDistance(entry.skiDistanceMeters, system)
            val runsUiText = UiText.pluralResource(R.plurals.runs_count, entry.runsCount, entry.runsCount)
            val primaryText = when (controls.leaderboardMetric) {
                GroupLeaderboardMetric.VERTICAL_DROP -> verticalFormatted.toUiText()
                GroupLeaderboardMetric.RUNS -> runsUiText
                GroupLeaderboardMetric.MAX_SPEED -> maxSpeedFormatted.toUiText()
            }
            GroupLeaderboardRowUi(
                rank = entry.rank,
                memberId = entry.memberId,
                displayName = entry.displayName,
                isSelf = entry.isSelf,
                runsCount = entry.runsCount,
                runsText = runsUiText,
                verticalDrop = verticalFormatted,
                maxSpeed = maxSpeedFormatted,
                skiDistance = distanceFormatted,
                primaryMetricText = primaryText,
                freshnessText = formatFreshnessUiText(entry.updatedAtEpochMs, nowMs)
            )
        }

        val remainingMs = GroupRoomExpiryCalculator.remainingMs(sync.roomExpiresAtEpochMs, nowMs)
        val roomRemainingText = if (!activeCode.isNullOrBlank()) {
            formatRoomRemainingUiText(sync.roomExpiresAtEpochMs, nowMs)
        } else {
            null
        }
        val isExpiringSoon = !activeCode.isNullOrBlank() &&
            sync.roomExpiresAtEpochMs != null &&
            remainingMs in 1L..ROOM_EXPIRING_SOON_THRESHOLD_MS
        val canExtendRoom = !activeCode.isNullOrBlank() &&
            GroupRoomExpiryCalculator.canExtend(sync.roomExpiresAtEpochMs, nowMs)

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
            selectedTab = controls.selectedTab,
            activeQuickStatus = controls.activeQuickStatus,
            meetupBanner = meetupBanner,
            isPickingMeetupOnMap = controls.isPickingMeetupOnMap,
            shareDailyStatsWithGroup = controls.shareDailyStats,
            leaderboardMetric = controls.leaderboardMetric,
            leaderboardEntries = rankedEntries,
            isBusy = input.isBusy,
            isRefreshing = input.isRefreshing,
            isExtendingRoom = input.isExtendingRoom,
            roomRemainingText = roomRemainingText,
            isRoomExpiringSoon = isExpiringSoon,
            canExtendRoom = canExtendRoom
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = GroupUiState(
            displayNameInput = groupRepository.activeDisplayName.value,
            joinCodeInput = initialCode,
            activeRoomCode = groupRepository.activeRoomCode.value,
            connectionState = groupRepository.connectionState.value,
            hasLocationPermission = hasLocationPermissionFlow.value,
            activeQuickStatus = groupRepository.localQuickStatus.value,
            shareDailyStatsWithGroup = groupRepository.shareDailyStatsWithGroup.value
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

    fun onSelectTab(tab: GroupPanelTab) {
        selectedTabFlow.value = tab
    }

    fun onSelectLeaderboardMetric(metric: GroupLeaderboardMetric) {
        leaderboardMetricFlow.value = metric
    }

    fun onQuickStatusTapped(status: GroupQuickStatus) {
        val activeCode = groupRepository.activeRoomCode.value ?: return
        val nextStatus = if (groupRepository.localQuickStatus.value == status) {
            GroupQuickStatus.NONE
        } else {
            status
        }
        viewModelScope.launch {
            val snap = trackingSessionController.snapshot.value
            val lat = snap.latestLatitude ?: previewFixFlow.value?.latitude
            val lon = snap.latestLongitude ?: previewFixFlow.value?.longitude
            val alt = snap.currentAltitudeMeters ?: previewFixFlow.value?.gpsAltitudeMeters
            val resolvedFix = if (lat == null && lon == null && locationDataSource.hasLocationPermission()) {
                runCatching { locationDataSource.getCurrentOrLastLocation() }.getOrNull()?.also {
                    previewFixFlow.value = it
                }
            } else {
                null
            }
            groupRepository.publishQuickStatus(
                roomCode = activeCode,
                status = nextStatus,
                latitude = lat ?: resolvedFix?.latitude,
                longitude = lon ?: resolvedFix?.longitude,
                altitudeMeters = alt ?: resolvedFix?.gpsAltitudeMeters,
                activityState = if (snap.status == RecordingLifecycleStatus.RECORDING) {
                    snap.activityState
                } else {
                    ActivityState.IDLE
                },
                timestampEpochMs = System.currentTimeMillis()
            )
        }
    }

    fun onDropMeetupPinAtCurrentLocation(label: String) {
        val activeCode = groupRepository.activeRoomCode.value ?: return
        isPickingMeetupOnMapFlow.value = false
        viewModelScope.launch {
            val snap = trackingSessionController.snapshot.value
            var lat = snap.latestLatitude ?: previewFixFlow.value?.latitude
            var lon = snap.latestLongitude ?: previewFixFlow.value?.longitude
            if ((lat == null || lon == null) && locationDataSource.hasLocationPermission()) {
                val fix = runCatching { locationDataSource.getCurrentOrLastLocation() }.getOrNull()
                if (fix != null) {
                    previewFixFlow.value = fix
                    lat = fix.latitude
                    lon = fix.longitude
                }
            }
            if (lat != null && lon != null) {
                groupRepository.setMeetupPin(
                    roomCode = activeCode,
                    latitude = lat,
                    longitude = lon,
                    label = label,
                    timestampEpochMs = System.currentTimeMillis()
                )
            }
        }
    }

    fun onStartPickingMeetupOnMap(label: String) {
        pendingMeetupLabel = label
        isPickingMeetupOnMapFlow.value = true
    }

    fun onCancelPickingMeetupOnMap() {
        isPickingMeetupOnMapFlow.value = false
    }

    fun onMapCoordinateTappedForMeetup(latitude: Double, longitude: Double) {
        if (!isPickingMeetupOnMapFlow.value) return
        val activeCode = groupRepository.activeRoomCode.value ?: return
        isPickingMeetupOnMapFlow.value = false
        val labelToUse = pendingMeetupLabel
        viewModelScope.launch {
            groupRepository.setMeetupPin(
                roomCode = activeCode,
                latitude = latitude,
                longitude = longitude,
                label = labelToUse,
                timestampEpochMs = System.currentTimeMillis()
            )
        }
    }

    fun onClearMeetupPinClicked() {
        val activeCode = groupRepository.activeRoomCode.value ?: return
        isPickingMeetupOnMapFlow.value = false
        viewModelScope.launch {
            groupRepository.clearMeetupPin(
                roomCode = activeCode,
                timestampEpochMs = System.currentTimeMillis()
            )
        }
    }

    fun onToggleShareDailyStats(enabled: Boolean) {
        groupRepository.setShareDailyStatsWithGroup(enabled)
        if (!enabled) {
            groupRepository.updateLocalDailyStats(null)
        }
        val activeCode = groupRepository.activeRoomCode.value ?: return
        viewModelScope.launch {
            publishImmediateFixIfAvailable(activeCode)
        }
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

    fun onExtendRoom24hClicked() {
        val active = groupRepository.activeRoomCode.value ?: return
        if (isExtendingRoomFlow.value) return
        viewModelScope.launch {
            isExtendingRoomFlow.value = true
            try {
                val updated = groupRepository.extendRoomBy24Hours(active)
                if (updated != null) {
                    _snackbarEvents.tryEmit(UiText.StringResource(R.string.group_room_extended_snackbar))
                }
            } finally {
                isExtendingRoomFlow.value = false
            }
        }
    }

    fun onLeaveRoomClicked() {
        val active = groupRepository.activeRoomCode.value ?: return
        isPickingMeetupOnMapFlow.value = false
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

    companion object {
        private const val ROOM_EXPIRING_SOON_THRESHOLD_MS = 4L * 60L * 60L * 1_000L
    }
}
