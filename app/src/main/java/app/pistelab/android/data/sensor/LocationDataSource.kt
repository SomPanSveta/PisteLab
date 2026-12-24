package app.pistelab.android.data.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.pistelab.android.domain.engine.GeoidModel
import kotlin.math.abs
import kotlin.math.roundToInt
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class GnssConstellationCounts(
    val gps: Int = 0,
    val galileo: Int = 0,
    val glonass: Int = 0,
    val beidou: Int = 0,
    val qzss: Int = 0
) {
    val totalUsed: Int
        get() = gps + galileo + glonass + beidou + qzss
}

data class GnssStatusSnapshot(
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val meanCn0DbHz: Float? = null,
    val isDualFrequencyL1L5: Boolean = false,
    val constellations: GnssConstellationCounts = GnssConstellationCounts()
)

data class RawLocationFix(
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val gpsAltitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val hasAltitude: Boolean = true,
    val hasSpeed: Boolean = true,
    val speedAccuracyMps: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val elapsedRealtimeNanos: Long? = null,
    val isNativeMslAltitude: Boolean = false
)

/**
 * Adaptive GPS sampling tiers per `docs/PRD.md`:
 * - `SKIING`: 1000 ms (1 Hz high-resolution descent tracking)
 * - `LIFT`: 2000 ms (0.5 Hz steady chairlift/gondola ascent)
 * - `LONG_IDLE`: 5000 ms (0.2 Hz power-saving mode after > 2 minutes in IDLE)
 */
enum class LocationSamplingMode(
    val intervalMs: Long,
    val minUpdateIntervalMs: Long
) {
    SKIING(intervalMs = 1_000L, minUpdateIntervalMs = 500L),
    LIFT(intervalMs = 2_000L, minUpdateIntervalMs = 1_000L),
    LONG_IDLE(intervalMs = 5_000L, minUpdateIntervalMs = 2_500L),
    PAUSED(intervalMs = 0L, minUpdateIntervalMs = 0L)
}

