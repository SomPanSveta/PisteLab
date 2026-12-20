package app.pistelab.android.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import app.pistelab.android.ui.components.PisteLabSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.domain.model.PisteLabConfig
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.billing.TipJarState
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.components.StravaCredentialsSetupDialog
import app.pistelab.android.ui.components.rememberApkInstallTrigger
import app.pistelab.android.ui.health.HealthConnectSettingsSectionCard
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.ProvideDisplayFontScale
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.TextPrimary

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    val groupTopPositions = remember { mutableStateMapOf<Int, Int>() }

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
        val targetY = (groupTopPositions[targetGroup] ?: 0).coerceAtLeast(0)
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
            // Gear Locker (Ski Equipment & Customizable 600 km Wax/Edge Service Interval)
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
            // Offline Resort Maps & Cached Pistes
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
                // 1. Free Web Upload mode explanation (works out-of-the-box without API keys)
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

                // 2. Direct Strava OAuth API mode (requires paid Strava developer keys since June 2026)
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
                            val activity = context as? android.app.Activity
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
private fun GearLockerSectionCard(
    gearItems: List<GearLockerItemUi>,
    onAddGearClick: () -> Unit,
    onEditGearClick: (GearLockerItemUi) -> Unit,
    onRecordServicedClick: (String) -> Unit
) {
    SettingsSectionCard {
        if (gearItems.isEmpty()) {
            Text(
                text = stringResource(R.string.gear_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            gearItems.forEachIndexed { idx, item ->
                if (idx > 0) {
                    BentoHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                GearLockerItemBlock(
                    item = item,
                    onEditClick = { onEditGearClick(item) },
                    onRecordServicedClick = { onRecordServicedClick(item.id) }
                )
            }
        }

        OutlinedButton(
            onClick = onAddGearClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            border = BorderStroke(1.dp, GlacierCyan)
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.gear_add_action),
                color = GlacierCyan,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun GearLockerItemBlock(
    item: GearLockerItemUi,
    onEditClick: () -> Unit,
    onRecordServicedClick: () -> Unit
) {
    val barColor = when {
        item.isServiceDue -> RescueRed
        item.isServiceSoon -> SignalAmber
        else -> AlpineGreen
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (item.lengthCm != null) {
                            "${item.name} (${item.lengthCm} cm)"
                        } else {
                            item.name
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isDefault) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AlpineGreen.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, AlpineGreen)
                        ) {
                            Text(
                                text = stringResource(R.string.gear_default_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = AlpineGreen,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${item.categoryLabel.asString()} • ${item.totalUsageText.asString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onEditClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.session_action_rename),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Service interval wear progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
                .clip(CircleShape)
                .background(OledBlack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = item.wearFraction.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.wearProgressText.asString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.isServiceDue) RescueRed else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.isServiceDue || item.isServiceSoon) {
                    Text(
                        text = stringResource(
                            if (item.isServiceDue) {
                                R.string.gear_service_due_warning
                            } else {
                                R.string.gear_service_soon_warning
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = barColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onRecordServicedClick,
                shape = RoundedCornerShape(12.dp),
                color = if (item.isServiceDue) AlpineGreen else SurfaceElevated,
                border = BorderStroke(1.dp, if (item.isServiceDue) AlpineGreen else BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Build,
                        contentDescription = null,
                        tint = if (item.isServiceDue) OnAlpineGreen else GlacierCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.gear_record_service_action),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.isServiceDue) OnAlpineGreen else GlacierCyan,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GearEditorDialog(
    draft: GearEditorDraft,
    distanceUnitText: String,
    onSave: (
        id: String?,
        name: String,
        category: GearCategory,
        lengthCmText: String,
        intervalText: String,
        isDefault: Boolean
    ) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable(draft.id) { mutableStateOf(draft.name) }
    var category by rememberSaveable(draft.id) { mutableStateOf(draft.category) }
    var lengthCmText by rememberSaveable(draft.id) { mutableStateOf(draft.lengthCmText) }
    var intervalText by rememberSaveable(draft.id) {
        mutableStateOf(draft.serviceIntervalDisplayUnitsText)
    }
    var isDefault by rememberSaveable(draft.id) { mutableStateOf(draft.isDefault) }

    val categories = GearCategory.entries.map { cat ->
        cat to SkiModeUiMapper.gearCategoryLabelResId(cat)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(
                    if (draft.id == null) R.string.gear_dialog_add_title else R.string.gear_dialog_edit_title
                ),
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.gear_field_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    categories.forEach { (cat, labelRes) ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = lengthCmText,
                        onValueChange = { lengthCmText = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.gear_field_length_cm_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { raw ->
                            intervalText = raw.filter { it.isDigit() }.take(5)
                        },
                        label = {
                            Text(
                                stringResource(
                                    R.string.gear_field_service_interval_format,
                                    distanceUnitText
                                )
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1.25f)
                    )
                }

                SettingsSwitchRow(
                    label = stringResource(R.string.gear_field_default_switch),
                    checked = isDefault,
                    onCheckedChange = { isDefault = it }
                )

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = RescueRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.session_action_delete),
                            color = RescueRed,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(draft.id, name, category, lengthCmText, intervalText, isDefault)
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(stringResource(R.string.dialog_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.dialog_action_cancel),
                    color = TextSecondary
                )
            }
        }
    )
}

@Composable
private fun OfflineResortPacksSectionCard(
    packs: List<OfflinePackItemUi>,
    onDeletePack: (Long) -> Unit
) {
    SettingsSectionCard {
        if (packs.isEmpty()) {
            Text(
                text = stringResource(R.string.offline_settings_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            packs.forEachIndexed { idx, pack ->
                if (idx > 0) {
                    BentoHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pack.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = pack.subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDeletePack(pack.regionId) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.session_action_delete),
                            tint = RescueRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisplayFontScaleCard(
    selectedScale: DisplayFontScale,
    previewSpeed: FormattedQuantity,
    previewDistance: FormattedQuantity,
    previewDrop: FormattedQuantity,
    onSelectScale: (DisplayFontScale) -> Unit
) {
    val scaleOptions = listOf(
        Triple(DisplayFontScale.SMALL, "S", R.string.settings_font_scale_small),
        Triple(DisplayFontScale.MEDIUM, "M", R.string.settings_font_scale_medium),
        Triple(DisplayFontScale.LARGE, "L", R.string.settings_font_scale_large)
    )

    SettingsSectionCard(title = stringResource(R.string.settings_font_scale_title)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            scaleOptions.forEachIndexed { index, (scale, code, subtitleRes) ->
                val isSelected = selectedScale == scale
                SegmentedButton(
                    selected = isSelected,
                    onClick = { onSelectScale(scale) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = scaleOptions.size
                    ),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = GlacierCyan,
                        activeContentColor = OnGlacierCyan,
                        inactiveContainerColor = SurfaceCard,
                        inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                        activeBorderColor = GlacierCyan,
                        inactiveBorderColor = BorderSubtle
                    )
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(subtitleRes),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Real-time Bento KPI preview card showing live scale & adaptive column reflow
        ProvideDisplayFontScale(displayFontScale = selectedScale) {
            val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)
            val telemetryType = LocalTelemetryTypography.current

            BentoCard(
                containerColor = OledBlack,
                borderColor = BorderSubtle,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_font_scale_preview_label),
                    style = telemetryType.kpiLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (columns >= 3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_max_speed),
                            valueText = previewSpeed.numericText,
                            unitText = stringResource(previewSpeed.unitResId),
                            accentColor = GlacierCyan,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.history_card_kpi_skiing),
                            valueText = previewDistance.numericText,
                            unitText = stringResource(previewDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_vertical_drop),
                            valueText = previewDrop.numericText,
                            unitText = stringResource(previewDrop.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_max_speed),
                            valueText = previewSpeed.numericText,
                            unitText = stringResource(previewSpeed.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue
                        )
                        BentoHairlineDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.history_card_kpi_skiing),
                                valueText = previewDistance.numericText,
                                unitText = stringResource(previewDistance.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.tracking_metric_vertical_drop),
                                valueText = previewDrop.numericText,
                                unitText = stringResource(previewDrop.unitResId),
                                accentColor = AlpineGreen,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun launchStravaCustomTab(context: Context, url: String) {
    val uri = url.toUri()
    val browserPackage = resolveDefaultBrowserPackage(context)
    val customTabsIntent = CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
    if (context !is Activity) {
        customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (browserPackage != null) {
        customTabsIntent.intent.setPackage(browserPackage)
    }
    runCatching {
        customTabsIntent.launchUrl(context, uri)
    }.onFailure {
        val unscopedCustomTab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        if (context !is Activity) {
            unscopedCustomTab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            unscopedCustomTab.launchUrl(context, uri)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (browserPackage != null) {
                    setPackage(browserPackage)
                }
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(fallback) }
        }
    }
}

private fun resolveDefaultBrowserPackage(context: Context): String? {
    return runCatching {
        val probe = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val pm = context.packageManager
        val defaultPkg = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo
            ?.packageName
            ?.trim()
        if (!defaultPkg.isNullOrEmpty() && defaultPkg != "android") {
            return@runCatching defaultPkg
        }
        pm.queryIntentActivities(probe, 0)
            .mapNotNull { it.activityInfo?.packageName?.trim() }
            .firstOrNull { it.isNotEmpty() && it != "android" }
    }.getOrNull()
}

@Composable
private fun SettingsSectionCard(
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
private fun SettingsRadioRow(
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
private fun SettingsSwitchRow(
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

@Composable
private fun SettingsPlayTipJarSection(
    tipJarState: TipJarState,
    isSupporter: Boolean,
    feedbackMessageRes: Int?,
    onSelectTip: (TipJarProductId) -> Unit,
    onRetryLoad: () -> Unit
) {
    SettingsSectionCard {
        if (isSupporter) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SignalAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.play_tip_supporter_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.settings_support_card_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        if (feedbackMessageRes != null) {
            Text(
                text = stringResource(feedbackMessageRes),
                style = MaterialTheme.typography.labelMedium,
                color = AlpineGreen
            )
        }

        val anyAvailable = tipJarState.products.any { it.isAvailable }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tipJarState.products.forEach { product ->
                val labelRes = when (product.id) {
                    TipJarProductId.COFFEE -> R.string.play_tip_coffee_label
                    TipJarProductId.BEER -> R.string.play_tip_beer_label
                    TipJarProductId.SKIPASS -> R.string.play_tip_skipass_label
                }
                val isBusy = tipJarState.activePurchaseProductId == product.id
                Surface(
                    onClick = { onSelectTip(product.id) },
                    enabled = product.isAvailable && tipJarState.activePurchaseProductId == null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (product.isAvailable) GlacierCyan.copy(alpha = 0.45f) else BorderSubtle
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (product.isAvailable) TextPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        )
                        if (isBusy || tipJarState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Text(
                                text = product.formattedPrice ?: "—",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (product.isAvailable) GlacierCyan else TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (!tipJarState.isLoading && !anyAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onRetryLoad) {
                    Text(
                        text = stringResource(R.string.play_tip_retry_load),
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                }
            }
        }
    }
}
