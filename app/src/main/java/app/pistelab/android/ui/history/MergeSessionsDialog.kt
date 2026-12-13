package app.pistelab.android.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Immutable
data class MergeCandidateItemUi(
    val id: String,
    val title: String,
    val resortSubtitle: String?,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long?,
    val dateText: String,
    val runsText: UiText,
    val cleanDistance: FormattedQuantity,
    val isAnchor: Boolean,
    val isSameDayAsAnchor: Boolean,
    val isSelected: Boolean
)

@Immutable
data class MergePreviewSummaryUi(
    val selectedCount: Int,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val dateText: String,
    val runsText: UiText,
    val cleanDistance: FormattedQuantity,
    val verticalDrop: FormattedQuantity
)

@Immutable
data class MergeSessionsDialogUi(
    val candidates: List<MergeCandidateItemUi>,
    val selectedCount: Int,
    val preview: MergePreviewSummaryUi?,
    val isMerging: Boolean
)

/**
 * Clean modal picker for merging 2 or more split sessions into one unified ski day.
 */
@Composable
internal fun MergeSessionsDialog(
    dialog: MergeSessionsDialogUi,
    onToggleCandidate: (String) -> Unit,
    onConfirmMerge: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    Dialog(
        onDismissRequest = { if (!dialog.isMerging) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.CallMerge,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.merge_sessions_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = stringResource(R.string.merge_sessions_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(dialog.candidates, key = { it.id }) { candidate ->
                        val startStr = UnitFormatter.formatTime(candidate.startTimeEpochMs, is24Hour = is24Hour)
                        val timeLine = if (candidate.endTimeEpochMs != null) {
                            val endStr = UnitFormatter.formatTime(candidate.endTimeEpochMs, is24Hour = is24Hour)
                            stringResource(
                                R.string.detail_time_range_format,
                                candidate.dateText,
                                startStr,
                                endStr
                            )
                        } else {
                            "${candidate.dateText} • $startStr"
                        }

                        Surface(
                            onClick = { if (!dialog.isMerging) onToggleCandidate(candidate.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (candidate.isSelected) {
                                GlacierCyan.copy(alpha = 0.12f)
                            } else {
                                SurfaceCard
                            },
                            border = BorderStroke(
                                width = if (candidate.isSelected) 1.5.dp else 1.dp,
                                color = if (candidate.isSelected) GlacierCyan else BorderSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = candidate.isSelected,
                                    onCheckedChange = if (!dialog.isMerging) {
                                        { onToggleCandidate(candidate.id) }
                                    } else {
                                        null
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = GlacierCyan,
                                        checkmarkColor = OnGlacierCyan
                                    )
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = candidate.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (candidate.isSameDayAsAnchor && !candidate.isAnchor) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = AlpineGreen.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.6f))
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.merge_sessions_same_day_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AlpineGreen,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = timeLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Text(
                                        text = "${candidate.runsText.asString()} • ${candidate.cleanDistance.toUiText().asString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GlacierCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (dialog.preview != null) {
                    val preview = dialog.preview
                    val startStr = UnitFormatter.formatTime(preview.startTimeEpochMs, is24Hour = is24Hour)
                    val endStr = UnitFormatter.formatTime(preview.endTimeEpochMs, is24Hour = is24Hour)
                    val combinedRange = stringResource(
                        R.string.detail_time_range_format,
                        preview.dateText,
                        startStr,
                        endStr
                    )

                    BentoHairlineDivider()

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.merge_sessions_preview_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = AlpineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = combinedRange,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.merge_sessions_preview_stats_format,
                                    preview.runsText.asString(),
                                    preview.cleanDistance.toUiText().asString(),
                                    preview.verticalDrop.toUiText().asString()
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !dialog.isMerging
                    ) {
                        Text(
                            text = stringResource(R.string.history_delete_cancel),
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onConfirmMerge,
                        enabled = dialog.selectedCount >= 2 && !dialog.isMerging,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        if (dialog.isMerging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = OnGlacierCyan
                            )
                        }
                        Text(
                            text = if (dialog.isMerging) {
                                stringResource(R.string.merge_sessions_in_progress)
                            } else {
                                stringResource(
                                    R.string.merge_sessions_confirm_format,
                                    dialog.selectedCount
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = if (dialog.isMerging) 8.dp else 0.dp)
                        )
                    }
                }
            }
        }
    }
}
