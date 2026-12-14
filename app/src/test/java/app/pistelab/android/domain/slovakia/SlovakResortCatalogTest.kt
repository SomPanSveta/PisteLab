package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SlovakHtmlResortKey
import app.pistelab.android.domain.weather.ResortSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SlovakResortCatalogTest {

    @Test
    fun `all 15 Slovak ski resort presets have valid coordinates elevations live feeds stations and avalanche regions`() {
        assertEquals(15, SlovakResortCatalog.ALL_PRESETS.size)
        assertEquals(4, SlovakResortCatalog.TMR_PRESETS.size)
        assertEquals(15, SlovakResortCatalog.LIVE_FEED_PRESETS.size)

        val expectedIds = setOf(
            "sk_jasna",
            "sk_tatranska_lomnica",
            "sk_strbske_pleso",
            "sk_stary_smokovec",
            "sk_donovaly",
            "sk_rohace_spalena",
            "sk_bachledka",
            "sk_kubinska_hola",
            "sk_vratna",
            "sk_velka_raca",
            "sk_malino_brdo",
            "sk_martinky",
            "sk_orava_snow",
            "sk_valcianska",
            "sk_telgart"
        )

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
        assertEquals(expectedIds, ids)

        val tmrCount = SlovakResortCatalog.LIVE_FEED_PRESETS.count {
            it.resolvedLiveFeedTarget() is BuiltInLiveFeedTarget.TmrSite
        }
        val htmlCount = SlovakResortCatalog.LIVE_FEED_PRESETS.count {
            it.resolvedLiveFeedTarget() is BuiltInLiveFeedTarget.SlovakHtmlResort
        }
        assertEquals(4, tmrCount)
        assertEquals(11, htmlCount)
        assertEquals(SlovakHtmlResortKey.entries.size, htmlCount)
        assertEquals(
            BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VRATNA),
            SlovakResortCatalog.VRATNA.resolvedLiveFeedTarget()
        )

        // All HZS EAWS avalanche regions SK-01..SK-08 are covered by presets
        val coveredRegions = SlovakResortCatalog.ALL_PRESETS.map { it.avalancheRegion }.toSet()
        assertEquals(EawsAvalancheRegion.entries.toSet(), coveredRegions)

        // All 20 verified SHMÚ 1-minute stations have unique ind_kli IDs, valid coords, and valid elevations
        assertEquals(20, SlovakResortCatalog.ALL_SHMU_STATIONS.size)
        assertEquals(20, SlovakResortCatalog.SHMU_STATIONS_BY_ID.size)
        val expectedStationIds = setOf(
            11930, 11916, 11931, 11933, 11958,
            11936, 11876, 11894, 11938, 11935,
            11919, 11868, 11934, 11918, 11908,
            11892, 11872, 11893, 11866, 11865
        )
        assertEquals(expectedStationIds, SlovakResortCatalog.SHMU_STATIONS_BY_ID.keys)
        for (station in SlovakResortCatalog.ALL_SHMU_STATIONS) {
            assertTrue(station.latitude in 48.6..49.6, "Unexpected station lat for ${station.name}")
            assertTrue(station.longitude in 18.6..21.1, "Unexpected station lon for ${station.name}")
            assertTrue(station.elevationMeters in 350..2700, "Unexpected station elev for ${station.name}")
            assertTrue(
                SlovakResortCatalog.isInSlovakMountains(station.latitude, station.longitude),
                "Station ${station.name} must sit inside Slovak mountain bounds"
            )
        }

        // All 36 verified webcams have unique IDs, valid HTTPS URLs, and valid elevations
        assertEquals(36, SlovakResortCatalog.ALL_WEBCAMS.size)
        val camIds = HashSet<String>()
        for (cam in SlovakResortCatalog.ALL_WEBCAMS) {
            assertTrue(camIds.add(cam.id), "Duplicate webcam id: ${cam.id}")
            assertTrue(cam.previewImageUrl.startsWith("https://"), "Non-HTTPS preview URL for ${cam.id}")
            assertTrue(cam.webPageUrl.startsWith("https://"), "Non-HTTPS page URL for ${cam.id}")
            assertTrue(cam.elevationMeters in 500..2700, "Invalid elevation for ${cam.id}")
        }
        assertTrue("sk_donovaly_buly" in camIds)
        assertTrue("sk_donovaly_nova_hola" in camIds)
        assertTrue("sk_bachledka_dolina" in camIds)
        assertTrue("sk_bachledka_magura" in camIds)
        assertTrue("sk_malino_sedacka" in camIds)
        assertTrue("sk_malino_hrabovo" in camIds)
        assertTrue("sk_martinky_1" in camIds)
        assertTrue("sk_martinky_5" in camIds)
        assertTrue("sk_telgart_tresnik" in camIds)
        assertTrue("sk_telgart_stodolisko" in camIds)

        // All 4 TMR resorts must carry HTTPS webcam preview and live page URLs
        for (tmrPreset in SlovakResortCatalog.TMR_PRESETS) {
            assertTrue(tmrPreset.webcams.isNotEmpty(), "Missing webcams for ${tmrPreset.name}")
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
        assertEquals(SlovakResortCatalog.VELKA_RACA.id, SlovakResortCatalog.matchPreset(resortName = "Snowparadise Veľká Rača")?.id)
        assertEquals(SlovakResortCatalog.MALINO_BRDO.id, SlovakResortCatalog.matchPreset(resortName = "Malinô Brdo")?.id)
        assertEquals(SlovakResortCatalog.MARTINKY.id, SlovakResortCatalog.matchPreset(resortName = "Winter Park Martinky")?.id)
        assertEquals(SlovakResortCatalog.ORAVA_SNOW.id, SlovakResortCatalog.matchPreset(resortName = "Orava Snow")?.id)
        assertEquals(SlovakResortCatalog.VALCIANSKA.id, SlovakResortCatalog.matchPreset(resortName = "Snowland Valčianska dolina")?.id)
        assertEquals(SlovakResortCatalog.TELGART.id, SlovakResortCatalog.matchPreset(resortName = "Ski Telgárt")?.id)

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

        // Arbitrary GPS point in High Tatras and eastern SK (Kojšovská hoľa) resolve SHMÚ & HZS
        assertTrue(SlovakResortCatalog.isInSlovakMountains(49.16, 20.12))
        assertTrue(SlovakResortCatalog.isInSlovakMountains(48.7829, 20.9870))
        assertTrue(SlovakResortCatalog.resolveShmuStations(latitude = 49.16, longitude = 20.12).isNotEmpty())
        assertTrue(SlovakResortCatalog.resolveShmuStations(latitude = 48.7829, longitude = 20.9870).isNotEmpty())
        assertNotNull(SlovakResortCatalog.resolveAvalancheRegion(latitude = 49.16, longitude = 20.12))

        // CZ Beskydy (lon < 18.60) & foreign Alps coordinates remain outside Slovak mountain bounds
        assertFalse(SlovakResortCatalog.isInSlovakMountains(49.44, 18.45))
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
