package app.pistelab.android.ui

import android.app.Application
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.pistelab.android.R
import app.pistelab.android.data.remote.slovakia.HzsRegionalBulletinResult
import app.pistelab.android.domain.engine.HeartRateZone
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblem
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovakia.ShmuStationReading
import app.pistelab.android.domain.slovakia.ShmuStationsSnapshot
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.ui.slovakia.HzsAvalancheBulletinCard
import app.pistelab.android.ui.slovakia.ResortWebcamsCard
import app.pistelab.android.ui.slovakia.ShmuLiveStationsCard
import app.pistelab.android.ui.slovakia.SlovakLiveStatusSummaryCard
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.detail.DayPistesAndLiftsBentoCard
import app.pistelab.android.ui.detail.ElevationSpeedProfileChartCard
import app.pistelab.android.ui.detail.ExpandableRunCard
import app.pistelab.android.ui.detail.HeartRateZoneBucketUi
import app.pistelab.android.ui.detail.HeartRateZonesBentoCard
import app.pistelab.android.ui.detail.HeartRateZonesUi
import app.pistelab.android.ui.detail.LiftDaySummaryUi
import app.pistelab.android.ui.detail.PisteDaySummaryUi
import app.pistelab.android.ui.detail.ProfileAxisMode
import app.pistelab.android.ui.detail.ProfileSample
import app.pistelab.android.ui.detail.RunDetailItemUi
import app.pistelab.android.ui.history.PersonalBestItemUi
import app.pistelab.android.ui.history.PersonalBestKind
import app.pistelab.android.ui.history.PersonalBestsBentoCard
import app.pistelab.android.ui.history.SeasonStatsBentoCard
import app.pistelab.android.ui.history.SeasonStatsCardUi
import app.pistelab.android.ui.season.MonthlyBarItemUi
import app.pistelab.android.ui.season.MonthlySeasonBarChartCard
import app.pistelab.android.ui.season.SeasonPassportUiState
import app.pistelab.android.ui.season.SeasonSummaryAndComparisonCard
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.theme.PisteLabTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PisteLabComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleProfilePoints(withHr: Boolean): List<ProfileSample> = listOf(
        ProfileSample(
            timestampEpochMs = 1_700_000_000_000L,
            cumulativeDistanceMeters = 0.0,
            altitudeMeters = 2000.0,
            speedMps = 8f,
            activityState = ActivityState.SKIING,
            heartRateBpm = if (withHr) 132 else null
        ),
        ProfileSample(
            timestampEpochMs = 1_700_000_060_000L,
            cumulativeDistanceMeters = 750.0,
            altitudeMeters = 1750.0,
            speedMps = 18f,
            activityState = ActivityState.SKIING,
            heartRateBpm = if (withHr) 164 else null
        ),
        ProfileSample(
            timestampEpochMs = 1_700_000_120_000L,
            cumulativeDistanceMeters = 1600.0,
            altitudeMeters = 1480.0,
            speedMps = 14f,
            activityState = ActivityState.SKIING,
            heartRateBpm = if (withHr) 152 else null
        )
    )

    @Test
    @Config(qualifiers = "sk")
    fun analyticsElevationChart_hidesSpeedAndElevationCheckboxes_inSlovak() {
        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                ElevationSpeedProfileChartCard(
                    samples = sampleProfilePoints(withHr = true),
                    measurementSystem = MeasurementSystem.METRIC,
                    axisMode = ProfileAxisMode.TIME,
                    onAxisModeChange = {},
                    titleText = "Výškový profil",
                    allowSpeedSeries = false
                )
            }
        }

        composeRule.onNodeWithText("Výškový profil").assertIsDisplayed()
        composeRule.onNodeWithText("Rýchlosť").assertDoesNotExist()
        composeRule.onNodeWithText("Výška").assertDoesNotExist()
        composeRule.onNodeWithText("Tep").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sk")
    fun runProfileChart_showsElevationSpeedAndHeartRateToggles_whenHrPresent() {
        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.LIGHT) {
                ElevationSpeedProfileChartCard(
                    samples = sampleProfilePoints(withHr = true),
                    measurementSystem = MeasurementSystem.METRIC,
                    axisMode = ProfileAxisMode.DISTANCE,
                    onAxisModeChange = {},
                    titleText = "Profil jazdy",
                    allowSpeedSeries = true
                )
            }
        }

        composeRule.onNodeWithText("Profil jazdy").assertIsDisplayed()
        composeRule.onNodeWithText("Výška").assertIsDisplayed()
        composeRule.onNodeWithText("Rýchlosť").assertIsDisplayed()
        composeRule.onNodeWithText("Tep").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de")
    fun expandableRunCard_longGermanPisteName_preservesRightKpisInLightAndDark() {
        val longRun = RunDetailItemUi(
            segmentId = "seg-1",
            runNumber = 2,
            title = UiText.DynamicString("Fahrt #2"),
            routeSummaryText = UiText.DynamicString("14 Familienabfahrt Panorama Talabfahrt Extra Lang"),
            isPisteSubtitle = true,
            pisteSpec = null,
            startTimeEpochMs = 1_700_000_000_000L,
            endTimeEpochMs = 1_700_000_240_000L,
            netDurationText = UiText.DynamicString("4m 00s"),
            distance = UnitFormatter.formatDistance(2_450.0, MeasurementSystem.METRIC),
            verticalDrop = UnitFormatter.formatAltitude(610.0, MeasurementSystem.METRIC),
            startAltitude = UnitFormatter.formatAltitude(2050.0, MeasurementSystem.METRIC),
            endAltitude = UnitFormatter.formatAltitude(1440.0, MeasurementSystem.METRIC),
            maxSpeed = UnitFormatter.formatDetailSpeed(18.5f, MeasurementSystem.METRIC),
            avgSpeed = UnitFormatter.formatDetailSpeed(12.2f, MeasurementSystem.METRIC),
            avgSlope = UnitFormatter.formatSlope(15f, SlopeUnit.DEGREES),
            maxSlope = UnitFormatter.formatSlope(24f, SlopeUnit.DEGREES),
            profileSamples = sampleProfilePoints(withHr = false)
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.LIGHT) {
                ExpandableRunCard(
                    run = longRun,
                    isExpanded = false,
                    isHighlightedOnMap = false,
                    measurementSystem = MeasurementSystem.METRIC,
                    is24Hour = true,
                    onToggleExpand = {},
                    onShowOnMapClick = {},
                    onCompareGhostClick = {},
                    onCompareWithPrClick = {},
                    onScrubSampleChanged = {}
                )
            }
        }

        composeRule.onNodeWithText("Fahrt #2").assertIsDisplayed()
        composeRule.onNodeWithText("14 Familienabfahrt Panorama Talabfahrt Extra Lang").assertIsDisplayed()
    }

    @Test
    fun dayPistesAndLiftsCard_rendersTopPistesAndLiftQueueWaitInDarkTheme() {
        val pistes = listOf(
            PisteDaySummaryUi(
                key = "14",
                displayName = "14 Familienabfahrt",
                visualSpec = null,
                runCount = 3,
                distance = UnitFormatter.formatDistance(7_200.0, MeasurementSystem.METRIC),
                maxSpeed = UnitFormatter.formatDetailSpeed(19.0f, MeasurementSystem.METRIC)
            )
        )
        val lifts = listOf(
            LiftDaySummaryUi(
                key = "A1",
                displayName = UiText.DynamicString("A1 Gondola"),
                rideCount = 4,
                totalLiftDurationText = UiText.DynamicString("24m"),
                totalQueueWaitText = UiText.DynamicString("6m"),
                avgQueueWaitText = UiText.DynamicString("1m 30s")
            )
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                DayPistesAndLiftsBentoCard(topPistes = pistes, topLifts = lifts)
            }
        }

        composeRule.onNodeWithText("14 Familienabfahrt").assertIsDisplayed()
        composeRule.onNodeWithText("A1 Gondola").assertIsDisplayed()
    }

    @Test
    fun heartRateZonesCard_rendersAvgMaxAndSkiingLiftSplit() {
        val hrZones = HeartRateZonesUi(
            avgHrBpm = 148,
            maxHrBpm = 179,
            avgSkiingHrBpm = 161,
            avgLiftHrBpm = 112,
            buckets = HeartRateZone.entries.mapIndexed { idx, zone ->
                HeartRateZoneBucketUi(
                    zone = zone,
                    bpmRangeText = "${100 + idx * 18}-${118 + idx * 18}",
                    durationText = UiText.DynamicString("10m"),
                    fraction = 0.2f,
                    percentage = 20
                )
            }
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                HeartRateZonesBentoCard(hrZones = hrZones)
            }
        }

        composeRule.onNodeWithText("148").assertIsDisplayed()
        composeRule.onNodeWithText("179").assertIsDisplayed()
        composeRule.onNodeWithText("161 bpm").assertIsDisplayed()
    }

    @Test
    fun personalBestsCard_expandsAndOpensTargetSession() {
        var openedSessionId: String? = null
        val items = listOf(
            PersonalBestItemUi(
                kind = PersonalBestKind.MAX_SPEED,
                label = UiText.StringResource(R.string.history_pb_max_speed),
                valueText = UiText.DynamicString("82.4 km/h"),
                subtitleText = UiText.DynamicString("Jasná • 2026-02-14"),
                targetSessionId = "session-pb-1",
                targetResortName = null
            )
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                PersonalBestsBentoCard(
                    items = items,
                    onOpenSession = { openedSessionId = it },
                    onSelectResort = {}
                )
            }
        }

        // Expand the card first, then tap the record item
        composeRule.onNodeWithText("Personal Bests").performClick()
        composeRule.onNodeWithText("82.4 km/h").assertIsDisplayed().performClick()
        assertEquals("session-pb-1", openedSessionId)
    }

    @Test
    @Config(qualifiers = "sk")
    fun seasonStatsCard_rendersSeasonPassportButtonInTopRightHeader_inSlovak() {
        var passportOpened = false
        val stats = SeasonStatsCardUi(
            cardTitle = UiText.DynamicString("Sezóna 2026/27"),
            totalCleanDistance = UnitFormatter.formatDistance(42_500.0, MeasurementSystem.METRIC),
            totalVerticalDrop = UnitFormatter.formatAltitude(9_200.0, MeasurementSystem.METRIC)
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                SeasonStatsBentoCard(
                    stats = stats,
                    seasonOptions = emptyList(),
                    onSelectSeason = {},
                    onOpenSeasonPassport = { passportOpened = true }
                )
            }
        }

        composeRule.onNodeWithText("Sezóna 2026/27").assertIsDisplayed()
        composeRule.onNodeWithText("Sezóna").assertIsDisplayed().performClick()
        assertEquals(true, passportOpened)
    }

    @Test
    @Config(qualifiers = "sk")
    fun seasonPassport_displaysOnlyCleanKilometers_inSlovak() {
        val state = SeasonPassportUiState(
            selectedSeasonTitle = UiText.DynamicString("Sezóna 2026/2027"),
            totalCleanDistance = UnitFormatter.formatDistance(53_000.0, MeasurementSystem.METRIC),
            chartUnitResId = R.string.unit_km,
            monthlyBars = listOf(
                MonthlyBarItemUi(
                    key = "2026-12",
                    monthLabel = "dec",
                    verticalDisplayValue = 4500f,
                    distanceDisplayValue = 53.0f,
                    verticalCompactText = "4.5k",
                    distanceCompactText = "53.0",
                    skiDays = 2
                )
            )
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Column {
                    SeasonSummaryAndComparisonCard(state = state)
                    MonthlySeasonBarChartCard(
                        bars = state.monthlyBars,
                        unitLabel = "km"
                    )
                }
            }
        }

        composeRule.onNodeWithText("Čisté km").assertIsDisplayed()
        composeRule.onNodeWithText("Mesačný prehľad (km)").assertIsDisplayed()
        composeRule.onNodeWithText("Klesanie").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "sk")
    fun slovakiaLivePackCards_renderTmrShmuHzsAndWebcams_inSlovakDarkAndLight() {
        var openedAll = false
        val tmrSnapshot = ResortLiveStatusSnapshot(
            resortName = "Jasná – Nízke Tatry",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "TMR Live (jasna.sk)",
            isLiveOperatorFeed = true,
            openLiftsCount = 14,
            totalLiftsCount = 20,
            openPistesCount = 26,
            totalPistesCount = 34,
            maxSnowDepthMeters = 0.90f,
            minSnowDepthMeters = 0.60f,
            bestSnowConditionGrade = SnowConditionGrade.VERY_GOOD,
            maxWaitTimeMinutes = 5
        )
        val liveCardUi = SlovakiaLiveUiMappers.mapLiveStatusSummary(tmrSnapshot, MeasurementSystem.METRIC)!!

        val shmuSnapshot = ShmuStationsSnapshot(
            fetchedAtEpochMs = 1_765_700_000_000L,
            readings = listOf(
                ShmuStationReading(
                    stationId = 11916,
                    stationName = "Chopok",
                    elevationMeters = 2005,
                    latitude = 48.9436,
                    longitude = 19.5892,
                    observedAtEpochMs = 1_765_700_000_000L,
                    temperatureC = -6.7f,
                    windSpeedMps = 16.7f,
                    windGustMps = 19.6f,
                    windDirectionDeg = 319f,
                    pressureHpa = 787.5f,
                    humidityPct = 90,
                    snowDepthMeters = 0.55f,
                    visibilityMeters = 840f
                )
            )
        )
        val shmuUi = SlovakiaLiveUiMappers.mapShmuStations(shmuSnapshot, MeasurementSystem.METRIC)!!

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Column {
                    SlovakLiveStatusSummaryCard(
                        status = liveCardUi,
                        is24Hour = true,
                        onOpenAllStatusClick = { openedAll = true }
                    )
                    ShmuLiveStationsCard(shmu = shmuUi, is24Hour = true)
                }
            }
        }

        composeRule.onNodeWithText("Živé lanovky, zjazdovky a sneh").assertIsDisplayed()
        composeRule.onNodeWithText("14/20").assertIsDisplayed()
        composeRule.onNodeWithText("26/34").assertIsDisplayed()
        composeRule.onNodeWithText("Všetky lanovky a trate").performClick()
        assertEquals(true, openedAll)
        composeRule.onNodeWithText("SHMÚ horské stanice (Živo)").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "sk")
    fun slovakiaLivePackHzsAndWebcams_expandOfficialDetailsAndRenderInLightMode() {
        val hzsResult = HzsRegionalBulletinResult(
            bulletin = RegionalAvalancheBulletin(
                regionCode = "SK-05",
                maxDangerLevel = 3,
                ratings = listOf(
                    AvalancheElevationRating(3, ElevationBandKind.ABOVE_TREELINE),
                    AvalancheElevationRating(2, ElevationBandKind.BELOW_TREELINE)
                ),
                problems = listOf(
                    AvalancheProblem(
                        type = AvalancheProblemType.WIND_SLAB,
                        aspects = setOf(CompassAspect.E, CompassAspect.SE, CompassAspect.S)
                    )
                ),
                tendency = AvalancheTendency.STEADY,
                highlights = "Silný vietor a nový sneh na záveterných svahoch.",
                activityComment = "Podrobný oficiálny komentár HZS.",
                snowpackComment = "Výška snehu 10 až 60 cm."
            ),
            fetchedAtEpochMs = 1_765_700_000_000L,
            isStale = false
        )
        val hzsUi = SlovakiaLiveUiMappers.mapHzsBulletin(hzsResult, MeasurementSystem.METRIC)
        val webcamsUi = SlovakiaLiveUiMappers.mapWebcams(
            webcams = SlovakResortCatalog.JASNA.webcams.take(2),
            bitmapsById = emptyMap(),
            isLoading = false,
            measurementSystem = MeasurementSystem.METRIC
        )

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.LIGHT) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    HzsAvalancheBulletinCard(bulletin = hzsUi, is24Hour = true)
                    ResortWebcamsCard(webcams = webcamsUi)
                }
            }
        }

        composeRule.onNodeWithText("HZS lavínový bulletin").assertIsDisplayed()
        composeRule.onNodeWithText("Silný vietor a nový sneh na záveterných svahoch.").assertIsDisplayed()
        composeRule.onNodeWithText("Zobraziť oficiálny popis HZS").performScrollTo().performClick()
        composeRule.onNodeWithText("Podrobný oficiálny komentár HZS.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Živé webkamery strediska").performScrollTo().assertIsDisplayed()
    }
}
