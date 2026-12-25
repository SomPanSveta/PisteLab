package app.pistelab.android.ui.detail

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.engine.AvalancheSlopeClassifier
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.TrackDecimator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.delay

enum class ProfileAxisMode {
    TIME,
    DISTANCE
}

@Immutable
data class ProfileSample(
    val timestampEpochMs: Long,
    val cumulativeDistanceMeters: Double,
    val altitudeMeters: Double,
    val speedMps: Float,
    val activityState: ActivityState = ActivityState.UNKNOWN,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val slopeDeg: Float = 0f,
    val hasCoordinates: Boolean = false,
    val heartRateBpm: Int? = null
)

/**
 * Downsamples raw [TrackPoint] telemetry into at most [maxSamples] profile points while preserving
 * cumulative 3D distance, segment state (`SKIING`, `SKINNING`, `LIFT`), GPS coordinates for
 * synchronized map replay, terrain slope, start/end anchors, and peak extrema.
 */
fun buildProfileSamples(
    points: List<TrackPoint>,
    segments: List<SessionSegment> = emptyList(),
    maxSamples: Int = 320
): List<ProfileSample> {
    if (points.isEmpty()) return emptyList()

    val sortedSegments = if (isSortedByStartTime(segments)) {
        segments
    } else {
        segments.sortedBy { it.startTimeEpochMs }
    }

    val safeTarget = maxSamples.coerceAtLeast(3)
    val selectedPoints: List<TrackPoint> = if (points.size <= safeTarget) {
        points
    } else {
        TrackDecimator.downsampleForChart(
            items = points,
            targetCount = safeTarget,
            xSelector = { it.timestampEpochMs.toDouble() },
            yPrimarySelector = { it.speedMps.coerceAtLeast(0f).toDouble() },
            ySecondarySelector = { it.fusedAltitudeMeters }
        )
    }

    val out = ArrayList<ProfileSample>(selectedPoints.size)
    var segCursor = 0
    var selCursor = 0
    var cumulativeMeters = 0.0
    var cosLat = cos(Math.toRadians(points[0].latitude))

    for (i in points.indices) {
        val curr = points[i]
        if (i > 0) {
            val prev = points[i - 1]
            if ((i and 31) == 0) {
                cosLat = cos(Math.toRadians(curr.latitude))
            }
            val dyMeters = (curr.latitude - prev.latitude) * METERS_PER_DEGREE_LAT
            val dxMeters = (curr.longitude - prev.longitude) * METERS_PER_DEGREE_LAT * cosLat
            val horiz = hypot(dxMeters, dyMeters)
            cumulativeMeters += GeoMath.distance3dMeters(
                horiz,
                prev.fusedAltitudeMeters,
                curr.fusedAltitudeMeters
            )
        }

        if (selCursor < selectedPoints.size && curr === selectedPoints[selCursor]) {
            while (segCursor < sortedSegments.size &&
                sortedSegments[segCursor].endTimeEpochMs < curr.timestampEpochMs
            ) {
                segCursor++
            }
            val matchedSeg = sortedSegments.getOrNull(segCursor)?.takeIf {
                curr.timestampEpochMs in it.startTimeEpochMs..it.endTimeEpochMs
            }
            val state = when (matchedSeg?.type) {
                SegmentType.SKIING -> ActivityState.SKIING
                SegmentType.SKINNING -> ActivityState.SKINNING
                SegmentType.LIFT -> ActivityState.LIFT
                SegmentType.QUEUE -> ActivityState.QUEUE
                SegmentType.IDLE -> ActivityState.IDLE
                null -> curr.rawState
            }
            out.add(
                ProfileSample(
                    timestampEpochMs = curr.timestampEpochMs,
                    cumulativeDistanceMeters = cumulativeMeters,
                    altitudeMeters = curr.fusedAltitudeMeters,
                    speedMps = curr.speedMps.coerceAtLeast(0f),
                    activityState = state,
                    latitude = curr.latitude,
                    longitude = curr.longitude,
                    slopeDeg = curr.slopeDeg,
                    hasCoordinates = curr.latitude.isFinite() && curr.longitude.isFinite(),
                    heartRateBpm = curr.heartRateBpm?.takeIf { it in 30..240 }
                )
            )
            selCursor++
            if (selCursor >= selectedPoints.size) break
        }
    }

    return out
}

