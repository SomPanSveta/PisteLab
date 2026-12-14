package app.pistelab.android.data.remote.status

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LiveStatusDataStore

@Module
@InstallIn(SingletonComponent::class)
object LiveStatusModule {

    private const val LIVE_STATUS_PREFS_FILE_NAME = "pistelab_live_status_prefs"

    @Provides
    @Singleton
    @LiveStatusDataStore
    fun provideLiveStatusDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(LIVE_STATUS_PREFS_FILE_NAME) }
        )
    }
}
