package app.pistelab.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

private val GEAR_CATEGORY_OPTIONS: List<Pair<GearCategory, Int>> = GearCategory.entries.map { cat ->
    cat to SkiModeUiMapper.gearCategoryLabelResId(cat)
}

@Composable
internal fun GearLockerSectionCard(
    gearItems: List<GearLockerItemUi>,
    onAddGearClick: () -> Unit,
    onEditGearClick: (GearLockerItemUi) -> Unit,
    onRecordServicedClick: (String) -> Unit
) {
    SettingsSectionCard {
        if (gearItems.isEmpty()) {
            Text(
                text = stringResource(R.string.gear_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            gearItems.forEachIndexed { idx, item ->
                if (idx > 0) {
                    BentoHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                GearLockerItemBlock(
                    item = item,
                    onEditClick = { onEditGearClick(item) },
                    onRecordServicedClick = { onRecordServicedClick(item.id) }
                )
            }
        }

        OutlinedButton(
            onClick = onAddGearClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            border = BorderStroke(1.dp, GlacierCyan)
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.gear_add_action),
                color = GlacierCyan,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun GearLockerItemBlock(
    item: GearLockerItemUi,
    onEditClick: () -> Unit,
    onRecordServicedClick: () -> Unit
) {
    val barColor = when {
        item.isServiceDue -> RescueRed
        item.isServiceSoon -> SignalAmber
        else -> AlpineGreen
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (item.lengthCm != null) {
                            "${item.name} (${item.lengthCm} cm)"
                        } else {
                            item.name
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isDefault) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AlpineGreen.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, AlpineGreen)
                        ) {
                            Text(
                                text = stringResource(R.string.gear_default_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = AlpineGreen,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${item.categoryLabel.asString()} • ${item.totalUsageText.asString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onEditClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.session_action_rename),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Service interval wear progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
                .clip(CircleShape)
                .background(OledBlack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = item.wearFraction.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.wearProgressText.asString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.isServiceDue) RescueRed else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.isServiceDue || item.isServiceSoon) {
                    Text(
                        text = stringResource(
                            if (item.isServiceDue) {
                                R.string.gear_service_due_warning
                            } else {
                                R.string.gear_service_soon_warning
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = barColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onRecordServicedClick,
                shape = RoundedCornerShape(12.dp),
                color = if (item.isServiceDue) AlpineGreen else SurfaceElevated,
                border = BorderStroke(1.dp, if (item.isServiceDue) AlpineGreen else BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Build,
                        contentDescription = null,
                        tint = if (item.isServiceDue) OnAlpineGreen else GlacierCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.gear_record_service_action),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.isServiceDue) OnAlpineGreen else GlacierCyan,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GearEditorDialog(
    draft: GearEditorDraft,
    distanceUnitText: String,
    onSave: (
        id: String?,
        name: String,
        category: GearCategory,
        lengthCmText: String,
        intervalText: String,
        isDefault: Boolean
    ) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable(draft.id) { mutableStateOf(draft.name) }
    var category by rememberSaveable(draft.id) { mutableStateOf(draft.category) }
    var lengthCmText by rememberSaveable(draft.id) { mutableStateOf(draft.lengthCmText) }
    var intervalText by rememberSaveable(draft.id) {
        mutableStateOf(draft.serviceIntervalDisplayUnitsText)
    }
    var isDefault by rememberSaveable(draft.id) { mutableStateOf(draft.isDefault) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(
                    if (draft.id == null) R.string.gear_dialog_add_title else R.string.gear_dialog_edit_title
                ),
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.gear_field_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GEAR_CATEGORY_OPTIONS.forEach { (cat, labelRes) ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GlacierCyan,
                                selectedLabelColor = OnGlacierCyan
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = lengthCmText,
                        onValueChange = { lengthCmText = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.gear_field_length_cm_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { raw ->
                            intervalText = raw.filter { it.isDigit() }.take(5)
                        },
                        label = {
                            Text(
                                stringResource(
                                    R.string.gear_field_service_interval_format,
                                    distanceUnitText
                                )
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1.25f)
                    )
                }

                SettingsSwitchRow(
                    label = stringResource(R.string.gear_field_default_switch),
                    checked = isDefault,
                    onCheckedChange = { isDefault = it }
                )

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = RescueRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.session_action_delete),
                            color = RescueRed,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(draft.id, name, category, lengthCmText, intervalText, isDefault)
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(stringResource(R.string.dialog_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.dialog_action_cancel),
                    color = TextSecondary
                )
            }
        }
    )
}
