package app.pistelab.android.di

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
annotation class CloudBackupDataStore

/**
 * Dedicated Hilt module providing the device-local DataStore for Automatic Cloud Backup
 * configuration, status, and Keystore-encrypted WebDAV credentials.
 */
@Module
@InstallIn(SingletonComponent::class)
object CloudBackupModule {

    private const val CLOUD_BACKUP_PREFS_FILE_NAME = "pistelab_cloud_backup_prefs"

    @Provides
    @Singleton
    @CloudBackupDataStore
    fun provideCloudBackupDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(CLOUD_BACKUP_PREFS_FILE_NAME) }
        )
    }
}
