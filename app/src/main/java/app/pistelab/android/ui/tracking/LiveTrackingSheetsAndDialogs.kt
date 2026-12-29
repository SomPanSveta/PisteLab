package app.pistelab.android.ui.tracking

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@Composable
internal fun PreStartGearPickerSheet(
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
internal fun SavedSessionTransitionCard(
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
internal fun PostSessionSummaryAndSnowSheet(
    summary: PostSessionSummaryUi?,
    stravaState: PostSessionStravaUiState,
    options: List<SnowConditionOptionUi>,
    onSelectSnow: (SnowCondition) -> Unit,
    onExportToStrava: (String) -> Unit,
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
                onClick = { onOpenDetail(summary.sessionId, true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.skicard_action_open_studio),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val stravaOrange = Color(0xFFFC4C02)
            val isUploaded = summary.isUploadedToStrava
            val stravaAccent = if (isUploaded) AlpineGreen else stravaOrange
            OutlinedButton(
                onClick = { onExportToStrava(summary.sessionId) },
                enabled = !stravaState.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.2.dp, stravaAccent.copy(alpha = 0.85f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = stravaAccent.copy(alpha = 0.14f),
                    contentColor = stravaAccent
                )
            ) {
                if (stravaState.isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = stravaAccent
                    )
                } else {
                    Icon(
                        imageVector = if (isUploaded) {
                            Icons.Outlined.CheckCircle
                        } else {
                            Icons.Outlined.CloudUpload
                        },
                        contentDescription = null,
                        tint = stravaAccent,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        stravaState.isBusy -> {
                            stravaState.statusText?.asString()
                                ?: stringResource(R.string.export_strava_progress_generating)
                        }
                        isUploaded -> stringResource(R.string.export_strava_open_activity)
                        else -> stringResource(R.string.session_action_upload_to_strava)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = stravaAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (stravaState.errorText != null) {
                Text(
                    text = stravaState.errorText.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = RescueRed,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = { onOpenDetail(summary.sessionId, false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Text(
                    text = stringResource(R.string.tracking_saved_banner_action),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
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
internal fun UnfinishedSessionRecoveryDialog(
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
