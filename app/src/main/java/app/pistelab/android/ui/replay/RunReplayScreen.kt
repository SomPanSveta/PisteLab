package app.pistelab.android.ui.replay

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
fun RunReplayScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RunReplayViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is RunReplayEvent.LaunchVideoShare -> {
                    val intent = event.chooserIntent.apply {
                        if (context !is Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    runCatching { context.startActivity(intent) }
                }

                is RunReplayEvent.ShowSnackbar -> {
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
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = GlacierCyan)
                }
            }

            state.isNotFound || state.timeline == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(PisteLabDimens.ScreenHorizontalPadding),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.replay_not_available),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(onClick = onNavigateBack) {
                        Text(text = stringResource(R.string.detail_back_desc))
                    }
                }
            }

            else -> {
                val timeline = state.timeline!!

                // 1. Full-screen live MapLibre 2D/3D flyover map
                RunReplayMapView(
                    timeline = timeline,
                    frame = state.currentFrame,
                    is3dFlyover = state.is3dFlyover,
                    isFollowingCamera = state.isFollowingCamera,
                    onUserMapGesture = viewModel::onUserMapGesture,
                    modifier = Modifier.fillMaxSize()
                )

                // Top & bottom OLED-friendly gradient scrims over the map for clean HUD contrast
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(112.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.78f),
                                    Color.Black.copy(alpha = 0.32f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.78f),
                                    Color.Black.copy(alpha = 0.96f)
                                )
                            )
                        )
                )

                // Floating map HUD uses high-contrast OLED dark glass palette over the map
                ForceDarkPalette {
                    // 2. Top floating bar: Back | Title & State Pill | Export 9:16 Video
                    ReplayTopOverlayBar(
                        state = state,
                        onNavigateBack = onNavigateBack,
                        onExportVideoClick = viewModel::onExportVideoClick,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )

                    // 3. Right-edge floating map controls: 2D/3D Flyover, Basemap, Follow Camera
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ReplayFlyoverModeButton(
                            is3dFlyover = state.is3dFlyover,
                            onClick = viewModel::onToggle3dFlyover
                        )
                        MapBasemapPickerButton()
                        FloatingMapCircleButton(
                            icon = if (state.isFollowingCamera) {
                                Icons.Outlined.GpsFixed
                            } else {
                                Icons.Outlined.GpsNotFixed
                            },
                            contentDescription = stringResource(R.string.replay_action_follow_camera),
                            isActive = state.isFollowingCamera,
                            onClick = viewModel::onToggleCameraFollow
                        )
                    }

                    // 4. Bottom OLED Telemetry & Playback Transport HUD
                    ReplayBottomHudOverlay(
                        state = state,
                        onTogglePlayPause = viewModel::onTogglePlayPause,
                        onRestartClick = viewModel::onRestartClick,
                        onCycleSpeed = viewModel::onCyclePlaybackSpeed,
                        onScrubStarted = viewModel::onScrubStarted,
                        onScrubChanged = viewModel::onScrubChanged,
                        onScrubFinished = viewModel::onScrubFinished,
                        onExportVideoClick = viewModel::onExportVideoClick,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = SurfaceElevated,
                contentColor = TextPrimary,
                actionColor = GlacierCyan
            )
        }
    }

    if (state.isExportingVideo) {
        ReplayVideoExportProgressDialog(
            progressPercent = state.exportProgressPercent,
            onCancel = viewModel::onCancelVideoExport
        )
    }

    val exportError = state.exportErrorMessage
    if (exportError != null) {
        AlertDialog(
            onDismissRequest = viewModel::onDismissExportError,
            containerColor = SurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                Text(
                    text = stringResource(R.string.replay_export_dialog_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(text = exportError.asString())
            },
            confirmButton = {
                TextButton(onClick = viewModel::onDismissExportError) {
                    Text(
                        text = stringResource(R.string.replay_action_close),
                        color = GlacierCyan
                    )
                }
            }
        )
    }
}

