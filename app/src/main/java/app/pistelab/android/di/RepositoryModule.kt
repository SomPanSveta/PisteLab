package app.pistelab.android.di

import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.repository.DataStoreGearRepository
import app.pistelab.android.data.repository.DataStoreUserPreferencesRepository
import app.pistelab.android.data.repository.RoomOsmAreaCacheRepository
import app.pistelab.android.data.repository.RoomSkiSessionRepository
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.GroupLocationRepository
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSkiSessionRepository(
        impl: RoomSkiSessionRepository
    ): SkiSessionRepository

    @Binds
    @Singleton
    abstract fun bindOsmAreaCacheRepository(
        impl: RoomOsmAreaCacheRepository
    ): OsmAreaCacheRepository

    @Binds
    @Singleton
    abstract fun bindUserPreferencesRepository(
        impl: DataStoreUserPreferencesRepository
    ): UserPreferencesRepository

    @Binds
    @Singleton
    abstract fun bindGearRepository(
        impl: DataStoreGearRepository
    ): GearRepository

    @Binds
    @Singleton
    abstract fun bindGroupLocationRepository(
        impl: HttpGroupLocationRepository
    ): GroupLocationRepository
}
