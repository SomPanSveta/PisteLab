package app.pistelab.android.domain.spain

import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SnowConditionGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpanishLivePackTest {

    @Test
    fun `catalog exposes 15 unique Spanish resorts with valid SI elevations coordinates and live UIDs`() {
        val presets = SpanishResortCatalog.ALL_PRESETS
        assertEquals(15, presets.size)
        assertEquals(15, presets.map { it.id }.toSet().size)
        assertEquals(15, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(15, SpanishResortKey.entries.size)

        for (preset in presets) {
            assertTrue(preset.id.startsWith("es_"), "ID should start with es_: ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit > base for ${preset.id}")
            assertTrue(preset.latitude in 36.8..43.5, "Latitude in Spain for ${preset.id}")
            assertTrue(preset.longitude in -6.0..3.0, "Longitude in Spain for ${preset.id}")
            assertTrue(preset.matchRadiusMeters >= 5_000.0, "Reasonable match radius for ${preset.id}")
            assertTrue(preset.skiresortUid > 0, "Positive UID for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl?.startsWith("https://") == true, "HTTPS webcam for ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "HTTPS page for ${cam.id}")
            }
        }

        // 13 resorts have 24 binary-verified HTTPS JPEG webcams
        val totalWebcams = presets.sumOf { it.webcams.size }
        assertEquals(24, totalWebcams)

        val batchUrl = SpanishResortCatalog.BATCH_LIVEDATA_URL
        assertTrue(batchUrl.startsWith("https://www.skiresort.info/livedatalist.json?uids="))
        assertTrue(batchUrl.contains("516")) // Baqueira Beret
        assertTrue(batchUrl.contains("568")) // Formigal
        assertTrue(batchUrl.contains("412")) // Sierra Nevada
    }

    @Test
    fun `matches Spanish resorts by name alias including Spanish diacritics and GPS coordinates`() {
        assertEquals(
            SpanishResortCatalog.BAQUEIRA_BERET,
            SpanishResortCatalog.findByNameOrAlias("Baqueira Beret")
        )
        assertEquals(
            SpanishResortCatalog.CANDANCHU,
            SpanishResortCatalog.findByNameOrAlias("Candanchú")
        )
        assertEquals(
            SpanishResortCatalog.SIERRA_NEVADA,
            SpanishResortCatalog.findByLocation(37.0956, -3.3975)
        )
        assertEquals(
            SpanishResortCatalog.FORMIGAL,
            SpanishResortCatalog.findByLocation(42.7742, -0.3653)
        )

        val regionalMatch = RegionalResortCatalog.matchPreset(
            resortName = "Sierra Nevada",
            latitude = null,
            longitude = null
        )
        assertNotNull(regionalMatch)
        assertEquals(ResortCountry.ES, regionalMatch?.country)
        assertEquals("es_sierra_nevada", regionalMatch?.id)
        assertEquals(
            BuiltInLiveFeedTarget.SpanishResort(SpanishResortKey.SIERRA_NEVADA),
            regionalMatch?.liveFeedTarget
        )

        val formigalCams = SpanishResortCatalog.nearestOfficialWebcams(42.7742, -0.3653, maxCount = 3)
        assertTrue(formigalCams.isNotEmpty())
        assertTrue(formigalCams.all { it.previewImageUrl?.startsWith("https://") == true })
    }

    @Test
    fun `resolves Spanish Pyrenees and Sierra Nevada mountain country correctly`() {
        assertEquals(
            ResortCountry.ES,
            RegionalResortCatalog.resolveMountainCountry(latitude = 37.0956, longitude = -3.3975)
        )
        assertEquals(
            ResortCountry.ES,
            RegionalResortCatalog.resolveMountainCountry(latitude = 42.6992, longitude = 0.9339)
        )
        assertFalse(SpanishResortCatalog.isInSpanishMountains(40.4168, -3.7038)) // Madrid
    }

    @Test
    fun `parses SkiResort info livedatalist JSON for Spanish resorts and converts snow depth to SI meters`() {
        val sampleJson = """
            {
              "resorts": {
                "516": {
                  "status": "open",
                  "liftsOpen": 35,
                  "liftsTot": 36,
                  "slopeOpen": 104.0,
                  "slopeTot": 166.0,
                  "snowTop": 100,
                  "snowBase": 55,
                  "snowreportSnowquality": "griffig"
                },
                "412": {
                  "status": "open",
                  "liftsOpen": 13,
                  "liftsTot": 23,
                  "slopeOpen": 11.3,
                  "slopeTot": 112.5,
                  "snowTop": 40,
                  "snowBase": 20,
                  "snowreportSnowquality": "Kunstschnee"
                }
              }
            }
        """.trimIndent()

        val parsed = SpanishLiveFeedParser.parseBatchJson(
            rawJson = sampleJson,
            fetchedAtEpochMs = 1_767_342_600_000L
        ).getOrThrow()

        assertEquals(2, parsed.size)

        val baqueira = parsed[516]
        assertNotNull(baqueira)
        assertEquals(SpanishOperatingStatus.OPEN, baqueira?.operatingStatus)
        assertEquals(35, baqueira?.liftsOpen)
        assertEquals(36, baqueira?.liftsTotal)
        assertEquals(104.0f, baqueira?.slopesOpenKm ?: 0f, 0.01f)
        assertEquals(166.0f, baqueira?.slopesTotalKm ?: 0f, 0.01f)

        val snapshot = baqueira!!.toResortLiveStatusSnapshot(
            centerLatitude = SpanishResortCatalog.BAQUEIRA_BERET.latitude,
            centerLongitude = SpanishResortCatalog.BAQUEIRA_BERET.longitude
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(35, snapshot.openLiftsCount)
        assertEquals(36, snapshot.totalLiftsCount)
        assertEquals(1.00f, snapshot.maxSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(0.55f, snapshot.minSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(SnowConditionGrade.GOOD, snapshot.bestSnowConditionGrade)

        val sierra = parsed[412]
        assertNotNull(sierra)
        assertEquals(13, sierra?.liftsOpen)
        assertEquals(23, sierra?.liftsTotal)
    }
}
