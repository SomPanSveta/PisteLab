package app.pistelab.android.domain.japan

import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SnowConditionGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JapaneseLivePackTest {

    @Test
    fun `catalog exposes 18 unique Japanese resorts with valid SI elevations coordinates and live UIDs`() {
        val presets = JapaneseResortCatalog.ALL_PRESETS
        assertEquals(18, presets.size)
        assertEquals(18, presets.map { it.id }.toSet().size)
        assertEquals(18, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(18, JapaneseResortKey.entries.size)

        for (preset in presets) {
            assertTrue(preset.id.startsWith("jp_"), "ID should start with jp_: ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit > base for ${preset.id}")
            assertTrue(preset.latitude in 36.0..44.5, "Latitude in Japan for ${preset.id}")
            assertTrue(preset.longitude in 137.0..144.0, "Longitude in Japan for ${preset.id}")
            assertTrue(preset.matchRadiusMeters >= 5_000.0, "Reasonable match radius for ${preset.id}")
            assertTrue(preset.skiresortUid > 0, "Positive UID for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl?.startsWith("https://") == true, "HTTPS webcam for ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "HTTPS page for ${cam.id}")
            }
        }

        // 13 resorts have 20 binary-verified HTTPS JPEG webcams
        val totalWebcams = presets.sumOf { it.webcams.size }
        assertEquals(20, totalWebcams)

        val batchUrl = JapaneseResortCatalog.BATCH_LIVEDATA_URL
        assertTrue(batchUrl.startsWith("https://www.skiresort.info/livedatalist.json?uids="))
        assertTrue(batchUrl.contains("3686")) // Niseko United
        assertTrue(batchUrl.contains("2612")) // Hakuba Happo-One
        assertTrue(batchUrl.contains("5013")) // Shiga Kogen
    }

    @Test
    fun `matches Japanese resorts by English and Japanese name alias and GPS coordinates`() {
        assertEquals(
            JapaneseResortCatalog.NISEKO_UNITED,
            JapaneseResortCatalog.findByNameOrAlias("Grand Hirafu")
        )
        assertEquals(
            JapaneseResortCatalog.NISEKO_UNITED,
            JapaneseResortCatalog.findByNameOrAlias("ニセコ")
        )
        assertEquals(
            JapaneseResortCatalog.HAKUBA_HAPPO_ONE,
            JapaneseResortCatalog.findByNameOrAlias("白馬八方尾根")
        )
        assertEquals(
            JapaneseResortCatalog.NISEKO_UNITED,
            JapaneseResortCatalog.findByLocation(42.8622, 140.6992)
        )
        assertEquals(
            JapaneseResortCatalog.SHIGA_KOGEN,
            JapaneseResortCatalog.findByLocation(36.7308, 138.5117)
        )

        val regionalMatch = RegionalResortCatalog.matchPreset(
            resortName = "Niseko",
            latitude = null,
            longitude = null
        )
        assertNotNull(regionalMatch)
        assertEquals(ResortCountry.JP, regionalMatch?.country)
        assertEquals("jp_niseko_united", regionalMatch?.id)
        assertEquals(
            BuiltInLiveFeedTarget.JapaneseResort(JapaneseResortKey.NISEKO_UNITED),
            regionalMatch?.liveFeedTarget
        )

        val nisekoCams = JapaneseResortCatalog.nearestOfficialWebcams(42.8622, 140.6992, maxCount = 3)
        assertTrue(nisekoCams.isNotEmpty())
        assertTrue(nisekoCams.all { it.previewImageUrl?.startsWith("https://") == true })

        val searchNiseko = RegionalResortCatalog.searchPresets("ニセコ")
        assertTrue(searchNiseko.any { it.id == "jp_niseko_united" })

        val searchHakuba = RegionalResortCatalog.searchPresets("白馬")
        assertTrue(searchHakuba.any { it.id == "jp_hakuba_happo_one" })

        val matchZao = RegionalResortCatalog.matchPreset(resortName = "蔵王温泉")
        assertNotNull(matchZao)
        assertEquals("jp_zao_onsen", matchZao?.id)
    }

    @Test
    fun `resolves Hokkaido and Japanese Alps mountain country correctly`() {
        assertEquals(
            ResortCountry.JP,
            RegionalResortCatalog.resolveMountainCountry(latitude = 42.8622, longitude = 140.6992)
        )
        assertEquals(
            ResortCountry.JP,
            RegionalResortCatalog.resolveMountainCountry(latitude = 36.7017, longitude = 137.8375)
        )
        assertFalse(JapaneseResortCatalog.isInJapaneseMountains(35.6762, 139.6503)) // Tokyo
    }

    @Test
    fun `parses SkiResort info livedatalist JSON for Japanese resorts and converts snow depth to SI meters`() {
        val sampleJson = """
            {
              "resorts": {
                "3686": {
                  "status": "open",
                  "liftsOpen": 26,
                  "liftsTot": 32,
                  "slopeOpen": 40.0,
                  "slopeTot": 50.8,
                  "snowTop": 270,
                  "snowBase": 90,
                  "snowreportSnowquality": "Pulverschnee"
                },
                "2612": {
                  "status": "open",
                  "liftsOpen": 16,
                  "liftsTot": 21,
                  "slopeOpen": 42.0,
                  "slopeTot": 52.0,
                  "snowTop": 230,
                  "snowBase": 95,
                  "snowreportSnowquality": "Neuschnee"
                }
              }
            }
        """.trimIndent()

        val parsed = JapaneseLiveFeedParser.parseBatchJson(
            rawJson = sampleJson,
            fetchedAtEpochMs = 1_767_342_600_000L
        ).getOrThrow()

        assertEquals(2, parsed.size)

        val niseko = parsed[3686]
        assertNotNull(niseko)
        assertEquals(JapaneseOperatingStatus.OPEN, niseko?.operatingStatus)
        assertEquals(26, niseko?.liftsOpen)
        assertEquals(32, niseko?.liftsTotal)
        assertEquals(40.0f, niseko?.slopesOpenKm ?: 0f, 0.01f)
        assertEquals(50.8f, niseko?.slopesTotalKm ?: 0f, 0.01f)

        val snapshot = niseko!!.toResortLiveStatusSnapshot(
            centerLatitude = JapaneseResortCatalog.NISEKO_UNITED.latitude,
            centerLongitude = JapaneseResortCatalog.NISEKO_UNITED.longitude
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(26, snapshot.openLiftsCount)
        assertEquals(32, snapshot.totalLiftsCount)
        assertEquals(2.70f, snapshot.maxSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(0.90f, snapshot.minSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snapshot.bestSnowConditionGrade)

        val happo = parsed[2612]
        assertNotNull(happo)
        assertEquals(16, happo?.liftsOpen)
        assertEquals(21, happo?.liftsTotal)
        val happoSnapshot = happo!!.toResortLiveStatusSnapshot(
            centerLatitude = JapaneseResortCatalog.HAKUBA_HAPPO_ONE.latitude,
            centerLongitude = JapaneseResortCatalog.HAKUBA_HAPPO_ONE.longitude
        )
        assertEquals(SnowConditionGrade.VERY_GOOD, happoSnapshot.bestSnowConditionGrade)
    }
}
