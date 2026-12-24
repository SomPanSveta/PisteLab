package app.pistelab.android.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.UserPreferencesRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class DataStoreUserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : UserPreferencesRepository {

    override val userPreferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                measurementSystem = parseEnum(
                    raw = prefs[Keys.MEASUREMENT_SYSTEM],
                    defaultValue = MeasurementSystem.SYSTEM_DEFAULT
                ),
                slopeUnit = parseEnum(
                    raw = prefs[Keys.SLOPE_UNIT],
                    defaultValue = SlopeUnit.DEGREES
                ),
                pisteColorScheme = parseEnum(
                    raw = prefs[Keys.PISTE_COLOR_SCHEME],
                    defaultValue = PisteColorScheme.AUTO_BY_GPS
                ),
                displayFontScale = parseEnum(
                    raw = prefs[Keys.DISPLAY_FONT_SCALE],
                    defaultValue = DisplayFontScale.MEDIUM
                ),
                themeMode = parseEnum(
                    raw = prefs[Keys.THEME_MODE],
                    defaultValue = ThemeMode.SYSTEM
                ),
                ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
                ttsFallbackToEnglish = prefs[Keys.TTS_FALLBACK_ENGLISH] ?: false,
                stravaAlwaysEnglish = prefs[Keys.STRAVA_ALWAYS_ENGLISH] ?: false,
                stravaWebSkipGuide = prefs[Keys.STRAVA_WEB_SKIP_GUIDE] ?: false,
                volumeKeysPauseResume = prefs[Keys.VOLUME_KEYS_PAUSE_RESUME] ?: false,
                enduranceModeEnabled = prefs[Keys.ENDURANCE_MODE_ENABLED] ?: false,
                liveCarDriveProtectionEnabled = prefs[Keys.LIVE_CAR_DRIVE_PROTECTION_ENABLED] ?: true,
                pairedHrDeviceAddress = prefs[Keys.PAIRED_HR_DEVICE_ADDRESS]?.takeIf { it.isNotBlank() },
                pairedHrDeviceName = prefs[Keys.PAIRED_HR_DEVICE_NAME]?.takeIf { it.isNotBlank() },
                healthConnectAutoSync = prefs[Keys.HEALTH_CONNECT_AUTO_SYNC] ?: false,
                defaultSkiMode = prefs[Keys.DEFAULT_SKI_MODE]?.let(SkiMode::fromDbValue) ?: SkiMode.ALPINE,
                // Treat pre-existing installs with already-saved preferences as onboarded.
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: prefs.asMap().isNotEmpty(),
                showWeatherInfo = prefs[Keys.SHOW_WEATHER_INFO] ?: true,
                showAvalancheInfo = prefs[Keys.SHOW_AVALANCHE_INFO] ?: true,
                showLiftStatus = prefs[Keys.SHOW_LIFT_STATUS] ?: true,
                showPisteStatus = prefs[Keys.SHOW_PISTE_STATUS] ?: true,
                firstInstallVersionCode = prefs[Keys.FIRST_INSTALL_VERSION_CODE] ?: 0,
                firstInstallTimestampMs = prefs[Keys.FIRST_INSTALL_TIMESTAMP_MS] ?: 0L,
                isEarlyAdopter = prefs[Keys.IS_EARLY_ADOPTER] ?: false,
                isSupporter = prefs[Keys.IS_SUPPORTER] ?: false
            )
        }
        .distinctUntilChanged()

    override suspend fun setMeasurementSystem(system: MeasurementSystem) {
        dataStore.edit { prefs ->
            prefs[Keys.MEASUREMENT_SYSTEM] = system.name
        }
    }

    override suspend fun setSlopeUnit(unit: SlopeUnit) {
        dataStore.edit { prefs ->
            prefs[Keys.SLOPE_UNIT] = unit.name
        }
    }

    override suspend fun setPisteColorScheme(scheme: PisteColorScheme) {
        dataStore.edit { prefs ->
            prefs[Keys.PISTE_COLOR_SCHEME] = scheme.name
        }
    }

    override suspend fun setDisplayFontScale(scale: DisplayFontScale) {
        dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_FONT_SCALE] = scale.name
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    override suspend fun setTtsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.TTS_ENABLED] = enabled
        }
    }

    override suspend fun setTtsFallbackToEnglish(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.TTS_FALLBACK_ENGLISH] = enabled
        }
    }

    override suspend fun setStravaAlwaysEnglish(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.STRAVA_ALWAYS_ENGLISH] = enabled
        }
    }

    override suspend fun setStravaWebSkipGuide(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.STRAVA_WEB_SKIP_GUIDE] = enabled
        }
    }

    override suspend fun setVolumeKeysPauseResume(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.VOLUME_KEYS_PAUSE_RESUME] = enabled
        }
    }

    override suspend fun setEnduranceModeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ENDURANCE_MODE_ENABLED] = enabled
        }
    }

    override suspend fun setLiveCarDriveProtectionEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.LIVE_CAR_DRIVE_PROTECTION_ENABLED] = enabled
        }
    }

    override suspend fun setPairedHrDevice(address: String?, name: String?) {
        dataStore.edit { prefs ->
            val cleanAddress = address?.trim()?.takeIf { it.isNotEmpty() }
            val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanAddress == null) {
                prefs.remove(Keys.PAIRED_HR_DEVICE_ADDRESS)
                prefs.remove(Keys.PAIRED_HR_DEVICE_NAME)
            } else {
                prefs[Keys.PAIRED_HR_DEVICE_ADDRESS] = cleanAddress
                if (cleanName != null) {
                    prefs[Keys.PAIRED_HR_DEVICE_NAME] = cleanName
                } else {
                    prefs.remove(Keys.PAIRED_HR_DEVICE_NAME)
                }
            }
        }
    }

    override suspend fun setHealthConnectAutoSync(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.HEALTH_CONNECT_AUTO_SYNC] = enabled
        }
    }

    override suspend fun setDefaultSkiMode(mode: SkiMode) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_SKI_MODE] = mode.dbValue
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setShowWeatherInfo(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_WEATHER_INFO] = enabled
        }
    }

    override suspend fun setShowAvalancheInfo(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_AVALANCHE_INFO] = enabled
        }
    }

    override suspend fun setShowLiftStatus(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_LIFT_STATUS] = enabled
        }
    }

    override suspend fun setShowPisteStatus(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_PISTE_STATUS] = enabled
        }
    }

    override suspend fun recordFirstInstallIfUnset(versionCode: Int, timestampMs: Long) {
        dataStore.edit { prefs ->
            if ((prefs[Keys.FIRST_INSTALL_VERSION_CODE] ?: 0) == 0 && versionCode > 0) {
                prefs[Keys.FIRST_INSTALL_VERSION_CODE] = versionCode
                prefs[Keys.FIRST_INSTALL_TIMESTAMP_MS] = timestampMs
                prefs[Keys.IS_EARLY_ADOPTER] = true
            }
        }
    }

    override suspend fun setIsSupporter(supporter: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.IS_SUPPORTER] = supporter
        }
    }

    override suspend fun restorePreferences(preferences: UserPreferences) {
        dataStore.edit { prefs ->
            prefs[Keys.MEASUREMENT_SYSTEM] = preferences.measurementSystem.name
            prefs[Keys.SLOPE_UNIT] = preferences.slopeUnit.name
            prefs[Keys.PISTE_COLOR_SCHEME] = preferences.pisteColorScheme.name
            prefs[Keys.DISPLAY_FONT_SCALE] = preferences.displayFontScale.name
            prefs[Keys.THEME_MODE] = preferences.themeMode.name
            prefs[Keys.TTS_ENABLED] = preferences.ttsEnabled
            prefs[Keys.TTS_FALLBACK_ENGLISH] = preferences.ttsFallbackToEnglish
            prefs[Keys.STRAVA_ALWAYS_ENGLISH] = preferences.stravaAlwaysEnglish
            prefs[Keys.STRAVA_WEB_SKIP_GUIDE] = preferences.stravaWebSkipGuide
            prefs[Keys.VOLUME_KEYS_PAUSE_RESUME] = preferences.volumeKeysPauseResume
            prefs[Keys.ENDURANCE_MODE_ENABLED] = preferences.enduranceModeEnabled
            prefs[Keys.LIVE_CAR_DRIVE_PROTECTION_ENABLED] = preferences.liveCarDriveProtectionEnabled
            prefs[Keys.HEALTH_CONNECT_AUTO_SYNC] = preferences.healthConnectAutoSync
            prefs[Keys.DEFAULT_SKI_MODE] = preferences.defaultSkiMode.dbValue
            prefs[Keys.ONBOARDING_COMPLETED] = true
            prefs[Keys.SHOW_WEATHER_INFO] = preferences.showWeatherInfo
            prefs[Keys.SHOW_AVALANCHE_INFO] = preferences.showAvalancheInfo
            prefs[Keys.SHOW_LIFT_STATUS] = preferences.showLiftStatus
            prefs[Keys.SHOW_PISTE_STATUS] = preferences.showPisteStatus
            val cleanAddr = preferences.pairedHrDeviceAddress?.trim()?.takeIf { it.isNotEmpty() }
            val cleanName = preferences.pairedHrDeviceName?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanAddr == null) {
                prefs.remove(Keys.PAIRED_HR_DEVICE_ADDRESS)
                prefs.remove(Keys.PAIRED_HR_DEVICE_NAME)
            } else {
                prefs[Keys.PAIRED_HR_DEVICE_ADDRESS] = cleanAddr
                if (cleanName != null) {
                    prefs[Keys.PAIRED_HR_DEVICE_NAME] = cleanName
                } else {
                    prefs.remove(Keys.PAIRED_HR_DEVICE_NAME)
                }
            }
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, defaultValue: T): T {
        if (raw.isNullOrBlank()) return defaultValue
        return enumValues<T>().firstOrNull { it.name == raw } ?: defaultValue
    }

    private object Keys {
        val MEASUREMENT_SYSTEM = stringPreferencesKey("measurement_system")
        val SLOPE_UNIT = stringPreferencesKey("slope_unit")
        val PISTE_COLOR_SCHEME = stringPreferencesKey("piste_color_scheme")
        val DISPLAY_FONT_SCALE = stringPreferencesKey("display_font_scale")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_FALLBACK_ENGLISH = booleanPreferencesKey("tts_fallback_english")
        val STRAVA_ALWAYS_ENGLISH = booleanPreferencesKey("strava_always_english")
        val STRAVA_WEB_SKIP_GUIDE = booleanPreferencesKey("strava_web_skip_guide")
        val VOLUME_KEYS_PAUSE_RESUME = booleanPreferencesKey("volume_keys_pause_resume")
        val ENDURANCE_MODE_ENABLED = booleanPreferencesKey("endurance_mode_enabled")
        val LIVE_CAR_DRIVE_PROTECTION_ENABLED = booleanPreferencesKey("live_car_drive_protection_enabled")
        val PAIRED_HR_DEVICE_ADDRESS = stringPreferencesKey("paired_hr_device_address")
        val PAIRED_HR_DEVICE_NAME = stringPreferencesKey("paired_hr_device_name")
        val HEALTH_CONNECT_AUTO_SYNC = booleanPreferencesKey("health_connect_auto_sync")
        val DEFAULT_SKI_MODE = stringPreferencesKey("default_ski_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SHOW_WEATHER_INFO = booleanPreferencesKey("show_weather_info")
        val SHOW_AVALANCHE_INFO = booleanPreferencesKey("show_avalanche_info")
        val SHOW_LIFT_STATUS = booleanPreferencesKey("show_lift_status")
        val SHOW_PISTE_STATUS = booleanPreferencesKey("show_piste_status")
        val FIRST_INSTALL_VERSION_CODE = intPreferencesKey("first_install_version_code")
        val FIRST_INSTALL_TIMESTAMP_MS = longPreferencesKey("first_install_timestamp_ms")
        val IS_EARLY_ADOPTER = booleanPreferencesKey("is_early_adopter")
        val IS_SUPPORTER = booleanPreferencesKey("is_supporter")
    }
}
