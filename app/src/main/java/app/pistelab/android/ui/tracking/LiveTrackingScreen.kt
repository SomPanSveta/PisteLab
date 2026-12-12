package app.pistelab.android.ui.tracking

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.sensor.GpsSignalQuality
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnQueueViolet
import app.pistelab.android.ui.theme.OnRescueRed
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTrackingScreen(
    modifier: Modifier = Modifier,
    onOpenSos: () -> Unit = {},
    onOpenSessionDetail: (String, Boolean) -> Unit = { _, _ -> },
    viewModel: LiveTrackingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPreStartGearSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LiveTrackingEvent.OpenRecoveredSessionDetail -> {
                    onOpenSessionDetail(event.sessionId, false)
                }
            }
        }
    }

    // Pause passive preview GPS & live map GeoJSON updates whenever screen is not RESUMED
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onScreenResumedChanged(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> viewModel.onScreenResumedChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onScreenResumedChanged(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenResumedChanged(false)
        }
    }

    val startSessionPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val fineGranted = grantMap[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineGranted || viewModel.hasFineLocationPermission()) {
            GloveHapticsHelper.tickAction(context)
            viewModel.onStartConfirmedWithPermissions()
        } else {
            viewModel.onPermissionsDenied()
        }
    }

    val resumeRecoveredPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val fineGranted = grantMap[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineGranted || viewModel.hasFineLocationPermission()) {
            GloveHapticsHelper.tickAction(context)
            viewModel.onResumeUnfinishedSessionConfirmed()
        } else {
            viewModel.onPermissionsDenied()
        }
    }

    val previewOnlyPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val fineGranted = grantMap[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = grantMap[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted || viewModel.hasLocationPermission()) {
            viewModel.onLocationPermissionGrantedForPreview()
        } else {
            viewModel.onPermissionsDenied()
        }
    }

    val buildRequiredPermissionArray = {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val requestStartWithPermissions = {
        if (viewModel.hasFineLocationPermission()) {
            GloveHapticsHelper.tickAction(context)
            viewModel.onStartConfirmedWithPermissions()
        } else {
            startSessionPermissionsLauncher.launch(buildRequiredPermissionArray())
        }
    }

    val requestResumeRecoveredWithPermissions = {
        if (viewModel.hasFineLocationPermission()) {
            GloveHapticsHelper.tickAction(context)
            viewModel.onResumeUnfinishedSessionConfirmed()
        } else {
            resumeRecoveredPermissionsLauncher.launch(buildRequiredPermissionArray())
        }
    }

    val requestPreviewPermission = {
        if (viewModel.hasLocationPermission()) {
            viewModel.onLocationPermissionGrantedForPreview()
        } else {
            previewOnlyPermissionsLauncher.launch(buildRequiredPermissionArray())
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LiveTrackingContent(
            state = state,
            onSelectViewMode = viewModel::onSelectViewMode,
            onSelectSkiMode = viewModel::onSelectSkiMode,
            onOpenGearPicker = { showPreStartGearSheet = true },
            onLockPocketClick = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onSetPocketLocked(true)
            },
            onDownloadOfflineClick = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onDownloadOfflineAreaClicked()
            },
            onMapCameraCenterChanged = viewModel::onMapCameraCenterChanged,
            onToggleTts = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onToggleTts()
            },
            onRequestLocationForMap = requestPreviewPermission,
            onStartClick = requestStartWithPermissions,
            onPauseClick = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onPauseClicked()
            },
            onResumeClick = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onResumeClicked()
            },
            onLongPressStopConfirmed = {
                GloveHapticsHelper.confirmStrongDoublePulse(context)
                viewModel.onLongPressStopConfirmed()
            },
            onSosClick = onOpenSos,
            onOpenSavedSessionDetail = { sessionId ->
                viewModel.onDismissSavedSessionBanner()
                onOpenSessionDetail(sessionId, false)
            },
            onDismissSavedSessionBanner = viewModel::onDismissSavedSessionBanner,
            onOpenAppSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            },
            modifier = Modifier.fillMaxSize()
        )

        val isActiveOrPaused = state.lifecycleStatus == RecordingLifecycleStatus.RECORDING ||
            state.lifecycleStatus == RecordingLifecycleStatus.PAUSED

        if (state.isPocketLocked && isActiveOrPaused) {
            BackHandler(enabled = true) {
                // Swallow stray pocket back gestures while locked
            }
            PocketTouchLockOverlay(
                state = state,
                onUnlockCompleted = {
                    GloveHapticsHelper.confirmStrongDoublePulse(context)
                    viewModel.onSetPocketLocked(false)
                }
            )
        }
    }

    if (showPreStartGearSheet && state.availableGears.isNotEmpty()) {
        val gearSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPreStartGearSheet = false },
            sheetState = gearSheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            PreStartGearPickerSheet(
                gears = state.availableGears,
                selectedGearId = state.selectedGearId,
                onSelectGear = { id ->
                    viewModel.onSelectGear(id)
                    showPreStartGearSheet = false
                }
            )
        }
    }

    if (state.showSnowConditionSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::onSkipSnowCondition,
            sheetState = sheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            PostSessionSummaryAndSnowSheet(
                summary = state.postSessionSummary,
                options = state.snowConditionOptions,
                onSelectSnow = { condition ->
                    GloveHapticsHelper.tickAction(context)
                    viewModel.onSelectSnowCondition(condition)
                },
                onOpenDetail = { sessionId, openSkiCard ->
                    GloveHapticsHelper.tickAction(context)
                    viewModel.onClosePostSessionSummaryAndOpenDetail()
                    onOpenSessionDetail(sessionId, openSkiCard)
                },
                onDismiss = viewModel::onSkipSnowCondition
            )
        }
    }

    val recoveryPrompt = state.unfinishedSessionPrompt
    if (recoveryPrompt != null) {
        UnfinishedSessionRecoveryDialog(
            prompt = recoveryPrompt,
            isSaving = state.isFinalizingRecovery ||
                state.lifecycleStatus == RecordingLifecycleStatus.SAVING,
            onResumeClick = { requestResumeRecoveredWithPermissions() },
            onFinishAndSaveClick = {
                GloveHapticsHelper.confirmStrongDoublePulse(context)
                viewModel.onFinalizeUnfinishedSessionClicked()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveTrackingContent(
    state: LiveTrackingUiState,
    onSelectViewMode: (ActiveTrackingViewMode) -> Unit,
    onSelectSkiMode: (SkiMode) -> Unit,
    onOpenGearPicker: () -> Unit,
    onLockPocketClick: () -> Unit,
    onDownloadOfflineClick: () -> Unit,
    onMapCameraCenterChanged: (Double, Double) -> Unit,
    onToggleTts: () -> Unit,
    onRequestLocationForMap: () -> Unit,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onLongPressStopConfirmed: () -> Unit,
    onSosClick: () -> Unit,
    onOpenSavedSessionDetail: (String) -> Unit,
    onDismissSavedSessionBanner: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFollowingUser by rememberSaveable { mutableStateOf(true) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var isFullscreenMapOpen by rememberSaveable { mutableStateOf(false) }

    val isIdle = state.lifecycleStatus == RecordingLifecycleStatus.IDLE_READY
    val isActiveOrPaused = state.lifecycleStatus == RecordingLifecycleStatus.RECORDING ||
        state.lifecycleStatus == RecordingLifecycleStatus.PAUSED

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
            .padding(
                horizontal = PisteLabDimens.ScreenHorizontalPadding,
                vertical = 10.dp
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Single compact top bar: Brand / Live Timer + State Pill on start, Pocket Lock + Sensor Pill on end
        LiveCompactTopBar(
            state = state,
            showLockButton = isActiveOrPaused,
            onLockPocketClick = onLockPocketClick
        )

        if (state.recentlySavedSessionId != null && !state.showSnowConditionSheet && isIdle) {
            SavedSessionTransitionCard(
                onOpenDetailClick = { onOpenSavedSessionDetail(state.recentlySavedSessionId) },
                onDismissClick = onDismissSavedSessionBanner
            )
        }

        // Pre-start Mode (Alpine | Skialp) + optional Gear Locker selector bar
        if (isIdle) {
            PreStartModeAndGearBar(
                selectedMode = state.selectedSkiMode,
                selectedGearName = state.selectedGearName,
                hasGears = state.availableGears.isNotEmpty(),
                onSelectMode = onSelectSkiMode,
                onOpenGearPicker = onOpenGearPicker
            )
        }

        // 2. HUD | Mapa mode switcher during active/paused recording
        if (isActiveOrPaused) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    Triple(ActiveTrackingViewMode.HUD, Icons.Outlined.Speed, R.string.tracking_mode_hud),
                    Triple(ActiveTrackingViewMode.MAP, Icons.Outlined.Map, R.string.tracking_mode_map)
                )
                modes.forEachIndexed { idx, (mode, icon, labelRes) ->
                    val selected = state.viewMode == mode
                    SegmentedButton(
                        selected = selected,
                        onClick = { onSelectViewMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                        icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = GlacierCyan,
                            activeContentColor = OnGlacierCyan,
                            inactiveContainerColor = SurfaceCard,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                            activeBorderColor = GlacierCyan,
                            inactiveBorderColor = BorderSubtle
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 3. Main Content Body: Pre-start Map, Active HUD, or Active Full Live Map
        Box(modifier = Modifier.weight(1f)) {
            when {
                isIdle -> {
                    PreStartMapAndSensorBody(
                        state = state,
                        isFollowingUser = isFollowingUser,
                        recenterTrigger = recenterTrigger,
                        onFollowMeClick = {
                            isFollowingUser = true
                            recenterTrigger += 1
                        },
                        onUserMapGesture = { isFollowingUser = false },
                        onOpenFullscreenMap = { isFullscreenMapOpen = true },
                        onDownloadOfflineClick = onDownloadOfflineClick,
                        onMapCameraCenterChanged = onMapCameraCenterChanged,
                        onRequestLocationForMap = onRequestLocationForMap,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }

                state.viewMode == ActiveTrackingViewMode.MAP -> {
                    ActiveLiveMapBody(
                        state = state,
                        isFollowingUser = isFollowingUser,
                        recenterTrigger = recenterTrigger,
                        onFollowMeClick = {
                            isFollowingUser = true
                            recenterTrigger += 1
                        },
                        onUserMapGesture = { isFollowingUser = false },
                        onOpenFullscreenMap = { isFullscreenMapOpen = true }
                    )
                }

                else -> {
                    ActiveHudBody(state = state)
                }
            }
        }

        // 4. Single-row bottom glove-operable control dock (TTS | Primary Action(s) | SOS)
        BottomGloveControlDock(
            lifecycleStatus = state.lifecycleStatus,
            statusSubtitle = state.statusSubtitle.asString(),
            ttsEnabled = state.ttsEnabled,
            onToggleTts = onToggleTts,
            onStartClick = onStartClick,
            onPauseClick = onPauseClick,
            onResumeClick = onResumeClick,
            onLongPressStopConfirmed = onLongPressStopConfirmed,
            onSosClick = onSosClick
        )
    }

    if (isFullscreenMapOpen) {
        SkiMapFullscreenDialog(
            allPoints = state.liveTrackPoints,
            segments = emptyList(),
            referenceMaxSpeedMps = state.liveReferenceMaxSpeedMps,
            hideLifts = false,
            onToggleHideLifts = null,
            liveUserLocation = state.liveUserLocation,
            includeFinishMarker = false,
            initialFollowUser = isFollowingUser,
            onDismiss = { isFullscreenMapOpen = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreStartModeAndGearBar(
    selectedMode: SkiMode,
    selectedGearName: String?,
    hasGears: Boolean,
    onSelectMode: (SkiMode) -> Unit,
    onOpenGearPicker: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.weight(1f)
        ) {
            val items = listOf(
                Triple(SkiMode.ALPINE, Icons.Outlined.DownhillSkiing, R.string.ski_mode_alpine),
                Triple(SkiMode.SKITOUR, Icons.Outlined.Terrain, R.string.ski_mode_skitour)
            )
            items.forEachIndexed { index, (mode, icon, labelRes) ->
                val isSelected = selectedMode == mode
                val activeColor = if (mode == SkiMode.SKITOUR) AlpineGreen else GlacierCyan
                val activeOnColor = if (mode == SkiMode.SKITOUR) OnAlpineGreen else OnGlacierCyan
                SegmentedButton(
                    selected = isSelected,
                    onClick = { onSelectMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = items.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = activeColor,
                        activeContentColor = activeOnColor,
                        inactiveContainerColor = SurfaceCard,
                        inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                        activeBorderColor = activeColor,
                        inactiveBorderColor = BorderSubtle
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (hasGears && selectedGearName != null) {
            Surface(
                onClick = onOpenGearPicker,
                shape = RoundedCornerShape(18.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = selectedGearName,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(88.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveCompactTopBar(
    state: LiveTrackingUiState,
    showLockButton: Boolean,
    onLockPocketClick: () -> Unit
) {
    val isIdle = state.lifecycleStatus == RecordingLifecycleStatus.IDLE_READY
    val isRecording = state.lifecycleStatus == RecordingLifecycleStatus.RECORDING
    val telemetryType = LocalTelemetryTypography.current

    val pulseAlpha = if (isRecording) {
        val transition = rememberInfiniteTransition(label = "rec_pulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.32f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rec_dot_alpha"
        )
        alpha
    } else {
        1f
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            if (isIdle) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(
                            if (state.lifecycleStatus == RecordingLifecycleStatus.PAUSED) {
                                SignalAmber
                            } else {
                                RescueRed
                            }
                        )
                )
                Text(
                    text = state.elapsedClockText,
                    style = telemetryType.floatingPillSpeed,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                ActivityStateBadge(
                    lifecycleStatus = state.lifecycleStatus,
                    activityState = state.activityState,
                    label = state.stateBadgeText.asString()
                )
                if (state.isSimulation) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, GlacierCyan)
                    ) {
                        Text(
                            text = stringResource(R.string.state_badge_sim_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = GlacierCyan,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showLockButton) {
                Surface(
                    onClick = onLockPocketClick,
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.pocket_lock_action),
                            tint = TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            SensorStatusPill(
                quality = state.gpsQuality,
                label = state.sensorPillText.asString()
            )
        }
    }
}

@Composable
private fun SensorStatusPill(
    quality: GpsSignalQuality,
    label: String
) {
    val dotColor = when (quality) {
        GpsSignalQuality.EXCELLENT,
        GpsSignalQuality.SIMULATED -> AlpineGreen
        GpsSignalQuality.GOOD -> GlacierCyan
        GpsSignalQuality.POOR -> SignalAmber
        GpsSignalQuality.SEARCHING -> IdleSlate
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreStartMapAndSensorBody(
    state: LiveTrackingUiState,
    isFollowingUser: Boolean,
    recenterTrigger: Int,
    onFollowMeClick: () -> Unit,
    onUserMapGesture: () -> Unit,
    onOpenFullscreenMap: () -> Unit,
    onDownloadOfflineClick: () -> Unit,
    onMapCameraCenterChanged: (Double, Double) -> Unit,
    onRequestLocationForMap: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius))
                .background(SurfaceCard)
                .border(
                    width = 1.dp,
                    color = BorderSubtle,
                    shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
                )
        ) {
            if (!state.hasLocationPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.tracking_permission_required_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.tracking_permission_required_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onRequestLocationForMap,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.tracking_permission_grant_action),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    if (state.showPermissionPrompt) {
                        TextButton(onClick = onOpenAppSettings) {
                            Text(
                                text = stringResource(R.string.tracking_permission_open_settings),
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                SkiMapView(
                    allPoints = emptyList(),
                    segments = emptyList(),
                    referenceMaxSpeedMps = 12f,
                    hideLifts = false,
                    recenterTrigger = recenterTrigger,
                    liveUserLocation = state.liveUserLocation,
                    includeFinishMarker = false,
                    followUserLocation = isFollowingUser,
                    onUserMapGesture = onUserMapGesture,
                    onCameraCenterChanged = onMapCameraCenterChanged,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-start floating One-Tap Offline Resort download pill
                OfflineResortDownloadPill(
                    ui = state.offlineResortUi,
                    onClick = onDownloadOfflineClick,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )

                // Bottom-start discreet map attribution icon (ⓘ)
                MapAttributionButton(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                // Floating circular controls on right edge
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingMapCircleButton(
                        icon = if (isFollowingUser) Icons.Outlined.GpsFixed else Icons.Outlined.GpsNotFixed,
                        contentDescription = stringResource(R.string.map_action_follow_me),
                        isActive = isFollowingUser,
                        onClick = onFollowMeClick
                    )
                    MapPitchToggleButton()
                    MapBasemapPickerButton()
                    FloatingMapCircleButton(
                        icon = Icons.Outlined.Fullscreen,
                        contentDescription = stringResource(R.string.map_action_fullscreen),
                        onClick = onOpenFullscreenMap
                    )
                }
            }
        }

        // Thin pre-start live sensor readout strip (Elevation & GPS Accuracy)
        BentoCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_altitude),
                    valueText = if (state.hasValidAltitudeFix) state.altitude.numericText else dash,
                    unitText = if (state.hasValidAltitudeFix) {
                        stringResource(state.altitude.unitResId)
                    } else {
                        null
                    },
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )

                BentoKpiMetric(
                    label = stringResource(R.string.tracking_prestart_gps_accuracy),
                    valueText = state.gpsAccuracyText?.asString() ?: dash,
                    unitText = null,
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OfflineResortDownloadPill(
    ui: OfflineResortButtonUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { OfflineResortDownloadPillContent(ui, onClick, modifier) }
}

@Composable
private fun OfflineResortDownloadPillContent(
    ui: OfflineResortButtonUi,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val borderColor = when {
        ui.isCompleted -> AlpineGreen
        ui.isFailed -> RescueRed
        ui.isDownloading -> GlacierCyan
        else -> TextPrimary.copy(alpha = 0.22f)
    }

    Surface(
        onClick = { if (!ui.isDownloading) onClick() },
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OledBlack.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                ui.isDownloading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = GlacierCyan,
                        strokeWidth = 2.dp
                    )
                }
                ui.isCompleted -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(15.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        tint = if (ui.isFailed) RescueRed else GlacierCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Text(
                text = ui.label.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun OverviewHudBody(state: LiveTrackingUiState) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)
    val isSkitour = state.selectedSkiMode == SkiMode.SKITOUR

    val slopeAccentColor = SignalAmber
    val slopeValueColor = TextPrimary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        // 1. Dominant Hero Live Speed Display + Clean Ski / Total Elapsed Time
        BentoCard(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isSkitour && state.activityState == ActivityState.SKINNING) AlpineGreen else GlacierCyan)
                    )
                    Text(
                        text = stringResource(R.string.tracking_metric_speed),
                        style = telemetryType.kpiLabel,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }

                Text(
                    text = stringResource(
                        R.string.tracking_active_time_split_format,
                        state.activeSkiTimeText.asString(),
                        state.totalElapsedTimeText.asString()
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Text(
                    text = if (state.hasValidGpsFix) state.currentSpeed.numericText else dash,
                    style = telemetryType.heroLiveSpeed,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.hasValidGpsFix) {
                    Text(
                        text = stringResource(state.currentSpeed.unitResId),
                        style = telemetryType.heroLiveUnit,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp, bottom = 12.dp)
                    )
                }
            }

            if (state.lastCompletedRunText != null) {
                BentoHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = state.lastCompletedRunText.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Borderless Bento Hero KPI Strip
        BentoCard(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            if (isSkitour) {
                // Skialp primary metrics: Ascent (↑) | VAM (m/h) | Clean Ski Distance
                if (columns >= 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.skitour_metric_ascent),
                            valueText = state.totalAscent.numericText,
                            unitText = stringResource(state.totalAscent.unitResId),
                            accentColor = AlpineGreen,
                            valueColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.skitour_metric_vam),
                            valueText = state.liveVam.numericText,
                            unitText = stringResource(state.liveVam.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_distance),
                            valueText = state.skiDistance.numericText,
                            unitText = stringResource(state.skiDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.skitour_metric_ascent),
                                valueText = state.totalAscent.numericText,
                                unitText = stringResource(state.totalAscent.unitResId),
                                accentColor = AlpineGreen,
                                valueColor = AlpineGreen,
                                valueStyle = telemetryType.heroKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.skitour_metric_vam),
                                valueText = state.liveVam.numericText,
                                unitText = stringResource(state.liveVam.unitResId),
                                accentColor = AlpineGreen,
                                valueStyle = telemetryType.heroKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        BentoHairlineDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.history_season_metric_distance),
                                valueText = state.skiDistance.numericText,
                                unitText = stringResource(state.skiDistance.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.tracking_metric_vertical_drop),
                                valueText = state.verticalDrop.numericText,
                                unitText = stringResource(state.verticalDrop.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else if (columns >= 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = state.skiDistance.numericText,
                        unitText = stringResource(state.skiDistance.unitResId),
                        accentColor = GlacierCyan,
                        valueColor = GlacierCyan,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_vertical_drop),
                        valueText = state.verticalDrop.numericText,
                        unitText = stringResource(state.verticalDrop.unitResId),
                        accentColor = AlpineGreen,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_runs),
                        valueText = state.runCountNumber.toString(),
                        unitText = null,
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(0.75f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_distance),
                            valueText = state.skiDistance.numericText,
                            unitText = stringResource(state.skiDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_vertical_drop),
                            valueText = state.verticalDrop.numericText,
                            unitText = stringResource(state.verticalDrop.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    BentoHairlineDivider()
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_runs),
                        valueText = state.runCountText.asString(),
                        unitText = null,
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.bentoKpiValue
                    )
                }
            }

            BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Compact secondary strip: Max speed / Descent • Elevation • Slope (color-coded for avalanche tiers)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isSkitour) {
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_vertical_drop),
                        valueText = state.verticalDrop.numericText,
                        unitText = stringResource(state.verticalDrop.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_max_speed),
                        valueText = state.maxSpeed.numericText,
                        unitText = stringResource(state.maxSpeed.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                }
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_altitude),
                    valueText = if (state.hasValidAltitudeFix) state.altitude.numericText else dash,
                    unitText = if (state.hasValidAltitudeFix) {
                        stringResource(state.altitude.unitResId)
                    } else {
                        null
                    },
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_slope),
                    valueText = if (state.hasValidGpsFix) state.slope.numericText else dash,
                    unitText = if (state.hasValidGpsFix) {
                        stringResource(state.slope.unitResId)
                    } else {
                        null
                    },
                    compactUnit = state.slope.compactUnit,
                    accentColor = slopeAccentColor,
                    valueColor = slopeValueColor,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(0.85f)
                )
            }
        }
    }
}

@Composable
private fun ActiveLiveMapBody(
    state: LiveTrackingUiState,
    isFollowingUser: Boolean,
    recenterTrigger: Int,
    onFollowMeClick: () -> Unit,
    onUserMapGesture: () -> Unit,
    onOpenFullscreenMap: () -> Unit
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius))
            .background(SurfaceCard)
            .border(
                width = 1.dp,
                color = BorderSubtle,
                shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
            )
    ) {
        SkiMapView(
            allPoints = state.liveTrackPoints,
            segments = emptyList(),
            referenceMaxSpeedMps = state.liveReferenceMaxSpeedMps,
            hideLifts = false,
            recenterTrigger = recenterTrigger,
            liveUserLocation = state.liveUserLocation,
            includeFinishMarker = false,
            followUserLocation = isFollowingUser,
            onUserMapGesture = onUserMapGesture,
            modifier = Modifier.fillMaxSize()
        )

        // Floating dark translucent HUD pill at top of live map (Speed + State + Clean km / Ascent)
        ForceDarkPalette {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(10.dp),
            shape = RoundedCornerShape(24.dp),
            color = OledBlack.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.16f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (state.hasValidGpsFix) {
                        "${state.currentSpeed.numericText} ${stringResource(state.currentSpeed.unitResId)}"
                    } else {
                        dash
                    },
                    style = telemetryType.floatingPillSpeed,
                    color = GlacierCyan,
                    maxLines = 1
                )

                ActivityStateBadge(
                    lifecycleStatus = state.lifecycleStatus,
                    activityState = state.activityState,
                    label = state.stateBadgeText.asString()
                )

                Text(
                    text = if (state.selectedSkiMode == SkiMode.SKITOUR && state.activityState == ActivityState.SKINNING) {
                        "↑ ${state.totalAscent.toUiText().asString()}"
                    } else {
                        state.skiDistance.toUiText().asString()
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1
                )
            }
        }
        }

        // Bottom-start discreet map attribution icon (ⓘ)
        MapAttributionButton(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )

        // Right-edge floating circular controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FloatingMapCircleButton(
                icon = if (isFollowingUser) Icons.Outlined.GpsFixed else Icons.Outlined.GpsNotFixed,
                contentDescription = stringResource(R.string.map_action_follow_me),
                isActive = isFollowingUser,
                onClick = onFollowMeClick
            )
            MapPitchToggleButton()
            MapBasemapPickerButton()
            FloatingMapCircleButton(
                icon = Icons.Outlined.Fullscreen,
                contentDescription = stringResource(R.string.map_action_fullscreen),
                onClick = onOpenFullscreenMap
            )
        }
    }
}

@Composable
private fun PocketTouchLockOverlay(
    state: LiveTrackingUiState,
    onUnlockCompleted: () -> Unit
) {
    ForceDarkPalette {
        val dash = stringResource(R.string.value_placeholder_dash)
        val telemetryType = LocalTelemetryTypography.current
        val isSkitour = state.selectedSkiMode == SkiMode.SKITOUR

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OledBlack)
                .pointerInput(Unit) {
                    detectTapGestures { /* Absorb all accidental wet-jacket touches */ }
                }
                .padding(horizontal = 24.dp, vertical = 28.dp)
        ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.pocket_lock_active_badge),
                            style = MaterialTheme.typography.labelLarge,
                            color = SignalAmber,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = state.elapsedClockText,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    ActivityStateBadge(
                        lifecycleStatus = state.lifecycleStatus,
                        activityState = state.activityState,
                        label = state.stateBadgeText.asString()
                    )
                }
            }

            // Minimal ultra-clean OLED telemetry (95% black pixels to save battery in cold pocket)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (state.hasValidGpsFix) state.currentSpeed.numericText else dash,
                        style = telemetryType.heroLiveSpeed,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    if (state.hasValidGpsFix) {
                        Text(
                            text = stringResource(state.currentSpeed.unitResId),
                            style = telemetryType.heroLiveUnit,
                            color = GlacierCyan,
                            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (isSkitour) {
                                state.totalAscent.toUiText().asString()
                            } else {
                                state.skiDistance.toUiText().asString()
                            },
                            style = telemetryType.heroKpiValue,
                            color = if (isSkitour) AlpineGreen else GlacierCyan,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                if (isSkitour) R.string.skitour_metric_ascent else R.string.history_season_metric_distance
                            ),
                            style = telemetryType.kpiLabel,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.verticalDrop.toUiText().asString(),
                            style = telemetryType.heroKpiValue,
                            color = TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(R.string.tracking_metric_vertical_drop),
                            style = telemetryType.kpiLabel,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            LongPressUnlockButton(
                label = stringResource(R.string.pocket_lock_hold_to_unlock),
                onUnlockComplete = onUnlockCompleted,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    }
}

