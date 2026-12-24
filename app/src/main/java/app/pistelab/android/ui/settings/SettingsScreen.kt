package app.pistelab.android.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.PisteLabConfig
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.components.StravaCredentialsSetupDialog
import app.pistelab.android.ui.components.rememberApkInstallTrigger
import app.pistelab.android.ui.health.HealthConnectSettingsSectionCard
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenBatteryCheck: () -> Unit = {},
    onOpenSetupGuide: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    LaunchedEffect(configuration) {
        viewModel.syncSelectedLanguageFromPlatform()
    }

    LaunchedEffect(Unit) {
        viewModel.refreshOfflinePacks()
        viewModel.refreshHealthConnectStatus()
    }

    LaunchedEffect(viewModel, context) {
        viewModel.oauthLaunchUrls.collect { url ->
            launchStravaCustomTab(context, url)
        }
    }

    val simulatorPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val granted = grantMap[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grantMap[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            viewModel.hasLocationPermission()
        if (granted) {
            viewModel.onSetDebugSimulationEnabled(true)
        }
    }

    val blePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            grantMap[Manifest.permission.BLUETOOTH_SCAN] == true &&
                grantMap[Manifest.permission.BLUETOOTH_CONNECT] == true
        } else {
            grantMap[Manifest.permission.ACCESS_FINE_LOCATION] == true
        }
        if (granted) {
            viewModel.onStartBleHrScan()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        viewModel.onExportSeasonBackupToUri(uri)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.onRestoreSeasonBackupFromUri(uri)
    }

    var showInstallPermissionHint by rememberSaveable { mutableStateOf(false) }
    var installLaunchFailed by rememberSaveable { mutableStateOf(false) }
    val launchApkInstall = rememberApkInstallTrigger(
        installer = viewModel.updateInstaller,
        onPermissionHintChanged = { showInstallPermissionHint = it },
        onInstallLaunchFailed = { installLaunchFailed = true }
    )

    val healthConnectPermissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.healthConnectPermissionContract()
    ) { granted ->
        viewModel.onHealthConnectPermissionsResult(granted)
    }

    var expandedGroup by rememberSaveable { mutableStateOf<Int?>(0) }
    var scrollToGroupToken by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    // Plain IntArray avoids Snapshot state writes on every frame during 200 ms accordion animations
    val groupTopPositions = remember { IntArray(5) }

    val toggleGroup: (Int) -> Unit = { groupIndex ->
        val opening = expandedGroup != groupIndex
        expandedGroup = if (opening) groupIndex else null
        if (opening) {
            scrollToGroupToken += 1
        }
    }

    LaunchedEffect(scrollToGroupToken) {
        if (scrollToGroupToken == 0) return@LaunchedEffect
        val targetGroup = expandedGroup ?: return@LaunchedEffect
        // Wait for the previous group's collapse animation to finish so the newly opened
        // group's Y offset inside the Column is final before scrolling to its top.
        delay(220L)
        withFrameNanos { }
        val targetY = groupTopPositions.getOrElse(targetGroup) { 0 }.coerceAtLeast(0)
        scrollState.animateScrollTo(targetY)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
            .verticalScroll(scrollState)
            .padding(
                horizontal = PisteLabDimens.ScreenHorizontalPadding,
                vertical = PisteLabDimens.ScreenVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
    ) {
        Text(
            text = state.title.asString(),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Group 1 — Map & Display (expanded by default)
        SettingsCategoryGroupCard(
            icon = Icons.Outlined.Map,
            title = stringResource(R.string.settings_group_map_display_title),
            subtitle = stringResource(R.string.settings_group_map_display_subtitle),
            expanded = expandedGroup == 0,
            onToggle = { toggleGroup(0) },
            modifier = Modifier.onGloballyPositioned { coords ->
                groupTopPositions[0] = coords.positionInParent().y.roundToInt()
            }
        ) {
            Text(
                text = stringResource(R.string.settings_section_language_units),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            SettingsSectionCard(title = stringResource(R.string.settings_app_language)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.availableLanguages.forEach { option ->
                        FilterChip(
                            selected = state.selectedLanguageTag == option.languageTag,
                            onClick = { viewModel.onSelectLanguage(option.languageTag) },
                            label = {
                                Text(
                                    text = option.label.asString(),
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
            }

            SettingsSectionCard(title = stringResource(R.string.settings_measurement_system)) {
                SettingsRadioRow(
                    label = stringResource(R.string.settings_units_system_default),
                    selected = state.measurementSystem == MeasurementSystem.SYSTEM_DEFAULT,
                    onClick = { viewModel.onSelectMeasurementSystem(MeasurementSystem.SYSTEM_DEFAULT) }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.settings_units_metric),
                    selected = state.measurementSystem == MeasurementSystem.METRIC,
                    onClick = { viewModel.onSelectMeasurementSystem(MeasurementSystem.METRIC) }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.settings_units_imperial),
                    selected = state.measurementSystem == MeasurementSystem.IMPERIAL,
                    onClick = { viewModel.onSelectMeasurementSystem(MeasurementSystem.IMPERIAL) }
                )
            }

            // Appearance: System | Dark | Light
            SettingsSectionCard(title = stringResource(R.string.settings_theme_title)) {
                SettingsRadioRow(
                    label = stringResource(R.string.settings_theme_system),
                    selected = state.themeMode == ThemeMode.SYSTEM,
                    onClick = { viewModel.onSelectThemeMode(ThemeMode.SYSTEM) }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.settings_theme_dark),
                    selected = state.themeMode == ThemeMode.DARK,
                    onClick = { viewModel.onSelectThemeMode(ThemeMode.DARK) }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.settings_theme_light),
                    selected = state.themeMode == ThemeMode.LIGHT,
                    onClick = { viewModel.onSelectThemeMode(ThemeMode.LIGHT) }
                )
                Text(
                    text = stringResource(R.string.settings_theme_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Display Font & Telemetry Size (S / M / L) with Live Bento Preview
            DisplayFontScaleCard(
                selectedScale = state.displayFontScale,
                previewSpeed = state.previewSpeed,
                previewDistance = state.previewDistance,
                previewDrop = state.previewDrop,
                onSelectScale = viewModel::onSelectDisplayFontScale
            )

            // Mountain Data Visibility toggles (Weather, Avalanche, Lifts, Pistes)
            Text(
                text = stringResource(R.string.settings_section_mountain_display),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            SettingsSectionCard {
                Text(
                    text = stringResource(R.string.settings_mountain_display_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.live_status_map_overlay_toggle),
                    checked = state.showStatusOverlayOnMap,
                    onCheckedChange = viewModel::onToggleShowStatusOverlayOnMap
                )
                BentoHairlineDivider()
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_show_weather_info),
                    checked = state.showWeatherInfo,
                    onCheckedChange = viewModel::onToggleShowWeatherInfo
                )
                BentoHairlineDivider()
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_show_avalanche_info),
                    checked = state.showAvalancheInfo,
                    onCheckedChange = viewModel::onToggleShowAvalancheInfo
                )
                BentoHairlineDivider()
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_show_lift_status),
                    checked = state.showLiftStatus,
                    onCheckedChange = viewModel::onToggleShowLiftStatus
                )
                BentoHairlineDivider()
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_show_piste_status),
                    checked = state.showPisteStatus,
                    onCheckedChange = viewModel::onToggleShowPisteStatus
                )
            }

            // Advanced display options (slope unit, piste color scheme) collapsed by default
            var showAdvancedDisplay by rememberSaveable { mutableStateOf(false) }
            Surface(
                onClick = { showAdvancedDisplay = !showAdvancedDisplay },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_advanced_display_toggle),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = if (showAdvancedDisplay) {
                            Icons.Outlined.ExpandLess
                        } else {
                            Icons.Outlined.ExpandMore
                        },
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showAdvancedDisplay) {
                SettingsSectionCard(title = stringResource(R.string.settings_slope_unit)) {
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_slope_degrees),
                        selected = state.slopeUnit == SlopeUnit.DEGREES,
                        onClick = { viewModel.onSelectSlopeUnit(SlopeUnit.DEGREES) }
                    )
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_slope_percent),
                        selected = state.slopeUnit == SlopeUnit.PERCENT,
                        onClick = { viewModel.onSelectSlopeUnit(SlopeUnit.PERCENT) }
                    )
                }

                SettingsSectionCard(title = stringResource(R.string.settings_piste_color_scheme)) {
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_piste_scheme_auto),
                        selected = state.pisteColorScheme == PisteColorScheme.AUTO_BY_GPS,
                        onClick = { viewModel.onSelectPisteColorScheme(PisteColorScheme.AUTO_BY_GPS) }
                    )
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_piste_scheme_europe),
                        selected = state.pisteColorScheme == PisteColorScheme.EUROPE,
                        onClick = { viewModel.onSelectPisteColorScheme(PisteColorScheme.EUROPE) }
                    )
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_piste_scheme_north_america),
                        selected = state.pisteColorScheme == PisteColorScheme.NORTH_AMERICA,
                        onClick = { viewModel.onSelectPisteColorScheme(PisteColorScheme.NORTH_AMERICA) }
                    )
                    SettingsRadioRow(
                        label = stringResource(R.string.settings_piste_scheme_japan),
                        selected = state.pisteColorScheme == PisteColorScheme.JAPAN,
                        onClick = { viewModel.onSelectPisteColorScheme(PisteColorScheme.JAPAN) }
                    )
                }
            }
        }

        // Group 2 — Tracking, Watch & Safety
        SettingsCategoryGroupCard(
            icon = Icons.Outlined.DownhillSkiing,
            title = stringResource(R.string.settings_group_tracking_safety_title),
            subtitle = stringResource(R.string.settings_group_tracking_safety_subtitle),
            expanded = expandedGroup == 1,
            onToggle = { toggleGroup(1) },
            modifier = Modifier.onGloballyPositioned { coords ->
                groupTopPositions[1] = coords.positionInParent().y.roundToInt()
            }
        ) {
            Text(
                text = stringResource(R.string.gear_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            GearLockerSectionCard(
                gearItems = state.gearItemsUi,
                onAddGearClick = viewModel::onOpenAddGearDialog,
                onEditGearClick = viewModel::onOpenEditGearDialog,
                onRecordServicedClick = viewModel::onRecordGearServiced
            )

            Text(
                text = stringResource(R.string.settings_section_audio_integrations),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            SettingsSectionCard {
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_tts_summary),
                    checked = state.ttsEnabled,
                    onCheckedChange = viewModel::onToggleTts
                )

                if (state.isTtsVoiceDataMissing) {
                    Text(
                        text = stringResource(R.string.settings_tts_missing_voice_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SignalAmber
                    )
                    OutlinedButton(
                        onClick = {
                            val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(installIntent) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        border = BorderStroke(1.dp, SignalAmber)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_tts_install_voice_button),
                            color = SignalAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                SettingsSwitchRow(
                    label = stringResource(R.string.settings_tts_fallback_english),
                    checked = state.ttsFallbackToEnglish,
                    onCheckedChange = viewModel::onToggleTtsFallbackToEnglish
                )

                BentoHairlineDivider()

                SettingsSwitchRow(
                    label = stringResource(R.string.settings_volume_keys_pause_resume),
                    checked = state.volumeKeysPauseResume,
                    onCheckedChange = viewModel::onToggleVolumeKeysPauseResume
                )
                Text(
                    text = stringResource(R.string.settings_volume_keys_pause_resume_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                SettingsCarDriveProtectionRow(
                    enabled = state.liveCarDriveProtectionEnabled,
                    onCheckedChange = viewModel::onToggleLiveCarDriveProtection
                )
            }

            SettingsWearOsSection()

            SettingsSensorsAndBatterySection(
                state = state,
                onToggleEnduranceMode = viewModel::onToggleEnduranceMode,
                onScanBleHrClick = {
                    val requiredPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        arrayOf(
                            Manifest.permission.BLUETOOTH_SCAN,
                            Manifest.permission.BLUETOOTH_CONNECT
                        )
                    } else {
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                    val allGranted = requiredPerms.all { perm ->
                        context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
                    }
                    if (allGranted) {
                        viewModel.onStartBleHrScan()
                    } else {
                        blePermissionsLauncher.launch(requiredPerms)
                    }
                },
                onStopBleHrScanClick = viewModel::onStopBleHrScan,
                onConnectDiscoveredHrClick = viewModel::onPairAndConnectHrDevice,
                onReconnectPairedHrClick = viewModel::onReconnectPairedHrDevice,
                onForgetPairedHrClick = viewModel::onDisconnectAndForgetHrDevice
            )

            SettingsBatteryProtectionCard(
                onOpenBatteryCheck = onOpenBatteryCheck,
                onOpenSetupGuide = onOpenSetupGuide
            )
        }

        // Group 3 — Backup, Offline & Integrations
        SettingsCategoryGroupCard(
            icon = Icons.Outlined.CloudSync,
            title = stringResource(R.string.settings_group_backup_integrations_title),
            subtitle = stringResource(R.string.settings_group_backup_integrations_subtitle),
            expanded = expandedGroup == 2,
            onToggle = { toggleGroup(2) },
            modifier = Modifier.onGloballyPositioned { coords ->
                groupTopPositions[2] = coords.positionInParent().y.roundToInt()
            }
        ) {
            Text(
                text = stringResource(R.string.offline_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            OfflineResortPacksSectionCard(
                packs = state.offlinePacksUi,
                onDeletePack = viewModel::onDeleteOfflinePack
            )

            val launchZipRestorePicker: () -> Unit = {
                runCatching {
                    restoreBackupLauncher.launch(
                        arrayOf("application/zip", "application/octet-stream")
                    )
                }
            }

            SettingsAutoCloudBackupSection(
                onImportZipBackupClick = launchZipRestorePicker
            )

            SettingsSeasonBackupSection(
                state = state,
                onExportBackupClick = {
                    runCatching { exportBackupLauncher.launch(viewModel.suggestedBackupFileName()) }
                },
                onRestoreBackupClick = launchZipRestorePicker
            )

            Text(
                text = stringResource(R.string.settings_section_strava),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            SettingsSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_strava_web_mode_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = AlpineGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.settings_strava_web_mode_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedButton(
                    onClick = viewModel::onConnectStravaClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_strava_connect_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                BentoHairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (state.isStravaConnected) AlpineGreen else IdleSlate)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.settings_strava_api_mode_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = state.stravaStatusText.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isStravaConnected) {
                                    AlpineGreen
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(
                        onClick = viewModel::onOpenStravaCredentialsDialog
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.strava_action_edit_api_keys),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.settings_strava_api_mode_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (state.isStravaBusy && state.stravaBusyStatusText != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                        Text(
                            text = state.stravaBusyStatusText!!.asString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlacierCyan,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.stravaErrorText != null) {
                    Text(
                        text = state.stravaErrorText!!.asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = RescueRed
                    )
                }

                if (state.isStravaConnected) {
                    OutlinedButton(
                        onClick = viewModel::onDisconnectStravaClick,
                        enabled = !state.isStravaBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        border = BorderStroke(1.dp, RescueRed)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_strava_disconnect_action),
                            color = RescueRed,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (state.isStravaConfigured) {
                    Button(
                        onClick = viewModel::onConnectStravaDirectApiClick,
                        enabled = !state.isStravaBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.settings_strava_api_authorize_action),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                BentoHairlineDivider()

                SettingsSwitchRow(
                    label = stringResource(R.string.settings_strava_always_english),
                    checked = state.stravaAlwaysEnglish,
                    onCheckedChange = viewModel::onToggleStravaAlwaysEnglish
                )

                SettingsSwitchRow(
                    label = stringResource(R.string.settings_strava_web_skip_guide),
                    checked = state.stravaWebSkipGuide,
                    onCheckedChange = viewModel::onToggleStravaWebSkipGuide
                )
            }

            HealthConnectSettingsSectionCard(
                availability = state.healthConnectAvailability,
                hasWritePermissions = state.hasHealthConnectPermissions,
                autoSyncEnabled = state.healthConnectAutoSync,
                onRequestPermissionsClick = {
                    runCatching {
                        healthConnectPermissionLauncher.launch(HealthConnectManager.REQUIRED_WRITE_PERMISSIONS)
                    }
                },
                onOpenHealthConnectOrStoreClick = {
                    val intent = viewModel.buildHealthConnectInstallOrSettingsIntent().apply {
                        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                },
                onToggleAutoSync = viewModel::onToggleHealthConnectAutoSync
            )
        }

        // Group 4 — App, Updates & Info
        SettingsCategoryGroupCard(
            icon = Icons.Outlined.Info,
            title = stringResource(R.string.settings_group_app_support_title),
            subtitle = stringResource(R.string.settings_group_app_support_subtitle),
            expanded = expandedGroup == 3,
            onToggle = { toggleGroup(3) },
            modifier = Modifier.onGloballyPositioned { coords ->
                groupTopPositions[3] = coords.positionInParent().y.roundToInt()
            }
        ) {
            if (BuildConfig.ENABLE_SELF_UPDATER) {
                SettingsAppUpdatesSection(
                    state = state,
                    showInstallPermissionHint = showInstallPermissionHint,
                    installLaunchFailed = installLaunchFailed,
                    onCheckForUpdatesClick = viewModel::onCheckForUpdatesClick,
                    onDownloadUpdateClick = { update ->
                        installLaunchFailed = false
                        showInstallPermissionHint = false
                        if (update.hasDirectApkAsset) {
                            viewModel.onStartInAppUpdateDownload(update)
                        } else {
                            viewModel.updateInstaller.openInBrowser(context, update.directApkUrl)
                        }
                    },
                    onCancelDownloadClick = {
                        installLaunchFailed = false
                        showInstallPermissionHint = false
                        viewModel.onCancelUpdateDownload()
                    },
                    onInstallUpdateClick = { apkFile, fallbackUrl ->
                        installLaunchFailed = false
                        launchApkInstall(apkFile, fallbackUrl)
                    },
                    onOpenInBrowserClick = { url ->
                        viewModel.updateInstaller.openInBrowser(context, url)
                    },
                    onOpenReleaseNotesClick = { url ->
                        viewModel.updateInstaller.openInBrowser(context, url)
                    }
                )
            } else {
                SettingsSectionCard {
                    Text(
                        text = stringResource(
                            R.string.settings_current_version_format,
                            state.appUpdateState.installedVersion
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }

            if (BuildConfig.DEBUG && state.isDebugSimulatorSupported) {
                Text(
                    text = stringResource(R.string.settings_section_developer_debug),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )

                SettingsSectionCard {
                    SettingsSwitchRow(
                        label = stringResource(R.string.settings_debug_simulate_ski_day),
                        checked = state.isDebugSimulationRunning,
                        onCheckedChange = { wantEnabled ->
                            if (!wantEnabled) {
                                viewModel.onSetDebugSimulationEnabled(false)
                            } else if (viewModel.hasLocationPermission()) {
                                viewModel.onSetDebugSimulationEnabled(true)
                            } else {
                                val perms = buildList {
                                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                simulatorPermissionsLauncher.launch(perms.toTypedArray())
                            }
                        }
                    )
                    Text(
                        text = stringResource(R.string.settings_debug_simulate_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Group 5 — Support Development (Play Billing Tip Jar on Google Play, Ko-fi/Revolut on GitHub)
        val showSupportGroup = BuildConfig.ENABLE_PLAY_TIP_JAR ||
            (PisteLabConfig.ENABLE_EXTERNAL_TIPS && BuildConfig.ENABLE_EXTERNAL_DONATIONS)
        if (showSupportGroup) {
            SettingsCategoryGroupCard(
                icon = Icons.Outlined.FavoriteBorder,
                title = stringResource(R.string.settings_section_support),
                subtitle = stringResource(R.string.settings_support_card_title),
                expanded = expandedGroup == 4,
                onToggle = { toggleGroup(4) },
                modifier = Modifier.onGloballyPositioned { coords ->
                    groupTopPositions[4] = coords.positionInParent().y.roundToInt()
                }
            ) {
                if (BuildConfig.ENABLE_PLAY_TIP_JAR) {
                    var tipFeedbackRes by rememberSaveable { mutableStateOf<Int?>(null) }
                    LaunchedEffect(viewModel) {
                        viewModel.tipJarEvents.collect { event ->
                            tipFeedbackRes = when (event) {
                                is TipJarPurchaseEvent.ThankYou -> R.string.play_tip_thank_you
                                TipJarPurchaseEvent.PurchasePending -> R.string.play_tip_pending
                                TipJarPurchaseEvent.PurchaseFailed -> R.string.play_tip_failed
                                TipJarPurchaseEvent.UserCancelled -> null
                            }
                        }
                    }
                    SettingsPlayTipJarSection(
                        tipJarState = state.tipJarState,
                        isSupporter = state.isSupporter,
                        feedbackMessageRes = tipFeedbackRes,
                        onSelectTip = { productId ->
                            val activity = context as? Activity
                            if (activity != null) {
                                viewModel.onLaunchTipJarPurchase(activity, productId)
                            }
                        },
                        onRetryLoad = viewModel::onRefreshTipJar
                    )
                } else {
                    SettingsSupportDevelopmentSection(
                        onOpenSupportUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            }
                        },
                        showSectionTitle = false
                    )
                }
            }
        }

        if (state.showStravaCredentialsDialog) {
            StravaCredentialsSetupDialog(
                initialClientId = state.activeStravaClientId,
                hasCustomOverride = state.hasCustomStravaCredentials,
                onSaveAndConnect = viewModel::onSaveStravaCredentialsAndConnect,
                onClearCustomCredentials = viewModel::onClearCustomStravaCredentials,
                onDismiss = viewModel::onDismissStravaCredentialsDialog
            )
        }

        val editingGear = state.editingGearDraft
        if (editingGear != null) {
            GearEditorDialog(
                draft = editingGear,
                distanceUnitText = stringResource(state.distanceUnitResId),
                onSave = viewModel::onSaveGearDraft,
                onDelete = editingGear.id?.let { id -> { viewModel.onDeleteGear(id) } },
                onDismiss = viewModel::onDismissGearDialog
            )
        }
    }
}

@Composable
private fun SettingsCategoryGroupCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = if (expanded) SurfaceElevated else SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) GlacierCyan.copy(alpha = 0.45f) else BorderSubtle
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (expanded) GlacierCyan.copy(alpha = 0.16f) else SurfaceElevated
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (expanded) GlacierCyan else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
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

                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = if (expanded) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
                ) {
                    BentoHairlineDivider()
                    content()
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String? = null,
    content: @Composable () -> Unit
) {
    BentoCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            content()
        }
    }
}

@Composable
internal fun SettingsRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
internal fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        PisteLabSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
