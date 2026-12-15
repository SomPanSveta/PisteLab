package app.pistelab.android.domain.repository

import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {

    val userPreferences: Flow<UserPreferences>

    suspend fun setMeasurementSystem(system: MeasurementSystem)

    suspend fun setSlopeUnit(unit: SlopeUnit)

    suspend fun setPisteColorScheme(scheme: PisteColorScheme)

    suspend fun setDisplayFontScale(scale: DisplayFontScale)
    suspend fun setThemeMode(mode: ThemeMode) = Unit

    suspend fun setTtsEnabled(enabled: Boolean)

    suspend fun setTtsFallbackToEnglish(enabled: Boolean)

    suspend fun setStravaAlwaysEnglish(enabled: Boolean)

    suspend fun setStravaWebSkipGuide(enabled: Boolean) = Unit

    suspend fun setVolumeKeysPauseResume(enabled: Boolean) = Unit

    suspend fun setEnduranceModeEnabled(enabled: Boolean) = Unit

    suspend fun setLiveCarDriveProtectionEnabled(enabled: Boolean) = Unit

    suspend fun setPairedHrDevice(address: String?, name: String?) = Unit

    suspend fun setHealthConnectAutoSync(enabled: Boolean) = Unit

    suspend fun setDefaultSkiMode(mode: SkiMode) = Unit

    suspend fun setOnboardingCompleted(completed: Boolean) = Unit

    suspend fun setShowWeatherInfo(enabled: Boolean) = Unit

    suspend fun setShowAvalancheInfo(enabled: Boolean) = Unit

    suspend fun setShowLiftStatus(enabled: Boolean) = Unit

    suspend fun setShowPisteStatus(enabled: Boolean) = Unit

    suspend fun recordFirstInstallIfUnset(versionCode: Int, timestampMs: Long) = Unit

    suspend fun setIsSupporter(supporter: Boolean) = Unit

    suspend fun restorePreferences(preferences: UserPreferences) = Unit
}
