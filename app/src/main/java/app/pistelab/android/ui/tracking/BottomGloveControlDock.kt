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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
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
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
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


@Composable
internal fun BottomGloveControlDock(
    lifecycleStatus: RecordingLifecycleStatus,
    statusSubtitle: String,
    ttsEnabled: Boolean,
    onToggleTts: () -> Unit,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onLongPressStopConfirmed: () -> Unit,
    onSosClick: () -> Unit
) {
    val sideSize = PisteLabDimens.GloveDockSideButtonSize
    val sosDesc = stringResource(R.string.tracking_sos_content_description)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left side: Glove-friendly Voice (TTS) toggle button
        Surface(
            onClick = onToggleTts,
            modifier = Modifier.size(sideSize),
            shape = RoundedCornerShape(18.dp),
            color = if (ttsEnabled) GlacierCyan.copy(alpha = 0.16f) else SurfaceCard,
            border = BorderStroke(
                width = 1.dp,
                color = if (ttsEnabled) GlacierCyan else BorderSubtle
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (ttsEnabled) {
                        Icons.AutoMirrored.Outlined.VolumeUp
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = stringResource(R.string.tracking_tts_toggle_description),
                    tint = if (ttsEnabled) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Center: Dominant primary action pill(s) (>= 64.dp height)
        Box(modifier = Modifier.weight(1f)) {
            when (lifecycleStatus) {
                RecordingLifecycleStatus.IDLE_READY -> {
                    Button(
                        onClick = onStartClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = stringResource(R.string.tracking_action_start),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }

                RecordingLifecycleStatus.RECORDING,
                RecordingLifecycleStatus.PAUSED -> {
                    val isPaused = lifecycleStatus == RecordingLifecycleStatus.PAUSED
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = if (isPaused) onResumeClick else onPauseClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (isPaused) GlacierCyan else BorderSubtle
                            )
                        ) {
                            Icon(
                                imageVector = if (isPaused) {
                                    Icons.Outlined.PlayArrow
                                } else {
                                    Icons.Outlined.Pause
                                },
                                contentDescription = null,
                                tint = if (isPaused) GlacierCyan else TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isPaused) {
                                        R.string.tracking_action_resume
                                    } else {
                                        R.string.tracking_action_pause
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isPaused) GlacierCyan else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }

                        LongPressStopButton(
                            label = stringResource(R.string.tracking_action_hold_to_stop),
                            onLongPressComplete = onLongPressStopConfirmed,
                            modifier = Modifier.weight(1.15f)
                        )
                    }
                }

                RecordingLifecycleStatus.SAVING -> {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }

        // Right side: SOS needs a deliberate 0.5 s hold + extra gap from Pause / Stop (anti-misfire)
        Spacer(modifier = Modifier.width(6.dp))
        HoldToSosButton(
            size = sideSize,
            label = stringResource(R.string.tracking_sos_label),
            contentDescriptionText = sosDesc,
            hintText = stringResource(R.string.tracking_sos_hold_hint),
            onConfirmed = onSosClick
        )
    }
}

/** Hold duration that separates a deliberate SOS press from an accidental glove touch. */
private const val SOS_HOLD_MILLIS = 500

@Composable
private fun HoldToSosButton(
    size: androidx.compose.ui.unit.Dp,
    label: String,
    contentDescriptionText: String,
    hintText: String,
    onConfirmed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holdProgress = remember { Animatable(0f) }
    val shape = RoundedCornerShape(18.dp)
    val pal = LocalPisteLabPalette.current
    val restingBg = if (pal.isDark) RescueRed.copy(alpha = 0.55f) else RescueRedContainer
    val labelColor = if (pal.isDark || holdProgress.value > 0.35f) OnRescueRed else OnRescueRedContainer

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(restingBg)
            .border(2.dp, RescueRed, shape)
            .semantics {
                role = Role.Button
                contentDescription = contentDescriptionText
                // TalkBack / switch access activate in one step without the hold gesture
                onClick {
                    onConfirmed()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val animJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = SOS_HOLD_MILLIS,
                                    easing = LinearEasing
                                )
                            )
                            GloveHapticsHelper.confirmStrongDoublePulse(context)
                            onConfirmed()
                        }
                        val released = tryAwaitRelease()
                        if (!released || holdProgress.value < 1f) {
                            animJob.cancel()
                            if (released) {
                                Toast.makeText(context, hintText, Toast.LENGTH_SHORT).show()
                            }
                            scope.launch {
                                holdProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 140)
                                )
                            }
                        } else {
                            scope.launch { holdProgress.snapTo(0f) }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .fillMaxHeight(fraction = holdProgress.value)
                .background(RescueRed)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            maxLines = 1
        )
    }
}


@Composable
private fun LongPressStopButton(
    label: String,
    onLongPressComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val holdProgress = remember { Animatable(0f) }
    val cornerShape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .height(PisteLabDimens.GlovePrimaryButtonMinHeight)
            .clip(cornerShape)
            .background(RescueRedContainer)
            .border(1.5.dp, RescueRed, cornerShape)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    onLongPressComplete()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val midpointJob = scope.launchHoldHapticRamp(context, 1_500L)
                        val animJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = 1_500,
                                    easing = LinearEasing
                                )
                            )
                            midpointJob.cancel()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressComplete()
                        }
                        val released = tryAwaitRelease()
                        midpointJob.cancel()
                        if (!released || holdProgress.value < 1f) {
                            animJob.cancel()
                            scope.launch {
                                holdProgress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 180)
                                )
                            }
                        } else {
                            scope.launch { holdProgress.snapTo(0f) }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(fraction = holdProgress.value)
                .background(RescueRed)
        )

        val contentColor = if (holdProgress.value > 0.45f) OnRescueRed else OnRescueRedContainer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            if (holdProgress.value > 0.02f) {
                CircularProgressIndicator(
                    progress = { holdProgress.value },
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    trackColor = contentColor.copy(alpha = 0.25f),
                    strokeWidth = 2.2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Stop,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 5.dp)
            )
        }
    }
}

