package app.pistelab.android.ui.tracking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OnQueueViolet
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.TextPrimary

/** Which telemetry layout the live HUD shows for the current moment of the ski day. */
enum class HudContext {
    /** Full overview (idle, paused, ski-touring, unknown state). */
    OVERVIEW,

    /** Skiing downhill: only giant speed, descent and clean distance. */
    SKIING,

    /** On the lift: last-run recap card is far more useful than lift speed. */
    LIFT,

    /** Waiting in a lift queue: running queue timer. */
    QUEUE
}

enum class RunBadge { NONE, DAY_BEST, PERSONAL_RECORD }

object HudContextResolver {
    fun resolve(
        status: RecordingLifecycleStatus,
        activityState: ActivityState,
        mode: SkiMode
    ): HudContext {
        if (status != RecordingLifecycleStatus.RECORDING || mode != SkiMode.ALPINE) {
            return HudContext.OVERVIEW
        }
        return when (activityState) {
            ActivityState.SKIING -> HudContext.SKIING
            ActivityState.LIFT -> HudContext.LIFT
            ActivityState.QUEUE -> HudContext.QUEUE
            else -> HudContext.OVERVIEW
        }
    }
}

object RunBadgeResolver {
    private const val SPEED_TOLERANCE_MPS = 0.05f

    /**
     * [PERSONAL_RECORD] = fastest run ever recorded (needs some history so the very first day is
     * not all "PR!"), [DAY_BEST] = fastest run of today once at least two runs exist.
     */
    fun resolve(
        runMaxSpeedMps: Float,
        dayMaxSpeedMps: Float,
        historicalMaxSpeedMps: Float,
        runNumber: Int
    ): RunBadge {
        val isDayBest = runMaxSpeedMps > 0f && runMaxSpeedMps >= dayMaxSpeedMps - SPEED_TOLERANCE_MPS
        return when {
            isDayBest && historicalMaxSpeedMps > 0f && runMaxSpeedMps > historicalMaxSpeedMps ->
                RunBadge.PERSONAL_RECORD
            isDayBest && runNumber >= 2 -> RunBadge.DAY_BEST
            else -> RunBadge.NONE
        }
    }
}

data class LastRunCardUi(
    val title: UiText,
    val distance: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val verticalDrop: FormattedQuantity,
    val badge: RunBadge
)

@Composable
internal fun ActiveHudBody(state: LiveTrackingUiState) {
    when (state.hudContext) {
        HudContext.SKIING -> SkiingFocusHudBody(state)
        HudContext.LIFT -> LiftHudBody(state)
        HudContext.QUEUE -> QueueHudBody(state)
        HudContext.OVERVIEW -> OverviewHudBody(state)
    }
}

@Composable
private fun SkiingFocusHudBody(state: LiveTrackingUiState) {
    val telemetryType = LocalTelemetryTypography.current
    val dash = stringResource(R.string.value_placeholder_dash)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.livePisteHud != null || state.liveCurrentRun != null) {
            LivePisteHudCard(
                piste = state.livePisteHud,
                currentRun = state.liveCurrentRun
            )
        }

        BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (state.hasValidGpsFix) state.currentSpeed.numericText else dash,
                    style = telemetryType.heroLiveSpeed,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.hasValidGpsFix) {
                    Text(
                        text = stringResource(state.currentSpeed.unitResId),
                        style = telemetryType.heroLiveUnit,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp, bottom = 12.dp)
                    )
                }
            }
        }

        BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_vertical_drop),
                    valueText = state.verticalDrop.numericText,
                    unitText = stringResource(state.verticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = state.skiDistance.numericText,
                    unitText = stringResource(state.skiDistance.unitResId),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.heartRateBpm != null || state.isHrSensorPaired) {
            LiveHeartRateHudChip(heartRateBpm = state.heartRateBpm)
        }
    }
}

@Composable
private fun LiftHudBody(state: LiveTrackingUiState) {
    val telemetryType = LocalTelemetryTypography.current
    val dash = stringResource(R.string.value_placeholder_dash)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HudStateChip(
            label = stringResource(R.string.state_badge_lift),
            containerColor = SignalAmber,
            contentColor = OnSignalAmber
        )

        if (state.livePisteHud != null) {
            LivePisteHudCard(
                piste = state.livePisteHud,
                currentRun = null
            )
        }

        val card = state.lastRunCard
        if (card != null) {
            LastRunHeroCard(card = card)
        } else {
            BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 28.dp)) {
                Text(
                    text = stringResource(R.string.hud_lift_no_run_yet),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        DayTotalsCard(state = state)

        BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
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
                if (state.heartRateBpm != null || state.isHrSensorPaired) {
                    LiveHeartRateHudChip(heartRateBpm = state.heartRateBpm)
                }
            }
        }
    }
}

