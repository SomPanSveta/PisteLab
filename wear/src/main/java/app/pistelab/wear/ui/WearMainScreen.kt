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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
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
import app.pistelab.wear.data.WearGpsQuality
import app.pistelab.wear.data.WearLiveTelemetrySnapshot
import app.pistelab.wear.data.WearStandaloneLiveState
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
    locationPermissionDenied: Boolean,
    onStartStandalone: () -> Unit,
    onPauseStandalone: () -> Unit,
    onResumeStandalone: () -> Unit,
    onStopStandalone: () -> Unit,
    onCycleSkiMode: () -> Unit,
    onSyncPendingStandalone: () -> Unit,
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
            val phoneSnapshot = state.snapshot
            when {
                state.standalone.isActive -> {
                    WearStandaloneLiveHudView(
                        listState = listState,
                        standalone = state.standalone,
                        unitSystem = state.unitSystem,
                        isWatchHrEnabled = state.isWatchHrEnabled,
                        isHrSensorAvailable = isHrSensorAvailable,
                        onPauseClick = onPauseStandalone,
                        onResumeClick = onResumeStandalone,
                        onStopClick = onStopStandalone,
                        onToggleWatchHr = onToggleWatchHr
                    )
                }
                phoneSnapshot != null && phoneSnapshot.isRecording -> {
                    WearCompanionLiveTelemetryView(
                        listState = listState,
                        snapshot = phoneSnapshot,
                        localWatchHrBpm = state.localWatchHrBpm,
                        isWatchHrEnabled = state.isWatchHrEnabled,
                        isHrSensorAvailable = isHrSensorAvailable,
                        onSendCommand = onSendCommand,
                        onToggleWatchHr = onToggleWatchHr,
                        onRefreshSync = onRefreshSync
                    )
                }
                else -> {
                    WearIdleLaunchView(
                        listState = listState,
                        state = state,
                        isHrSensorAvailable = isHrSensorAvailable,
                        locationPermissionDenied = locationPermissionDenied,
                        onStartStandalone = onStartStandalone,
                        onCycleSkiMode = onCycleSkiMode,
                        onSyncPendingStandalone = onSyncPendingStandalone,
                        onStartOnPhone = { onSendCommand(WearControlCommand.START) },
                        onToggleWatchHr = onToggleWatchHr,
                        onRefreshSync = onRefreshSync
                    )
                }
            }
        }
    }
}

