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
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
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
                                            allowSpeedSeries = false,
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
                onShareGpxClick = viewModel::onExportGpxClick,
                onSaveFitToDownloadsClick = viewModel::onSaveFitToDownloadsClick,
                onShareFitClick = viewModel::onExportFitClick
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
