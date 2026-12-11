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

data class UserPreferences(
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val slopeUnit: SlopeUnit = SlopeUnit.DEGREES,
    val pisteColorScheme: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
    val displayFontScale: DisplayFontScale = DisplayFontScale.MEDIUM,
    val ttsEnabled: Boolean = true,
    val ttsFallbackToEnglish: Boolean = false,
    val stravaAlwaysEnglish: Boolean = false,
    val stravaWebSkipGuide: Boolean = false,
    val volumeKeysPauseResume: Boolean = false
) {
    val stravaDescriptionAlwaysEnglish: Boolean
        get() = stravaAlwaysEnglish
}
