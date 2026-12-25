package app.pistelab.android.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.repository.GearRepository
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Singleton
class DataStoreGearRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json
) : GearRepository {

    private val listSerializer = ListSerializer(SkiGear.serializer())

    override val gearItems: Flow<List<SkiGear>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs[KEY_GEAR_LOCKER_JSON] }
        .distinctUntilChanged()
        .map(::decodeGearList)
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    override suspend fun getGearList(): List<SkiGear> = gearItems.first()

    override suspend fun addOrUpdateGear(
        id: String?,
        name: String,
        category: GearCategory,
        lengthCm: Int?,
        serviceIntervalMeters: Double,
        isDefault: Boolean
    ): SkiGear {
        val sanitizedName = name.trim().ifEmpty { "Skis" }
        val safeInterval = serviceIntervalMeters.coerceIn(
            SkiGear.MIN_SERVICE_INTERVAL_METERS,
            SkiGear.MAX_SERVICE_INTERVAL_METERS
        )
        val safeLength = lengthCm?.takeIf { it in 60..240 }

        var savedItem: SkiGear? = null
        dataStore.edit { prefs ->
            val current = decodeGearList(prefs[KEY_GEAR_LOCKER_JSON]).toMutableList()
            val existingIndex = id?.let { targetId -> current.indexOfFirst { it.id == targetId } } ?: -1
            val shouldBeDefault = isDefault || current.isEmpty()

            val updatedItem = if (existingIndex >= 0) {
                val prior = current[existingIndex]
                prior.copy(
                    name = sanitizedName,
                    category = category,
                    lengthCm = safeLength,
                    serviceIntervalMeters = safeInterval,
                    isDefault = shouldBeDefault
                )
            } else {
                SkiGear(
                    id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                    name = sanitizedName,
                    category = category,
                    lengthCm = safeLength,
                    serviceIntervalMeters = safeInterval,
                    lastServicedAtEpochMs = 0L,
                    isDefault = shouldBeDefault
                )
            }

            if (existingIndex >= 0) {
                current[existingIndex] = updatedItem
            } else {
                current.add(updatedItem)
            }

            val normalized = if (updatedItem.isDefault) {
                current.map { it.copy(isDefault = it.id == updatedItem.id) }
            } else if (current.none { it.isDefault } && current.isNotEmpty()) {
                current.mapIndexed { idx, item -> item.copy(isDefault = idx == 0) }
            } else {
                current
            }

            savedItem = normalized.first { it.id == updatedItem.id }
            prefs[KEY_GEAR_LOCKER_JSON] = json.encodeToString(listSerializer, normalized)
        }
        return savedItem!!
    }

    override suspend fun setDefaultGear(gearId: String?) {
        dataStore.edit { prefs ->
            val current = decodeGearList(prefs[KEY_GEAR_LOCKER_JSON])
            val updated = current.map { item ->
                item.copy(isDefault = gearId != null && item.id == gearId)
            }
            prefs[KEY_GEAR_LOCKER_JSON] = json.encodeToString(listSerializer, updated)
        }
    }

    override suspend fun recordGearServicedNow(gearId: String, servicedAtEpochMs: Long) {
        dataStore.edit { prefs ->
            val current = decodeGearList(prefs[KEY_GEAR_LOCKER_JSON])
            val updated = current.map { item ->
                if (item.id == gearId) {
                    item.copy(lastServicedAtEpochMs = servicedAtEpochMs)
                } else {
                    item
                }
            }
            prefs[KEY_GEAR_LOCKER_JSON] = json.encodeToString(listSerializer, updated)
        }
    }

    override suspend fun deleteGear(gearId: String) {
        dataStore.edit { prefs ->
            val filtered = decodeGearList(prefs[KEY_GEAR_LOCKER_JSON])
                .filterNot { it.id == gearId }
            val normalized = if (filtered.isNotEmpty() && filtered.none { it.isDefault }) {
                filtered.mapIndexed { idx, item -> item.copy(isDefault = idx == 0) }
            } else {
                filtered
            }
            prefs[KEY_GEAR_LOCKER_JSON] = json.encodeToString(listSerializer, normalized)
        }
    }

    override suspend fun mergeImportedGear(imported: List<SkiGear>): Int {
        if (imported.isEmpty()) return 0
        var addedCount = 0
        dataStore.edit { prefs ->
            val current = decodeGearList(prefs[KEY_GEAR_LOCKER_JSON]).toMutableList()
            val existingIds = current.map { it.id }.toHashSet()
            val hadLocalDefault = current.any { it.isDefault }

            imported.forEach { candidate ->
                val cleanId = candidate.id.trim()
                if (cleanId.isNotEmpty() && existingIds.add(cleanId)) {
                    current.add(
                        candidate.copy(
                            id = cleanId,
                            name = candidate.name.trim().ifEmpty { "Skis" },
                            lengthCm = candidate.lengthCm?.takeIf { it in 60..240 },
                            serviceIntervalMeters = candidate.serviceIntervalMeters.coerceIn(
                                SkiGear.MIN_SERVICE_INTERVAL_METERS,
                                SkiGear.MAX_SERVICE_INTERVAL_METERS
                            ),
                            lastServicedAtEpochMs = candidate.lastServicedAtEpochMs.coerceAtLeast(0L),
                            isDefault = if (hadLocalDefault) false else candidate.isDefault
                        )
                    )
                    addedCount++
                }
            }

            if (addedCount > 0) {
                val normalized = when {
                    current.count { it.isDefault } > 1 -> {
                        val firstDefaultId = current.first { it.isDefault }.id
                        current.map { it.copy(isDefault = it.id == firstDefaultId) }
                    }
                    current.isNotEmpty() && current.none { it.isDefault } -> {
                        current.mapIndexed { idx, item -> item.copy(isDefault = idx == 0) }
                    }
                    else -> current
                }
                prefs[KEY_GEAR_LOCKER_JSON] = json.encodeToString(listSerializer, normalized)
            }
        }
        return addedCount
    }

    private fun decodeGearList(rawJson: String?): List<SkiGear> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(listSerializer, rawJson)
        }.getOrElse { emptyList() }
    }

    companion object {
        private val KEY_GEAR_LOCKER_JSON = stringPreferencesKey("gear_locker_json")
    }
}
