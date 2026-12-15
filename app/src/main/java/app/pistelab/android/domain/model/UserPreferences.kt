package app.pistelab.android.domain.model

enum class MeasurementSystem {
    SYSTEM_DEFAULT,
    METRIC,
    IMPERIAL
}

enum class ResolvedMeasurementSystem {
    METRIC,
    IMPERIAL
}

enum class SlopeUnit {
    DEGREES,
    PERCENT
}

enum class PisteColorScheme {
    AUTO_BY_GPS,
    EUROPE,
    NORTH_AMERICA,
    JAPAN
}

enum class ResolvedPisteColorScheme {
    EUROPE,
    NORTH_AMERICA,
    JAPAN
}

enum class DisplayFontScale {
    SMALL,
    MEDIUM,
    LARGE
}

/** App appearance: follow the phone setting, or force the OLED dark / snow light theme. */
enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

data class UserPreferences(
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val slopeUnit: SlopeUnit = SlopeUnit.DEGREES,
    val pisteColorScheme: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
    val displayFontScale: DisplayFontScale = DisplayFontScale.MEDIUM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val ttsEnabled: Boolean = true,
    val ttsFallbackToEnglish: Boolean = false,
    val stravaAlwaysEnglish: Boolean = false,
    val stravaWebSkipGuide: Boolean = false,
    val volumeKeysPauseResume: Boolean = false,
    val enduranceModeEnabled: Boolean = false,
    val liveCarDriveProtectionEnabled: Boolean = true,
    val pairedHrDeviceAddress: String? = null,
    val pairedHrDeviceName: String? = null,
    val healthConnectAutoSync: Boolean = false,
    val defaultSkiMode: SkiMode = SkiMode.ALPINE,
    val onboardingCompleted: Boolean = false,
    val showWeatherInfo: Boolean = true,
    val showAvalancheInfo: Boolean = true,
    val showLiftStatus: Boolean = true,
    val showPisteStatus: Boolean = true,
    val firstInstallVersionCode: Int = 0,
    val firstInstallTimestampMs: Long = 0L,
    val isEarlyAdopter: Boolean = false,
    val isSupporter: Boolean = false
) {
    val stravaDescriptionAlwaysEnglish: Boolean
        get() = stravaAlwaysEnglish
}
