package app.pistelab.android.data.sensor

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Release no-op implementation ensuring synthetic simulation code is excluded from production builds.
 */
@Singleton
class ReleaseNoOpSkiDaySimulator @Inject constructor() : SkiDaySimulator {

    override val isSupported: Boolean = false

    override fun generateSimulatedDayStream(
        speedMultiplier: Int
    ): Flow<SimulatedTelemetrySample> = emptyFlow()
}
