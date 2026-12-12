package app.pistelab.android.domain.export

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class SeasonBackupCodecTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `manifest and session backup round-trip preserves HR, gear, preferences, and resets track point PKs`() {
        val prefs = UserPreferences(
            measurementSystem = MeasurementSystem.IMPERIAL,
            enduranceModeEnabled = true,
            pairedHrDeviceAddress = "AA:BB:CC:DD:EE:FF",
            pairedHrDeviceName = "Polar H10"
        )
        val gear = SkiGear(
            id = "gear-1",
            name = "Atomic Redster G9",
            category = GearCategory.ALPINE,
            lengthCm = 177,
            serviceIntervalMeters = 500_000.0,
            lastServicedAtEpochMs = 1_736_000_000_000L,
            isDefault = true
        )
        val manifest = SeasonBackupManifest(
            schemaVersion = SeasonBackupManifest.CURRENT_SCHEMA_VERSION,
            appVersionName = "0.7.0",
            exportedAtEpochMs = 1_736_935_200_000L,
            sessionIds = listOf("sess-backup-1"),
            gearItems = listOf(gear),
            preferences = SeasonBackupMapper.toDto(prefs)
        )

        val encodedManifest = json.encodeToString(SeasonBackupManifest.serializer(), manifest)
        val decodedManifest = json.decodeFromString(SeasonBackupManifest.serializer(), encodedManifest)

        assertEquals(1, decodedManifest.schemaVersion)
        assertEquals(listOf("sess-backup-1"), decodedManifest.sessionIds)
        assertEquals(1, decodedManifest.gearItems.size)
        assertEquals(1_736_000_000_000L, decodedManifest.gearItems.first().lastServicedAtEpochMs)

        val restoredPrefs = SeasonBackupMapper.toDomain(decodedManifest.preferences!!)
        assertEquals(MeasurementSystem.IMPERIAL, restoredPrefs.measurementSystem)
        assertEquals(true, restoredPrefs.enduranceModeEnabled)
        assertEquals("AA:BB:CC:DD:EE:FF", restoredPrefs.pairedHrDeviceAddress)
        assertEquals("Polar H10", restoredPrefs.pairedHrDeviceName)

        val session = SkiSession(
            id = "sess-backup-1",
            title = "Zermatt Powder Day",
            resortName = "Zermatt",
            mode = SkiMode.SKITOUR,
            startTimeEpochMs = 1_736_935_200_000L,
            endTimeEpochMs = 1_736_945_200_000L,
            isRecording = true, // Must be cleared to false on export/restore
            skiDistanceMeters = 14_200.0,
            totalDescentMeters = 2_450.0,
            snowCondition = SnowCondition.POWDER,
            gearId = gear.id
        )
        val segment = SessionSegment(
            id = "seg-1",
            sessionId = session.id,
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = 1_736_935_200_000L,
            endTimeEpochMs = 1_736_935_800_000L,
            distanceMeters = 2_300.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 620.0,
            maxSpeedMps = 23.4f,
            avgSpeedMps = 14.2f,
            maxSlopeDeg = 31.0f,
            avgSlopeDeg = 19.5f,
            featureName = "Matterhorn Glacier"
        )
        val point = TrackPoint(
            id = 98_765L,
            sessionId = session.id,
            timestampEpochMs = 1_736_935_201_000L,
            latitude = 45.9763,
            longitude = 7.6586,
            gpsAltitudeMeters = 3210.0,
            fusedAltitudeMeters = 3208.5,
            horizontalAccuracyMeters = 2.8f,
            speedMps = 18.2f,
            bearingDeg = 145f,
            pressureHpa = 682.4f,
            verticalSpeedMps = -5.4f,
            slopeDeg = 21.0f,
            rawState = ActivityState.SKIING,
            segmentId = segment.id,
            heartRateBpm = 162
        )

        val payload = SessionBackupPayload(
            session = SeasonBackupMapper.toDto(session),
            segments = listOf(SeasonBackupMapper.toDto(segment)),
            trackPoints = listOf(SeasonBackupMapper.toDto(point))
        )
        val encodedPayload = json.encodeToString(SessionBackupPayload.serializer(), payload)
        val decodedPayload = json.decodeFromString(SessionBackupPayload.serializer(), encodedPayload)

        val restoredSession = SeasonBackupMapper.toDomain(decodedPayload.session)
        val restoredPoint = SeasonBackupMapper.toDomain(restoredSession.id, decodedPayload.trackPoints.first())

        assertFalse(restoredSession.isRecording, "Restored sessions must never stay in active recording state")
        assertEquals(SnowCondition.POWDER, restoredSession.snowCondition)
        assertEquals(SkiMode.SKITOUR, restoredSession.mode)
        assertEquals(0L, restoredPoint.id, "Restored track point PK must reset to 0L for Room autoGenerate")
        assertEquals(162, restoredPoint.heartRateBpm)
        assertEquals(3208.5, restoredPoint.fusedAltitudeMeters, 1e-6)
    }
}
