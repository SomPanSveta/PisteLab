package app.pistelab.android.domain.sweden

import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SnowConditionGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SwedishLivePackTest {

    @Test
    fun `catalog exposes 18 unique Swedish resorts with valid SI elevations coordinates and live UIDs`() {
        val presets = SwedishResortCatalog.ALL_PRESETS
        assertEquals(18, presets.size)
        assertEquals(18, presets.map { it.id }.toSet().size)
        assertEquals(18, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(18, SwedishResortKey.entries.size)

        for (preset in presets) {
            assertTrue(preset.id.startsWith("se_"), "ID should start with se_: ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit > base for ${preset.id}")
            assertTrue(preset.latitude in 60.0..69.0, "Latitude in Sweden for ${preset.id}")
            assertTrue(preset.longitude in 12.0..21.0, "Longitude in Sweden for ${preset.id}")
            assertTrue(preset.matchRadiusMeters >= 5_000.0, "Reasonable match radius for ${preset.id}")
            assertTrue(preset.skiresortUid > 0, "Positive UID for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl?.startsWith("https://") == true, "HTTPS webcam for ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "HTTPS page for ${cam.id}")
            }
        }

        // 11 resorts have 20 binary-verified HTTPS JPEG webcams
        val totalWebcams = presets.sumOf { it.webcams.size }
        assertEquals(20, totalWebcams)

        val batchUrl = SwedishResortCatalog.BATCH_LIVEDATA_URL
        assertTrue(batchUrl.startsWith("https://www.skiresort.info/livedatalist.json?uids="))
        assertTrue(batchUrl.contains("438")) // Åre
        assertTrue(batchUrl.contains("5892")) // Sälen Lindvallen
        assertTrue(batchUrl.contains("430")) // Riksgränsen
    }

    @Test
    fun `matches Swedish resorts by name alias including Swedish diacritics and GPS coordinates`() {
        assertEquals(
            SwedishResortCatalog.ARE,
            SwedishResortCatalog.findByNameOrAlias("Åre")
        )
        assertEquals(
            SwedishResortCatalog.IDRE_FJALL,
            SwedishResortCatalog.findByNameOrAlias("Idre Fjäll")
        )
        assertEquals(
            SwedishResortCatalog.SALEN_LINDVALLEN,
            SwedishResortCatalog.findByNameOrAlias("Lindvallen")
        )
        assertEquals(
            SwedishResortCatalog.ARE,
            SwedishResortCatalog.findByLocation(63.3990, 13.0815)
        )
        assertEquals(
            SwedishResortCatalog.RIKSGRANSEN,
            SwedishResortCatalog.findByLocation(68.4267, 18.1264)
        )

        val regionalMatch = RegionalResortCatalog.matchPreset(
            resortName = "Idre Fjäll",
            latitude = null,
            longitude = null
        )
        assertNotNull(regionalMatch)
        assertEquals(ResortCountry.SE, regionalMatch?.country)
        assertEquals("se_idre_fjall", regionalMatch?.id)
        assertEquals(
            BuiltInLiveFeedTarget.SwedishResort(SwedishResortKey.IDRE_FJALL),
            regionalMatch?.liveFeedTarget
        )

        val idreCams = SwedishResortCatalog.nearestOfficialWebcams(61.8894, 12.8336, maxCount = 3)
        assertTrue(idreCams.isNotEmpty())
        assertTrue(idreCams.all { it.previewImageUrl?.startsWith("https://") == true })
    }

    @Test
    fun `resolves Central and Arctic Swedish mountain country correctly`() {
        assertEquals(
            ResortCountry.SE,
            RegionalResortCatalog.resolveMountainCountry(latitude = 63.3990, longitude = 13.0815)
        )
        assertEquals(
            ResortCountry.SE,
            RegionalResortCatalog.resolveMountainCountry(latitude = 68.4267, longitude = 18.1264)
        )
        assertFalse(SwedishResortCatalog.isInSwedishMountains(59.3293, 18.0686)) // Stockholm
    }

    @Test
    fun `parses SkiResort info livedatalist JSON for Swedish resorts and converts snow depth to SI meters`() {
        val sampleJson = """
            {
              "resorts": {
                "438": {
                  "status": "open",
                  "liftsOpen": 36,
                  "liftsTot": 37,
                  "slopeOpen": 60.0,
                  "slopeTot": 91.0,
                  "snowTop": 109,
                  "snowBase": 36,
                  "snowreportSnowquality": "griffig"
                },
                "430": {
                  "status": "closed",
                  "liftsOpen": 0,
                  "liftsTot": 6,
                  "slopeOpen": 0,
                  "slopeTot": 21.0
                }
              }
            }
        """.trimIndent()

        val parsed = SwedishLiveFeedParser.parseBatchJson(
            rawJson = sampleJson,
            fetchedAtEpochMs = 1_767_342_600_000L
        ).getOrThrow()

        assertEquals(2, parsed.size)

        val are = parsed[438]
        assertNotNull(are)
        assertEquals(SwedishOperatingStatus.OPEN, are?.operatingStatus)
        assertEquals(36, are?.liftsOpen)
        assertEquals(37, are?.liftsTotal)
        assertEquals(60.0f, are?.slopesOpenKm ?: 0f, 0.01f)
        assertEquals(91.0f, are?.slopesTotalKm ?: 0f, 0.01f)

        val snapshot = are!!.toResortLiveStatusSnapshot(
            centerLatitude = SwedishResortCatalog.ARE.latitude,
            centerLongitude = SwedishResortCatalog.ARE.longitude
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(36, snapshot.openLiftsCount)
        assertEquals(37, snapshot.totalLiftsCount)
        assertEquals(1.09f, snapshot.maxSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(0.36f, snapshot.minSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(SnowConditionGrade.GOOD, snapshot.bestSnowConditionGrade)

        val riks = parsed[430]
        assertNotNull(riks)
        assertEquals(SwedishOperatingStatus.CLOSED, riks?.operatingStatus)
        assertEquals(0, riks?.liftsOpen)
        assertEquals(6, riks?.liftsTotal)
    }
}
