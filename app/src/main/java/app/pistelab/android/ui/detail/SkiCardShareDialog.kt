package app.pistelab.android.ui.detail

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import app.pistelab.android.R
import app.pistelab.android.data.export.SkiCardAspectRatio
import app.pistelab.android.data.export.SkiCardMetricSlot
import app.pistelab.android.data.export.SkiCardRenderSpec
import app.pistelab.android.data.repository.SessionNoteRepository
import app.pistelab.android.domain.model.SessionPhotoPin
import app.pistelab.android.ui.history.TrackSilhouetteUi
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DAY_NOTE_PRESET_RES_IDS: List<Int> = listOf(
    R.string.day_note_preset_powder,
    R.string.day_note_preset_bluebird,
    R.string.day_note_preset_first_tracks,
    R.string.day_note_preset_groomers
)

@Composable
internal fun DayNoteOverviewPill(
    dayNote: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasNote = !dayNote.isNullOrBlank()
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (hasNote) GlacierCyan.copy(alpha = 0.10f) else SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasNote) GlacierCyan.copy(alpha = 0.45f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasNote) "“$dayNote”" else stringResource(R.string.detail_day_note_add),
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = if (hasNote) FontStyle.Italic else FontStyle.Normal,
                color = if (hasNote) TextPrimary else TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = stringResource(R.string.detail_day_note_dialog_title),
                tint = if (hasNote) GlacierCyan else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayNoteEditorDialog(
    initialNote: String,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var noteText by rememberSaveable(initialNote) { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(R.string.detail_day_note_dialog_title),
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(SessionNoteRepository.MAX_NOTE_LENGTH) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.detail_day_note_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    trailingIcon = {
                        if (noteText.isNotEmpty()) {
                            IconButton(onClick = { noteText = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.detail_day_note_clear),
                                    tint = TextSecondary
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DAY_NOTE_PRESET_RES_IDS.forEach { presetRes ->
                        val presetText = stringResource(presetRes)
                        val selected = noteText.trim().equals(presetText, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { noteText = presetText },
                            label = {
                                Text(
                                    text = presetText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                labelColor = TextSecondary,
                                selectedContainerColor = GlacierCyan,
                                selectedLabelColor = OnGlacierCyan
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(noteText) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(stringResource(R.string.dialog_action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initialNote.isNotBlank()) {
                    TextButton(onClick = { onSave(null) }) {
                        Text(
                            text = stringResource(R.string.detail_day_note_clear),
                            color = TextSecondary
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.dialog_action_cancel),
                        color = TextSecondary
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SkiCardShareDialog(
    state: SessionDetailUiState,
    silhouette: TrackSilhouetteUi?,
    onRenderBitmap: suspend (SkiCardRenderSpec) -> Bitmap,
    onShareBitmap: (Bitmap, SkiCardRenderSpec) -> Unit,
    onDismiss: () -> Unit,
    initialPhotoUri: Uri? = null,
    onSaveDayNote: ((String?) -> Unit)? = null,
    decodePhotoThumbnail: (suspend (String) -> Bitmap?)? = null
) {
    var selectedAspect by remember { mutableStateOf(SkiCardAspectRatio.STORY_9_16) }
    var selectedPhotoUri by remember(initialPhotoUri) { mutableStateOf<Uri?>(initialPhotoUri) }
    var cardNoteText by rememberSaveable(state.sessionId, state.dayNote) {
        mutableStateOf(state.dayNote.orEmpty())
    }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
        }
    }

    val isHumanPowered = state.mode.hasHumanPoweredAscent || state.isSkitourMode
    val modeBadge = stringResource(SkiModeUiMapper.labelResId(state.mode))
    val modeBadgeAccent = SkiModeUiMapper.cardAccentArgb(state.mode)
    val distLabel = stringResource(R.string.history_season_metric_distance)
    val dropLabel = stringResource(
        if (isHumanPowered) R.string.skitour_metric_ascent else R.string.tracking_metric_vertical_drop
    )
    val maxSpeedLabel = stringResource(R.string.tracking_metric_max_speed)
    val showAvgSpeedFourth = state.mode.isContinuousEndurance && state.avgVam.numericText == "0"
    val fourthLabel = stringResource(
        when {
            showAvgSpeedFourth -> R.string.detail_metric_avg_speed
            isHumanPowered -> R.string.skitour_metric_vam
            else -> R.string.history_season_metric_runs
        }
    )

    val distUnit = stringResource(state.cleanSkiDistance.unitResId)
    val dropQty = if (isHumanPowered) state.totalAscent else state.verticalDrop
    val dropUnit = stringResource(dropQty.unitResId)
    val maxSpeedUnit = stringResource(state.maxSpeed.unitResId)
    val avgSpeedUnit = stringResource(state.avgSkiSpeed.unitResId)
    val vamUnit = stringResource(state.avgVam.unitResId)

    val conditionsLine = buildList {
        state.peakTemp?.let { add(it.toUiText().asString()) }
        state.snowConditionLabel?.let { add(it.asString()) }
        state.assignedGearName?.takeIf { it.isNotBlank() }?.let { add(it) }
    }.takeIf { it.isNotEmpty() }?.joinToString("  •  ")

    val dateSlug = remember(state.startTimeEpochMs) {
        runCatching {
            Instant.ofEpochMilli(state.startTimeEpochMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
        }.getOrDefault("session")
    }

    val normalizedCardNote = remember(cardNoteText) {
        SessionNoteRepository.normalizeNote(cardNoteText)
    }

    val currentSpec = remember(
        state.rawTitle,
        state.dateText,
        state.mode,
        modeBadge,
        modeBadgeAccent,
        conditionsLine,
        normalizedCardNote,
        selectedAspect,
        selectedPhotoUri,
        silhouette,
        state.cleanSkiDistance,
        dropQty,
        state.maxSpeed,
        state.avgSkiSpeed,
        state.validRunsNumber,
        state.avgVam,
        isHumanPowered,
        showAvgSpeedFourth
    ) {
        val fourthSlot = when {
            showAvgSpeedFourth -> SkiCardMetricSlot(
                label = fourthLabel,
                valueText = state.avgSkiSpeed.numericText,
                unitText = avgSpeedUnit,
                accentColorArgb = modeBadgeAccent
            )
            isHumanPowered -> SkiCardMetricSlot(
                label = fourthLabel,
                valueText = state.avgVam.numericText,
                unitText = vamUnit,
                accentColorArgb = 0xFF22E58A.toInt()
            )
            else -> SkiCardMetricSlot(
                label = fourthLabel,
                valueText = state.validRunsNumber.toString(),
                unitText = "",
                accentColorArgb = 0xFFFFB300.toInt()
            )
        }

        SkiCardRenderSpec(
            title = state.rawTitle,
            subtitleDate = state.dateText,
            modeBadgeText = modeBadge,
            conditionsLine = conditionsLine,
            dayNote = normalizedCardNote,
            aspectRatio = selectedAspect,
            backgroundPhotoUri = selectedPhotoUri,
            silhouette = silhouette,
            metrics = listOf(
                SkiCardMetricSlot(
                    label = distLabel,
                    valueText = state.cleanSkiDistance.numericText,
                    unitText = distUnit,
                    accentColorArgb = 0xFF00E5FF.toInt()
                ),
                SkiCardMetricSlot(
                    label = dropLabel,
                    valueText = dropQty.numericText,
                    unitText = dropUnit,
                    accentColorArgb = 0xFF22E58A.toInt()
                ),
                SkiCardMetricSlot(
                    label = maxSpeedLabel,
                    valueText = state.maxSpeed.numericText,
                    unitText = maxSpeedUnit,
                    accentColorArgb = 0xFF00E5FF.toInt()
                ),
                fourthSlot
            ),
            fileDateSlug = dateSlug,
            modeBadgeAccentArgb = modeBadgeAccent
        )
    }

    LaunchedEffect(currentSpec) {
        isRendering = true
        previewBitmap = runCatching { onRenderBitmap(currentSpec) }.getOrNull()
        isRendering = false
    }

    val persistAndDismiss = {
        if (normalizedCardNote != state.dayNote) {
            onSaveDayNote?.invoke(normalizedCardNote)
        }
        onDismiss()
    }

    Dialog(
        onDismissRequest = persistAndDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = OledBlack
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PisteLabDimens.ScreenHorizontalPadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.skicard_studio_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    IconButton(onClick = persistAndDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.detail_back_desc),
                            tint = TextPrimary
                        )
                    }
                }

                // Aspect Ratio selector: Story 9:16 | Post 4:5
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val ratios = listOf(
                        SkiCardAspectRatio.STORY_9_16 to R.string.skicard_format_story,
                        SkiCardAspectRatio.POST_4_5 to R.string.skicard_format_post
                    )
                    ratios.forEachIndexed { idx, (ratio, labelRes) ->
                        val selected = selectedAspect == ratio
                        SegmentedButton(
                            selected = selected,
                            onClick = { selectedAspect = ratio },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = ratios.size),
                            icon = {},
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = GlacierCyan,
                                activeContentColor = OnGlacierCyan,
                                inactiveContainerColor = SurfaceCard,
                                inactiveContentColor = TextPrimary,
                                activeBorderColor = GlacierCyan,
                                inactiveBorderColor = BorderSubtle
                            )
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Background selector: Pure OLED Topo vs Custom Slope Photo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isPureOled = selectedPhotoUri == null
                    OutlinedButton(
                        onClick = { selectedPhotoUri = null },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isPureOled) 1.5.dp else 1.dp,
                            color = if (isPureOled) GlacierCyan else BorderSubtle
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = if (isPureOled) GlacierCyan else TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = stringResource(R.string.skicard_bg_pure_oled),
                            color = if (isPureOled) GlacierCyan else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (!isPureOled) 1.5.dp else 1.dp,
                            color = if (!isPureOled) GlacierCyan else BorderSubtle
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = if (!isPureOled) GlacierCyan else GlacierCyan.copy(alpha = 0.8f),
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = stringResource(R.string.skicard_bg_custom_photo),
                            color = if (!isPureOled) GlacierCyan else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }

                // Quick-pick strip of photos already attached to this ski day
                if (state.photoPins.isNotEmpty() && decodePhotoThumbnail != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.skicard_day_photos_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = state.photoPins,
                                key = { it.id },
                                contentType = { "day_photo_thumb" }
                            ) { pin ->
                                SkiCardDayPhotoThumb(
                                    pin = pin,
                                    isSelected = selectedPhotoUri?.toString() == pin.contentUri,
                                    decodeThumbnail = decodePhotoThumbnail,
                                    onClick = { selectedPhotoUri = pin.contentUri.toUri() }
                                )
                            }
                        }
                    }
                }

                // Custom caption / tag input + 1-tap preset chips
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = cardNoteText,
                        onValueChange = { cardNoteText = it.take(SessionNoteRepository.MAX_NOTE_LENGTH) },
                        label = {
                            Text(
                                text = stringResource(R.string.skicard_note_label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.detail_day_note_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        trailingIcon = {
                            if (cardNoteText.isNotEmpty()) {
                                IconButton(onClick = { cardNoteText = "" }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.detail_day_note_clear),
                                        tint = TextSecondary
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DAY_NOTE_PRESET_RES_IDS.forEach { presetRes ->
                            val presetText = stringResource(presetRes)
                            val isSelected = cardNoteText.trim().equals(presetText, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { cardNoteText = if (isSelected) "" else presetText },
                                label = {
                                    Text(
                                        text = presetText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceCard,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = GlacierCyan,
                                    selectedLabelColor = OnGlacierCyan
                                )
                            )
                        }
                    }
                }

                // Live Preview Box
                val ratioFloat = if (selectedAspect == SkiCardAspectRatio.STORY_9_16) {
                    9f / 16f
                } else {
                    4f / 5f
                }

                Box(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .aspectRatio(ratioFloat)
                        .clip(RoundedCornerShape(20.dp))
                        .background(SurfaceCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.skicard_studio_title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isRendering) {
                        CircularProgressIndicator(color = GlacierCyan)
                    }
                }

                Button(
                    onClick = {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            if (normalizedCardNote != state.dayNote) {
                                onSaveDayNote?.invoke(normalizedCardNote)
                            }
                            onShareBitmap(bmp, currentSpec)
                        }
                    },
                    enabled = previewBitmap != null && !isRendering,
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
                        imageVector = Icons.Outlined.IosShare,
                        contentDescription = null
                    )
                    Text(
                        text = stringResource(R.string.skicard_action_share),
                        style = MaterialTheme.typography.labelLarge,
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
private fun SkiCardDayPhotoThumb(
    pin: SessionPhotoPin,
    isSelected: Boolean,
    decodeThumbnail: suspend (String) -> Bitmap?,
    onClick: () -> Unit
) {
    var thumb by remember(pin.contentUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pin.contentUri) {
        thumb = runCatching { decodeThumbnail(pin.contentUri) }.getOrNull()
    }

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(62.dp)
            .clip(shape)
            .background(SurfaceCard)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) GlacierCyan else BorderSubtle,
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val loaded = thumb
        if (loaded != null && !loaded.isRecycled) {
            val img = remember(loaded) { loaded.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
