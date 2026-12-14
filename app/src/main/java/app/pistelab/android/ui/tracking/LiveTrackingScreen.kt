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
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.status.ResortLiveStatusSheet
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
    onOpenGroup: () -> Unit = {},
    onOpenSessionDetail: (String, Boolean) -> Unit = { _, _ -> },
    onOpenForecast: (Double?, Double?) -> Unit = { _, _ -> },
    viewModel: LiveTrackingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPreStartGearSheet by rememberSaveable { mutableStateOf(false) }
    var showGpsDetailSheet by rememberSaveable { mutableStateOf(false) }
    var showLiveStatusSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(showGpsDetailSheet) {
        viewModel.onGpsDetailSheetVisibilityChanged(showGpsDetailSheet)
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.onGpsDetailSheetVisibilityChanged(false)
        }
    }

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

    LaunchedEffect(state.chopokLinkAlert?.alertKey) {
        val alert = state.chopokLinkAlert ?: return@LaunchedEffect
        if (alert.isCritical) {
            GloveHapticsHelper.confirmStrongDoublePulse(context)
        } else {
            GloveHapticsHelper.tickHoldMidpoint(context)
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
            onStopAndTrimCarDrive = {
                GloveHapticsHelper.confirmStrongDoublePulse(context)
                viewModel.onStopAndTrimCarDrive()
            },
            onDismissCarDriveAlertKeepRecording = {
                GloveHapticsHelper.tickAction(context)
                viewModel.onDismissCarDriveAlertKeepRecording()
            },
            onDismissChopokLinkAlert = { alertKey ->
                GloveHapticsHelper.tickAction(context)
                viewModel.dismissChopokLinkAlert(alertKey)
            },
            onSosClick = onOpenSos,
            onOpenGroupClick = onOpenGroup,
            onOpenForecastClick = {
                GloveHapticsHelper.tickAction(context)
                val target = viewModel.currentMapOrGpsCoordinates()
                onOpenForecast(target?.first, target?.second)
            },
            onOpenLiveStatusClick = {
                GloveHapticsHelper.tickAction(context)
                showLiveStatusSheet = true
            },
            onSensorPillClick = {
                GloveHapticsHelper.tickAction(context)
                showGpsDetailSheet = true
            },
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

    if (showLiveStatusSheet) {
        val targetCoords = viewModel.currentMapOrGpsCoordinates()
        ResortLiveStatusSheet(
            resortName = "",
            latitude = targetCoords?.first,
            longitude = targetCoords?.second,
            onDismiss = { showLiveStatusSheet = false }
        )
    }

    if (showGpsDetailSheet) {
        val gpsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        // Freeze live 1 Hz diagnostic updates whenever the sheet is opening, dragging, or
        // animating closed so Material 3 ModalBottomSheet never re-measures anchors mid-dismiss
        // (which causes bounce/stutter glitches).
        val isGpsSheetStableExpanded by remember(gpsSheetState) {
            derivedStateOf {
                gpsSheetState.currentValue == SheetValue.Expanded &&
                    gpsSheetState.targetValue == SheetValue.Expanded
            }
        }
        var displayedDiagnostics by remember { mutableStateOf(state.gpsDiagnostics) }
        LaunchedEffect(state.gpsDiagnostics, isGpsSheetStableExpanded) {
            if (isGpsSheetStableExpanded) {
                displayedDiagnostics = state.gpsDiagnostics
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showGpsDetailSheet = false },
            sheetState = gpsSheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            GpsSignalDetailSheet(
                diagnostics = displayedDiagnostics,
                onRefreshClick = {
                    GloveHapticsHelper.tickAction(context)
                    viewModel.onRefreshGpsDiagnostics()
                },
                onRequestLocationPermission = {
                    GloveHapticsHelper.tickAction(context)
                    requestPreviewPermission()
                },
                onOpenLocationSettings = {
                    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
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
internal fun LiveTrackingContent(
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
    onStopAndTrimCarDrive: () -> Unit = {},
    onDismissCarDriveAlertKeepRecording: () -> Unit = {},
    onDismissChopokLinkAlert: (String) -> Unit = {},
    onSosClick: () -> Unit,
    onOpenGroupClick: () -> Unit,
    onOpenForecastClick: () -> Unit = {},
    onOpenLiveStatusClick: () -> Unit = {},
    onSensorPillClick: () -> Unit,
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
        // 1. Single compact top bar: Brand / Live Timer + State Pill on start, Group + Pocket Lock + Sensor Pill on end
        LiveCompactTopBar(
            state = state,
            showLockButton = isActiveOrPaused,
            onLockPocketClick = onLockPocketClick,
            onOpenGroupClick = onOpenGroupClick,
            onOpenForecastClick = onOpenForecastClick,
            onSensorPillClick = onSensorPillClick
        )

        val carDriveAlertStartMs = state.carDriveAlertStartTimestampMs
        if (isActiveOrPaused && carDriveAlertStartMs != null) {
            LiveCarDriveAlertBanner(
                carDriveStartTimestampMs = carDriveAlertStartMs,
                onStopAndTrimClick = onStopAndTrimCarDrive,
                onKeepRecordingClick = onDismissCarDriveAlertKeepRecording
            )
        }

        val chopokAlert = state.chopokLinkAlert
        if (isActiveOrPaused && chopokAlert != null && state.viewMode == ActiveTrackingViewMode.HUD) {
            ChopokLinkAlertBanner(
                alert = chopokAlert,
                onDismiss = { onDismissChopokLinkAlert(chopokAlert.alertKey) }
            )
        }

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
                        onOpenAppSettings = onOpenAppSettings,
                        onOpenGroupClick = onOpenGroupClick,
                        onOpenForecastClick = onOpenForecastClick,
                        onOpenLiveStatusClick = onOpenLiveStatusClick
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
                        onOpenFullscreenMap = { isFullscreenMapOpen = true },
                        onOpenGroupClick = onOpenGroupClick,
                        onOpenForecastClick = onOpenForecastClick,
                        onOpenLiveStatusClick = onOpenLiveStatusClick,
                        onDismissChopokLinkAlert = onDismissChopokLinkAlert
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
            annotationPins = state.groupPins,
            includeFinishMarker = false,
            initialFollowUser = isFollowingUser,
            onDismiss = { isFullscreenMapOpen = false }
        )
    }
}