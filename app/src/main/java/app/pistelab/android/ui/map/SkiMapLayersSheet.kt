package app.pistelab.android.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.remote.status.LiveStatusPreferences
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private val SWATCH_LIFT_DASH_EFFECT: PathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapBasemapPickerButton(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val selectedStyle by MapLibreInitializer.selectedBaseStyle.collectAsStateWithLifecycle()
    val is3dPitchEnabled by MapLibreInitializer.is3dPitchEnabled.collectAsStateWithLifecycle()
    val isRadarEnabled by MapLibreInitializer.radarOverlayEnabled.collectAsStateWithLifecycle()

    val entryPoint = remember(context) {
        runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                SkiMapDependenciesEntryPoint::class.java
            )
        }.getOrNull()
    }
    val userPreferencesFlow = remember(entryPoint) {
        entryPoint?.userPreferencesRepository()?.userPreferences ?: flowOf(UserPreferences())
    }
    val userPreferences by userPreferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())

    val liveStatusPrefsFlow = remember(entryPoint) {
        entryPoint?.liveStatusPreferencesRepository()?.preferences ?: flowOf(LiveStatusPreferences())
    }
    val liveStatusPrefs by liveStatusPrefsFlow.collectAsStateWithLifecycle(initialValue = LiveStatusPreferences())

    var showPicker by rememberSaveable { mutableStateOf(false) }

    val hasActiveLayer = selectedStyle != SkiMapBaseStyle.WINTER_LIGHT ||
        is3dPitchEnabled ||
        (isRadarEnabled && userPreferences.showWeatherInfo)

    FloatingMapCircleButton(
        icon = Icons.Outlined.Layers,
        contentDescription = stringResource(R.string.map_layers_sheet_title),
        isActive = hasActiveLayer,
        onClick = { showPicker = true },
        modifier = modifier
    )

    if (showPicker) {
        MapLayersBottomSheet(
            selectedStyle = selectedStyle,
            is3dPitchEnabled = is3dPitchEnabled,
            isLiveStatusEnabled = liveStatusPrefs.showStatusOverlayOnMap,
            showWeatherRadarOption = userPreferences.showWeatherInfo,
            isRadarEnabled = isRadarEnabled,
            onSelectStyle = { chosen ->
                MapLibreInitializer.selectBaseStyle(context, chosen)
            },
            onToggle3dPitch = { enabled ->
                MapLibreInitializer.set3dPitchEnabled(context, enabled)
            },
            onToggleLiveStatus = { enabled ->
                coroutineScope.launch {
                    entryPoint?.liveStatusPreferencesRepository()?.setShowStatusOverlayOnMap(enabled)
                }
            },
            onToggleRadar = { enabled ->
                MapLibreInitializer.setRadarOverlayEnabled(enabled)
            },
            onDismiss = { showPicker = false }
        )
    }
}

private data class BasemapOptionItem(
    val style: SkiMapBaseStyle,
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int
)

