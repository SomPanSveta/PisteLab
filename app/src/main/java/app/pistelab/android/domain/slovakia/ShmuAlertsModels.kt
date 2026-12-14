package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.engine.GeoMath
import kotlinx.serialization.Serializable

/**
 * Official SHMÚ / Meteoalarm warning severity degrees (1 = Yellow, 2 = Orange, 3 = Red).
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
@Serializable
enum class ShmuAlertSeverity(val degree: Int) {
    YELLOW_1(1),
    ORANGE_2(2),
    RED_3(3)
}

/**
 * Normalized hazard category derived from SHMÚ / Meteoalarm CAP `<cap:event>` and `<title>`.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
@Serializable
enum class ShmuAlertCategory {
    WIND_MOUNTAINS,
    WIND,
    SNOW_ICE,
    SNOW_DRIFTS,
    LOW_TEMP,
    FOG,
    RAIN,
    THUNDERSTORM,
    OTHER
}

/**
 * Single active official SHMÚ district weather warning parsed from Meteoalarm Atom+CAP feed.
 * Pure Kotlin model (zero `android.*` imports).
 */
@Serializable
data class ShmuWeatherAlert(
    val id: String,
    val emmaId: String,
    val districtName: String,
    val severity: ShmuAlertSeverity,
    val category: ShmuAlertCategory,
    val eventTitle: String,
    val onsetEpochMs: Long?,
    val expiresEpochMs: Long?,
    val detailUrl: String
)

/**
 * Snapshot of active SHMÚ weather warnings fetched from Meteoalarm Atom+CAP feed.
 */
@Serializable
data class ShmuAlertsSnapshot(
    val fetchedAtEpochMs: Long,
    val alerts: List<ShmuWeatherAlert>,
    val isStale: Boolean = false
)

/**
 * Maps built-in Slovak ski resort presets and Slovak mountain coordinates to official
 * Meteoalarm / SHMÚ district `EMMA_ID` codes.
 */
object ShmuAlertDistrictMapper {

    const val SHMU_ALERTS_PORTAL_URL = "https://www.shmu.sk/sk/?page=987"

    private data class DistrictCentroid(
        val emmaId: String,
        val latitude: Double,
        val longitude: Double
    )

    /**
     * Explicit mapping of all 15 built-in Slovak ski resort preset IDs to their official
     * Meteoalarm / SHMÚ district `EMMA_ID`s.
     */
    val PRESET_EMMA_IDS: Map<String, List<String>> = mapOf(
        "sk_jasna" to listOf("SK405", "SK603"),
        "sk_tatranska_lomnica" to listOf("SK707"),
        "sk_strbske_pleso" to listOf("SK707"),
        "sk_stary_smokovec" to listOf("SK707"),
        "sk_bachledka" to listOf("SK703", "SK707"),
        "sk_rohace_spalena" to listOf("SK510"),
        "sk_donovaly" to listOf("SK601", "SK508"),
        "sk_vratna" to listOf("SK511"),
        "sk_kubinska_hola" to listOf("SK503"),
        "sk_velka_raca" to listOf("SK502"),
        "sk_malino_brdo" to listOf("SK508"),
        "sk_martinky" to listOf("SK506"),
        "sk_valcianska" to listOf("SK506"),
        "sk_orava_snow" to listOf("SK507"),
        "sk_telgart" to listOf("SK603")
    )

    private val MOUNTAIN_DISTRICT_CENTROIDS: List<DistrictCentroid> = listOf(
        DistrictCentroid("SK405", 49.0836, 19.6119), // Liptovský Mikuláš
        DistrictCentroid("SK603", 48.8063, 19.6363), // Brezno
        DistrictCentroid("SK707", 49.0596, 20.2979), // Poprad
        DistrictCentroid("SK703", 49.1357, 20.4335), // Kežmarok
        DistrictCentroid("SK510", 49.3342, 19.5561), // Tvrdošín
        DistrictCentroid("SK601", 48.7363, 19.1462), // Banská Bystrica
        DistrictCentroid("SK508", 49.0748, 19.3075), // Ružomberok
        DistrictCentroid("SK511", 49.2231, 18.7394), // Žilina
        DistrictCentroid("SK503", 49.2098, 19.3034), // Dolný Kubín
        DistrictCentroid("SK502", 49.4350, 18.7889), // Čadca
        DistrictCentroid("SK506", 49.0665, 18.9240), // Martin
        DistrictCentroid("SK507", 49.4079, 19.4803), // Námestovo
        DistrictCentroid("SK709", 49.3001, 20.6862), // Stará Ľubovňa
        DistrictCentroid("SK810", 48.9446, 20.5615), // Spišská Nová Ves
        DistrictCentroid("SK806", 48.7200, 21.0500)  // Košice-okolie (Volovské vrchy)
    )

    /**
     * Resolves official Meteoalarm/SHMÚ `EMMA_ID` district codes for a resort preset or Slovak
     * mountain GPS coordinates. Uses [presetId] mapping first, then falls back to the nearest
     * Slovak mountain district centroid when coordinates lie within the Slovak mountains.
     */
    fun resolveEmmaIds(
        presetId: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): Set<String> {
        val cleanedId = presetId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedId != null) {
            PRESET_EMMA_IDS[cleanedId]?.let { return it.toCollection(LinkedHashSet()) }
        }

        if (!SlovakResortCatalog.isInSlovakMountains(latitude, longitude)) {
            return emptySet()
        }

        val lat = latitude!!
        val lon = longitude!!
        val nearest = MOUNTAIN_DISTRICT_CENTROIDS.minByOrNull { centroid ->
            GeoMath.haversineDistanceMeters(lat, lon, centroid.latitude, centroid.longitude)
        } ?: return emptySet()

        return setOf(nearest.emmaId)
    }
}
