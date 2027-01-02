package app.pistelab.android.domain.norway

import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SnowConditionGrade
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NorwegianLivePackTest {

    @Test
    fun `catalog exposes 20 unique Norwegian resorts with valid SI elevations coordinates and live UIDs`() {
        val presets = NorwegianResortCatalog.ALL_PRESETS
        assertEquals(20, presets.size)
        assertEquals(20, presets.map { it.id }.toSet().size)
        assertEquals(20, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(20, NorwegianResortKey.entries.size)

        for (preset in presets) {
            assertTrue(preset.id.startsWith("no_"), "ID should start with no_: ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Summit > base for ${preset.id}")
            assertTrue(preset.latitude in 58.5..70.0, "Latitude in Norway for ${preset.id}")
            assertTrue(preset.longitude in 5.0..20.0, "Longitude in Norway for ${preset.id}")
            assertTrue(preset.matchRadiusMeters >= 5_000.0, "Reasonable match radius for ${preset.id}")
            assertTrue(preset.skiresortUid > 0, "Positive UID for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl?.startsWith("https://") == true, "HTTPS webcam for ${cam.id}")
                assertTrue(cam.webPageUrl.startsWith("https://"), "HTTPS page for ${cam.id}")
            }
        }

        // 9 resorts have 18 binary-verified HTTPS JPEG webcams
        val totalWebcams = presets.sumOf { it.webcams.size }
        assertEquals(18, totalWebcams)

        val batchUrl = NorwegianResortCatalog.BATCH_LIVEDATA_URL
        assertTrue(batchUrl.startsWith("https://www.skiresort.info/livedatalist.json?uids="))
        assertTrue(batchUrl.contains("266")) // Trysil
        assertTrue(batchUrl.contains("434")) // Hemsedal
        assertTrue(batchUrl.contains("435")) // Narvikfjellet
    }

    @Test
    fun `matches Norwegian resorts by name alias including Nordic letters and GPS coordinates`() {
        assertEquals(
            NorwegianResortCatalog.TRYSIL,
            NorwegianResortCatalog.findByNameOrAlias("SkiStar Trysil")
        )
        assertEquals(
            NorwegianResortCatalog.BEITOSTOLEN,
            NorwegianResortCatalog.findByNameOrAlias("Beitostølen")
        )
        assertEquals(
            NorwegianResortCatalog.ROLDAL,
            NorwegianResortCatalog.findByNameOrAlias("Røldal")
        )
        assertEquals(
            NorwegianResortCatalog.HEMSEDAL,
            NorwegianResortCatalog.findByLocation(60.8633, 8.5161)
        )
        assertEquals(
            NorwegianResortCatalog.NARVIKFJELLET,
            NorwegianResortCatalog.findByLocation(68.4386, 17.4608)
        )

        val regionalMatch = RegionalResortCatalog.matchPreset(
            resortName = "Hafjell",
            latitude = null,
            longitude = null
        )
        assertNotNull(regionalMatch)
        assertEquals(ResortCountry.NO, regionalMatch?.country)
        assertEquals("no_hafjell", regionalMatch?.id)
        assertEquals(
            BuiltInLiveFeedTarget.NorwegianResort(NorwegianResortKey.HAFJELL),
            regionalMatch?.liveFeedTarget
        )

        val hafjellCams = NorwegianResortCatalog.nearestOfficialWebcams(61.2356, 10.4492, maxCount = 3)
        assertTrue(hafjellCams.isNotEmpty())
        assertTrue(hafjellCams.all { it.previewImageUrl?.startsWith("https://") == true })
    }

    @Test
    fun `resolves Southern and Arctic Norwegian mountain country correctly`() {
        assertEquals(
            ResortCountry.NO,
            RegionalResortCatalog.resolveMountainCountry(latitude = 60.8633, longitude = 8.5161)
        )
        assertEquals(
            ResortCountry.NO,
            RegionalResortCatalog.resolveMountainCountry(latitude = 68.4386, longitude = 17.4608)
        )
        assertNull(
            RegionalResortCatalog.resolveMountainCountry(latitude = 67.804, longitude = 24.808)
        ) // Levi, Finland
        assertFalse(NorwegianResortCatalog.isInNorwegianMountains(51.5074, -0.1278)) // London
    }

    @Test
    fun `parses SkiResort info livedatalist JSON for Norwegian resorts and converts snow depth to SI meters`() {
        val sampleJson = """
            {
              "resorts": {
                "266": {
                  "status": "open",
                  "liftsOpen": 31,
                  "liftsTot": 41,
                  "slopeOpen": 39.0,
                  "slopeTot": 78.0,
                  "snowTop": 75,
                  "snowBase": 35,
                  "snowreportSnowquality": "Pulverschnee"
                },
                "435": {
                  "status": "closed",
                  "liftsOpen": 0,
                  "liftsTot": 6,
                  "slopeOpen": 0,
                  "slopeTot": 13.1
                }
              }
            }
        """.trimIndent()

        val parsed = NorwegianLiveFeedParser.parseBatchJson(
            rawJson = sampleJson,
            fetchedAtEpochMs = 1_767_342_600_000L
        ).getOrThrow()

        assertEquals(2, parsed.size)

        val trysil = parsed[266]
        assertNotNull(trysil)
        assertEquals(NorwegianOperatingStatus.OPEN, trysil?.operatingStatus)
        assertEquals(31, trysil?.liftsOpen)
        assertEquals(41, trysil?.liftsTotal)
        assertEquals(39.0f, trysil?.slopesOpenKm ?: 0f, 0.01f)
        assertEquals(78.0f, trysil?.slopesTotalKm ?: 0f, 0.01f)

        val snapshot = trysil!!.toResortLiveStatusSnapshot(
            centerLatitude = NorwegianResortCatalog.TRYSIL.latitude,
            centerLongitude = NorwegianResortCatalog.TRYSIL.longitude
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(31, snapshot.openLiftsCount)
        assertEquals(41, snapshot.totalLiftsCount)
        assertEquals(0.75f, snapshot.maxSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(0.35f, snapshot.minSnowDepthMeters ?: 0f, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snapshot.bestSnowConditionGrade)

        val narvik = parsed[435]
        assertNotNull(narvik)
        assertEquals(NorwegianOperatingStatus.CLOSED, narvik?.operatingStatus)
        assertEquals(0, narvik?.liftsOpen)
        assertEquals(6, narvik?.liftsTotal)
    }

    @Test
    fun `parses official NVE Varsom EAWS avalanche bulletin JSON with problems aspects and elevation`() {
        val sampleVarsomJson = """
            [
              {
                "RegionId": 3032,
                "RegionName": "Hallingdal",
                "DangerLevel": "3",
                "ValidFrom": "2027-01-02T00:00:00",
                "ValidTo": "2027-01-02T23:59:59",
                "PublishTime": "2027-01-01T15:40:00",
                "ExposedHeight1": 900,
                "ExposedHeightFill": 1,
                "MainText": "Fresh wind-drifted snow slabs are easy to trigger in leeward slopes.",
                "AvalancheDanger": "Considerable avalanche danger above 900 m.",
                "SnowSurface": "Wind-affected crust on exposed ridges.",
                "AvalancheProblems": [
                  {
                    "AvalancheProblemTypeId": 10,
                    "AvalancheProblemTypeName": "Wind drifted snow (slab avalanches)",
                    "ExposedHeight1": 900,
                    "ExposedHeightFill": 1,
                    "ValidExpositions": "00111110"
                  },
                  {
                    "AvalancheProblemTypeId": 5,
                    "AvalancheProblemTypeName": "Wet snow (loose snow avalanches)",
                    "ExposedHeight1": 700,
                    "ExposedHeightFill": 2,
                    "ValidExpositions": "00011100"
                  }
                ]
              }
            ]
        """.trimIndent()

        val bulletin = VarsomAvalancheParser.parseDetailJson(sampleVarsomJson).getOrThrow()
        assertEquals("NO-3032", bulletin.regionCode)
        assertEquals("Hallingdal", bulletin.regionName)
        assertEquals(3, bulletin.maxDangerLevel)
        assertEquals(1, bulletin.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_METERS, bulletin.ratings.first().bandKind)
        assertEquals(900, bulletin.ratings.first().thresholdMeters)
        assertEquals(2, bulletin.problems.size)
        assertEquals(AvalancheProblemType.WIND_SLAB, bulletin.problems[0].type)
        assertEquals(
            setOf(CompassAspect.E, CompassAspect.SE, CompassAspect.S, CompassAspect.SW, CompassAspect.W),
            bulletin.problems[0].aspects
        )
        assertEquals(AvalancheProblemType.WET_SNOW, bulletin.problems[1].type)
        assertEquals(ElevationBandKind.BELOW_METERS, bulletin.problems[1].bandKind)
        assertEquals(700, bulletin.problems[1].thresholdMeters)
        assertEquals(
            "Fresh wind-drifted snow slabs are easy to trigger in leeward slopes.",
            bulletin.highlights
        )
        assertNull(bulletin.activityComment)
        assertNull(bulletin.snowpackComment)
        assertNotNull(bulletin.validFromEpochMs)
        assertNotNull(bulletin.validUntilEpochMs)

        val nbBulletin = VarsomAvalancheParser.parseDetailJson(sampleVarsomJson, languageCode = "nb").getOrThrow()
        assertEquals("Considerable avalanche danger above 900 m.", nbBulletin.activityComment)
        assertEquals("Wind-affected crust on exposed ridges.", nbBulletin.snowpackComment)

        assertEquals(1 to "nb", VarsomAvalancheParser.resolveVarsomLang("nb-NO"))
        assertEquals(1 to "nb", VarsomAvalancheParser.resolveVarsomLang("nn"))
        assertEquals(2 to "en", VarsomAvalancheParser.resolveVarsomLang("en-US"))
        assertEquals(2 to "en", VarsomAvalancheParser.resolveVarsomLang("sk-SK"))
    }
}