private const val METERS_PER_DEGREE_LAT = 111_194.9266

private fun isSortedByStartTime(segments: List<SessionSegment>): Boolean {
    for (i in 1 until segments.size) {
        if (segments[i].startTimeEpochMs < segments[i - 1].startTimeEpochMs) return false
    }
    return true
}

/**
 * High-contrast Bento OLED Compose `Canvas` chart plotting fused altitude (filled area) overlaid
 * with ski speed (curve), subtle `SKIING`/`SKINNING`/`LIFT` state bands, avalanche steep-slope
 * top indicators (`>30°` / `>35°`), untrimmed car-segment shading, horizontal touch scrubbing, and
 * synchronized 20× Run Replay driving a live rider puck on MapLibre.
 */
@Composable
fun ElevationSpeedProfileChartCard(
    samples: List<ProfileSample>,
    measurementSystem: MeasurementSystem,
    axisMode: ProfileAxisMode,
    onAxisModeChange: ((ProfileAxisMode) -> Unit)?,
    modifier: Modifier = Modifier,
    titleText: String = stringResource(R.string.chart_profile_title),
    carSegmentStartEpochMs: Long? = null,
    chartHeight: Dp = 196.dp,
    embeddedInCard: Boolean = true,
    allowSpeedSeries: Boolean = true,
    onScrubSampleChanged: ((ProfileSample?) -> Unit)? = null
) {
    if (samples.size < 2) return

    if (embeddedInCard) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            ElevationSpeedProfileChartContent(
                samples = samples,
                measurementSystem = measurementSystem,
                axisMode = axisMode,
                onAxisModeChange = onAxisModeChange,
                titleText = titleText,
                carSegmentStartEpochMs = carSegmentStartEpochMs,
                chartHeight = chartHeight,
                allowSpeedSeries = allowSpeedSeries,
                onScrubSampleChanged = onScrubSampleChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PisteLabDimens.CardInnerPadding)
            )
        }
    } else {
        ElevationSpeedProfileChartContent(
            samples = samples,
            measurementSystem = measurementSystem,
            axisMode = axisMode,
            onAxisModeChange = onAxisModeChange,
            titleText = titleText,
            carSegmentStartEpochMs = carSegmentStartEpochMs,
            chartHeight = chartHeight,
            allowSpeedSeries = allowSpeedSeries,
            onScrubSampleChanged = onScrubSampleChanged,
            modifier = modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ElevationSpeedProfileChartContent(
    samples: List<ProfileSample>,
    measurementSystem: MeasurementSystem,
    axisMode: ProfileAxisMode,
    onAxisModeChange: ((ProfileAxisMode) -> Unit)?,
    titleText: String,
    carSegmentStartEpochMs: Long?,
    chartHeight: Dp,
    allowSpeedSeries: Boolean,
    onScrubSampleChanged: ((ProfileSample?) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var scrubFraction by remember(samples, axisMode) { mutableStateOf<Float?>(null) }
    var isReplaying by remember(samples, axisMode) { mutableStateOf(false) }
    var showElevation by rememberSaveable { mutableStateOf(true) }
    var showSpeed by rememberSaveable { mutableStateOf(true) }
    val hasHeartRate = remember(samples) { samples.count { it.heartRateBpm != null } >= 2 }
    var showHeartRate by rememberSaveable { mutableStateOf(true) }
    val effectiveShowElevation = if (allowSpeedSeries) showElevation else true
    val effectiveShowSpeed = if (allowSpeedSeries) showSpeed else false
    val effectiveShowHeartRate = allowSpeedSeries && hasHeartRate && showHeartRate

    val minHr = remember(samples) {
        samples.mapNotNull { it.heartRateBpm }.minOrNull()?.toFloat() ?: 60f
    }
    val maxHr = remember(samples) {
        samples.mapNotNull { it.heartRateBpm }.maxOrNull()?.toFloat() ?: 180f
    }

    LaunchedEffect(isReplaying, samples, axisMode) {
        if (!isReplaying) return@LaunchedEffect
        var cursor = scrubFraction?.takeIf { it < 0.98f } ?: 0f
        scrubFraction = cursor
        val frameDelayMs = 24L
        val step = 0.0034f
        while (isReplaying && cursor < 1f) {
            delay(frameDelayMs)
            cursor = (cursor + step).coerceAtMost(1f)
            scrubFraction = cursor
        }
        isReplaying = false
    }

    val minAlt = remember(samples) { samples.minOf { it.altitudeMeters } }
    val maxAlt = remember(samples) { samples.maxOf { it.altitudeMeters } }
    val overallMaxSpeedMps = remember(samples) { max(samples.maxOf { it.speedMps }, 1f) }

    val carAnchorSample = remember(samples, carSegmentStartEpochMs) {
        if (carSegmentStartEpochMs == null) {
            null
        } else {
            samples.firstOrNull { it.timestampEpochMs >= carSegmentStartEpochMs }
                ?.takeIf { it != samples.first() && it != samples.last() }
        }
    }

    val skiPeakSpeedMps = remember(samples, carSegmentStartEpochMs, overallMaxSpeedMps) {
        if (carSegmentStartEpochMs == null) {
            overallMaxSpeedMps
        } else {
            val preCarSkiMax = samples
                .filter { it.timestampEpochMs < carSegmentStartEpochMs }
                .maxOfOrNull { it.speedMps }
            max(preCarSkiMax ?: overallMaxSpeedMps, 1f)
        }
    }

    val minAltText = UnitFormatter.formatAltitude(minAlt, measurementSystem).toUiText().asString()
    val maxAltText = UnitFormatter.formatAltitude(maxAlt, measurementSystem).toUiText().asString()
    val skiPeakSpeedFormatted = UnitFormatter.formatDetailSpeed(skiPeakSpeedMps, measurementSystem)
        .toUiText()
        .asString()

    val topSpeedLabel = if (carAnchorSample != null) {
        stringResource(R.string.chart_ski_max_speed_format, skiPeakSpeedFormatted)
    } else {
        skiPeakSpeedFormatted
    }

    val minX = remember(samples, axisMode) { xCoordinate(samples.first(), axisMode) }
    val maxX = remember(samples, axisMode) { xCoordinate(samples.last(), axisMode) }
    val spanX = (maxX - minX).let { if (it <= 1e-6) 1.0 else it }
    val isMonotonicX = remember(samples, axisMode) {
        var monotonic = true
        for (i in 1 until samples.size) {
            if (xCoordinate(samples[i], axisMode) < xCoordinate(samples[i - 1], axisMode)) {
                monotonic = false
                break
            }
        }
        monotonic
    }

    val scrubbedSample = remember(scrubFraction, samples, axisMode, minX, spanX, isMonotonicX) {
        val fraction = scrubFraction ?: return@remember null
        val targetX = minX + fraction.coerceIn(0f, 1f) * spanX
        findNearestProfileSample(samples, axisMode, targetX, isMonotonicX)
    }

    LaunchedEffect(scrubbedSample) {
        onScrubSampleChanged?.invoke(scrubbedSample)
    }

    DisposableEffect(Unit) {
        onDispose {
            onScrubSampleChanged?.invoke(null)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (allowSpeedSeries) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SeriesToggleCheckbox(
                        checked = showElevation,
                        accentColor = AlpineGreen,
                        label = stringResource(R.string.chart_legend_elevation),
                        onToggle = {
                            if (!showElevation || showSpeed || effectiveShowHeartRate) {
                                showElevation = !showElevation
                            }
                        }
                    )
                    SeriesToggleCheckbox(
                        checked = showSpeed,
                        accentColor = GlacierCyan,
                        label = stringResource(R.string.chart_legend_speed),
                        onToggle = {
                            if (!showSpeed || showElevation || effectiveShowHeartRate) {
                                showSpeed = !showSpeed
                            }
                        }
                    )
                    if (hasHeartRate) {
                        SeriesToggleCheckbox(
                            checked = showHeartRate,
                            accentColor = RescueRed,
                            label = stringResource(R.string.chart_legend_heart_rate),
                            onToggle = {
                                if (!showHeartRate || showElevation || showSpeed) {
                                    showHeartRate = !showHeartRate
                                }
                            }
                        )
                    }
                }
            }
        }

        // Axis mode chips + Run Replay Auto-Play & Clear controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onAxisModeChange != null) {
                    FilterChip(
                        selected = axisMode == ProfileAxisMode.TIME,
                        onClick = { onAxisModeChange(ProfileAxisMode.TIME) },
                        label = {
                            Text(
                                text = stringResource(R.string.chart_axis_time),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GlacierCyan,
                            selectedLabelColor = OnGlacierCyan
                        )
                    )
                    FilterChip(
                        selected = axisMode == ProfileAxisMode.DISTANCE,
                        onClick = { onAxisModeChange(ProfileAxisMode.DISTANCE) },
                        label = {
                            Text(
                                text = stringResource(R.string.chart_axis_distance),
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onScrubSampleChanged != null) {
                    Surface(
                        onClick = { isReplaying = !isReplaying },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isReplaying) GlacierCyan else SurfaceElevated,
                        border = BorderStroke(1.dp, if (isReplaying) GlacierCyan else BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isReplaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = if (isReplaying) OnGlacierCyan else GlacierCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isReplaying) R.string.replay_action_pause else R.string.replay_action_play
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isReplaying) OnGlacierCyan else GlacierCyan,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (scrubFraction != null) {
                    Surface(
                        onClick = {
                            isReplaying = false
                            scrubFraction = null
                        },
                        shape = CircleShape,
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.replay_action_clear),
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        if (scrubbedSample != null) {
            val xText = when (axisMode) {
                ProfileAxisMode.TIME -> UnitFormatter.formatTime(
                    epochMs = scrubbedSample.timestampEpochMs,
                    is24Hour = is24Hour
                )
                ProfileAxisMode.DISTANCE -> UnitFormatter.formatDistance(
                    meters = scrubbedSample.cumulativeDistanceMeters,
                    preference = measurementSystem,
                    allowSubKilometerMeters = true
                ).toUiText().asString()
            }
            val altText = UnitFormatter.formatAltitude(
                meters = scrubbedSample.altitudeMeters,
                preference = measurementSystem
            ).toUiText().asString()
            val spdText = UnitFormatter.formatDetailSpeed(
                speedMps = scrubbedSample.speedMps,
                preference = measurementSystem
            ).toUiText().asString()
            val isInCarZone = carSegmentStartEpochMs != null &&
                scrubbedSample.timestampEpochMs >= carSegmentStartEpochMs

            val hrText = if (effectiveShowHeartRate && scrubbedSample.heartRateBpm != null) {
                stringResource(R.string.chart_hr_bpm_format, scrubbedSample.heartRateBpm)
            } else {
                null
            }
            val baseReadout = when {
                effectiveShowElevation && effectiveShowSpeed -> stringResource(
                    R.string.chart_scrub_readout_format,
                    xText,
                    altText,
                    spdText
                )
                effectiveShowElevation -> stringResource(
                    R.string.chart_scrub_single_format,
                    xText,
                    altText
                )
                effectiveShowSpeed -> stringResource(
                    R.string.chart_scrub_single_format,
                    xText,
                    spdText
                )
                hrText != null -> stringResource(
                    R.string.chart_scrub_single_format,
                    xText,
                    hrText
                )
                else -> stringResource(
                    R.string.chart_scrub_single_format,
                    xText,
                    altText
                )
            }
            val readoutText = if (hrText != null && (effectiveShowElevation || effectiveShowSpeed)) {
                "$baseReadout • $hrText"
            } else {
                baseReadout
            }

            Text(
                text = readoutText,
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    isInCarZone -> RescueRed
                    effectiveShowSpeed -> GlacierCyan
                    effectiveShowHeartRate && !effectiveShowElevation -> RescueRed
                    else -> AlpineGreen
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Text(
                text = stringResource(R.string.chart_scrub_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(OledBlack)
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                .pointerInput(samples, axisMode) {
                    detectTapGestures { offset ->
                        isReplaying = false
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        scrubFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(samples, axisMode) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isReplaying = false
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            scrubFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            scrubFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                        }
                    )
                }
        ) {
            val carStartFraction: Float? = remember(carAnchorSample, axisMode, minX, spanX) {
                carAnchorSample?.let { anchor ->
                    (((xCoordinate(anchor, axisMode) - minX) / spanX).toFloat()).coerceIn(0.05f, 0.95f)
                }
            }

            val scrubbedSampleState = rememberUpdatedState(scrubbedSample)
            ElevationSpeedChartCanvas(
                samples = samples,
                axisMode = axisMode,
                minX = minX,
                spanX = spanX,
                minAlt = minAlt,
                maxAlt = maxAlt,
                overallMaxSpeedMps = overallMaxSpeedMps,
                skiPeakSpeedMps = skiPeakSpeedMps,
                minHr = minHr,
                maxHr = maxHr,
                carSegmentStartEpochMs = carSegmentStartEpochMs,
                carStartFraction = carStartFraction,
                effectiveShowElevation = effectiveShowElevation,
                effectiveShowSpeed = effectiveShowSpeed,
                effectiveShowHeartRate = effectiveShowHeartRate,
                scrubbedSampleState = scrubbedSampleState
            )

            if (effectiveShowElevation) {
                Text(
                    text = maxAltText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = minAltText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (effectiveShowSpeed) {
                Text(
                    text = topSpeedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = GlacierCyan,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            if (carStartFraction != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = RescueRed.copy(alpha = 0.88f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chart_car_segment_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesToggleCheckbox(
    checked: Boolean,
    accentColor: Color,
    label: String,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(10.dp),
        color = if (checked) accentColor.copy(alpha = 0.14f) else SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) accentColor.copy(alpha = 0.7f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(RoundedCornerShape(3.5.dp))
                    .background(if (checked) accentColor else Color.Transparent)
                    .border(
                        width = 1.2.dp,
                        color = if (checked) accentColor else TextMuted,
                        shape = RoundedCornerShape(3.5.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = OnGlacierCyan,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (checked) MaterialTheme.colorScheme.onSurface else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun xCoordinate(sample: ProfileSample, mode: ProfileAxisMode): Double {
    return when (mode) {
        ProfileAxisMode.TIME -> sample.timestampEpochMs.toDouble()
        ProfileAxisMode.DISTANCE -> sample.cumulativeDistanceMeters
    }
}

private fun findNearestProfileSample(
    samples: List<ProfileSample>,
    axisMode: ProfileAxisMode,
    targetX: Double,
    isMonotonicX: Boolean
): ProfileSample? {
    if (samples.isEmpty()) return null
    if (!isMonotonicX) {
        return samples.minByOrNull { abs(xCoordinate(it, axisMode) - targetX) }
    }
    var low = 0
    var high = samples.lastIndex
    while (low < high) {
        val mid = (low + high) ushr 1
        if (xCoordinate(samples[mid], axisMode) < targetX) {
            low = mid + 1
        } else {
            high = mid
        }
    }
    val candidate = samples[low]
    if (low == 0) return candidate
    val previous = samples[low - 1]
    return if (abs(xCoordinate(previous, axisMode) - targetX) <= abs(xCoordinate(candidate, axisMode) - targetX)) {
        previous
    } else {
        candidate
    }
}

private class ColoredHorizontalSpan(
    val color: Color,
    val startX: Float,
    val width: Float
)

@Composable
private fun ElevationSpeedChartCanvas(
    samples: List<ProfileSample>,
    axisMode: ProfileAxisMode,
    minX: Double,
    spanX: Double,
    minAlt: Double,
    maxAlt: Double,
    overallMaxSpeedMps: Float,
    skiPeakSpeedMps: Float,
    minHr: Float,
    maxHr: Float,
    carSegmentStartEpochMs: Long?,
    carStartFraction: Float?,
    effectiveShowElevation: Boolean,
    effectiveShowSpeed: Boolean,
    effectiveShowHeartRate: Boolean,
    scrubbedSampleState: State<ProfileSample?>
) {
    val pal = LocalPisteLabPalette.current
    val showElevState = rememberUpdatedState(effectiveShowElevation)
    val showSpeedState = rememberUpdatedState(effectiveShowSpeed)
    val showHrState = rememberUpdatedState(effectiveShowHeartRate)

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 2f || h <= 2f) {
                    return@drawWithCache onDrawBehind {}
                }

                val stateBands = ArrayList<ColoredHorizontalSpan>()
                var bandStartIdx = 0
                while (bandStartIdx < samples.size - 1) {
                    val bandState = samples[bandStartIdx].activityState
                    var bandEndIdx = bandStartIdx + 1
                    while (bandEndIdx < samples.lastIndex &&
                        samples[bandEndIdx].activityState == bandState
                    ) {
                        bandEndIdx++
                    }
                    val bandColor = when (bandState) {
                        ActivityState.SKIING -> pal.glacierCyan.copy(alpha = 0.07f)
                        ActivityState.SKINNING -> pal.alpineGreen.copy(alpha = 0.07f)
                        ActivityState.LIFT -> pal.signalAmber.copy(alpha = 0.06f)
                        else -> null
                    }
                    if (bandColor != null) {
                        val x0 = (((xCoordinate(samples[bandStartIdx], axisMode) - minX) / spanX)
                            .toFloat()
                            .coerceIn(0f, 1f)) * w
                        val x1 = (((xCoordinate(samples[bandEndIdx], axisMode) - minX) / spanX)
                            .toFloat()
                            .coerceIn(0f, 1f)) * w
                        if (x1 > x0) {
                            stateBands.add(ColoredHorizontalSpan(bandColor, x0, x1 - x0))
                        }
                    }
                    bandStartIdx = bandEndIdx
                }

                val topBarHeight = 3.2.dp.toPx()
                val minTickWidth = 2.dp.toPx()
                val avalancheTicks = ArrayList<ColoredHorizontalSpan>()
                for (i in 0 until samples.lastIndex) {
                    val tier = AvalancheSlopeClassifier.classify(samples[i].slopeDeg)
                    if (tier != AvalancheSlopeTier.NORMAL) {
                        val x0 = (((xCoordinate(samples[i], axisMode) - minX) / spanX)
                            .toFloat()
                            .coerceIn(0f, 1f)) * w
                        val x1 = (((xCoordinate(samples[i + 1], axisMode) - minX) / spanX)
                            .toFloat()
                            .coerceIn(0f, 1f)) * w
                        val tickColor = if (tier == AvalancheSlopeTier.CRITICAL_OVER_35) {
                            pal.rescueRed.copy(alpha = 0.88f)
                        } else {
                            pal.signalAmber.copy(alpha = 0.80f)
                        }
                        avalancheTicks.add(
                            ColoredHorizontalSpan(
                                color = tickColor,
                                startX = x0,
                                width = (x1 - x0).coerceAtLeast(minTickWidth)
                            )
                        )
                    }
                }

                val carX = carStartFraction?.let { it * w }
                val carDash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
                val gridDash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                val stroke1Dp = 1.dp.toPx()
                val stroke12Dp = 1.2.dp.toPx()
                val stroke14Dp = 1.4.dp.toPx()
                val radius42Dp = 4.2.dp.toPx()
                val radius5Dp = 5.dp.toPx()

                val altRange = max(maxAlt - minAlt, 5.0)
                val hrRange = max(maxHr - minHr, 15f)
                val elevStrokePath = Path()
                val elevFillPath = Path()
                val skiSpeedPath = Path()
                val carSpeedPath = Path()
                val heartRatePath = Path()
                var startedCarPath = false
                var startedHrPath = false

                for (i in samples.indices) {
                    val sample = samples[i]
                    val normX = ((xCoordinate(sample, axisMode) - minX) / spanX)
                        .toFloat()
                        .coerceIn(0f, 1f)
                    val px = normX * w

                    val normAlt = ((sample.altitudeMeters - minAlt) / altRange)
                        .toFloat()
                        .coerceIn(0f, 1f)
                    val pyAlt = h - (normAlt * h * 0.88f + h * 0.04f)

                    val normSpd = (sample.speedMps / overallMaxSpeedMps).coerceIn(0f, 1f)
                    val pySpd = h - (normSpd * h * 0.88f + h * 0.04f)

                    val hrBpm = sample.heartRateBpm
                    if (hrBpm != null) {
                        val normHr = ((hrBpm.toFloat() - minHr) / hrRange).coerceIn(0f, 1f)
                        val pyHr = h - (normHr * h * 0.86f + h * 0.06f)
                        if (!startedHrPath) {
                            heartRatePath.moveTo(px, pyHr)
                            startedHrPath = true
                        } else {
                            heartRatePath.lineTo(px, pyHr)
                        }
                    }

                    val isCarSample = carSegmentStartEpochMs != null &&
                        sample.timestampEpochMs >= carSegmentStartEpochMs

                    if (i == 0) {
                        elevStrokePath.moveTo(px, pyAlt)
                        elevFillPath.moveTo(px, h)
                        elevFillPath.lineTo(px, pyAlt)
                        skiSpeedPath.moveTo(px, pySpd)
                    } else {
                        elevStrokePath.lineTo(px, pyAlt)
                        elevFillPath.lineTo(px, pyAlt)
                        if (!isCarSample) {
                            skiSpeedPath.lineTo(px, pySpd)
                        } else if (!startedCarPath) {
                            startedCarPath = true
                            skiSpeedPath.lineTo(px, pySpd)
                            carSpeedPath.moveTo(px, pySpd)
                        } else {
                            carSpeedPath.lineTo(px, pySpd)
                        }
                    }

                    if (i == samples.lastIndex) {
                        elevFillPath.lineTo(px, h)
                        elevFillPath.close()
                    }
                }

                val elevFillBrush = Brush.verticalGradient(
                    colors = listOf(
                        pal.alpineGreen.copy(alpha = 0.24f),
                        pal.idleSlate.copy(alpha = 0.03f)
                    ),
                    startY = 0f,
                    endY = h
                )
                val elevStrokeStyle = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val speedStrokeStyle = Stroke(
                    width = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val hrStrokeStyle = Stroke(
                    width = 1.9.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )

                onDrawBehind {
                    val drawElev = showElevState.value
                    val drawSpd = showSpeedState.value
                    val drawHr = showHrState.value

                    for (i in stateBands.indices) {
                        val band = stateBands[i]
                        drawRect(
                            color = band.color,
                            topLeft = Offset(band.startX, 0f),
                            size = Size(band.width, h)
                        )
                    }
                    for (i in avalancheTicks.indices) {
                        val tick = avalancheTicks[i]
                        drawRect(
                            color = tick.color,
                            topLeft = Offset(tick.startX, 0f),
                            size = Size(tick.width, topBarHeight)
                        )
                    }

                    if (carX != null) {
                        drawRect(
                            color = pal.rescueRed.copy(alpha = 0.15f),
                            topLeft = Offset(carX, 0f),
                            size = Size((w - carX).coerceAtLeast(0f), h)
                        )
                        drawLine(
                            color = pal.rescueRed.copy(alpha = 0.85f),
                            start = Offset(carX, 0f),
                            end = Offset(carX, h),
                            strokeWidth = stroke14Dp,
                            pathEffect = carDash
                        )
                    }

                    for (step in 0..2) {
                        val y = h * (step / 2f)
                        drawLine(
                            color = pal.textMuted.copy(alpha = 0.24f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = stroke1Dp,
                            pathEffect = gridDash
                        )
                    }

                    if (drawSpd && carX != null && overallMaxSpeedMps > skiPeakSpeedMps * 1.05f) {
                        val skiPeakY = h - ((skiPeakSpeedMps / overallMaxSpeedMps).coerceIn(0f, 1f) * h * 0.88f + h * 0.04f)
                        drawLine(
                            color = pal.glacierCyan.copy(alpha = 0.45f),
                            start = Offset(0f, skiPeakY),
                            end = Offset(carX, skiPeakY),
                            strokeWidth = stroke1Dp,
                            pathEffect = gridDash
                        )
                    }

                    if (drawElev) {
                        drawPath(path = elevFillPath, brush = elevFillBrush)
                        drawPath(
                            path = elevStrokePath,
                            color = pal.alpineGreen.copy(alpha = 0.78f),
                            style = elevStrokeStyle
                        )
                    }

                    if (drawSpd) {
                        drawPath(
                            path = skiSpeedPath,
                            color = pal.glacierCyan,
                            style = speedStrokeStyle
                        )
                        if (startedCarPath) {
                            drawPath(
                                path = carSpeedPath,
                                color = pal.rescueRed,
                                style = speedStrokeStyle
                            )
                        }
                    }

                    if (drawHr && startedHrPath) {
                        drawPath(
                            path = heartRatePath,
                            color = pal.rescueRed.copy(alpha = 0.88f),
                            style = hrStrokeStyle
                        )
                    }

                    val activeSample = scrubbedSampleState.value
                    if (activeSample != null) {
                        val activeX = (((xCoordinate(activeSample, axisMode) - minX) / spanX)
                            .toFloat()
                            .coerceIn(0f, 1f)) * w
                        val activeAltY = h - ((((activeSample.altitudeMeters - minAlt) / altRange)
                            .toFloat()
                            .coerceIn(0f, 1f)) * h * 0.88f + h * 0.04f)
                        val activeSpdY = h - (((activeSample.speedMps / overallMaxSpeedMps)
                            .coerceIn(0f, 1f)) * h * 0.88f + h * 0.04f)
                        val activeIsCar = carSegmentStartEpochMs != null &&
                            activeSample.timestampEpochMs >= carSegmentStartEpochMs

                        drawLine(
                            color = pal.textPrimary.copy(alpha = 0.55f),
                            start = Offset(activeX, 0f),
                            end = Offset(activeX, h),
                            strokeWidth = stroke12Dp
                        )
                        if (drawElev) {
                            drawCircle(
                                color = pal.alpineGreen,
                                radius = radius42Dp,
                                center = Offset(activeX, activeAltY)
                            )
                        }
                        if (drawSpd) {
                            drawCircle(
                                color = if (activeIsCar) pal.rescueRed else pal.glacierCyan,
                                radius = radius5Dp,
                                center = Offset(activeX, activeSpdY)
                            )
                        }
                        val activeHr = activeSample.heartRateBpm
                        if (drawHr && activeHr != null) {
                            val activeHrY = h - (((activeHr.toFloat() - minHr) / hrRange)
                                .coerceIn(0f, 1f) * h * 0.86f + h * 0.06f)
                            drawCircle(
                                color = pal.rescueRed,
                                radius = radius42Dp,
                                center = Offset(activeX, activeHrY)
                            )
                        }
                    }
                }
            }
    )
}
