package app.pistelab.android.ui.i18n

import app.pistelab.android.R
import app.pistelab.android.data.sensor.BarometerDataSource
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.SlopeUnit
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UnitFormatterTest {

    private val localeUs = Locale.US
    private val localeSk = Locale.forLanguageTag("sk-SK")

    @Test
    fun `resolves SYSTEM_DEFAULT by country fallback`() {
        assertEquals(
            ResolvedMeasurementSystem.IMPERIAL,
            UnitFormatter.resolveMeasurementSystem(MeasurementSystem.SYSTEM_DEFAULT, localeUs)
        )
        assertEquals(
            ResolvedMeasurementSystem.METRIC,
            UnitFormatter.resolveMeasurementSystem(MeasurementSystem.SYSTEM_DEFAULT, localeSk)
        )
    }

    @Test
    fun `formats SI meters into localized metric kilometers and imperial miles`() {
        val metricSk = UnitFormatter.formatDistance(
            meters = 12_400.0,
            preference = MeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("12,40", metricSk.numericText)
        assertEquals(R.string.unit_km, metricSk.unitResId)

        val subKmMetric = UnitFormatter.formatDistance(
            meters = 450.0,
            preference = MeasurementSystem.METRIC,
            locale = localeUs,
            allowSubKilometerMeters = true
        )
        assertEquals("450", subKmMetric.numericText)
        assertEquals(R.string.unit_m, subKmMetric.unitResId)

        val imperialUs = UnitFormatter.formatDistance(
            meters = 1_609.344,
            preference = MeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("1.00", imperialUs.numericText)
        assertEquals(R.string.unit_mi, imperialUs.unitResId)
    }

    @Test
    fun `formats SI speed for live integer display and 1-decimal detail display`() {
        val liveMetric = UnitFormatter.formatLiveSpeed(
            speedMps = 20f,
            preference = MeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("72", liveMetric.numericText)
        assertEquals(R.string.unit_kmh, liveMetric.unitResId)

        val detailMetric = UnitFormatter.formatDetailSpeed(
            speedMps = 19.0f,
            preference = MeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("68,4", detailMetric.numericText)
        assertEquals(R.string.unit_kmh, detailMetric.unitResId)

        val liveImperial = UnitFormatter.formatLiveSpeed(
            speedMps = 10f,
            preference = MeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("22", liveImperial.numericText)
        assertEquals(R.string.unit_mph, liveImperial.unitResId)
    }

    @Test
    fun `formats altitude, temperature, and slope conversions from SI units`() {
        val altImperial = UnitFormatter.formatAltitude(
            meters = 1_960.0,
            preference = MeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("6,430", altImperial.numericText)
        assertEquals(R.string.unit_ft, altImperial.unitResId)

        val tempImperial = UnitFormatter.formatTemperature(
            celsius = -10f,
            preference = MeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("14", tempImperial.numericText)
        assertEquals(R.string.unit_fahrenheit, tempImperial.unitResId)

        val slopePercent = UnitFormatter.formatSlope(
            slopeDegrees = 45f,
            slopeUnit = SlopeUnit.PERCENT,
            locale = localeUs
        )
        assertEquals("100", slopePercent.numericText)
        assertEquals(R.string.unit_percent, slopePercent.unitResId)
        assertTrue(slopePercent.compactUnit)
    }

    @Test
    fun `formatSlope clamps impossible near-vertical outliers so grade percent never explodes to 1200 percent`() {
        // 85.236 deg corresponds to raw tan = 12.0 (1200%), 90 deg corresponds to raw tan -> infinity
        val clamped85 = UnitFormatter.formatSlope(
            slopeDegrees = 85.236f,
            slopeUnit = SlopeUnit.PERCENT,
            locale = localeUs
        )
        assertEquals("173", clamped85.numericText)

        val clamped90 = UnitFormatter.formatSlope(
            slopeDegrees = 90.0f,
            slopeUnit = SlopeUnit.PERCENT,
            locale = localeUs
        )
        assertEquals("173", clamped90.numericText)

        val nanSlope = UnitFormatter.formatSlope(
            slopeDegrees = Float.NaN,
            slopeUnit = SlopeUnit.PERCENT,
            locale = localeUs
        )
        assertEquals("0", nanSlope.numericText)

        // Barometer 7-sample rolling median rejects 2-sample IP68 grip pressure spike
        val medianHpa = BarometerDataSource.computeMedianFloat(
            listOf(980.00f, 980.01f, 980.45f, 980.50f, 980.00f, 979.99f, 980.01f)
        )
        assertEquals(980.01f, medianHpa, 0.02f)
    }

    @Test
    fun `formats SOS altitude with dual feet and meters when imperial is active`() {
        val sosUiText = UnitFormatter.formatSosAltitude(
            meters = 1_960.0,
            preference = MeasurementSystem.IMPERIAL,
            locale = localeUs
        ) as UiText.StringResource

        assertEquals(R.string.format_sos_altitude_dual, sosUiText.resId)
        assertEquals("6,430", sosUiText.args[0])
        assertEquals("1,960", sosUiText.args[2])
    }

    @Test
    fun `formats decimal and DMS coordinates for SOS card`() {
        val decimal = UnitFormatter.formatDecimalCoordinates(48.94321, 19.59123)
        assertEquals("48.94321° N, 19.59123° E", decimal)

        val dms = UnitFormatter.formatDmsCoordinates(48.94321, 19.59123)
        assertEquals("48°56'35.6\" N, 19°35'28.4\" E", dms)
    }

    @Test
    fun `formats snowfall and snow depth in metric cm and imperial inches`() {
        val metricStorm = UnitFormatter.formatSnowfall(
            cm = 18.6,
            resolvedSystem = ResolvedMeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("19", metricStorm.numericText)
        assertEquals(R.string.unit_cm, metricStorm.unitResId)

        val metricDusting = UnitFormatter.formatSnowfall(
            cm = 0.4,
            resolvedSystem = ResolvedMeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("0,4", metricDusting.numericText)
        assertEquals(R.string.unit_cm, metricDusting.unitResId)

        val metricZero = UnitFormatter.formatSnowfall(
            cm = 0.0,
            resolvedSystem = ResolvedMeasurementSystem.METRIC,
            locale = localeUs
        )
        assertEquals("0", metricZero.numericText)
        assertEquals(R.string.unit_cm, metricZero.unitResId)

        val imperialMid = UnitFormatter.formatSnowfall(
            cm = 12.7, // exactly 5.0 in
            resolvedSystem = ResolvedMeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("5.0", imperialMid.numericText)
        assertEquals(R.string.unit_in, imperialMid.unitResId)

        val imperialBig = UnitFormatter.formatSnowfall(
            cm = 30.48, // exactly 12.0 in
            resolvedSystem = ResolvedMeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("12", imperialBig.numericText)
        assertEquals(R.string.unit_in, imperialBig.unitResId)

        val depthMetric = UnitFormatter.formatSnowDepthMeters(
            meters = 1.45,
            resolvedSystem = ResolvedMeasurementSystem.METRIC,
            locale = localeSk
        )
        assertEquals("145", depthMetric.numericText)
        assertEquals(R.string.unit_cm, depthMetric.unitResId)

        val depthImperial = UnitFormatter.formatSnowDepth(
            cm = 127.0, // 50 in
            resolvedSystem = ResolvedMeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("50", depthImperial.numericText)
        assertEquals(R.string.unit_in, depthImperial.unitResId)

        val invalidSafe = UnitFormatter.formatSnowfall(
            cm = Double.NaN,
            resolvedSystem = ResolvedMeasurementSystem.IMPERIAL,
            locale = localeUs
        )
        assertEquals("0", invalidSafe.numericText)
        assertEquals(R.string.unit_in, invalidSafe.unitResId)
    }
}
