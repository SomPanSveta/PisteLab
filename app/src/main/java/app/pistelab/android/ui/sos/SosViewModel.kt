package app.pistelab.android.ui.sos

import android.content.Context
import android.location.Geocoder
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.sensor.LocationDataSource
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.EmergencyResolver
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Immutable
data class SosUiState(
    val hasCoordinates: Boolean = false,
    val decimalCoordinates: String? = null,
    val dmsCoordinates: String? = null,
    /** Universal `https://maps.google.com/?q=lat,lon` link included in the share message. */
    val mapsLink: String? = null,
    val altitudeText: UiText = UiText.StringResource(R.string.sos_coordinates_unavailable),
    val accuracyBadgeText: UiText? = null,
    val fixAgeText: UiText? = null,
    val nearestPisteText: UiText = UiText.StringResource(R.string.sos_nearest_piste_none),
    val primaryRescueNumber: String = EmergencyResolver.DEFAULT_CONTACT.primaryNumber,
    val primaryCallLabel: UiText = UiText.StringResource(
        resId = R.string.sos_call_primary_format,
        args = listOf(
            EmergencyResolver.DEFAULT_CONTACT.serviceName,
            EmergencyResolver.DEFAULT_CONTACT.primaryNumber
        )
    ),
    val secondaryRescueNumber: String = EmergencyResolver.DEFAULT_CONTACT.secondaryNumber,
    val secondaryCallLabel: UiText = UiText.StringResource(
        resId = R.string.sos_call_secondary_format,
        args = listOf(EmergencyResolver.DEFAULT_CONTACT.secondaryNumber)
    )
)

