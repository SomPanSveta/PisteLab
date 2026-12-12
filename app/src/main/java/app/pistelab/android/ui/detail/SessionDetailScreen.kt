package app.pistelab.android.ui.detail

import android.app.Activity
import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import app.pistelab.android.ui.components.PisteLabSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.engine.DayEfficiencyCalculator.DayEfficiencyBreakdown
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.components.DeleteSessionConfirmDialog
import app.pistelab.android.ui.components.RenameSessionDialog
import app.pistelab.android.ui.components.StravaCredentialsSetupDialog
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.SnowConditionChoiceUi
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.HighlightedRunPill
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.map.SkiMapOverlayLegendPill
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.settings.launchStravaCustomTab
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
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
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    onNavigateBack: () -> Unit,
    onOpenTrim: (String) -> Unit,
    onOpenRunCompare: (sessionId: String, initialSegmentId: String, targetSegmentBId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SessionDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var recenterTrigger by remember { mutableIntStateOf(0) }
    var isFullscreenMapOpen by rememberSaveable { mutableStateOf(false) }

    val safCreateGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        viewModel.onSafGpxDocumentCreated(uri)
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is SessionDetailEvent.LaunchShareChooser -> {
                    val intent = event.chooserIntent.apply {
                        if (context !is Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    runCatching { context.startActivity(intent) }
                }

                is SessionDetailEvent.LaunchSafCreateGpxDocument -> {
                    runCatching { safCreateGpxLauncher.launch(event.suggestedFileName) }
                }

                is SessionDetailEvent.OpenExternalUrl -> {
                    if (event.preferCustomTab) {
                        launchStravaCustomTab(context, event.url)
                    } else {
                        val viewIntent = Intent(Intent.ACTION_VIEW, event.url.toUri()).apply {
                            if (context !is Activity) {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                        runCatching { context.startActivity(viewIntent) }
                    }
                }

                is SessionDetailEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(context))
                }

                SessionDetailEvent.NavigateBackAfterDelete -> {
                    onNavigateBack()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
    ) {
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = GlacierCyan)
                }
            }

            state.isNotFound -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(PisteLabDimens.ScreenHorizontalPadding),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.detail_not_found),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(onClick = onNavigateBack) {
                        Text(text = stringResource(R.string.detail_back_desc))
                    }
                }
            }

            else -> {
                val hPad = PisteLabDimens.ScreenHorizontalPadding

                LaunchedEffect(state.selectedTab) {
                    listState.scrollToItem(0)
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. Pinned Edge-to-Edge Hero Map (always visible above charts & run cards)
                    EdgeToEdgeHeroMapHeader(
                        state = state,
                        recenterTrigger = recenterTrigger,
                        onNavigateBack = onNavigateBack,
                        onRecalculateMetrics = viewModel::onRecalculateMetricsClick,
                        onOpenRename = viewModel::onOpenRenameDialog,
                        onOpenDelete = viewModel::onOpenDeleteDialog,
                        onToggleHideLifts = viewModel::onToggleHideLifts,
                        onCenterRoute = {
                            viewModel.onClearHighlightedRun()
                            recenterTrigger += 1
                        },
                        onOpenFullscreen = { isFullscreenMapOpen = true },
                        onClearHighlightedRun = viewModel::onClearHighlightedRun
                    )

                    // 2. Pinned 3-Tab Switcher directly below the map: Prehľad | Zjazdy (N) | Analýza
                    DetailSectionTabSwitcher(
                        selectedTab = state.selectedTab,
                        runsCount = state.validRunsNumber,
                        onSelectTab = viewModel::onSelectTab,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OledBlack)
                            .padding(horizontal = hPad, vertical = 6.dp)
                    )

                    // 3. Scrollable Tab Content right beneath the pinned map
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (state.selectedTab) {
                            DetailSectionTab.OVERVIEW -> {
                                item(key = "title_and_weather_strip") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = hPad),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SessionTitleBlock(
                                            title = state.title.asString(),
                                            resortSubtitle = state.resortSubtitle,
                                            dateText = state.dateText,
                                            startTimeEpochMs = state.startTimeEpochMs,
                                            endTimeEpochMs = state.endTimeEpochMs,
                                            isSkitourMode = state.isSkitourMode,
                                            isTrimmed = state.isTrimmed,
                                            isUploadedToStrava = state.isUploadedToStrava,
                                            onOpenStravaClick = viewModel::onOpenOnStravaClick,
                                            is24Hour = is24Hour
                                        )

                                        ThinWeatherAndSnowPillBar(
                                            state = state,
                                            onEditSnowClick = viewModel::onOpenSnowPicker,
                                            onEditGearClick = viewModel::onOpenGearPicker
                                        )
                                    }
                                }

                                item(key = "hero_kpi_strip") {
                                    HeroDayKpiBentoStrip(
                                        state = state,
                                        modifier = Modifier.padding(horizontal = hPad)
                                    )
                                }

                                if (state.showCarTrimWarning && state.suggestedTrimEndEpochMs != null) {
                                    item(key = "car_trim_slim_banner") {
                                        val trimTimeStr = UnitFormatter.formatTime(
                                            epochMs = state.suggestedTrimEndEpochMs!!,
                                            is24Hour = is24Hour
                                        )
                                        SlimCarDriveTrimBanner(
                                            suggestedTimeText = trimTimeStr,
                                            onTrimClick = { onOpenTrim(state.sessionId) },
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }

                                item(key = "tab_overview_efficiency") {
                                    DayEfficiencyBentoCard(
                                        efficiency = state.efficiency,
                                        skiDuration = state.skiDurationText.asString(),
                                        liftDuration = state.liftDurationText.asString(),
                                        queueDuration = state.queueDurationText.asString(),
                                        idleDuration = state.idleDurationText.asString(),
                                        modifier = Modifier.padding(horizontal = hPad)
                                    )
                                }

                                if (state.activeTrackPoints.isNotEmpty()) {
                                    item(key = "tab_overview_osm") {
                                        CompactOsmBentoCard(
                                            breakdown = state.difficultyBreakdown,
                                            matchedLiftsText = state.matchedLiftsText?.asString(),
                                            isMatchingOsm = state.isMatchingOsm,
                                            osmStatusText = state.osmMatchStatusText?.asString(),
                                            isOsmError = state.isOsmMatchError,
                                            onMatchOsmClick = viewModel::onMatchOsmPistesClick,
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }

                                item(key = "tab_overview_actions") {
                                    OverviewBottomActionRow(
                                        hasTrackPoints = state.activeTrackPoints.isNotEmpty(),
                                        isUploadedToStrava = state.isUploadedToStrava,
                                        onTrimClick = { onOpenTrim(state.sessionId) },
                                        onExportClick = viewModel::onOpenExportSheet,
                                        modifier = Modifier.padding(horizontal = hPad)
                                    )
                                }
                            }

                            DetailSectionTab.RUNS -> {
                                if (state.segmentRunCount > 0) {
                                    item(key = "runs_grouping_mode_switcher") {
                                        RunGroupingModeSwitcher(
                                            selectedMode = state.runGroupingMode,
                                            fullDescentCount = state.fullDescentCount,
                                            segmentRunCount = state.segmentRunCount,
                                            onSelectMode = viewModel::onRunGroupingModeChanged,
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }
                                if (state.runs.isEmpty()) {
                                    item(key = "runs_empty") {
                                        BentoCard(modifier = Modifier.padding(horizontal = hPad)) {
                                            Text(
                                                text = stringResource(R.string.detail_runs_empty),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(
                                        items = state.runs,
                                        key = { _, run -> run.segmentId }
                                    ) { index, run ->
                                        val isRunExpanded = state.expandedRunSegmentId == run.segmentId
                                        ExpandableRunCard(
                                            run = run,
                                            isExpanded = isRunExpanded,
                                            isHighlightedOnMap = state.highlightedSegmentId == run.segmentId,
                                            measurementSystem = state.measurementSystem,
                                            is24Hour = is24Hour,
                                            onToggleExpand = {
                                                val expanding = !isRunExpanded
                                                viewModel.onToggleRunExpanded(run.segmentId)
                                                if (expanding) {
                                                    coroutineScope.launch {
                                                        listState.animateScrollToItem(index)
                                                    }
                                                }
                                            },
                                            onShowOnMapClick = {
                                                viewModel.onHighlightRunOnMap(run.segmentId)
                                            },
                                            onCompareGhostClick = {
                                                onOpenRunCompare(state.sessionId, run.compareSegmentId, "")
                                            },
                                            onCompareWithPrClick = { prSegId ->
                                                onOpenRunCompare(state.sessionId, run.compareSegmentId, prSegId)
                                            },
                                            onScrubSampleChanged = { sample ->
                                                if (sample != null && state.highlightedSegmentId != run.segmentId) {
                                                    viewModel.onHighlightRunOnMap(run.segmentId)
                                                }
                                                viewModel.onChartScrubSampleChanged(sample)
                                            },
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }
                            }

                            DetailSectionTab.ANALYTICS -> {
                                if (state.dayProfileSamples.size >= 2) {
                                    item(key = "analytics_profile_chart") {
                                        ElevationSpeedProfileChartCard(
                                            samples = state.dayProfileSamples,
                                            measurementSystem = state.measurementSystem,
                                            axisMode = state.chartAxisMode,
                                            onAxisModeChange = viewModel::onChartAxisModeChanged,
                                            carSegmentStartEpochMs = if (state.showCarTrimWarning) {
                                                state.suggestedTrimEndEpochMs
                                            } else {
                                                null
                                            },
                                            onScrubSampleChanged = viewModel::onChartScrubSampleChanged,
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }

                                item(key = "analytics_turns_summary") {
                                    DayTurnsAnalyticsBentoCard(
                                        state = state,
                                        modifier = Modifier.padding(horizontal = hPad)
                                    )
                                }

                                val primaryRunId = state.runs.firstOrNull()?.compareSegmentId
                                if (primaryRunId != null) {
                                    item(key = "analytics_ghost_cta") {
                                        GhostCompareEntryBentoCard(
                                            runsCount = state.runs.size,
                                            onOpenCompare = {
                                                onOpenRunCompare(state.sessionId, primaryRunId, "")
                                            },
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }

                                val sensorQuality = state.signalQuality
                                if (sensorQuality != null) {
                                    item(key = "analytics_signal_quality") {
                                        SignalSensorQualityBentoCard(
                                            quality = sensorQuality,
                                            modifier = Modifier.padding(horizontal = hPad)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) { snackbarData ->
            Snackbar(
                snackbarData = snackbarData,
                containerColor = SurfaceElevated,
                contentColor = TextPrimary,
                actionColor = GlacierCyan
            )
        }
    }

    if (isFullscreenMapOpen) {
        SkiMapFullscreenDialog(
            allPoints = state.activeTrackPoints,
            segments = state.segments,
            referenceMaxSpeedMps = state.rawMaxSpeedMps,
            hideLifts = state.hideLifts,
            onToggleHideLifts = viewModel::onToggleHideLifts,
            highlightedSegmentId = state.highlightedSegmentId,
            highlightedSegmentIds = state.highlightedSegmentIds,
            highlightedRunNumber = state.highlightedRunNumber,
            onClearHighlightedRun = viewModel::onClearHighlightedRun,
            replayCursor = state.replayCursor,
            onDismiss = { isFullscreenMapOpen = false }
        )
    }

    if (state.showRenameDialog) {
        RenameSessionDialog(
            initialTitle = state.rawTitle,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    if (state.showDeleteDialog) {
        DeleteSessionConfirmDialog(
            sessionTitle = state.rawTitle,
            sessionDate = state.dateText,
            onConfirmDelete = viewModel::onConfirmDeleteSession,
            onDismiss = viewModel::onDismissDeleteDialog
        )
    }

    if (state.showSnowPickerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::onDismissSnowPicker,
            sheetState = sheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            DetailSnowPickerSheet(
                choices = state.snowConditionChoices,
                selected = state.snowCondition,
                onSelect = viewModel::onUpdateSnowCondition,
                onClear = { viewModel.onUpdateSnowCondition(null) }
            )
        }
    }

    if (state.showGearPickerSheet && state.availableGears.isNotEmpty()) {
        val gearSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::onDismissGearPicker,
            sheetState = gearSheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            DetailGearPickerSheet(
                gears = state.availableGears,
                selectedGearId = state.assignedGearId,
                onSelect = viewModel::onUpdateSessionGear,
                onClear = { viewModel.onUpdateSessionGear(null) }
            )
        }
    }

    if (state.showExportSheet) {
        val exportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::onDismissExportSheet,
            sheetState = exportSheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            DetailExportBottomSheet(
                state = state,
                onOpenSkiCardClick = viewModel::onOpenSkiCardStudio,
                onSelectExportMode = viewModel::onSelectExportMode,
                onAssistedWebUploadClick = viewModel::onAssistedStravaWebUploadClick,
                onConnectStravaApiClick = viewModel::onConnectStravaDirectApiFromSheet,
                onUploadToStravaApiClick = viewModel::onUploadToStravaClick,
                onOpenOnStravaClick = viewModel::onOpenOnStravaClick,
                onSaveToDownloadsClick = viewModel::onSaveGpxToDownloadsClick,
                onShareGpxClick = viewModel::onExportGpxClick
            )
        }
    }

    val activeWebDialog = state.webUploadDialog
    if (activeWebDialog != null) {
        StravaWebUploadGuideDialog(
            dialog = activeWebDialog,
            skipGuideEnabled = state.stravaWebSkipGuide,
            onToggleSkipGuide = viewModel::onToggleWebSkipGuide,
            onOpenStravaUpload = viewModel::onLaunchStravaWebUploaderFromDialog,
            onRecopyDescription = viewModel::onRecopyWebDescriptionFromDialog,
            onMarkUploaded = viewModel::onConfirmManualStravaUploaded,
            onDismiss = viewModel::onDismissWebUploadDialog
        )
    }

    if (state.showSkiCardDialog) {
        SkiCardShareDialog(
            state = state,
            silhouette = state.trackSilhouette,
            onRenderBitmap = viewModel::renderSkiCardBitmap,
            onShareBitmap = viewModel::onShareSkiCard,
            onDismiss = viewModel::onDismissSkiCardStudio
        )
    }

    if (state.showStravaCredentialsDialog) {
        StravaCredentialsSetupDialog(
            initialClientId = state.activeStravaClientId,
            hasCustomOverride = state.hasCustomStravaCredentials,
            onSaveAndConnect = viewModel::onSaveStravaCredentialsAndConnect,
            onClearCustomCredentials = viewModel::onClearCustomStravaCredentials,
            onDismiss = viewModel::onDismissStravaCredentialsDialog
        )
    }
}

@Composable
private fun EdgeToEdgeHeroMapHeader(
    state: SessionDetailUiState,
    recenterTrigger: Int,
    onNavigateBack: () -> Unit,
    onRecalculateMetrics: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenDelete: () -> Unit,
    onToggleHideLifts: () -> Unit,
    onCenterRoute: () -> Unit,
    onOpenFullscreen: () -> Unit,
    onClearHighlightedRun: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isAnalyticsSplitMode = state.selectedTab == DetailSectionTab.ANALYTICS ||
        state.replayCursor != null
    val mapHeight by animateDpAsState(
        targetValue = if (isAnalyticsSplitMode) 244.dp else 302.dp,
        label = "heroMapSplitHeight"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(mapHeight)
            .background(SurfaceCard)
    ) {
        if (state.activeTrackPoints.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.map_empty_no_coordinates),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        } else {
            SkiMapView(
                allPoints = state.activeTrackPoints,
                segments = state.segments,
                referenceMaxSpeedMps = state.rawMaxSpeedMps,
                hideLifts = state.hideLifts,
                highlightedSegmentId = state.highlightedSegmentId,
                highlightedSegmentIds = state.highlightedSegmentIds,
                recenterTrigger = recenterTrigger,
                replayCursor = state.replayCursor,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Smooth bottom gradient fade into pure #000000 OLED canvas
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(54.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            OledBlack.copy(alpha = 0.72f),
                            OledBlack
                        )
                    )
                )
        )

        // Top-start floating circular Back button (statusBarsPadding)
        FloatingMapCircleButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.detail_back_desc),
            onClick = onNavigateBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
        )

        // Top-end floating circular 3-dot overflow menu (Rename / Delete)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 12.dp, top = 8.dp)
        ) {
            FloatingMapCircleButton(
                icon = Icons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.session_more_options_desc),
                onClick = { menuExpanded = true }
            )

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = SurfaceElevated
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.session_action_recalculate_metrics)) },
                    enabled = !state.isRecalculatingMetrics && state.activeTrackPoints.size >= 2,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = GlacierCyan
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onRecalculateMetrics()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.session_action_rename)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = GlacierCyan
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenRename()
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.session_action_delete),
                            color = RescueRed
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = RescueRed
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenDelete()
                    }
                )
            }
        }

        // Right-edge vertical column of compact translucent 40.dp circular icon buttons
        if (state.activeTrackPoints.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FloatingMapCircleButton(
                    icon = if (state.hideLifts) {
                        Icons.Outlined.VisibilityOff
                    } else {
                        Icons.Outlined.Visibility
                    },
                    contentDescription = stringResource(R.string.map_action_hide_lifts),
                    isActive = state.hideLifts,
                    onClick = onToggleHideLifts
                )
                MapPitchToggleButton()
                MapBasemapPickerButton()
                FloatingMapCircleButton(
                    icon = Icons.Outlined.CenterFocusStrong,
                    contentDescription = stringResource(R.string.map_action_center_route),
                    onClick = onCenterRoute
                )
                FloatingMapCircleButton(
                    icon = Icons.Outlined.Fullscreen,
                    contentDescription = stringResource(R.string.map_action_fullscreen),
                    onClick = onOpenFullscreen
                )
            }

            // Bottom-start minimalist speed-gradient legend + attribution (ⓘ) + active run focus pill
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if ((state.highlightedSegmentId != null || state.highlightedSegmentIds.isNotEmpty()) &&
                    state.highlightedRunNumber != null
                ) {
                    HighlightedRunPill(
                        runNumber = state.highlightedRunNumber,
                        onClear = onClearHighlightedRun
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SkiMapOverlayLegendPill()
                    MapAttributionButton()
                }
            }
        }
    }
}

