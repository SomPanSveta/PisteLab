package app.pistelab.wear.data

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin SI -> Metric/Imperial conversion and formatting helpers for Wear OS UI and Tile.
 */
object WearUnitFormatter {

    private const val MPS_TO_KMH = 3.6
    private const val MPS_TO_MPH = 2.23694
    private const val FEET_PER_METER = 3.28084
    private const val METERS_PER_KM = 1_000.0
    private const val METERS_PER_MILE = 1_609.344

    fun isImperial(unitSystem: String): Boolean =
        unitSystem.equals(WearLiveTelemetrySnapshot.UNIT_IMPERIAL, ignoreCase = true)

    fun formatLiveSpeedValue(
        speedMs: Double,
        unitSystem: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val safeMs = if (speedMs.isFinite() && speedMs > 0.0) speedMs else 0.0
        val converted = if (isImperial(unitSystem)) safeMs * MPS_TO_MPH else safeMs * MPS_TO_KMH
        return formatNumber(converted, fractionDigits = 0, locale = locale)
    }

    fun formatMaxSpeedValue(
        speedMs: Double,
        unitSystem: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val safeMs = if (speedMs.isFinite() && speedMs > 0.0) speedMs else 0.0
        val converted = if (isImperial(unitSystem)) safeMs * MPS_TO_MPH else safeMs * MPS_TO_KMH
        return formatNumber(converted, fractionDigits = 0, locale = locale)
    }

    fun formatVerticalValue(
        meters: Double,
        unitSystem: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val safeM = if (meters.isFinite() && meters > 0.0) meters else 0.0
        val converted = if (isImperial(unitSystem)) safeM * FEET_PER_METER else safeM
        return formatNumber(converted, fractionDigits = 0, locale = locale)
    }

    fun formatDistanceValue(
        meters: Double,
        unitSystem: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val safeM = if (meters.isFinite() && meters > 0.0) meters else 0.0
        val converted = if (isImperial(unitSystem)) safeM / METERS_PER_MILE else safeM / METERS_PER_KM
        return formatNumber(converted, fractionDigits = 1, locale = locale)
    }

    fun formatAltitudeValue(
        meters: Double,
        unitSystem: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val safeM = if (meters.isFinite()) meters else 0.0
        val converted = if (isImperial(unitSystem)) safeM * FEET_PER_METER else safeM
        return formatNumber(converted, fractionDigits = 0, locale = locale)
    }

    fun formatElapsedDuration(elapsedMs: Long): String {
        val totalSeconds = (elapsedMs.coerceAtLeast(0L)) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun formatNumber(
        value: Double,
        fractionDigits: Int,
        locale: Locale
    ): String {
        val clean = if (abs(value) < 1e-9) 0.0 else value
        return NumberFormat.getNumberInstance(locale).apply {
            roundingMode = RoundingMode.HALF_UP
            minimumFractionDigits = fractionDigits
            maximumFractionDigits = fractionDigits
        }.format(clean)
    }
}
