package app.pistelab.android.di

import app.pistelab.android.data.sensor.DebugSkiDaySimulator
import app.pistelab.android.data.sensor.SkiDaySimulator
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SimulatorModule {

    @Binds
    @Singleton
    abstract fun bindSkiDaySimulator(
        impl: DebugSkiDaySimulator
    ): SkiDaySimulator
}
