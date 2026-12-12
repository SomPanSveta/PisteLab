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


@Composable
internal fun DetailSnowPickerSheet(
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
internal fun DetailGearPickerSheet(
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
internal fun DetailExportBottomSheet(
    state: SessionDetailUiState,
    onOpenSkiCardClick: () -> Unit,
    onSelectExportMode: (GpxExportMode) -> Unit,
    onAssistedWebUploadClick: () -> Unit,
    onConnectStravaApiClick: () -> Unit,
    onUploadToStravaApiClick: () -> Unit,
    onOpenOnStravaClick: () -> Unit,
    onSaveToDownloadsClick: () -> Unit,
    onShareGpxClick: () -> Unit,
    onSaveFitToDownloadsClick: () -> Unit = {},
    onShareFitClick: () -> Unit = {}
) {
    val isAnyExportBusy = state.isUploadingToStrava ||
        state.isGeneratingGpx ||
        state.isSavingPublicGpx ||
        state.isGeneratingFit ||
        state.isSavingPublicFit ||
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

        // 3 & 4. Garmin / Strava Binary FIT 2.0 File Card (Preserves barometric elevation, laps, HR)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PisteLabDimens.CardInnerPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_fit_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.export_fit_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Button(
                    onClick = onSaveFitToDownloadsClick,
                    enabled = !isAnyExportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceElevated,
                        contentColor = AlpineGreen
                    ),
                    border = BorderStroke(1.dp, AlpineGreen)
                ) {
                    if (state.isSavingPublicFit) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AlpineGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.export_action_save_fit_downloads),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                OutlinedButton(
                    onClick = onShareFitClick,
                    enabled = !isAnyExportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    if (state.isGeneratingFit) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.export_fit_generating),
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
                            text = stringResource(R.string.export_action_share_fit),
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

        // 5 & 6. GPX 1.1 File Card: Save to Downloads/PisteLab + Share GPX File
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
internal fun StravaWebUploadGuideDialog(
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

