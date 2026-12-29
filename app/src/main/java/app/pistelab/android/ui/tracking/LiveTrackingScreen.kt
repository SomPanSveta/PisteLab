package app.pistelab.android.ui.tracking

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.detail.StravaWebUploadGuideDialog
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.settings.launchStravaCustomTab
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.status.ResortLiveStatusSheet
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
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
    val snackbarHostState = remember { SnackbarHostState() }

    val safStravaGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        viewModel.onSafStravaGpxCreated(uri)
    }

    LaunchedEffect(showGpsDetailSheet) {
        viewModel.onGpsDetailSheetVisibilityChanged(showGpsDetailSheet)
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.onGpsDetailSheetVisibilityChanged(false)
        }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is LiveTrackingEvent.OpenRecoveredSessionDetail -> {
                    onOpenSessionDetail(event.sessionId, false)
                }
                is LiveTrackingEvent.LaunchSafCreateGpxDocument -> {
                    runCatching { safStravaGpxLauncher.launch(event.suggestedFileName) }
                }
                is LiveTrackingEvent.OpenExternalUrl -> {
                    if (event.preferCustomTab) {
                        launchStravaCustomTab(context, event.url)
                    } else {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, event.url.toUri()))
                        }
                    }
                }
                is LiveTrackingEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(context))
                }
            }
        }
    }

    // Defer passive preview GPS/GNSS listener registration until after Frame 1 commits so KPIs and
    // glove controls render immediately; pause updates whenever screen leaves RESUMED.
    var isInitialFrameCommitted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        isInitialFrameCommitted = true
    }

    DisposableEffect(lifecycleOwner, viewModel, isInitialFrameCommitted) {
        if (!isInitialFrameCommitted) {
            return@DisposableEffect onDispose { }
        }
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = SurfaceElevated,
                contentColor = MaterialTheme.colorScheme.onSurface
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
                stravaState = state.postSessionStrava,
                options = state.snowConditionOptions,
                onSelectSnow = { condition ->
                    GloveHapticsHelper.tickAction(context)
                    viewModel.onSelectSnowCondition(condition)
                },
                onExportToStrava = { sessionId ->
                    GloveHapticsHelper.tickAction(context)
                    viewModel.onQuickExportToStrava(sessionId)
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

    val activeWebDialog = state.postSessionStrava.webUploadDialog
    if (activeWebDialog != null) {
        StravaWebUploadGuideDialog(
            dialog = activeWebDialog,
            skipGuideEnabled = state.stravaWebSkipGuide,
            onToggleSkipGuide = viewModel::onToggleStravaWebSkipGuide,
            onOpenStravaUpload = viewModel::onLaunchStravaWebUploaderFromDialog,
            onRecopyDescription = viewModel::onRecopyStravaWebDescriptionFromDialog,
            onMarkUploaded = viewModel::onConfirmManualStravaUploaded,
            onDismiss = viewModel::onDismissStravaWebUploadDialog
        )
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
    onSosClick: () -> Unit,
    onOpenGroupClick: () -> Unit,
    onSensorPillClick: () -> Unit,
    onOpenSavedSessionDetail: (String) -> Unit,
    onDismissSavedSessionBanner: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onStopAndTrimCarDrive: () -> Unit = {},
    onDismissCarDriveAlertKeepRecording: () -> Unit = {},
    onDismissChopokLinkAlert: (String) -> Unit = {},
    onOpenForecastClick: () -> Unit = {},
    onOpenLiveStatusClick: () -> Unit = {}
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
                nearestResort = state.preStartNearestResort,
                onSelectMode = onSelectSkiMode,
                onOpenGearPicker = onOpenGearPicker,
                onOpenLiveStatusClick = onOpenLiveStatusClick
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