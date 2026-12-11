package app.pistelab.android.di

import app.pistelab.android.domain.engine.GhostComparator
import app.pistelab.android.domain.engine.OsmPisteMatcher
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.export.GpxGenerator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideTrimProcessor(): TrimProcessor = TrimProcessor()

    @Provides
    @Singleton
    fun provideGpxGenerator(): GpxGenerator = GpxGenerator()

    @Provides
    @Singleton
    fun provideOsmPisteMatcher(): OsmPisteMatcher = OsmPisteMatcher()

    @Provides
    @Singleton
    fun provideGhostComparator(): GhostComparator = GhostComparator()
}
