package app.pistelab.android.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Immutable
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.billing.PlayTipJarManager
import app.pistelab.android.data.export.SeasonBackupManager
import app.pistelab.android.data.health.HealthConnectAvailability
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.data.remote.offline.DownloadedResortPack
import app.pistelab.android.data.remote.offline.ResortOfflineManager
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.strava.StravaAuthError
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.strava.StravaAuthOperationState
import app.pistelab.android.data.remote.update.AppUpdateChecker
import app.pistelab.android.data.remote.update.AppUpdateDownloader
import app.pistelab.android.data.remote.update.AppUpdateInstaller
import app.pistelab.android.data.remote.update.AppUpdateState
import app.pistelab.android.data.remote.update.AvailableAppUpdate
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.billing.TipJarState
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.data.sensor.BleHeartRateDataSource
import app.pistelab.android.data.sensor.BleHeartRateState
import app.pistelab.android.data.sensor.EnduranceMonitor
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.SkiDaySimulator
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.data.sensor.TtsAvailability
import app.pistelab.android.data.sensor.VoiceAnnouncer
import app.pistelab.android.domain.engine.EnduranceStatus
import app.pistelab.android.domain.engine.GearServiceCalculator
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class LanguageOptionUi(
    val languageTag: String?,
    val label: UiText
)

@Immutable
data class GearEditorDraft(
    val id: String? = null,
    val name: String = "",
    val category: GearCategory = GearCategory.ALPINE,
    val lengthCmText: String = "",
    val serviceIntervalDisplayUnitsText: String = "600",
    val isDefault: Boolean = true
)

@Immutable
data class GearLockerItemUi(
    val id: String,
    val name: String,
    val category: GearCategory,
    val categoryLabel: UiText,
    val lengthCm: Int?,
    val isDefault: Boolean,
    val serviceIntervalMeters: Double,
    val wearFraction: Float,
    val isServiceSoon: Boolean,
    val isServiceDue: Boolean,
    val wearProgressText: UiText,
    val totalUsageText: UiText
)

@Immutable
data class OfflinePackItemUi(
    val regionId: Long,
    val name: String,
    val subtitleText: String
)