@Composable
private fun LongPressUnlockButton(
    label: String,
    onUnlockComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holdProgress = remember { Animatable(0f) }
    val cornerShape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .height(PisteLabDimens.GlovePrimaryButtonMinHeight)
            .clip(cornerShape)
            .background(SurfaceCard)
            .border(1.5.dp, GlacierCyan.copy(alpha = 0.7f), cornerShape)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    onUnlockComplete()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val midpointJob = scope.launchHoldHapticRamp(context, 1_200L)
                        val animJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = 1_200,
                                    easing = LinearEasing
                                )
                            )
                            midpointJob.cancel()
                            onUnlockComplete()
                        }
                        val released = tryAwaitRelease()
                        midpointJob.cancel()
                        if (!released || holdProgress.value < 1f) {
                            animJob.cancel()
                            scope.launch {
                                holdProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 160)
                                )
                            }
                        } else {
                            scope.launch { holdProgress.snapTo(0f) }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(fraction = holdProgress.value)
                .background(GlacierCyan.copy(alpha = 0.28f))
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.LockOpen,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun BottomGloveControlDock(
    lifecycleStatus: RecordingLifecycleStatus,
    statusSubtitle: String,
    ttsEnabled: Boolean,
    onToggleTts: () -> Unit,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onLongPressStopConfirmed: () -> Unit,
    onSosClick: () -> Unit
) {
    val sideSize = PisteLabDimens.GloveDockSideButtonSize
    val sosDesc = stringResource(R.string.tracking_sos_content_description)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left side: Glove-friendly Voice (TTS) toggle button
        Surface(
            onClick = onToggleTts,
            modifier = Modifier.size(sideSize),
            shape = RoundedCornerShape(18.dp),
            color = if (ttsEnabled) GlacierCyan.copy(alpha = 0.16f) else SurfaceCard,
            border = BorderStroke(
                width = 1.dp,
                color = if (ttsEnabled) GlacierCyan else BorderSubtle
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (ttsEnabled) {
                        Icons.AutoMirrored.Outlined.VolumeUp
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = stringResource(R.string.tracking_tts_toggle_description),
                    tint = if (ttsEnabled) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Center: Dominant primary action pill(s) (>= 64.dp height)
        Box(modifier = Modifier.weight(1f)) {
            when (lifecycleStatus) {
                RecordingLifecycleStatus.IDLE_READY -> {
                    Button(
                        onClick = onStartClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = stringResource(R.string.tracking_action_start),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }

                RecordingLifecycleStatus.RECORDING,
                RecordingLifecycleStatus.PAUSED -> {
                    val isPaused = lifecycleStatus == RecordingLifecycleStatus.PAUSED
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = if (isPaused) onResumeClick else onPauseClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (isPaused) GlacierCyan else BorderSubtle
                            )
                        ) {
                            Icon(
                                imageVector = if (isPaused) {
                                    Icons.Outlined.PlayArrow
                                } else {
                                    Icons.Outlined.Pause
                                },
                                contentDescription = null,
                                tint = if (isPaused) GlacierCyan else TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isPaused) {
                                        R.string.tracking_action_resume
                                    } else {
                                        R.string.tracking_action_pause
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isPaused) GlacierCyan else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }

                        LongPressStopButton(
                            label = stringResource(R.string.tracking_action_hold_to_stop),
                            onLongPressComplete = onLongPressStopConfirmed,
                            modifier = Modifier.weight(1.15f)
                        )
                    }
                }

                RecordingLifecycleStatus.SAVING -> {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }

        // Right side: SOS needs a deliberate 0.5 s hold + extra gap from Pause / Stop (anti-misfire)
        Spacer(modifier = Modifier.width(6.dp))
        HoldToSosButton(
            size = sideSize,
            label = stringResource(R.string.tracking_sos_label),
            contentDescriptionText = sosDesc,
            hintText = stringResource(R.string.tracking_sos_hold_hint),
            onConfirmed = onSosClick
        )
    }
}

/** Hold duration that separates a deliberate SOS press from an accidental glove touch. */
private const val SOS_HOLD_MILLIS = 500

@Composable
private fun HoldToSosButton(
    size: androidx.compose.ui.unit.Dp,
    label: String,
    contentDescriptionText: String,
    hintText: String,
    onConfirmed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holdProgress = remember { Animatable(0f) }
    val shape = RoundedCornerShape(18.dp)
    val pal = LocalPisteLabPalette.current
    val restingBg = if (pal.isDark) RescueRed.copy(alpha = 0.55f) else RescueRedContainer
    val labelColor = if (pal.isDark || holdProgress.value > 0.35f) OnRescueRed else OnRescueRedContainer

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(restingBg)
            .border(2.dp, RescueRed, shape)
            .semantics {
                role = Role.Button
                contentDescription = contentDescriptionText
                // TalkBack / switch access activate in one step without the hold gesture
                onClick {
                    onConfirmed()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val animJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = SOS_HOLD_MILLIS,
                                    easing = LinearEasing
                                )
                            )
                            GloveHapticsHelper.confirmStrongDoublePulse(context)
                            onConfirmed()
                        }
                        val released = tryAwaitRelease()
                        if (!released || holdProgress.value < 1f) {
                            animJob.cancel()
                            if (released) {
                                Toast.makeText(context, hintText, Toast.LENGTH_SHORT).show()
                            }
                            scope.launch {
                                holdProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 140)
                                )
                            }
                        } else {
                            scope.launch { holdProgress.snapTo(0f) }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .fillMaxHeight(fraction = holdProgress.value)
                .background(RescueRed)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            maxLines = 1
        )
    }
}

