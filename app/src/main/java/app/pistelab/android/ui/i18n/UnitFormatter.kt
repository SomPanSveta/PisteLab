package app.pistelab.android.ui.i18n

import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.Build
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Immutable
import app.pistelab.android.R
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.SlopeUnit
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.tan

@Immutable
data class FormattedQuantity(
    val numericText: String,
    @param:StringRes val unitResId: Int,
    val compactUnit: Boolean = false
) {
    fun toUiText(): UiText {
        val templateRes = if (compactUnit) {
            R.string.format_value_compact_unit
        } else {
            R.string.format_value_with_unit
        }
        return UiText.StringResource(
            resId = templateRes,
            args = listOf(numericText, UiText.StringResource(unitResId))
        )
    }
}

/**
 * Converts canonical SI quantities stored in `domain/` and Room entities into localized display
 * quantities per `docs/I18N_SPEC.md`.
 */
object UnitFormatter {

    private const val METERS_PER_KILOMETER = 1_000.0
    private const val METERS_PER_MILE = 1_609.344
    private const val FEET_PER_METER = 3.28084
    private const val CM_PER_INCH = 2.54
    private const val CM_PER_METER = 100.0
    private const val MPS_TO_KMH = 3.6
    private const val MPS_TO_MPH = 2.23694
    private const val MAX_DISPLAY_SLOPE_DEGREES = 60.0f

    private val IMPERIAL_COUNTRIES = setOf("US", "LR", "MM")

    fun resolveMeasurementSystem(
        preference: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ResolvedMeasurementSystem {
        return when (preference) {
            MeasurementSystem.METRIC -> ResolvedMeasurementSystem.METRIC
            MeasurementSystem.IMPERIAL -> ResolvedMeasurementSystem.IMPERIAL
            MeasurementSystem.SYSTEM_DEFAULT -> resolveFromPlatformOrCountry(locale)
        }
    }

    fun formatDistance(
        meters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault(),
        allowSubKilometerMeters: Boolean = false
    ): FormattedQuantity {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> {
                if (allowSubKilometerMeters && abs(meters) < METERS_PER_KILOMETER) {
                    FormattedQuantity(
                        numericText = formatNumber(meters, fractionDigits = 0, locale = locale),
                        unitResId = R.string.unit_m
                    )
                } else {
                    FormattedQuantity(
                        numericText = formatNumber(
                            value = meters / METERS_PER_KILOMETER,
                            fractionDigits = 2,
                            locale = locale
                        ),
                        unitResId = R.string.unit_km
                    )
                }
            }
            ResolvedMeasurementSystem.IMPERIAL -> {
                FormattedQuantity(
                    numericText = formatNumber(
                        value = meters / METERS_PER_MILE,
                        fractionDigits = 2,
                        locale = locale
                    ),
                    unitResId = R.string.unit_mi
                )
            }
        }
    }

    fun formatAltitude(
        meters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> FormattedQuantity(
                numericText = formatNumber(meters, fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_m
            )
            ResolvedMeasurementSystem.IMPERIAL -> FormattedQuantity(
                numericText = formatNumber(
                    value = meters * FEET_PER_METER,
                    fractionDigits = 0,
                    locale = locale
                ),
                unitResId = R.string.unit_ft
            )
        }
    }

    fun formatVam(
        vamMetersPerHour: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safeVam = if (vamMetersPerHour.isFinite()) vamMetersPerHour.coerceAtLeast(0.0) else 0.0
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> FormattedQuantity(
                numericText = formatNumber(safeVam, fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_mh
            )
            ResolvedMeasurementSystem.IMPERIAL -> FormattedQuantity(
                numericText = formatNumber(safeVam * FEET_PER_METER, fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_fth
            )
        }
    }

    fun metersToDisplayDistanceUnits(
        meters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): Int {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> (meters / METERS_PER_KILOMETER).roundToInt()
            ResolvedMeasurementSystem.IMPERIAL -> (meters / METERS_PER_MILE).roundToInt()
        }
    }

