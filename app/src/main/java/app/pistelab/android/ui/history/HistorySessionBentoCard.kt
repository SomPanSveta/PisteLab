package app.pistelab.android.ui.history

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns

@Composable
internal fun HistorySessionBentoCard(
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
    loadMapThumbnail: suspend (HistoryMapViewportSpec, Boolean) -> Bitmap?,
    columns: Int = rememberAdaptiveKpiColumns()
) {
    val telemetryType = LocalTelemetryTypography.current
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
            val baseModifier = if (useMapAligned) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(9.dp)
            }
            Spacer(
                modifier = baseModifier.drawWithCache {
                    val w = size.width
                    val h = size.height
                    val strokePx = 2.3.dp.toPx()
                    val casingPx = 4.6.dp.toPx()
                    val outerDotR = 3.5.dp.toPx()
                    val startInnerR = 2.3.dp.toPx()
                    val endInnerR = 2.1.dp.toPx()
                    val firstPt = activeVertices.firstOrNull()
                    val lastPt = activeVertices.lastOrNull()

                    onDrawBehind {
                        for ((seg, _) in coloredSegments) {
                            drawLine(
                                color = casingColor,
                                start = Offset(seg.start.x * w, seg.start.y * h),
                                end = Offset(seg.end.x * w, seg.end.y * h),
                                strokeWidth = casingPx,
                                cap = StrokeCap.Round
                            )
                        }

                        for ((seg, segColor) in coloredSegments) {
                            drawLine(
                                color = segColor,
                                start = Offset(seg.start.x * w, seg.start.y * h),
                                end = Offset(seg.end.x * w, seg.end.y * h),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }

                        if (firstPt != null) {
                            val startOffset = Offset(firstPt.x * w, firstPt.y * h)
                            drawCircle(
                                color = casingColor,
                                radius = outerDotR,
                                center = startOffset
                            )
                            drawCircle(
                                color = pal.alpineGreen,
                                radius = startInnerR,
                                center = startOffset
                            )
                        }
                        if (lastPt != null) {
                            val endOffset = Offset(lastPt.x * w, lastPt.y * h)
                            drawCircle(
                                color = Color.White,
                                radius = outerDotR,
                                center = endOffset
                            )
                            drawCircle(
                                color = pal.rescueRed,
                                radius = endInnerR,
                                center = endOffset
                            )
                        }
                    }
                }
            )
        }
    }
}

private fun parseRgbHexColor(hex: String): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return Color(0xFF00E5FF)
    val rgb = clean.toLongOrNull(16) ?: return Color(0xFF00E5FF)
    return Color(0xFF000000L or rgb)
}
