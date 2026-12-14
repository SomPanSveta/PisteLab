package app.pistelab.android.data.remote.status

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

data class LiveStatusPreferences(
    val showStatusOverlayOnMap: Boolean = true
)

@Singleton
class LiveStatusPreferencesRepository @Inject constructor(
    @param:LiveStatusDataStore private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val SHOW_STATUS_OVERLAY_ON_MAP = booleanPreferencesKey("live_status_show_overlay_on_map")
    }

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
                showStatusOverlayOnMap = prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] ?: true
            )
        }

    suspend fun setShowStatusOverlayOnMap(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] = enabled
        }
    }
}
