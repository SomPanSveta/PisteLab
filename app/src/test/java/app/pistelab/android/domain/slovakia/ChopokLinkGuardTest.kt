package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ChopokLinkGuardTest {

    private val northLat = 48.9640
    private val northLon = 19.5850
    private val southLat = 48.9260
    private val southLon = 19.5950

    @Test
    fun `classifySide separates north, south, ridge summit buffer, and outside Jasna`() {
        assertEquals(ChopokSide.NORTH, ChopokLinkGuard.classifySide(northLat, northLon))
        assertEquals(ChopokSide.SOUTH, ChopokLinkGuard.classifySide(southLat, southLon))

        // Exactly on Chopok summit midpoint and within ±0.0016° buffer
        assertEquals(ChopokSide.RIDGE_SUMMIT, ChopokLinkGuard.classifySide(48.9436, 19.592))
        assertEquals(ChopokSide.RIDGE_SUMMIT, ChopokLinkGuard.classifySide(48.9436 + 0.0015, 19.592))
        assertEquals(ChopokSide.RIDGE_SUMMIT, ChopokLinkGuard.classifySide(48.9436 - 0.0015, 19.592))

        // Just outside summit buffer north & south on west and east ridge segments
        assertEquals(ChopokSide.NORTH, ChopokLinkGuard.classifySide(48.938 + 0.0020, 19.55))
        assertEquals(ChopokSide.SOUTH, ChopokLinkGuard.classifySide(48.938 - 0.0020, 19.55))
        assertEquals(ChopokSide.NORTH, ChopokLinkGuard.classifySide(48.948 + 0.0020, 19.63))
        assertEquals(ChopokSide.SOUTH, ChopokLinkGuard.classifySide(48.948 - 0.0020, 19.63))

        // Outside Jasna bounds and non-finite coordinates
        assertEquals(ChopokSide.OUTSIDE_JASNA, ChopokLinkGuard.classifySide(49.120, 20.060))
        assertEquals(ChopokSide.OUTSIDE_JASNA, ChopokLinkGuard.classifySide(48.905, 19.592))
        assertEquals(ChopokSide.OUTSIDE_JASNA, ChopokLinkGuard.classifySide(Double.NaN, 19.592))
    }

    @Test
    fun `resolveReturnLinkState prioritizes A2 over A5 from south and resolves A1 from north`() {
        val snapshotA2WindHoldA5Open = snapshotWith(
            lift(name = "Krupová–Kosodrevina", ref = "A5", status = OperationalStatus.OPEN),
            lift(name = "Kosodrevina–Chopok", ref = "A2", status = OperationalStatus.WIND_HOLD),
            lift(name = "Funitel Priehyba–Chopok", ref = "A1", status = OperationalStatus.OPEN),
            piste(name = "33a Kosodrevina", status = OperationalStatus.CLOSED)
        )
        assertEquals(
            ChopokLinkState.WIND_HOLD,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.SOUTH, snapshotA2WindHoldA5Open)
        )
        assertEquals(
            ChopokLinkState.OPEN,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.NORTH, snapshotA2WindHoldA5Open)
        )

        // Falls back to A5 by diacritic-normalized name when A2 is absent
        val snapshotOnlyA5 = snapshotWith(
            lift(name = "Krupová–Kosodrevina", ref = null, status = OperationalStatus.CLOSED)
        )
        assertEquals(
            ChopokLinkState.CLOSED,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.SOUTH, snapshotOnlyA5)
        )

        // Matches A1 by name containing Priehyba / Funitel without ref
        val snapshotA1ByName = snapshotWith(
            lift(name = "Funitel Priehyba - Chopok", ref = null, status = OperationalStatus.WIND_HOLD)
        )
        assertEquals(
            ChopokLinkState.WIND_HOLD,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.NORTH, snapshotA1ByName)
        )

        assertEquals(
            ChopokLinkState.UNKNOWN,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.RIDGE_SUMMIT, snapshotA2WindHoldA5Open)
        )
        assertEquals(
            ChopokLinkState.UNKNOWN,
            ChopokLinkGuard.resolveReturnLinkState(ChopokSide.SOUTH, null)
        )
    }

    @Test
    fun `evaluate returns null on same side, ridge summit, or outside Jasna`() {
        val closedSnapshot = snapshotWith(
            lift(name = "Kosodrevina–Chopok", ref = "A2", status = OperationalStatus.CLOSED),
            lift(name = "Funitel Priehyba–Chopok", ref = "A1", status = OperationalStatus.CLOSED)
        )

        // Same side (North -> North)
        assertNull(
            ChopokLinkGuard.evaluate(
                homeSide = ChopokSide.NORTH,
                currentLat = northLat,
                currentLon = northLon,
                snapshot = closedSnapshot,
                chopokWindMps = 26f,
                localMinutesOfDay = 15 * 60 + 15
            )
        )

        // On ridge summit
        assertNull(
            ChopokLinkGuard.evaluate(
                homeSide = ChopokSide.NORTH,
                currentLat = 48.9436,
                currentLon = 19.592,
                snapshot = closedSnapshot,
                chopokWindMps = 26f,
                localMinutesOfDay = 15 * 60 + 15
            )
        )

        // Non-north/south home side
        assertNull(
            ChopokLinkGuard.evaluate(
                homeSide = ChopokSide.OUTSIDE_JASNA,
                currentLat = southLat,
                currentLon = southLon,
                snapshot = closedSnapshot,
                chopokWindMps = 26f,
                localMinutesOfDay = 15 * 60 + 15
            )
        )
    }

    @Test
    fun `evaluate enforces strict severity priority and alertKey format`() {
        // 1. WIND_HOLD -> CRITICAL
        val windHoldAlert = ChopokLinkGuard.evaluate(
            homeSide = ChopokSide.NORTH,
            currentLat = southLat,
            currentLon = southLon,
            snapshot = snapshotWith(lift("Kosodrevina–Chopok", "A2", OperationalStatus.WIND_HOLD)),
            chopokWindMps = 24f,
            localMinutesOfDay = 15 * 60 + 10
        )
        assertNotNull(windHoldAlert)
        assertEquals(ChopokGuardSeverity.CRITICAL, windHoldAlert!!.severity)
        assertEquals(ChopokGuardReason.LINK_WIND_HOLD_OPPOSITE_SIDE, windHoldAlert.reason)
        assertEquals(ChopokLinkState.WIND_HOLD, windHoldAlert.linkState)
        assertEquals(20, windHoldAlert.minutesToLastLift)
        assertEquals("LINK_WIND_HOLD_OPPOSITE_SIDE_NORTH_SOUTH_CRITICAL", windHoldAlert.alertKey)

        // 2. CLOSED -> CRITICAL
        val closedAlert = ChopokLinkGuard.evaluate(
            homeSide = ChopokSide.SOUTH,
            currentLat = northLat,
            currentLon = northLon,
            snapshot = snapshotWith(lift("Funitel Priehyba–Chopok", "A1", OperationalStatus.CLOSED)),
            chopokWindMps = 10f,
            localMinutesOfDay = 12 * 60
        )
        assertNotNull(closedAlert)
        assertEquals(ChopokGuardSeverity.CRITICAL, closedAlert!!.severity)
        assertEquals(ChopokGuardReason.LINK_CLOSED_OPPOSITE_SIDE, closedAlert.reason)
        assertEquals("LINK_CLOSED_OPPOSITE_SIDE_SOUTH_NORTH_CRITICAL", closedAlert.alertKey)

        // 3. Wind >= 22 m/s beats last-lift countdown -> CRITICAL
        val openSnapshot = snapshotWith(lift("Kosodrevina–Chopok", "A2", OperationalStatus.OPEN))
        val criticalWindAlert = ChopokLinkGuard.evaluate(
            homeSide = ChopokSide.NORTH,
            currentLat = southLat,
            currentLon = southLon,
            snapshot = openSnapshot,
            chopokWindMps = 22.0f,
            localMinutesOfDay = 15 * 60 + 10
        )
        assertNotNull(criticalWindAlert)
        assertEquals(ChopokGuardSeverity.CRITICAL, criticalWindAlert!!.severity)
        assertEquals(ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE, criticalWindAlert.reason)
        assertEquals("HIGH_WIND_OPPOSITE_SIDE_NORTH_SOUTH_CRITICAL", criticalWindAlert.alertKey)

        // 4. Last lift within 0..45 min beats warning wind (18..21.9 m/s) -> WARNING
        val lastLiftAlert = ChopokLinkGuard.evaluate(
            homeSide = ChopokSide.NORTH,
            currentLat = southLat,
            currentLon = southLon,
            snapshot = openSnapshot,
            chopokWindMps = 19.5f,
            localMinutesOfDay = 15 * 60 // 30 min before default 15:30
        )
        assertNotNull(lastLiftAlert)
        assertEquals(ChopokGuardSeverity.WARNING, lastLiftAlert!!.severity)
        assertEquals(ChopokGuardReason.LAST_LIFT_APPROACHING_OPPOSITE_SIDE, lastLiftAlert.reason)
        assertEquals(30, lastLiftAlert.minutesToLastLift)
        assertEquals("LAST_LIFT_APPROACHING_OPPOSITE_SIDE_NORTH_SOUTH_WARNING", lastLiftAlert.alertKey)

        // 5. Wind >= 18 m/s when not near closing -> WARNING
        val warningWindAlert = ChopokLinkGuard.evaluate(
            homeSide = ChopokSide.NORTH,
            currentLat = southLat,
            currentLon = southLon,
            snapshot = openSnapshot,
            chopokWindMps = 18.0f,
            localMinutesOfDay = 11 * 60
        )
        assertNotNull(warningWindAlert)
        assertEquals(ChopokGuardSeverity.WARNING, warningWindAlert!!.severity)
        assertEquals(ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE, warningWindAlert.reason)
        assertEquals("HIGH_WIND_OPPOSITE_SIDE_NORTH_SOUTH_WARNING", warningWindAlert.alertKey)

        // 6. All clear -> null
        assertNull(
            ChopokLinkGuard.evaluate(
                homeSide = ChopokSide.NORTH,
                currentLat = southLat,
                currentLon = southLon,
                snapshot = openSnapshot,
                chopokWindMps = 12.0f,
                localMinutesOfDay = 11 * 60
            )
        )
    }

    private fun snapshotWith(vararg facilities: LiveFacilityStatus): ResortLiveStatusSnapshot =
        ResortLiveStatusSnapshot(
            resortName = "Jasná",
            fetchedAtEpochMs = 1_736_000_000_000L,
            providerName = "TMR",
            isLiveOperatorFeed = true,
            openLiftsCount = facilities.count { it.kind == OsmFeatureKind.AERIALWAY && it.status == OperationalStatus.OPEN },
            totalLiftsCount = facilities.count { it.kind == OsmFeatureKind.AERIALWAY },
            openPistesCount = facilities.count { it.kind == OsmFeatureKind.PISTE && it.status == OperationalStatus.OPEN },
            totalPistesCount = facilities.count { it.kind == OsmFeatureKind.PISTE },
            facilities = facilities.toList()
        )

    private fun lift(
        name: String,
        ref: String?,
        status: OperationalStatus
    ): LiveFacilityStatus = LiveFacilityStatus(
        name = name,
        ref = ref,
        kind = OsmFeatureKind.AERIALWAY,
        status = status
    )

    private fun piste(
        name: String,
        status: OperationalStatus
    ): LiveFacilityStatus = LiveFacilityStatus(
        name = name,
        ref = null,
        kind = OsmFeatureKind.PISTE,
        status = status
    )
}
