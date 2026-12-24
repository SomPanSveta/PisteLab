package app.pistelab.android.ui.compare

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.engine.GhostAltitudeSample
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import app.pistelab.android.ui.history.HistoryMapViewportSpec
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunCompareScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RunCompareViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when {
        state.isLoading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(OledBlack),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = GlacierCyan)
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .background(OledBlack),
                contentPadding = PaddingValues(
                    start = PisteLabDimens.ScreenHorizontalPadding,
                    end = PisteLabDimens.ScreenHorizontalPadding,
                    top = PisteLabDimens.ScreenVerticalPadding,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
            ) {
                item(key = "top_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.compare_back_desc),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = stringResource(R.string.compare_screen_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                if (!state.hasEnoughRuns) {
                    item(key = "not_enough_runs") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = stringResource(R.string.compare_not_enough_runs),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(PisteLabDimens.CardInnerPadding)
                            )
                        }
                    }
                } else {
                    item(key = "run_a_selector") {
                        RunSelectorCard(
                            badgeText = stringResource(R.string.compare_run_a_badge),
                            accentColor = GlacierCyan,
                            onAccentColor = OnGlacierCyan,
                            selectedOption = state.runA,
                            onClick = { viewModel.onOpenRunPicker(ActiveRunPickerSlot.RUN_A) }
                        )
                    }

                    item(key = "run_b_selector") {
                        RunSelectorCard(
                            badgeText = stringResource(R.string.compare_run_b_badge),
                            accentColor = SignalAmber,
                            onAccentColor = OnSignalAmber,
                            selectedOption = state.runB,
                            onClick = { viewModel.onOpenRunPicker(ActiveRunPickerSlot.RUN_B) }
                        )
                    }

                    if (state.isInsufficientOverlap) {
                        item(key = "insufficient_overlap") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                                colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                                border = BorderStroke(1.dp, SignalAmber)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(PisteLabDimens.CardInnerPadding),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.compare_insufficient_overlap_title
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SignalAmber
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.compare_insufficient_overlap_body
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else if (state.verdict != null) {
                        val verdict = state.verdict!!
                        item(key = "verdict_card") {
                            GhostVerdictSummaryCard(verdict = verdict)
                        }

                        if (verdict.samples.size >= 2) {
                            item(key = "ghost_chart") {
                                GhostElevationOverlayChartCard(
                                    samples = verdict.samples,
                                    measurementSystem = state.measurementSystem
                                )
                            }

                            if (verdict.samples.count { it.hasCoordinates } >= 2) {
                                item(key = "ghost_sector_map") {
                                    GhostSectorMapCard(
                                        samples = verdict.samples,
                                        getCachedMapThumbnail = viewModel::getCachedMapThumbnail,
                                        loadMapThumbnail = viewModel::loadMapThumbnail
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.pickerSlot != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::onDismissRunPicker,
            sheetState = sheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            RunCandidatePickerSheet(
                slot = state.pickerSlot!!,
                options = state.pickerOptions,
                currentlySelectedId = if (state.pickerSlot == ActiveRunPickerSlot.RUN_A) {
                    state.runA?.segmentId
                } else {
                    state.runB?.segmentId
                },
                onSelect = viewModel::onSelectRunOption
            )
        }
    }
}

@Composable
private fun GhostSectorMapCard(
    samples: List<GhostAltitudeSample>,
    getCachedMapThumbnail: (HistoryMapViewportSpec, Boolean) -> Bitmap?,
    loadMapThumbnail: suspend (HistoryMapViewportSpec, Boolean) -> Bitmap?
) {
    val geoSamples = remember(samples) {
        samples.filter { it.hasCoordinates }
    }
    if (geoSamples.size < 2) return

    val viewport = remember(geoSamples) {
        HistoryMapThumbnailMath.computeViewport(
            samples = geoSamples.map {
                SessionSilhouetteSample(
                    latitude = it.latitudeA,
                    longitude = it.longitudeA,
                    speedMps = it.speedAMps
                )
            },
            targetWidthPx = 420,
            targetHeightPx = 240,
            paddingFraction = 0.14f
        )
    } ?: return

    val projected = remember(geoSamples, viewport) {
        HistoryMapThumbnailMath.projectToViewport(
            samples = geoSamples.map {
                SessionSilhouetteSample(
                    latitude = it.latitudeA,
                    longitude = it.longitudeA,
                    speedMps = it.speedAMps
                )
            },
            viewport = viewport
        )
    }

    val pal = LocalPisteLabPalette.current
    val useDarkMapTiles = false
    val viewportKey = remember(viewport) { viewport.cacheKey(useDarkMapTiles) }
    var mapBitmap by remember(viewportKey) {
        mutableStateOf(getCachedMapThumbnail(viewport, useDarkMapTiles))
    }
    LaunchedEffect(viewportKey) {
        if (mapBitmap == null) {
            mapBitmap = loadMapThumbnail(viewport, useDarkMapTiles)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PisteLabDimens.CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.compare_sector_map_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectorLegendDot(
                        color = AlpineGreen,
                        label = stringResource(R.string.compare_chart_legend_faster)
                    )
                    SectorLegendDot(
                        color = RescueRed,
                        label = stringResource(R.string.compare_chart_legend_slower)
                    )
                }
            }

            val shape = RoundedCornerShape(14.dp)
            val placeholderBg = Color(0xFFE8EFF6)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(shape)
                    .background(placeholderBg)
                    .border(1.dp, BorderSubtle, shape)
            ) {
                val loadedBitmap = mapBitmap
                if (loadedBitmap != null && !loadedBitmap.isRecycled) {
                    val img = remember(loadedBitmap) { loadedBitmap.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val casingColor = Color(0xE0070B12)
                    val casingWidth = 6.5.dp.toPx()
                    val strokeWidth = 3.8.dp.toPx()

                    // Dark casing pass
                    for (i in 0 until projected.lastIndex) {
                        val a = projected[i]
                        val b = projected[i + 1]
                        drawLine(
                            color = casingColor,
                            start = Offset(a.x * w, a.y * h),
                            end = Offset(b.x * w, b.y * h),
                            strokeWidth = casingWidth,
                            cap = StrokeCap.Round
                        )
                    }

                    // Sector-colored advantage pass (green = A faster, red = A slower, slate = even)
                    for (i in 0 until projected.lastIndex) {
                        val a = projected[i]
                        val b = projected[i + 1]
                        val deltaV = ((geoSamples[i].speedAMps - geoSamples[i].speedBMps) +
                            (geoSamples[i + 1].speedAMps - geoSamples[i + 1].speedBMps)) * 0.5f
                        val sectorColor = when {
                            deltaV >= 0.45f -> pal.alpineGreen
                            deltaV <= -0.45f -> pal.rescueRed
                            else -> pal.idleSlate
                        }
                        drawLine(
                            color = sectorColor,
                            start = Offset(a.x * w, a.y * h),
                            end = Offset(b.x * w, b.y * h),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round
                        )
                    }

                    val start = projected.first()
                    val end = projected.last()
                    drawCircle(color = casingColor, radius = 5.5.dp.toPx(), center = Offset(start.x * w, start.y * h))
                    drawCircle(color = pal.alpineGreen, radius = 3.6.dp.toPx(), center = Offset(start.x * w, start.y * h))
                    drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(end.x * w, end.y * h))
                    drawCircle(color = pal.rescueRed, radius = 3.4.dp.toPx(), center = Offset(end.x * w, end.y * h))
                }
            }
        }
    }
}

@Composable
private fun SectorLegendDot(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun RunSelectorCard(
    badgeText: String,
    accentColor: Color,
    onAccentColor: Color,
    selectedOption: CompareRunOptionUi?,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, accentColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight)
                .padding(PisteLabDimens.CardInnerPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accentColor
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = onAccentColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }

                    if (selectedOption?.tierBadge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = selectedOption.tierBadge.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (selectedOption != null) {
                    Text(
                        text = selectedOption.title.asString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.compare_run_card_subtitle,
                            selectedOption.sessionDateAndNameText,
                            selectedOption.distance.toUiText().asString(),
                            selectedOption.verticalDrop.toUiText().asString(),
                            selectedOption.maxSpeed.toUiText().asString()
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = stringResource(R.string.compare_select_run_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.Outlined.SwapVert,
                contentDescription = null,
                tint = accentColor
            )
        }
    }
}

@Composable
private fun GhostVerdictSummaryCard(verdict: GhostVerdictUi) {
    val verdictAccent = when (verdict.isRunAFaster) {
        true -> AlpineGreen
        false -> RescueRed
        null -> GlacierCyan
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, verdictAccent)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PisteLabDimens.CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.compare_verdict_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = verdict.verdictHeadline.asString(),
                style = MaterialTheme.typography.headlineSmall,
                color = verdictAccent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = stringResource(
                    R.string.compare_shared_drop_format,
                    verdict.sharedDrop.toUiText().asString(),
                    verdict.topAltitude.toUiText().asString(),
                    verdict.bottomAltitude.toUiText().asString()
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (verdict.speedEdgeAText != null || verdict.speedEdgeBText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (verdict.speedEdgeAText != null) {
                        Text(
                            text = verdict.speedEdgeAText.asString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = AlpineGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (verdict.speedEdgeBText != null) {
                        Text(
                            text = verdict.speedEdgeBText.asString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GhostElevationOverlayChartCard(
    samples: List<GhostAltitudeSample>,
    measurementSystem: MeasurementSystem
) {
    var scrubIndex by remember(samples) { mutableStateOf<Int?>(null) }
    val activeSample = scrubIndex?.let { idx -> samples.getOrNull(idx.coerceIn(0, samples.lastIndex)) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PisteLabDimens.CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.compare_chart_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Legend row on pure OLED surface
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendSwatch(color = GlacierCyan, label = stringResource(R.string.compare_run_a_badge))
                LegendSwatch(color = SignalAmber, label = stringResource(R.string.compare_run_b_badge))
                LegendSwatch(
                    color = AlpineGreen,
                    label = stringResource(R.string.compare_chart_legend_faster)
                )
                LegendSwatch(
                    color = RescueRed,
                    label = stringResource(R.string.compare_chart_legend_slower)
                )
            }

            if (activeSample != null) {
                val altStr = UnitFormatter.formatAltitude(
                    activeSample.altitudeMeters,
                    measurementSystem
                ).toUiText().asString()
                val spdAStr = UnitFormatter.formatDetailSpeed(
                    activeSample.speedAMps,
                    measurementSystem
                ).toUiText().asString()
                val spdBStr = UnitFormatter.formatDetailSpeed(
                    activeSample.speedBMps,
                    measurementSystem
                ).toUiText().asString()
                val signedDeltaStr = UnitFormatter.formatSignedDecimal(
                    activeSample.deltaTimeSec,
                    fractionDigits = 1
                )

                val readoutColor = when {
                    activeSample.deltaTimeSec < -0.05 -> AlpineGreen
                    activeSample.deltaTimeSec > 0.05 -> RescueRed
                    else -> GlacierCyan
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = OledBlack,
                    border = BorderStroke(1.dp, readoutColor)
                ) {
                    Text(
                        text = stringResource(
                            R.string.compare_chart_scrub_readout,
                            altStr,
                            spdAStr,
                            spdBStr,
                            signedDeltaStr
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = readoutColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.compare_chart_scrub_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OledBlack)
                    .pointerInput(samples) {
                        detectTapGestures { offset ->
                            if (size.width > 0 && samples.isNotEmpty()) {
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                scrubIndex = (frac * samples.lastIndex).roundToInt()
                            }
                        }
                    }
                    .pointerInput(samples) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                if (size.width > 0 && samples.isNotEmpty()) {
                                    val frac = (change.position.x / size.width.toFloat())
                                        .coerceIn(0f, 1f)
                                    scrubIndex = (frac * samples.lastIndex).roundToInt()
                                }
                            }
                        )
                    }
            ) {
                val scrubIndexState = rememberUpdatedState(scrubIndex)
                GhostComparisonChartCanvas(
                    samples = samples,
                    scrubIndexState = scrubIndexState
                )
            }

            // Elevation X-axis start (topAlt) -> end (bottomAlt) labels
            val topAltLabel = UnitFormatter.formatAltitude(
                samples.first().altitudeMeters,
                measurementSystem
            ).toUiText().asString()
            val bottomAltLabel = UnitFormatter.formatAltitude(
                samples.last().altitudeMeters,
                measurementSystem
            ).toUiText().asString()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = topAltLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = bottomAltLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun GhostComparisonChartCanvas(
    samples: List<GhostAltitudeSample>,
    scrubIndexState: State<Int?>
) {
    val pal = LocalPisteLabPalette.current
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .drawWithCache {
                if (samples.size < 2 || size.width <= 2f || size.height <= 2f) {
                    return@drawWithCache onDrawBehind {}
                }

                val w = size.width
                val h = size.height
                val lastIdxFloat = samples.lastIndex.toFloat()
                val maxSpeed = samples.maxOf { kotlin.math.max(it.speedAMps, it.speedBMps) }
                    .coerceAtLeast(1.0f) * 1.08f

                fun xAt(index: Int): Float = (index.toFloat() / lastIdxFloat) * w
                fun yForSpeed(mps: Float): Float = h - ((mps / maxSpeed).coerceIn(0f, 1f) * h)

                val fasterFillPath = Path()
                val slowerFillPath = Path()
                var hasFasterQuads = false
                var hasSlowerQuads = false

                for (i in 0 until samples.lastIndex) {
                    val s0 = samples[i]
                    val s1 = samples[i + 1]
                    val x0 = xAt(i)
                    val x1 = xAt(i + 1)
                    val yA0 = yForSpeed(s0.speedAMps)
                    val yA1 = yForSpeed(s1.speedAMps)
                    val yB0 = yForSpeed(s0.speedBMps)
                    val yB1 = yForSpeed(s1.speedBMps)

                    val avgDiff = ((s0.speedAMps - s0.speedBMps) + (s1.speedAMps - s1.speedBMps)) * 0.5f
                    val targetPath = if (avgDiff >= 0f) {
                        hasFasterQuads = true
                        fasterFillPath
                    } else {
                        hasSlowerQuads = true
                        slowerFillPath
                    }
                    targetPath.moveTo(x0, yA0)
                    targetPath.lineTo(x1, yA1)
                    targetPath.lineTo(x1, yB1)
                    targetPath.lineTo(x0, yB0)
                    targetPath.close()
                }

                val pathB = Path()
                val pathA = Path()
                samples.forEachIndexed { idx, sample ->
                    val x = xAt(idx)
                    val yA = yForSpeed(sample.speedAMps)
                    val yB = yForSpeed(sample.speedBMps)
                    if (idx == 0) {
                        pathA.moveTo(x, yA)
                        pathB.moveTo(x, yB)
                    } else {
                        pathA.lineTo(x, yA)
                        pathB.lineTo(x, yB)
                    }
                }

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                val gridStroke = 1.dp.toPx()
                val scrubStroke = 1.2.dp.toPx()
                val strokeB = Stroke(
                    width = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val strokeA = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val radiusB = 4.5.dp.toPx()
                val radiusA = 5.dp.toPx()
                val fasterColor = pal.alpineGreen.copy(alpha = 0.24f)
                val slowerColor = pal.rescueRed.copy(alpha = 0.24f)

                onDrawBehind {
                    for (gridRow in 1..3) {
                        val y = h * (gridRow / 4f)
                        drawLine(
                            color = pal.borderSubtle,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = gridStroke,
                            pathEffect = dashEffect
                        )
                    }

                    if (hasFasterQuads) {
                        drawPath(path = fasterFillPath, color = fasterColor)
                    }
                    if (hasSlowerQuads) {
                        drawPath(path = slowerFillPath, color = slowerColor)
                    }

                    drawPath(path = pathB, color = pal.signalAmber, style = strokeB)
                    drawPath(path = pathA, color = pal.glacierCyan, style = strokeA)

                    scrubIndexState.value?.let { selIdx ->
                        val clamped = selIdx.coerceIn(0, samples.lastIndex)
                        val selX = (clamped.toFloat() / lastIdxFloat) * w
                        val selSample = samples[clamped]
                        val selYA = h - ((selSample.speedAMps / maxSpeed).coerceIn(0f, 1f) * h)
                        val selYB = h - ((selSample.speedBMps / maxSpeed).coerceIn(0f, 1f) * h)

                        drawLine(
                            color = pal.textPrimary.copy(alpha = 0.65f),
                            start = Offset(selX, 0f),
                            end = Offset(selX, h),
                            strokeWidth = scrubStroke
                        )
                        drawCircle(
                            color = pal.signalAmber,
                            radius = radiusB,
                            center = Offset(selX, selYB)
                        )
                        drawCircle(
                            color = pal.glacierCyan,
                            radius = radiusA,
                            center = Offset(selX, selYA)
                        )
                    }
                }
            }
    )
}

@Composable
private fun LegendSwatch(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RunCandidatePickerSheet(
    slot: ActiveRunPickerSlot,
    options: List<CompareRunOptionUi>,
    currentlySelectedId: String?,
    onSelect: (String) -> Unit
) {
    val sheetTitle = stringResource(
        if (slot == ActiveRunPickerSlot.RUN_A) {
            R.string.compare_picker_title_a
        } else {
            R.string.compare_picker_title_b
        }
    )
    val accent = if (slot == ActiveRunPickerSlot.RUN_A) GlacierCyan else SignalAmber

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
            text = sheetTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items = options, key = { it.segmentId }) { opt ->
                val isSelected = opt.segmentId == currentlySelectedId
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(opt.segmentId) },
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else BorderSubtle
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = opt.title.asString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (opt.tierBadge != null) {
                                Text(
                                    text = opt.tierBadge.asString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    maxLines = 1,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(
                                R.string.compare_run_card_subtitle,
                                opt.sessionDateAndNameText,
                                opt.distance.toUiText().asString(),
                                opt.verticalDrop.toUiText().asString(),
                                opt.maxSpeed.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
