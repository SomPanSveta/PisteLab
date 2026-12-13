package app.pistelab.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import app.pistelab.wear.R
import app.pistelab.wear.data.WearCompanionState
import app.pistelab.wear.data.WearControlCommand
import app.pistelab.wear.data.WearLiveTelemetrySnapshot
import app.pistelab.wear.data.WearUnitFormatter
import kotlinx.coroutines.delay

private val WearOledBlack = Color(0xFF000000)
private val WearCardSurface = Color(0xFF111827)
private val WearGlacierCyan = Color(0xFF38BDF8)
private val WearOnCyan = Color(0xFF00141F)
private val WearAlpineGreen = Color(0xFF22C55E)
private val WearOnGreen = Color(0xFF001A0A)
private val WearSignalAmber = Color(0xFFF59E0B)
private val WearOnAmber = Color(0xFF1F1200)
private val WearRescueRed = Color(0xFFEF4444)
private val WearIdleSlate = Color(0xFF64748B)
private val WearTextPrimary = Color(0xFFF8FAFC)
private val WearTextSecondary = Color(0xFF94A3B8)

private val PisteLabWearColors = Colors(
    primary = WearGlacierCyan,
    primaryVariant = WearGlacierCyan,
    secondary = WearAlpineGreen,
    secondaryVariant = WearAlpineGreen,
    background = WearOledBlack,
    surface = WearCardSurface,
    error = WearRescueRed,
    onPrimary = WearOnCyan,
    onSecondary = WearOnGreen,
    onBackground = WearTextPrimary,
    onSurface = WearTextPrimary,
    onSurfaceVariant = WearTextSecondary,
    onError = WearTextPrimary
)

@Composable
fun PisteLabWearApp(
    state: WearCompanionState,
    isHrSensorAvailable: Boolean,
    onSendCommand: (WearControlCommand) -> Unit,
    onToggleWatchHr: (Boolean) -> Unit,
    onRefreshSync: () -> Unit
) {
    MaterialTheme(colors = PisteLabWearColors) {
        val listState = rememberScalingLazyListState()
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(WearOledBlack),
            timeText = { TimeText() },
            vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
            positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
        ) {
            val snapshot = state.snapshot
            if (snapshot == null) {
                WearWaitingView(
                    listState = listState,
                    isPhoneConnected = state.isPhoneConnected,
                    onRefreshSync = onRefreshSync,
                    onStartClick = { onSendCommand(WearControlCommand.START) }
                )
            } else {
                WearLiveTelemetryView(
                    listState = listState,
                    snapshot = snapshot,
                    localWatchHrBpm = state.localWatchHrBpm,
                    isWatchHrEnabled = state.isWatchHrEnabled,
                    isHrSensorAvailable = isHrSensorAvailable,
                    onSendCommand = onSendCommand,
                    onToggleWatchHr = onToggleWatchHr,
                    onRefreshSync = onRefreshSync
                )
            }
        }
    }
}

