package app.pistelab.android.ui.tracking

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.sensor.GpsSignalQuality
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.group.GroupMeetupNavigationBanner
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnQueueViolet
import app.pistelab.android.ui.theme.OnRescueRed
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PreStartModeAndGearBar(
    selectedMode: SkiMode,
    selectedGearName: String?,
    hasGears: Boolean,
    onSelectMode: (SkiMode) -> Unit,
    onOpenGearPicker: () -> Unit
) {
    var showSetupSheet by rememberSaveable { mutableStateOf(false) }
    val activeColor = SkiModeUiMapper.accentColorFor(selectedMode)

    Surface(
        onClick = { showSetupSheet = true },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        shape = RoundedCornerShape(22.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, activeColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = SkiModeUiMapper.iconFor(selectedMode),
                contentDescription = null,
                tint = activeColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(SkiModeUiMapper.labelResId(selectedMode)),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasGears && selectedGearName != null) {
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    maxLines = 1
                )
                Text(
                    text = selectedGearName,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = stringResource(R.string.prestart_setup_change_cd),
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }

    if (showSetupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val dismissSetupSheet: () -> Unit = {
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                if (!sheetState.isVisible) {
                    showSetupSheet = false
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showSetupSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceElevated,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.prestart_setup_picker_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = dismissSetupSheet,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.dialog_action_cancel),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.prestart_setup_mode_section),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkiMode.entries.forEach { mode ->
                        val isSelected = selectedMode == mode
                        val modeColor = SkiModeUiMapper.accentColorFor(mode)
                        val modeOnColor = SkiModeUiMapper.onAccentColorFor(mode)
                        Surface(
                            onClick = {
                                onSelectMode(mode)
                                dismissSetupSheet()
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(22.dp),
                            color = if (isSelected) modeColor else SurfaceCard,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) modeColor else BorderSubtle
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = SkiModeUiMapper.iconFor(mode),
                                    contentDescription = null,
                                    tint = if (isSelected) modeOnColor else modeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(SkiModeUiMapper.labelResId(mode)),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) modeOnColor else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (hasGears) {
                    HorizontalDivider(color = BorderSubtle)

                    Text(
                        text = stringResource(R.string.prestart_setup_gear_section),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        onClick = {
                            showSetupSheet = false
                            onOpenGearPicker()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = SkiModeUiMapper.iconFor(selectedMode),
                                contentDescription = null,
                                tint = activeColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = selectedGearName
                                    ?: stringResource(R.string.prestart_setup_gear_section),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveCompactTopBar(
    state: LiveTrackingUiState,
    showLockButton: Boolean,
    onLockPocketClick: () -> Unit,
    onOpenGroupClick: () -> Unit,
    onOpenForecastClick: () -> Unit = {},
    onSensorPillClick: () -> Unit
) {
    val isIdle = state.lifecycleStatus == RecordingLifecycleStatus.IDLE_READY
    val isRecording = state.lifecycleStatus == RecordingLifecycleStatus.RECORDING
    val telemetryType = LocalTelemetryTypography.current

    val pulseAlpha = if (isRecording) {
        val transition = rememberInfiniteTransition(label = "rec_pulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.32f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rec_dot_alpha"
        )
        alpha
    } else {
        1f
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            if (isIdle) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(
                            if (state.lifecycleStatus == RecordingLifecycleStatus.PAUSED) {
                                SignalAmber
                            } else {
                                RescueRed
                            }
                        )
                )
                Text(
                    text = state.elapsedClockText,
                    style = telemetryType.floatingPillSpeed,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                ActivityStateBadge(
                    lifecycleStatus = state.lifecycleStatus,
                    activityState = state.activityState,
                    label = state.stateBadgeText.asString(),
                    mode = state.selectedSkiMode
                )
                if (state.isSimulation) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, GlacierCyan)
                    ) {
                        Text(
                            text = stringResource(R.string.state_badge_sim_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = GlacierCyan,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                if (state.isEnduranceModeActive) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SignalAmberContainer,
                        border = BorderStroke(1.dp, SignalAmber)
                    ) {
                        Text(
                            text = stringResource(R.string.tracking_endurance_badge_short),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = SignalAmber,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isIdle) {
                Surface(
                    onClick = onOpenForecastClick,
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.55f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AcUnit,
                            contentDescription = stringResource(R.string.snow_forecast_title),
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val isInGroup = !state.activeGroupRoomCode.isNullOrBlank()
            val peerCount = state.groupPeerCount
            Surface(
                onClick = onOpenGroupClick,
                modifier = if (isInGroup && peerCount > 0) Modifier.height(34.dp) else Modifier.size(34.dp),
                shape = RoundedCornerShape(17.dp),
                color = if (isInGroup) GlacierCyan.copy(alpha = 0.18f) else SurfaceCard,
                border = BorderStroke(1.dp, if (isInGroup) GlacierCyan else BorderSubtle)
            ) {
                Row(
                    modifier = if (isInGroup && peerCount > 0) {
                        Modifier.padding(horizontal = 9.dp)
                    } else {
                        Modifier
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = stringResource(R.string.group_screen_title),
                        tint = if (isInGroup) GlacierCyan else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    if (isInGroup && peerCount > 0) {
                        Text(
                            text = peerCount.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = GlacierCyan,
                            maxLines = 1
                        )
                    }
                }
            }

            if (showLockButton) {
                Surface(
                    onClick = onLockPocketClick,
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.pocket_lock_action),
                            tint = TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            SensorStatusPill(
                quality = state.gpsQuality,
                label = state.sensorPillText.asString(),
                onClick = onSensorPillClick
            )
        }
    }
}

@Composable
private fun SensorStatusPill(
    quality: GpsSignalQuality,
    label: String,
    onClick: () -> Unit
) {
    val dotColor = when (quality) {
        GpsSignalQuality.EXCELLENT,
        GpsSignalQuality.SIMULATED -> AlpineGreen
        GpsSignalQuality.GOOD -> GlacierCyan
        GpsSignalQuality.POOR -> SignalAmber
        GpsSignalQuality.SEARCHING -> IdleSlate
    }
    val pillContentDesc = stringResource(R.string.gps_detail_pill_content_desc, label)

    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = pillContentDesc },
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun PreStartMapAndSensorBody(
    state: LiveTrackingUiState,
    isFollowingUser: Boolean,
    recenterTrigger: Int,
    onFollowMeClick: () -> Unit,
    onUserMapGesture: () -> Unit,
    onOpenFullscreenMap: () -> Unit,
    onDownloadOfflineClick: () -> Unit,
    onMapCameraCenterChanged: (Double, Double) -> Unit,
    onRequestLocationForMap: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenGroupClick: () -> Unit = {},
    onOpenForecastClick: () -> Unit = {},
    onOpenLiveStatusClick: () -> Unit = {}
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius))
                .background(SurfaceCard)
                .border(
                    width = 1.dp,
                    color = BorderSubtle,
                    shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
                )
        ) {
            if (!state.hasLocationPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.tracking_permission_required_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.tracking_permission_required_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onRequestLocationForMap,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.tracking_permission_grant_action),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    if (state.showPermissionPrompt) {
                        TextButton(onClick = onOpenAppSettings) {
                            Text(
                                text = stringResource(R.string.tracking_permission_open_settings),
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                SkiMapView(
                    allPoints = emptyList(),
                    segments = emptyList(),
                    referenceMaxSpeedMps = 12f,
                    hideLifts = false,
                    recenterTrigger = recenterTrigger,
                    liveUserLocation = state.liveUserLocation,
                    annotationPins = state.groupPins,
                    includeFinishMarker = false,
                    followUserLocation = isFollowingUser,
                    onUserMapGesture = onUserMapGesture,
                    onCameraCenterChanged = onMapCameraCenterChanged,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-start floating Live Status (first) & One-Tap Offline Resort download pill
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ForceDarkPalette {
                        Surface(
                            onClick = onOpenLiveStatusClick,
                            shape = RoundedCornerShape(20.dp),
                            color = OledBlack.copy(alpha = 0.80f),
                            border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Sensors,
                                    contentDescription = null,
                                    tint = AlpineGreen,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = stringResource(R.string.resort_explorer_open_live_status),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    OfflineResortDownloadPill(
                        ui = state.offlineResortUi,
                        onClick = onDownloadOfflineClick
                    )
                }

                // Bottom-start discreet map attribution icon (ⓘ)
                MapAttributionButton(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                // Compact live Meet-up Pin navigation banner when active in group room
                state.groupMeetupBanner?.let { meetup ->
                    ForceDarkPalette {
                        GroupMeetupNavigationBanner(
                            meetup = meetup,
                            onClick = onOpenGroupClick,
                            compactOverlay = true,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(start = 50.dp, end = 60.dp, bottom = 10.dp)
                        )
                    }
                }

                // Floating circular controls on right edge
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingMapCircleButton(
                        icon = if (isFollowingUser) Icons.Outlined.GpsFixed else Icons.Outlined.GpsNotFixed,
                        contentDescription = stringResource(R.string.map_action_follow_me),
                        isActive = isFollowingUser,
                        onClick = onFollowMeClick
                    )
                    MapBasemapPickerButton()
                    FloatingMapCircleButton(
                        icon = Icons.Outlined.Fullscreen,
                        contentDescription = stringResource(R.string.map_action_fullscreen),
                        onClick = onOpenFullscreenMap
                    )
                }
            }
        }

        // Side-by-side pre-start readout cards: Altitude + Live Slope Weather (Temp & Wind)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_altitude),
                    valueText = if (state.hasValidAltitudeFix) state.altitude.numericText else dash,
                    unitText = if (state.hasValidAltitudeFix) {
                        stringResource(state.altitude.unitResId)
                    } else {
                        null
                    },
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.bentoKpiValue
                )
            }

            if (state.showWeatherInfo) {
                BentoCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    onClick = onOpenForecastClick
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.tracking_metric_slope_weather),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val tempText = state.slopeWeatherTemp?.let {
                                "${it.numericText}${stringResource(it.unitResId)}"
                            } ?: dash
                            Text(
                                text = tempText,
                                style = telemetryType.bentoKpiValue,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            state.slopeWeatherWind?.let { wind ->
                                val windColor = if (state.isSlopeWeatherHighWind) SignalAmber else TextSecondary
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Air,
                                        contentDescription = null,
                                        tint = windColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${wind.numericText} ${stringResource(wind.unitResId)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = windColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineResortDownloadPill(
    ui: OfflineResortButtonUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { OfflineResortDownloadPillContent(ui, onClick, modifier) }
}

@Composable
private fun OfflineResortDownloadPillContent(
    ui: OfflineResortButtonUi,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val borderColor = when {
        ui.isCompleted -> AlpineGreen
        ui.isFailed -> RescueRed
        ui.isDownloading -> GlacierCyan
        else -> TextPrimary.copy(alpha = 0.22f)
    }

    Surface(
        onClick = { if (!ui.isDownloading) onClick() },
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OledBlack.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                ui.isDownloading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = GlacierCyan,
                        strokeWidth = 2.dp
                    )
                }
                ui.isCompleted -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(15.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        tint = if (ui.isFailed) RescueRed else GlacierCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Text(
                text = ui.label.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
internal fun ActivityStateBadge(
    lifecycleStatus: RecordingLifecycleStatus,
    activityState: ActivityState,
    label: String,
    mode: SkiMode = SkiMode.ALPINE
) {
    val (bgColor, fgColor) = when (lifecycleStatus) {
        RecordingLifecycleStatus.IDLE_READY,
        RecordingLifecycleStatus.PAUSED,
        RecordingLifecycleStatus.SAVING -> IdleSlate.copy(alpha = 0.24f) to TextPrimary
        RecordingLifecycleStatus.RECORDING -> when (activityState) {
            ActivityState.SKIING -> SkiModeUiMapper.accentColorFor(mode) to SkiModeUiMapper.onAccentColorFor(mode)
            ActivityState.SKINNING -> AlpineGreen to OnAlpineGreen
            ActivityState.LIFT -> SignalAmber to OnSignalAmber
            ActivityState.QUEUE -> QueueViolet to OnQueueViolet
            ActivityState.IDLE, ActivityState.UNKNOWN -> IdleSlate.copy(alpha = 0.28f) to TextPrimary
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

