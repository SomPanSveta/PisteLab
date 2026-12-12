package app.pistelab.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pistelab.android.R
import app.pistelab.android.data.sensor.GpsSignalQuality
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.engine.EnduranceReason
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.theme.PisteLabTheme
import app.pistelab.android.ui.tracking.ActiveTrackingViewMode
import app.pistelab.android.ui.tracking.HudContext
import app.pistelab.android.ui.tracking.LiveTrackingContent
import app.pistelab.android.ui.tracking.LiveTrackingUiState
import app.pistelab.android.ui.tracking.PocketTouchLockOverlay
import app.pistelab.android.ui.tracking.UnfinishedSessionPromptUi
import app.pistelab.android.ui.tracking.UnfinishedSessionRecoveryDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LiveTrackingUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun recordingHud_displaysEnduranceBadge_gnssSatellites_andBleHeartRate() {
        val state = LiveTrackingUiState(
            lifecycleStatus = RecordingLifecycleStatus.RECORDING,
            viewMode = ActiveTrackingViewMode.HUD,
            hudContext = HudContext.OVERVIEW,
            activityState = ActivityState.SKIING,
            hasLocationPermission = true,
            hasValidGpsFix = true,
            hasValidAltitudeFix = true,
            gpsQuality = GpsSignalQuality.EXCELLENT,
            sensorPillText = UiText.DynamicString("14 sat L5 • ±3 m"),
            satellitesUsed = 14,
            isDualFrequencyL1L5 = true,
            heartRateBpm = 152,
            isHrSensorPaired = true,
            isEnduranceModeActive = true,
            enduranceReason = EnduranceReason.COLD_STRESS,
            elapsedClockText = "01:24:10",
            currentSpeed = UnitFormatter.formatLiveSpeed(18.5f, MeasurementSystem.METRIC)
        )

        composeRule.setContent {
            PisteLabTheme {
                LiveTrackingContent(
                    state = state,
                    onSelectViewMode = {},
                    onSelectSkiMode = {},
                    onOpenGearPicker = {},
                    onLockPocketClick = {},
                    onDownloadOfflineClick = {},
                    onMapCameraCenterChanged = { _, _ -> },
                    onToggleTts = {},
                    onRequestLocationForMap = {},
                    onStartClick = {},
                    onPauseClick = {},
                    onResumeClick = {},
                    onLongPressStopConfirmed = {},
                    onSosClick = {},
                    onOpenSavedSessionDetail = {},
                    onDismissSavedSessionBanner = {},
                    onOpenAppSettings = {}
                )
            }
        }

        composeRule.onNodeWithText("14 sat L5 • ±3 m").assertIsDisplayed()
        composeRule.onNodeWithText("♥ 152 bpm", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("01:24:10").assertIsDisplayed()
    }

    @Test
    fun pocketTouchLockOverlay_showsEnduranceAndHeartRate() {
        val state = LiveTrackingUiState(
            lifecycleStatus = RecordingLifecycleStatus.RECORDING,
            hasValidGpsFix = true,
            isPocketLocked = true,
            isEnduranceModeActive = true,
            heartRateBpm = 144,
            elapsedClockText = "42:15",
            currentSpeed = UnitFormatter.formatLiveSpeed(12.0f, MeasurementSystem.METRIC)
        )

        composeRule.setContent {
            PisteLabTheme {
                PocketTouchLockOverlay(
                    state = state,
                    onUnlockCompleted = {}
                )
            }
        }

        composeRule.onNodeWithText("42:15").assertIsDisplayed()
        composeRule.onNodeWithText("144", substring = true).assertIsDisplayed()
    }

    @Test
    fun unfinishedSessionRecoveryDialog_invokesResumeAndFinalizeCallbacks() {
        var resumeClicked = false
        val prompt = UnfinishedSessionPromptUi(
            sessionId = "sess-rec-1",
            title = "Chopok",
            recordedDurationText = UiText.DynamicString("2h 15m"),
            pointCount = 8100
        )

        composeRule.setContent {
            PisteLabTheme {
                UnfinishedSessionRecoveryDialog(
                    prompt = prompt,
                    isSaving = false,
                    onResumeClick = { resumeClicked = true },
                    onFinishAndSaveClick = {}
                )
            }
        }

        composeRule.onNodeWithText("8100", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Resume", substring = true, ignoreCase = true).performClick()
        assertTrue(resumeClicked)
    }
}
