package app.pistelab.android.di

import android.content.Context
import androidx.room.Room
import app.pistelab.android.data.local.PisteLabDatabase
import app.pistelab.android.data.local.dao.OsmAreaCacheDao
import app.pistelab.android.data.local.dao.SessionSegmentDao
import app.pistelab.android.data.local.dao.SkiSessionDao
import app.pistelab.android.data.local.dao.TrackPointDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providePisteLabDatabase(
        @ApplicationContext context: Context
    ): PisteLabDatabase {
        return Room.databaseBuilder(
            context,
            PisteLabDatabase::class.java,
            PisteLabDatabase.DATABASE_NAME
        ).build()
    }

    @Provides
    fun provideSkiSessionDao(database: PisteLabDatabase): SkiSessionDao =
        database.skiSessionDao()

    @Provides
    fun provideTrackPointDao(database: PisteLabDatabase): TrackPointDao =
        database.trackPointDao()

    @Provides
    fun provideSessionSegmentDao(database: PisteLabDatabase): SessionSegmentDao =
        database.sessionSegmentDao()

    @Provides
    fun provideOsmAreaCacheDao(database: PisteLabDatabase): OsmAreaCacheDao =
        database.osmAreaCacheDao()
}
