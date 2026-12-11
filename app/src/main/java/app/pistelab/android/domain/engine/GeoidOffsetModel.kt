package app.pistelab.android.domain.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure-Kotlin lightweight EGM96 geoid undulation approximation (`N` in meters, where
 * `orthometricMsl = ellipsoidalWgs84 - N`).
 *
 * Used on Android API < 34 (where `Location.hasMslAltitude()` is unavailable) so mountain
 * elevations in Europe, North America, Japan, and Oceania match topographic maps instead of
 * reading 40–50 m too high over the WGS84 ellipsoid.
 */
object GeoidOffsetModel {

    private data class RegionalAnchor(
        val latDeg: Double,
        val lonDeg: Double,
        val sigmaLatDeg: Double,
        val sigmaLonDeg: Double,
        val undulationMeters: Double
    )

    // Calibrated EGM96 regional anchors covering major ski regions (accurate within ~2–3 m)
    private val anchors = listOf(
        // European Alps (CH/AT/IT/FR/DE): EGM96 N ≈ +46 to +51 m
        RegionalAnchor(latDeg = 46.5, lonDeg = 10.5, sigmaLatDeg = 4.5, sigmaLonDeg = 6.5, undulationMeters = 48.0),
        // Western Alps / Pyrenees / France: N ≈ +49 m
        RegionalAnchor(latDeg = 45.2, lonDeg = 6.2, sigmaLatDeg = 4.0, sigmaLonDeg = 5.0, undulationMeters = 50.0),
        // Carpathians / Tatras (SK/PL/CZ): N ≈ +42 to +44 m
        RegionalAnchor(latDeg = 49.1, lonDeg = 19.6, sigmaLatDeg = 3.5, sigmaLonDeg = 5.0, undulationMeters = 43.0),
        // Scandinavia (NO/SE/FI): N ≈ +34 to +42 m
        RegionalAnchor(latDeg = 62.0, lonDeg = 12.0, sigmaLatDeg = 6.0, sigmaLonDeg = 8.0, undulationMeters = 38.0),
        // Rocky Mountains (US/CA): N ≈ -15 to -20 m
        RegionalAnchor(latDeg = 40.0, lonDeg = -107.0, sigmaLatDeg = 7.0, sigmaLonDeg = 10.0, undulationMeters = -17.0),
        // Sierra Nevada / Cascades / Whistler (US/CA West): N ≈ -22 to -28 m
        RegionalAnchor(latDeg = 44.0, lonDeg = -121.0, sigmaLatDeg = 7.0, sigmaLonDeg = 7.0, undulationMeters = -23.0),
        // US/CA East (Vermont/Quebec): N ≈ -30 m
        RegionalAnchor(latDeg = 44.5, lonDeg = -72.5, sigmaLatDeg = 6.0, sigmaLonDeg = 7.0, undulationMeters = -30.0),
        // Japan (Hokkaido & Honshu): N ≈ +36 to +40 m
        RegionalAnchor(latDeg = 38.5, lonDeg = 139.0, sigmaLatDeg = 5.5, sigmaLonDeg = 5.5, undulationMeters = 38.0),
        // South Korea: N ≈ +25 m
        RegionalAnchor(latDeg = 37.5, lonDeg = 128.5, sigmaLatDeg = 4.0, sigmaLonDeg = 4.0, undulationMeters = 25.0),
        // New Zealand Southern Alps: N ≈ +12 m
        RegionalAnchor(latDeg = -44.8, lonDeg = 168.8, sigmaLatDeg = 4.5, sigmaLonDeg = 4.5, undulationMeters = 12.0),
        // Australian Snowy Mountains: N ≈ +18 m
        RegionalAnchor(latDeg = -36.4, lonDeg = 148.3, sigmaLatDeg = 4.5, sigmaLonDeg = 4.5, undulationMeters = 18.0),
        // Andes (Chile / Argentina): N ≈ +28 m
        RegionalAnchor(latDeg = -36.0, lonDeg = -71.0, sigmaLatDeg = 8.0, sigmaLonDeg = 6.0, undulationMeters = 26.0)
    )

    /**
     * Returns approximate EGM96 geoid undulation `N` in meters for (`latitudeDeg`, `longitudeDeg`).
     * Positive `N` means the WGS84 ellipsoid sits below the geoid, so `MSL = WGS84 - N`.
     */
    fun geoidUndulationMeters(latitudeDeg: Double, longitudeDeg: Double): Double {
        var weightedSum = 0.0
        var totalWeight = 0.0
        for (a in anchors) {
            val dLat = (latitudeDeg - a.latDeg) / a.sigmaLatDeg
            val dLon = wrapLongitudeDelta(longitudeDeg - a.lonDeg) / a.sigmaLonDeg
            val distSq = dLat * dLat + dLon * dLon
            if (distSq < 16.0) {
                val w = exp(-0.5 * distSq)
                weightedSum += w * a.undulationMeters
                totalWeight += w
            }
        }
        // Smooth low-order global fallback blends in outside anchored regions
        val globalFallback = 10.0 * sin(latitudeDeg * PI / 180.0) * cos((longitudeDeg - 15.0) * PI / 180.0)
        val fallbackWeight = 0.05
        return (weightedSum + fallbackWeight * globalFallback) / (totalWeight + fallbackWeight)
    }

    /** Converts WGS84 ellipsoidal altitude (meters) to approximate orthometric MSL altitude (meters). */
    fun ellipsoidalToMslMeters(
        ellipsoidalAltitudeMeters: Double,
        latitudeDeg: Double,
        longitudeDeg: Double
    ): Double = ellipsoidalAltitudeMeters - geoidUndulationMeters(latitudeDeg, longitudeDeg)

    private fun wrapLongitudeDelta(deltaDeg: Double): Double {
        var d = deltaDeg % 360.0
        if (d > 180.0) d -= 360.0
        if (d < -180.0) d += 360.0
        return d
    }
}
