package app.pistelab.android.ui.sos

import android.content.Context
import android.location.Geocoder
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.sensor.LocationDataSource
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.EmergencyResolver
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.model.MeasurementSystem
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
import kotlinx.serialization.json.Json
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
        val geocodedIsoCountry: String? = null,
        val nearestCachedFeatureName: String? = null
    )

    private val fallbackFixFlow = MutableStateFlow(FallbackFix())

    val uiState: StateFlow<SosUiState> = combine(
        trackingController.snapshot,
        userPreferencesRepository.userPreferences,
        fallbackFixFlow
    ) { snapshot, prefs, fallback ->
        val lat = snapshot.latestLatitude ?: fallback.latitude
        val lon = snapshot.latestLongitude ?: fallback.longitude
        val altMeters = snapshot.currentAltitudeMeters ?: fallback.altitudeMeters
        val accuracy = snapshot.horizontalAccuracyMeters ?: fallback.accuracyMeters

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
            UnitFormatter.formatSosAltitude(0.0, MeasurementSystem.METRIC)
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
            altitudeText = if (hasCoords || altMeters != null) {
                altitudeUi
            } else {
                UiText.StringResource(R.string.sos_coordinates_unavailable)
            },
            accuracyBadgeText = accuracyUi,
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
            val fix = locationDataSource.getCurrentOrLastLocation()
            val lat = fix?.latitude
            val lon = fix?.longitude

            if (fix != null) {
                fallbackFixFlow.value = fallbackFixFlow.value.copy(
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    altitudeMeters = fix.gpsAltitudeMeters,
                    accuracyMeters = fix.horizontalAccuracyMeters
                )
            }

            if (lat != null && lon != null) {
                val cachedFeature = lookupNearestCachedPisteName(lat, lon)
                val geocodedIso = lookupOnlineGeocoderIso(lat, lon)
                fallbackFixFlow.value = fallbackFixFlow.value.copy(
                    nearestCachedFeatureName = cachedFeature,
                    geocodedIsoCountry = geocodedIso
                )
            }
        }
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

        runCatching {
            val root = json.parseToJsonElement(cache.geoJsonPayload).jsonObject
            val features = root["features"]?.jsonArray ?: return@withContext null
            var bestName: String? = null
            var bestDistanceMeters = 300.0

            for (element in features) {
                val obj = element.jsonObject
                val props = obj["properties"]?.jsonObject ?: continue
                val name = props["name"]?.jsonPrimitive?.content
                    ?: props["piste:name"]?.jsonPrimitive?.content
                    ?: props["ref"]?.jsonPrimitive?.content
                    ?: continue

                val coords = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: continue
                for (ptElem in coords) {
                    val pair = ptElem.jsonArray
                    if (pair.size >= 2) {
                        val fLon = pair[0].jsonPrimitive.doubleOrNull ?: continue
                        val fLat = pair[1].jsonPrimitive.doubleOrNull ?: continue
                        val dist = GeoMath.haversineDistanceMeters(latitude, longitude, fLat, fLon)
                        if (dist < bestDistanceMeters) {
                            bestDistanceMeters = dist
                            bestName = name
                        }
                    }
                }
            }
            bestName
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private suspend fun lookupOnlineGeocoderIso(
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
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

/** Locale-independent maps link (always dot decimals) for SMS / WhatsApp sharing. */
internal fun buildMapsLink(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)