@HiltViewModel
class SosViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    trackingController: TrackingSessionController,
    private val locationDataSource: LocationDataSource,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    userPreferencesRepository: UserPreferencesRepository,
    private val json: Json
) : ViewModel() {

    private data class FallbackFix(
        val latitude: Double? = null,
        val longitude: Double? = null,
        val altitudeMeters: Double? = null,
        val accuracyMeters: Float? = null,
        val timestampEpochMs: Long? = null,
        val geocodedIsoCountry: String? = null,
        val nearestCachedFeatureName: String? = null
    )

    private val trackingControllerRef = trackingController
    private val fallbackFixFlow = MutableStateFlow(FallbackFix())

    val uiState: StateFlow<SosUiState> = combine(
        trackingController.snapshot,
        userPreferencesRepository.userPreferences,
        fallbackFixFlow
    ) { snapshot, prefs, fallback ->
        // When actively recording, prefer live tracking stream; when paused or idle, prefer fresh SOS GPS fix
        val isActivelyRecording = snapshot.status == RecordingLifecycleStatus.RECORDING
        val lat = if (isActivelyRecording) {
            snapshot.latestLatitude ?: fallback.latitude
        } else {
            fallback.latitude ?: snapshot.latestLatitude
        }
        val lon = if (isActivelyRecording) {
            snapshot.latestLongitude ?: fallback.longitude
        } else {
            fallback.longitude ?: snapshot.latestLongitude
        }
        val altMeters = if (isActivelyRecording) {
            snapshot.currentAltitudeMeters ?: fallback.altitudeMeters
        } else {
            fallback.altitudeMeters ?: snapshot.currentAltitudeMeters
        }
        val accuracy = if (isActivelyRecording) {
            snapshot.horizontalAccuracyMeters ?: fallback.accuracyMeters
        } else {
            fallback.accuracyMeters ?: snapshot.horizontalAccuracyMeters
        }
        val fixAgeMs = if (isActivelyRecording) {
            null
        } else {
            fallback.timestampEpochMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }
        }
        val fixAgeUi = fixAgeMs?.takeIf { it >= 60_000L }?.let { ageMs ->
            UiText.StringResource(
                resId = R.string.sos_fix_age_format,
                args = listOf(UnitFormatter.formatDuration(ageMs))
            )
        }

        val contact = EmergencyResolver.resolve(
            latitude = lat,
            longitude = lon,
            confirmedIsoCountryCode = fallback.geocodedIsoCountry
        )

        val hasCoords = lat != null && lon != null
        val ddText = if (hasCoords) {
            UnitFormatter.formatDecimalCoordinates(lat!!, lon!!)
        } else {
            null
        }
        val dmsText = if (hasCoords) {
            UnitFormatter.formatDmsCoordinates(lat!!, lon!!)
        } else {
            null
        }

        val altitudeUi = if (altMeters != null) {
            UnitFormatter.formatSosAltitude(
                meters = altMeters,
                preference = prefs.measurementSystem
            )
        } else {
            UiText.StringResource(R.string.sos_coordinates_unavailable)
        }

        val accuracyUi = accuracy?.let {
            UiText.StringResource(
                resId = R.string.sos_accuracy_format,
                args = listOf(it.roundToInt().coerceAtLeast(1))
            )
        }

        val nearestFeatureUi = if (!fallback.nearestCachedFeatureName.isNullOrBlank()) {
            UiText.DynamicString(fallback.nearestCachedFeatureName)
        } else {
            UiText.StringResource(R.string.sos_nearest_piste_none)
        }

        val secondaryNum = if (contact.secondaryNumber.isNotBlank()) {
            contact.secondaryNumber
        } else {
            "112"
        }

        SosUiState(
            hasCoordinates = hasCoords,
            decimalCoordinates = ddText,
            dmsCoordinates = dmsText,
            mapsLink = if (hasCoords) buildMapsLink(lat!!, lon!!) else null,
            altitudeText = altitudeUi,
            accuracyBadgeText = accuracyUi,
            fixAgeText = fixAgeUi,
            nearestPisteText = nearestFeatureUi,
            primaryRescueNumber = contact.primaryNumber,
            primaryCallLabel = UiText.StringResource(
                resId = R.string.sos_call_primary_format,
                args = listOf(contact.serviceName, contact.primaryNumber)
            ),
            secondaryRescueNumber = secondaryNum,
            secondaryCallLabel = UiText.StringResource(
                resId = R.string.sos_call_secondary_format,
                args = listOf(secondaryNum)
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SosUiState()
    )

    init {
        refreshImmediateContext()
    }

    fun refreshImmediateContext() {
        viewModelScope.launch {
            // 1. Seed quickly with last known location (or active tracking snapshot) so SOS is never blank
            val initialFix = locationDataSource.getCurrentOrLastLocation()
            if (initialFix != null) {
                applyFix(initialFix)
            }

            val snapshot = trackingControllerRef.snapshot.value
            val immediateLat = initialFix?.latitude ?: snapshot.latestLatitude
            val immediateLon = initialFix?.longitude ?: snapshot.latestLongitude

            // 2. Publish offline cached piste IMMEDIATELY — never block behind GPS timeout or online Geocoder!
            if (immediateLat != null && immediateLon != null) {
                val initialCachedFeature = lookupNearestCachedPisteName(immediateLat, immediateLon)
                if (initialCachedFeature != null) {
                    fallbackFixFlow.value = fallbackFixFlow.value.copy(
                        nearestCachedFeatureName = initialCachedFeature
                    )
                }
            }

            // 3. Try to obtain a fresh GPS fix (up to 5 s) and refresh piste if coordinates moved
            val freshFix = withTimeoutOrNull(5_000L) {
                locationDataSource.getFreshCurrentLocation()
            }
            if (freshFix != null) {
                applyFix(freshFix)
            }

            val lat = freshFix?.latitude ?: immediateLat ?: return@launch
            val lon = freshFix?.longitude ?: immediateLon ?: return@launch

            if (freshFix != null || fallbackFixFlow.value.nearestCachedFeatureName == null) {
                val cachedFeature = lookupNearestCachedPisteName(lat, lon)
                fallbackFixFlow.value = fallbackFixFlow.value.copy(
                    nearestCachedFeatureName = cachedFeature
                )
            }

            // 4. Best-effort online country code with strict 3 s timeout
            val geocodedIso = lookupOnlineGeocoderIso(lat, lon)
            if (geocodedIso != null) {
                fallbackFixFlow.value = fallbackFixFlow.value.copy(
                    geocodedIsoCountry = geocodedIso
                )
            }
        }
    }

    private fun applyFix(fix: app.pistelab.android.data.sensor.RawLocationFix) {
        fallbackFixFlow.value = fallbackFixFlow.value.copy(
            latitude = fix.latitude,
            longitude = fix.longitude,
            altitudeMeters = if (fix.hasAltitude) fix.gpsAltitudeMeters else fallbackFixFlow.value.altitudeMeters,
            accuracyMeters = fix.horizontalAccuracyMeters,
            timestampEpochMs = fix.timestampEpochMs
        )
    }

    private suspend fun lookupNearestCachedPisteName(
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        val cache = osmAreaCacheRepository.findValidContainingCache(
            minLat = latitude,
            maxLat = latitude,
            minLon = longitude,
            maxLon = longitude,
            nowEpochMs = System.currentTimeMillis()
        ) ?: return@withContext null

        findNearestPisteNameInGeoJson(
            geoJsonPayload = cache.geoJsonPayload,
            latitude = latitude,
            longitude = longitude,
            json = json
        )
    }

    @Suppress("DEPRECATION")
    private suspend fun lookupOnlineGeocoderIso(
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        withTimeoutOrNull(3_000L) {
            runCatching {
                val geocoder = Geocoder(appContext, Locale.US)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { continuation ->
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            if (continuation.isActive) {
                                continuation.resume(addresses.firstOrNull()?.countryCode)
                            }
                        }
                    }
                } else {
                    geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()?.countryCode
                }
            }.getOrNull()
        }
    }
}

