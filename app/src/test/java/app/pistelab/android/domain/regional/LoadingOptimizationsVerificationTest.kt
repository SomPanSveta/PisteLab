package app.pistelab.android.domain.regional

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.data.repository.DataStoreGearRepository
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.ui.detail.buildProfileSamples
import app.pistelab.android.ui.history.TrackSilhouetteBuilder
import java.io.File
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class LoadingOptimizationsVerificationTest {

    @Test
    fun `RegionalResortCatalog prewarm and O(1) indexes preserve all presets and locale ordering`() {
        RegionalResortCatalog.prewarm()
        val allPresets = RegionalResortCatalog.ALL_PRESETS
        assertTrue(allPresets.size >= 150)

        for (preset in allPresets) {
            assertSame(preset, RegionalResortCatalog.findById(preset.id))
            val matchedByName = RegionalResortCatalog.matchPreset(
                resortName = preset.name,
                latitude = preset.latitude,
                longitude = preset.longitude
            )
            assertNotNull(matchedByName)
            assertEquals(preset.id, matchedByName?.id)

            preset.liveFeedTarget?.let { target ->
                assertEquals(preset.id, RegionalResortCatalog.findByLiveFeedTarget(target)?.id)
            }
            assertEquals(preset.id, preset.toFavoriteResort().id)
        }

        val orderedSk = RegionalResortCatalog.orderedPresetsForLocale("sk-SK")
        val indexSk = RegionalResortCatalog.localePresetOrderIndex("sk-SK")
        assertEquals(orderedSk.size, indexSk.size)
        for (i in orderedSk.indices) {
            assertEquals(i, indexSk[orderedSk[i].id])
        }
    }

    @Test
    fun `DataStoreGearRepository reflects mutations immediately in getGearList and gearItems first`(
        @TempDir tempDir: Path
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dataStoreScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            val gearFile = File(tempDir.toFile(), "test_gear_locker.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { gearFile }
            )
            val repository = DataStoreGearRepository(
                dataStore = dataStore,
                json = Json { ignoreUnknownKeys = true }
            )

            assertTrue(repository.getGearList().isEmpty())
            assertTrue(repository.gearItems.first().isEmpty())

            val skiA = repository.addOrUpdateGear(
                id = null,
                name = "Atomic Redster G9",
                category = GearCategory.ALPINE,
                lengthCm = 177,
                serviceIntervalMeters = 600_000.0,
                isDefault = true
            )
            assertEquals(listOf(skiA.id), repository.getGearList().map { it.id })
            assertEquals(listOf(skiA.id), repository.gearItems.first().map { it.id })

            val skiB = repository.addOrUpdateGear(
                id = null,
                name = "Blizzard Zero G 95",
                category = GearCategory.SKITOUR,
                lengthCm = 178,
                serviceIntervalMeters = 500_000.0,
                isDefault = false
            )
            assertEquals(2, repository.getGearList().size)

            repository.setDefaultGear(skiB.id)
            assertEquals(skiB.id, repository.getGearList().first { it.isDefault }.id)

            repository.deleteGear(skiA.id)
            assertEquals(listOf(skiB.id), repository.getGearList().map { it.id })
        } finally {
            dataStoreScope.cancel()
        }
    }

    @Test
    fun `TrackSilhouetteBuilder getOrBuild memoizes identical inputs and invalidates on trim change`() {
        val samples = listOf(
            SessionSilhouetteSample(latitude = 48.9700, longitude = 19.5800, speedMps = 8f),
            SessionSilhouetteSample(latitude = 48.9650, longitude = 19.5850, speedMps = 16f),
            SessionSilhouetteSample(latitude = 48.9600, longitude = 19.5900, speedMps = 22f),
            SessionSilhouetteSample(latitude = 48.9550, longitude = 19.5950, speedMps = 12f)
        )

        val first = TrackSilhouetteBuilder.getOrBuild(
            sessionId = "session-opt-1",
            trimStartTimeMs = null,
            trimEndTimeMs = null,
            samples = samples,
            referenceMaxSpeedMps = 24f
        )
        val second = TrackSilhouetteBuilder.getOrBuild(
            sessionId = "session-opt-1",
            trimStartTimeMs = null,
            trimEndTimeMs = null,
            samples = samples,
            referenceMaxSpeedMps = 24f
        )
        assertNotNull(first)
        assertSame(first, second)

        val trimmed = TrackSilhouetteBuilder.getOrBuild(
            sessionId = "session-opt-1",
            trimStartTimeMs = 1_000L,
            trimEndTimeMs = 9_000L,
            samples = samples,
            referenceMaxSpeedMps = 24f
        )
        assertNotNull(trimmed)
        assertNotSame(first, trimmed)
    }

    @Test
    fun `buildProfileSamples bounds downsampled output size and keeps cumulative distance monotonic`() {
        val startMs = 1_735_000_000_000L
        val points = (0 until 2_500).map { idx ->
            TrackPoint(
                id = idx.toLong() + 1L,
                sessionId = "s1",
                timestampEpochMs = startMs + idx * 1_000L,
                latitude = 48.9700 - idx * 0.000015,
                longitude = 19.5800 + idx * 0.000012,
                gpsAltitudeMeters = 2_000.0 - idx * 0.35,
                fusedAltitudeMeters = 2_000.0 - idx * 0.35,
                horizontalAccuracyMeters = 4.0f,
                speedMps = 14.0f + (idx % 7),
                bearingDeg = 145f,
                verticalSpeedMps = -0.35f,
                slopeDeg = 16.0f,
                rawState = ActivityState.SKIING
            )
        }
        val segment = SessionSegment(
            id = "seg-1",
            sessionId = "s1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = startMs,
            endTimeEpochMs = startMs + 2_499_000L,
            distanceMeters = 5_000.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 875.0,
            maxSpeedMps = 20.0f,
            avgSpeedMps = 16.0f,
            maxSlopeDeg = 22.0f,
            avgSlopeDeg = 16.0f
        )

        val profile = buildProfileSamples(
            points = points,
            segments = listOf(segment),
            maxSamples = 120
        )

        assertTrue(profile.size in 3..120)
        assertEquals(points.first().timestampEpochMs, profile.first().timestampEpochMs)
        assertEquals(points.last().timestampEpochMs, profile.last().timestampEpochMs)
        for (i in 1 until profile.size) {
            assertTrue(profile[i].cumulativeDistanceMeters >= profile[i - 1].cumulativeDistanceMeters)
            assertEquals(ActivityState.SKIING, profile[i].activityState)
        }
        assertTrue(profile.last().cumulativeDistanceMeters > 4_000.0)
    }
}