@Composable
private fun ReplayTopOverlayBar(
    state: RunReplayUiState,
    onNavigateBack: () -> Unit,
    onExportVideoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val modeAccent = SkiModeUiMapper.accentColorFor(state.mode)
    val stateAccent = when (state.activityState) {
        ActivityState.SKIING -> modeAccent
        ActivityState.SKINNING -> AlpineGreen
        ActivityState.LIFT -> SignalAmber
        ActivityState.QUEUE -> QueueViolet
        ActivityState.IDLE,
        ActivityState.UNKNOWN -> TextSecondary
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FloatingMapCircleButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.detail_back_desc),
            onClick = onNavigateBack
        )

        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            color = OledBlack.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.14f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = state.title.asString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = modeAccent.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, modeAccent.copy(alpha = 0.75f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = SkiModeUiMapper.iconFor(state.mode),
                                contentDescription = null,
                                tint = modeAccent,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = stringResource(SkiModeUiMapper.labelResId(state.mode)),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = modeAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = stateAccent.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, stateAccent.copy(alpha = 0.75f))
                    ) {
                        Text(
                            text = state.stateBadgeText.asString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = stateAccent,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    state.subtitle?.let { sub ->
                        Text(
                            text = sub.asString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Surface(
            onClick = onExportVideoClick,
            enabled = !state.isExportingVideo,
            shape = RoundedCornerShape(16.dp),
            color = GlacierCyan,
            border = BorderStroke(1.dp, GlacierCyan)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = OnGlacierCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.replay_action_export_mp4_short),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = OnGlacierCyan,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ReplayFlyoverModeButton(
    is3dFlyover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val a11y = stringResource(R.string.replay_action_toggle_3d_flyover)
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(PisteLabDimens.MapFloatingButtonSize)
            .semantics { contentDescription = a11y },
        shape = CircleShape,
        color = if (is3dFlyover) GlacierCyan else OledBlack.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 1.dp,
            color = if (is3dFlyover) GlacierCyan else TextPrimary.copy(alpha = 0.2f)
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(
                    if (is3dFlyover) R.string.map_pitch_3d_label else R.string.map_pitch_2d_label
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (is3dFlyover) OnGlacierCyan else TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ReplayBottomHudOverlay(
    state: RunReplayUiState,
    onTogglePlayPause: () -> Unit,
    onRestartClick: () -> Unit,
    onCycleSpeed: () -> Unit,
    onScrubStarted: () -> Unit,
    onScrubChanged: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onExportVideoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = OledBlack.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Telemetry Metrics Row (Speed | Altitude | Vertical Drop + optional Lateral G / HR)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                ReplayHudMetricColumn(
                    label = stringResource(R.string.replay_hud_speed),
                    value = state.speedFormatted.numericText,
                    unit = stringResource(state.speedFormatted.unitResId),
                    valueColor = GlacierCyan,
                    isHero = true,
                    modifier = Modifier.weight(1.25f)
                )
                ReplayHudMetricColumn(
                    label = stringResource(R.string.tracking_metric_altitude),
                    value = state.altitudeFormatted.numericText,
                    unit = stringResource(state.altitudeFormatted.unitResId),
                    valueColor = TextPrimary,
                    isHero = false,
                    modifier = Modifier.weight(1f)
                )
                ReplayHudMetricColumn(
                    label = stringResource(R.string.tracking_metric_vertical_drop),
                    value = "-${state.verticalDropFormatted.numericText}",
                    unit = stringResource(state.verticalDropFormatted.unitResId),
                    valueColor = AlpineGreen,
                    isHero = false,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.lateralGFormatted != null || state.heartRateBpm != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.lateralGFormatted != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.replay_hud_lateral_g_value,
                                    state.lateralGFormatted
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = SignalAmber,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (state.heartRateBpm != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Favorite,
                                    contentDescription = null,
                                    tint = RescueRed,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(
                                        R.string.tracking_hr_bpm_format,
                                        state.heartRateBpm
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = state.distanceFormatted.toUiText().asString(),
                        style = telemetryType.kpiLabel,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }

            // Seek timeline slider + elapsed / total duration
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Slider(
                    value = state.progress,
                    onValueChange = { nextValue ->
                        if (state.isPlaying) {
                            onScrubStarted()
                        }
                        onScrubChanged(nextValue)
                    },
                    onValueChangeFinished = onScrubFinished,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = GlacierCyan,
                        activeTrackColor = GlacierCyan,
                        inactiveTrackColor = BorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.elapsedDurationText.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = state.totalDurationText.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }

            // Transport controls row (glove-friendly sizes)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onRestartClick,
                    shape = CircleShape,
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = stringResource(R.string.replay_action_restart),
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Button(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(
                            if (state.isPlaying) R.string.replay_action_pause else R.string.replay_action_play
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                // Speed selector chip (cycles 1x / 2x / 4x / 8x / 16x)
                Surface(
                    onClick = onCycleSpeed,
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.7f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.playbackSpeed.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GlacierCyan,
                            maxLines = 1
                        )
                    }
                }

                // Secondary quick video export icon button
                Surface(
                    onClick = onExportVideoClick,
                    enabled = !state.isExportingVideo,
                    shape = CircleShape,
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Movie,
                            contentDescription = stringResource(R.string.replay_action_export_mp4),
                            tint = GlacierCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplayHudMetricColumn(
    label: String,
    value: String,
    unit: String,
    valueColor: Color,
    isHero: Boolean,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                style = if (isHero) telemetryType.heroKpiValue else telemetryType.secondaryKpiValue,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
    }
}

@Composable
private fun ReplayVideoExportProgressDialog(
    progressPercent: Int,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Movie,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.replay_export_dialog_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = stringResource(R.string.replay_export_progress_format, progressPercent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                LinearProgressIndicator(
                    progress = { (progressPercent / 100f).coerceIn(0f, 1f) },
                    color = GlacierCyan,
                    trackColor = SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onCancel) {
                        Text(
                            text = stringResource(R.string.dialog_action_cancel),
                            color = RescueRed
                        )
                    }
                }
            }
        }
    }
}
