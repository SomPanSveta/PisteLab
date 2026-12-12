package app.pistelab.android.domain.repository

import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.SkiGear
import kotlinx.coroutines.flow.Flow

interface GearRepository {

    val gearItems: Flow<List<SkiGear>>

    suspend fun getGearList(): List<SkiGear>

    suspend fun addOrUpdateGear(
        id: String?,
        name: String,
        category: GearCategory,
        lengthCm: Int?,
        serviceIntervalMeters: Double,
        isDefault: Boolean
    ): SkiGear

    suspend fun setDefaultGear(gearId: String?)

    suspend fun recordGearServicedNow(gearId: String, servicedAtEpochMs: Long = System.currentTimeMillis())

    suspend fun deleteGear(gearId: String)

    suspend fun mergeImportedGear(imported: List<SkiGear>): Int = 0
}
