package app.pistelab.android.data.remote.weather

import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SkiSessionRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/**
 * Fetches summit (peak) and base (valley) weather conditions from Open-Meteo upon session
 * completion and persists SI values (`peakTempC`, `valleyTempC`, `windSpeedMps`, `weatherCode`)
 * into Room. Fails silently when offline so recorded ski days are never disrupted.
 */
@Singleton
class OpenMeteoWeatherService @Inject constructor(
    private val openMeteoApi: OpenMeteoApi,
    private val skiSessionRepository: SkiSessionRepository
) {

    suspend fun enrichSessionWeather(
        sessionId: String,
        points: List<TrackPoint>
    ): Boolean {
        if (points.isEmpty()) return false

        val peakPoint = points.maxByOrNull { it.fusedAltitudeMeters } ?: return false
        val valleyPoint = points.minByOrNull { it.fusedAltitudeMeters } ?: peakPoint

        return try {
            val peakResponse = openMeteoApi.getCurrentWeather(
                latitude = peakPoint.latitude,
                longitude = peakPoint.longitude,
                elevationMeters = peakPoint.fusedAltitudeMeters.roundToInt()
            )
            val peakCurrent = peakResponse.current ?: return false

            val valleyTempC = if (
                peakPoint.fusedAltitudeMeters - valleyPoint.fusedAltitudeMeters >= 30.0
            ) {
                val valleyResponse = openMeteoApi.getCurrentWeather(
                    latitude = valleyPoint.latitude,
                    longitude = valleyPoint.longitude,
                    elevationMeters = valleyPoint.fusedAltitudeMeters.roundToInt()
                )
                valleyResponse.current?.temperatureC ?: peakCurrent.temperatureC
            } else {
                peakCurrent.temperatureC
            }

            skiSessionRepository.updateWeatherContext(
                sessionId = sessionId,
                peakTempC = peakCurrent.temperatureC,
                valleyTempC = valleyTempC,
                windSpeedMps = peakCurrent.windSpeedMps,
                weatherCode = peakCurrent.weatherCode
            )
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Silent failure in offline mountain areas per PRD & Playbook specification
            false
        }
    }
}
