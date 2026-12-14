package app.pistelab.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

/**
 * Post-recording metadata editor allowing the user to update a completed session's
 * resort name (custom text or pick from known resorts) and assigned ski gear from Gear Locker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditSessionMetadataDialog(
    initialResortName: String?,
    knownResorts: List<String>,
    availableGears: List<SkiGear>,
    initialGearId: String?,
    initialMode: SkiMode = SkiMode.ALPINE,
    onSave: (resortName: String?, gearId: String?, mode: SkiMode) -> Unit,
    onDismiss: () -> Unit
) {
    var draftResort by rememberSaveable(initialResortName) {
        mutableStateOf(initialResortName.orEmpty())
    }
    var selectedGearId by rememberSaveable(initialGearId) {
        mutableStateOf(initialGearId)
    }
    var selectedMode by rememberSaveable(initialMode) {
        mutableStateOf(initialMode)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(R.string.session_metadata_dialog_title),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 0. Winter discipline selector
                Text(
                    text = stringResource(R.string.session_metadata_discipline_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = SkiModeUiMapper.accentColorFor(selectedMode),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SkiMode.entries.forEach { mode ->
                        val isSelected = selectedMode == mode
                        val accent = SkiModeUiMapper.accentColorFor(mode)
                        val onAccent = SkiModeUiMapper.onAccentColorFor(mode)
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedMode = mode },
                            leadingIcon = {
                                Icon(
                                    imageVector = SkiModeUiMapper.iconFor(mode),
                                    contentDescription = null,
                                    tint = if (isSelected) onAccent else accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(SkiModeUiMapper.labelResId(mode)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                labelColor = TextPrimary,
                                selectedContainerColor = accent,
                                selectedLabelColor = onAccent,
                                selectedLeadingIconColor = onAccent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = accent
                            )
                        )
                    }
                }

                if (selectedMode != initialMode) {
                    Text(
                        text = stringResource(R.string.session_metadata_discipline_recalc_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalAmber
                    )
                }

                BentoHairlineDivider()

                // 1. Resort name input + quick-pick chips from known resorts
                Text(
                    text = stringResource(R.string.session_metadata_resort_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                OutlinedTextField(
                    value = draftResort,
                    onValueChange = { draftResort = it },
                    singleLine = true,
                    label = {
                        Text(
                            text = stringResource(R.string.session_metadata_resort_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.session_metadata_resort_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Place,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (draftResort.isNotEmpty()) {
                        {
                            IconButton(onClick = { draftResort = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = stringResource(R.string.detail_snow_clear_action),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (knownResorts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.session_metadata_known_resorts_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        knownResorts.forEach { resort ->
                            val isSelected = draftResort.trim().equals(resort, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { draftResort = resort },
                                label = {
                                    Text(
                                        text = resort,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceCard,
                                    labelColor = TextPrimary,
                                    selectedContainerColor = GlacierCyan,
                                    selectedLabelColor = OnGlacierCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = BorderSubtle,
                                    selectedBorderColor = GlacierCyan
                                )
                            )
                        }
                    }
                }

                BentoHairlineDivider()

                // 2. Assigned ski gear picker from Gear Locker
                Text(
                    text = stringResource(R.string.session_metadata_gear_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = AlpineGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (availableGears.isEmpty()) {
                    Text(
                        text = stringResource(R.string.session_metadata_gear_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedGearId == null,
                            onClick = { selectedGearId = null },
                            label = {
                                Text(
                                    text = stringResource(R.string.session_metadata_gear_none),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                labelColor = TextSecondary,
                                selectedContainerColor = SurfaceCard,
                                selectedLabelColor = TextPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedGearId == null,
                                borderColor = BorderSubtle,
                                selectedBorderColor = TextSecondary
                            )
                        )

                        availableGears.forEach { gear ->
                            val isSelected = gear.id == selectedGearId
                            val label = if (gear.lengthCm != null) {
                                "${gear.name} (${gear.lengthCm} cm)"
                            } else {
                                gear.name
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedGearId = gear.id },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.DownhillSkiing,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceCard,
                                    labelColor = TextPrimary,
                                    selectedContainerColor = AlpineGreen,
                                    selectedLabelColor = OnAlpineGreen,
                                    selectedLeadingIconColor = OnAlpineGreen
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
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sanitizedResort = draftResort.trim().takeIf { it.isNotEmpty() }
                    onSave(sanitizedResort, selectedGearId, selectedMode)
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(
                    text = stringResource(R.string.session_rename_confirm),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.history_delete_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}
