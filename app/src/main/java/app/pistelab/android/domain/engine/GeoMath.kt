package app.pistelab.android.domain.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin WGS-84 geodesic and International Standard Atmosphere (ISA) math utilities.
 * Zero `android.*` dependencies so domain algorithms execute fast on any JVM.
 */
object GeoMath {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val SEA_LEVEL_PRESSURE_HPA = 1_013.25
    private const val ISA_SCALE_METERS = 44_330.0
    private const val ISA_EXPONENT = 0.190294957

    /** `tan(60°)` — upper physical terrain slope bound for 3D distance & speed calculations. */
    const val MAX_TERRAIN_SLOPE_TAN = 1.7320508075688772

    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val sinLat = sin(dLat * 0.5)
        val sinLon = sin(dLon * 0.5)
        val a = (sinLat * sinLat + cos(radLat1) * cos(radLat2) * sinLon * sinLon)
            .coerceIn(0.0, 1.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun distance3dMeters(
        horizontalDistanceMeters: Double,
        alt1Meters: Double,
        alt2Meters: Double
    ): Double = hypot(horizontalDistanceMeters, alt2Meters - alt1Meters)

    /**
     * Computes 3D step distance while clamping vertical displacement to a physically plausible
     * terrain slope (`|dAlt| <= horiz * maxSlopeTan`), preventing raw GPS elevation glitches
     * from fabricating impossible 3D distances or speeds when moving slowly or standing still.
     */
    fun clampedDistance3dMeters(
        horizontalDistanceMeters: Double,
        alt1Meters: Double,
        alt2Meters: Double,
        maxSlopeTan: Double = MAX_TERRAIN_SLOPE_TAN
    ): Double {
        val maxVert = (horizontalDistanceMeters * maxSlopeTan).coerceAtLeast(0.0)
        val clampedDeltaAlt = (alt2Meters - alt1Meters).coerceIn(-maxVert, maxVert)
        return hypot(horizontalDistanceMeters, clampedDeltaAlt)
    }

    fun slopeDegrees(
        deltaAltMeters: Double,
        horizontalDistanceMeters: Double
    ): Float {
        if (horizontalDistanceMeters <= 1e-6 && abs(deltaAltMeters) <= 1e-6) return 0f
        return Math.toDegrees(atan2(abs(deltaAltMeters), horizontalDistanceMeters)).toFloat()
    }

    fun bearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        if (lat1 == lat2 && lon1 == lon2) return 0f
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(radLat2)
        val x = cos(radLat1) * sin(radLat2) - sin(radLat1) * cos(radLat2) * cos(dLon)
        val deg = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return deg.toFloat()
    }

    /**
     * Converts atmospheric pressure in hPa to standard ISA barometric altitude in meters.
     * Used primarily for differential altitude deltas (`h(P_t) - h(P_{t-1})`).
     */
    fun pressureToStandardAltitudeMeters(pressureHpa: Double): Double {
        require(pressureHpa > 0.0) { "Pressure must be positive, got $pressureHpa hPa" }
        return ISA_SCALE_METERS * (1.0 - (pressureHpa / SEA_LEVEL_PRESSURE_HPA).pow(ISA_EXPONENT))
    }

    /**
     * Inverse ISA formula converting standard altitude in meters to pressure in hPa.
     */
    fun standardAltitudeToPressureHpa(altitudeMeters: Double): Double {
        val ratio = (1.0 - altitudeMeters / ISA_SCALE_METERS).coerceAtLeast(1e-6)
        return SEA_LEVEL_PRESSURE_HPA * ratio.pow(1.0 / ISA_EXPONENT)
    }
}
