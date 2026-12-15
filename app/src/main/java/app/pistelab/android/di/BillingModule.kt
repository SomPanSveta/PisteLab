package app.pistelab.android.di

import app.pistelab.android.data.billing.PlatformPlayTipJarManager
import app.pistelab.android.data.billing.PlayTipJarManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BillingModule {

    @Binds
    @Singleton
    abstract fun bindPlayTipJarManager(
        impl: PlatformPlayTipJarManager
    ): PlayTipJarManager
}