    fun displayDistanceUnitsToMeters(
        displayUnits: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): Double {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> displayUnits * METERS_PER_KILOMETER
            ResolvedMeasurementSystem.IMPERIAL -> displayUnits * METERS_PER_MILE
        }
    }

    /**
     * Formats altitude for the emergency SOS card: always preserves SI meters alongside feet when
     * imperial units are active so mountain rescue helicopters receive exact metric elevation.
     */
    fun formatSosAltitude(
        meters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): UiText {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> {
                formatAltitude(meters, MeasurementSystem.METRIC, locale).toUiText()
            }
            ResolvedMeasurementSystem.IMPERIAL -> {
                val feetText = formatNumber(meters * FEET_PER_METER, fractionDigits = 0, locale = locale)
                val metersText = formatNumber(meters, fractionDigits = 0, locale = locale)
                UiText.StringResource(
                    resId = R.string.format_sos_altitude_dual,
                    args = listOf(
                        feetText,
                        UiText.StringResource(R.string.unit_ft),
                        metersText,
                        UiText.StringResource(R.string.unit_m)
                    )
                )
            }
        }
    }

    fun formatLiveSpeed(
        speedMps: Float,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity = formatSpeedInternal(
        speedMps = speedMps,
        fractionDigits = 0,
        preference = preference,
        locale = locale
    )

    fun formatDetailSpeed(
        speedMps: Float,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity = formatSpeedInternal(
        speedMps = speedMps,
        fractionDigits = 1,
        preference = preference,
        locale = locale
    )

    fun formatTemperature(
        celsius: Float,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> FormattedQuantity(
                numericText = formatNumber(celsius.toDouble(), fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_celsius
            )
            ResolvedMeasurementSystem.IMPERIAL -> {
                val fahrenheit = celsius * 9.0 / 5.0 + 32.0
                FormattedQuantity(
                    numericText = formatNumber(fahrenheit, fractionDigits = 0, locale = locale),
                    unitResId = R.string.unit_fahrenheit
                )
            }
        }
    }

    /**
     * Formats SI snowfall accumulation in centimeters into localized `cm` (metric) or `in`
     * (`cm / 2.54`, imperial). Uses 1 decimal for sub-1 cm metric dustings and sub-10 in imperial
     * reports so light snowfall stays distinguishable while larger dumps stay clean whole numbers.
     */
    fun formatSnowfall(
        cm: Double,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safeCm = if (cm.isFinite()) cm.coerceAtLeast(0.0) else 0.0
        return when (resolvedSystem) {
            ResolvedMeasurementSystem.METRIC -> {
                val digits = if (safeCm > 0.0 && safeCm < 1.0) 1 else 0
                FormattedQuantity(
                    numericText = formatNumber(safeCm, fractionDigits = digits, locale = locale),
                    unitResId = R.string.unit_cm
                )
            }
            ResolvedMeasurementSystem.IMPERIAL -> {
                val inches = safeCm / CM_PER_INCH
                val digits = if (inches > 0.0 && inches < 10.0) 1 else 0
                FormattedQuantity(
                    numericText = formatNumber(inches, fractionDigits = digits, locale = locale),
                    unitResId = R.string.unit_in
                )
            }
        }
    }

    fun formatSnowfall(
        cm: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity = formatSnowfall(
        cm = cm,
        resolvedSystem = resolveMeasurementSystem(preference, locale),
        locale = locale
    )

    /**
     * Formats snowpack depth stored in centimeters (`cm`) into localized whole-number `cm`
     * (metric) or `in` (imperial).
     */
    fun formatSnowDepth(
        cm: Double,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safeCm = if (cm.isFinite()) cm.coerceAtLeast(0.0) else 0.0
        return when (resolvedSystem) {
            ResolvedMeasurementSystem.METRIC -> FormattedQuantity(
                numericText = formatNumber(safeCm, fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_cm
            )
            ResolvedMeasurementSystem.IMPERIAL -> FormattedQuantity(
                numericText = formatNumber(safeCm / CM_PER_INCH, fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_in
            )
        }
    }

    fun formatSnowDepth(
        cm: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity = formatSnowDepth(
        cm = cm,
        resolvedSystem = resolveMeasurementSystem(preference, locale),
        locale = locale
    )

    /**
     * Convenience helper for raw Open-Meteo `snow_depth` values reported in SI meters (`m`).
     */
    fun formatSnowDepthMeters(
        meters: Double,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safeMeters = if (meters.isFinite()) meters.coerceAtLeast(0.0) else 0.0
        return formatSnowDepth(
            cm = safeMeters * CM_PER_METER,
            resolvedSystem = resolvedSystem,
            locale = locale
        )
    }

    fun cmToDisplaySnowfall(
        cm: Double,
        resolvedSystem: ResolvedMeasurementSystem
    ): Double {
        val safeCm = if (cm.isFinite()) cm.coerceAtLeast(0.0) else 0.0
        return when (resolvedSystem) {
            ResolvedMeasurementSystem.METRIC -> safeCm
            ResolvedMeasurementSystem.IMPERIAL -> safeCm / CM_PER_INCH
        }
    }

    fun formatPressureHpa(
        hpa: Float,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safe = if (hpa.isFinite()) hpa.toDouble() else 0.0
        return FormattedQuantity(
            numericText = formatNumber(safe, fractionDigits = 0, locale = locale),
            unitResId = R.string.unit_hpa
        )
    }

    /**
     * Formats meteorological visibility stored in SI meters (`m`) into `m` / `km` (metric) or
     * `ft` / `mi` (imperial).
     */
    fun formatVisibility(
        meters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safe = if (meters.isFinite()) meters.coerceAtLeast(0.0) else 0.0
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> {
                if (safe < METERS_PER_KILOMETER) {
                    FormattedQuantity(
                        numericText = formatNumber(safe, fractionDigits = 0, locale = locale),
                        unitResId = R.string.unit_m
                    )
                } else {
                    val km = safe / METERS_PER_KILOMETER
                    FormattedQuantity(
                        numericText = formatNumber(km, fractionDigits = if (km < 10.0) 1 else 0, locale = locale),
                        unitResId = R.string.unit_km
                    )
                }
            }
            ResolvedMeasurementSystem.IMPERIAL -> {
                val miles = safe / METERS_PER_MILE
                if (miles < 0.5) {
                    FormattedQuantity(
                        numericText = formatNumber(safe * FEET_PER_METER, fractionDigits = 0, locale = locale),
                        unitResId = R.string.unit_ft
                    )
                } else {
                    FormattedQuantity(
                        numericText = formatNumber(miles, fractionDigits = if (miles < 10.0) 1 else 0, locale = locale),
                        unitResId = R.string.unit_mi
                    )
                }
            }
        }
    }

    /**
     * Resolves the active in-app locale (respecting Per-App Language on Android 8–12 AppCompat
     * backport as well as Android 13+ platform locales), falling back cleanly to [Locale.getDefault]
     * in JVM unit tests.
     */
    fun activeAppLocale(): Locale {
        return runCatching {
            AppCompatDelegate.getApplicationLocales()[0]
        }.getOrNull() ?: Locale.getDefault()
    }

    @StringRes
    fun compassDirectionResId(azimuthDegrees: Float): Int {
        if (!azimuthDegrees.isFinite()) return R.string.group_compass_n
        val normalized = ((azimuthDegrees % 360f) + 360f) % 360f
        val sector = (((normalized + 22.5f) / 45f).toInt()) % 8
        return when (sector) {
            0 -> R.string.group_compass_n
            1 -> R.string.group_compass_ne
            2 -> R.string.group_compass_e
            3 -> R.string.group_compass_se
            4 -> R.string.group_compass_s
            5 -> R.string.group_compass_sw
            6 -> R.string.group_compass_w
            else -> R.string.group_compass_nw
        }
    }

    fun formatSlope(
        slopeDegrees: Float,
        slopeUnit: SlopeUnit = SlopeUnit.DEGREES,
        locale: Locale = Locale.getDefault()
    ): FormattedQuantity {
        val safeDegrees = if (slopeDegrees.isFinite()) {
            slopeDegrees.coerceIn(-MAX_DISPLAY_SLOPE_DEGREES, MAX_DISPLAY_SLOPE_DEGREES)
        } else {
            0f
        }
        return when (slopeUnit) {
            SlopeUnit.DEGREES -> FormattedQuantity(
                numericText = formatNumber(safeDegrees.toDouble(), fractionDigits = 0, locale = locale),
                unitResId = R.string.unit_degrees,
                compactUnit = true
            )
            SlopeUnit.PERCENT -> {
                val gradePercent = tan(Math.toRadians(safeDegrees.toDouble())) * 100.0
                FormattedQuantity(
                    numericText = formatNumber(gradePercent, fractionDigits = 0, locale = locale),
                    unitResId = R.string.unit_percent,
                    compactUnit = true
                )
            }
        }
    }

    fun formatDate(
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate().format(formatter)
    }

    fun formatTime(
        epochMs: Long,
        is24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val formatter = if (is24Hour) {
            DateTimeFormatter.ofPattern("HH:mm", locale)
        } else {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        }
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalTime().format(formatter)
    }

    fun formatTimeWithSeconds(
        epochMs: Long,
        is24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val formatter = if (is24Hour) {
            DateTimeFormatter.ofPattern("HH:mm:ss", locale)
        } else {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale)
        }
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalTime().format(formatter)
    }

    fun formatDuration(durationMs: Long): UiText {
        val totalSeconds = (durationMs.coerceAtLeast(0L) / 1_000L).toInt()
        val hours = totalSeconds / 3_600
        val minutes = (totalSeconds % 3_600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> UiText.StringResource(
                resId = R.string.format_duration_hours_minutes,
                args = listOf(hours, minutes)
            )
            minutes > 0 -> UiText.StringResource(
                resId = R.string.format_duration_minutes_seconds,
                args = listOf(minutes, seconds)
            )
            else -> UiText.StringResource(
                resId = R.string.format_duration_seconds,
                args = listOf(seconds)
            )
        }
    }

    fun formatDecimalCoordinates(latitude: Double, longitude: Double): String {
        val latHemisphere = if (latitude >= 0.0) "N" else "S"
        val lonHemisphere = if (longitude >= 0.0) "E" else "W"
        val latFormatted = String.format(Locale.US, "%.5f", abs(latitude))
        val lonFormatted = String.format(Locale.US, "%.5f", abs(longitude))
        return "$latFormatted° $latHemisphere, $lonFormatted° $lonHemisphere"
    }

    fun formatDmsCoordinates(latitude: Double, longitude: Double): String {
        val latDms = toDmsComponent(latitude, positiveHemisphere = "N", negativeHemisphere = "S")
        val lonDms = toDmsComponent(longitude, positiveHemisphere = "E", negativeHemisphere = "W")
        return "$latDms, $lonDms"
    }

    /**
     * Builds a spoken TTS run summary `UiText` using full unit words (`tts_run_summary_metric` or
     * `tts_run_summary_imperial`).
     */
    fun buildSpokenRunSummary(
        runNumber: Int,
        distanceMeters: Double,
        maxSpeedMps: Float,
        verticalDropMeters: Double,
        preference: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        locale: Locale = Locale.getDefault()
    ): UiText {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> {
                val kmText = formatNumber(
                    value = distanceMeters / METERS_PER_KILOMETER,
                    fractionDigits = 1,
                    locale = locale
                )
                val speedKmh = (maxSpeedMps * MPS_TO_KMH).roundToInt()
                val dropMeters = verticalDropMeters.roundToInt()
                UiText.StringResource(
                    resId = R.string.tts_run_summary_metric,
                    args = listOf(runNumber, kmText, speedKmh, dropMeters)
                )
            }
            ResolvedMeasurementSystem.IMPERIAL -> {
                val milesText = formatNumber(
                    value = distanceMeters / METERS_PER_MILE,
                    fractionDigits = 1,
                    locale = locale
                )
                val speedMph = (maxSpeedMps * MPS_TO_MPH).roundToInt()
                val dropFeet = (verticalDropMeters * FEET_PER_METER).roundToInt()
                UiText.StringResource(
                    resId = R.string.tts_run_summary_imperial,
                    args = listOf(runNumber, milesText, speedMph, dropFeet)
                )
            }
        }
    }

    fun formatDecimal(
        value: Double,
        fractionDigits: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String = formatNumber(value = value, fractionDigits = fractionDigits, locale = locale)

    fun formatSignedDecimal(
        value: Double,
        fractionDigits: Int = 1,
        locale: Locale = Locale.getDefault()
    ): String {
        val threshold = 0.5 * Math.pow(10.0, -fractionDigits.toDouble())
        if (abs(value) < threshold) {
            return formatNumber(0.0, fractionDigits = fractionDigits, locale = locale)
        }
        val prefix = if (value > 0.0) "+" else "-"
        return prefix + formatNumber(abs(value), fractionDigits = fractionDigits, locale = locale)
    }

    private fun formatSpeedInternal(
        speedMps: Float,
        fractionDigits: Int,
        preference: MeasurementSystem,
        locale: Locale
    ): FormattedQuantity {
        return when (resolveMeasurementSystem(preference, locale)) {
            ResolvedMeasurementSystem.METRIC -> FormattedQuantity(
                numericText = formatNumber(
                    value = speedMps * MPS_TO_KMH,
                    fractionDigits = fractionDigits,
                    locale = locale
                ),
                unitResId = R.string.unit_kmh
            )
            ResolvedMeasurementSystem.IMPERIAL -> FormattedQuantity(
                numericText = formatNumber(
                    value = speedMps * MPS_TO_MPH,
                    fractionDigits = fractionDigits,
                    locale = locale
                ),
                unitResId = R.string.unit_mph
            )
        }
    }

    private fun formatNumber(
        value: Double,
        fractionDigits: Int,
        locale: Locale
    ): String {
        val sanitized = if (abs(value) < 1e-9) 0.0 else value
        return NumberFormat.getNumberInstance(locale).apply {
            roundingMode = RoundingMode.HALF_UP
            minimumFractionDigits = fractionDigits
            maximumFractionDigits = fractionDigits
        }.format(sanitized)
    }

    private fun resolveFromPlatformOrCountry(locale: Locale): ResolvedMeasurementSystem {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val system = LocaleData.getMeasurementSystem(ULocale.forLocale(locale))
                if (system != null) {
                    return if (system == LocaleData.MeasurementSystem.US) {
                        ResolvedMeasurementSystem.IMPERIAL
                    } else {
                        ResolvedMeasurementSystem.METRIC
                    }
                }
            } catch (_: Throwable) {
                // Local JVM unit tests use stub android.jar; fall back cleanly to ISO country check.
            }
        }
        val country = locale.country.uppercase(Locale.ROOT)
        return if (country in IMPERIAL_COUNTRIES) {
            ResolvedMeasurementSystem.IMPERIAL
        } else {
            ResolvedMeasurementSystem.METRIC
        }
    }

    private fun toDmsComponent(
        coordinate: Double,
        positiveHemisphere: String,
        negativeHemisphere: String
    ): String {
        val hemisphere = if (coordinate >= 0.0) positiveHemisphere else negativeHemisphere
        val absCoord = abs(coordinate)
        var degrees = floor(absCoord).toInt()
        val minutesFloat = (absCoord - degrees) * 60.0
        var minutes = floor(minutesFloat).toInt()
        var secondsTenths = ((minutesFloat - minutes) * 600.0).roundToInt()
        if (secondsTenths >= 600) {
            secondsTenths -= 600
            minutes += 1
        }
        if (minutes >= 60) {
            minutes -= 60
            degrees += 1
        }
        val secondsFormatted = String.format(Locale.US, "%d.%d", secondsTenths / 10, secondsTenths % 10)
        return "${degrees}°${minutes}'${secondsFormatted}\" $hemisphere"
    }
}