private val BASEMAP_OPTIONS = listOf(
    BasemapOptionItem(
        style = SkiMapBaseStyle.WINTER_LIGHT,
        icon = Icons.Outlined.DownhillSkiing,
        titleRes = R.string.map_style_winter_light,
        descRes = R.string.map_style_winter_light_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.WINTER_DARK,
        icon = Icons.Outlined.DarkMode,
        titleRes = R.string.map_style_winter_dark,
        descRes = R.string.map_style_winter_dark_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.SATELLITE,
        icon = Icons.Outlined.Public,
        titleRes = R.string.map_style_satellite,
        descRes = R.string.map_style_satellite_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.STANDARD_OSM,
        icon = Icons.Outlined.Map,
        titleRes = R.string.map_style_osm,
        descRes = R.string.map_style_osm_desc
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MapLayersBottomSheet(
    selectedStyle: SkiMapBaseStyle,
    is3dPitchEnabled: Boolean,
    isLiveStatusEnabled: Boolean,
    showWeatherRadarOption: Boolean,
    isRadarEnabled: Boolean,
    onSelectStyle: (SkiMapBaseStyle) -> Unit,
    onToggle3dPitch: (Boolean) -> Unit,
    onToggleLiveStatus: (Boolean) -> Unit,
    onToggleRadar: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceElevated,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.map_layers_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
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

            // Section 1: Base Map 2x2 Visual Preview Cards
            Text(
                text = stringResource(R.string.map_layers_basemap_section),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BASEMAP_OPTIONS.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            val isSelected = item.style == selectedStyle
                            BasemapVisualPreviewCard(
                                item = item,
                                isSelected = isSelected,
                                onClick = { onSelectStyle(item.style) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle)

            // Section 2: Overlays & Terrain Switches
            Text(
                text = stringResource(R.string.map_layers_overlays_section),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MapLayerOverlayToggleRow(
                    icon = Icons.Outlined.Terrain,
                    title = stringResource(R.string.map_layers_3d_terrain_title),
                    subtitle = stringResource(R.string.map_layers_3d_terrain_subtitle),
                    checked = is3dPitchEnabled,
                    onCheckedChange = onToggle3dPitch
                )

                MapLayerOverlayToggleRow(
                    icon = Icons.Outlined.Sensors,
                    title = stringResource(R.string.map_layers_live_status_title),
                    subtitle = stringResource(R.string.map_layers_live_status_subtitle),
                    checked = isLiveStatusEnabled,
                    onCheckedChange = onToggleLiveStatus
                )

                if (showWeatherRadarOption) {
                    MapLayerOverlayToggleRow(
                        icon = Icons.Outlined.Radar,
                        title = stringResource(R.string.map_layers_radar_title),
                        subtitle = stringResource(R.string.map_layers_radar_subtitle),
                        checked = isRadarEnabled,
                        onCheckedChange = onToggleRadar
                    )
                }
            }
        }
    }
}

@Composable
private fun MapLayerOverlayToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) GlacierCyan.copy(alpha = 0.5f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) GlacierCyan else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PisteLabSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun BasemapVisualPreviewCard(
    item: BasemapOptionItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) GlacierCyan.copy(alpha = 0.14f) else SurfaceElevated,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) GlacierCyan else BorderSubtle
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp))
            ) {
                BasemapVisualSwatch(
                    style = item.style,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (isSelected) Color(0xFF00E5FF) else Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(item.titleRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) GlacierCyan else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(item.descRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BasemapVisualSwatch(
    style: SkiMapBaseStyle,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height

            val bgBrush = when (style) {
                SkiMapBaseStyle.WINTER_LIGHT -> Brush.linearGradient(
                    colors = listOf(Color(0xFFEEF4FA), Color(0xFFD6E4F0))
                )
                SkiMapBaseStyle.WINTER_DARK -> Brush.linearGradient(
                    colors = listOf(Color(0xFF0C1524), Color(0xFF162235))
                )
                SkiMapBaseStyle.SATELLITE -> Brush.linearGradient(
                    colors = listOf(Color(0xFF1F382B), Color(0xFF2D4337), Color(0xFF6B7B85))
                )
                SkiMapBaseStyle.STANDARD_OSM -> Brush.linearGradient(
                    colors = listOf(Color(0xFFF2EFE9), Color(0xFFDCE8CE))
                )
            }

            val ridgePath = Path().apply {
                moveTo(0f, h * 0.72f)
                lineTo(w * 0.28f, h * 0.30f)
                lineTo(w * 0.56f, h * 0.62f)
                lineTo(w * 0.80f, h * 0.24f)
                lineTo(w, h * 0.54f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            val ridgeFill = when (style) {
                SkiMapBaseStyle.WINTER_LIGHT -> Color(0xFFCBD9E8).copy(alpha = 0.55f)
                SkiMapBaseStyle.WINTER_DARK -> Color(0xFF1E2D45).copy(alpha = 0.70f)
                SkiMapBaseStyle.SATELLITE -> Color(0xFFCBD5E1).copy(alpha = 0.38f)
                SkiMapBaseStyle.STANDARD_OSM -> Color(0xFFC6DFB3).copy(alpha = 0.72f)
            }

            val contourColor = when (style) {
                SkiMapBaseStyle.WINTER_LIGHT,
                SkiMapBaseStyle.STANDARD_OSM -> Color(0xFF64748B).copy(alpha = 0.28f)
                SkiMapBaseStyle.WINTER_DARK,
                SkiMapBaseStyle.SATELLITE -> Color(0xFF94A3B8).copy(alpha = 0.24f)
            }
            val contoursPath = Path().apply {
                for (i in 1..3) {
                    val y = h * (0.24f * i)
                    moveTo(0f, y + h * 0.08f)
                    quadraticTo(w * 0.35f, y - h * 0.10f, w * 0.68f, y + h * 0.06f)
                    quadraticTo(w * 0.86f, y + h * 0.12f, w, y - h * 0.04f)
                }
            }
            val contourStroke = Stroke(width = 1.1.dp.toPx())
            val pisteStroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)

            val bluePiste = Path().apply {
                moveTo(w * 0.16f, h * 0.18f)
                cubicTo(w * 0.34f, h * 0.36f, w * 0.24f, h * 0.64f, w * 0.46f, h * 0.84f)
            }
            val redPiste = Path().apply {
                moveTo(w * 0.78f, h * 0.20f)
                cubicTo(w * 0.64f, h * 0.40f, w * 0.72f, h * 0.60f, w * 0.54f, h * 0.84f)
            }
            val liftColor = if (style.isDarkTheme) {
                Color(0xFFFFB300).copy(alpha = 0.85f)
            } else {
                Color(0xFF334155)
            }
            val liftStrokePx = 1.6.dp.toPx()

            onDrawBehind {
                drawRect(brush = bgBrush)
                drawPath(path = ridgePath, color = ridgeFill)
                drawPath(path = contoursPath, color = contourColor, style = contourStroke)
                drawPath(path = bluePiste, color = Color(0xFF3B82F6), style = pisteStroke)
                drawPath(path = redPiste, color = Color(0xFFEF4444), style = pisteStroke)
                drawLine(
                    color = liftColor,
                    start = Offset(w * 0.48f, h * 0.84f),
                    end = Offset(w * 0.78f, h * 0.20f),
                    strokeWidth = liftStrokePx,
                    pathEffect = SWATCH_LIFT_DASH_EFFECT
                )
            }
        }
    )
}
