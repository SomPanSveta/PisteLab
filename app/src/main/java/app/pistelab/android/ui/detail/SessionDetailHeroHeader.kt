package app.pistelab.android.ui.detail

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.HighlightedRunPill
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
import app.pistelab.android.ui.map.SkiMapOverlayLegendPill
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary


@Composable
internal fun EdgeToEdgeHeroMapHeader(
    state: SessionDetailUiState,
    recenterTrigger: Int,
    onNavigateBack: () -> Unit,
    onRecalculateMetrics: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenEditMetadata: () -> Unit = {},
    onOpenDelete: () -> Unit,
    onToggleHideLifts: () -> Unit,
    onCenterRoute: () -> Unit,
    onOpenFullscreen: () -> Unit,
    onClearHighlightedRun: () -> Unit,
    onOpenDayReplay: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isAnalyticsSplitMode = state.selectedTab == DetailSectionTab.ANALYTICS ||
        state.replayCursor != null
    val mapHeight by animateDpAsState(
        targetValue = if (isAnalyticsSplitMode) 244.dp else 302.dp,
        label = "heroMapSplitHeight"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(mapHeight)
            .background(SurfaceCard)
    ) {
        if (state.activeTrackPoints.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (state.isTrackPointsLoading) {
                    CircularProgressIndicator(
                        color = GlacierCyan,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Text(
                        text = stringResource(R.string.map_empty_no_coordinates),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            SkiMapView(
                allPoints = state.activeTrackPoints,
                segments = state.segments,
                referenceMaxSpeedMps = state.rawMaxSpeedMps,
                hideLifts = state.hideLifts,
                highlightedSegmentId = state.highlightedSegmentId,
                highlightedSegmentIds = state.highlightedSegmentIds,
                recenterTrigger = recenterTrigger,
                replayCursor = state.replayCursor,
                annotationPins = state.mapPhotoAnnotations,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Smooth bottom gradient fade into pure #000000 OLED canvas
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(54.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            OledBlack.copy(alpha = 0.72f),
                            OledBlack
                        )
                    )
                )
        )

        // Top-start floating circular Back button (statusBarsPadding)
        FloatingMapCircleButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.detail_back_desc),
            onClick = onNavigateBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
        )

        // Top-end Replay pill + floating circular 3-dot overflow menu (Rename / Delete)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.activeTrackPoints.size >= 2) {
                Surface(
                    onClick = onOpenDayReplay,
                    shape = RoundedCornerShape(20.dp),
                    color = GlacierCyan,
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = OnGlacierCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.replay_action_short),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnGlacierCyan,
                            maxLines = 1
                        )
                    }
                }
            }

            Box {
                FloatingMapCircleButton(
                    icon = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.session_more_options_desc),
                    onClick = { menuExpanded = true }
                )

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = SurfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.session_action_recalculate_metrics)) },
                        enabled = !state.isRecalculatingMetrics && state.activeTrackPoints.size >= 2,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = GlacierCyan
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRecalculateMetrics()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.session_action_rename)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                tint = GlacierCyan
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.session_action_edit_metadata)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Place,
                                contentDescription = null,
                                tint = AlpineGreen
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenEditMetadata()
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
                            onOpenDelete()
                        }
                    )
                }
            }
        }

        // Right-edge vertical column of compact translucent 40.dp circular icon buttons
        if (state.activeTrackPoints.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FloatingMapCircleButton(
                    icon = if (state.hideLifts) {
                        Icons.Outlined.VisibilityOff
                    } else {
                        Icons.Outlined.Visibility
                    },
                    contentDescription = stringResource(R.string.map_action_hide_lifts),
                    isActive = state.hideLifts,
                    onClick = onToggleHideLifts
                )
                MapPitchToggleButton()
                MapBasemapPickerButton()
                FloatingMapCircleButton(
                    icon = Icons.Outlined.CenterFocusStrong,
                    contentDescription = stringResource(R.string.map_action_center_route),
                    onClick = onCenterRoute
                )
                FloatingMapCircleButton(
                    icon = Icons.Outlined.Fullscreen,
                    contentDescription = stringResource(R.string.map_action_fullscreen),
                    onClick = onOpenFullscreen
                )
            }

            // Bottom-start minimalist speed-gradient legend + attribution (ⓘ) + active run focus pill
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if ((state.highlightedSegmentId != null || state.highlightedSegmentIds.isNotEmpty()) &&
                    state.highlightedRunNumber != null
                ) {
                    HighlightedRunPill(
                        runNumber = state.highlightedRunNumber,
                        onClear = onClearHighlightedRun
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SkiMapOverlayLegendPill()
                    MapAttributionButton()
                }
            }
        }
    }
}

