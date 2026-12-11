package app.pistelab.android.data.repository

import app.pistelab.android.data.local.dao.OsmAreaCacheDao
import app.pistelab.android.data.local.entity.OsmAreaCacheEntity
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EntityMappersAndCacheRepositoryTest {

    @Test
    fun `round-trip entity mapping preserves all SI telemetry fields and raw OSM tags`() {
        val session = SkiSession(
            id = "session-1",
            title = "Jasna Chopok",
            resortName = "Jasná",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = 1_765_350_000_000L,
            endTimeEpochMs = 1_765_375_000_000L,
            isRecording = false,
            skiDistanceMeters = 28_450.0,
            liftDistanceMeters = 19_200.0,
            totalDescentMeters = 5_420.0,
            totalAscentMeters = 5_390.0,
            skiDurationMs = 7_200_000L,
            liftDurationMs = 5_400_000L,
            queueDurationMs = 1_800_000L,
            idleDurationMs = 3_600_000L,
            maxSpeedMps = 22.5f,
            avgSkiSpeedMps = 12.1f,
            maxAltitudeMeters = 2_004.0,
            minAltitudeMeters = 1_028.0,
            maxSlopeDeg = 34.5f,
            avgSlopeDeg = 18.2f,
            maxLateralG = 1.42f,
            totalTurns = 412,
            runCount = 14,
            peakTempC = -9.5f,
            valleyTempC = -2.0f,
            windSpeedMps = 8.3f,
            weatherCode = 2,
            snowCondition = SnowCondition.CORDUROY,
            easyDistanceMeters = 8_000.0,
            intermediateDistanceMeters = 14_450.0,
            advancedDistanceMeters = 5_000.0,
            freerideDistanceMeters = 1_000.0,
            suggestedTrimEndTimeMs = 1_765_374_000_000L
        )
        assertEquals(session, session.toEntity().toDomain())

        val point = TrackPoint(
            id = 42L,
            sessionId = "session-1",
            timestampEpochMs = 1_765_350_001_000L,
            latitude = 48.94321,
            longitude = 19.59123,
            gpsAltitudeMeters = 1_985.0,
            fusedAltitudeMeters = 1_982.4,
            horizontalAccuracyMeters = 3.2f,
            speedMps = 18.4f,
            bearingDeg = 12.0f,
            pressureHpa = 796.5f,
            verticalSpeedMps = -4.2f,
            slopeDeg = 24.0f,
            lateralG = 0.85f,
            rawState = ActivityState.SKIING,
            segmentId = "seg-1",
            heartRateBpm = 148
        )
        assertEquals(point, point.toEntity().toDomain())

        val segment = SessionSegment(
            id = "seg-1",
            sessionId = "session-1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = 1_765_350_000_000L,
            endTimeEpochMs = 1_765_350_240_000L,
            pausedDurationMs = 20_000L,
            distanceMeters = 2_410.0,
            startAltitudeMeters = 2_004.0,
            endAltitudeMeters = 1_584.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 420.0,
            maxSpeedMps = 18.9f,
            avgSpeedMps = 10.04f,
            maxSlopeDeg = 31.0f,
            avgSlopeDeg = 16.5f,
            osmFeatureId = "way/123456",
            featureName = "1a Pretekárska",
            pisteDifficulty = "intermediate",
            turnCount = 34,
            leftTurnCount = 17,
            rightTurnCount = 17,
            maxLateralG = 1.28f,
            avgTurnDurationSec = 2.4f,
            turnSymmetryPct = 100.0f
        )
        assertEquals(segment, segment.toEntity().toDomain())
        assertEquals(220_000L, segment.netDurationMs)
    }

    @Test
    fun `OsmAreaCacheRepository enforces 30-day TTL window`() = runTest {
        val fakeDao = FakeOsmAreaCacheDao()
        val repository = RoomOsmAreaCacheRepository(fakeDao)
        val now = 1_800_000_000_000L

        val freshEntry = OsmAreaCache(
            areaKey = "48.9_19.5",
            fetchedAtEpochMs = now - (10L * 24L * 60L * 60L * 1_000L),
            minLat = 48.90,
            maxLat = 49.00,
            minLon = 19.50,
            maxLon = 19.65,
            geoJsonPayload = "{\"type\":\"FeatureCollection\",\"features\":[]}"
        )
        val expiredEntry = freshEntry.copy(
            areaKey = "47.2_11.8",
            fetchedAtEpochMs = now - OsmAreaCacheRepository.CACHE_TTL_MS - 1_000L
        )

        repository.saveCache(freshEntry)
        repository.saveCache(expiredEntry)

        assertNotNull(repository.getValidCacheByKey("48.9_19.5", now))
        assertNull(repository.getValidCacheByKey("47.2_11.8", now))

        repository.purgeExpiredCaches(now)
        assertNull(fakeDao.getCacheByKey("47.2_11.8"))
    }

    private class FakeOsmAreaCacheDao : OsmAreaCacheDao {
        private val store = LinkedHashMap<String, OsmAreaCacheEntity>()

        override suspend fun upsertCache(entry: OsmAreaCacheEntity) {
            store[entry.areaKey] = entry
        }

        override suspend fun getCacheByKey(areaKey: String): OsmAreaCacheEntity? = store[areaKey]

        override fun observeValidCaches(minFetchedAtEpochMs: Long): Flow<List<OsmAreaCacheEntity>> {
            val valid = store.values
                .filter { it.fetchedAtEpochMs >= minFetchedAtEpochMs }
                .sortedByDescending { it.fetchedAtEpochMs }
            return flowOf(valid)
        }

        override suspend fun findContainingCache(
            minLat: Double,
            maxLat: Double,
            minLon: Double,
            maxLon: Double,
            minFetchedAtEpochMs: Long
        ): OsmAreaCacheEntity? {
            return store.values
                .filter {
                    it.minLat <= minLat &&
                        it.maxLat >= maxLat &&
                        it.minLon <= minLon &&
                        it.maxLon >= maxLon &&
                        it.fetchedAtEpochMs >= minFetchedAtEpochMs
                }
                .maxByOrNull { it.fetchedAtEpochMs }
        }

        override suspend fun deleteExpiredCaches(olderThanEpochMs: Long) {
            val expiredKeys = store.values
                .filter { it.fetchedAtEpochMs < olderThanEpochMs }
                .map { it.areaKey }
            expiredKeys.forEach(store::remove)
        }

        override suspend fun clearAll() {
            store.clear()
        }
    }
}
