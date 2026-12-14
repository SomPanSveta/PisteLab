package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.weather.ResortSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SlovakResortCatalogTest {

    @Test
    fun `all 9 Slovak ski resort presets have valid coordinates elevations stations and avalanche regions`() {
        assertEquals(9, SlovakResortCatalog.ALL_PRESETS.size)
        assertEquals(4, SlovakResortCatalog.TMR_PRESETS.size)

        val ids = HashSet<String>()
        for (preset in SlovakResortCatalog.ALL_PRESETS) {
            assertTrue(ids.add(preset.id), "Duplicate preset id: ${preset.id}")
            assertTrue(preset.latitude in 48.5..49.6, "Unexpected latitude for ${preset.name}")
            assertTrue(preset.longitude in 18.5..20.7, "Unexpected longitude for ${preset.name}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit must exceed base for ${preset.name}")
            assertTrue(preset.baseElevationMeters >= 500, "Base elevation invalid for ${preset.name}")
            assertTrue(preset.shmuStationIds.isNotEmpty(), "Missing SHMÚ stations for ${preset.name}")
            for (stationId in preset.shmuStationIds) {
                assertNotNull(SlovakResortCatalog.SHMU_STATIONS_BY_ID[stationId], "Unknown SHMÚ station $stationId")
            }

            val fav = preset.toFavoriteResort()
            assertEquals("SK", fav.countryCode)
            assertEquals(ResortSource.PRESET, fav.source)
            assertEquals(preset.summitElevationMeters, fav.summitElevationMeters)
            assertEquals(preset.baseElevationMeters, fav.baseElevationMeters)
        }

        // All 4 TMR resorts must carry HTTPS webcam preview and live page URLs
        for (tmrPreset in SlovakResortCatalog.TMR_PRESETS) {
            assertTrue(tmrPreset.webcams.isNotEmpty(), "Missing webcams for ${tmrPreset.name}")
            for (cam in tmrPreset.webcams) {
                assertTrue(cam.previewImageUrl.startsWith("https://"))
                assertTrue(cam.webPageUrl.startsWith("https://"))
                assertTrue(cam.elevationMeters in 800..2700)
            }
        }
    }

    @Test
    fun `matches Slovak resorts by diacritics-free names aliases and GPS coordinates`() {
        assertEquals(SlovakResortCatalog.JASNA.id, SlovakResortCatalog.matchPreset(resortName = "Jasna")?.id)
        assertEquals(SlovakResortCatalog.JASNA.id, SlovakResortCatalog.matchPreset(resortName = "Chopok Sever")?.id)
        assertEquals(SlovakResortCatalog.TATRANSKA_LOMNICA.id, SlovakResortCatalog.matchPreset(resortName = "Tatranska Lomnica")?.id)
        assertEquals(SlovakResortCatalog.STRBSKE_PLESO.id, SlovakResortCatalog.matchPreset(resortName = "Štrbské Pleso")?.id)
        assertEquals(SlovakResortCatalog.STRBSKE_PLESO.id, SlovakResortCatalog.matchPreset(resortName = "Solisko")?.id)
        assertEquals(SlovakResortCatalog.STARY_SMOKOVEC.id, SlovakResortCatalog.matchPreset(resortName = "Hrebienok")?.id)
        assertEquals(SlovakResortCatalog.DONOVALY.id, SlovakResortCatalog.matchPreset(resortName = "PARK SNOW Donovaly")?.id)
        assertEquals(SlovakResortCatalog.ROHACE_SPALENA.id, SlovakResortCatalog.matchPreset(resortName = "Roháče Spálená")?.id)
        assertEquals(SlovakResortCatalog.BACHLEDKA.id, SlovakResortCatalog.matchPreset(resortName = "Bachledka")?.id)
        assertEquals(SlovakResortCatalog.KUBINSKA_HOLA.id, SlovakResortCatalog.matchPreset(resortName = "Kubinska hola")?.id)
        assertEquals(SlovakResortCatalog.VRATNA.id, SlovakResortCatalog.matchPreset(resortName = "Vrátna dolina")?.id)

        // GPS proximity matching
        assertEquals(
            SlovakResortCatalog.JASNA.id,
            SlovakResortCatalog.matchPreset(latitude = 48.9436, longitude = 19.5892)?.id
        )
        assertEquals(
            SlovakResortCatalog.TATRANSKA_LOMNICA.id,
            SlovakResortCatalog.matchPreset(latitude = 49.1890, longitude = 20.2340)?.id
        )
        assertEquals(
            SlovakResortCatalog.STRBSKE_PLESO.id,
            SlovakResortCatalog.matchPreset(latitude = 49.1380, longitude = 20.0590)?.id
        )

        // Foreign resorts must NOT falsely match Slovak presets (including English word "Lucky")
        assertNull(SlovakResortCatalog.matchPreset(resortName = "Zermatt", latitude = 46.0207, longitude = 7.7491))
        assertNull(SlovakResortCatalog.matchPreset(resortName = "St. Anton", latitude = 47.1296, longitude = 10.2682))
        assertNull(SlovakResortCatalog.matchPreset(resortName = "Lucky Peak Ski Area", latitude = 43.55, longitude = -116.05))
        assertEquals(
            SlovakResortCatalog.JASNA.id,
            SlovakResortCatalog.matchPreset(resortName = "Jasná Lúčky")?.id
        )
    }

    @Test
    fun `resolves SHMU stations and EAWS avalanche regions strictly within Slovak mountain bounds`() {
        val jasnaStations = SlovakResortCatalog.resolveShmuStations(preset = SlovakResortCatalog.JASNA)
        assertEquals(11916, jasnaStations.first().stationId)
        assertEquals(
            EawsAvalancheRegion.SK_05,
            SlovakResortCatalog.resolveAvalancheRegion(preset = SlovakResortCatalog.JASNA)
        )

        val tlStations = SlovakResortCatalog.resolveShmuStations(preset = SlovakResortCatalog.TATRANSKA_LOMNICA)
        assertEquals(listOf(11931, 11930, 11934), tlStations.map { it.stationId })
        assertEquals(
            EawsAvalancheRegion.SK_01,
            SlovakResortCatalog.resolveAvalancheRegion(preset = SlovakResortCatalog.TATRANSKA_LOMNICA)
        )

        val spStations = SlovakResortCatalog.resolveShmuStations(preset = SlovakResortCatalog.STRBSKE_PLESO)
        assertEquals(11933, spStations.first().stationId)
        assertEquals(
            EawsAvalancheRegion.SK_02,
            SlovakResortCatalog.resolveAvalancheRegion(preset = SlovakResortCatalog.STRBSKE_PLESO)
        )

        // Arbitrary GPS point in High Tatras resolves nearest SHMÚ stations and avalanche region
        assertTrue(SlovakResortCatalog.isInSlovakMountains(49.16, 20.12))
        assertTrue(SlovakResortCatalog.resolveShmuStations(latitude = 49.16, longitude = 20.12).isNotEmpty())
        assertNotNull(SlovakResortCatalog.resolveAvalancheRegion(latitude = 49.16, longitude = 20.12))

        // Foreign Alps coordinates return no Slovak SHMÚ stations and no HZS avalanche region
        assertFalse(SlovakResortCatalog.isInSlovakMountains(47.2692, 11.4041))
        assertTrue(SlovakResortCatalog.resolveShmuStations(latitude = 47.2692, longitude = 11.4041).isEmpty())
        assertNull(SlovakResortCatalog.resolveAvalancheRegion(latitude = 47.2692, longitude = 11.4041))
    }

    @Test
    fun `local preset search finds resorts case-insensitively and diacritics-insensitively`() {
        val results = SlovakResortCatalog.searchPresets("lomnica")
        assertEquals(listOf(SlovakResortCatalog.TATRANSKA_LOMNICA.id), results.map { it.id })

        val tatryResults = SlovakResortCatalog.searchPresets("tatry")
        assertTrue(tatryResults.size >= 4)

        assertTrue(SlovakResortCatalog.searchPresets("a").isEmpty())
        assertTrue(SlovakResortCatalog.searchPresets("chamonix").isEmpty())
    }
}
