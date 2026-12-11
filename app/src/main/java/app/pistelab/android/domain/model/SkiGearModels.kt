package app.pistelab.android.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class GearCategory {
    ALPINE,
    ALL_MOUNTAIN,
    FREERIDE,
    SKITOUR
}

/**
 * Pure domain representation of a pair of skis in the user's Gear Locker.
 * All physical thresholds are stored strictly in SI units (`serviceIntervalMeters`, default `600 km`).
 */
@Serializable
data class SkiGear(
    val id: String,
    val name: String,
    val category: GearCategory = GearCategory.ALL_MOUNTAIN,
    val lengthCm: Int? = null,
    val serviceIntervalMeters: Double = DEFAULT_SERVICE_INTERVAL_METERS,
    val lastServicedAtEpochMs: Long = 0L,
    val isDefault: Boolean = false
) {
    companion object {
        /** Default ski wax/edge service interval = 600 km (`600_000.0` SI meters). */
        const val DEFAULT_SERVICE_INTERVAL_METERS: Double = 600_000.0
        const val MIN_SERVICE_INTERVAL_METERS: Double = 10_000.0
        const val MAX_SERVICE_INTERVAL_METERS: Double = 5_000_000.0
    }
}
