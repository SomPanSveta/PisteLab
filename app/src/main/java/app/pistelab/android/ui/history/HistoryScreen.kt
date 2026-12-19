package app.pistelab.android.ui.history

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.components.DeleteSessionConfirmDialog
import app.pistelab.android.ui.components.DisciplinePickerBottomSheet
import app.pistelab.android.ui.components.ModernDisciplineTriggerPill
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.components.EditSessionMetadataDialog
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.components.RenameSessionDialog
import app.pistelab.android.ui.detail.StravaWebUploadGuideDialog
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.settings.launchStravaCustomTab
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.LocalPisteLabPalette

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    onOpenSessionDetail: (String) -> Unit = {},
    onOpenGhostCompare: () -> Unit = {},
    onOpenSeasonPassport: () -> Unit = {},
    onOpenForecast: (String?) -> Unit = {},
    onOpenResortExplorer: (String) -> Unit = {},
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showStatsAndRecords by rememberSaveable { mutableStateOf(false) }

    val gpxFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onImportGpxUris(uris)
        }
    }

    val safStravaGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        viewModel.onSafStravaGpxCreated(uri)
    }

    val launchGpxPicker = {
        if (!state.isImportingGpx) {
            gpxFilePickerLauncher.launch(arrayOf("*/*"))
        }
    }

    val restoreBackupPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.onRestoreBackupFromUri(uri)
    }

    val launchRestoreBackupPicker = {
        if (!state.isRestoringBackup) {
            runCatching {
                restoreBackupPickerLauncher.launch(
                    arrayOf("application/zip", "application/octet-stream")
                )
            }
        }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is HistoryEvent.OpenImportedSessionDetail -> {
                    onOpenSessionDetail(event.sessionId)
                }
                is HistoryEvent.LaunchSafCreateGpxDocument -> {
                    runCatching { safStravaGpxLauncher.launch(event.suggestedFileName) }
                }
                is HistoryEvent.OpenExternalUrl -> {
                    launchStravaCustomTab(context, event.url)
                }
                is HistoryEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(context))
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PisteLabDimens.ScreenHorizontalPadding,
                end = PisteLabDimens.ScreenHorizontalPadding,
                top = PisteLabDimens.ScreenVerticalPadding,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
        ) {
            item(key = "history_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.title.asString(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.totalSessionsText.asString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = launchGpxPicker,
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (state.isImportingGpx) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = GlacierCyan
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.FileOpen,
                                        contentDescription = null,
                                        tint = GlacierCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = if (state.isImportingGpx) {
                                        state.importProgressText?.asString()
                                            ?: stringResource(R.string.gpx_import_in_progress)
                                    } else {
                                        stringResource(R.string.gpx_import_action)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GlacierCyan,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            item(key = "season_stats_card") {
                SeasonStatsBentoCard(
                    stats = state.seasonStats,
                    seasonOptions = state.seasonOptions,
                    onSelectSeason = { viewModel.onSelectSeason(it) },
                    onOpenSeasonPassport = onOpenSeasonPassport
                )
            }

            if (state.hasAnyRecordedSessions) {
                val primaryResort = state.selectedResortFilter
                    ?: state.availableResorts.firstOrNull().orEmpty()
                item(key = "history_resort_explorer_entry") {
                    Surface(
                        onClick = { onOpenResortExplorer(primaryResort) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Map,
                                    contentDescription = null,
                                    tint = GlacierCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = stringResource(R.string.history_resort_explorer_entry_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.history_resort_explorer_entry_subtitle),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            val hasExtraStats = state.disciplineBreakdown.size > 1 || state.personalBests.isNotEmpty()
            if (hasExtraStats) {
                item(key = "history_stats_records_toggle") {
                    Surface(
                        onClick = { showStatsAndRecords = !showStatsAndRecords },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.EmojiEvents,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.history_stats_and_records_toggle),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (showStatsAndRecords) {
                                    Icons.Outlined.KeyboardArrowUp
                                } else {
                                    Icons.Outlined.KeyboardArrowDown
                                },
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (showStatsAndRecords && state.disciplineBreakdown.size > 1) {
                item(key = "discipline_breakdown_card") {
                    DisciplineBreakdownBentoCard(
                        items = state.disciplineBreakdown,
                        selectedMode = state.selectedMode,
                        onSelectMode = { mode ->
                            val next = if (state.selectedMode == mode) null else mode
                            viewModel.onSelectModeFilter(next)
                        }
                    )
                }
            }

            if (showStatsAndRecords && state.personalBests.isNotEmpty()) {
                item(key = "personal_bests_card") {
                    PersonalBestsBentoCard(
                        items = state.personalBests,
                        onOpenSession = onOpenSessionDetail,
                        onSelectResort = viewModel::onSelectResortFilter
                    )
                }
            }

            if (state.hasAnyRecordedSessions) {
                item(key = "history_filters_and_compare") {
                    HistoryFiltersAndCompareRow(
                        selectedMode = state.selectedMode,
                        availableResorts = state.availableResorts,
                        selectedResort = state.selectedResortFilter,
                        canOpenGhostCompare = state.canOpenGhostCompare,
                        onSelectMode = viewModel::onSelectModeFilter,
                        onSelectResort = viewModel::onSelectResortFilter,
                        onOpenGhostCompare = onOpenGhostCompare,
                        onOpenResortExplorer = onOpenResortExplorer
                    )
                }
            }

            if (state.sessions.isEmpty()) {
                item(key = "empty_state") {
                    BentoCard(
                        modifier = Modifier.padding(top = 4.dp),
                        contentPadding = PaddingValues(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = state.emptyTitle.asString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = state.emptySubtitle.asString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (state.hasActiveListFilter && state.hasAnyRecordedSessions) {
                                OutlinedButton(
                                    onClick = viewModel::onClearListFilters,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, GlacierCyan)
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_filter_reset_action),
                                        color = GlacierCyan,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = launchGpxPicker,
                                    enabled = !state.isImportingGpx,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, GlacierCyan)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FileOpen,
                                        contentDescription = null,
                                        tint = GlacierCyan,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.gpx_import_action),
                                        color = GlacierCyan,
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                }
                                if (!state.hasAnyRecordedSessions) {
                                    BentoHairlineDivider(modifier = Modifier.padding(vertical = 6.dp))
                                    Text(
                                        text = stringResource(R.string.history_restore_offer_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = stringResource(R.string.history_restore_offer_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = launchRestoreBackupPicker,
                                        enabled = !state.isRestoringBackup,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GlacierCyan,
                                            contentColor = OnGlacierCyan
                                        )
                                    ) {
                                        if (state.isRestoringBackup) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = OnGlacierCyan
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.CloudDownload,
                                                contentDescription = null,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.history_restore_offer_action),
                                            maxLines = 1,
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(items = state.sessions, key = { it.id }) { item ->
                    HistorySessionBentoCard(
                        item = item,
                        canMergeSessions = state.canMergeSessions,
                        onClick = { onOpenSessionDetail(item.id) },
                        onOpenStravaClick = { url -> launchStravaCustomTab(context, url) },
                        onUploadToStravaClick = { viewModel.onAssistedStravaWebUploadClick(item.id) },
                        onRenameClick = { viewModel.onRequestRenameSession(item.id) },
                        onEditMetadataClick = { viewModel.onRequestEditMetadata(item.id) },
                        onMergeClick = { viewModel.onRequestMergeFromSession(item.id) },
                        onDeleteClick = { viewModel.onRequestDeleteSession(item.id) },
                        getCachedMapThumbnail = viewModel::getCachedMapThumbnail,
                        loadMapThumbnail = viewModel::loadMapThumbnail
                    )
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

    val pendingRename = state.pendingRenameSession
    if (pendingRename != null) {
        RenameSessionDialog(
            initialTitle = pendingRename.rawTitle,
            onConfirm = viewModel::onConfirmRenameSession,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    val pendingMetadata = state.pendingEditMetadata
    if (pendingMetadata != null) {
        EditSessionMetadataDialog(
            initialResortName = pendingMetadata.resortName,
            knownResorts = state.allKnownResorts,
            availableGears = state.availableGears,
            initialGearId = pendingMetadata.gearId,
            initialMode = pendingMetadata.mode,
            onSave = viewModel::onConfirmEditMetadata,
            onDismiss = viewModel::onDismissEditMetadataDialog
        )
    }

    val mergeDialog = state.mergeDialog
    if (mergeDialog != null) {
        MergeSessionsDialog(
            dialog = mergeDialog,
            onToggleCandidate = viewModel::onToggleMergeCandidate,
            onConfirmMerge = viewModel::onConfirmMergeSessions,
            onDismiss = viewModel::onDismissMergeDialog
        )
    }

    val pendingDelete = state.pendingDeleteSession
    if (pendingDelete != null) {
        DeleteSessionConfirmDialog(
            sessionTitle = pendingDelete.rawTitle,
            sessionDate = pendingDelete.dateText,
            onConfirmDelete = viewModel::onConfirmDeleteSession,
            onDismiss = viewModel::onDismissDeleteDialog
        )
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
}

@Composable
internal fun PersonalBestsBentoCard(
    items: List<PersonalBestItemUi>,
    onOpenSession: (String) -> Unit,
    onSelectResort: (String?) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    BentoCard(onClick = { expanded = !expanded }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    Icon(
                        imageVector = Icons.Outlined.EmojiEvents,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.history_personal_bests_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { pb ->
                                PersonalBestTile(
                                    item = pb,
                                    onClick = {
                                        when {
                                            pb.targetSessionId != null -> onOpenSession(pb.targetSessionId)
                                            pb.targetResortName != null -> onSelectResort(pb.targetResortName)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalBestTile(
    item: PersonalBestItemUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    val (icon, accent) = when (item.kind) {
        PersonalBestKind.MAX_SPEED -> Icons.Outlined.Speed to GlacierCyan
        PersonalBestKind.LONGEST_RUN -> Icons.Outlined.Route to AlpineGreen
        PersonalBestKind.MAX_DESCENT_DAY -> Icons.Outlined.Landscape to SignalAmber
        PersonalBestKind.MAX_SLOPE -> Icons.Outlined.Terrain to RescueRed
        PersonalBestKind.LONGEST_DAY -> Icons.Outlined.EmojiEvents to AlpineGreen
        PersonalBestKind.TOP_RESORT -> Icons.Outlined.Place to GlacierCyan
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.label.asString(),
                    style = telemetryType.kpiLabel,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = item.valueText.asString(),
                style = telemetryType.secondaryKpiValue,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitleText != null) {
                Text(
                    text = item.subtitleText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SeasonStatsBentoCard(
    stats: SeasonStatsCardUi,
    seasonOptions: List<SeasonOptionUi>,
    onSelectSeason: (app.pistelab.android.domain.engine.WinterSeason?) -> Unit,
    onOpenSeasonPassport: () -> Unit
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stats.cardTitle.asString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    Surface(
                        onClick = onOpenSeasonPassport,
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.history_season_passport_action),
                                style = MaterialTheme.typography.labelMedium,
                                color = AlpineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (seasonOptions.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = seasonOptions,
                            key = { it.season?.startYear?.toString() ?: "all" }
                        ) { option ->
                            FilterChip(
                                selected = option.isSelected,
                                onClick = { onSelectSeason(option.season) },
                                label = {
                                    Text(
                                        text = option.label.asString(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceElevated,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = GlacierCyan,
                                    selectedLabelColor = OnGlacierCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = option.isSelected,
                                    borderColor = BorderSubtle,
                                    selectedBorderColor = GlacierCyan
                                )
                            )
                        }
                    }
                }
            }

            // 2 dominant side-by-side Hero KPIs (Season Clean Distance | Total Vertical Drop)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = stats.totalCleanDistance.numericText,
                    unitText = stringResource(stats.totalCleanDistance.unitResId),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_descent),
                    valueText = stats.totalVerticalDrop.numericText,
                    unitText = stringResource(stats.totalVerticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueColor = TextPrimary,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }

            BentoHairlineDivider()

            // 4 compact icon-accented values without nested boxes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSeasonStatItem(
                    icon = Icons.Outlined.CalendarToday,
                    accentColor = GlacierCyan,
                    label = stringResource(R.string.history_season_metric_days),
                    value = stats.skiDaysText.asString(),
                    modifier = Modifier.weight(1f)
                )
                CompactSeasonStatItem(
                    icon = Icons.Outlined.DownhillSkiing,
                    accentColor = SignalAmber,
                    label = stringResource(R.string.history_season_metric_runs),
                    value = stats.totalRunsText.asString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSeasonStatItem(
                    icon = Icons.Outlined.Speed,
                    accentColor = GlacierCyan,
                    label = stringResource(R.string.history_season_record_max_speed),
                    value = stats.maxSpeedRecord.toUiText().asString(),
                    modifier = Modifier.weight(1f)
                )
                CompactSeasonStatItem(
                    icon = Icons.Outlined.EmojiEvents,
                    accentColor = AlpineGreen,
                    label = stringResource(R.string.history_season_record_longest_day),
                    value = stats.longestDayRecord.toUiText().asString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CompactSeasonStatItem(
    icon: ImageVector,
    accentColor: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = telemetryType.kpiLabel,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = telemetryType.secondaryKpiValue,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HistorySessionBentoCard(
    item: HistorySessionItemUi,
    canMergeSessions: Boolean,
    onClick: () -> Unit,
    onOpenStravaClick: (String) -> Unit,
    onUploadToStravaClick: () -> Unit,
    onRenameClick: () -> Unit,
    onEditMetadataClick: () -> Unit,
    onMergeClick: () -> Unit,
    onDeleteClick: () -> Unit,
    getCachedMapThumbnail: (HistoryMapViewportSpec, Boolean) -> Bitmap?,
    loadMapThumbnail: suspend (HistoryMapViewportSpec, Boolean) -> Bitmap?
) {
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns()
    var menuExpanded by remember { mutableStateOf(false) }

    BentoCard(onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = item.title.asString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!item.resortSubtitle.isNullOrBlank()) {
                        Text(
                            text = item.resortSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = item.dateText,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        val modeAccent = SkiModeUiMapper.accentColorFor(item.mode)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = modeAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, modeAccent.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = SkiModeUiMapper.iconFor(item.mode),
                                    contentDescription = null,
                                    tint = modeAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(SkiModeUiMapper.labelResId(item.mode)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.snowConditionLabel != null) {
                                        Icons.Outlined.AcUnit
                                    } else {
                                        Icons.Outlined.DownhillSkiing
                                    },
                                    contentDescription = null,
                                    tint = if (item.snowConditionLabel != null) GlacierCyan else SignalAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = item.runsAndSnowChipText.asString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (item.isMatchingOsm) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = GlacierCyan.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(11.dp),
                                        strokeWidth = 1.6.dp,
                                        color = GlacierCyan
                                    )
                                    Text(
                                        text = stringResource(R.string.history_osm_matching_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GlacierCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (item.isUploadedToStrava && item.stravaTargetUrl != null) {
                            Surface(
                                onClick = { onOpenStravaClick(item.stravaTargetUrl) },
                                shape = RoundedCornerShape(10.dp),
                                color = AlpineGreen.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, AlpineGreen)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                        color = AlpineGreen,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Cached static basemap thumbnail + geo-aligned speed-gradient GPS track overlay
                SpeedGradientTrackSilhouette(
                    silhouette = item.silhouette,
                    getCachedMapThumbnail = getCachedMapThumbnail,
                    loadMapThumbnail = loadMapThumbnail,
                    modifier = Modifier
                        .width(96.dp)
                        .height(70.dp)
                )

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.session_more_options_desc),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = SurfaceElevated
                    ) {
                        if (item.isUploadedToStrava && item.stravaTargetUrl != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(
                                            if (item.isDirectStravaActivity) {
                                                R.string.export_strava_open_activity
                                            } else {
                                                R.string.export_strava_open_training_profile
                                            }
                                        ),
                                        color = AlpineGreen
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = AlpineGreen
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenStravaClick(item.stravaTargetUrl)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.session_action_rename),
                                    color = TextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    tint = GlacierCyan
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRenameClick()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.session_action_edit_metadata),
                                    color = TextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Place,
                                    contentDescription = null,
                                    tint = AlpineGreen
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onEditMetadataClick()
                            }
                        )
                        if (canMergeSessions) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.session_action_merge_sessions),
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.CallMerge,
                                        contentDescription = null,
                                        tint = GlacierCyan
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMergeClick()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.session_action_upload_to_strava),
                                    color = TextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CloudUpload,
                                    contentDescription = null,
                                    tint = SignalAmber
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onUploadToStravaClick()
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
                                onDeleteClick()
                            }
                        )
                    }
                }
            }

            BentoHairlineDivider()

            // 3 dominant 1-line KPIs (Skiing | Drop | Max) respecting DisplayFontScale
            if (columns >= 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_card_kpi_skiing),
                        valueText = item.cleanDistance.numericText,
                        unitText = stringResource(item.cleanDistance.unitResId),
                        accentColor = GlacierCyan,
                        valueColor = GlacierCyan,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.history_card_kpi_drop),
                        valueText = item.verticalDrop.numericText,
                        unitText = stringResource(item.verticalDrop.unitResId),
                        accentColor = AlpineGreen,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.history_card_kpi_max),
                        valueText = item.maxSpeed.numericText,
                        unitText = stringResource(item.maxSpeed.unitResId),
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.bentoKpiValue,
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
                            label = stringResource(R.string.history_card_kpi_skiing),
                            valueText = item.cleanDistance.numericText,
                            unitText = stringResource(item.cleanDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.history_card_kpi_drop),
                            valueText = item.verticalDrop.numericText,
                            unitText = stringResource(item.verticalDrop.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    BentoKpiMetric(
                        label = stringResource(R.string.history_card_kpi_max),
                        valueText = item.maxSpeed.numericText,
                        unitText = stringResource(item.maxSpeed.unitResId),
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.bentoKpiValue
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedGradientTrackSilhouette(
    silhouette: TrackSilhouetteUi?,
    getCachedMapThumbnail: (HistoryMapViewportSpec, Boolean) -> Bitmap?,
    loadMapThumbnail: suspend (HistoryMapViewportSpec, Boolean) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    val pal = LocalPisteLabPalette.current
    val viewport = silhouette?.mapViewport
    val useDarkMapTiles = false
    val viewportKey = remember(viewport) {
        viewport?.cacheKey(useDarkMapTiles)
    }

    var mapBitmap by remember(viewportKey) {
        mutableStateOf(
            if (viewport != null) getCachedMapThumbnail(viewport, useDarkMapTiles) else null
        )
    }

    LaunchedEffect(viewportKey) {
        if (mapBitmap == null && viewport != null) {
            mapBitmap = loadMapThumbnail(viewport, useDarkMapTiles)
        }
    }

    val placeholderBg = Color(0xFFE8EFF6)

    Box(
        modifier = modifier
            .clip(shape)
            .background(placeholderBg)
            .border(1.dp, BorderSubtle, shape),
        contentAlignment = Alignment.Center
    ) {
        val loadedBitmap = mapBitmap
        if (loadedBitmap != null && !loadedBitmap.isRecycled) {
            val imageBitmap = remember(loadedBitmap) { loadedBitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle contrast scrim so the speed-gradient polyline stays vivid over light OSM tiles
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.08f))
            )
        }

        val useMapAligned = silhouette != null && silhouette.mapAlignedSegments.isNotEmpty()
        val activeSegments = when {
            silhouette == null -> emptyList()
            useMapAligned -> silhouette.mapAlignedSegments
            else -> silhouette.segments
        }
        val activeVertices = when {
            silhouette == null -> emptyList()
            useMapAligned -> silhouette.mapAlignedVertices
            else -> silhouette.vertices
        }

        if (activeSegments.isEmpty()) {
            Icon(
                imageVector = Icons.Outlined.Terrain,
                contentDescription = null,
                tint = Color(0xFF475569).copy(alpha = 0.6f),
                modifier = Modifier.size(24.dp)
            )
        } else {
            val coloredSegments = remember(activeSegments) {
                activeSegments.map { seg ->
                    seg to parseRgbHexColor(seg.colorHex)
                }
            }

            val casingColor = Color(0xE60F172A)
            Canvas(
                modifier = if (useMapAligned) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxSize()
                        .padding(9.dp)
                }
            ) {
                val w = size.width
                val h = size.height
                val strokePx = 2.3.dp.toPx()
                val casingPx = 4.6.dp.toPx()

                // High-contrast dark casing so crossing segments pop over both light and dark map tiles
                for ((seg, _) in coloredSegments) {
                    drawLine(
                        color = casingColor,
                        start = Offset(seg.start.x * w, seg.start.y * h),
                        end = Offset(seg.end.x * w, seg.end.y * h),
                        strokeWidth = casingPx,
                        cap = StrokeCap.Round
                    )
                }

                // 4-stop speed-gradient track polyline (#00E5FF -> #22E58A -> #FFB300 -> #FF2E54)
                for ((seg, segColor) in coloredSegments) {
                    drawLine(
                        color = segColor,
                        start = Offset(seg.start.x * w, seg.start.y * h),
                        end = Offset(seg.end.x * w, seg.end.y * h),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }

                val firstPt = activeVertices.firstOrNull()
                val lastPt = activeVertices.lastOrNull()
                if (firstPt != null) {
                    val startOffset = Offset(firstPt.x * w, firstPt.y * h)
                    drawCircle(
                        color = casingColor,
                        radius = 3.5.dp.toPx(),
                        center = startOffset
                    )
                    drawCircle(
                        color = pal.alpineGreen,
                        radius = 2.3.dp.toPx(),
                        center = startOffset
                    )
                }
                if (lastPt != null) {
                    val endOffset = Offset(lastPt.x * w, lastPt.y * h)
                    drawCircle(
                        color = Color.White,
                        radius = 3.5.dp.toPx(),
                        center = endOffset
                    )
                    drawCircle(
                        color = pal.rescueRed,
                        radius = 2.1.dp.toPx(),
                        center = endOffset
                    )
                }
            }
        }
    }
}

@Composable
private fun DisciplineBreakdownBentoCard(
    items: List<DisciplineBreakdownItemUi>,
    selectedMode: SkiMode?,
    onSelectMode: (SkiMode) -> Unit
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.history_by_discipline_title),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            items.forEachIndexed { index, entry ->
                val accent = SkiModeUiMapper.accentColorFor(entry.mode)
                val isSelected = selectedMode == entry.mode
                if (index > 0) {
                    BentoHairlineDivider()
                }
                Surface(
                    onClick = { onSelectMode(entry.mode) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = SkiModeUiMapper.iconFor(entry.mode),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = stringResource(SkiModeUiMapper.labelResId(entry.mode)),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.sessionCountText.asString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${entry.cleanDistance.numericText} ${stringResource(entry.cleanDistance.unitResId)}",
                                    style = telemetryType.secondaryKpiValue,
                                    color = accent,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(R.string.history_card_kpi_skiing),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${entry.secondaryValue.numericText} ${stringResource(entry.secondaryValue.unitResId)}",
                                    style = telemetryType.secondaryKpiValue,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(entry.secondaryLabelResId),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFiltersAndCompareRow(
    selectedMode: SkiMode?,
    availableResorts: List<String>,
    selectedResort: String?,
    canOpenGhostCompare: Boolean,
    onSelectMode: (SkiMode?) -> Unit,
    onSelectResort: (String?) -> Unit,
    onOpenGhostCompare: () -> Unit,
    onOpenResortExplorer: (String) -> Unit
) {
    var showModePickerSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                ModernDisciplineTriggerPill(
                    selectedMode = selectedMode,
                    fullWidth = false,
                    onClick = { showModePickerSheet = true }
                )
            }

            if (canOpenGhostCompare) {
                Surface(
                    onClick = onOpenGhostCompare,
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.7f)),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.history_action_ghost_compare),
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalAmber,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (availableResorts.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableResorts, key = { it }) { resort ->
                        val isSelected = selectedResort != null && selectedResort.equals(resort, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectResort(resort) },
                            label = {
                                Text(
                                    text = resort,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = AlpineGreen.copy(alpha = 0.22f),
                                selectedLabelColor = AlpineGreen
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = AlpineGreen
                            )
                        )
                    }
                }

                if (!selectedResort.isNullOrBlank()) {
                    Surface(
                        onClick = { onOpenResortExplorer(selectedResort) },
                        shape = RoundedCornerShape(16.dp),
                        color = AlpineGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.75f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Terrain,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.resort_explorer_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = AlpineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showModePickerSheet) {
        DisciplinePickerBottomSheet(
            title = stringResource(R.string.prestart_setup_mode_section),
            selectedMode = selectedMode,
            includeAllOption = true,
            onSelectMode = onSelectMode,
            onDismiss = { showModePickerSheet = false }
        )
    }
}

private fun parseRgbHexColor(hex: String): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return Color(0xFF00E5FF)
    val rgb = clean.toLongOrNull(16) ?: return Color(0xFF00E5FF)
    return Color(0xFF000000L or rgb)
}
