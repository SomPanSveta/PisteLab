package app.pistelab.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pistelab.android.ui.detail.DetailExportBottomSheet
import app.pistelab.android.ui.detail.SessionDetailUiState
import app.pistelab.android.ui.detail.SignalQualityUi
import app.pistelab.android.ui.detail.SignalSensorQualityBentoCard
import app.pistelab.android.ui.theme.PisteLabTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SessionDetailComponentsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun signalSensorQualityBentoCard_expandsToShowGeoidDemAndHeartRate() {
        val quality = SignalQualityUi(
            rawGpsPointCount = 12_400,
            rawGpsPointCountFormatted = "12,400",
            medianHorizontalAccuracyMetersFormatted = "3.2",
            hasBarometer = true,
            geoidUndulationSignedMetersFormatted = "+44.5",
            isDemAnchored = true,
            avgHeartRateBpm = 142,
            maxHeartRateBpm = 178,
            heartRateCoveragePct = 96
        )

        composeRule.setContent {
            PisteLabTheme {
                SignalSensorQualityBentoCard(quality = quality)
            }
        }

        composeRule.onNodeWithText("±3.2 m", substring = true).performClick()
        composeRule.onNodeWithText("12,400").assertIsDisplayed()
        composeRule.onNodeWithText("+44.5", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("142", substring = true).assertIsDisplayed()
    }

    @Test
    fun detailExportBottomSheet_displaysFit20ActionsAndTriggersSaveCallback() {
        var saveFitClicked = false
        val state = SessionDetailUiState(
            isLoading = false,
            sessionId = "sess-1",
            canExportSkiingOnly = true
        )

        composeRule.setContent {
            PisteLabTheme {
                DetailExportBottomSheet(
                    state = state,
                    onOpenSkiCardClick = {},
                    onSelectExportMode = {},
                    onAssistedWebUploadClick = {},
                    onConnectStravaApiClick = {},
                    onUploadToStravaApiClick = {},
                    onOpenOnStravaClick = {},
                    onSaveToDownloadsClick = {},
                    onShareGpxClick = {},
                    onSaveFitToDownloadsClick = { saveFitClicked = true },
                    onShareFitClick = {}
                )
            }
        }

        composeRule.onNodeWithText("FIT 2.0", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Save FIT", substring = true).performClick()
        assertTrue(saveFitClicked)
    }
}