@Immutable
data class SettingsUiState(
    val title: UiText = UiText.StringResource(R.string.settings_screen_title),
    val selectedLanguageTag: String? = null,
    val availableLanguages: List<LanguageOptionUi> = SUPPORTED_LANGUAGE_OPTIONS,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val distanceUnitResId: Int = R.string.unit_km,
    val slopeUnit: SlopeUnit = SlopeUnit.DEGREES,
    val pisteColorScheme: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
    val displayFontScale: DisplayFontScale = DisplayFontScale.MEDIUM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val previewSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(17.28f, MeasurementSystem.METRIC),
    val previewDistance: FormattedQuantity = UnitFormatter.formatDistance(2_480.0, MeasurementSystem.METRIC),
    val previewDrop: FormattedQuantity = UnitFormatter.formatAltitude(501.0, MeasurementSystem.METRIC),
    val ttsEnabled: Boolean = true,
    val ttsFallbackToEnglish: Boolean = false,
    val isTtsVoiceDataMissing: Boolean = false,
    val volumeKeysPauseResume: Boolean = false,
    val liveCarDriveProtectionEnabled: Boolean = true,
    val showWeatherInfo: Boolean = true,
    val showAvalancheInfo: Boolean = true,
    val showLiftStatus: Boolean = true,
    val showPisteStatus: Boolean = true,
    val showStatusOverlayOnMap: Boolean = true,
    val gearItemsUi: List<GearLockerItemUi> = emptyList(),
    val editingGearDraft: GearEditorDraft? = null,
    val offlinePacksUi: List<OfflinePackItemUi> = emptyList(),
    val isStravaConfigured: Boolean = false,
    val hasCustomStravaCredentials: Boolean = false,
    val activeStravaClientId: String = "",
    val showStravaCredentialsDialog: Boolean = false,
    val isStravaConnected: Boolean = false,
    val stravaStatusText: UiText = UiText.StringResource(R.string.settings_strava_status_disconnected),
    val isStravaBusy: Boolean = false,
    val stravaBusyStatusText: UiText? = null,
    val stravaErrorText: UiText? = null,
    val stravaAlwaysEnglish: Boolean = false,
    val stravaWebSkipGuide: Boolean = false,
    val enduranceModeEnabled: Boolean = false,
    val enduranceStatus: EnduranceStatus = EnduranceStatus(),
    val isBleSupported: Boolean = false,
    val bleHrState: BleHeartRateState = BleHeartRateState(),
    val pairedHrDeviceAddress: String? = null,
    val pairedHrDeviceName: String? = null,
    val bleHrFeedbackText: UiText? = null,
    val isBackupBusy: Boolean = false,
    val backupStatusMessage: UiText? = null,
    val isBackupError: Boolean = false,
    val appUpdateState: AppUpdateState = AppUpdateState(),
    val appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val hasHealthConnectPermissions: Boolean = false,
    val healthConnectAutoSync: Boolean = false,
    val isSupporter: Boolean = false,
    val tipJarState: TipJarState = TipJarState(),
    val isDebugSimulatorSupported: Boolean = false,
    val isDebugSimulationRunning: Boolean = false
) {
    companion object {
        val SUPPORTED_LANGUAGE_OPTIONS: List<LanguageOptionUi> = listOf(
            LanguageOptionUi(null, UiText.StringResource(R.string.settings_language_system_default)),
            LanguageOptionUi("en", UiText.StringResource(R.string.language_name_en)),
            LanguageOptionUi("sk", UiText.StringResource(R.string.language_name_sk)),
            LanguageOptionUi("cs", UiText.StringResource(R.string.language_name_cs)),
            LanguageOptionUi("pl", UiText.StringResource(R.string.language_name_pl)),
            LanguageOptionUi("sl", UiText.StringResource(R.string.language_name_sl)),
            LanguageOptionUi("hr", UiText.StringResource(R.string.language_name_hr)),
            LanguageOptionUi("de", UiText.StringResource(R.string.language_name_de)),
            LanguageOptionUi("fr", UiText.StringResource(R.string.language_name_fr)),
            LanguageOptionUi("it", UiText.StringResource(R.string.language_name_it)),
            LanguageOptionUi("es", UiText.StringResource(R.string.language_name_es)),
            LanguageOptionUi("ja", UiText.StringResource(R.string.language_name_ja)),
            LanguageOptionUi("zh-CN", UiText.StringResource(R.string.language_name_zh_cn))
        )

        private val TRADITIONAL_CHINESE_REGIONS = setOf("TW", "HK", "MO")

        internal fun matchSupportedLanguageTag(rawLanguageTags: String?): String? {
            if (rawLanguageTags.isNullOrBlank()) return null
            val primaryTag = rawLanguageTags.substringBefore(',').trim()
            if (primaryTag.isEmpty()) return null
            val locale = Locale.forLanguageTag(primaryTag)
            val language = locale.language.lowercase(Locale.ROOT)
            if (language.isEmpty()) return null

            if (language == "zh") {
                val script = locale.script.lowercase(Locale.ROOT)
                val country = locale.country.uppercase(Locale.ROOT)
                return if (script == "hant" || country in TRADITIONAL_CHINESE_REGIONS) {
                    null
                } else {
                    "zh-CN"
                }
            }

            return SUPPORTED_LANGUAGE_OPTIONS
                .firstOrNull { option ->
                    option.languageTag != null &&
                        option.languageTag.equals(language, ignoreCase = true)
                }
                ?.languageTag
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val gearRepository: GearRepository,
    skiSessionRepository: SkiSessionRepository,
    private val resortOfflineManager: ResortOfflineManager,
    private val voiceAnnouncer: VoiceAnnouncer,
    private val skiDaySimulator: SkiDaySimulator,
    private val trackingController: TrackingSessionController,
    private val stravaAuthManager: StravaAuthManager,
    private val bleHeartRateDataSource: BleHeartRateDataSource,
    private val enduranceMonitor: EnduranceMonitor,
    private val seasonBackupManager: SeasonBackupManager,
    private val appUpdateChecker: AppUpdateChecker,
    private val appUpdateDownloader: AppUpdateDownloader,
    val updateInstaller: AppUpdateInstaller,
    private val healthConnectManager: HealthConnectManager,
    private val autoBackupWorkScheduler: AutoBackupWorkScheduler,
    private val playTipJarManager: PlayTipJarManager
) : ViewModel() {

    private val selectedLanguageTagFlow = MutableStateFlow(readCurrentAppLanguageTag())
    private val showStravaDialogFlow = MutableStateFlow(false)
    private val editingGearDraftFlow = MutableStateFlow<GearEditorDraft?>(null)
    private val bleHrFeedbackFlow = MutableStateFlow<UiText?>(null)
    private val backupUiFlow = MutableStateFlow(BackupUiSlice())

    private data class BackupUiSlice(
        val isBusy: Boolean = false,
        val message: UiText? = null,
        val isError: Boolean = false
    )

    private data class HardwareAndBackupSlice(
        val bleHrState: BleHeartRateState,
        val enduranceStatus: EnduranceStatus,
        val bleHrFeedback: UiText?,
        val backup: BackupUiSlice,
        val appUpdate: AppUpdateState,
        val appUpdateDownload: AppUpdateDownloadState
    )

    private val appUpdateCombinedFlow: Flow<Pair<AppUpdateState, AppUpdateDownloadState>> = combine(
        appUpdateChecker.state,
        appUpdateDownloader.state
    ) { checkState, downloadState ->
        checkState to downloadState
    }

    private val hardwareAndBackupFlow: Flow<HardwareAndBackupSlice> = combine(
        bleHeartRateDataSource.state,
        enduranceMonitor.status,
        bleHrFeedbackFlow,
        backupUiFlow,
        appUpdateCombinedFlow
    ) { bleState, endurance, hrFeedback, backup, (appUpdate, appUpdateDownload) ->
        HardwareAndBackupSlice(
            bleHrState = bleState,
            enduranceStatus = endurance,
            bleHrFeedback = hrFeedback,
            backup = backup,
            appUpdate = appUpdate,
            appUpdateDownload = appUpdateDownload
        )
    }

    private val oauthUrlChannel = Channel<String>(capacity = Channel.BUFFERED)
    val oauthLaunchUrls: Flow<String> = oauthUrlChannel.receiveAsFlow()
    val tipJarEvents: Flow<TipJarPurchaseEvent> = playTipJarManager.events

    init {
        resortOfflineManager.refreshDownloadedPacks()
        refreshHealthConnectStatus()
        if (BuildConfig.ENABLE_PLAY_TIP_JAR) {
            playTipJarManager.startOrRefresh()
        }
    }

    private data class GearAndOfflineSlice(
        val gearList: List<SkiGear>,
        val sessions: List<app.pistelab.android.domain.model.SkiSession>,
        val offlinePacks: List<DownloadedResortPack>,
        val editingDraft: GearEditorDraft?
    )

    private val gearAndOfflineFlow: Flow<GearAndOfflineSlice> = combine(
        gearRepository.gearItems,
        skiSessionRepository.observeAllSessions(),
        resortOfflineManager.downloadedPacks,
        editingGearDraftFlow
    ) { gears, sessions, packs, draft ->
        GearAndOfflineSlice(
            gearList = gears,
            sessions = sessions,
            offlinePacks = packs,
            editingDraft = draft
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(
            userPreferencesRepository.userPreferences,
            selectedLanguageTagFlow,
            voiceAnnouncer.availability
        ) { prefs, languageTag, ttsAvailability ->
            Triple(prefs, languageTag, ttsAvailability)
        },
        combine(
            trackingController.snapshot,
            stravaAuthManager.connectionState,
            stravaAuthManager.operationState
        ) { trackingSnap, stravaConnection, stravaOp ->
            Triple(trackingSnap, stravaConnection, stravaOp)
        },
        combine(
            stravaAuthManager.credentialsStatus,
            showStravaDialogFlow
        ) { credsStatus, showDialog ->
            credsStatus to showDialog
        },
        gearAndOfflineFlow,
        hardwareAndBackupFlow
    ) { (prefs, languageTag, ttsAvailability),
        (trackingSnap, stravaConnection, stravaOp),
        (credsStatus, showDialog),
        gearOffline,
        hwBackup ->
        val measurement = prefs.measurementSystem
        val resolvedUnits = UnitFormatter.resolveMeasurementSystem(measurement)
        val distUnitRes = if (resolvedUnits == ResolvedMeasurementSystem.IMPERIAL) {
            R.string.unit_mi
        } else {
            R.string.unit_km
        }

        val isSimRunning = trackingSnap.isSimulation &&
            trackingSnap.status != RecordingLifecycleStatus.IDLE_READY

        val stravaStatusText = if (stravaConnection.isConnected) {
            val athleteName = stravaConnection.athleteName?.takeIf { it.isNotBlank() }
            if (athleteName != null) {
                UiText.StringResource(
                    resId = R.string.settings_strava_status_connected_named,
                    args = listOf(athleteName)
                )
            } else {
                UiText.StringResource(R.string.settings_strava_status_connected)
            }
        } else {
            UiText.StringResource(R.string.settings_strava_status_disconnected)
        }

        val isStravaBusy = stravaOp is StravaAuthOperationState.ExchangingCode ||
            stravaOp is StravaAuthOperationState.Disconnecting

        val stravaBusyText = when (stravaOp) {
            StravaAuthOperationState.ExchangingCode -> {
                UiText.StringResource(R.string.settings_strava_connecting)
            }
            StravaAuthOperationState.Disconnecting -> {
                UiText.StringResource(R.string.settings_strava_disconnecting)
            }
            else -> null
        }

        val stravaErrorText = (stravaOp as? StravaAuthOperationState.Error)?.error?.let(::mapStravaAuthError)

        val gearSummaries = GearServiceCalculator.summarizeAll(
            gearList = gearOffline.gearList,
            sessions = gearOffline.sessions
        )
        val gearItemsUi = gearSummaries.map { summary ->
            val sinceUi = UnitFormatter.formatDistance(
                meters = summary.distanceSinceServiceMeters,
                preference = measurement
            ).toUiText()
            val intervalUi = UnitFormatter.formatDistance(
                meters = summary.gear.serviceIntervalMeters,
                preference = measurement
            ).toUiText()
            val totalDistUi = UnitFormatter.formatDistance(
                meters = summary.totalSkiDistanceMeters,
                preference = measurement
            ).toUiText()
            val daysUi = UiText.pluralResource(
                R.plurals.sessions_count,
                summary.totalSkiDaysCount,
                summary.totalSkiDaysCount
            )

            GearLockerItemUi(
                id = summary.gear.id,
                name = summary.gear.name,
                category = summary.gear.category,
                categoryLabel = labelForGearCategory(summary.gear.category),
                lengthCm = summary.gear.lengthCm,
                isDefault = summary.gear.isDefault,
                serviceIntervalMeters = summary.gear.serviceIntervalMeters,
                wearFraction = summary.wearFraction,
                isServiceSoon = summary.isServiceSoon,
                isServiceDue = summary.isServiceDue,
                wearProgressText = UiText.StringResource(
                    resId = R.string.gear_service_progress_format,
                    args = listOf(sinceUi, intervalUi)
                ),
                totalUsageText = UiText.StringResource(
                    resId = R.string.gear_total_usage_format,
                    args = listOf(totalDistUi, daysUi)
                )
            )
        }

        val offlineItemsUi = gearOffline.offlinePacks.map { pack ->
            val mb = pack.sizeBytes.toDouble() / (1024.0 * 1024.0)
            val mbFormatted = "${UnitFormatter.formatDecimal(mb.coerceAtLeast(0.1), fractionDigits = 1)} MB"
            val subtitle = if (pack.downloadedAtEpochMs > 0L) {
                "${UnitFormatter.formatDate(pack.downloadedAtEpochMs)} • $mbFormatted"
            } else {
                mbFormatted
            }
            OfflinePackItemUi(
                regionId = pack.regionId,
                name = pack.name,
                subtitleText = subtitle
            )
        }

        SettingsUiState(
            selectedLanguageTag = languageTag,
            measurementSystem = measurement,
            distanceUnitResId = distUnitRes,
            slopeUnit = prefs.slopeUnit,
            pisteColorScheme = prefs.pisteColorScheme,
            displayFontScale = prefs.displayFontScale,
            themeMode = prefs.themeMode,
            previewSpeed = UnitFormatter.formatDetailSpeed(17.28f, measurement),
            previewDistance = UnitFormatter.formatDistance(2_480.0, measurement),
            previewDrop = UnitFormatter.formatAltitude(501.0, measurement),
            ttsEnabled = prefs.ttsEnabled,
            ttsFallbackToEnglish = prefs.ttsFallbackToEnglish,
            isTtsVoiceDataMissing = ttsAvailability is TtsAvailability.MissingVoiceData,
            volumeKeysPauseResume = prefs.volumeKeysPauseResume,
            liveCarDriveProtectionEnabled = prefs.liveCarDriveProtectionEnabled,
            showWeatherInfo = prefs.showWeatherInfo,
            showAvalancheInfo = prefs.showAvalancheInfo,
            showLiftStatus = prefs.showLiftStatus,
            showPisteStatus = prefs.showPisteStatus,
            gearItemsUi = gearItemsUi,
            editingGearDraft = gearOffline.editingDraft,
            offlinePacksUi = offlineItemsUi,
            isStravaConfigured = credsStatus.isConfigured,
            hasCustomStravaCredentials = credsStatus.hasCustomOverride,
            activeStravaClientId = credsStatus.activeClientId,
            showStravaCredentialsDialog = showDialog,
            isStravaConnected = stravaConnection.isConnected,
            stravaStatusText = stravaStatusText,
            isStravaBusy = isStravaBusy,
            stravaBusyStatusText = stravaBusyText,
            stravaErrorText = stravaErrorText,
            stravaAlwaysEnglish = prefs.stravaAlwaysEnglish,
            stravaWebSkipGuide = prefs.stravaWebSkipGuide,
            enduranceModeEnabled = prefs.enduranceModeEnabled,
            enduranceStatus = hwBackup.enduranceStatus,
            isBleSupported = bleHeartRateDataSource.isBleSupported,
            bleHrState = hwBackup.bleHrState,
            pairedHrDeviceAddress = prefs.pairedHrDeviceAddress,
            pairedHrDeviceName = prefs.pairedHrDeviceName,
            bleHrFeedbackText = hwBackup.bleHrFeedback,
            isBackupBusy = hwBackup.backup.isBusy,
            backupStatusMessage = hwBackup.backup.message,
            isBackupError = hwBackup.backup.isError,
            appUpdateState = hwBackup.appUpdate,
            appUpdateDownloadState = hwBackup.appUpdateDownload,
            healthConnectAutoSync = prefs.healthConnectAutoSync,
            isSupporter = prefs.isSupporter,
            isDebugSimulatorSupported = skiDaySimulator.isSupported,
            isDebugSimulationRunning = isSimRunning
        )
    }.combine(healthConnectManager.status) { baseState, hcStatus ->
        baseState.copy(
            healthConnectAvailability = hcStatus.availability,
            hasHealthConnectPermissions = hcStatus.hasWritePermissions
        )
    }.combine(liveStatusPreferencesRepository.preferences) { baseState, liveStatusPrefs ->
        baseState.copy(
            showStatusOverlayOnMap = liveStatusPrefs.showStatusOverlayOnMap
        )
    }.combine(playTipJarManager.state) { baseState, tipJar ->
        baseState.copy(
            tipJarState = tipJar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(
            selectedLanguageTag = selectedLanguageTagFlow.value,
            isBleSupported = bleHeartRateDataSource.isBleSupported,
            isStravaConfigured = stravaAuthManager.isConfigured,
            isDebugSimulatorSupported = skiDaySimulator.isSupported
        )
    )

    fun hasLocationPermission(): Boolean = trackingController.hasLocationPermission()

    fun syncSelectedLanguageFromPlatform() {
        selectedLanguageTagFlow.value = readCurrentAppLanguageTag()
    }

    fun refreshOfflinePacks() {
        resortOfflineManager.refreshDownloadedPacks()
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            healthConnectManager.refreshStatus()
        }
    }

    fun healthConnectPermissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        healthConnectManager.createRequestPermissionsContract()

    fun buildHealthConnectInstallOrSettingsIntent(): Intent =
        healthConnectManager.buildInstallOrSettingsIntent()

    fun onHealthConnectPermissionsResult(
        @Suppress("UNUSED_PARAMETER") granted: Set<String>
    ) {
        refreshHealthConnectStatus()
    }

    fun onToggleHealthConnectAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setHealthConnectAutoSync(enabled)
        }
    }

    fun onSelectLanguage(languageTag: String?) {
        val locales = if (languageTag.isNullOrBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
        selectedLanguageTagFlow.value = languageTag
        voiceAnnouncer.refreshLanguageAvailability()
    }

    fun onSelectMeasurementSystem(system: MeasurementSystem) {
        viewModelScope.launch {
            userPreferencesRepository.setMeasurementSystem(system)
        }
    }

    fun onSelectSlopeUnit(unit: SlopeUnit) {
        viewModelScope.launch {
            userPreferencesRepository.setSlopeUnit(unit)
        }
    }

    fun onSelectPisteColorScheme(scheme: PisteColorScheme) {
        viewModelScope.launch {
            userPreferencesRepository.setPisteColorScheme(scheme)
        }
    }

    fun onSelectThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            userPreferencesRepository.setThemeMode(mode)
        }
    }

    fun onToggleShowWeatherInfo(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowWeatherInfo(enabled)
        }
    }

    fun onToggleShowAvalancheInfo(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowAvalancheInfo(enabled)
        }
    }

    fun onToggleShowLiftStatus(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowLiftStatus(enabled)
        }
    }

    fun onToggleShowPisteStatus(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowPisteStatus(enabled)
        }
    }

    fun onToggleShowStatusOverlayOnMap(enabled: Boolean) {
        viewModelScope.launch {
            liveStatusPreferencesRepository.setShowStatusOverlayOnMap(enabled)
        }
    }

    fun onSelectDisplayFontScale(scale: DisplayFontScale) {
        viewModelScope.launch {
            userPreferencesRepository.setDisplayFontScale(scale)
        }
    }

    fun onToggleTts(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTtsEnabled(enabled)
        }
    }

    fun onToggleTtsFallbackToEnglish(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTtsFallbackToEnglish(enabled)
        }
    }

    fun onToggleVolumeKeysPauseResume(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setVolumeKeysPauseResume(enabled)
        }
    }

    fun onToggleLiveCarDriveProtection(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setLiveCarDriveProtectionEnabled(enabled)
        }
    }

    fun onOpenAddGearDialog() {
        val measurement = uiState.value.measurementSystem
        val defaultIntervalUnits = UnitFormatter.metersToDisplayDistanceUnits(
            meters = SkiGear.DEFAULT_SERVICE_INTERVAL_METERS,
            preference = measurement
        )
        editingGearDraftFlow.value = GearEditorDraft(
            id = null,
            name = "",
            category = GearCategory.ALPINE,
            lengthCmText = "",
            serviceIntervalDisplayUnitsText = defaultIntervalUnits.toString(),
            isDefault = uiState.value.gearItemsUi.isEmpty()
        )
    }

    fun onOpenEditGearDialog(item: GearLockerItemUi) {
        val measurement = uiState.value.measurementSystem
        val intervalUnits = UnitFormatter.metersToDisplayDistanceUnits(
            meters = item.serviceIntervalMeters,
            preference = measurement
        )
        editingGearDraftFlow.value = GearEditorDraft(
            id = item.id,
            name = item.name,
            category = item.category,
            lengthCmText = item.lengthCm?.toString().orEmpty(),
            serviceIntervalDisplayUnitsText = intervalUnits.toString(),
            isDefault = item.isDefault
        )
    }

    fun onDismissGearDialog() {
        editingGearDraftFlow.value = null
    }

    fun onSaveGearDraft(
        id: String?,
        name: String,
        category: GearCategory,
        lengthCmText: String,
        intervalText: String,
        isDefault: Boolean
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val lengthCm = lengthCmText.trim().toIntOrNull()?.takeIf { it in 60..230 }
        val parsedDisplayUnits = intervalText.trim().replace(',', '.').toDoubleOrNull()
        val measurement = uiState.value.measurementSystem
        val intervalMeters = if (parsedDisplayUnits != null && parsedDisplayUnits > 0.0) {
            UnitFormatter.displayDistanceUnitsToMeters(
                displayUnits = parsedDisplayUnits,
                preference = measurement
            )
        } else {
            SkiGear.DEFAULT_SERVICE_INTERVAL_METERS
        }

        editingGearDraftFlow.value = null
        viewModelScope.launch {
            gearRepository.addOrUpdateGear(
                id = id,
                name = cleanName,
                category = category,
                lengthCm = lengthCm,
                serviceIntervalMeters = intervalMeters,
                isDefault = isDefault
            )
            autoBackupWorkScheduler.markDataDirtyAndSchedule()
        }
    }

    fun onRecordGearServiced(gearId: String) {
        viewModelScope.launch {
            gearRepository.recordGearServicedNow(gearId)
            autoBackupWorkScheduler.markDataDirtyAndSchedule()
        }
    }

    fun onDeleteGear(gearId: String) {
        editingGearDraftFlow.value = null
        viewModelScope.launch {
            gearRepository.deleteGear(gearId)
            autoBackupWorkScheduler.markDataDirtyAndSchedule()
        }
    }

    fun onDeleteOfflinePack(regionId: Long) {
        resortOfflineManager.deleteOfflinePack(regionId)
    }

    fun onConnectStravaClick() {
        stravaAuthManager.clearAuthError()
        oauthUrlChannel.trySend(StravaAuthManager.STRAVA_LOGIN_URL)
    }

    fun onConnectStravaDirectApiClick() {
        stravaAuthManager.clearAuthError()
        viewModelScope.launch {
            if (stravaAuthManager.hasConfiguredCredentials()) {
                val url = stravaAuthManager.prepareAuthorizationUrl()
                if (!url.isNullOrBlank()) {
                    oauthUrlChannel.trySend(url)
                }
            } else {
                showStravaDialogFlow.value = true
            }
        }
    }

    fun onOpenStravaCredentialsDialog() {
        showStravaDialogFlow.value = true
    }

    fun onDismissStravaCredentialsDialog() {
        showStravaDialogFlow.value = false
    }

    fun onSaveStravaCredentialsAndConnect(clientId: String, clientSecret: String) {
        showStravaDialogFlow.value = false
        viewModelScope.launch {
            stravaAuthManager.saveCustomCredentials(clientId = clientId, clientSecret = clientSecret)
            val url = stravaAuthManager.prepareAuthorizationUrl()
            if (!url.isNullOrBlank()) {
                oauthUrlChannel.trySend(url)
            }
        }
    }

    fun onClearCustomStravaCredentials() {
        showStravaDialogFlow.value = false
        viewModelScope.launch {
            stravaAuthManager.clearCustomCredentials()
        }
    }

    fun onDisconnectStravaClick() {
        viewModelScope.launch {
            stravaAuthManager.disconnect()
        }
    }

    fun onToggleStravaAlwaysEnglish(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setStravaAlwaysEnglish(enabled)
        }
    }

    fun onToggleStravaWebSkipGuide(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setStravaWebSkipGuide(enabled)
        }
    }

    fun onToggleEnduranceMode(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setEnduranceModeEnabled(enabled)
        }
    }

    fun onStartBleHrScan() {
        bleHrFeedbackFlow.value = null
        if (!bleHeartRateDataSource.isBluetoothEnabled) {
            bleHrFeedbackFlow.value = UiText.StringResource(R.string.settings_ble_hr_bluetooth_off)
            return
        }
        val started = bleHeartRateDataSource.startScan()
        if (!started) {
            bleHrFeedbackFlow.value = UiText.StringResource(R.string.settings_ble_hr_bluetooth_off)
        }
    }

    fun onStopBleHrScan() {
        bleHeartRateDataSource.stopScan()
    }

    fun onPairAndConnectHrDevice(address: String, name: String) {
        bleHrFeedbackFlow.value = null
        viewModelScope.launch {
            userPreferencesRepository.setPairedHrDevice(address, name)
            bleHeartRateDataSource.connectToDevice(address, name)
        }
    }

    fun onReconnectPairedHrDevice() {
        val address = uiState.value.pairedHrDeviceAddress ?: return
        val name = uiState.value.pairedHrDeviceName
        if (!bleHeartRateDataSource.isBluetoothEnabled) {
            bleHrFeedbackFlow.value = UiText.StringResource(R.string.settings_ble_hr_bluetooth_off)
            return
        }
        bleHrFeedbackFlow.value = null
        bleHeartRateDataSource.connectToDevice(address, name)
    }

    fun onDisconnectAndForgetHrDevice() {
        bleHrFeedbackFlow.value = null
        bleHeartRateDataSource.disconnect()
        viewModelScope.launch {
            userPreferencesRepository.setPairedHrDevice(null, null)
        }
    }

    fun suggestedBackupFileName(): String = seasonBackupManager.suggestedBackupFileName()

    fun onExportSeasonBackupToUri(uri: Uri?) {
        if (uri == null || backupUiFlow.value.isBusy) return
        viewModelScope.launch {
            backupUiFlow.value = BackupUiSlice(isBusy = true)
            runCatching {
                seasonBackupManager.exportToUri(uri)
            }.onSuccess { summary ->
                backupUiFlow.value = BackupUiSlice(
                    isBusy = false,
                    message = UiText.StringResource(
                        resId = R.string.settings_backup_export_success,
                        args = listOf(summary.exportedSessions, summary.exportedGearCount)
                    ),
                    isError = false
                )
            }.onFailure {
                backupUiFlow.value = BackupUiSlice(
                    isBusy = false,
                    message = UiText.StringResource(R.string.settings_backup_error_failed),
                    isError = true
                )
            }
        }
    }

    fun onRestoreSeasonBackupFromUri(uri: Uri?) {
        if (uri == null || backupUiFlow.value.isBusy) return
        viewModelScope.launch {
            backupUiFlow.value = BackupUiSlice(isBusy = true)
            runCatching {
                seasonBackupManager.restoreFromUri(uri)
            }.onSuccess { summary ->
                backupUiFlow.value = BackupUiSlice(
                    isBusy = false,
                    message = UiText.StringResource(
                        resId = R.string.settings_backup_restore_success,
                        args = listOf(
                            summary.importedSessions,
                            summary.skippedSessions,
                            summary.importedGearCount
                        )
                    ),
                    isError = false
                )
            }.onFailure {
                backupUiFlow.value = BackupUiSlice(
                    isBusy = false,
                    message = UiText.StringResource(R.string.settings_backup_error_failed),
                    isError = true
                )
            }
        }
    }

    fun onCheckForUpdatesClick() {
        viewModelScope.launch {
            appUpdateChecker.checkNowManual()
        }
    }

    fun onStartInAppUpdateDownload(update: AvailableAppUpdate) {
        appUpdateDownloader.startDownload(update)
    }

    fun onCancelUpdateDownload() {
        appUpdateDownloader.cancelDownload()
    }

    fun onLaunchTipJarPurchase(activity: Activity, productId: TipJarProductId) {
        playTipJarManager.launchPurchase(activity, productId)
    }

    fun onRefreshTipJar() {
        playTipJarManager.startOrRefresh()
    }

    fun onSetDebugSimulationEnabled(enabled: Boolean) {
        if (!skiDaySimulator.isSupported) return
        if (enabled) {
            trackingController.startTrackingService(simulation = true)
        } else {
            trackingController.stopTrackingService()
        }
    }

    internal fun labelForGearCategory(category: GearCategory): UiText =
        SkiModeUiMapper.gearCategoryLabelFor(category)

    private fun mapStravaAuthError(error: StravaAuthError): UiText {
        val resId = when (error) {
            StravaAuthError.MissingCredentials -> R.string.settings_strava_missing_keys_note
            StravaAuthError.AccessDenied -> R.string.settings_strava_error_access_denied
            StravaAuthError.MissingWriteScope -> R.string.settings_strava_error_missing_scope
            StravaAuthError.CsrfStateMismatch -> R.string.settings_strava_error_state_mismatch
            StravaAuthError.NetworkOffline -> R.string.settings_strava_error_offline
            StravaAuthError.Unauthorized -> R.string.settings_strava_error_unauthorized
            StravaAuthError.ServerFailure -> R.string.settings_strava_error_server
        }
        return UiText.StringResource(resId)
    }

    private fun readCurrentAppLanguageTag(): String? {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return null
        return SettingsUiState.matchSupportedLanguageTag(locales.toLanguageTags())
    }
}