@Singleton
class LocationDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val fusedClient: FusedLocationProviderClient by lazy {
        LocationServices.getFusedLocationProviderClient(context)
    }

    fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(): Boolean {
        val fine = hasFineLocationPermission()
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isGpsProviderEnabled(): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return runCatching {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAdaptiveLocations(
        samplingModeFlow: Flow<LocationSamplingMode>
    ): Flow<RawLocationFix> {
        if (!hasLocationPermission()) return emptyFlow()
        return samplingModeFlow
            .distinctUntilChanged()
            .flatMapLatest { mode ->
                if (mode == LocationSamplingMode.PAUSED) {
                    emptyFlow()
                } else {
                    observeLocationsForMode(mode)
                }
            }
    }

    /**
     * Gentle foreground-only location stream used while `LiveTrackingScreen` is `RESUMED` before
     * recording starts: immediately emits `lastLocation` so the map centers right away, then listens
     * at a battery-friendly 3-second / 2.5-meter cadence and unregisters on pause/stop.
     */
    @SuppressLint("MissingPermission")
    fun observeForegroundPreviewLocations(): Flow<RawLocationFix> = callbackFlow {
        if (!hasLocationPermission()) {
            close()
            return@callbackFlow
        }

        launch {
            getCurrentOrLastLocation()?.let { initial ->
                trySend(initial)
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3_000L)
            .setMinUpdateIntervalMillis(1_500L)
            .setMinUpdateDistanceMeters(2.5f)
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { loc ->
                    trySend(loc.toRawLocationFix())
                }
            }
        }

        try {
            fusedClient.requestLocationUpdates(
                request,
                callback,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { fusedClient.removeLocationUpdates(callback) }
        }
    }

    /**
     * Streams live GNSS constellation status (`satellitesUsed`, `satellitesVisible`, mean C/N0 in
     * dB-Hz, and dual-frequency L1+L5 detection) safely across API 26–35. Requires `ACCESS_FINE_LOCATION`.
     */
    @SuppressLint("MissingPermission")
    fun observeGnssStatus(): Flow<GnssStatusSnapshot> = callbackFlow {
        if (!hasFineLocationPermission()) {
            close()
            return@callbackFlow
        }
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            close()
            return@callbackFlow
        }

        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val visible = status.satelliteCount
                var used = 0
                var usedCn0Sum = 0.0
                var usedCn0Count = 0
                var visibleCn0Sum = 0.0
                var visibleCn0Count = 0
                var hasL1 = false
                var hasL5 = false
                var gpsUsed = 0
                var galileoUsed = 0
                var glonassUsed = 0
                var beidouUsed = 0
                var qzssUsed = 0

                for (i in 0 until visible) {
                    val inFix = status.usedInFix(i)
                    val cn0 = status.getCn0DbHz(i)
                    if (cn0 > 0f && cn0.isFinite()) {
                        visibleCn0Sum += cn0
                        visibleCn0Count++
                        if (inFix) {
                            usedCn0Sum += cn0
                            usedCn0Count++
                        }
                    }
                    if (inFix) {
                        used++
                        when (status.getConstellationType(i)) {
                            GnssStatus.CONSTELLATION_GPS -> gpsUsed++
                            GnssStatus.CONSTELLATION_GALILEO -> galileoUsed++
                            GnssStatus.CONSTELLATION_GLONASS -> glonassUsed++
                            GnssStatus.CONSTELLATION_BEIDOU -> beidouUsed++
                            GnssStatus.CONSTELLATION_QZSS -> qzssUsed++
                            GnssStatus.CONSTELLATION_IRNSS,
                            GnssStatus.CONSTELLATION_SBAS,
                            GnssStatus.CONSTELLATION_UNKNOWN -> Unit
                            else -> Unit
                        }
                    }

                    if (status.hasCarrierFrequencyHz(i) && (inFix || cn0 >= 15f)) {
                        val freqHz = status.getCarrierFrequencyHz(i)
                        if (abs(freqHz - CARRIER_L5_HZ) <= CARRIER_L5_TOLERANCE_HZ) {
                            hasL5 = true
                        } else if (abs(freqHz - CARRIER_L1_HZ) <= CARRIER_L1_TOLERANCE_HZ) {
                            hasL1 = true
                        }
                    }
                }

                val meanCn0 = when {
                    usedCn0Count > 0 -> ((usedCn0Sum / usedCn0Count) * 10.0).roundToInt() / 10f
                    visibleCn0Count > 0 -> ((visibleCn0Sum / visibleCn0Count) * 10.0).roundToInt() / 10f
                    else -> null
                }

                trySend(
                    GnssStatusSnapshot(
                        satellitesUsed = used,
                        satellitesVisible = visible,
                        meanCn0DbHz = meanCn0,
                        isDualFrequencyL1L5 = hasL1 && hasL5,
                        constellations = GnssConstellationCounts(
                            gps = gpsUsed,
                            galileo = galileoUsed,
                            glonass = glonassUsed,
                            beidou = beidouUsed,
                            qzss = qzssUsed
                        )
                    )
                )
            }

            override fun onStopped() {
                trySend(GnssStatusSnapshot())
            }
        }

        val registered = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.registerGnssStatusCallback(
                    ContextCompat.getMainExecutor(context),
                    callback
                )
            } else {
                @Suppress("DEPRECATION")
                locationManager.registerGnssStatusCallback(
                    callback,
                    Handler(Looper.getMainLooper())
                )
            }
        } catch (_: SecurityException) {
            false
        }

        if (!registered) {
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { locationManager.unregisterGnssStatusCallback(callback) }
        }
    }.distinctUntilChanged()

    @SuppressLint("MissingPermission")
    suspend fun getFreshCurrentLocation(): RawLocationFix? {
        if (!hasLocationPermission()) return null
        return try {
            val tokenSource = CancellationTokenSource()
            val fresh = runCatching {
                fusedClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    tokenSource.token
                ).await()
            }.getOrNull()
            fresh?.toRawLocationFix()
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentOrLastLocation(): RawLocationFix? {
        if (!hasLocationPermission()) return null
        return try {
            val last = runCatching { fusedClient.lastLocation.await() }.getOrNull()
            if (last != null) {
                return last.toRawLocationFix()
            }
            val tokenSource = CancellationTokenSource()
            val fresh = runCatching {
                fusedClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    tokenSource.token
                ).await()
            }.getOrNull()
            fresh?.toRawLocationFix()
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun observeLocationsForMode(mode: LocationSamplingMode): Flow<RawLocationFix> =
        callbackFlow {
            if (!hasLocationPermission()) {
                close()
                return@callbackFlow
            }

            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, mode.intervalMs)
                .setMinUpdateIntervalMillis(mode.minUpdateIntervalMs)
                .setWaitForAccurateLocation(false)
                .build()

            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    for (location in result.locations) {
                        trySend(location.toRawLocationFix())
                    }
                }
            }

            try {
                fusedClient.requestLocationUpdates(
                    request,
                    callback,
                    Looper.getMainLooper()
                )
            } catch (_: SecurityException) {
                close()
                return@callbackFlow
            }

            awaitClose {
                runCatching { fusedClient.removeLocationUpdates(callback) }
            }
        }

    private fun Location.toRawLocationFix(): RawLocationFix {
        var useNativeMsl = false
        var mslAccMeters: Float? = null
        val mslAltMeters = if (hasAltitude()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasMslAltitude()) {
                useNativeMsl = true
                if (hasMslAltitudeAccuracy()) {
                    mslAccMeters = mslAltitudeAccuracyMeters.coerceAtLeast(0f)
                }
                mslAltitudeMeters
            } else {
                GeoidModel.ellipsoidToMslMeters(
                    latDeg = latitude,
                    lonDeg = longitude,
                    wgs84AltitudeMeters = altitude
                )
            }
        } else {
            0.0
        }
        val resolvedVertAccuracy = mslAccMeters ?: if (hasVerticalAccuracy()) {
            verticalAccuracyMeters.coerceAtLeast(0f)
        } else {
            null
        }
        return RawLocationFix(
            timestampEpochMs = if (time > 0L) time else System.currentTimeMillis(),
            latitude = latitude,
            longitude = longitude,
            gpsAltitudeMeters = mslAltMeters,
            horizontalAccuracyMeters = if (hasAccuracy()) accuracy else 25.0f,
            speedMps = if (hasSpeed()) speed.coerceAtLeast(0f) else 0f,
            bearingDeg = if (hasBearing()) bearing else 0f,
            hasAltitude = hasAltitude(),
            hasSpeed = hasSpeed(),
            speedAccuracyMps = if (hasSpeedAccuracy()) {
                speedAccuracyMetersPerSecond.coerceAtLeast(0f)
            } else {
                null
            },
            verticalAccuracyMeters = resolvedVertAccuracy,
            elapsedRealtimeNanos = elapsedRealtimeNanos.takeIf { it > 0L },
            isNativeMslAltitude = useNativeMsl
        )
    }

    companion object {
        private const val CARRIER_L1_HZ = 1_575_420_000f
        private const val CARRIER_L1_TOLERANCE_HZ = 35_000_000f
        private const val CARRIER_L5_HZ = 1_176_450_000f
        private const val CARRIER_L5_TOLERANCE_HZ = 15_000_000f
    }
}
