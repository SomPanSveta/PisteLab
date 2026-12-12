package app.pistelab.android.domain.engine

/**
 * Pure-Kotlin adaptive endurance policy for cold alpine temperatures, low battery, and thermal
 * throttling. Keeps 1 Hz `SKIING` GPS sampling untouched while guiding sensor/UI duty-cycling.
 */
enum class EnduranceReason {
    NONE,
    MANUAL,
    LOW_BATTERY,
    COLD_STRESS,
    THERMAL_STRESS,
    SYSTEM_POWER_SAVER
}

data class EnduranceStatus(
    val isActive: Boolean = false,
    val reason: EnduranceReason = EnduranceReason.NONE,
    val batteryPercent: Int? = null,
    val batteryTempCelsius: Float? = null,
    val isCharging: Boolean = false
)

object EndurancePolicy {

    const val LOW_BATTERY_THRESHOLD_PCT: Int = 15
    const val COLD_STRESS_TEMP_CELSIUS: Float = -5.0f
    const val HEAT_STRESS_TEMP_CELSIUS: Float = 42.0f

    /** Matches `PowerManager.THERMAL_STATUS_MODERATE` without importing `android.os.PowerManager`. */
    const val THERMAL_MODERATE_LEVEL: Int = 2

    fun evaluate(
        manualEnabled: Boolean,
        batteryPercent: Int?,
        isCharging: Boolean,
        batteryTempCelsius: Float?,
        thermalStatusLevel: Int = 0,
        isSystemPowerSaveMode: Boolean = false
    ): EnduranceStatus {
        val reason = when {
            manualEnabled -> EnduranceReason.MANUAL
            batteryPercent != null && batteryPercent in 0 until LOW_BATTERY_THRESHOLD_PCT && !isCharging ->
                EnduranceReason.LOW_BATTERY
            thermalStatusLevel >= THERMAL_MODERATE_LEVEL ||
                (batteryTempCelsius != null && batteryTempCelsius.isFinite() && batteryTempCelsius >= HEAT_STRESS_TEMP_CELSIUS) ->
                EnduranceReason.THERMAL_STRESS
            batteryTempCelsius != null && batteryTempCelsius.isFinite() && batteryTempCelsius <= COLD_STRESS_TEMP_CELSIUS && !isCharging ->
                EnduranceReason.COLD_STRESS
            isSystemPowerSaveMode && !isCharging -> EnduranceReason.SYSTEM_POWER_SAVER
            else -> EnduranceReason.NONE
        }

        return EnduranceStatus(
            isActive = reason != EnduranceReason.NONE,
            reason = reason,
            batteryPercent = batteryPercent,
            batteryTempCelsius = batteryTempCelsius,
            isCharging = isCharging
        )
    }
}
