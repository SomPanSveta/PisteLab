package app.pistelab.android.domain.engine

/**
 * Backward-compatible facade delegating all geoid undulation and WGS-84 -> MSL conversions
 * to the embedded offline EGM96 [GeoidModel].
 */
object GeoidOffsetModel {

    fun geoidUndulationMeters(latitudeDeg: Double, longitudeDeg: Double): Double =
        GeoidModel.undulationMeters(latDeg = latitudeDeg, lonDeg = longitudeDeg)

    fun ellipsoidalToMslMeters(
        ellipsoidalAltitudeMeters: Double,
        latitudeDeg: Double,
        longitudeDeg: Double
    ): Double = GeoidModel.ellipsoidToMslMeters(
        latDeg = latitudeDeg,
        lonDeg = longitudeDeg,
        wgs84AltitudeMeters = ellipsoidalAltitudeMeters
    )
}
