package app.pistelab.android.data.remote.status

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

data class LiveStatusPreferences(
    val showStatusOverlayOnMap: Boolean = true,
    val pinnedPresetIds: List<String> = emptyList(),
    val recentPresetIds: List<String> = emptyList()
)

@Singleton
class LiveStatusPreferencesRepository @Inject constructor(
    @param:LiveStatusDataStore private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val SHOW_STATUS_OVERLAY_ON_MAP = booleanPreferencesKey("live_status_show_overlay_on_map")
        val PINNED_PRESET_IDS = stringPreferencesKey("live_status_pinned_preset_ids")
        val RECENT_PRESET_IDS = stringPreferencesKey("live_status_recent_preset_ids")
    }

    @Volatile
    private var latestPreferences: LiveStatusPreferences? = null

    fun peekPreferences(): LiveStatusPreferences? = latestPreferences

    val preferences: Flow<LiveStatusPreferences> = dataStore.data
        .catch { err ->
            if (err is IOException) {
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
            LiveStatusPreferences(
                showStatusOverlayOnMap = prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] ?: true,
                pinnedPresetIds = parseIdList(prefs[Keys.PINNED_PRESET_IDS]),
                recentPresetIds = parseIdList(prefs[Keys.RECENT_PRESET_IDS]).take(MAX_RECENT_PRESETS)
            )
        }
        .distinctUntilChanged()
        .onEach { latestPreferences = it }

    suspend fun setShowStatusOverlayOnMap(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] = enabled
        }
    }

    suspend fun togglePinnedPreset(presetId: String) {
        val cleanId = presetId.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = parseIdList(prefs[Keys.PINNED_PRESET_IDS])
            val updated = if (cleanId in current) {
                current.filterNot { it == cleanId }
            } else {
                current + cleanId
            }
            prefs[Keys.PINNED_PRESET_IDS] = updated.joinToString(ID_DELIMITER)
        }
    }

    suspend fun setPinnedPreset(presetId: String, pinned: Boolean) {
        val cleanId = presetId.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = parseIdList(prefs[Keys.PINNED_PRESET_IDS])
            val updated = when {
                pinned && cleanId !in current -> current + cleanId
                !pinned && cleanId in current -> current.filterNot { it == cleanId }
                else -> current
            }
            prefs[Keys.PINNED_PRESET_IDS] = updated.joinToString(ID_DELIMITER)
        }
    }

    suspend fun recordRecentPreset(presetId: String) {
        val cleanId = presetId.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = parseIdList(prefs[Keys.RECENT_PRESET_IDS])
            val updated = (listOf(cleanId) + current.filterNot { it == cleanId })
                .take(MAX_RECENT_PRESETS)
            prefs[Keys.RECENT_PRESET_IDS] = updated.joinToString(ID_DELIMITER)
        }
    }

    private fun parseIdList(raw: String?): List<String> =
        raw?.split(ID_DELIMITER)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()

    companion object {
        const val MAX_RECENT_PRESETS = 6
        private const val ID_DELIMITER = ","
    }
}