@Composable
private fun ActivityStateBadge(
    lifecycleStatus: RecordingLifecycleStatus,
    activityState: ActivityState,
    label: String
) {
    val (bgColor, fgColor) = when (lifecycleStatus) {
        RecordingLifecycleStatus.IDLE_READY,
        RecordingLifecycleStatus.PAUSED,
        RecordingLifecycleStatus.SAVING -> IdleSlate.copy(alpha = 0.24f) to TextPrimary
        RecordingLifecycleStatus.RECORDING -> when (activityState) {
            ActivityState.SKIING -> GlacierCyan to OnGlacierCyan
            ActivityState.SKINNING -> AlpineGreen to OnAlpineGreen
            ActivityState.LIFT -> SignalAmber to OnSignalAmber
            ActivityState.QUEUE -> QueueViolet to OnQueueViolet
            ActivityState.IDLE, ActivityState.UNKNOWN -> IdleSlate.copy(alpha = 0.28f) to TextPrimary
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun LongPressStopButton(
    label: String,
    onLongPressComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val holdProgress = remember { Animatable(0f) }
    val cornerShape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .height(PisteLabDimens.GlovePrimaryButtonMinHeight)
            .clip(cornerShape)
            .background(RescueRedContainer)
            .border(1.5.dp, RescueRed, cornerShape)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    onLongPressComplete()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val midpointJob = scope.launchHoldHapticRamp(context, 1_500L)
                        val animJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = 1_500,
                                    easing = LinearEasing
                                )
                            )
                            midpointJob.cancel()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressComplete()
                        }
                        val released = tryAwaitRelease()
                        midpointJob.cancel()
                        if (!released || holdProgress.value < 1f) {
                            animJob.cancel()
                            scope.launch {
                                holdProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 180)
                                )
                            }
                        } else {
                            scope.launch { holdProgress.snapTo(0f) }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(fraction = holdProgress.value)
                .background(RescueRed)
        )

        val contentColor = if (holdProgress.value > 0.45f) OnRescueRed else OnRescueRedContainer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            if (holdProgress.value > 0.02f) {
                CircularProgressIndicator(
                    progress = { holdProgress.value },
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    trackColor = contentColor.copy(alpha = 0.25f),
                    strokeWidth = 2.2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Stop,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 5.dp)
            )
        }
    }
}

