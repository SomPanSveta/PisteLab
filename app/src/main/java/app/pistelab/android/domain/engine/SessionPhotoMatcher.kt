package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.PhotoPinMatchSource
import app.pistelab.android.domain.model.SessionPhotoPin
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs

/**
 * Pure-Kotlin EXIF photo-to-track matcher (zero `android.*` imports).
 *
 * Strategy:
 * 1. If the photo has EXIF GPS coordinates within [MAX_EXIF_GPS_DISTANCE_METERS] (2.5 km) of the
 *    session's track (or if the session has no GPS points), pin directly at EXIF GPS.
 * 2. Otherwise, if the photo has an EXIF capture timestamp within [MAX_TIMESTAMP_DELTA_MS] (15 min)
 *    of a recorded [TrackPoint], pin it at the interpolated/nearest track point and inherit altitude.
 */
object SessionPhotoMatcher {

    const val MAX_EXIF_GPS_DISTANCE_METERS = 2_500.0
    const val MAX_TIMESTAMP_DELTA_MS = 15L * 60L * 1_000L

    data class RawPhotoCandidate(
        val id: String,
        val contentUri: String,
        val exifLatitude: Double? = null,
        val exifLongitude: Double? = null,
        val exifAltitudeMeters: Double? = null,
        val takenAtEpochMs: Long? = null
    )

    fun matchToSession(
        candidates: List<RawPhotoCandidate>,
        trackPoints: List<TrackPoint>
    ): List<SessionPhotoPin> {
        if (candidates.isEmpty() || trackPoints.isEmpty()) return emptyList()

        val sortedPoints = trackPoints.sortedBy { it.timestampEpochMs }
        val result = ArrayList<SessionPhotoPin>(candidates.size)

        for (candidate in candidates) {
            val pin = matchSingle(candidate, sortedPoints)
            if (pin != null) {
                result.add(pin)
            }
        }
        return result.sortedBy { it.takenAtEpochMs ?: Long.MAX_VALUE }
    }

    private fun matchSingle(
        candidate: RawPhotoCandidate,
        sortedPoints: List<TrackPoint>
    ): SessionPhotoPin? {
        val lat = candidate.exifLatitude
        val lon = candidate.exifLongitude
        val hasValidExifGps = lat != null && lon != null &&
            lat.isFinite() && lon.isFinite() &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            (abs(lat) > 1e-5 || abs(lon) > 1e-5)

        if (hasValidExifGps) {
            val nearestBySpace = sortedPoints.minByOrNull { pt ->
                GeoMath.haversineDistanceMeters(lat!!, lon!!, pt.latitude, pt.longitude)
            }
            val spatialDist = nearestBySpace?.let { pt ->
                GeoMath.haversineDistanceMeters(lat!!, lon!!, pt.latitude, pt.longitude)
            } ?: Double.POSITIVE_INFINITY

            if (spatialDist <= MAX_EXIF_GPS_DISTANCE_METERS) {
                return SessionPhotoPin(
                    id = candidate.id,
                    contentUri = candidate.contentUri,
                    latitude = lat!!,
                    longitude = lon!!,
                    altitudeMeters = candidate.exifAltitudeMeters ?: nearestBySpace?.fusedAltitudeMeters,
                    takenAtEpochMs = candidate.takenAtEpochMs ?: nearestBySpace?.timestampEpochMs,
                    matchSource = PhotoPinMatchSource.EXIF_GPS
                )
            }
        }

        val takenMs = candidate.takenAtEpochMs ?: return null
        val nearestByTime = findNearestByTimestamp(sortedPoints, takenMs) ?: return null
        val deltaMs = abs(nearestByTime.timestampEpochMs - takenMs)
        if (deltaMs <= MAX_TIMESTAMP_DELTA_MS) {
            return SessionPhotoPin(
                id = candidate.id,
                contentUri = candidate.contentUri,
                latitude = nearestByTime.latitude,
                longitude = nearestByTime.longitude,
                altitudeMeters = candidate.exifAltitudeMeters ?: nearestByTime.fusedAltitudeMeters,
                takenAtEpochMs = takenMs,
                matchSource = PhotoPinMatchSource.TRACK_TIMESTAMP
            )
        }

        return null
    }

    private fun findNearestByTimestamp(
        sortedPoints: List<TrackPoint>,
        targetEpochMs: Long
    ): TrackPoint? {
        if (sortedPoints.isEmpty()) return null
        var low = 0
        var high = sortedPoints.lastIndex
        while (low < high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs < targetEpochMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        val cand = sortedPoints[low]
        val prev = sortedPoints.getOrNull(low - 1) ?: return cand
        return if (abs(prev.timestampEpochMs - targetEpochMs) <= abs(cand.timestampEpochMs - targetEpochMs)) {
            prev
        } else {
            cand
        }
    }
}
