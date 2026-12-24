package app.pistelab.android.data.remote.weather

import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SkiSessionRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Fetches summit (peak) and base (valley) weather conditions from Open-Meteo upon session
 * completion (or via delayed WorkManager retry using hourly historical timestamps) and persists SI
 * values (`peakTempC`, `valleyTempC`, `windSpeedMps`, `weatherCode`) into Room. Fails silently when
 * offline so recorded ski days are never disrupted.
 */
@Singleton
class OpenMeteoWeatherService @Inject constructor(
    private val openMeteoApi: OpenMeteoApi,
    private val skiSessionRepository: SkiSessionRepository
) {

    suspend fun enrichSessionWeather(
        sessionId: String,
        points: List<TrackPoint>,
        targetEpochMs: Long? = null
    ): Boolean {
        if (points.isEmpty()) return false

        val peakPoint = points.maxByOrNull { it.fusedAltitudeMeters } ?: return false
        val valleyPoint = points.minByOrNull { it.fusedAltitudeMeters } ?: peakPoint
        val useHistoricalHourly = targetEpochMs != null &&
            (System.currentTimeMillis() - targetEpochMs) > DELAYED_HOURLY_THRESHOLD_MS

        val hasDistinctValley = peakPoint.fusedAltitudeMeters - valleyPoint.fusedAltitudeMeters >= 30.0

        return try {
            val (peakSnapshot, valleySnapshot) = coroutineScope {
                val peakDeferred = async {
                    if (useHistoricalHourly) {
                        fetchHourlySnapshot(
                            latitude = peakPoint.latitude,
                            longitude = peakPoint.longitude,
                            elevationMeters = peakPoint.fusedAltitudeMeters.roundToInt(),
                            targetEpochSec = targetEpochMs!! / 1_000L
                        )
                    } else {
                        openMeteoApi.getCurrentWeather(
                            latitude = peakPoint.latitude,
                            longitude = peakPoint.longitude,
                            elevationMeters = peakPoint.fusedAltitudeMeters.roundToInt()
                        ).current
                    }
                }
                val valleyDeferred = if (hasDistinctValley) {
                    async {
                        runCatching {
                            if (useHistoricalHourly) {
                                fetchHourlySnapshot(
                                    latitude = valleyPoint.latitude,
                                    longitude = valleyPoint.longitude,
                                    elevationMeters = valleyPoint.fusedAltitudeMeters.roundToInt(),
                                    targetEpochSec = targetEpochMs!! / 1_000L
                                )
                            } else {
                                openMeteoApi.getCurrentWeather(
                                    latitude = valleyPoint.latitude,
                                    longitude = valleyPoint.longitude,
                                    elevationMeters = valleyPoint.fusedAltitudeMeters.roundToInt()
                                ).current
                            }
                        }.getOrNull()
                    }
                } else {
                    null
                }
                peakDeferred.await() to valleyDeferred?.await()
            }

            val resolvedPeak = peakSnapshot ?: return false
            val valleyTempC = if (hasDistinctValley) {
                valleySnapshot?.temperatureC ?: resolvedPeak.temperatureC
            } else {
                resolvedPeak.temperatureC
            }

            skiSessionRepository.updateWeatherContext(
                sessionId = sessionId,
                peakTempC = resolvedPeak.temperatureC,
                valleyTempC = valleyTempC,
                windSpeedMps = resolvedPeak.windSpeedMps,
                weatherCode = resolvedPeak.weatherCode
            )
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Silent failure in offline mountain areas per PRD & Playbook specification
            false
        }
    }

    private suspend fun fetchHourlySnapshot(
        latitude: Double,
        longitude: Double,
        elevationMeters: Int,
        targetEpochSec: Long
    ): OpenMeteoCurrentDto? {
        val hourly = openMeteoApi.getHourlyWeather(
            latitude = latitude,
            longitude = longitude,
            elevationMeters = elevationMeters
        ).hourly ?: return null
        if (hourly.time.isEmpty()) return null

        var bestIdx = -1
        var bestDeltaSec = Long.MAX_VALUE
        hourly.time.forEachIndexed { idx, tsSec ->
            val delta = abs(tsSec - targetEpochSec)
            if (delta < bestDeltaSec) {
                bestDeltaSec = delta
                bestIdx = idx
            }
        }
        if (bestIdx < 0 || bestDeltaSec > MAX_HOURLY_MATCH_DELTA_SEC) return null

        return OpenMeteoCurrentDto(
            temperatureC = hourly.temperatureC.getOrNull(bestIdx),
            windSpeedMps = hourly.windSpeedMps.getOrNull(bestIdx),
            weatherCode = hourly.weatherCode.getOrNull(bestIdx)
        )
    }

    companion object {
        private const val DELAYED_HOURLY_THRESHOLD_MS = 2L * 3600L * 1_000L
        private const val MAX_HOURLY_MATCH_DELTA_SEC = 3L * 3600L
    }
}
