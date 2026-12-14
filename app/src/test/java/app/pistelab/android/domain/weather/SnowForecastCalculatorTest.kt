package app.pistelab.android.domain.weather

import app.pistelab.android.data.remote.weather.SnowForecastRepository
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SnowForecastCalculatorTest {

    private val isoMinuteFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    private val testResort = FavoriteResort(
        id = "jasna_chopok",
        name = "Jasná Chopok",
        countryCode = "SK",
        latitude = 48.9432,
        longitude = 19.5912,
        summitElevationMeters = 2_024,
        baseElevationMeters = 943,
        isPinned = true,
        source = ResortSource.PINNED
    )

    @Test
    fun `attributes overnight (D-1 16_00 to D 07_59) and daytime (D 08_00 to D 15_59) snowfall accurately across day boundaries`() {
        val startDate = LocalDate.of(2026, 1, 15)
        val times = mutableListOf<String>()
        val snowfall = mutableListOf<Double?>()

        // Build 3 full days (72 hours): Jan 15, Jan 16, Jan 17
        for (dayOffset in 0L..2L) {
            val date = startDate.plusDays(dayOffset)
            for (hour in 0..23) {
                times.add(date.atTime(hour, 0).format(isoMinuteFormatter))
                val cm = when {
                    // Jan 15 00:00..07:59 -> Jan 15 overnight (2.0 cm at 03:00, 1.5 cm at 07:00)
                    dayOffset == 0L && hour == 3 -> 2.0
                    dayOffset == 0L && hour == 7 -> 1.5
                    // Jan 15 08:00..15:59 -> Jan 15 daytime (1.0 cm at 08:00, 3.0 cm at 15:00)
                    dayOffset == 0L && hour == 8 -> 1.0
                    dayOffset == 0L && hour == 15 -> 3.0
                    // Jan 15 16:00..23:59 -> Jan 16 overnight (4.0 cm at 16:00, 2.5 cm at 23:00)
                    dayOffset == 0L && hour == 16 -> 4.0
                    dayOffset == 0L && hour == 23 -> 2.5
                    // Jan 16 00:00..07:59 -> Jan 16 overnight (3.5 cm at 00:00, 2.0 cm at 07:00)
                    dayOffset == 1L && hour == 0 -> 3.5
                    dayOffset == 1L && hour == 7 -> 2.0
                    // Jan 16 08:00..15:59 -> Jan 16 daytime (2.0 cm at 11:00, 1.5 cm at 15:00)
                    dayOffset == 1L && hour == 11 -> 2.0
                    dayOffset == 1L && hour == 15 -> 1.5
                    // Jan 16 16:00..23:59 -> Jan 17 overnight (5.0 cm at 20:00)
                    dayOffset == 1L && hour == 20 -> 5.0
                    // Jan 17 00:00..07:59 -> Jan 17 overnight (1.0 cm at 06:00)
                    dayOffset == 2L && hour == 6 -> 1.0
                    else -> 0.0
                }
                snowfall.add(cm)
            }
        }

        val forecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(
                timeIso = times,
                snowfallCm = snowfall
            ),
            fetchedAtEpochMs = 1_700_000_000_000L,
            timezoneId = "Europe/Bratislava",
            nowLocalDateTime = LocalDateTime.of(2026, 1, 15, 9, 0)
        )

        assertEquals(3, forecast.days.size)

        val day15 = forecast.days[0]
        assertEquals("2026-01-15", day15.dateIso)
        assertEquals(3.5, day15.overnightSnowfallCm, 1e-6)
        assertEquals(4.0, day15.daytimeSnowfallCm, 1e-6)
        assertEquals(7.5, day15.totalSnowfallCm, 1e-6)
        assertFalse(day15.isPowderAlert)

        val day16 = forecast.days[1]
        assertEquals("2026-01-16", day16.dateIso)
        // Jan 15 (16:00=4.0, 23:00=2.5) + Jan 16 (00:00=3.5, 07:00=2.0) = 12.0 cm overnight
        assertEquals(12.0, day16.overnightSnowfallCm, 1e-6)
        // Jan 16 (11:00=2.0, 15:00=1.5) = 3.5 cm daytime
        assertEquals(3.5, day16.daytimeSnowfallCm, 1e-6)
        assertEquals(15.5, day16.totalSnowfallCm, 1e-6)
        assertTrue(day16.isPowderAlert)

        val day17 = forecast.days[2]
        assertEquals("2026-01-17", day17.dateIso)
        // Jan 16 (20:00=5.0) + Jan 17 (06:00=1.0) = 6.0 cm overnight
        assertEquals(6.0, day17.overnightSnowfallCm, 1e-6)
        assertEquals(0.0, day17.daytimeSnowfallCm, 1e-6)
        assertEquals(6.0, day17.totalSnowfallCm, 1e-6)

        // At 09:00 on Jan 15, nextOvernight highlights tonight -> Jan 16 morning (12.0 cm)
        assertEquals(12.0, forecast.nextOvernightSnowfallCm, 1e-6)
        // Next 24h from Jan 15 09:00 through Jan 16 08:59:
        // Jan 15 15:00 (3.0) + 16:00 (4.0) + 23:00 (2.5) + Jan 16 00:00 (3.5) + 07:00 (2.0) = 15.0 cm
        assertEquals(15.0, forecast.next24hSnowfallCm, 1e-6)
        // Total across all 3 aggregated days = 7.5 + 15.5 + 6.0 = 29.0 cm
        assertEquals(29.0, forecast.total10DaySnowfallCm, 1e-6)
    }

    @Test
    fun `before 08_00 local time nextOvernight selects current morning fresh snowfall`() {
        val date = LocalDate.of(2026, 2, 1)
        val times = (0..23).map { h -> date.atTime(h, 0).format(isoMinuteFormatter) }
        val snowfall = (0..23).map { h -> if (h in 1..5) 2.5 else 0.0 } // 12.5 cm early morning

        val forecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(timeIso = times, snowfallCm = snowfall),
            fetchedAtEpochMs = 1_700_000_000_000L,
            timezoneId = "Europe/Bratislava",
            nowLocalDateTime = LocalDateTime.of(2026, 2, 1, 6, 30)
        )

        assertEquals(12.5, forecast.nextOvernightSnowfallCm, 1e-6)
        assertTrue(forecast.days.first().isPowderAlert)
    }

    @Test
    fun `computes freezing level min, max, and 08_00-16_00 daytime average plus snow depth in cm`() {
        val date = LocalDate.of(2026, 1, 20)
        val times = (0..23).map { h -> date.atTime(h, 0).format(isoMinuteFormatter) }
        // Midnight-early morning cold (600 m), daytime 08..16 linearly 1000..1800 (avg = 1400 m),
        // late evening spike (2400 m) should NOT distort daytime avg
        val freezing = (0..23).map { h ->
            when {
                h < 8 -> 600.0
                h in 8..16 -> 1_000.0 + (h - 8) * 100.0
                else -> 2_400.0
            }
        }
        val snowDepthMeters = (0..23).map { 1.45 } // 1.45 m -> 145 cm
        val temps = (0..23).map { h -> if (h in 11..15) -2.0 else -11.0 }

        val forecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(
                timeIso = times,
                temperatureC = temps,
                snowDepthMeters = snowDepthMeters,
                freezingLevelMeters = freezing
            ),
            fetchedAtEpochMs = 1_700_000_000_000L,
            timezoneId = "Europe/Bratislava",
            nowLocalDateTime = LocalDateTime.of(2026, 1, 20, 8, 0)
        )

        val day = forecast.days.single()
        assertEquals(600.0, day.freezingLevelMinMeters!!, 1e-6)
        assertEquals(2_400.0, day.freezingLevelMaxMeters!!, 1e-6)
        assertEquals(1_400.0, day.freezingLevelDayAvgMeters!!, 1e-6)
        assertEquals(145.0, day.snowDepthCm!!, 1e-6)
        assertEquals(-11.0, day.tempMinC!!, 1e-6)
        assertEquals(-2.0, day.tempMaxC!!, 1e-6)
    }

    @Test
    fun `classifies WindRiskTier across all sustained and gust thresholds and restricts daily max to ski hours`() {
        assertEquals(WindRiskTier.CALM, SnowForecastCalculator.classifyWindRisk(5.0, 9.9))
        assertEquals(WindRiskTier.MODERATE, SnowForecastCalculator.classifyWindRisk(6.0, 10.0))
        assertEquals(WindRiskTier.MODERATE, SnowForecastCalculator.classifyWindRisk(10.9, 14.9))
        assertEquals(WindRiskTier.HIGH, SnowForecastCalculator.classifyWindRisk(11.0, 12.0))
        assertEquals(WindRiskTier.HIGH, SnowForecastCalculator.classifyWindRisk(9.0, 15.0))
        assertEquals(WindRiskTier.WIND_HOLD_RISK, SnowForecastCalculator.classifyWindRisk(15.0, 16.0))
        assertEquals(WindRiskTier.WIND_HOLD_RISK, SnowForecastCalculator.classifyWindRisk(10.0, 20.0))

        // Verify night gale at 02:00 does NOT trigger daytime ski-hour WIND_HOLD_RISK
        val date = LocalDate.of(2026, 1, 22)
        val times = (0..23).map { h -> date.atTime(h, 0).format(isoMinuteFormatter) }
        val wind = (0..23).map { h -> if (h == 2) 22.0 else 6.0 }
        val gusts = (0..23).map { h -> if (h == 2) 30.0 else if (h == 12) 12.0 else 8.0 }

        val forecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(
                timeIso = times,
                windSpeedMps = wind,
                windGustsMps = gusts
            ),
            fetchedAtEpochMs = 1_700_000_000_000L,
            timezoneId = "Europe/Bratislava",
            nowLocalDateTime = LocalDateTime.of(2026, 1, 22, 8, 0)
        )

        val day = forecast.days.single()
        assertEquals(6.0, day.summitWindMaxMps, 1e-6)
        assertEquals(12.0, day.summitGustMaxMps, 1e-6)
        assertEquals(WindRiskTier.MODERATE, day.windRiskTier)
    }

    @Test
    fun `evaluates powder alert thresholds cleanly`() {
        assertTrue(SnowForecastCalculator.isPowderAlert(overnightSnowfallCm = 10.0, totalSnowfallCm = 10.0))
        assertFalse(SnowForecastCalculator.isPowderAlert(overnightSnowfallCm = 9.9, totalSnowfallCm = 14.9))
        assertTrue(SnowForecastCalculator.isPowderAlert(overnightSnowfallCm = 4.0, totalSnowfallCm = 15.0))
        assertFalse(SnowForecastCalculator.isPowderAlert(overnightSnowfallCm = Double.NaN, totalSnowfallCm = 0.0))
    }

    @Test
    fun `handles missing, null, NaN, negative, mismatched arrays and malformed timestamps without crashing`() {
        val emptyForecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(timeIso = emptyList()),
            fetchedAtEpochMs = 1_000L,
            timezoneId = ""
        )
        assertTrue(emptyForecast.days.isEmpty())
        assertEquals(0.0, emptyForecast.next24hSnowfallCm, 1e-6)
        assertEquals("UTC", emptyForecast.timezoneId)

        val partialForecast = SnowForecastCalculator.calculate(
            resort = testResort,
            input = HourlySnowForecastInput(
                timeIso = listOf("not-a-date", "2026-01-25T06:00", "2026-01-25T10:00", ""),
                temperatureC = listOf(null, Double.NaN, -5.0),
                snowfallCm = listOf(-3.0, null, Double.POSITIVE_INFINITY),
                snowDepthMeters = listOf(null),
                freezingLevelMeters = emptyList(),
                windSpeedMps = listOf(-2.0, null),
                windGustsMps = listOf(null, Double.NaN),
                weatherCode = listOf(999, null, 73),
                precipProbabilityPct = listOf(null, 150)
            ),
            fetchedAtEpochMs = 2_000L,
            timezoneId = "Europe/Bratislava",
            nowLocalDateTime = LocalDateTime.of(2026, 1, 25, 6, 0)
        )

        assertEquals(1, partialForecast.days.size)
        val day = partialForecast.days.single()
        assertEquals("2026-01-25", day.dateIso)
        assertEquals(0.0, day.overnightSnowfallCm, 1e-6)
        assertEquals(0.0, day.daytimeSnowfallCm, 1e-6)
        assertNull(day.snowDepthCm)
        assertNull(day.freezingLevelDayAvgMeters)
        assertEquals(-5.0, day.tempMinC!!, 1e-6)
        assertEquals(-5.0, day.tempMaxC!!, 1e-6)
        assertEquals(0.0, day.summitWindMaxMps, 1e-6)
        assertEquals(WindRiskTier.CALM, day.windRiskTier)
        assertEquals(73, day.weatherCode)
        assertEquals(100, day.precipProbabilityPct)
    }

    @Test
    fun `deduplicates pinned, visited, and offline pack resorts by normalized name and proximity`() {
        val pinned = listOf(
            FavoriteResort(
                id = "geo_1",
                name = "Jasna",
                countryCode = "SK",
                latitude = 48.9432,
                longitude = 19.5912,
                summitElevationMeters = null,
                isPinned = true,
                source = ResortSource.PINNED
            )
        )
        val visited = listOf(
            FavoriteResort(
                id = "visited_jasna",
                name = "Jasná",
                latitude = 48.9440,
                longitude = 19.5920,
                summitElevationMeters = 2_024,
                baseElevationMeters = 943,
                source = ResortSource.VISITED
            ),
            FavoriteResort(
                id = "visited_zermatt",
                name = "Zermatt",
                latitude = 46.0207,
                longitude = 7.7491,
                summitElevationMeters = 3_883,
                baseElevationMeters = 1_620,
                source = ResortSource.VISITED
            )
        )
        val offline = listOf(
            FavoriteResort(
                id = "offline_1",
                name = "Resort 48.94°, 19.59°",
                latitude = 48.9435,
                longitude = 19.5915,
                source = ResortSource.OFFLINE_PACK
            ),
            FavoriteResort(
                id = "offline_2",
                name = "Chamonix",
                latitude = 45.9237,
                longitude = 6.8694,
                source = ResortSource.OFFLINE_PACK
            )
        )

        val merged = SnowForecastRepository.mergeAndDeduplicateResorts(
            pinned = pinned,
            visited = visited,
            offlinePacks = offline
        )

        assertEquals(3, merged.size)
        // Pinned Jasna stays first and gets enriched with visited summit/base elevation
        assertEquals("geo_1", merged[0].id)
        assertTrue(merged[0].isPinned)
        assertEquals(2_024, merged[0].summitElevationMeters)
        assertEquals(943, merged[0].baseElevationMeters)
        assertNotNull(merged.firstOrNull { it.name == "Zermatt" })
        assertNotNull(merged.firstOrNull { it.name == "Chamonix" })
    }
}
