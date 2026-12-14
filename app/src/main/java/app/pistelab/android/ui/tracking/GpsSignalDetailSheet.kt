package app.pistelab.android.ui.tracking

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.GpsOff
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SatelliteAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.data.sensor.BleHrConnectionStatus
import app.pistelab.android.data.sensor.GnssConstellationCounts
import app.pistelab.android.data.sensor.GpsSignalQuality
import app.pistelab.android.data.sensor.NetworkConnectionType
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GpsSignalDetailSheet(
    diagnostics: GpsDiagnosticsUiState,
    onRefreshClick: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit
) {
    val context = LocalContext.current
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    val qualityColor = when {
        !diagnostics.isGpsProviderEnabled || !diagnostics.hasLocationPermission -> RescueRed
        diagnostics.gpsQuality == GpsSignalQuality.EXCELLENT ||
            diagnostics.gpsQuality == GpsSignalQuality.SIMULATED -> AlpineGreen
        diagnostics.gpsQuality == GpsSignalQuality.GOOD -> GlacierCyan
        diagnostics.gpsQuality == GpsSignalQuality.POOR -> SignalAmber
        else -> IdleSlate
    }

    val qualityLabel = when {
        !diagnostics.isGpsProviderEnabled && !diagnostics.isSimulation ->
            stringResource(R.string.gps_detail_provider_off)
        !diagnostics.hasLocationPermission && !diagnostics.isSimulation ->
            stringResource(R.string.gps_detail_permission_denied)
        diagnostics.gpsQuality == GpsSignalQuality.EXCELLENT ->
            stringResource(R.string.gps_quality_excellent)
        diagnostics.gpsQuality == GpsSignalQuality.GOOD ->
            stringResource(R.string.gps_quality_good)
        diagnostics.gpsQuality == GpsSignalQuality.POOR ->
            stringResource(R.string.gps_quality_poor)
        diagnostics.gpsQuality == GpsSignalQuality.SIMULATED ->
            stringResource(R.string.gps_quality_simulated)
        else -> stringResource(R.string.gps_quality_searching)
    }

    val headerIcon = when {
        !diagnostics.isGpsProviderEnabled && !diagnostics.isSimulation -> Icons.Outlined.GpsOff
        diagnostics.hasValidGpsFix -> Icons.Outlined.GpsFixed
        else -> Icons.Outlined.GpsNotFixed
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(
                start = PisteLabDimens.ScreenHorizontalPadding,
                end = PisteLabDimens.ScreenHorizontalPadding,
                bottom = 24.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Signal status icon, title, quality badge + L1/L5 chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(qualityColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = qualityColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gps_detail_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(qualityColor)
                    )
                    Text(
                        text = qualityLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = qualityColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (diagnostics.isDualFrequencyL1L5) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AlpineGreen.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.gps_detail_band_l1_l5_short),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AlpineGreen,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // Card 1: GNSS Signal & Satellites
        BentoCard(
            containerColor = SurfaceCard,
            borderColor = BorderSubtle,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeaderRow(
                    icon = Icons.Outlined.SatelliteAlt,
                    title = stringResource(R.string.gps_detail_section_gnss),
                    tint = GlacierCyan
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CompactDiagnosticMetric(
                        label = stringResource(R.string.gps_detail_horizontal_accuracy),
                        value = diagnostics.horizontalAccuracyText?.asString() ?: dash,
                        valueColor = qualityColor,
                        modifier = Modifier.weight(1f)
                    )
                    CompactDiagnosticMetric(
                        label = stringResource(R.string.gps_detail_vertical_accuracy),
                        value = diagnostics.verticalAccuracyText?.asString() ?: dash,
                        valueColor = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                BentoHairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val satValue = if (diagnostics.satellitesUsed > 0 || diagnostics.satellitesVisible > 0) {
                        stringResource(
                            R.string.gps_detail_satellites_ratio_format,
                            diagnostics.satellitesUsed,
                            diagnostics.satellitesVisible
                        )
                    } else {
                        dash
                    }
                    CompactDiagnosticMetric(
                        label = stringResource(R.string.gps_detail_satellites),
                        value = satValue,
                        valueColor = if (diagnostics.satellitesUsed >= 8) AlpineGreen else TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    val cn0Text = diagnostics.meanCn0DbHz?.let {
                        GpsDiagnosticsFormatter.formatCn0DbHz(it)
                    } ?: dash
                    CompactDiagnosticMetric(
                        label = stringResource(R.string.gps_detail_signal_strength),
                        value = cn0Text,
                        valueColor = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                val cn0Fraction = GpsDiagnosticsFormatter.cn0StrengthFraction(diagnostics.meanCn0DbHz)
                if (diagnostics.meanCn0DbHz != null) {
                    LinearProgressIndicator(
                        progress = { cn0Fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = qualityColor,
                        trackColor = BorderSubtle
                    )
                }

                val frequencyText = when {
                    diagnostics.isDualFrequencyL1L5 -> stringResource(R.string.gps_detail_band_dual)
                    diagnostics.satellitesUsed > 0 -> stringResource(R.string.gps_detail_band_single)
                    else -> dash
                }
                val fixAgeText = when (val age = diagnostics.fixAgeSeconds) {
                    null -> dash
                    in 0L..2L -> stringResource(R.string.gps_detail_fix_live)
                    else -> stringResource(R.string.gps_detail_fix_age_seconds, age.toInt())
                }

                DiagnosticKeyValueRow(
                    label = stringResource(R.string.gps_detail_frequency_band),
                    value = frequencyText,
                    valueColor = if (diagnostics.isDualFrequencyL1L5) AlpineGreen else TextPrimary
                )
                DiagnosticKeyValueRow(
                    label = stringResource(R.string.gps_detail_last_fix),
                    value = fixAgeText,
                    valueColor = if ((diagnostics.fixAgeSeconds ?: Long.MAX_VALUE) <= 5L) {
                        AlpineGreen
                    } else {
                        TextPrimary
                    }
                )

                val constellationItems = buildConstellationChips(diagnostics.constellations)
                if (constellationItems.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        constellationItems.forEach { (name, count) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = GlacierCyan.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.32f))
                            ) {
                                Text(
                                    text = "$name $count",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GlacierCyan,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Position, Elevation & Movement
        BentoCard(
            containerColor = SurfaceCard,
            borderColor = BorderSubtle,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeaderRow(
                    icon = Icons.Outlined.Speed,
                    title = stringResource(R.string.gps_detail_section_position),
                    tint = AlpineGreen
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.gps_detail_coordinates),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = diagnostics.formattedCoordinates ?: dash,
                            style = telemetryType.secondaryKpiValue,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val coords = diagnostics.formattedCoordinates
                    if (coords != null) {
                        val copiedToast = stringResource(R.string.gps_detail_coords_copied)
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("GPS", coords))
                                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.gps_detail_copy_coords),
                                tint = GlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                BentoHairlineDivider()

                val altText = if (diagnostics.hasValidAltitudeFix) {
                    diagnostics.altitude.toUiText().asString()
                } else {
                    dash
                }
                val altSourceLabel = when (diagnostics.altitudeSource) {
                    AltitudeSourceKind.BAROMETER_FUSED -> stringResource(R.string.gps_detail_alt_source_baro_gps)
                    AltitudeSourceKind.NATIVE_MSL_GPS -> stringResource(R.string.gps_detail_alt_source_msl)
                    AltitudeSourceKind.GEOID_GPS -> stringResource(R.string.gps_detail_alt_source_geoid)
                    AltitudeSourceKind.NONE -> dash
                }
                DiagnosticKeyValueRow(
                    label = stringResource(R.string.tracking_metric_altitude),
                    value = if (diagnostics.hasValidAltitudeFix) "$altText · $altSourceLabel" else dash
                )

                val speedAndBearing = buildString {
                    append(diagnostics.currentSpeed.toUiText().asString())
                    diagnostics.bearingDeg?.let { deg ->
                        append(" · ")
                        append(GpsDiagnosticsFormatter.formatBearingWithCardinal(deg))
                    }
                }
                DiagnosticKeyValueRow(
                    label = stringResource(R.string.gps_detail_speed_bearing),
                    value = if (diagnostics.hasValidGpsFix) speedAndBearing else dash
                )
            }
        }

        // Card 3: Sensors & Connections
        BentoCard(
            containerColor = SurfaceCard,
            borderColor = BorderSubtle,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeaderRow(
                    icon = Icons.Outlined.Bluetooth,
                    title = stringResource(R.string.gps_detail_section_connections),
                    tint = GlacierCyan
                )

                val gpsStatusValue = when {
                    !diagnostics.isGpsProviderEnabled -> stringResource(R.string.gps_detail_provider_off)
                    diagnostics.hasFineLocationPermission -> stringResource(R.string.gps_detail_permission_precise)
                    diagnostics.hasLocationPermission -> stringResource(R.string.gps_detail_permission_coarse)
                    else -> stringResource(R.string.gps_detail_permission_denied)
                }
                val gpsStatusColor = when {
                    !diagnostics.isGpsProviderEnabled || !diagnostics.hasLocationPermission -> RescueRed
                    diagnostics.hasFineLocationPermission -> AlpineGreen
                    else -> SignalAmber
                }
                ConnectionStatusRow(
                    icon = Icons.Outlined.GpsFixed,
                    label = stringResource(R.string.gps_detail_conn_gps_receiver),
                    status = gpsStatusValue,
                    statusColor = gpsStatusColor
                )

                val baroStatus = when {
                    !diagnostics.hasBarometerSensor -> stringResource(R.string.gps_detail_not_available)
                    diagnostics.pressureHpa != null -> GpsDiagnosticsFormatter.formatPressureHpa(diagnostics.pressureHpa)
                    else -> stringResource(R.string.gps_detail_available)
                }
                ConnectionStatusRow(
                    icon = Icons.Outlined.Speed,
                    label = stringResource(R.string.gps_detail_conn_barometer),
                    status = baroStatus,
                    statusColor = if (diagnostics.hasBarometerSensor) AlpineGreen else TextSecondary
                )

                val (netIcon, netLabel, netColor) = when (diagnostics.networkType) {
                    NetworkConnectionType.WIFI -> Triple(
                        Icons.Outlined.Wifi,
                        stringResource(R.string.gps_detail_net_wifi),
                        AlpineGreen
                    )
                    NetworkConnectionType.CELLULAR -> Triple(
                        Icons.Outlined.SignalCellularAlt,
                        stringResource(R.string.gps_detail_net_cellular),
                        GlacierCyan
                    )
                    NetworkConnectionType.OTHER -> Triple(
                        Icons.Outlined.Wifi,
                        stringResource(R.string.gps_detail_net_online),
                        GlacierCyan
                    )
                    NetworkConnectionType.OFFLINE -> Triple(
                        Icons.Outlined.WifiOff,
                        stringResource(R.string.gps_detail_net_offline),
                        SignalAmber
                    )
                }
                ConnectionStatusRow(
                    icon = netIcon,
                    label = stringResource(R.string.gps_detail_conn_network),
                    status = netLabel,
                    statusColor = netColor
                )

                val bpmUnit = stringResource(R.string.unit_bpm)
                val hrStatus = when {
                    diagnostics.bleHrStatus == BleHrConnectionStatus.CONNECTED -> {
                        val name = diagnostics.bleHrDeviceName
                        val bpm = diagnostics.bleHrBpm
                        when {
                            bpm != null && !name.isNullOrBlank() -> "$name · $bpm $bpmUnit"
                            bpm != null -> "$bpm $bpmUnit"
                            !name.isNullOrBlank() -> name
                            else -> stringResource(R.string.gps_detail_connected)
                        }
                    }
                    diagnostics.bleHrStatus == BleHrConnectionStatus.CONNECTING ->
                        stringResource(R.string.gps_detail_connecting)
                    diagnostics.isBleHrPaired -> stringResource(R.string.gps_detail_paired_standby)
                    else -> stringResource(R.string.gps_detail_disconnected)
                }
                val hrColor = when {
                    diagnostics.bleHrStatus == BleHrConnectionStatus.CONNECTED -> AlpineGreen
                    diagnostics.bleHrStatus == BleHrConnectionStatus.CONNECTING -> GlacierCyan
                    else -> TextSecondary
                }
                ConnectionStatusRow(
                    icon = Icons.Outlined.FavoriteBorder,
                    label = stringResource(R.string.gps_detail_conn_ble_hr),
                    status = hrStatus,
                    statusColor = hrColor
                )

                val wearStatus = when {
                    diagnostics.isWearConnected -> {
                        val watchName = diagnostics.wearNodeName
                            ?: stringResource(R.string.gps_detail_connected)
                        val bpm = diagnostics.wearHeartRateBpm
                        if (bpm != null) "$watchName · $bpm $bpmUnit" else watchName
                    }
                    diagnostics.isWearApiAvailable -> stringResource(R.string.gps_detail_disconnected)
                    else -> stringResource(R.string.gps_detail_not_available)
                }
                ConnectionStatusRow(
                    icon = Icons.Outlined.Watch,
                    label = stringResource(R.string.gps_detail_conn_wear_os),
                    status = wearStatus,
                    statusColor = if (diagnostics.isWearConnected) AlpineGreen else TextSecondary
                )

                val groupStatus = if (!diagnostics.activeGroupRoomCode.isNullOrBlank()) {
                    stringResource(
                        R.string.gps_detail_group_active_format,
                        diagnostics.activeGroupRoomCode,
                        diagnostics.groupPeerCount
                    )
                } else {
                    stringResource(R.string.gps_detail_group_inactive)
                }
                ConnectionStatusRow(
                    icon = Icons.Outlined.Groups,
                    label = stringResource(R.string.gps_detail_conn_group),
                    status = groupStatus,
                    statusColor = if (!diagnostics.activeGroupRoomCode.isNullOrBlank()) GlacierCyan else TextSecondary
                )
            }
        }

        // Contextual primary action if GPS hardware is OFF or fine permission is missing
        if (!diagnostics.isGpsProviderEnabled && !diagnostics.isSimulation) {
            Button(
                onClick = onOpenLocationSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.gps_detail_action_open_location_settings),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (!diagnostics.hasFineLocationPermission && !diagnostics.isSimulation) {
            Button(
                onClick = onRequestLocationPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.GpsFixed,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.tracking_permission_grant_action),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Always-available Refresh button
        OutlinedButton(
            onClick = onRefreshClick,
            enabled = !diagnostics.isRefreshing,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.55f))
        ) {
            if (diagnostics.isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = GlacierCyan
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.gps_detail_action_refresh),
                style = MaterialTheme.typography.titleSmall,
                color = GlacierCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    icon: ImageVector,
    title: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactDiagnosticMetric(
    label: String,
    value: String,
    valueColor: Color,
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
        Text(
            text = value,
            style = telemetryType.secondaryKpiValue,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DiagnosticKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ConnectionStatusRow(
    icon: ImageVector,
    label: String,
    status: String,
    statusColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = statusColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun buildConstellationChips(counts: GnssConstellationCounts): List<Pair<String, Int>> {
    return buildList {
        if (counts.gps > 0) add("GPS" to counts.gps)
        if (counts.galileo > 0) add("Galileo" to counts.galileo)
        if (counts.glonass > 0) add("GLONASS" to counts.glonass)
        if (counts.beidou > 0) add("BeiDou" to counts.beidou)
        if (counts.qzss > 0) add("QZSS" to counts.qzss)
    }
}
