package app.pistelab.android.ui.slovakia

import app.pistelab.android.R
import app.pistelab.android.data.remote.czechia.HsCzAvalancheRepository
import app.pistelab.android.domain.austria.AustriaStationReading
import app.pistelab.android.domain.austria.AustriaStationsSnapshot
import app.pistelab.android.domain.austria.AustriaWeatherSource
import app.pistelab.android.domain.austria.AustrianFederalState
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.czechia.ChmuStationReading
import app.pistelab.android.domain.czechia.ChmuStationsSnapshot
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblem
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SkiResortDataHubParser
import app.pistelab.android.ui.i18n.UiText
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SlovakiaLiveUiMappersTest {

    @Test
    fun `mapChmuStations maps CHMU station readings with CHMU title and attribution`() {
        val snapshot = ChmuStationsSnapshot(
            fetchedAtEpochMs = 1_765_700_000_000L,
            readings = listOf(
                ChmuStationReading(
                    stationWsi = CzechStationsAndWebcams.STATION_SNEZKA.stationWsi,
                    stationName = "Sněžka",
                    elevationMeters = 1602,
                    latitude = 50.7358,
                    longitude = 15.7403,
                    observedAtEpochMs = 1_765_700_000_000L,
                    temperatureC = -7.5f,
                    windSpeedMps = 15.0f,
                    windGustMps = 22.0f,
                    windDirectionDeg = 270f,
                    pressureHpa = 835.2f,
                    humidityPct = 88,
                    snowDepthMeters = 0.82f
                )
            ),
            isStale = false
        )

        val card = SlovakiaLiveUiMappers.mapChmuStations(
            snapshot = snapshot,
            measurementSystem = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertNotNull(card)
        assertEquals(UiText.StringResource(R.string.chmu_section_title), card!!.title)
        assertEquals(UiText.StringResource(R.string.chmu_source_attribution), card.sourceAttribution)
        assertEquals(1, card.stations.size)
        assertEquals("Sněžka", card.stations.first().stationName)
        assertTrue(card.stations.first().isWindHoldRisk)
        assertNotNull(card.stations.first().snowDepth)
        assertNull(card.stations.first().visibility)
    }

    @Test
    fun `mapHsCzBulletin maps CZ avalanche region labels and horskasluzba portal metadata`() {
        val bulletin = RegionalAvalancheBulletin(
            regionCode = "CZ-04",
            maxDangerLevel = 3,
            ratings = listOf(
                AvalancheElevationRating(3, ElevationBandKind.ABOVE_METERS, 1100),
                AvalancheElevationRating(2, ElevationBandKind.BELOW_METERS, 1100)
            ),
            problems = listOf(
                AvalancheProblem(
                    type = AvalancheProblemType.WIND_SLAB,
                    aspects = setOf(CompassAspect.E, CompassAspect.SE)
                )
            ),
            tendency = AvalancheTendency.INCREASING,
            highlights = "Silný západní vítr tvoří návěje."
        )

        val card = SlovakiaLiveUiMappers.mapHsCzBulletin(
            bulletin = bulletin,
            measurementSystem = MeasurementSystem.METRIC,
            isStale = true,
            locale = Locale.US
        )
        assertEquals("CZ-04", card.regionCode)
        assertEquals(UiText.StringResource(R.string.hscz_region_cz_04), card.regionLabel)
        assertEquals(UiText.StringResource(R.string.hscz_section_title), card.sectionTitle)
        assertEquals(UiText.StringResource(R.string.hscz_source_attribution), card.sourceAttribution)
        assertEquals(UiText.StringResource(R.string.hscz_expand_details), card.expandDetailsLabel)
        assertEquals(UiText.StringResource(R.string.hscz_open_portal_action), card.openPortalLabel)
        assertEquals(HsCzAvalancheRepository.HS_CZ_PORTAL_URL, card.portalUrl)
        assertTrue(card.isStale)
    }

    @Test
    fun `mapLiveStatusSummary preserves attributionText and resolveWebcamAttribution detects Sitour and CHMU`() {
        val snap = ResortLiveStatusSnapshot(
            resortName = "Černá hora – Janské Lázně",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "Data Hub SkiResort ČERNÁ HORA – PEC",
            isLiveOperatorFeed = true,
            openLiftsCount = 6,
            totalLiftsCount = 8,
            openPistesCount = 10,
            totalPistesCount = 14,
            attributionText = SkiResortDataHubParser.ATTRIBUTION_TEXT
        )
        val summary = SlovakiaLiveUiMappers.mapLiveStatusSummary(snap, MeasurementSystem.METRIC, Locale.US)
        assertNotNull(summary)
        assertEquals(SkiResortDataHubParser.ATTRIBUTION_TEXT, summary!!.attributionText)

        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_holidayinfo_chmu),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(CzechStationsAndWebcams.WEBCAMS_SPINDLERUV_MLYN)
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_holidayinfo),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(CzechStationsAndWebcams.WEBCAMS_JESTED)
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_chmu),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(CzechStationsAndWebcams.WEBCAMS_DOLNI_MORAVA)
        )
        assertNull(
            SlovakiaLiveUiMappers.resolveWebcamAttribution(SlovakResortCatalog.JASNA.webcams)
        )
    }

    @Test
    fun `mapAustriaStations maps GeoSphere and LWD readings with newSnow24h sourceTag and CC BY attribution`() {
        val geoReading = AustriaStationReading(
            stationId = "11318",
            stationName = "Brunnenkogel / Ötztaler Alpen",
            elevationMeters = 3437,
            latitude = 46.91278,
            longitude = 10.86167,
            observedAtEpochMs = 1_765_700_000_000L,
            source = AustriaWeatherSource.GEOSPHERE_TAWES,
            temperatureC = -11.5f,
            windSpeedMps = 12.0f,
            windGustMps = 19.5f,
            windDirectionDeg = 315f,
            snowDepthMeters = 1.45f
        )
        val lwdReading = AustriaStationReading(
            stationId = "lwd_daunferner",
            stationName = "Stubaier Daunferner",
            elevationMeters = 3120,
            latitude = 46.985,
            longitude = 11.160,
            observedAtEpochMs = 1_765_700_000_000L,
            source = AustriaWeatherSource.LWD_TIROL,
            temperatureC = -9.8f,
            snowDepthMeters = 1.18f,
            newSnow24hMeters = 0.22f
        )

        val combined = SlovakiaLiveUiMappers.mapAustriaStations(
            snapshot = AustriaStationsSnapshot(
                fetchedAtEpochMs = 1_765_700_000_000L,
                readings = listOf(geoReading, lwdReading),
                isStale = false
            ),
            measurementSystem = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertNotNull(combined)
        assertEquals(UiText.StringResource(R.string.at_stations_section_title), combined!!.title)
        assertEquals(
            UiText.StringResource(R.string.at_stations_source_attribution_combined),
            combined.sourceAttribution
        )
        assertEquals(2, combined.stations.size)
        assertEquals("GeoSphere", combined.stations[0].sourceTag)
        assertTrue(combined.stations[0].isWindHoldRisk)
        assertNull(combined.stations[0].newSnow24h)
        assertEquals("LWD", combined.stations[1].sourceTag)
        assertNotNull(combined.stations[1].newSnow24h)
        assertEquals("22", combined.stations[1].newSnow24h!!.numericText)

        val geoOnly = SlovakiaLiveUiMappers.mapAustriaStations(
            snapshot = AustriaStationsSnapshot(
                fetchedAtEpochMs = 1_765_700_000_000L,
                readings = listOf(geoReading)
            ),
            measurementSystem = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertEquals(
            UiText.StringResource(R.string.at_stations_source_attribution_geosphere),
            geoOnly!!.sourceAttribution
        )
    }

    @Test
    fun `mapAustriaAvalancheBulletin formats regionName with state label and EAWS portal metadata`() {
        val withRegionName = RegionalAvalancheBulletin(
            regionCode = "AT-07-20-01",
            regionName = "Zentrale Ötztaler Alpen",
            maxDangerLevel = 3,
            ratings = listOf(
                AvalancheElevationRating(3, ElevationBandKind.ABOVE_METERS, 2200),
                AvalancheElevationRating(2, ElevationBandKind.BELOW_METERS, 2200)
            ),
            problems = listOf(
                AvalancheProblem(
                    type = AvalancheProblemType.WIND_SLAB,
                    aspects = setOf(CompassAspect.N, CompassAspect.NE)
                )
            ),
            tendency = AvalancheTendency.STEADY,
            highlights = "Fresh wind slabs at high altitudes."
        )

        val card = SlovakiaLiveUiMappers.mapAustriaAvalancheBulletin(
            bulletin = withRegionName,
            state = AustrianFederalState.AT_07,
            measurementSystem = MeasurementSystem.METRIC,
            isStale = false,
            locale = Locale.US
        )
        assertEquals("AT-07-20-01", card.regionCode)
        assertEquals(
            UiText.StringResource(
                R.string.at_avalanche_region_with_state_format,
                listOf("Zentrale Ötztaler Alpen", UiText.StringResource(R.string.at_state_at_07))
            ),
            card.regionLabel
        )
        assertEquals(UiText.StringResource(R.string.at_avalanche_section_title), card.sectionTitle)
        assertEquals(UiText.StringResource(R.string.at_avalanche_source_attribution), card.sourceAttribution)
        assertEquals(AustrianFederalState.AT_07.portalUrl, card.portalUrl)

        val withoutRegionName = withRegionName.copy(regionName = null)
        val stateOnlyCard = SlovakiaLiveUiMappers.mapAustriaAvalancheBulletin(
            bulletin = withoutRegionName,
            state = AustrianFederalState.AT_05,
            measurementSystem = MeasurementSystem.METRIC,
            isStale = true,
            locale = Locale.US
        )
        assertEquals(UiText.StringResource(R.string.at_state_at_05), stateOnlyCard.regionLabel)
        assertEquals(AustrianFederalState.AT_05.portalUrl, stateOnlyCard.portalUrl)
        assertTrue(stateOnlyCard.isStale)
    }

    @Test
    fun `resolveWebcamAttribution detects Austrian foto-webcam eu Feratel and Panomax providers`() {
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_foto_webcam_eu),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_soelden"))
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_foto_webcam_feratel),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_kitzski"))
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_foto_webcam_panomax),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_skiwelt"))
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_feratel_panomax),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_zillertal_arena"))
        )
        assertEquals(
            UiText.StringResource(R.string.webcams_attribution_feratel),
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_nassfeld"))
        )
        assertNull(
            SlovakiaLiveUiMappers.resolveWebcamAttribution(AustrianStationsAndWebcams.webcamsForResort("at_muttereralm"))
        )
    }
}
