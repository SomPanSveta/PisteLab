package app.pistelab.android.domain.germany

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DwdPoiCsvParserTest {

    private val realFeldbergCsv = """
        surface observations;Parameter description;cloud_cover_total;daily_mean_of_temperature_previous_day;depth_of_new_snow;dew_point_temperature_at_2_meter_above_ground;dry_bulb_temperature_at_2_meter_above_ground;horizontal_visibility;maximum_wind_speed_last_hour;mean_wind_direction_during_last_10 min_at_10_meters_above_ground;mean_wind_speed_during last_10_min_at_10_meters_above_ground;pressure_reduced_to_mean_sea_level;relative_humidity;total_snow_depth
        10908;Unit;%;Grad C;cm;Grad C;Grad C;km;km/h;Grad;km/h;hPa;%;cm
        Datum;Uhrzeit (UTC);Wolkenbedeckung;mittlere Temperatur (vergangener Tag, 2m);Neuschneehoehe;Taupunkttemperatur (2m);Temperatur (2m);Sichtweite;Windboen (letzte Stunde);Windrichtung;Windgeschwindigkeit;Druck (auf Meereshoehe);Relative Feuchte;Schneehoehe
        14.12.26;11:00;100;---;---;-2;-1,8;0,1;48;260;30;1012,4;99;30
        14.12.26;10:00;100;---;5;-1,8;-1,6;0,1;44;250;30;1012,0;99;30
        14.12.26;09:00;100;---;---;-1,7;-1,5;0,1;49;240;27;1011,8;99;28
    """.trimIndent()

    @Test
    fun `parses real DWD Open Data POI CSV with German decimal commas and SI conversions`() {
        val result = DwdPoiCsvParser.parsePoiCsv(realFeldbergCsv, GermanStationsAndWebcams.DWD_FELDBERG)
        assertTrue(result.isSuccess)
        val reading = result.getOrThrow()

        assertEquals("dwd_10908", reading.stationId)
        assertEquals("Feldberg / Schwarzwald", reading.stationName)
        assertEquals(1486, reading.elevationMeters)
        assertEquals(GermanyWeatherSource.DWD_OPEN_DATA, reading.source)
        assertEquals(Instant.parse("2026-12-14T11:00:00Z").toEpochMilli(), reading.observedAtEpochMs)

        assertEquals(-1.8f, reading.temperatureC!!, 0.01f)
        assertEquals(-2.0f, reading.dewPointC!!, 0.01f)
        // 30 km/h -> 8.333 m/s, 48 km/h -> 13.333 m/s
        assertEquals(30f / 3.6f, reading.windSpeedMps!!, 0.01f)
        assertEquals(48f / 3.6f, reading.windGustMps!!, 0.01f)
        assertEquals(260f, reading.windDirectionDeg!!, 0.01f)
        assertEquals(1012.4f, reading.pressureHpa!!, 0.01f)
        assertEquals(99, reading.humidityPct)
        assertEquals(100, reading.cloudCoverPct)
        assertEquals(0.1f, reading.visibilityKm!!, 0.01f)
        // 30 cm -> 0.30 m, 5 cm new snow from previous synoptic hour -> 0.05 m
        assertEquals(0.30f, reading.snowDepthMeters!!, 0.001f)
        assertEquals(0.05f, reading.newSnow24hMeters!!, 0.001f)
    }

    @Test
    fun `falls back to earlier synoptic row when latest row has missing snow depth`() {
        val csvWithMissingLatestSnow = """
            Datum;Uhrzeit (UTC);Temperatur (2m);Windgeschwindigkeit;Windboen (letzte Stunde);Windrichtung;Schneehoehe
            14.12.26;11:00;-10,6;29;50;310;---
            14.12.26;06:00;-11,2;25;42;300;125
        """.trimIndent()

        val reading = DwdPoiCsvParser.parsePoiCsv(
            csvWithMissingLatestSnow,
            GermanStationsAndWebcams.DWD_ZUGSPITZE
        ).getOrThrow()

        assertEquals(-10.6f, reading.temperatureC!!, 0.01f)
        assertEquals(1.25f, reading.snowDepthMeters!!, 0.001f)
        assertEquals(50f / 3.6f, reading.windGustMps!!, 0.01f)
        assertNull(reading.newSnow24hMeters)
    }

    @Test
    fun `fails cleanly on empty or malformed CSV`() {
        assertTrue(DwdPoiCsvParser.parsePoiCsv("", GermanStationsAndWebcams.DWD_ZUGSPITZE).isFailure)
        assertTrue(DwdPoiCsvParser.parsePoiCsv("not;a;valid;csv", GermanStationsAndWebcams.DWD_ZUGSPITZE).isFailure)
        assertNull(DwdPoiCsvParser.parseGermanFloat("---"))
        assertEquals(-1.8f, DwdPoiCsvParser.parseGermanFloat("-1,8")!!, 0.001f)
    }
}
