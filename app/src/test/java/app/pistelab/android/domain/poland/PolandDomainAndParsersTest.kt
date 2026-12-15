package app.pistelab.android.domain.poland

import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.PolishNativeResortKey
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PolandDomainAndParsersTest {

    private val warsawZone: ZoneId = ZoneId.of("Europe/Warsaw")

    private fun warsawEpochMs(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(warsawZone).toInstant().toEpochMilli()

    // -------------------------------------------------------------------------
    // ImgwWeatherParser tests
    // -------------------------------------------------------------------------

    @Test
    fun `parseSynopPayload parses known Polish mountain stations in SI units and Europe Warsaw time`() {
        val synopJson = """
            [
              {
                "id_stacji": "12650",
                "stacja": "Kasprowy Wierch",
                "data_pomiaru": "2026-12-15",
                "godzina_pomiaru": "8",
                "temperatura": "-7.4",
                "predkosc_wiatru": "14",
                "kierunek_wiatru": "250",
                "wilgotnosc_wzgledna": "88.0",
                "suma_opadu": "2.4",
                "cisnienie": null
              },
              {
                "id_stacji": "12625",
                "stacja": "Zakopane",
                "data_pomiaru": "2026-12-15",
                "godzina_pomiaru": "8",
                "temperatura": "-1.5",
                "predkosc_wiatru": "3",
                "kierunek_wiatru": "210",
                "wilgotnosc_wzgledna": "76.5",
                "suma_opadu": "0.2",
                "cisnienie": "1018.4"
              },
              {
                "id_stacji": "12375",
                "stacja": "Warszawa",
                "data_pomiaru": "2026-12-15",
                "godzina_pomiaru": "8",
                "temperatura": "3.0",
                "predkosc_wiatru": "4",
                "kierunek_wiatru": "180",
                "wilgotnosc_wzgledna": "80.0",
                "suma_opadu": "0",
                "cisnienie": "1015.0"
              }
            ]
        """.trimIndent()

        val readings = ImgwWeatherParser.parseSynopPayload(synopJson).getOrThrow()
        assertEquals(2, readings.size)

        val kasprowy = readings.first { it.station.synopId == "12650" }
        assertEquals(warsawEpochMs(2026, 12, 15, 8, 0), kasprowy.observedAtEpochMs)
        assertEquals(-7.4f, kasprowy.temperatureCelsius)
        assertEquals(14f, kasprowy.windSpeedMs)
        assertEquals(250f, kasprowy.windDirectionDegrees)
        assertEquals(88, kasprowy.relativeHumidityPercent)
        assertEquals(2.4f, kasprowy.precipitationMm)
        assertNull(kasprowy.pressureHpa)
        assertNull(kasprowy.windGustMs)

        val zakopane = readings.first { it.station.synopId == "12625" }
        assertEquals(1018.4f, zakopane.pressureHpa)
        assertEquals(77, zakopane.relativeHumidityPercent)
    }

    @Test
    fun `parseMeteoStationPayload parses gusts and rejects null-only or stale rows`() {
        val nowMs = warsawEpochMs(2026, 12, 15, 9, 0)
        val freshMeteoJson = """
            [
              {
                "kod_stacji": "349190650",
                "nazwa_stacji": "KASPROWY WIERCH",
                "temperatura_powietrza": "-8.1",
                "temperatura_powietrza_data": "2026-12-14 11:10:00",
                "wiatr_srednia_predkosc": "12.5",
                "wiatr_srednia_predkosc_data": "2026-12-14 11:10:00",
                "wiatr_predkosc_maksymalna": "18.2",
                "wiatr_predkosc_maksymalna_data": "2026-12-14 11:10:00",
                "wiatr_poryw_10min": "21.6",
                "wiatr_poryw_10min_data": "2026-12-14 11:10:00",
                "wiatr_kierunek": "260",
                "wiatr_kierunek_data": "2026-12-14 11:10:00",
                "wilgotnosc_wzgledna": "91.2",
                "wilgotnosc_wzgledna_data": "2026-12-14 11:10:00",
                "opad_10min": "0.5",
                "opad_10min_data": "2026-12-14 11:10:00"
              }
            ]
        """.trimIndent()

        val parsed = ImgwWeatherParser.parseMeteoStationPayload(
            rawJson = freshMeteoJson,
            station = PolishStationsAndWebcams.STATION_KASPROWY_WIERCH,
            nowEpochMs = nowMs
        ).getOrThrow()

        assertEquals(warsawEpochMs(2026, 12, 14, 11, 10), parsed.observedAtEpochMs)
        assertEquals(-8.1f, parsed.temperatureCelsius)
        assertEquals(12.5f, parsed.windSpeedMs)
        assertEquals(21.6f, parsed.windGustMs)
        assertEquals(260f, parsed.windDirectionDegrees)
        assertEquals(91, parsed.relativeHumidityPercent)
        assertEquals(0.5f, parsed.precipitationMm)
        assertTrue(parsed.isWindHoldRisk)

        // Null-only / precip-only station must be rejected
        val precipOnlyJson = """
            [
              {
                "kod_stacji": "250150150",
                "nazwa_stacji": "PRECIP ONLY",
                "temperatura_powietrza": null,
                "wiatr_srednia_predkosc": null,
                "wiatr_predkosc_maksymalna": null,
                "wiatr_poryw_10min": null,
                "wilgotnosc_wzgledna": null,
                "opad_10min": "0.0",
                "opad_10min_data": "2026-12-15 08:00:00"
              }
            ]
        """.trimIndent()
        val precipOnlyResult = ImgwWeatherParser.parseMeteoStationPayload(
            rawJson = precipOnlyJson,
            station = PolishStationsAndWebcams.STATION_SZKLARSKA_POREBA,
            nowEpochMs = nowMs
        )
        assertTrue(precipOnlyResult.isFailure)

        // >48h stale station (e.g. stuck sensor) must be rejected
        val staleJson = """
            [
              {
                "kod_stacji": "249190440",
                "nazwa_stacji": "STALE STATION",
                "temperatura_powietrza": "14.2",
                "temperatura_powietrza_data": "2026-06-22 12:00:00"
              }
            ]
        """.trimIndent()
        val staleResult = ImgwWeatherParser.parseMeteoStationPayload(
            rawJson = staleJson,
            station = PolishStationsAndWebcams.STATION_KORBIELOW,
            nowEpochMs = nowMs
        )
        assertTrue(staleResult.isFailure)
    }

    @Test
    fun `mergeStationReadings prefers fresher synop while enriching gusts from meteo`() {
        val kasprowy = PolishStationsAndWebcams.STATION_KASPROWY_WIERCH
        val zakopane = PolishStationsAndWebcams.STATION_ZAKOPANE

        val synopKasprowy = ImgwStationReading(
            station = kasprowy,
            observedAtEpochMs = warsawEpochMs(2026, 12, 15, 8, 0),
            temperatureCelsius = -7.4f,
            windSpeedMs = 14.0f,
            windGustMs = null,
            windDirectionDegrees = 250f,
            relativeHumidityPercent = 88,
            pressureHpa = null,
            precipitationMm = 2.4f
        )
        val meteoKasprowy = ImgwStationReading(
            station = kasprowy,
            observedAtEpochMs = warsawEpochMs(2026, 12, 14, 11, 10),
            temperatureCelsius = -8.1f,
            windSpeedMs = 12.5f,
            windGustMs = 21.6f,
            windDirectionDegrees = 260f,
            relativeHumidityPercent = 91,
            pressureHpa = null,
            precipitationMm = 0.5f
        )

        // For Zakopane, test the reverse: fresher meteo preserves pressureHpa from synop
        val synopZakopane = ImgwStationReading(
            station = zakopane,
            observedAtEpochMs = warsawEpochMs(2026, 12, 15, 8, 0),
            temperatureCelsius = -1.5f,
            windSpeedMs = 3.0f,
            pressureHpa = 1018.4f
        )
        val meteoZakopane = ImgwStationReading(
            station = zakopane,
            observedAtEpochMs = warsawEpochMs(2026, 12, 15, 8, 20),
            temperatureCelsius = -1.2f,
            windSpeedMs = 3.5f,
            windGustMs = 6.0f,
            pressureHpa = null
        )

        val merged = ImgwWeatherParser.mergeStationReadings(
            synopReadings = listOf(synopKasprowy, synopZakopane),
            meteoReadings = listOf(meteoKasprowy, meteoZakopane),
            targetStations = listOf(kasprowy, zakopane)
        )

        assertEquals(2, merged.size)

        val mergedKasprowy = merged[0]
        assertEquals(-7.4f, mergedKasprowy.temperatureCelsius)
        assertEquals(14.0f, mergedKasprowy.windSpeedMs)
        assertEquals(21.6f, mergedKasprowy.windGustMs)
        assertEquals(synopKasprowy.observedAtEpochMs, mergedKasprowy.observedAtEpochMs)

        val mergedZakopane = merged[1]
        assertEquals(-1.2f, mergedZakopane.temperatureCelsius)
        assertEquals(6.0f, mergedZakopane.windGustMs)
        assertEquals(1018.4f, mergedZakopane.pressureHpa)
        assertEquals(meteoZakopane.observedAtEpochMs, mergedZakopane.observedAtEpochMs)
    }

    // -------------------------------------------------------------------------
    // PolishAvalancheCatalog tests
    // -------------------------------------------------------------------------

    @Test
    fun `resolveRegion resolves all 4 Polish TOPR and GOPR regions and returns null outside`() {
        assertEquals(
            PolishAvalancheRegion.TATRY,
            PolishAvalancheCatalog.resolveRegion(49.2323, 19.9817) // Kasprowy Wierch
        )
        assertEquals(
            PolishAvalancheRegion.KARKONOSZE,
            PolishAvalancheCatalog.resolveRegion(50.8058, 15.5133) // Szrenica
        )
        assertEquals(
            PolishAvalancheRegion.BABIA_GORA,
            PolishAvalancheCatalog.resolveRegion(49.6228, 19.5514) // Mosorny Groń
        )
        assertEquals(
            PolishAvalancheRegion.BIESZCZADY,
            PolishAvalancheCatalog.resolveRegion(49.1578, 22.5517) // Połonina Wetlińska
        )

        // Non-avalanche ranges / outside regions
        assertNull(PolishAvalancheCatalog.resolveRegion(52.2297, 21.0122)) // Warsaw
        assertNull(PolishAvalancheCatalog.resolveRegion(49.6870, 18.9990)) // Szczyrk (Beskid Śląski)
        assertNull(PolishAvalancheCatalog.resolveRegion(50.3358, 16.3897)) // Zieleniec
        assertNull(PolishAvalancheCatalog.resolveRegion(Double.NaN, 19.98))

        assertTrue(PolishAvalancheRegion.TATRY.isTopr)
        assertFalse(PolishAvalancheRegion.KARKONOSZE.isTopr)
        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-15/2026-12-15-PL-12.json",
            PolishAvalancheRegion.TATRY.eawsBulletinUrl("2026-12-15")
        )
        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-15/2026-12-15-PL.json",
            PolishAvalancheRegion.KARKONOSZE.eawsBulletinUrl("2026-12-15")
        )
        assertNull(PolishAvalancheRegion.TATRY.eawsRawUrl("2026-12-15"))
        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-15/2026-12-15-PL.raw.json",
            PolishAvalancheRegion.KARKONOSZE.eawsRawUrl("2026-12-15")
        )
    }

    // -------------------------------------------------------------------------
    // PolishResortCatalog tests
    // -------------------------------------------------------------------------

    @Test
    fun `catalog contains exactly 20 unique Polish ski resorts with valid live feeds and SI elevations`() {
        val presets = PolishResortCatalog.ALL_PRESETS
        assertEquals(20, presets.size)
        assertEquals(20, presets.map { it.id }.toSet().size)

        val tmrPresets = presets.filter { it.liveFeedTarget is BuiltInLiveFeedTarget.TmrSite }
        val nativePresets = presets.filter { it.liveFeedTarget is BuiltInLiveFeedTarget.PolishNativeResort }
        assertEquals(1, tmrPresets.size)
        assertEquals(BuiltInLiveFeedTarget.TmrSite.SZCZYRK, tmrPresets.first().liveFeedTarget)
        assertEquals(19, nativePresets.size)
        assertEquals(
            PolishNativeResortKey.entries.toSet(),
            nativePresets.map { (it.liveFeedTarget as BuiltInLiveFeedTarget.PolishNativeResort).key }.toSet()
        )

        for (preset in presets) {
            assertTrue(preset.id.startsWith("pl_"), "Resort ID must start with pl_: ${preset.id}")
            assertTrue(preset.latitude in 49.0..51.1, "Invalid latitude for ${preset.id}")
            assertTrue(preset.longitude in 15.0..23.0, "Invalid longitude for ${preset.id}")
            assertTrue(
                preset.summitElevationMeters > preset.baseElevationMeters,
                "Summit must exceed base for ${preset.id}"
            )
            assertTrue(preset.baseElevationMeters > 300, "Base elevation too low for ${preset.id}")

            val fav = preset.toFavoriteResort()
            assertEquals("PL", fav.countryCode)
            assertEquals(preset.id, fav.id)
            assertEquals(preset.summitElevationMeters, fav.summitElevationMeters)
            assertEquals(preset.baseElevationMeters, fav.baseElevationMeters)
        }
    }

    @Test
    fun `resort lookup helpers match by ID, coordinates, and Polish or ASCII names`() {
        assertEquals(PolishResortCatalog.SZCZYRK, PolishResortCatalog.findById("pl_szczyrk"))
        assertNull(PolishResortCatalog.findById("pl_nonexistent"))

        assertEquals(
            PolishResortCatalog.KASPROWY_WIERCH,
            PolishResortCatalog.findNearest(49.2325, 19.9819)
        )
        assertNull(PolishResortCatalog.findNearest(52.2297, 21.0122))

        assertEquals(
            PolishResortCatalog.KOTELNICA_BIALCZANSKA,
            PolishResortCatalog.matchPreset(resortName = "Białka Tatrzańska")
        )
        assertEquals(
            PolishResortCatalog.KOTELNICA_BIALCZANSKA,
            PolishResortCatalog.matchPreset(resortName = "bialka tatrzanska")
        )
        assertEquals(
            PolishResortCatalog.WISLA_SOSZOW,
            PolishResortCatalog.matchPreset(resortName = "Wisla Soszow")
        )

        val searchResults = PolishResortCatalog.searchPresets("zakopane")
        assertTrue(searchResults.contains(PolishResortCatalog.KASPROWY_WIERCH))
        assertTrue(searchResults.contains(PolishResortCatalog.SZYMOSZKOWA))
        assertTrue(searchResults.contains(PolishResortCatalog.HARENDA))
    }

    // -------------------------------------------------------------------------
    // PolishStationsAndWebcams tests
    // -------------------------------------------------------------------------

    @Test
    fun `stations catalog has 37 unique IMGW stations and nearest station lookup works`() {
        val stations = PolishStationsAndWebcams.ALL_STATIONS
        assertEquals(37, stations.size)
        assertEquals(37, stations.map { it.id }.toSet().size)
        assertEquals(37, stations.map { it.meteoCode }.toSet().size)

        for (st in stations) {
            assertTrue(st.elevationMeters > 200, "Unexpected elevation for ${st.name}")
            assertTrue(st.latitude in 49.0..51.1, "Invalid lat for ${st.name}")
            assertTrue(st.longitude in 15.0..23.0, "Invalid lon for ${st.name}")
        }

        val nearestKasprowy = PolishStationsAndWebcams.findNearestStations(49.2323, 19.9817, limit = 3)
        assertEquals(3, nearestKasprowy.size)
        assertEquals(PolishStationsAndWebcams.STATION_KASPROWY_WIERCH, nearestKasprowy.first())

        val nearestKarpacz = PolishStationsAndWebcams.findNearestStations(50.7495, 15.7302, limit = 3)
        assertEquals(3, nearestKarpacz.size)
        assertEquals(PolishStationsAndWebcams.STATION_SNIEZKA, nearestKarpacz.first())
    }

    @Test
    fun `all configured Polish webcams are unique HTTPS URLs and Pilsko omits broken webcam`() {
        val uniqueUrls = HashSet<String>()
        var totalWebcams = 0

        for (preset in PolishResortCatalog.ALL_PRESETS) {
            if (preset.id == "pl_pilsko") {
                assertTrue(preset.webcams.isEmpty(), "Pilsko broken webcam must be omitted")
            } else {
                assertTrue(preset.webcams.isNotEmpty(), "Expected verified webcam(s) for ${preset.id}")
            }
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl.startsWith("https://"), "Webcam must be HTTPS: ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "Webcam page must be HTTPS: ${cam.id}")
                assertTrue(uniqueUrls.add(cam.previewImageUrl), "Duplicate webcam URL: ${cam.previewImageUrl}")
                totalWebcams++
            }
        }

        assertTrue(totalWebcams >= 35, "Expected at least 35 verified Polish webcams, got $totalWebcams")
        assertNotNull(PolishStationsAndWebcams.WEBCAMS_BY_RESORT_ID["pl_szczyrk"])
    }
}