@Composable
private fun SessionTitleBlock(
    title: String,
    resortSubtitle: String?,
    dateText: String,
    startTimeEpochMs: Long,
    endTimeEpochMs: Long?,
    isSkitourMode: Boolean,
    isTrimmed: Boolean,
    isUploadedToStrava: Boolean,
    onOpenStravaClick: () -> Unit,
    is24Hour: Boolean
) {
    val startTimeText = UnitFormatter.formatTime(startTimeEpochMs, is24Hour = is24Hour)
    val timeRangeText = if (endTimeEpochMs != null) {
        val endTimeText = UnitFormatter.formatTime(endTimeEpochMs, is24Hour = is24Hour)
        stringResource(R.string.detail_time_range_format, dateText, startTimeText, endTimeText)
    } else {
        dateText
    }
    val subtitle = if (!resortSubtitle.isNullOrBlank()) {
        "$resortSubtitle • $timeRangeText"
    } else {
        timeRangeText
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (isUploadedToStrava) {
                Surface(
                    onClick = onOpenStravaClick,
                    shape = RoundedCornerShape(8.dp),
                    color = AlpineGreen.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, AlpineGreen)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AlpineGreen,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(R.string.strava_uploaded_badge_short),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AlpineGreen,
                            maxLines = 1
                        )
                    }
                }
            }
            if (isSkitourMode) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AlpineGreen,
                    border = BorderStroke(1.dp, AlpineGreen)
                ) {
                    Text(
                        text = stringResource(R.string.ski_mode_skitour),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = OnAlpineGreen,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (isTrimmed) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Text(
                        text = stringResource(R.string.detail_trimmed_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ThinWeatherAndSnowPillBar(
    state: SessionDetailUiState,
    onEditSnowClick: () -> Unit,
    onEditGearClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.hasWeatherSnapshot) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = state.weatherVisual.icon,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    val tempPair = when {
                        state.peakTemp != null && state.valleyTemp != null -> {
                            "${state.peakTemp.numericText}° / ${state.valleyTemp.toUiText().asString()}"
                        }
                        state.peakTemp != null -> state.peakTemp.toUiText().asString()
                        state.valleyTemp != null -> state.valleyTemp.toUiText().asString()
                        else -> state.weatherVisual.label.asString()
                    }
                    Text(
                        text = tempPair,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )

                    if (state.windSpeed != null) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelMedium,
                            color = IdleSlate
                        )
                        Icon(
                            imageVector = Icons.Outlined.Air,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = state.windSpeed.toUiText().asString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Clickable Snow Condition Pill
        val hasSnow = state.snowConditionLabel != null
        Surface(
            onClick = onEditSnowClick,
            shape = RoundedCornerShape(20.dp),
            color = if (hasSnow) GlacierCyan.copy(alpha = 0.14f) else SurfaceCard,
            border = BorderStroke(
                width = 1.dp,
                color = if (hasSnow) GlacierCyan.copy(alpha = 0.7f) else BorderSubtle
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AcUnit,
                    contentDescription = null,
                    tint = if (hasSnow) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = state.snowConditionLabel?.asString()
                        ?: stringResource(R.string.detail_snow_untagged),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasSnow) GlacierCyan else TextSecondary,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = if (hasSnow) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Clickable Ski Gear Pill (shown when user has skis in Gear Locker or assigned gear)
        if (state.availableGears.isNotEmpty() || state.assignedGearName != null) {
            val hasGear = state.assignedGearName != null
            Surface(
                onClick = { if (state.availableGears.isNotEmpty()) onEditGearClick() },
                shape = RoundedCornerShape(20.dp),
                color = if (hasGear) AlpineGreen.copy(alpha = 0.14f) else SurfaceCard,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasGear) AlpineGreen.copy(alpha = 0.7f) else BorderSubtle
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = if (hasGear) AlpineGreen else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = state.assignedGearName ?: stringResource(R.string.gear_assign_action),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasGear) AlpineGreen else TextSecondary,
                        maxLines = 1
                    )
                    if (state.availableGears.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = if (hasGear) AlpineGreen else TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroDayKpiBentoStrip(
    state: SessionDetailUiState,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)

    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp)
    ) {
        if (columns >= 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = state.cleanSkiDistance.numericText,
                    unitText = stringResource(state.cleanSkiDistance.unitResId),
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
                    label = stringResource(R.string.tracking_metric_max_speed),
                    valueText = state.maxSpeed.numericText,
                    unitText = stringResource(state.maxSpeed.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = state.cleanSkiDistance.numericText,
                        unitText = stringResource(state.cleanSkiDistance.unitResId),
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
                    label = stringResource(R.string.tracking_metric_max_speed),
                    valueText = state.maxSpeed.numericText,
                    unitText = stringResource(state.maxSpeed.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue
                )
            }
        }

        BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

        val slopeAccentColor = SignalAmber
        val slopeValueColor = TextPrimary

        // Secondary 4-stat compact strip: Runs • Ski Time • Avg Speed • Max Slope
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BentoKpiMetric(
                label = stringResource(R.string.history_season_metric_runs),
                valueText = state.validRunsNumber.toString(),
                accentColor = SignalAmber,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(0.75f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.detail_run_metric_duration),
                valueText = state.skiDurationText.asString(),
                accentColor = GlacierCyan,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(1.1f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.detail_metric_avg_speed),
                valueText = state.avgSkiSpeed.numericText,
                unitText = stringResource(state.avgSkiSpeed.unitResId),
                accentColor = GlacierCyan,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(1.1f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.tracking_metric_slope),
                valueText = state.maxSlope.numericText,
                unitText = stringResource(state.maxSlope.unitResId),
                compactUnit = state.maxSlope.compactUnit,
                accentColor = slopeAccentColor,
                valueColor = slopeValueColor,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(0.8f)
            )
        }

        if (state.isSkitourMode) {
            BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.skitour_metric_ascent),
                    valueText = state.totalAscent.numericText,
                    unitText = stringResource(state.totalAscent.unitResId),
                    accentColor = AlpineGreen,
                    valueColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.skitour_metric_vam),
                    valueText = state.avgVam.numericText,
                    unitText = stringResource(state.avgVam.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.state_badge_skinning),
                    valueText = state.skinningDurationText.asString(),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SlimCarDriveTrimBanner(
    suggestedTimeText: String,
    onTrimClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, SignalAmber)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DirectionsCar,
                    contentDescription = null,
                    tint = SignalAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.detail_car_trim_slim_format, suggestedTimeText),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onTrimClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalAmber,
                    contentColor = OnSignalAmber
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = stringResource(R.string.detail_action_trim_short),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailSectionTabSwitcher(
    selectedTab: DetailSectionTab,
    runsCount: Int,
    onSelectTab: (DetailSectionTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        DetailSectionTab.OVERVIEW to stringResource(R.string.detail_tab_overview),
        DetailSectionTab.RUNS to stringResource(R.string.detail_tab_runs_format, runsCount),
        DetailSectionTab.ANALYTICS to stringResource(R.string.detail_tab_analytics)
    )

    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        tabs.forEachIndexed { index, (tab, label) ->
            val selected = selectedTab == tab
            SegmentedButton(
                selected = selected,
                onClick = { onSelectTab(tab) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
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
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DayEfficiencyBentoCard(
    efficiency: DayEfficiencyBreakdown,
    skiDuration: String,
    liftDuration: String,
    queueDuration: String,
    idleDuration: String,
    modifier: Modifier = Modifier
) {
    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_efficiency_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.detail_efficiency_ski_share_format,
                        efficiency.efficiencyPercent
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(SurfaceElevated),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (efficiency.totalDurationMs > 0L) {
                    if (efficiency.skiFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.skiFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(GlacierCyan)
                        )
                    }
                    if (efficiency.liftFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.liftFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(SignalAmber)
                        )
                    }
                    if (efficiency.queueFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.queueFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(QueueViolet)
                        )
                    }
                    if (efficiency.idleFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.idleFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(IdleSlate)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EfficiencyStateItem(
                    color = GlacierCyan,
                    label = stringResource(R.string.detail_time_skiing),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        skiDuration,
                        efficiency.skiPercent
                    ),
                    modifier = Modifier.weight(1f)
                )
                EfficiencyStateItem(
                    color = SignalAmber,
                    label = stringResource(R.string.detail_time_lift),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        liftDuration,
                        efficiency.liftPercent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EfficiencyStateItem(
                    color = QueueViolet,
                    label = stringResource(R.string.detail_time_queue),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        queueDuration,
                        efficiency.queuePercent
                    ),
                    modifier = Modifier.weight(1f)
                )
                EfficiencyStateItem(
                    color = IdleSlate,
                    label = stringResource(R.string.detail_time_idle),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        idleDuration,
                        efficiency.idlePercent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EfficiencyStateItem(
    color: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactOsmBentoCard(
    breakdown: List<DifficultyBreakdownItemUi>,
    matchedLiftsText: String?,
    isMatchingOsm: Boolean,
    osmStatusText: String?,
    isOsmError: Boolean,
    onMatchOsmClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (breakdown.isEmpty()) {
        // Slim 1-row interactive CTA bar when not yet OSM-matched
        BentoCard(
            modifier = modifier,
            borderColor = GlacierCyan.copy(alpha = 0.45f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            onClick = if (!isMatchingOsm) onMatchOsmClick else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isMatchingOsm) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isMatchingOsm) {
                            stringResource(R.string.detail_osm_matching_progress)
                        } else {
                            stringResource(R.string.detail_osm_cta_slim)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isMatchingOsm) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!osmStatusText.isNullOrBlank() && isOsmError) {
                Text(
                    text = osmStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = SignalAmber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        return
    }

    // Full regional difficulty breakdown once matched
    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_difficulty_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onMatchOsmClick,
                    enabled = !isMatchingOsm,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isMatchingOsm) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.detail_osm_match_action),
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(SurfaceElevated),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                breakdown.forEach { item ->
                    if (item.fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(item.fraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(
                                    adaptPisteColorForSurface(
                                        item.visualSpec.chartColor,
                                        LocalPisteLabPalette.current.isDark
                                    )
                                )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                breakdown.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            PisteShapeMarker(
                                spec = item.visualSpec,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = item.visualSpec.label.asString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = stringResource(
                                R.string.detail_time_percent_format,
                                item.distance.toUiText().asString(),
                                item.percentage
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            if (!matchedLiftsText.isNullOrBlank()) {
                BentoHairlineDivider()
                Text(
                    text = matchedLiftsText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OverviewBottomActionRow(
    hasTrackPoints: Boolean,
    isUploadedToStrava: Boolean,
    onTrimClick: () -> Unit,
    onExportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exportAccent = if (isUploadedToStrava) AlpineGreen else GlacierCyan

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onTrimClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCut,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.detail_action_trim_short),
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        Button(
            onClick = onExportClick,
            enabled = hasTrackPoints,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = exportAccent,
                contentColor = OnGlacierCyan
            )
        ) {
            Icon(
                imageVector = if (isUploadedToStrava) {
                    Icons.Outlined.CheckCircle
                } else {
                    Icons.Outlined.IosShare
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.detail_action_export_short),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunGroupingModeSwitcher(
    selectedMode: RunGroupingMode,
    fullDescentCount: Int,
    segmentRunCount: Int,
    onSelectMode: (RunGroupingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        RunGroupingMode.FULL_DESCENTS to stringResource(
            R.string.detail_runs_mode_full_format,
            fullDescentCount
        ),
        RunGroupingMode.BY_SEGMENT to stringResource(
            R.string.detail_runs_mode_segments_format,
            segmentRunCount
        )
    )

    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (mode, label) ->
            val selected = selectedMode == mode
            SegmentedButton(
                selected = selected,
                onClick = { onSelectMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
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
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ExpandableRunCard(
    run: RunDetailItemUi,
    isExpanded: Boolean,
    isHighlightedOnMap: Boolean,
    measurementSystem: MeasurementSystem,
    is24Hour: Boolean,
    onToggleExpand: () -> Unit,
    onShowOnMapClick: () -> Unit,
    onCompareGhostClick: () -> Unit,
    onCompareWithPrClick: (String) -> Unit,
    onScrubSampleChanged: (ProfileSample?) -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isHighlightedOnMap) GlacierCyan else BorderSubtle

    BentoCard(
        modifier = modifier,
        containerColor = if (isExpanded) SurfaceElevated else SurfaceCard,
        borderColor = borderColor,
        onClick = onToggleExpand
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    PisteBadgeDot(
                        runNumber = run.runNumber,
                        pisteSpec = run.pisteSpec
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = run.title.asString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (run.routeSummaryText != null) {
                            Text(
                                text = run.routeSummaryText.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = run.netDurationText.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1
                            )
                            if (run.prBadge != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (run.prBadge.isPersonalRecord) {
                                        SignalAmber.copy(alpha = 0.18f)
                                    } else {
                                        SurfaceElevated
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (run.prBadge.isPersonalRecord) SignalAmber else BorderSubtle
                                    )
                                ) {
                                    Text(
                                        text = run.prBadge.badgeText.asString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (run.prBadge.isPersonalRecord) SignalAmber else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Clear right-aligned run summary: "2,48 km • -501 m" + explicit "Max 62,2 km/h"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        val distText = run.distance.toUiText().asString()
                        val dropText = run.verticalDrop.toUiText().asString()
                        Text(
                            text = stringResource(
                                R.string.detail_run_header_dist_drop_format,
                                distText,
                                dropText
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_run_header_max_speed_format,
                                run.maxSpeed.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = GlacierCyan,
                            maxLines = 1
                        )
                    }

                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.Outlined.ExpandLess
                        } else {
                            Icons.Outlined.ExpandMore
                        },
                        contentDescription = null,
                        tint = TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoHairlineDivider()

                    val startClock = UnitFormatter.formatTime(run.startTimeEpochMs, is24Hour)
                    val endClock = UnitFormatter.formatTime(run.endTimeEpochMs, is24Hour)
                    val netDurStr = run.netDurationText.asString()

                    Text(
                        text = stringResource(
                            R.string.detail_run_time_span,
                            startClock,
                            endClock,
                            netDurStr
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (run.profileSamples.size >= 2) {
                        ElevationSpeedProfileChartCard(
                            samples = run.profileSamples,
                            measurementSystem = measurementSystem,
                            axisMode = ProfileAxisMode.DISTANCE,
                            onAxisModeChange = null,
                            titleText = stringResource(R.string.chart_run_profile_title),
                            chartHeight = 136.dp,
                            embeddedInCard = false,
                            onScrubSampleChanged = onScrubSampleChanged
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val maxAvgSpeed = stringResource(
                            R.string.detail_metric_slope_pair_format,
                            run.maxSpeed.toUiText().asString(),
                            run.avgSpeed.toUiText().asString()
                        )
                        val avgMaxSlope = stringResource(
                            R.string.detail_metric_slope_pair_format,
                            run.avgSlope.toUiText().asString(),
                            run.maxSlope.toUiText().asString()
                        )
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_speed_max_avg),
                            value = maxAvgSpeed,
                            modifier = Modifier.weight(1f)
                        )
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_slope_avg_max),
                            value = avgMaxSlope,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (run.startAltitude != null && run.endAltitude != null) {
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_altitudes),
                            value = stringResource(
                                R.string.detail_run_altitude_span,
                                run.startAltitude.toUiText().asString(),
                                run.endAltitude.toUiText().asString()
                            )
                        )
                    }

                    if ((run.turnCount != null && run.turnCount > 0) ||
                        run.maxLateralGFormatted != null
                    ) {
                        RunTurnTechniqueSection(run = run)
                    }

                    if (run.prBadge != null && run.prBadge.prSegmentId != null) {
                        Surface(
                            onClick = { onCompareWithPrClick(run.prBadge.prSegmentId) },
                            shape = RoundedCornerShape(12.dp),
                            color = SignalAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.8f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.EmojiEvents,
                                        contentDescription = null,
                                        tint = SignalAmber,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.piste_pr_action_compare_with_pr),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = SignalAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Concise 1-line action buttons ("Na mape" | "Porovnať")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShowOnMapClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isHighlightedOnMap) GlacierCyan else BorderSubtle
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CenterFocusStrong,
                                contentDescription = null,
                                tint = if (isHighlightedOnMap) GlacierCyan else TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.detail_action_on_map_short),
                                color = if (isHighlightedOnMap) GlacierCyan else TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 5.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onCompareGhostClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GlacierCyan),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.detail_action_compare_short),
                                color = GlacierCyan,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTurnsAnalyticsBentoCard(
    state: SessionDetailUiState,
    modifier: Modifier = Modifier
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.detail_turns_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.detail_metric_total_turns),
                    valueText = state.totalTurnsNumber?.toString() ?: dash,
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.detail_turns_max_g_label),
                    valueText = state.maxLateralGFormatted ?: dash,
                    unitText = if (state.maxLateralGFormatted != null) "G" else null,
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.dayLeftTurnCount != null &&
                state.dayRightTurnCount != null &&
                state.dayTurnSymmetryPct != null
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.detail_turns_lr_split_format,
                                state.dayLeftTurnCount,
                                state.dayRightTurnCount
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_turns_symmetry_value_format,
                                state.dayTurnSymmetryPct
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = AlpineGreen,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(SurfaceElevated),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val leftWeight = state.dayLeftTurnFraction.coerceIn(0.05f, 0.95f)
                        val rightWeight = (1f - leftWeight).coerceIn(0.05f, 0.95f)
                        Box(
                            modifier = Modifier
                                .weight(leftWeight)
                                .fillMaxHeight()
                                .background(GlacierCyan)
                        )
                        Box(
                            modifier = Modifier
                                .weight(rightWeight)
                                .fillMaxHeight()
                                .background(AlpineGreen)
                        )
                    }
                }
            }

            if (state.dayAvgTurnDurationFormatted != null) {
                RunDetailStatPair(
                    label = stringResource(R.string.detail_turns_avg_duration_label),
                    value = stringResource(
                        R.string.detail_turns_avg_duration_value,
                        state.dayAvgTurnDurationFormatted
                    )
                )
            }
        }
    }
}

@Composable
private fun GhostCompareEntryBentoCard(
    runsCount: Int,
    onOpenCompare: () -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier,
        borderColor = GlacierCyan.copy(alpha = 0.55f),
        onClick = onOpenCompare
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.compare_screen_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (runsCount >= 2) {
                            stringResource(R.string.compare_chart_title)
                        } else {
                            stringResource(R.string.compare_not_enough_runs)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = GlacierCyan
            )
        }
    }
}

@Composable
private fun RunTurnTechniqueSection(run: RunDetailItemUi) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = OledBlack,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_turns_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (run.turnCountText != null) {
                    Text(
                        text = run.turnCountText.asString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            if (run.leftTurnCount != null &&
                run.rightTurnCount != null &&
                run.turnSymmetryPct != null
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.detail_turns_lr_split_format,
                                run.leftTurnCount,
                                run.rightTurnCount
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_turns_symmetry_value_format,
                                run.turnSymmetryPct
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = AlpineGreen,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(SurfaceElevated),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val leftWeight = run.leftTurnFraction.coerceIn(0.05f, 0.95f)
                        val rightWeight = (1f - leftWeight).coerceIn(0.05f, 0.95f)
                        Box(
                            modifier = Modifier
                                .weight(leftWeight)
                                .fillMaxHeight()
                                .background(GlacierCyan)
                        )
                        Box(
                            modifier = Modifier
                                .weight(rightWeight)
                                .fillMaxHeight()
                                .background(AlpineGreen)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (run.avgTurnDurationFormatted != null) {
                    RunDetailStatPair(
                        label = stringResource(R.string.detail_turns_avg_duration_label),
                        value = stringResource(
                            R.string.detail_turns_avg_duration_value,
                            run.avgTurnDurationFormatted
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (run.maxLateralGFormatted != null) {
                    RunDetailStatPair(
                        label = stringResource(R.string.detail_turns_max_g_label),
                        value = stringResource(
                            R.string.detail_turns_max_g_value,
                            run.maxLateralGFormatted
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PisteShapeMarker(
    spec: PisteVisualSpec,
    modifier: Modifier = Modifier
) {
    val pal = LocalPisteLabPalette.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokePx = 1.5.dp.toPx()

        when (spec.shape) {
            PisteMarkerShape.CIRCLE -> {
                val r = minOf(w, h) * 0.45f
                drawCircle(color = spec.fillColor, radius = r, center = Offset(cx, cy))
                spec.strokeColor?.let { stroke ->
                    drawCircle(
                        color = stroke,
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = strokePx)
                    )
                }
            }

            PisteMarkerShape.SQUARE -> {
                val pad = minOf(w, h) * 0.1f
                val side = minOf(w, h) - pad * 2f
                val topLeft = Offset(cx - side * 0.5f, cy - side * 0.5f)
                val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                drawRoundRect(
                    color = spec.fillColor,
                    topLeft = topLeft,
                    size = Size(side, side),
                    cornerRadius = corner
                )
                spec.strokeColor?.let { stroke ->
                    drawRoundRect(
                        color = stroke,
                        topLeft = topLeft,
                        size = Size(side, side),
                        cornerRadius = corner,
                        style = Stroke(width = strokePx)
                    )
                }
            }

            PisteMarkerShape.DIAMOND,
            PisteMarkerShape.DIAMOND_EXCLAMATION,
            PisteMarkerShape.DOUBLE_DIAMOND,
            PisteMarkerShape.DASHED_DIAMOND -> {
                val r = minOf(w, h) * 0.48f
                val diamond = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(path = diamond, color = spec.fillColor, style = Fill)
                val outlineColor = if (pal.isDark) {
                    spec.strokeColor ?: Color.White.copy(alpha = 0.85f)
                } else {
                    if (spec.strokeColor == null || spec.strokeColor == Color(0xFFF9FAFB)) {
                        Color(0xFF1F2937).copy(alpha = 0.85f)
                    } else {
                        spec.strokeColor
                    }
                }
                val pathEffect = if (spec.shape == PisteMarkerShape.DASHED_DIAMOND) {
                    PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                } else {
                    null
                }
                drawPath(
                    path = diamond,
                    color = outlineColor,
                    style = Stroke(width = strokePx, pathEffect = pathEffect)
                )
            }

            PisteMarkerShape.TRIANGLE -> {
                val r = minOf(w, h) * 0.46f
                val tri = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy + r * 0.85f)
                    lineTo(cx - r, cy + r * 0.85f)
                    close()
                }
                drawPath(path = tri, color = spec.fillColor, style = Fill)
                spec.strokeColor?.let { stroke ->
                    drawPath(path = tri, color = stroke, style = Stroke(width = strokePx))
                }
            }
        }
    }
}

@Composable
private fun PisteBadgeDot(
    runNumber: Int,
    pisteSpec: PisteVisualSpec?
) {
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        if (pisteSpec != null) {
            PisteShapeMarker(
                spec = pisteSpec,
                modifier = Modifier.fillMaxSize()
            )
            Text(
                text = runNumber.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(GlacierCyan.copy(alpha = 0.18f))
                    .border(1.5.dp, GlacierCyan, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = runNumber.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = GlacierCyan,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RunDetailStatPair(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DetailSnowPickerSheet(
    choices: List<SnowConditionChoiceUi>,
    selected: SnowCondition?,
    onSelect: (SnowCondition) -> Unit,
    onClear: () -> Unit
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
            text = stringResource(R.string.snow_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        choices.forEach { choice ->
            val isSelected = choice.condition == selected
            OutlinedButton(
                onClick = { onSelect(choice.condition) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) GlacierCyan else BorderSubtle
                )
            ) {
                Text(
                    text = choice.label.asString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) GlacierCyan else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (selected != null) {
            TextButton(
                onClick = onClear,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    text = stringResource(R.string.detail_snow_clear_action),
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun DetailGearPickerSheet(
    gears: List<SkiGear>,
    selectedGearId: String?,
    onSelect: (String) -> Unit,
    onClear: () -> Unit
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
            val displayLabel = if (gear.lengthCm != null) {
                "${gear.name} (${gear.lengthCm} cm)"
            } else {
                gear.name
            }
            OutlinedButton(
                onClick = { onSelect(gear.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) AlpineGreen else BorderSubtle
                )
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) AlpineGreen else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (selectedGearId != null) {
            TextButton(
                onClick = onClear,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    text = stringResource(R.string.detail_snow_clear_action),
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun DetailExportBottomSheet(
    state: SessionDetailUiState,
    onOpenSkiCardClick: () -> Unit,
    onSelectExportMode: (GpxExportMode) -> Unit,
    onAssistedWebUploadClick: () -> Unit,
    onConnectStravaApiClick: () -> Unit,
    onUploadToStravaApiClick: () -> Unit,
    onOpenOnStravaClick: () -> Unit,
    onSaveToDownloadsClick: () -> Unit,
    onShareGpxClick: () -> Unit
) {
    val isAnyExportBusy = state.isUploadingToStrava ||
        state.isGeneratingGpx ||
        state.isSavingPublicGpx ||
        state.isPreparingWebUpload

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
        Text(
            text = stringResource(R.string.export_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Track Scope (applies to both Strava Upload and GPX Export)
        Text(
            text = stringResource(R.string.export_mode_section_label),
            style = MaterialTheme.typography.labelLarge,
            color = GlacierCyan,
            maxLines = 1
        )

        ExportModeOptionCard(
            title = stringResource(R.string.export_mode_full_day_title),
            subtitle = stringResource(R.string.export_mode_full_day_subtitle),
            selected = state.selectedExportMode == GpxExportMode.FULL_DAY,
            enabled = !isAnyExportBusy,
            onClick = { onSelectExportMode(GpxExportMode.FULL_DAY) }
        )

        ExportModeOptionCard(
            title = stringResource(R.string.export_mode_skiing_only_title),
            subtitle = if (state.canExportSkiingOnly) {
                stringResource(R.string.export_mode_skiing_only_subtitle)
            } else {
                stringResource(R.string.export_mode_skiing_only_empty_hint)
            },
            selected = state.selectedExportMode == GpxExportMode.SKIING_ONLY,
            enabled = state.canExportSkiingOnly && !isAnyExportBusy,
            onClick = { onSelectExportMode(GpxExportMode.SKIING_ONLY) }
        )

        // 1 & 2. Strava Upload Card (Free Web Upload + Direct API when configured)
        val isUploaded = state.isUploadedToStrava
        val isDirectApiReady = state.isStravaConfigured && state.isStravaConnected
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(
                width = if (isUploaded) 1.5.dp else 1.dp,
                color = if (isUploaded) AlpineGreen else BorderSubtle
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PisteLabDimens.CardInnerPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_strava_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )

                if (isUploaded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AlpineGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.export_strava_uploaded_status),
                            style = MaterialTheme.typography.bodyLarge,
                            color = AlpineGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = onOpenOnStravaClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AlpineGreen,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null
                        )
                        Text(
                            text = stringResource(
                                if (state.hasDirectStravaActivityLink) {
                                    R.string.export_strava_open_activity
                                } else {
                                    R.string.export_strava_open_training_profile
                                }
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                // Option 1: Assisted Free Web Upload (always functional without API keys)
                val webUploadLabelRes = if (isUploaded) {
                    R.string.export_action_reupload_strava_web
                } else {
                    R.string.export_action_upload_strava_web
                }
                val isWebPrimary = !isUploaded && !isDirectApiReady

                if (isWebPrimary) {
                    Button(
                        onClick = onAssistedWebUploadClick,
                        enabled = !isAnyExportBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        if (state.isPreparingWebUpload) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = OnGlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null
                            )
                        }
                        Text(
                            text = stringResource(webUploadLabelRes),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onAssistedWebUploadClick,
                        enabled = !isAnyExportBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        border = BorderStroke(1.dp, GlacierCyan)
                    ) {
                        if (state.isPreparingWebUpload) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = stringResource(webUploadLabelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                // Option 2: Direct Strava API Upload (primary 1-click when API keys + account connected;
                // compact unobtrusive note without any broken button when API keys are missing)
                when {
                    isDirectApiReady -> {
                        if (state.stravaConnectedStatusText != null) {
                            Text(
                                text = state.stravaConnectedStatusText.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = AlpineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (state.isUploadingToStrava && state.stravaUploadStatusText != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = GlacierCyan
                                )
                                Text(
                                    text = state.stravaUploadStatusText.asString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GlacierCyan,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!state.hasDirectStravaActivityLink) {
                            Button(
                                onClick = onUploadToStravaApiClick,
                                enabled = !isAnyExportBusy,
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
                                    imageVector = Icons.Outlined.CloudUpload,
                                    contentDescription = null
                                )
                                Text(
                                    text = stringResource(R.string.export_action_upload_strava),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }

                    state.isStravaConfigured && !state.isStravaConnected -> {
                        OutlinedButton(
                            onClick = onConnectStravaApiClick,
                            enabled = !isAnyExportBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_strava_api_authorize_action),
                                style = MaterialTheme.typography.labelLarge,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = stringResource(R.string.export_strava_not_connected_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                if (state.stravaUploadErrorText != null) {
                    Text(
                        text = state.stravaUploadErrorText.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = RescueRed
                    )
                }
            }
        }

        // 3 & 4. GPX 1.1 File Card: Save to Downloads/PisteLab + Share GPX File
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PisteLabDimens.CardInnerPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_gpx_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.export_gpx_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (state.gpxErrorText != null) {
                    Text(
                        text = state.gpxErrorText.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = RescueRed
                    )
                }

                // Option 3: Save GPX directly to Downloads/PisteLab
                Button(
                    onClick = onSaveToDownloadsClick,
                    enabled = !isAnyExportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceElevated,
                        contentColor = GlacierCyan
                    ),
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    if (state.isSavingPublicGpx) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.export_action_save_downloads),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                // Option 4: Share GPX file via Android Share Sheet (FileProvider)
                OutlinedButton(
                    onClick = onShareGpxClick,
                    enabled = !isAnyExportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    if (state.isGeneratingGpx) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.export_gpx_generating),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.IosShare,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.export_action_share_gpx),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }

        // Shareable Ski Card Studio (Instagram / WhatsApp Story & Social Photo Card)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PisteLabDimens.CardInnerPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.skicard_sheet_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.skicard_sheet_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = onOpenSkiCardClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = GlacierCyan
                    )
                    Text(
                        text = stringResource(R.string.skicard_action_open_studio),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StravaWebUploadGuideDialog(
    dialog: StravaWebUploadDialogUi,
    skipGuideEnabled: Boolean,
    onToggleSkipGuide: (Boolean) -> Unit,
    onOpenStravaUpload: () -> Unit,
    onRecopyDescription: () -> Unit,
    onMarkUploaded: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, GlacierCyan)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_strava_web_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Green checkmark confirmations
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AlpineGreen.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.export_strava_web_saved_check_format,
                                    dialog.savedDisplayPath
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = AlpineGreen,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_copied_check),
                                style = MaterialTheme.typography.bodySmall,
                                color = AlpineGreen,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onRecopyDescription,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = stringResource(R.string.export_strava_web_copied_check),
                                    tint = GlacierCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                when (dialog.phase) {
                    StravaWebDialogPhase.PRE_LAUNCH_GUIDE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.export_strava_web_step_1),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_step_2),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_step_3),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleSkipGuide(!skipGuideEnabled) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.export_strava_web_skip_next_time),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp)
                            )
                            PisteLabSwitch(
                                checked = skipGuideEnabled,
                                onCheckedChange = onToggleSkipGuide
                            )
                        }

                        Button(
                            onClick = onOpenStravaUpload,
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
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_open_uploader),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_action_cancel),
                                color = TextSecondary
                            )
                        }
                    }

                    StravaWebDialogPhase.AWAITING_CONFIRMATION -> {
                        Text(
                            text = stringResource(R.string.export_strava_web_return_prompt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Button(
                            onClick = onMarkUploaded,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AlpineGreen,
                                contentColor = OnGlacierCyan
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_mark_uploaded),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenStravaUpload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            border = BorderStroke(1.dp, GlacierCyan)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.export_strava_web_open_uploader),
                                style = MaterialTheme.typography.labelLarge,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_action_cancel),
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (selected) GlacierCyan else BorderSubtle

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SignalSensorQualityBentoCard(
    quality: SignalQualityUi,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val baroStatusText = if (quality.hasBarometer) {
        stringResource(R.string.detail_sensor_quality_baro_active)
    } else {
        stringResource(R.string.detail_sensor_quality_baro_gps_only)
    }
    val accuracyValueText = stringResource(
        R.string.detail_sensor_quality_median_acc_value,
        quality.medianHorizontalAccuracyMetersFormatted
    )

    BentoCard(
        modifier = modifier,
        containerColor = if (expanded) SurfaceElevated else SurfaceCard,
        onClick = { expanded = !expanded }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    Icon(
                        imageVector = Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.detail_sensor_quality_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (quality.hasBarometer) {
                            AlpineGreen.copy(alpha = 0.16f)
                        } else {
                            SurfaceElevated
                        },
                        border = BorderStroke(
                            1.dp,
                            if (quality.hasBarometer) AlpineGreen.copy(alpha = 0.7f) else BorderSubtle
                        )
                    ) {
                        Text(
                            text = "$baroStatusText • $accuracyValueText",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (quality.hasBarometer) AlpineGreen else TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Outlined.ExpandLess
                        } else {
                            Icons.Outlined.ExpandMore
                        },
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoHairlineDivider()
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_raw_points_label),
                        value = quality.rawGpsPointCountFormatted,
                        valueColor = TextPrimary
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_median_acc_label),
                        value = accuracyValueText,
                        valueColor = GlacierCyan
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_baro_label),
                        value = baroStatusText,
                        valueColor = if (quality.hasBarometer) AlpineGreen else TextSecondary
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_geoid_label),
                        value = stringResource(
                            R.string.detail_sensor_quality_geoid_active_format,
                            quality.geoidUndulationSignedMetersFormatted
                        ),
                        valueColor = AlpineGreen
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_dem_label),
                        value = if (quality.isDemAnchored) {
                            stringResource(R.string.detail_sensor_quality_dem_anchored)
                        } else {
                            stringResource(R.string.detail_sensor_quality_dem_unavailable)
                        },
                        valueColor = if (quality.isDemAnchored) AlpineGreen else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SensorDiagnosticRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
