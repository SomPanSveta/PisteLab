package app.pistelab.android.domain.engine

import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.PhotoPinMatchSource
import app.pistelab.android.domain.model.TrackPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MilestoneCFeaturesTest {

    private fun samplePoints(): List<TrackPoint> = listOf(
        TrackPoint(
            sessionId = "s1",
            timestampEpochMs = 1_700_000_000_000L,
            latitude = 48.9436,
            longitude = 19.5931,
            gpsAltitudeMeters = 1950.0,
            fusedAltitudeMeters = 1950.0,
            horizontalAccuracyMeters = 5f,
            speedMps = 12f,
            bearingDeg = 180f,
            verticalSpeedMps = -2f,
            slopeDeg = 18f,
            rawState = ActivityState.SKIING
        ),
        TrackPoint(
            sessionId = "s1",
            timestampEpochMs = 1_700_000_300_000L,
            latitude = 48.9520,
            longitude = 19.5980,
            gpsAltitudeMeters = 1520.0,
            fusedAltitudeMeters = 1520.0,
            horizontalAccuracyMeters = 5f,
            speedMps = 14f,
            bearingDeg = 185f,
            verticalSpeedMps = -2.5f,
            slopeDeg = 20f,
            rawState = ActivityState.SKIING
        )
    )

    @Test
    fun `SessionPhotoMatcher prefers EXIF GPS when close to track`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p1",
                    contentUri = "content://media/1",
                    exifLatitude = 48.9440,
                    exifLongitude = 19.5935,
                    exifAltitudeMeters = 1940.0,
                    takenAtEpochMs = 1_700_000_050_000L
                )
            ),
            trackPoints = points
        )

        assertEquals(1, matches.size)
        val match = matches.single()
        assertEquals(PhotoPinMatchSource.EXIF_GPS, match.matchSource)
        assertEquals(48.9440, match.latitude, 1e-5)
        assertEquals(1940.0, match.altitudeMeters!!, 0.1)
    }

    @Test
    fun `SessionPhotoMatcher falls back to nearest timestamp within 15 minutes`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p2",
                    contentUri = "content://media/2",
                    exifLatitude = null,
                    exifLongitude = null,
                    exifAltitudeMeters = null,
                    takenAtEpochMs = 1_700_000_290_000L
                )
            ),
            trackPoints = points
        )

        assertEquals(1, matches.size)
        val match = matches.single()
        assertEquals(PhotoPinMatchSource.TRACK_TIMESTAMP, match.matchSource)
        assertEquals(48.9520, match.latitude, 1e-5)
        assertEquals(1520.0, match.altitudeMeters!!, 0.1)
    }

    @Test
    fun `SessionPhotoMatcher rejects photo far from track in both space and time`() {
        val points = samplePoints()
        val matches = SessionPhotoMatcher.matchToSession(
            candidates = listOf(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = "p3",
                    contentUri = "content://media/3",
                    exifLatitude = 46.5000,
                    exifLongitude = 11.3000,
                    exifAltitudeMeters = 1000.0,
                    takenAtEpochMs = 1_700_100_000_000L
                )
            ),
            trackPoints = points
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun `QrMatrixGenerator builds valid Version 2 QR with finder and timing patterns`() {
        val qr = QrMatrixGenerator.encode("pistelab://group/K7M9PX")

        // 23 UTF-8 bytes fits Version 2 (25x25, 34 data codewords)
        assertEquals(25, qr.size)
        assertEquals(25 * 25, qr.modules.size)

        // Top-left 7x7 finder outer border & 3x3 inner center
        assertTrue(qr.isDark(0, 0))
        assertTrue(qr.isDark(6, 0))
        assertTrue(qr.isDark(0, 6))
        assertTrue(qr.isDark(3, 3))
        assertFalse(qr.isDark(1, 1))

        // Top-right & bottom-left finder centers
        assertTrue(qr.isDark(25 - 4, 3))
        assertTrue(qr.isDark(3, 25 - 4))

        // Horizontal timing pattern alternating on row 6
        assertTrue(qr.isDark(8, 6))
        assertFalse(qr.isDark(9, 6))
        assertTrue(qr.isDark(10, 6))
    }

    @Test
    fun `HttpGroupLocationRepository demo mode creates 6-char room and publishes pins`() = runTest {
        val repo = HttpGroupLocationRepository(
            okHttpClient = OkHttpClient(),
            json = Json { ignoreUnknownKeys = true }
        )

        val code = repo.createTemporaryRoom("Marek")
        assertEquals(6, code.length)
        assertEquals(code, repo.activeRoomCode.value)

        repo.publishLocation(
            roomCode = code,
            latitude = 48.9436,
            longitude = 19.5931,
            altitudeMeters = 1850.0,
            state = ActivityState.SKIING,
            timestampEpochMs = 1_700_000_000_000L
        )

        val members = repo.observeRoomMembers(code).first()
        assertTrue(members.size >= 3) // Self + 2 demo buddies
        assertTrue(members.any { it.displayName == "Marek" && repo.isSelfMember(it.memberId) })

        repo.leaveRoom(code)
        assertNull(repo.activeRoomCode.value)
    }
}