/** Locale-independent maps link (always dot decimals) for SMS / WhatsApp sharing. */
internal fun buildMapsLink(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)

/**
 * Pure offline GeoJSON nearest-feature lookup resilient to mixed geometry types
 * (`Point`, `LineString`, `MultiLineString`, `Polygon`) and malformed entries: each feature
 * is parsed inside its own `runCatching` block so a single non-LineString feature never aborts
 * scanning the remaining cached pistes.
 */
internal fun findNearestPisteNameInGeoJson(
    geoJsonPayload: String,
    latitude: Double,
    longitude: Double,
    json: Json = Json { ignoreUnknownKeys = true },
    maxDistanceMeters: Double = 300.0
): String? {
    val features = runCatching {
        json.parseToJsonElement(geoJsonPayload).jsonObject["features"]?.jsonArray
    }.getOrNull() ?: return null

    var bestName: String? = null
    var bestDistanceMeters = maxDistanceMeters

    for (element in features) {
        runCatching {
            val obj = element.jsonObject
            val props = obj["properties"]?.jsonObject ?: return@runCatching
            val name = props["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: props["piste:name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: props["ref"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: return@runCatching

            val coords = obj["geometry"]?.jsonObject?.get("coordinates") ?: return@runCatching
            visitGeoJsonCoordinatePairs(coords) { fLon, fLat ->
                val dist = GeoMath.haversineDistanceMeters(latitude, longitude, fLat, fLon)
                if (dist < bestDistanceMeters) {
                    bestDistanceMeters = dist
                    bestName = name
                }
            }
        }
    }
    return bestName
}

private fun visitGeoJsonCoordinatePairs(
    element: JsonElement,
    onPair: (lon: Double, lat: Double) -> Unit
) {
    val arr = element as? JsonArray ?: return
    if (arr.isEmpty()) return
    val first = arr[0]
    if (first is JsonArray) {
        for (child in arr) {
            visitGeoJsonCoordinatePairs(child, onPair)
        }
    } else if (arr.size >= 2) {
        val lon = runCatching { arr[0].jsonPrimitive.doubleOrNull }.getOrNull() ?: return
        val lat = runCatching { arr[1].jsonPrimitive.doubleOrNull }.getOrNull() ?: return
        onPair(lon, lat)
    }
}
