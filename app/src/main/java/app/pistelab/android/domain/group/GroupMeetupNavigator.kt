package app.pistelab.android.domain.group

import app.pistelab.android.domain.engine.GeoMath

/**
 * Pure-Kotlin geodesic navigation and conflict-free timestamp merging for shared group meet-up pins.
 */
object GroupMeetupNavigator {

    /**
     * Computes great-circle distance (meters), forward compass bearing (`[0, 360)` degrees clockwise
     * from true North), and 8-point cardinal direction from the user's location to the meet-up pin.
     */
    fun calculateVector(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double
    ): MeetupNavigationVector? {
        if (!isValidCoordinate(fromLat, fromLon) || !isValidCoordinate(toLat, toLon)) {
            return null
        }
        val distanceMeters = GeoMath.haversineDistanceMeters(fromLat, fromLon, toLat, toLon)
            .coerceAtLeast(0.0)
        val rawBearing = GeoMath.bearingDegrees(fromLat, fromLon, toLat, toLon)
        val normalizedBearing = normalizeBearingDegrees(rawBearing)
        return MeetupNavigationVector(
            distanceMeters = distanceMeters,
            bearingDegrees = normalizedBearing,
            cardinal = bearingToCardinal(normalizedBearing)
        )
    }

    fun calculateVector(
        fromLat: Double,
        fromLon: Double,
        pin: GroupMeetupPin
    ): MeetupNavigationVector? = calculateVector(
        fromLat = fromLat,
        fromLon = fromLon,
        toLat = pin.latitude,
        toLon = pin.longitude
    )

    fun normalizeBearingDegrees(degrees: Float): Float {
        if (!degrees.isFinite()) return 0f
        val mod = ((degrees % 360f) + 360f) % 360f
        return if (mod >= 360f) 0f else mod
    }

    fun bearingToCardinal(bearingDegrees: Float): CompassCardinal {
        val normalized = normalizeBearingDegrees(bearingDegrees)
        val octant = (((normalized + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        return when (octant) {
            0 -> CompassCardinal.N
            1 -> CompassCardinal.NE
            2 -> CompassCardinal.E
            3 -> CompassCardinal.SE
            4 -> CompassCardinal.S
            5 -> CompassCardinal.SW
            6 -> CompassCardinal.W
            else -> CompassCardinal.NW
        }
    }

    /**
     * Last-write-wins merge for meet-up pin updates across distributed peers.
     * Newer [GroupMeetupPinPayload.updatedAtMs] always wins; on an exact timestamp tie, a clear
     * tombstone wins so all devices converge deterministically.
     */
    fun mergeMeetupRecord(
        current: GroupMeetupPinPayload?,
        incoming: GroupMeetupPinPayload?
    ): GroupMeetupPinPayload? {
        if (incoming == null) return current
        if (current == null) return incoming
        return when {
            incoming.updatedAtMs > current.updatedAtMs -> incoming
            incoming.updatedAtMs < current.updatedAtMs -> current
            incoming.cleared && !current.cleared -> incoming
            else -> current
        }
    }

    private fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0
}
