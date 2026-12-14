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
import kotlinx.coroutines.flow.map

data class LiveStatusPreferences(
    val customFeedUrl: String = "",
    val showStatusOverlayOnMap: Boolean = true
) {
    val hasCustomFeedUrl: Boolean
        get() = customFeedUrl.isNotBlank()
}

@Singleton
class LiveStatusPreferencesRepository @Inject constructor(
    @param:LiveStatusDataStore private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val CUSTOM_FEED_URL = stringPreferencesKey("live_status_custom_feed_url")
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
                customFeedUrl = prefs[Keys.CUSTOM_FEED_URL].orEmpty().trim(),
                showStatusOverlayOnMap = prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] ?: true
            )
        }

    suspend fun setCustomFeedUrl(url: String) {
        val cleaned = url.trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(Keys.CUSTOM_FEED_URL)
            } else {
                prefs[Keys.CUSTOM_FEED_URL] = cleaned
            }
        }
    }

    suspend fun clearCustomFeedUrl() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.CUSTOM_FEED_URL)
        }
    }

    suspend fun setShowStatusOverlayOnMap(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_STATUS_OVERLAY_ON_MAP] = enabled
        }
    }
}
