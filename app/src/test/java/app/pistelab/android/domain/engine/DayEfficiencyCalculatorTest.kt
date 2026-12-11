package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.SpeedColorInterpolator
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DayEfficiencyCalculatorTest {

    @Test
    fun `handles zero duration session safely without division by zero`() {
        val zero = DayEfficiencyCalculator.calculate(
            skiDurationMs = 0L,
            liftDurationMs = 0L,
            queueDurationMs = 0L,
            idleDurationMs = 0L
        )

        assertEquals(0L, zero.totalDurationMs)
        assertEquals(0, zero.efficiencyPercent)
        assertEquals(0, zero.skiPercent)
        assertEquals(0, zero.liftPercent)
        assertEquals(0, zero.queuePercent)
        assertEquals(0, zero.idlePercent)
        assertEquals(0f, zero.skiFraction)
    }

    @Test
    fun `computes 4-state percentages that sum strictly to 100 including equal thirds`() {
        // 2h skiing (7200s), 2h lift (7200s), 40m queue (2400s), 1h20m lodge (4800s) -> total 6h (21600s)
        val realistic = DayEfficiencyCalculator.calculate(
            skiDurationMs = 7_200_000L,
            liftDurationMs = 7_200_000L,
            queueDurationMs = 2_400_000L,
            idleDurationMs = 4_800_000L
        )
        assertEquals(
            100,
            realistic.skiPercent + realistic.liftPercent + realistic.queuePercent + realistic.idlePercent
        )
        assertEquals(34, realistic.skiPercent)
        assertEquals(33, realistic.liftPercent)
        assertEquals(11, realistic.queuePercent)
        assertEquals(22, realistic.idlePercent)
        assertEquals(34, realistic.efficiencyPercent)

        // Equal 3-way split (33.33% + 33.33% + 33.33% + 0%) -> must sum to 100%
        val thirds = DayEfficiencyCalculator.calculate(
            skiDurationMs = 1_000L,
            liftDurationMs = 1_000L,
            queueDurationMs = 1_000L,
            idleDurationMs = 0L
        )
        assertEquals(
            100,
            thirds.skiPercent + thirds.liftPercent + thirds.queuePercent + thirds.idlePercent
        )
    }

    @Test
    fun `verifies SI wind speed mps converts once without 3_6x double multiplication and speed gradient colors match spec`() {
        // 10.0 m/s stored from Open-Meteo (wind_speed_unit=ms) -> exactly 36 km/h or 22 mph
        val metricWind = UnitFormatter.formatLiveSpeed(
            speedMps = 10.0f,
            preference = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertEquals("36", metricWind.numericText)

        val imperialWind = UnitFormatter.formatDetailSpeed(
            speedMps = 10.0f,
            preference = MeasurementSystem.IMPERIAL,
            locale = Locale.US
        )
        assertEquals("22.4", imperialWind.numericText)

        // 4-stop speed gradient anchors
        assertEquals("#00E5FF", SpeedColorInterpolator.colorHexForFraction(0.00f))
        assertEquals("#22E58A", SpeedColorInterpolator.colorHexForFraction(0.35f))
        assertEquals("#FFB300", SpeedColorInterpolator.colorHexForFraction(0.70f))
        assertEquals("#FF2E54", SpeedColorInterpolator.colorHexForFraction(1.00f))
    }
}
