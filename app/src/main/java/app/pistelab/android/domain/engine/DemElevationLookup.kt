package app.pistelab.android.domain.engine

/**
 * Pure-Kotlin terrain elevation lookup interface (meters above Mean Sea Level) supplied by the
 * data layer (e.g. AWS Terrarium DEM tiles) during post-processing.
 *
 * Zero `android.*` imports.
 */
fun interface DemElevationLookup {
    fun sampleElevationMeters(latDeg: Double, lonDeg: Double): Double?
}
