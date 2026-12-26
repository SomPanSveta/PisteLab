package app.pistelab.android.ui.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.DeleteSessionConfirmDialog
import app.pistelab.android.ui.components.DisciplinePickerBottomSheet
import app.pistelab.android.ui.components.EditSessionMetadataDialog
import app.pistelab.android.ui.components.ModernDisciplineTriggerPill
import app.pistelab.android.ui.components.RenameSessionDialog
import app.pistelab.android.ui.detail.StravaWebUploadGuideDialog
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.settings.launchStravaCustomTab
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns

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
    val kpiColumns = rememberAdaptiveKpiColumns()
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

            if (!state.isInitialLoading && state.sessions.isEmpty()) {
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
                items(
                    items = state.sessions,
                    key = { it.id },
                    contentType = { "session_card" }
                ) { item ->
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
                        loadMapThumbnail = viewModel::loadMapThumbnail,
                        columns = kpiColumns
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
                    items(
                        items = availableResorts,
                        key = { it },
                        contentType = { "resort_filter_chip" }
                    ) { resort ->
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