@Composable
private fun WearLiveTelemetryView(
    listState: androidx.wear.compose.foundation.lazy.ScalingLazyListState,
    snapshot: WearLiveTelemetrySnapshot,
    localWatchHrBpm: Int?,
    isWatchHrEnabled: Boolean,
    isHrSensorAvailable: Boolean,
    onSendCommand: (WearControlCommand) -> Unit,
    onToggleWatchHr: (Boolean) -> Unit,
    onRefreshSync: () -> Unit
) {
    var pendingStopConfirm by remember(snapshot.isRecording, snapshot.isPaused) {
        mutableStateOf(false)
    }

    LaunchedEffect(pendingStopConfirm) {
        if (pendingStopConfirm) {
            delay(STOP_CONFIRM_WINDOW_MS)
            pendingStopConfirm = false
        }
    }

    val isImperial = WearUnitFormatter.isImperial(snapshot.unitSystem)
    val speedUnitLabel = stringResource(if (isImperial) R.string.wear_unit_mph else R.string.wear_unit_kmh)
    val verticalUnitLabel = stringResource(if (isImperial) R.string.wear_unit_ft else R.string.wear_unit_m)

    val liveSpeedValue = WearUnitFormatter.formatLiveSpeedValue(
        speedMs = snapshot.currentSpeedMs,
        unitSystem = snapshot.unitSystem
    )
    val maxSpeedValue = WearUnitFormatter.formatMaxSpeedValue(
        speedMs = snapshot.maxSpeedMs,
        unitSystem = snapshot.unitSystem
    )
    val verticalValue = WearUnitFormatter.formatVerticalValue(
        meters = snapshot.verticalDropM,
        unitSystem = snapshot.unitSystem
    )
    val effectiveHr = snapshot.heartRateBpm ?: localWatchHrBpm
    val hrValueText = effectiveHr?.toString() ?: stringResource(R.string.wear_metric_placeholder)

    val (badgeLabelRes, badgeBgColor, badgeTextColor) = resolveStateBadgeStyle(snapshot)

    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WearOledBlack),
        state = listState,
        contentPadding = PaddingValues(
            top = 28.dp,
            bottom = 36.dp,
            start = 10.dp,
            end = 10.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        autoCentering = AutoCenteringParams(itemIndex = 0)
    ) {
        // 1. Activity State chip + Giant Speed Hero
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeBgColor)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = stringResource(badgeLabelRes),
                        color = badgeTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = liveSpeedValue,
                    color = WearTextPrimary,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.display1.copy(
                        fontFeatureSettings = "tnum"
                    )
                )
                Text(
                    text = speedUnitLabel,
                    color = WearGlacierCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val pisteLabel = snapshot.currentPisteLabel
                if (!pisteLabel.isNullOrBlank()) {
                    Text(
                        text = pisteLabel,
                        color = WearTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .fillMaxWidth()
                    )
                }
            }
        }

        // 2. 2x2 Telemetry Grid: Vertical, Runs, Max Speed, HR BPM
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_vertical),
                        value = "$verticalValue $verticalUnitLabel",
                        accentColor = WearTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_runs),
                        value = snapshot.runsCount.toString(),
                        accentColor = WearGlacierCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_max_speed),
                        value = "$maxSpeedValue $speedUnitLabel",
                        accentColor = WearTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_heart_rate),
                        value = if (effectiveHr != null) {
                            stringResource(R.string.wear_hr_streaming_bpm_format, effectiveHr)
                        } else {
                            hrValueText
                        },
                        accentColor = if (effectiveHr != null) WearRescueRed else WearTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Glove-friendly Primary Action (Start / Pause / Resume)
        item {
            when {
                !snapshot.isRecording -> {
                    Chip(
                        onClick = { onSendCommand(WearControlCommand.START) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(
                            backgroundColor = WearAlpineGreen,
                            contentColor = WearOnGreen
                        ),
                        label = {
                            Text(
                                text = stringResource(R.string.wear_action_start),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    )
                }
                snapshot.isPaused -> {
                    Chip(
                        onClick = { onSendCommand(WearControlCommand.RESUME) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(
                            backgroundColor = WearAlpineGreen,
                            contentColor = WearOnGreen
                        ),
                        label = {
                            Text(
                                text = stringResource(R.string.wear_action_resume),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    )
                }
                else -> {
                    Chip(
                        onClick = { onSendCommand(WearControlCommand.PAUSE) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(
                            backgroundColor = WearSignalAmber,
                            contentColor = WearOnAmber
                        ),
                        label = {
                            Text(
                                text = stringResource(R.string.wear_action_pause),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    )
                }
            }
        }

        // 4. Guarded Stop Control (tap-to-confirm) while recording/paused
        if (snapshot.isRecording) {
            item {
                Chip(
                    onClick = {
                        if (pendingStopConfirm) {
                            pendingStopConfirm = false
                            onSendCommand(WearControlCommand.STOP)
                        } else {
                            pendingStopConfirm = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.chipColors(
                        backgroundColor = if (pendingStopConfirm) WearRescueRed else WearCardSurface,
                        contentColor = if (pendingStopConfirm) WearTextPrimary else WearRescueRed
                    ),
                    label = {
                        Text(
                            text = stringResource(
                                if (pendingStopConfirm) {
                                    R.string.wear_action_stop_confirm
                                } else {
                                    R.string.wear_action_stop
                                }
                            ),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                )
            }
        }

        // 5. Watch Heart Rate Sensor Streaming Toggle
        item {
            ToggleChip(
                checked = isWatchHrEnabled,
                onCheckedChange = onToggleWatchHr,
                enabled = isHrSensorAvailable,
                modifier = Modifier.fillMaxWidth(),
                colors = ToggleChipDefaults.toggleChipColors(
                    checkedStartBackgroundColor = WearCardSurface,
                    checkedEndBackgroundColor = WearCardSurface,
                    uncheckedStartBackgroundColor = WearCardSurface,
                    uncheckedEndBackgroundColor = WearCardSurface
                ),
                label = {
                    Text(
                        text = stringResource(
                            when {
                                !isHrSensorAvailable -> R.string.wear_hr_sensor_unavailable
                                isWatchHrEnabled -> R.string.wear_hr_toggle_on
                                else -> R.string.wear_hr_toggle_off
                            }
                        ),
                        color = WearTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                secondaryLabel = if (isWatchHrEnabled && localWatchHrBpm != null) {
                    {
                        Text(
                            text = stringResource(R.string.wear_hr_streaming_bpm_format, localWatchHrBpm),
                            color = WearRescueRed,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    null
                },
                toggleControl = {
                    Switch(
                        checked = isWatchHrEnabled,
                        enabled = isHrSensorAvailable
                    )
                }
            )
        }

        // 6. Manual Sync button
        item {
            CompactChip(
                onClick = onRefreshSync,
                colors = ChipDefaults.chipColors(
                    backgroundColor = WearCardSurface,
                    contentColor = WearGlacierCyan
                ),
                label = {
                    Text(
                        text = stringResource(R.string.wear_action_sync),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

@Composable
private fun WearWaitingView(
    listState: androidx.wear.compose.foundation.lazy.ScalingLazyListState,
    isPhoneConnected: Boolean,
    onRefreshSync: () -> Unit,
    onStartClick: () -> Unit
) {
    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WearOledBlack),
        state = listState,
        contentPadding = PaddingValues(
            top = 32.dp,
            bottom = 36.dp,
            start = 14.dp,
            end = 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        autoCentering = AutoCenteringParams(itemIndex = 0)
    ) {
        item {
            Text(
                text = stringResource(R.string.wear_app_name),
                color = WearGlacierCyan,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        item {
            Text(
                text = stringResource(R.string.wear_waiting_title),
                color = WearTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        item {
            Text(
                text = stringResource(
                    if (isPhoneConnected) {
                        R.string.wear_phone_connected
                    } else {
                        R.string.wear_phone_disconnected
                    }
                ),
                color = if (isPhoneConnected) WearAlpineGreen else WearSignalAmber,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        item {
            Text(
                text = stringResource(R.string.wear_waiting_subtitle),
                color = WearTextSecondary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        item {
            Chip(
                onClick = onRefreshSync,
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = WearGlacierCyan,
                    contentColor = WearOnCyan
                ),
                label = {
                    Text(
                        text = stringResource(R.string.wear_action_sync),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            )
        }
        if (isPhoneConnected) {
            item {
                Chip(
                    onClick = onStartClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.chipColors(
                        backgroundColor = WearAlpineGreen,
                        contentColor = WearOnGreen
                    ),
                    label = {
                        Text(
                            text = stringResource(R.string.wear_action_start),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun WearMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(WearCardSurface)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = accentColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.title3.copy(
                fontFeatureSettings = "tnum"
            )
        )
        Text(
            text = label,
            color = WearTextSecondary,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun resolveStateBadgeStyle(
    snapshot: WearLiveTelemetrySnapshot
): Triple<Int, Color, Color> = when {
    !snapshot.isRecording -> Triple(R.string.wear_state_ready, WearIdleSlate, WearTextPrimary)
    snapshot.isPaused -> Triple(R.string.wear_state_paused, WearSignalAmber, WearOnAmber)
    snapshot.activityState == WearLiveTelemetrySnapshot.STATE_SKIING ->
        Triple(R.string.wear_state_skiing, WearGlacierCyan, WearOnCyan)
    snapshot.activityState == WearLiveTelemetrySnapshot.STATE_SKINNING ->
        Triple(R.string.wear_state_skinning, WearAlpineGreen, WearOnGreen)
    snapshot.activityState == WearLiveTelemetrySnapshot.STATE_LIFT ->
        Triple(R.string.wear_state_lift, WearSignalAmber, WearOnAmber)
    snapshot.activityState == WearLiveTelemetrySnapshot.STATE_QUEUE ->
        Triple(R.string.wear_state_queue, WearSignalAmber, WearOnAmber)
    else -> Triple(R.string.wear_state_idle, WearIdleSlate, WearTextPrimary)
}

private const val STOP_CONFIRM_WINDOW_MS = 4_000L
