package app.pistelab.android.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.pistelab.android.data.remote.strava.AndroidKeystoreTokenCipher
import app.pistelab.android.data.remote.strava.StravaTokenStorage
import app.pistelab.android.data.remote.strava.StravaTokenStore
import app.pistelab.android.data.remote.strava.TokenCipher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class StravaAuthDataStore

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    private const val USER_PREFERENCES_FILE_NAME = "pistelab_user_preferences"
    private const val STRAVA_AUTH_FILE_NAME = "pistelab_strava_auth"

    @Provides
    @Singleton
    fun provideUserPreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(USER_PREFERENCES_FILE_NAME) }
        )
    }

    @Provides
    @Singleton
    @StravaAuthDataStore
    fun provideStravaAuthDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(STRAVA_AUTH_FILE_NAME) }
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StravaStorageBindingsModule {

    @Binds
    @Singleton
    abstract fun bindTokenCipher(impl: AndroidKeystoreTokenCipher): TokenCipher

    @Binds
    @Singleton
    abstract fun bindStravaTokenStorage(impl: StravaTokenStore): StravaTokenStorage
}
