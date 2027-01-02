package app.pistelab.android.domain.france

import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SnowConditionGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FrenchLivePackTest {

    @Test
    fun `catalog exposes 20 unique French resorts with valid SI elevations coordinates and live UIDs`() {
        val presets = FrenchResortCatalog.ALL_PRESETS
        assertEquals(20, presets.size)
        assertEquals(20, presets.map { it.id }.toSet().size)
        assertEquals(20, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(20, FrenchResortKey.entries.size)

        for (preset in presets) {
            assertTrue(preset.id.startsWith("fr_"), "ID should start with fr_: ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit > base for ${preset.id}")
            assertTrue(preset.latitude in 42.0..46.8, "Latitude in France for ${preset.id}")
            assertTrue(preset.longitude in -1.0..7.5, "Longitude in France for ${preset.id}")
            assertTrue(preset.matchRadiusMeters >= 5_000.0, "Reasonable match radius for ${preset.id}")
            assertTrue(preset.skiresortUid > 0, "Positive UID for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl?.startsWith("https://") == true, "HTTPS webcam for ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "HTTPS page for ${cam.id}")
            }
        }

        // 19 out of 20 resorts have verified live HTTPS JPEG webcams (Val Cenis has none currently)
        val resortsWithWebcams = presets.count { it.webcams.isNotEmpty() }
        assertTrue(resortsWithWebcams >= 19, "Expected at least 19 resorts with verified webcams")

        val batchUrl = FrenchResortCatalog.BATCH_LIVEDATA_URL
        assertTrue(batchUrl.startsWith("https://www.skiresort.info/livedatalist.json?uids="))
        assertTrue(batchUrl.contains("246")) // Les 3 Vallées
        assertTrue(batchUrl.contains("11331")) // Chamonix
        assertTrue(batchUrl.contains("567")) // Saint-Lary
    }

    @Test
    fun `matches French resorts by name alias and GPS coordinates`() {
        assertEquals(
            FrenchResortCatalog.LES_3_VALLEES,
            FrenchResortCatalog.findByNameOrAlias("Val Thorens")
        )
        assertEquals(
            FrenchResortCatalog.CHAMONIX,
            FrenchResortCatalog.findByNameOrAlias("Chamonix Mont-Blanc")
        )
        assertEquals(
            FrenchResortCatalog.ALPE_DHUEZ,
            FrenchResortCatalog.findByNameOrAlias("Alpe d'Huez")
        )
        assertEquals(
            FrenchResortCatalog.TIGNES_VAL_DISERE,
            FrenchResortCatalog.findByLocation(45.4683, 6.9056)
        )
        assertEquals(
            FrenchResortCatalog.GRAND_TOURMALET,
            FrenchResortCatalog.findByLocation(42.9089, 0.1456)
        )

        val regionalMatch = RegionalResortCatalog.matchPreset(
            resortName = "Avoriaz",
            latitude = null,
            longitude = null
        )
        assertNotNull(regionalMatch)
        assertEquals(ResortCountry.FR, regionalMatch?.country)
        assertEquals("fr_portes_du_soleil", regionalMatch?.id)
        assertEquals(
            BuiltInLiveFeedTarget.FrenchResort(FrenchResortKey.PORTES_DU_SOLEIL),
            regionalMatch?.liveFeedTarget
        )

        val chamonixWebcams = FrenchResortCatalog.nearestOfficialWebcams(45.9237, 6.8694, maxCount = 3)
        assertTrue(chamonixWebcams.isNotEmpty())
        assertTrue(chamonixWebcams.all { it.previewImageUrl?.startsWith("https://") == true })
    }

    @Test
    fun `resolves French Alps and Pyrenees mountain country correctly`() {
        assertEquals(
            ResortCountry.FR,
            RegionalResortCatalog.resolveMountainCountry(latitude = 45.2980, longitude = 6.5800)
        )
        assertEquals(
            ResortCountry.FR,
            RegionalResortCatalog.resolveMountainCountry(latitude = 42.9089, longitude = 0.1456)
        )
        assertFalse(FrenchResortCatalog.isInFrenchMountains(48.8566, 2.3522)) // Paris
    }

    @Test
    fun `parses SkiResort info livedatalist JSON for French resorts and converts snow depth to SI meters`() {
        val sampleJson = """
            {
              "246": {
                "status": "open",
                "liftsOpen": 132,
                "liftsTot": 156,
                "slopeOpen": 540.5,
                "slopeTot": 600.0,
                "snowTop": 245,
                "snowBase": 95,
                "snowreportSnowquality": "Powder",
                "lastchange": "2027-01-02 08:30:00"
              },
              "11331": {
                "status": "closed",
                "liftsOpen": 0,
                "liftsTot": 47,
                "slopeOpen": 0,
                "slopeTot": 152.0,
                "snowTop": 120,
                "snowBase": 30,
                "snowreportSnowquality": "Hard",
                "lastchange": "2027-01-02 07:00:00"
              }
            }
        """.trimIndent()

        val parsed = FrenchLiveFeedParser.parseBatchJson(
            rawJson = sampleJson,
            fetchedAtEpochMs = 1_767_342_600_000L
        ).getOrThrow()

        assertEquals(2, parsed.size)

        val l3v = parsed[246]
        assertNotNull(l3v)
        assertEquals(FrenchOperatingStatus.OPEN, l3v?.operatingStatus)
        assertEquals(132, l3v?.liftsOpen)
        assertEquals(156, l3v?.liftsTotal)
        assertEquals(540.5f, l3v?.slopesOpenKm ?: 0f, 0.01f)
        assertEquals(600.0f, l3v?.slopesTotalKm ?: 0f, 0.01f)
        assertEquals(245, l3v?.snowSummitCm)
        assertEquals(95, l3v?.snowBaseCm)
        assertEquals("Powder", l3v?.snowQuality)

        val snapshot = l3v!!.toResortLiveStatusSnapshot(
            centerLatitude = FrenchResortCatalog.LES_3_VALLEES.latitude,
            centerLongitude = FrenchResortCatalog.LES_3_VALLEES.longitude
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(132, snapshot.openLiftsCount)
        assertEquals(156, snapshot.totalLiftsCount)
        assertEquals(2.45f, snapshot.maxSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(0.95f, snapshot.minSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snapshot.bestSnowConditionGrade)

        val chx = parsed[11331]
        assertNotNull(chx)
        assertEquals(FrenchOperatingStatus.CLOSED, chx?.operatingStatus)
        assertEquals(0, chx?.liftsOpen)
        assertEquals(47, chx?.liftsTotal)
        assertEquals(120, chx?.snowSummitCm)
    }
}
