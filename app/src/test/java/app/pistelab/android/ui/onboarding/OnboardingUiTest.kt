package app.pistelab.android.ui.onboarding

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.pistelab.android.domain.engine.BatteryOptimizationAdvisor
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.ui.settings.SettingsBatteryProtectionCardContent
import app.pistelab.android.ui.theme.PisteLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OnboardingUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun step1_rendersUnitsAndPisteSchemeSelectors_inDarkTheme() {
        var selectedUnits: MeasurementSystem? = null
        var selectedScheme: PisteColorScheme? = null

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                OnboardingContent(
                    state = OnboardingUiState(
                        currentStep = OnboardingUiState.STEP_UNITS_AND_PISTE,
                        measurementSystem = MeasurementSystem.METRIC,
                        pisteColorScheme = PisteColorScheme.EUROPE
                    ),
                    onSelectStep = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onSkipOrFinish = {},
                    onSelectMeasurementSystem = { selectedUnits = it },
                    onSelectPisteColorScheme = { selectedScheme = it },
                    onRequestPermissionsClick = {},
                    onOpenBatteryOptimizationClick = {},
                    onOpenAppDetailsClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Step 4 of 6").assertIsDisplayed()
        composeRule.onNodeWithText("Imperial").performScrollTo().performClick()
        assertEquals(MeasurementSystem.IMPERIAL, selectedUnits)

        composeRule.onNodeWithText("North America").performScrollTo().performClick()
        assertEquals(PisteColorScheme.NORTH_AMERICA, selectedScheme)
    }

    private fun renderStep(step: Int) {
        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                OnboardingContent(
                    state = OnboardingUiState(currentStep = step),
                    onSelectStep = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onSkipOrFinish = {},
                    onSelectMeasurementSystem = {},
                    onSelectPisteColorScheme = {},
                    onRequestPermissionsClick = {},
                    onOpenBatteryOptimizationClick = {},
                    onOpenAppDetailsClick = {}
                )
            }
        }
    }

    @Test
    fun tourStep1_rendersRecordGuide() {
        renderStep(OnboardingUiState.STEP_TOUR_RECORD)
        composeRule.onNodeWithText("Step 1 of 6").assertIsDisplayed()
        composeRule.onNodeWithText("Record your ski day").assertIsDisplayed()
    }

    @Test
    fun tourStep2_rendersHistoryGuide() {
        renderStep(OnboardingUiState.STEP_TOUR_HISTORY)
        composeRule.onNodeWithText("Step 2 of 6").assertIsDisplayed()
        composeRule.onNodeWithText("Your ski diary").assertIsDisplayed()
    }

    @Test
    fun tourStep3_rendersSnowGuide() {
        renderStep(OnboardingUiState.STEP_TOUR_SNOW)
        composeRule.onNodeWithText("Step 3 of 6").assertIsDisplayed()
        composeRule.onNodeWithText("Snow & resort status").assertIsDisplayed()
    }

    @Test
    fun step3_showsXiaomiGuidanceAndProtectedBadgeTransition_inLightTheme() {
        var batterySettingsClicked = false
        val xiaomiAdvice = BatteryOptimizationAdvisor.advise("Xiaomi", "Redmi")

        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.LIGHT) {
                OnboardingContent(
                    state = OnboardingUiState(
                        currentStep = OnboardingUiState.STEP_BATTERY_PROTECTION,
                        isIgnoringBatteryOptimizations = false,
                        batteryAdvice = xiaomiAdvice
                    ),
                    onSelectStep = {},
                    onNextStep = {},
                    onPreviousStep = {},
                    onSkipOrFinish = {},
                    onSelectMeasurementSystem = {},
                    onSelectPisteColorScheme = {},
                    onRequestPermissionsClick = {},
                    onOpenBatteryOptimizationClick = { batterySettingsClicked = true },
                    onOpenAppDetailsClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Action recommended").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Allow Unrestricted Battery").performScrollTo().performClick()
        assertTrue(batterySettingsClicked)
        composeRule.onNodeWithText("Xiaomi / Redmi / POCO", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun settingsBatteryProtectionCard_displaysProtectedBadge_andLaunchesCheck() {
        var openedCheck = false
        composeRule.setContent {
            PisteLabTheme(themeMode = ThemeMode.DARK) {
                SettingsBatteryProtectionCardContent(
                    isProtected = true,
                    vendorName = "Samsung (One UI)",
                    onOpenBatteryCheck = { openedCheck = true },
                    onOpenSetupGuide = {}
                )
            }
        }

        composeRule.onNodeWithText("Protected").assertIsDisplayed()
        composeRule.onNodeWithText("Open Battery Check").performClick()
        assertTrue(openedCheck)
    }
}
