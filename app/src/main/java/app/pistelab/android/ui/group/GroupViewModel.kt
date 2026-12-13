package app.pistelab.android.ui.group

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.QrMatrixGenerator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class GroupMemberRowUi(
    val memberId: String,
    val displayName: String,
    val isSelf: Boolean,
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
    val isDemoMode: Boolean = true,
    val members: List<GroupMemberRowUi> = emptyList(),
    val isBusy: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val groupRepository: HttpGroupLocationRepository,
    private val trackingSessionController: TrackingSessionController,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val initialCode = savedStateHandle.get<String>("initialRoomCode")
        ?.trim()
        ?.uppercase()
        .orEmpty()

    private val displayNameFlow = MutableStateFlow(groupRepository.activeDisplayName.value)
    private val joinCodeFlow = MutableStateFlow(initialCode)
    private val isBusyFlow = MutableStateFlow(false)

    private val activeMembersFlow = groupRepository.activeRoomCode.flatMapLatest { code ->
        if (code.isNullOrBlank()) flowOf(emptyList()) else groupRepository.observeRoomMembers(code)
    }

    val uiState: StateFlow<GroupUiState> = combine(
        displayNameFlow,
        joinCodeFlow,
        groupRepository.activeRoomCode,
        activeMembersFlow,
        combine(
            trackingSessionController.snapshot,
            userPreferencesRepository.userPreferences,
            isBusyFlow
        ) { snap, prefs, busy -> Triple(snap, prefs, busy) }
    ) { nameInput, codeInput, activeCode, rawMembers, (snap, prefs, busy) ->
        val system = prefs.measurementSystem
        val myLat = snap.latestLatitude
        val myLon = snap.latestLongitude

        val deepLink = if (!activeCode.isNullOrBlank()) {
            "pistelab://group/$activeCode"
        } else {
            ""
        }
        val qrMatrix = if (deepLink.isNotEmpty()) QrMatrixGenerator.encode(deepLink) else null

        val rows = rawMembers.map { pin ->
            val isSelf = groupRepository.isSelfMember(pin.memberId)
            val dist = if (!isSelf && myLat != null && myLon != null) {
                val meters = GeoMath.haversineDistanceMeters(myLat, myLon, pin.latitude, pin.longitude)
                UnitFormatter.formatDistance(meters, system)
            } else {
                null
            }
            GroupMemberRowUi(
                memberId = pin.memberId,
                displayName = pin.displayName,
                isSelf = isSelf,
                state = pin.state,
                stateLabel = activityStateUiText(pin.state),
                altitude = UnitFormatter.formatAltitude(pin.altitudeMeters, system),
                distanceFromMe = dist,
                updatedTimeText = UnitFormatter.formatTime(pin.updatedAtEpochMs, is24Hour = true)
            )
        }

        GroupUiState(
            displayNameInput = nameInput,
            joinCodeInput = codeInput,
            activeRoomCode = activeCode,
            inviteDeepLink = deepLink,
            qrMatrix = qrMatrix,
            isDemoMode = groupRepository.isDemoMode,
            members = rows,
            isBusy = busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = GroupUiState(
            joinCodeInput = initialCode,
            isDemoMode = groupRepository.isDemoMode
        )
    )

    fun onDisplayNameChanged(value: String) {
        displayNameFlow.value = value.take(24)
    }

    fun onJoinCodeChanged(value: String) {
        joinCodeFlow.value = value.uppercase().filter { it.isLetterOrDigit() }.take(HttpGroupLocationRepository.ROOM_CODE_LENGTH)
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
        val code = joinCodeFlow.value.trim()
        if (code.length < 4) return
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

    fun onLeaveRoomClicked() {
        val active = groupRepository.activeRoomCode.value ?: return
        viewModelScope.launch {
            groupRepository.leaveRoom(active)
        }
    }

    private suspend fun publishImmediateFixIfAvailable(roomCode: String) {
        val snap = trackingSessionController.snapshot.value
        val lat = snap.latestLatitude ?: return
        val lon = snap.latestLongitude ?: return
        groupRepository.publishLocation(
            roomCode = roomCode,
            latitude = lat,
            longitude = lon,
            altitudeMeters = snap.currentAltitudeMeters ?: 1200.0,
            state = snap.activityState,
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
