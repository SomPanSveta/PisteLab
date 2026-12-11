package app.pistelab.android.ui.theme

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.data.repository.DataStoreUserPreferencesRepository
import app.pistelab.android.domain.model.DisplayFontScale
import java.io.File
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class DisplayFontScaleTest {

    @Test
    fun `DataStoreUserPreferencesRepository defaults to MEDIUM and persists SMALL MEDIUM LARGE`(
        @TempDir tempDir: Path
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dataStoreScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            val prefsFile = File(tempDir.toFile(), "test_user_prefs.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { prefsFile }
            )
            val repository = DataStoreUserPreferencesRepository(dataStore)

            assertEquals(DisplayFontScale.MEDIUM, repository.userPreferences.first().displayFontScale)

            repository.setDisplayFontScale(DisplayFontScale.LARGE)
            assertEquals(DisplayFontScale.LARGE, repository.userPreferences.first().displayFontScale)

            repository.setDisplayFontScale(DisplayFontScale.SMALL)
            assertEquals(DisplayFontScale.SMALL, repository.userPreferences.first().displayFontScale)

            repository.setDisplayFontScale(DisplayFontScale.MEDIUM)
            assertEquals(DisplayFontScale.MEDIUM, repository.userPreferences.first().displayFontScale)
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun `DisplayScaleCalculator resolves exact two-tier multipliers at standard system font scale`() {
        val small = DisplayScaleCalculator.resolve(DisplayFontScale.SMALL, systemFontScale = 1.0f)
        assertEquals(0.85f, small.effectiveTelemetryFactor, 1e-4f)
        assertEquals(0.90f, small.effectiveLabelFactor, 1e-4f)
        assertEquals(1.00f, small.effectiveChromeFactor, 1e-4f)

        val medium = DisplayScaleCalculator.resolve(DisplayFontScale.MEDIUM, systemFontScale = 1.0f)
        assertEquals(1.00f, medium.effectiveTelemetryFactor, 1e-4f)
        assertEquals(1.00f, medium.effectiveLabelFactor, 1e-4f)
        assertEquals(1.00f, medium.effectiveChromeFactor, 1e-4f)

        val large = DisplayScaleCalculator.resolve(DisplayFontScale.LARGE, systemFontScale = 1.0f)
        assertEquals(1.30f, large.effectiveTelemetryFactor, 1e-4f)
        assertEquals(1.15f, large.effectiveLabelFactor, 1e-4f)
        assertEquals(1.05f, large.effectiveChromeFactor, 1e-4f)
    }

    @Test
    fun `DisplayScaleCalculator enforces upper ceiling against Android XL system font scale`() {
        val systemXl = 1.60f
        val resolvedLarge = DisplayScaleCalculator.resolve(
            scale = DisplayFontScale.LARGE,
            systemFontScale = systemXl
        )

        assertEquals(
            DisplayScaleCalculator.MAX_EFFECTIVE_TELEMETRY_SCALE,
            resolvedLarge.effectiveTelemetryFactor,
            1e-4f
        )
        assertEquals(
            DisplayScaleCalculator.MAX_EFFECTIVE_LABEL_SCALE,
            resolvedLarge.effectiveLabelFactor,
            1e-4f
        )
        assertEquals(
            DisplayScaleCalculator.MAX_EFFECTIVE_CHROME_SCALE,
            resolvedLarge.effectiveChromeFactor,
            1e-4f
        )

        // Compensation multiplier multiplied by Android systemFontScale must equal the safe ceiling
        assertEquals(
            DisplayScaleCalculator.MAX_EFFECTIVE_TELEMETRY_SCALE,
            resolvedLarge.spTelemetryMultiplier * systemXl,
            1e-4f
        )
        assertEquals(
            DisplayScaleCalculator.MAX_EFFECTIVE_LABEL_SCALE,
            resolvedLarge.spLabelMultiplier * systemXl,
            1e-4f
        )
    }

    @Test
    fun `adaptiveKpiColumns switches from 3 columns to 2 columns in LARGE or XL system font`() {
        assertEquals(
            3,
            DisplayScaleCalculator.adaptiveKpiColumns(
                scale = DisplayFontScale.SMALL,
                systemFontScale = 1.0f
            )
        )
        assertEquals(
            3,
            DisplayScaleCalculator.adaptiveKpiColumns(
                scale = DisplayFontScale.MEDIUM,
                systemFontScale = 1.0f
            )
        )
        assertEquals(
            2,
            DisplayScaleCalculator.adaptiveKpiColumns(
                scale = DisplayFontScale.LARGE,
                systemFontScale = 1.0f
            )
        )
        assertEquals(
            2,
            DisplayScaleCalculator.adaptiveKpiColumns(
                scale = DisplayFontScale.MEDIUM,
                systemFontScale = 1.35f
            )
        )
    }

    @Test
    fun `buildTelemetryTypography preserves tabular numerals and monotonic font sizing`() {
        val smallType = buildTelemetryTypography(
            DisplayScaleCalculator.resolve(DisplayFontScale.SMALL, 1.0f)
        )
        val mediumType = buildTelemetryTypography(
            DisplayScaleCalculator.resolve(DisplayFontScale.MEDIUM, 1.0f)
        )
        val largeType = buildTelemetryTypography(
            DisplayScaleCalculator.resolve(DisplayFontScale.LARGE, 1.0f)
        )

        assertTrue(smallType.heroLiveSpeed.fontSize.value < mediumType.heroLiveSpeed.fontSize.value)
        assertTrue(mediumType.heroLiveSpeed.fontSize.value < largeType.heroLiveSpeed.fontSize.value)
        assertEquals("tnum", largeType.heroLiveSpeed.fontFeatureSettings)
        assertEquals("tnum", largeType.heroKpiValue.fontFeatureSettings)
        assertEquals("tnum", largeType.bentoKpiValue.fontFeatureSettings)
    }
}