@Composable
private fun QueueHudBody(state: LiveTrackingUiState) {
    val telemetryType = LocalTelemetryTypography.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HudStateChip(
            label = stringResource(R.string.state_badge_queue),
            containerColor = QueueViolet,
            contentColor = OnQueueViolet
        )

        if (state.livePisteHud != null) {
            LivePisteHudCard(
                piste = state.livePisteHud,
                currentRun = null
            )
        }

        BentoCard(
            borderColor = QueueViolet.copy(alpha = 0.7f),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.hud_queue_title),
                style = MaterialTheme.typography.labelLarge,
                color = QueueViolet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = state.queueElapsedText,
                style = telemetryType.heroLiveSpeed,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }

        state.lastRunCard?.let { LastRunHeroCard(card = it) }

        DayTotalsCard(state = state)

        if (state.heartRateBpm != null || state.isHrSensorPaired) {
            LiveHeartRateHudChip(heartRateBpm = state.heartRateBpm)
        }
    }
}

@Composable
private fun LiveHeartRateHudChip(heartRateBpm: Int?) {
    val valueText = heartRateBpm?.let { bpm ->
        stringResource(R.string.tracking_hr_bpm_format, bpm)
    } ?: stringResource(R.string.tracking_hr_waiting_short)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = RescueRedContainer,
        border = BorderStroke(1.dp, RescueRed.copy(alpha = 0.7f))
    ) {
        Text(
            text = "♥ $valueText",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = RescueRed,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun DayTotalsCard(state: LiveTrackingUiState) {
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)

    BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        if (columns >= 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = state.skiDistance.numericText,
                    unitText = stringResource(state.skiDistance.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_vertical_drop),
                    valueText = state.verticalDrop.numericText,
                    unitText = stringResource(state.verticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_runs),
                    valueText = state.runCountNumber.toString(),
                    accentColor = SignalAmber,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(0.7f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = state.skiDistance.numericText,
                        unitText = stringResource(state.skiDistance.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_vertical_drop),
                        valueText = state.verticalDrop.numericText,
                        unitText = stringResource(state.verticalDrop.unitResId),
                        accentColor = AlpineGreen,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                }
                BentoHairlineDivider()
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_runs),
                    valueText = state.runCountNumber.toString(),
                    accentColor = SignalAmber,
                    valueStyle = telemetryType.bentoKpiValue
                )
            }
        }
    }
}

@Composable
private fun LastRunHeroCard(card: LastRunCardUi) {
    val telemetryType = LocalTelemetryTypography.current
    val hasBadge = card.badge != RunBadge.NONE

    BentoCard(
        borderColor = if (hasBadge) SignalAmber.copy(alpha = 0.8f) else BorderSubtle,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.title.asString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (hasBadge) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SignalAmber,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (card.badge == RunBadge.PERSONAL_RECORD) {
                                R.string.hud_badge_personal_record
                            } else {
                                R.string.hud_badge_day_best
                            }
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = OnSignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

        val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)
        if (columns >= 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = card.distance.numericText,
                    unitText = stringResource(card.distance.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_max_speed),
                    valueText = card.maxSpeed.numericText,
                    unitText = stringResource(card.maxSpeed.unitResId),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1.1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_vertical_drop),
                    valueText = card.verticalDrop.numericText,
                    unitText = stringResource(card.verticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = card.distance.numericText,
                        unitText = stringResource(card.distance.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_max_speed),
                        valueText = card.maxSpeed.numericText,
                        unitText = stringResource(card.maxSpeed.unitResId),
                        accentColor = GlacierCyan,
                        valueColor = GlacierCyan,
                        valueStyle = telemetryType.bentoKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                }
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_vertical_drop),
                    valueText = card.verticalDrop.numericText,
                    unitText = stringResource(card.verticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun HudStateChip(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(containerColor)
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = containerColor
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
