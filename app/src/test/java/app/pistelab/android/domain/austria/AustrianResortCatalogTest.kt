package app.pistelab.android.domain.austria

import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AustrianResortCatalogTest {

    @Test
    fun `contains all 24 Austrian ski resorts with valid stations webcams live targets and EAWS codes`() {
        assertEquals(24, AustrianResortCatalog.ALL_PRESETS.size)
        assertEquals(24, AustrianResortCatalog.LIVE_FEED_PRESETS.size)

        val uniqueIds = AustrianResortCatalog.ALL_PRESETS.map { it.id }.toSet()
        assertEquals(24, uniqueIds.size)
        assertEquals(AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID.keys, uniqueIds)

        val intermapsCount = AustrianResortCatalog.ALL_PRESETS.count {
            it.liveFeedTarget is BuiltInLiveFeedTarget.IntermapsResort
        }
        val tmrCount = AustrianResortCatalog.ALL_PRESETS.count {
            it.liveFeedTarget is BuiltInLiveFeedTarget.TmrSite
        }
        assertEquals(21, intermapsCount)
        assertEquals(3, tmrCount)

        for (preset in AustrianResortCatalog.ALL_PRESETS) {
            assertTrue(preset.id.startsWith("at_"), "Expected at_ prefix for ${preset.id}")
            assertTrue(
                preset.matchRadiusMeters in 3_500.0..6_500.0,
                "Expected tight matchRadiusMeters (3500..6500) for ${preset.id}, got ${preset.matchRadiusMeters}"
            )
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Elevation order for ${preset.id}")
            assertTrue(preset.geoSphereStationIds.isNotEmpty(), "Missing GeoSphere stations for ${preset.id}")
            for (stationId in preset.geoSphereStationIds) {
                assertNotNull(
                    AustrianStationsAndWebcams.GEOSPHERE_STATIONS_BY_ID[stationId],
                    "Unknown GeoSphere station $stationId in ${preset.id}"
                )
            }
            assertEquals(
                preset.federalState,
                AustrianFederalState.fromRegionCode(preset.avalancheRegionCode),
                "Avalanche region ${preset.avalancheRegionCode} does not match ${preset.federalState} for ${preset.id}"
            )
            assertEquals(
                preset.federalState,
                AustrianAvalancheCatalog.resolveStateForCoordinate(preset.latitude, preset.longitude),
                "Coordinate state mismatch for ${preset.id}"
            )
            assertTrue(
                AustrianStationsAndWebcams.isInAustrianAlps(preset.latitude, preset.longitude),
                "Expected ${preset.id} to lie inside Austrian Alps"
            )
            assertEquals(
                AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID[preset.id].orEmpty(),
                preset.webcams,
                "Webcams mismatch for ${preset.id}"
            )
            val fav = preset.toFavoriteResort()
            assertEquals("AT", fav.countryCode)
            assertEquals(preset.id, fav.id)
        }
    }

    @Test
    fun `matchPreset and searchPresets normalize German umlauts and eszett cleanly`() {
        assertEquals("at_soelden", AustrianResortCatalog.matchPreset(resortName = "Sölden")?.id)
        assertEquals("at_soelden", AustrianResortCatalog.matchPreset(resortName = "Soelden")?.id)
        assertEquals("at_moelltaler", AustrianResortCatalog.matchPreset(resortName = "Mölltaler Gletscher")?.id)
        assertEquals("at_moelltaler", AustrianResortCatalog.matchPreset(resortName = "Moelltaler")?.id)
        assertEquals("at_kitzski", AustrianResortCatalog.matchPreset(resortName = "Kitzbühel")?.id)
        assertEquals("at_kitzski", AustrianResortCatalog.matchPreset(resortName = "Kitzbuehel")?.id)
        assertEquals("at_oetscher", AustrianResortCatalog.matchPreset(resortName = "Lackenhof am Ötscher")?.id)
        assertEquals("at_oetscher", AustrianResortCatalog.matchPreset(resortName = "Oetscher")?.id)
        assertEquals("at_oetscher", AustrianResortCatalog.matchPreset(resortName = "Großer Ötscher")?.id)
        assertEquals("at_nassfeld", AustrianResortCatalog.matchPreset(resortName = "Naßfeld")?.id)
        assertEquals("at_nassfeld", AustrianResortCatalog.matchPreset(resortName = "Nassfeld")?.id)
        assertEquals("at_hinterstoder", AustrianResortCatalog.matchPreset(resortName = "Hinterstoder Höß")?.id)
        assertEquals("at_ski_arlberg", AustrianResortCatalog.matchPreset(resortName = "St. Anton am Arlberg")?.id)

        assertTrue(AustrianResortCatalog.searchPresets("soelden").any { it.id == "at_soelden" })
        assertTrue(AustrianResortCatalog.searchPresets("naßfeld").any { it.id == "at_nassfeld" })
        assertTrue(AustrianResortCatalog.searchPresets("kitzbuehel").any { it.id == "at_kitzski" })
        assertTrue(AustrianResortCatalog.searchPresets("a").isEmpty())
    }

    @Test
    fun `tight GPS radii disambiguate dense Austrian resort clusters`() {
        // Semmering (NÖ) vs Stuhleck (STMK)
        assertEquals(
            "at_semmering",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.SEMMERING.latitude,
                longitude = AustrianResortCatalog.SEMMERING.longitude
            )?.id
        )
        assertEquals(
            "at_stuhleck",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.STUHLECK.latitude,
                longitude = AustrianResortCatalog.STUHLECK.longitude
            )?.id
        )

        // Saalbach vs Zell am See vs Kitzsteinhorn
        assertEquals(
            "at_saalbach",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.SAALBACH.latitude,
                longitude = AustrianResortCatalog.SAALBACH.longitude
            )?.id
        )
        assertEquals(
            "at_zell_am_see",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.ZELL_AM_SEE.latitude,
                longitude = AustrianResortCatalog.ZELL_AM_SEE.longitude
            )?.id
        )
        assertEquals(
            "at_kitzsteinhorn",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.KITZSTEINHORN.latitude,
                longitude = AustrianResortCatalog.KITZSTEINHORN.longitude
            )?.id
        )

        // Kitzbühel vs SkiWelt
        assertEquals(
            "at_kitzski",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.KITZSKI.latitude,
                longitude = AustrianResortCatalog.KITZSKI.longitude
            )?.id
        )
        assertEquals(
            "at_skiwelt",
            AustrianResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.SKIWELT.latitude,
                longitude = AustrianResortCatalog.SKIWELT.longitude
            )?.id
        )

        // Outside Austria returns null
        assertNull(AustrianResortCatalog.matchPreset(resortName = "Zermatt", latitude = 46.0207, longitude = 7.7491))
    }
}