@Composable
private fun PreStartGearPickerSheet(
    gears: List<SkiGear>,
    selectedGearId: String?,
    onSelectGear: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = PisteLabDimens.ScreenHorizontalPadding,
                end = PisteLabDimens.ScreenHorizontalPadding,
                bottom = 28.dp
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.gear_picker_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        gears.forEach { gear ->
            val isSelected = gear.id == selectedGearId
            OutlinedButton(
                onClick = { onSelectGear(gear.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    brush = SolidColor(if (isSelected) GlacierCyan else BorderSubtle)
                )
            ) {
                val label = if (gear.lengthCm != null) {
                    "${gear.name} (${gear.lengthCm} cm)"
                } else {
                    gear.name
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) GlacierCyan else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SavedSessionTransitionCard(
    onOpenDetailClick: () -> Unit,
    onDismissClick: () -> Unit
) {
    BentoCard(
        containerColor = SurfaceElevated,
        borderColor = AlpineGreen,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = AlpineGreen,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.tracking_saved_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TextButton(onClick = onOpenDetailClick) {
                Text(
                    text = stringResource(R.string.tracking_saved_banner_action),
                    color = GlacierCyan,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp)
                )
            }

            IconButton(
                onClick = onDismissClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.tracking_saved_banner_dismiss_desc),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostSessionSummaryAndSnowSheet(
    summary: PostSessionSummaryUi?,
    options: List<SnowConditionOptionUi>,
    onSelectSnow: (SnowCondition) -> Unit,
    onOpenDetail: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                start = PisteLabDimens.ScreenHorizontalPadding,
                end = PisteLabDimens.ScreenHorizontalPadding,
                bottom = 28.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AlpineGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = AlpineGreen,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.post_session_summary_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.post_session_summary_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (summary != null) {
            BentoCard(
                containerColor = SurfaceCard,
                borderColor = BorderSubtle,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_distance),
                            valueText = summary.cleanDistance.numericText,
                            unitText = stringResource(summary.cleanDistance.unitResId),
                            accentColor = GlacierCyan,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_vertical_drop),
                            valueText = summary.verticalDrop.numericText,
                            unitText = stringResource(summary.verticalDrop.unitResId),
                            accentColor = AlpineGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    BentoHairlineDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_runs),
                            valueText = summary.runsCountText.asString(),
                            accentColor = SignalAmber,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_max_speed),
                            valueText = summary.maxSpeed.numericText,
                            unitText = stringResource(summary.maxSpeed.unitResId),
                            accentColor = GlacierCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.post_session_snow_prompt),
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { option ->
                val isSelected = summary?.selectedSnowCondition == option.condition
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectSnow(option.condition) },
                    label = {
                        Text(
                            text = option.label.asString(),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = TextPrimary,
                        selectedContainerColor = GlacierCyan.copy(alpha = 0.2f),
                        selectedLabelColor = GlacierCyan
                    ),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) GlacierCyan else BorderSubtle
                    )
                )
            }
        }

        if (summary != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = { onOpenDetail(summary.sessionId, false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(
                    text = stringResource(R.string.tracking_saved_banner_action),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            OutlinedButton(
                onClick = { onOpenDetail(summary.sessionId, true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.skicard_action_open_studio),
                    style = MaterialTheme.typography.titleSmall,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        TextButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.End)
        ) {
            Text(
                text = stringResource(R.string.post_session_action_done),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UnfinishedSessionRecoveryDialog(
    prompt: UnfinishedSessionPromptUi,
    isSaving: Boolean,
    onResumeClick: () -> Unit,
    onFinishAndSaveClick: () -> Unit
) {
    val durationStr = prompt.recordedDurationText.asString()
    AlertDialog(
        onDismissRequest = { /* Explicit choice required so recorded day is never lost */ },
        containerColor = SurfaceElevated,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.recovery_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.recovery_dialog_message,
                        durationStr,
                        prompt.pointCount
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Button(
                    onClick = onResumeClick,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.recovery_dialog_action_resume),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onFinishAndSaveClick,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.7f))
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AlpineGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AlpineGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.recovery_dialog_action_finish_save),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AlpineGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}