@Composable
private fun WearStandaloneLiveHudView(
    listState: ScalingLazyListState,
    standalone: WearStandaloneLiveState,
    unitSystem: String,
    isWatchHrEnabled: Boolean,
    isHrSensorAvailable: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit,
    onToggleWatchHr: (Boolean) -> Unit
) {
    var pendingStopConfirm by remember(standalone.isActive, standalone.isPaused) {
        mutableStateOf(false)
    }

    LaunchedEffect(pendingStopConfirm) {
        if (pendingStopConfirm) {
            delay(STOP_CONFIRM_WINDOW_MS)
            pendingStopConfirm = false
        }
    }

    val isImperial = WearUnitFormatter.isImperial(unitSystem)
    val speedUnitLabel = stringResource(if (isImperial) R.string.wear_unit_mph else R.string.wear_unit_kmh)
    val verticalUnitLabel = stringResource(if (isImperial) R.string.wear_unit_ft else R.string.wear_unit_m)

    val liveSpeedValue = WearUnitFormatter.formatLiveSpeedValue(
        speedMs = standalone.currentSpeedMs,
        unitSystem = unitSystem
    )
    val maxSpeedValue = WearUnitFormatter.formatMaxSpeedValue(
        speedMs = standalone.maxSpeedMs,
        unitSystem = unitSystem
    )
    val verticalValue = WearUnitFormatter.formatVerticalValue(
        meters = standalone.verticalDropM,
        unitSystem = unitSystem
    )
    val elapsedText = WearUnitFormatter.formatElapsedDuration(standalone.elapsedActiveMs)
    val hrBpm = standalone.heartRateBpm

    val (gpsLabelRes, gpsBgColor, gpsTextColor) = resolveGpsBadgeStyle(
        quality = standalone.gpsQuality,
        isPaused = standalone.isPaused
    )
    val disciplineLabel = stringResource(resolveSkiModeLabelRes(standalone.skiMode))

    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WearOledBlack),
        state = listState,
        contentPadding = PaddingValues(
            top = 26.dp,
            bottom = 36.dp,
            start = 10.dp,
            end = 10.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        autoCentering = AutoCenteringParams(itemIndex = 0)
    ) {
        // 1. GPS Lock Badge + Discipline Label + Giant Speed Hero + Elapsed Time
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = stringResource(gpsLabelRes),
                        backgroundColor = gpsBgColor,
                        textColor = gpsTextColor
                    )
                    StatusPill(
                        text = disciplineLabel,
                        backgroundColor = WearCardSurface,
                        textColor = WearGlacierCyan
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

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = speedUnitLabel,
                        color = WearGlacierCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = elapsedText,
                        color = WearTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.caption1.copy(
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }

        // 2. 2x2 Telemetry Grid: Vertical / Runs / Max / HR
        item {
            WearTelemetryGrid(
                verticalText = "$verticalValue $verticalUnitLabel",
                runsText = standalone.runsCount.toString(),
                maxSpeedText = "$maxSpeedValue $speedUnitLabel",
                heartRateBpm = hrBpm
            )
        }

        // 3. Glove-friendly Pause / Resume control
        item {
            if (standalone.isPaused) {
                Chip(
                    onClick = onResumeClick,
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
            } else {
                Chip(
                    onClick = onPauseClick,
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

        // 4. Tap-to-confirm Stop & Save
        item {
            Chip(
                onClick = {
                    if (pendingStopConfirm) {
                        pendingStopConfirm = false
                        onStopClick()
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
                                R.string.wear_action_stop_save_confirm
                            } else {
                                R.string.wear_action_stop_and_save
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

        // 5. Watch Heart-Rate sensor toggle
        item {
            WearHeartRateToggleChip(
                isWatchHrEnabled = isWatchHrEnabled,
                isHrSensorAvailable = isHrSensorAvailable,
                currentBpm = hrBpm,
                onToggleWatchHr = onToggleWatchHr
            )
        }
    }
}

@Composable
private fun WearCompanionLiveTelemetryView(
    listState: ScalingLazyListState,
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
        val alertText = snapshot.safetyAlertText?.trim()?.takeIf { it.isNotEmpty() }
        if (alertText != null) {
            item {
                val cardBg = if (snapshot.safetyAlertCritical) WearRescueRed else WearSignalAmber
                val cardFg = if (snapshot.safetyAlertCritical) WearTextPrimary else WearOnAmber
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = alertText,
                        color = cardFg,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = stringResource(badgeLabelRes),
                        backgroundColor = badgeBgColor,
                        textColor = badgeTextColor
                    )
                    StatusPill(
                        text = stringResource(resolveSkiModeLabelRes(snapshot.skiMode)),
                        backgroundColor = WearCardSurface,
                        textColor = WearGlacierCyan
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

        item {
            WearTelemetryGrid(
                verticalText = "$verticalValue $verticalUnitLabel",
                runsText = snapshot.runsCount.toString(),
                maxSpeedText = "$maxSpeedValue $speedUnitLabel",
                heartRateBpm = effectiveHr
            )
        }

        item {
            if (snapshot.isPaused) {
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
            } else {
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

        item {
            WearHeartRateToggleChip(
                isWatchHrEnabled = isWatchHrEnabled,
                isHrSensorAvailable = isHrSensorAvailable,
                currentBpm = localWatchHrBpm,
                onToggleWatchHr = onToggleWatchHr
            )
        }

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
private fun WearIdleLaunchView(
    listState: ScalingLazyListState,
    state: WearCompanionState,
    isHrSensorAvailable: Boolean,
    locationPermissionDenied: Boolean,
    onStartStandalone: () -> Unit,
    onCycleSkiMode: () -> Unit,
    onSyncPendingStandalone: () -> Unit,
    onStartOnPhone: () -> Unit,
    onToggleWatchHr: (Boolean) -> Unit,
    onRefreshSync: () -> Unit
) {
    val disciplineLabel = stringResource(resolveSkiModeLabelRes(state.selectedSkiMode))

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
        // 1. Header & Connection Status
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.wear_app_name),
                    color = WearGlacierCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        if (state.isPhoneConnected) {
                            R.string.wear_phone_connected
                        } else {
                            R.string.wear_phone_disconnected
                        }
                    ),
                    color = if (state.isPhoneConnected) WearAlpineGreen else WearGlacierCyan,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Pending offline standalone sessions sync banner + manual Sync Now action
        if (state.pendingSyncCount > 0) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = pluralStringResource(
                            R.plurals.wear_pending_sync_count,
                            state.pendingSyncCount,
                            state.pendingSyncCount
                        ),
                        backgroundColor = WearSignalAmber,
                        textColor = WearOnAmber
                    )
                    Chip(
                        onClick = onSyncPendingStandalone,
                        enabled = !state.isSyncingPending,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(
                            backgroundColor = WearCardSurface,
                            contentColor = WearSignalAmber
                        ),
                        label = {
                            Text(
                                text = stringResource(
                                    if (state.isSyncingPending) {
                                        R.string.wear_syncing_pending
                                    } else {
                                        R.string.wear_action_sync_now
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
        }

        // 3. Compact discipline cycle chip
        item {
            CompactChip(
                onClick = onCycleSkiMode,
                colors = ChipDefaults.chipColors(
                    backgroundColor = WearCardSurface,
                    contentColor = WearGlacierCyan
                ),
                label = {
                    Text(
                        text = stringResource(R.string.wear_mode_cycle_label, disciplineLabel),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }

        // 4. Primary Action: Record on Watch (works 100% phone-free)
        item {
            Chip(
                onClick = onStartStandalone,
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = WearAlpineGreen,
                    contentColor = WearOnGreen
                ),
                label = {
                    Text(
                        text = stringResource(R.string.wear_action_record_on_watch),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            )
        }

        if (locationPermissionDenied) {
            item {
                Text(
                    text = stringResource(R.string.wear_location_permission_needed),
                    color = WearRescueRed,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 5. Secondary Action: Start on Phone (when paired phone is connected)
        if (state.isPhoneConnected) {
            item {
                Chip(
                    onClick = onStartOnPhone,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.chipColors(
                        backgroundColor = WearGlacierCyan,
                        contentColor = WearOnCyan
                    ),
                    label = {
                        Text(
                            text = stringResource(R.string.wear_action_start_on_phone),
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

        // 6. Optional Watch HR toggle
        item {
            WearHeartRateToggleChip(
                isWatchHrEnabled = state.isWatchHrEnabled,
                isHrSensorAvailable = isHrSensorAvailable,
                currentBpm = state.localWatchHrBpm,
                onToggleWatchHr = onToggleWatchHr
            )
        }

        // 7. Last synced ski day summary (if available)
        val lastSnapshot = state.snapshot
        if (lastSnapshot != null && (lastSnapshot.verticalDropM > 0.0 || lastSnapshot.runsCount > 0)) {
            item {
                val unitSystem = lastSnapshot.unitSystem
                val isImperial = WearUnitFormatter.isImperial(unitSystem)
                val verticalUnit = stringResource(if (isImperial) R.string.wear_unit_ft else R.string.wear_unit_m)
                val speedUnit = stringResource(if (isImperial) R.string.wear_unit_mph else R.string.wear_unit_kmh)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_vertical),
                        value = "${WearUnitFormatter.formatVerticalValue(lastSnapshot.verticalDropM, unitSystem)} $verticalUnit",
                        accentColor = WearTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    WearMetricTile(
                        label = stringResource(R.string.wear_metric_max_speed),
                        value = "${WearUnitFormatter.formatMaxSpeedValue(lastSnapshot.maxSpeedMs, unitSystem)} $speedUnit",
                        accentColor = WearGlacierCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 8. Manual Sync compact chip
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
private fun WearTelemetryGrid(
    verticalText: String,
    runsText: String,
    maxSpeedText: String,
    heartRateBpm: Int?
) {
    val hrPlaceholder = stringResource(R.string.wear_metric_placeholder)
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
                value = verticalText,
                accentColor = WearTextPrimary,
                modifier = Modifier.weight(1f)
            )
            WearMetricTile(
                label = stringResource(R.string.wear_metric_runs),
                value = runsText,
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
                value = maxSpeedText,
                accentColor = WearTextPrimary,
                modifier = Modifier.weight(1f)
            )
            WearMetricTile(
                label = stringResource(R.string.wear_metric_heart_rate),
                value = if (heartRateBpm != null) {
                    stringResource(R.string.wear_hr_streaming_bpm_format, heartRateBpm)
                } else {
                    hrPlaceholder
                },
                accentColor = if (heartRateBpm != null) WearRescueRed else WearTextSecondary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun WearHeartRateToggleChip(
    isWatchHrEnabled: Boolean,
    isHrSensorAvailable: Boolean,
    currentBpm: Int?,
    onToggleWatchHr: (Boolean) -> Unit
) {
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
        secondaryLabel = if (isWatchHrEnabled && currentBpm != null) {
            {
                Text(
                    text = stringResource(R.string.wear_hr_streaming_bpm_format, currentBpm),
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

@Composable
private fun StatusPill(
    text: String,
    backgroundColor: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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

private fun resolveGpsBadgeStyle(
    quality: WearGpsQuality,
    isPaused: Boolean
): Triple<Int, Color, Color> = when {
    isPaused -> Triple(R.string.wear_state_paused, WearSignalAmber, WearOnAmber)
    quality == WearGpsQuality.GOOD -> Triple(R.string.wear_gps_good, WearAlpineGreen, WearOnGreen)
    quality == WearGpsQuality.POOR -> Triple(R.string.wear_gps_poor, WearRescueRed, WearTextPrimary)
    else -> Triple(R.string.wear_gps_searching, WearSignalAmber, WearOnAmber)
}

private fun resolveSkiModeLabelRes(skiMode: String): Int = when (skiMode) {
    "SNOWBOARD" -> R.string.wear_mode_snowboard
    "TELEMARK" -> R.string.wear_mode_telemark
    "SKITOUR" -> R.string.wear_mode_skitour
    "CROSS_COUNTRY" -> R.string.wear_mode_cross_country
    "SNOWSHOE" -> R.string.wear_mode_snowshoe
    else -> R.string.wear_mode_alpine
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
