package app.pistelab.android.ui.slovakia

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.pistelab.android.R
import app.pistelab.android.data.remote.austria.AustriaRegionalBulletinResult
import app.pistelab.android.data.remote.czechia.HsCzAvalancheRepository
import app.pistelab.android.data.remote.czechia.HsCzRegionalBulletinResult
import app.pistelab.android.data.remote.regional.RegionalAvalancheResult
import app.pistelab.android.data.remote.regional.RegionalWeatherResult
import app.pistelab.android.data.remote.slovakia.HzsAvalancheRepository
import app.pistelab.android.data.remote.slovakia.HzsRegionalBulletinResult
import app.pistelab.android.domain.austria.AustriaStationReading
import app.pistelab.android.domain.austria.AustriaStationsSnapshot
import app.pistelab.android.domain.austria.AustriaWeatherSource
import app.pistelab.android.domain.austria.AustrianFederalState
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.czechia.ChmuStationReading
import app.pistelab.android.domain.czechia.ChmuStationsSnapshot
import app.pistelab.android.domain.czechia.CzechAvalancheRegion
import app.pistelab.android.domain.germany.GermanAvalancheCatalog
import app.pistelab.android.domain.germany.GermanAvalancheRegion
import app.pistelab.android.domain.germany.GermanyStationReading
import app.pistelab.android.domain.germany.GermanyStationsSnapshot
import app.pistelab.android.domain.germany.GermanyWeatherSource
import app.pistelab.android.domain.italy.ItalianAvalancheCatalog
import app.pistelab.android.domain.italy.ItalianAvalancheScope
import app.pistelab.android.domain.italy.ItalyStationReading
import app.pistelab.android.domain.italy.ItalyStationsSnapshot
import app.pistelab.android.domain.italy.ItalyWeatherSource
import app.pistelab.android.domain.norway.VarsomAvalancheParser
import app.pistelab.android.domain.poland.ImgwStationReading
import app.pistelab.android.domain.poland.PolandStationsSnapshot
import app.pistelab.android.domain.poland.PolishAvalancheCatalog
import app.pistelab.android.domain.poland.PolishAvalancheRegion
import app.pistelab.android.domain.croatia.CroatiaStationsSnapshot
import app.pistelab.android.domain.croatia.DhmzStationReading
import app.pistelab.android.domain.slovenia.ArsoStationReading
import app.pistelab.android.domain.slovenia.SloveniaStationsSnapshot
import app.pistelab.android.domain.slovenia.SlovenianAvalancheCatalog
import app.pistelab.android.domain.slovenia.SlovenianAvalancheRegion
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.EawsAvalancheRegion
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.slovakia.ShmuAlertCategory
import app.pistelab.android.domain.slovakia.ShmuAlertDistrictMapper
import app.pistelab.android.domain.slovakia.ShmuAlertSeverity
import app.pistelab.android.domain.slovakia.ShmuAlertsSnapshot
import app.pistelab.android.domain.slovakia.ShmuStationReading
import app.pistelab.android.domain.slovakia.ShmuStationsSnapshot
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.domain.switzerland.SwissAvalancheCatalog
import app.pistelab.android.domain.switzerland.SwissAvalancheRegion
import app.pistelab.android.domain.switzerland.SwitzerlandStationReading
import app.pistelab.android.domain.switzerland.SwitzerlandStationsSnapshot
import app.pistelab.android.domain.switzerland.SwitzerlandWeatherSource
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.TextSecondary
import java.util.Locale

@Immutable
data class SlovakLiveStatusCardUi(
    val resortName: String,
    val providerName: String?,
    val updatedAtEpochMs: Long,
    val isStale: Boolean,
    val openLiftsCount: Int,
    val totalLiftsCount: Int,
    val openPistesCount: Int,
    val totalPistesCount: Int,
    val snowDepthText: UiText?,
    val snowConditionGrade: SnowConditionGrade?,
    val snowConditionLabel: UiText?,
    val maxWaitText: UiText?,
    val attributionText: String? = null
)

@Immutable
data class ShmuStationItemUi(
    val stationId: Int,
    val stationName: String,
    val elevation: FormattedQuantity,
    val observedAtEpochMs: Long,
    val temperature: FormattedQuantity?,
    val windSpeed: FormattedQuantity?,
    val windGust: FormattedQuantity?,
    @param:StringRes val windDirectionResId: Int?,
    val isWindHoldRisk: Boolean,
    val pressure: FormattedQuantity?,
    val humidityPct: Int?,
    val snowDepth: FormattedQuantity?,
    val visibility: FormattedQuantity?,
    val newSnow24h: FormattedQuantity? = null,
    val sourceTag: String? = null
)

@Immutable
data class ShmuStationsCardUi(
    val fetchedAtEpochMs: Long,
    val isStale: Boolean,
    val stations: List<ShmuStationItemUi>,
    val title: UiText = UiText.StringResource(R.string.shmu_section_title),
    val sourceAttribution: UiText = UiText.StringResource(R.string.shmu_source_attribution)
)

@Immutable
data class HzsElevationRatingUi(
    val dangerLevel: Int,
    val bandLabel: UiText
)

@Immutable
data class HzsAvalancheCardUi(
    val regionCode: String,
    val regionLabel: UiText,
    val maxDangerLevel: Int,
    val dangerLabel: UiText,
    val ratings: List<HzsElevationRatingUi>,
    val problemLabels: List<UiText>,
    val dangerousAspects: Set<CompassAspect>,
    val tendency: AvalancheTendency,
    val tendencyLabel: UiText?,
    val tendencyComment: String?,
    val highlights: String?,
    val activityComment: String?,
    val snowpackComment: String?,
    val validUntilEpochMs: Long?,
    val isStale: Boolean,
    val sectionTitle: UiText = UiText.StringResource(R.string.hzs_section_title),
    val sourceAttribution: UiText = UiText.StringResource(R.string.hzs_source_attribution),
    val expandDetailsLabel: UiText = UiText.StringResource(R.string.hzs_expand_details),
    val openPortalLabel: UiText = UiText.StringResource(R.string.hzs_open_portal_action),
    val portalUrl: String = HzsAvalancheRepository.HZS_PORTAL_URL
)

@Immutable
data class ShmuAlertItemUi(
    val id: String,
    val districtName: String,
    val severity: ShmuAlertSeverity,
    val degreeBadge: UiText,
    val categoryLabel: UiText,
    val eventTitle: String,
    val onsetEpochMs: Long?,
    val expiresEpochMs: Long?,
    val detailUrl: String
)

@Immutable
data class ShmuWeatherAlertsCardUi(
    val fetchedAtEpochMs: Long,
    val isStale: Boolean,
    val maxSeverity: ShmuAlertSeverity,
    val alerts: List<ShmuAlertItemUi>,
    val sectionTitle: UiText = UiText.StringResource(R.string.shmu_alerts_section_title),
    val sourceAttribution: UiText = UiText.StringResource(R.string.shmu_alerts_source_attribution),
    val portalUrl: String = ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL
)

@Immutable
data class WebcamItemUi(
    val webcam: ResortWebcam,
    val elevation: FormattedQuantity,
    val previewBitmap: Bitmap? = null,
    val isLoadingPreview: Boolean = false
)

/**
 * Pure presentation mappers for the Slovakia Live Pack (TMR live status, SHMÚ stations,
 * HZS avalanche bulletin, and webcams). Zero hardcoded UI strings — strictly `UiText` + SI conversion.
 */
object SlovakiaLiveUiMappers {

    // Official European EAWS danger palette (high contrast on OLED dark & light surfaces)
    val EAWS_LEVEL_1_COLOR = Color(0xFF22C55E) // Green (Low)
    val EAWS_LEVEL_2_COLOR = Color(0xFFEAB308) // Yellow (Moderate)
    val EAWS_LEVEL_3_COLOR = Color(0xFFF97316) // Orange (Considerable)
    val EAWS_LEVEL_4_COLOR = Color(0xFFEF4444) // Red (High)
    val EAWS_LEVEL_5_COLOR = Color(0xFFB91C1C) // Deep Crimson (Very High)

    val EAWS_LEVEL_UNKNOWN_COLOR = Color(0xFF94A3B8)

    fun eawsDangerColor(level: Int): Color = when (level) {
        1 -> EAWS_LEVEL_1_COLOR
        2 -> EAWS_LEVEL_2_COLOR
        3 -> EAWS_LEVEL_3_COLOR
        4 -> EAWS_LEVEL_4_COLOR
        5 -> EAWS_LEVEL_5_COLOR
        else -> EAWS_LEVEL_UNKNOWN_COLOR
    }

    @StringRes
    fun eawsDangerLabelRes(level: Int): Int = when (level) {
        1 -> R.string.hzs_danger_level_1
        2 -> R.string.hzs_danger_level_2
        3 -> R.string.hzs_danger_level_3
        4 -> R.string.hzs_danger_level_4
        5 -> R.string.hzs_danger_level_5
        else -> R.string.hzs_danger_level_unknown
    }

    @StringRes
    fun eawsRegionLabelRes(region: EawsAvalancheRegion?): Int? = when (region) {
        EawsAvalancheRegion.SK_01 -> R.string.hzs_region_sk_01
        EawsAvalancheRegion.SK_02 -> R.string.hzs_region_sk_02
        EawsAvalancheRegion.SK_03 -> R.string.hzs_region_sk_03
        EawsAvalancheRegion.SK_04 -> R.string.hzs_region_sk_04
        EawsAvalancheRegion.SK_05 -> R.string.hzs_region_sk_05
        EawsAvalancheRegion.SK_06 -> R.string.hzs_region_sk_06
        EawsAvalancheRegion.SK_07 -> R.string.hzs_region_sk_07
        EawsAvalancheRegion.SK_08 -> R.string.hzs_region_sk_08
        null -> null
    }

    @StringRes
    fun czechAvalancheRegionLabelRes(region: CzechAvalancheRegion?): Int? = when (region) {
        CzechAvalancheRegion.CZ_04 -> R.string.hscz_region_cz_04
        CzechAvalancheRegion.CZ_06 -> R.string.hscz_region_cz_06
        CzechAvalancheRegion.CZ_07 -> R.string.hscz_region_cz_07
        null -> null
    }

    @StringRes
    fun austrianFederalStateLabelRes(state: AustrianFederalState): Int = when (state) {
        AustrianFederalState.AT_02 -> R.string.at_state_at_02
        AustrianFederalState.AT_03 -> R.string.at_state_at_03
        AustrianFederalState.AT_04 -> R.string.at_state_at_04
        AustrianFederalState.AT_05 -> R.string.at_state_at_05
        AustrianFederalState.AT_06 -> R.string.at_state_at_06
        AustrianFederalState.AT_07 -> R.string.at_state_at_07
        AustrianFederalState.AT_08 -> R.string.at_state_at_08
    }

    @StringRes
    fun snowConditionLabelRes(grade: SnowConditionGrade): Int = when (grade) {
        SnowConditionGrade.VERY_GOOD -> R.string.live_status_snow_grade_very_good
        SnowConditionGrade.GOOD -> R.string.live_status_snow_grade_good
        SnowConditionGrade.LIMITED -> R.string.live_status_snow_grade_limited
        SnowConditionGrade.UNSUITABLE -> R.string.live_status_snow_grade_unsuitable
    }

    @Composable
    fun snowConditionColor(grade: SnowConditionGrade?): Color = when (grade) {
        SnowConditionGrade.VERY_GOOD -> AlpineGreen
        SnowConditionGrade.GOOD -> GlacierCyan
        SnowConditionGrade.LIMITED -> SignalAmber
        SnowConditionGrade.UNSUITABLE -> RescueRed
        null -> TextSecondary
    }

    @StringRes
    fun avalancheProblemLabelRes(type: AvalancheProblemType): Int = when (type) {
        AvalancheProblemType.NEW_SNOW -> R.string.hzs_problem_new_snow
        AvalancheProblemType.WIND_SLAB -> R.string.hzs_problem_wind_slab
        AvalancheProblemType.PERSISTENT_WEAK_LAYERS -> R.string.hzs_problem_persistent_weak
        AvalancheProblemType.WET_SNOW -> R.string.hzs_problem_wet_snow
        AvalancheProblemType.GLIDING_SNOW -> R.string.hzs_problem_gliding_snow
        AvalancheProblemType.CORNICE -> R.string.hzs_problem_cornice
        AvalancheProblemType.FAVOURABLE_SITUATION -> R.string.hzs_problem_favourable
    }

    @StringRes
    fun tendencyLabelRes(tendency: AvalancheTendency): Int? = when (tendency) {
        AvalancheTendency.INCREASING -> R.string.hzs_tendency_increasing
        AvalancheTendency.STEADY -> R.string.hzs_tendency_steady
        AvalancheTendency.DECREASING -> R.string.hzs_tendency_decreasing
        AvalancheTendency.UNKNOWN -> null
    }

    fun formatWaitTimeUiText(
        minMinutes: Int?,
        maxMinutes: Int?,
        isPlus: Boolean
    ): UiText? {
        if (minMinutes == null && maxMinutes == null) return null
        val lo = minMinutes ?: maxMinutes ?: return null
        val hi = maxMinutes ?: lo
        return when {
            hi > lo -> UiText.StringResource(R.string.live_status_wait_range, listOf(lo, hi))
            isPlus -> UiText.StringResource(R.string.live_status_wait_single_plus, listOf(lo))
            else -> UiText.StringResource(R.string.live_status_wait_single, listOf(lo))
        }
    }

    fun formatFacilityWaitTime(facility: LiveFacilityStatus): UiText? =
        formatWaitTimeUiText(
            minMinutes = facility.waitTimeMinMinutes,
            maxMinutes = facility.waitTimeMaxMinutes,
            isPlus = facility.waitTimeIsPlus
        )

    fun mapLiveStatusSummary(
        snapshot: ResortLiveStatusSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): SlovakLiveStatusCardUi? {
        if (!snapshot.isLiveOperatorFeed && snapshot.facilities.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val snowText = when {
            snapshot.minSnowDepthMeters != null &&
                snapshot.maxSnowDepthMeters != null &&
                snapshot.maxSnowDepthMeters > snapshot.minSnowDepthMeters + 0.04f -> {
                val minUi = UnitFormatter.formatSnowDepthMeters(
                    meters = snapshot.minSnowDepthMeters.toDouble(),
                    resolvedSystem = resolvedSystem,
                    locale = locale
                ).toUiText()
                val maxUi = UnitFormatter.formatSnowDepthMeters(
                    meters = snapshot.maxSnowDepthMeters.toDouble(),
                    resolvedSystem = resolvedSystem,
                    locale = locale
                ).toUiText()
                UiText.StringResource(R.string.live_status_snow_range_format, listOf(minUi, maxUi))
            }
            snapshot.maxSnowDepthMeters != null && snapshot.maxSnowDepthMeters > 0f -> {
                UnitFormatter.formatSnowDepthMeters(
                    meters = snapshot.maxSnowDepthMeters.toDouble(),
                    resolvedSystem = resolvedSystem,
                    locale = locale
                ).toUiText()
            }
            else -> null
        }

        val waitText = snapshot.maxWaitTimeMinutes?.let { maxMin ->
            if (maxMin == 0) {
                UiText.StringResource(R.string.sk_live_status_no_queue)
            } else {
                UiText.StringResource(R.string.live_status_wait_single, listOf(maxMin))
            }
        }

        return SlovakLiveStatusCardUi(
            resortName = snapshot.resortName,
            providerName = snapshot.providerName,
            updatedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStaleFromCache,
            openLiftsCount = snapshot.openLiftsCount,
            totalLiftsCount = snapshot.totalLiftsCount,
            openPistesCount = snapshot.openPistesCount,
            totalPistesCount = snapshot.totalPistesCount,
            snowDepthText = snowText,
            snowConditionGrade = snapshot.bestSnowConditionGrade,
            snowConditionLabel = snapshot.bestSnowConditionGrade?.let {
                UiText.StringResource(snowConditionLabelRes(it))
            },
            maxWaitText = waitText,
            attributionText = snapshot.attributionText
        )
    }

    fun mapShmuStations(
        snapshot: ShmuStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: ShmuStationReading ->
            ShmuStationItemUi(
                stationId = r.stationId,
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.humidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = r.visibilityMeters?.takeIf { it > 0f }?.let {
                    UnitFormatter.formatVisibility(it.toDouble(), measurementSystem, locale)
                }
            )
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items
        )
    }

    fun mapChmuStations(
        snapshot: ChmuStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: ChmuStationReading ->
            ShmuStationItemUi(
                stationId = r.stationWsi.hashCode(),
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.humidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = null
            )
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.chmu_section_title),
            sourceAttribution = UiText.StringResource(R.string.chmu_source_attribution)
        )
    }

    fun mapAustriaStations(
        snapshot: AustriaStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: AustriaStationReading ->
            ShmuStationItemUi(
                stationId = r.stationId.hashCode(),
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.humidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = null,
                newSnow24h = r.newSnow24hMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowfall(it.toDouble() * 100.0, resolvedSystem, locale)
                },
                sourceTag = when (r.source) {
                    AustriaWeatherSource.GEOSPHERE_TAWES -> "GeoSphere"
                    AustriaWeatherSource.LWD_TIROL -> "LWD"
                }
            )
        }

        val hasGeoSphere = snapshot.readings.any { it.source == AustriaWeatherSource.GEOSPHERE_TAWES }
        val hasLwd = snapshot.readings.any { it.source == AustriaWeatherSource.LWD_TIROL }
        val attributionRes = when {
            hasGeoSphere && hasLwd -> R.string.at_stations_source_attribution_combined
            hasLwd -> R.string.at_stations_source_attribution_lwd
            else -> R.string.at_stations_source_attribution_geosphere
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.at_stations_section_title),
            sourceAttribution = UiText.StringResource(attributionRes)
        )
    }

    fun mapGermanyStations(
        snapshot: GermanyStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: GermanyStationReading ->
            ShmuStationItemUi(
                stationId = r.stationId.hashCode(),
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.humidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = r.visibilityKm?.takeIf { it > 0f }?.let {
                    UnitFormatter.formatVisibility(it.toDouble() * 1_000.0, measurementSystem, locale)
                },
                newSnow24h = r.newSnow24hMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowfall(it.toDouble() * 100.0, resolvedSystem, locale)
                },
                sourceTag = when (r.source) {
                    GermanyWeatherSource.LWD_BAYERN -> "LWD Bayern"
                    GermanyWeatherSource.DWD_OPEN_DATA -> "DWD"
                }
            )
        }

        val hasLwd = snapshot.readings.any { it.source == GermanyWeatherSource.LWD_BAYERN }
        val hasDwd = snapshot.readings.any { it.source == GermanyWeatherSource.DWD_OPEN_DATA }
        val attributionRes = when {
            hasLwd && hasDwd -> R.string.de_stations_source_attribution_combined
            hasLwd -> R.string.de_stations_source_attribution_lwd
            else -> R.string.de_stations_source_attribution_dwd
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.de_stations_section_title),
            sourceAttribution = UiText.StringResource(attributionRes)
        )
    }

    fun mapSwitzerlandStations(
        snapshot: SwitzerlandStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: SwitzerlandStationReading ->
            ShmuStationItemUi(
                stationId = r.stationId.hashCode(),
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.relativeHumidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = null,
                newSnow24h = r.newSnow24hMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowfall(it.toDouble() * 100.0, resolvedSystem, locale)
                },
                sourceTag = when (r.source) {
                    SwitzerlandWeatherSource.SLF_IMIS -> "SLF IMIS"
                    SwitzerlandWeatherSource.METEOSWISS -> "MeteoSwiss"
                }
            )
        }

        val hasSlf = snapshot.readings.any { it.source == SwitzerlandWeatherSource.SLF_IMIS }
        val hasMeteoSwiss = snapshot.readings.any { it.source == SwitzerlandWeatherSource.METEOSWISS }
        val attributionRes = when {
            hasSlf && hasMeteoSwiss -> R.string.ch_stations_source_attribution_combined
            hasSlf -> R.string.ch_stations_source_attribution_slf
            else -> R.string.ch_stations_source_attribution_meteoswiss
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.ch_stations_section_title),
            sourceAttribution = UiText.StringResource(attributionRes)
        )
    }

    fun mapItalyStations(
        snapshot: ItalyStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.readings.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.readings.map { r: ItalyStationReading ->
            ShmuStationItemUi(
                stationId = r.stationId.hashCode(),
                stationName = r.stationName,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMps?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDeg?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.relativeHumidityPct,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = null,
                newSnow24h = r.newSnow24hMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowfall(it.toDouble() * 100.0, resolvedSystem, locale)
                },
                sourceTag = when (r.source) {
                    ItalyWeatherSource.ODH_SOUTH_TYROL -> "ODH / SIAG"
                    ItalyWeatherSource.METEO_TRENTINO -> "MeteoTrentino"
                    ItalyWeatherSource.VDA_CENTRO_FUNZIONALE -> "CF VdA"
                    ItalyWeatherSource.ARPA_LOMBARDIA -> "ARPA Lombardia"
                    ItalyWeatherSource.ARPA_PIEMONTE -> "ARPA Piemonte"
                }
            )
        }

        val sources = snapshot.readings.map { it.source }.toSet()
        val attributionRes = when {
            sources.all {
                it == ItalyWeatherSource.ODH_SOUTH_TYROL || it == ItalyWeatherSource.METEO_TRENTINO
            } -> R.string.it_weather_source_attribution_dolomites
            sources.all { it == ItalyWeatherSource.ARPA_LOMBARDIA } ->
                R.string.it_weather_source_attribution_lombardy
            sources.all { it == ItalyWeatherSource.VDA_CENTRO_FUNZIONALE } ->
                R.string.it_weather_source_attribution_vda
            sources.all { it == ItalyWeatherSource.ARPA_PIEMONTE } ->
                R.string.it_weather_source_attribution_piedmont
            else -> R.string.it_weather_source_attribution
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.it_weather_section_title),
            sourceAttribution = UiText.StringResource(attributionRes)
        )
    }

    fun mapPolandStations(
        snapshot: PolandStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.stations.isEmpty()) return null

        val items = snapshot.stations.map { r: ImgwStationReading ->
            ShmuStationItemUi(
                stationId = r.station.id.hashCode(),
                stationName = r.station.name,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.station.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureCelsius?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMs?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMs?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDegrees?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.relativeHumidityPercent,
                snowDepth = null,
                visibility = null,
                newSnow24h = null,
                sourceTag = "IMGW-PIB"
            )
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.pl_weather_section_title),
            sourceAttribution = UiText.StringResource(R.string.pl_weather_source_attribution)
        )
    }

    fun mapSloveniaStations(
        snapshot: SloveniaStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.stations.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.stations.map { r: ArsoStationReading ->
            ShmuStationItemUi(
                stationId = r.station.id.hashCode(),
                stationName = r.station.name,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.station.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs,
                temperature = r.temperatureCelsius?.let {
                    UnitFormatter.formatTemperature(it, measurementSystem, locale)
                },
                windSpeed = r.windSpeedMs?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windGust = r.windGustMs?.let {
                    UnitFormatter.formatLiveSpeed(it, measurementSystem, locale)
                },
                windDirectionResId = r.windDirectionDegrees?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it, locale) },
                humidityPct = r.relativeHumidityPercent,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005f }?.let {
                    UnitFormatter.formatSnowDepthMeters(it.toDouble(), resolvedSystem, locale)
                },
                visibility = null,
                newSnow24h = null,
                sourceTag = "ARSO"
            )
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.si_weather_section_title),
            sourceAttribution = UiText.StringResource(R.string.si_weather_source_attribution)
        )
    }

    fun mapCroatiaStations(
        snapshot: CroatiaStationsSnapshot,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? {
        if (snapshot.stations.isEmpty()) return null
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val items = snapshot.stations.map { r: DhmzStationReading ->
            ShmuStationItemUi(
                stationId = r.station.id.hashCode(),
                stationName = r.station.name,
                elevation = UnitFormatter.formatAltitude(
                    meters = r.station.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                observedAtEpochMs = r.observedAtEpochMs ?: snapshot.fetchedAtEpochMs,
                temperature = r.temperatureC?.let {
                    UnitFormatter.formatTemperature(it.toFloat(), measurementSystem, locale)
                },
                windSpeed = r.windSpeedMs?.let {
                    UnitFormatter.formatLiveSpeed(it.toFloat(), measurementSystem, locale)
                },
                windGust = null,
                windDirectionResId = r.windDirectionDeg?.toFloat()?.let(UnitFormatter::compassDirectionResId),
                isWindHoldRisk = r.isWindHoldRisk,
                pressure = r.pressureHpa?.let { UnitFormatter.formatPressureHpa(it.toFloat(), locale) },
                humidityPct = r.humidityPercent,
                snowDepth = r.snowDepthMeters?.takeIf { it >= 0.005 }?.let {
                    UnitFormatter.formatSnowDepthMeters(it, resolvedSystem, locale)
                },
                visibility = null,
                newSnow24h = r.newSnow24hMeters?.takeIf { it >= 0.005 }?.let {
                    UnitFormatter.formatSnowDepthMeters(it, resolvedSystem, locale)
                },
                sourceTag = "DHMZ"
            )
        }

        return ShmuStationsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            stations = items,
            title = UiText.StringResource(R.string.hr_weather_section_title),
            sourceAttribution = UiText.StringResource(R.string.hr_weather_source_attribution)
        )
    }

    fun mapRegionalStations(
        result: RegionalWeatherResult,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): ShmuStationsCardUi? = when (result) {
        is RegionalWeatherResult.Slovakia -> mapShmuStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Czechia -> mapChmuStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Austria -> mapAustriaStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Germany -> mapGermanyStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Switzerland -> mapSwitzerlandStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Italy -> mapItalyStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Poland -> mapPolandStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Slovenia -> mapSloveniaStations(result.snapshot, measurementSystem, locale)
        is RegionalWeatherResult.Croatia -> mapCroatiaStations(result.snapshot, measurementSystem, locale)
    }

    fun mapHzsBulletin(
        result: HzsRegionalBulletinResult,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val b = result.bulletin
        val regionLabel = eawsRegionLabelRes(b.region)?.let { UiText.StringResource(it) }
            ?: UiText.DynamicString(b.regionCode)

        val ratingUis = b.ratings.map { rating: AvalancheElevationRating ->
            val bandLabel = when (rating.bandKind) {
                ElevationBandKind.ALL -> UiText.StringResource(R.string.hzs_elevation_all)
                ElevationBandKind.ABOVE_TREELINE -> UiText.StringResource(R.string.hzs_elevation_above_treeline)
                ElevationBandKind.BELOW_TREELINE -> UiText.StringResource(R.string.hzs_elevation_below_treeline)
                ElevationBandKind.ABOVE_METERS -> {
                    val alt = UnitFormatter.formatAltitude(
                        meters = (rating.thresholdMeters ?: 0).toDouble(),
                        preference = measurementSystem,
                        locale = locale
                    ).toUiText()
                    UiText.StringResource(R.string.hzs_elevation_above_alt, listOf(alt))
                }
                ElevationBandKind.BELOW_METERS -> {
                    val alt = UnitFormatter.formatAltitude(
                        meters = (rating.thresholdMeters ?: 0).toDouble(),
                        preference = measurementSystem,
                        locale = locale
                    ).toUiText()
                    UiText.StringResource(R.string.hzs_elevation_below_alt, listOf(alt))
                }
            }
            HzsElevationRatingUi(
                dangerLevel = rating.dangerLevel,
                bandLabel = bandLabel
            )
        }

        val problemUis = b.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = b.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = b.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(b.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = b.allDangerousAspects,
            tendency = b.tendency,
            tendencyLabel = tendencyLabelRes(b.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = b.tendencyComment,
            highlights = b.highlights,
            activityComment = b.activityComment,
            snowpackComment = b.snowpackComment,
            validUntilEpochMs = b.validUntilEpochMs,
            isStale = result.isStale
        )
    }

    fun mapHsCzBulletin(
        result: HsCzRegionalBulletinResult,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi = mapHsCzBulletin(
        bulletin = result.bulletin,
        measurementSystem = measurementSystem,
        isStale = result.isStale,
        locale = locale
    )

    fun mapHsCzBulletin(
        bulletin: RegionalAvalancheBulletin,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val czRegion = CzechAvalancheRegion.fromCode(bulletin.regionCode)
        val regionLabel = czechAvalancheRegionLabelRes(czRegion)?.let { UiText.StringResource(it) }
            ?: UiText.DynamicString(bulletin.regionCode)

        val ratingUis = bulletin.ratings.map { rating: AvalancheElevationRating ->
            val bandLabel = when (rating.bandKind) {
                ElevationBandKind.ALL -> UiText.StringResource(R.string.hzs_elevation_all)
                ElevationBandKind.ABOVE_TREELINE -> UiText.StringResource(R.string.hzs_elevation_above_treeline)
                ElevationBandKind.BELOW_TREELINE -> UiText.StringResource(R.string.hzs_elevation_below_treeline)
                ElevationBandKind.ABOVE_METERS -> {
                    val alt = UnitFormatter.formatAltitude(
                        meters = (rating.thresholdMeters ?: 0).toDouble(),
                        preference = measurementSystem,
                        locale = locale
                    ).toUiText()
                    UiText.StringResource(R.string.hzs_elevation_above_alt, listOf(alt))
                }
                ElevationBandKind.BELOW_METERS -> {
                    val alt = UnitFormatter.formatAltitude(
                        meters = (rating.thresholdMeters ?: 0).toDouble(),
                        preference = measurementSystem,
                        locale = locale
                    ).toUiText()
                    UiText.StringResource(R.string.hzs_elevation_below_alt, listOf(alt))
                }
            }
            HzsElevationRatingUi(
                dangerLevel = rating.dangerLevel,
                bandLabel = bandLabel
            )
        }

        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.hscz_section_title),
            sourceAttribution = UiText.StringResource(R.string.hscz_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.hscz_expand_details),
            openPortalLabel = UiText.StringResource(R.string.hscz_open_portal_action),
            portalUrl = HsCzAvalancheRepository.HS_CZ_PORTAL_URL
        )
    }

    fun mapAustriaAvalancheBulletin(
        result: AustriaRegionalBulletinResult,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi = mapAustriaAvalancheBulletin(
        bulletin = result.bulletin,
        state = result.state,
        measurementSystem = measurementSystem,
        isStale = result.isStale,
        locale = locale
    )

    fun mapAustriaAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        state: AustrianFederalState,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val stateUi = UiText.StringResource(austrianFederalStateLabelRes(state))
        val regionLabel = if (!bulletin.regionName.isNullOrBlank()) {
            UiText.StringResource(
                R.string.at_avalanche_region_with_state_format,
                listOf(bulletin.regionName, stateUi)
            )
        } else {
            stateUi
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.at_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.at_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.at_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.at_avalanche_open_portal_action),
            portalUrl = state.portalUrl
        )
    }

    fun mapGermanyAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        region: GermanAvalancheRegion?,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val resolvedRegion = region ?: GermanAvalancheCatalog.findByCode(bulletin.regionCode)
        val regionLabel = when {
            !bulletin.regionName.isNullOrBlank() -> UiText.DynamicString(bulletin.regionName)
            resolvedRegion != null -> UiText.DynamicString(
                if (locale.language.equals("de", ignoreCase = true)) {
                    resolvedRegion.nameDe
                } else {
                    resolvedRegion.nameEn
                }
            )
            else -> UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.de_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.de_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.de_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.de_avalanche_open_portal_action),
            portalUrl = GermanAvalancheCatalog.PORTAL_URL
        )
    }

    fun mapSwitzerlandAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        region: SwissAvalancheRegion?,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val resolvedRegion = region ?: SwissAvalancheCatalog.findByCode(bulletin.regionCode)
        val regionLabel = when {
            !bulletin.regionName.isNullOrBlank() -> UiText.DynamicString(bulletin.regionName)
            resolvedRegion != null -> UiText.DynamicString(
                if (locale.language.equals("de", ignoreCase = true)) {
                    resolvedRegion.nameDe
                } else {
                    resolvedRegion.nameEn
                }
            )
            else -> UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.ch_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.ch_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.ch_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.ch_avalanche_open_portal_action),
            portalUrl = SwissAvalancheCatalog.PORTAL_URL
        )
    }

    fun mapItalyAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        scope: ItalianAvalancheScope?,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val resolvedScope = scope ?: ItalianAvalancheCatalog.fromRegionCode(bulletin.regionCode)
        val regionLabel = when {
            !bulletin.regionName.isNullOrBlank() -> UiText.DynamicString(bulletin.regionName)
            else -> ItalianAvalancheCatalog.fallbackRegionName(bulletin.regionCode)
                ?.let { UiText.DynamicString(it) }
                ?: resolvedScope?.let { UiText.DynamicString(it.providerName) }
                ?: UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.it_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.it_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.it_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.it_avalanche_open_portal_action),
            portalUrl = resolvedScope?.portalUrl ?: ItalianAvalancheScope.IT_32_BZ.portalUrl
        )
    }

    fun mapPolandAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        region: PolishAvalancheRegion?,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val resolvedRegion = region ?: PolishAvalancheCatalog.fromCode(bulletin.regionCode)
        val regionLabel = when {
            resolvedRegion != null -> UiText.DynamicString(resolvedRegion.displayName)
            !bulletin.regionName.isNullOrBlank() -> UiText.DynamicString(bulletin.regionName)
            else -> UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        val attributionRes = when {
            resolvedRegion == null -> R.string.pl_avalanche_source_attribution
            resolvedRegion.isTopr -> R.string.pl_avalanche_source_attribution_topr
            else -> R.string.pl_avalanche_source_attribution_gopr
        }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.pl_avalanche_section_title),
            sourceAttribution = UiText.StringResource(attributionRes),
            expandDetailsLabel = UiText.StringResource(R.string.pl_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.pl_avalanche_open_portal_action),
            portalUrl = resolvedRegion?.portalUrl ?: PolishAvalancheRegion.TATRY.portalUrl
        )
    }

    fun mapSloveniaAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        region: SlovenianAvalancheRegion?,
        measurementSystem: MeasurementSystem,
        isStale: Boolean,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val resolvedRegion = region ?: SlovenianAvalancheCatalog.fromCode(bulletin.regionCode)
        val useSlovenianName = locale.language.equals("sl", ignoreCase = true)
        val regionLabel = when {
            resolvedRegion != null -> UiText.DynamicString(
                if (useSlovenianName) resolvedRegion.slovenianName else resolvedRegion.displayName
            )
            !bulletin.regionName.isNullOrBlank() -> UiText.DynamicString(bulletin.regionName)
            else -> UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.si_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.si_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.si_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.si_avalanche_open_portal_action),
            portalUrl = "https://vreme.arso.gov.si/napoved/plazovi"
        )
    }

    fun mapRegionalAvalanche(
        result: RegionalAvalancheResult,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi? = when (result.country) {
        ResortCountry.SK -> mapHzsBulletin(
            result = HzsRegionalBulletinResult(
                bulletin = result.bulletin,
                fetchedAtEpochMs = result.bulletin.reportedAtEpochMs ?: 0L,
                isStale = result.isStale
            ),
            measurementSystem = measurementSystem,
            locale = locale
        )
        ResortCountry.CZ -> mapHsCzBulletin(
            bulletin = result.bulletin,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.AT -> {
            val state = result.austrianState
                ?: AustrianFederalState.fromRegionCode(result.bulletin.regionCode)
            state?.let {
                mapAustriaAvalancheBulletin(
                    bulletin = result.bulletin,
                    state = it,
                    measurementSystem = measurementSystem,
                    isStale = result.isStale,
                    locale = locale
                )
            }
        }
        ResortCountry.DE -> mapGermanyAvalancheBulletin(
            bulletin = result.bulletin,
            region = result.germanRegion,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.CH -> mapSwitzerlandAvalancheBulletin(
            bulletin = result.bulletin,
            region = result.swissRegion,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.IT -> mapItalyAvalancheBulletin(
            bulletin = result.bulletin,
            scope = result.italianScope,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.PL -> mapPolandAvalancheBulletin(
            bulletin = result.bulletin,
            region = result.polishRegion,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.SI -> mapSloveniaAvalancheBulletin(
            bulletin = result.bulletin,
            region = result.slovenianRegion,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.HR -> null
        ResortCountry.FR -> null
        ResortCountry.NO -> mapNorwayAvalancheBulletin(
            bulletin = result.bulletin,
            measurementSystem = measurementSystem,
            isStale = result.isStale,
            locale = locale
        )
        ResortCountry.SE -> null
        ResortCountry.ES -> null
        ResortCountry.JP -> null
    }

    fun mapNorwayAvalancheBulletin(
        bulletin: RegionalAvalancheBulletin,
        measurementSystem: MeasurementSystem,
        isStale: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): HzsAvalancheCardUi {
        val regionLabel = if (!bulletin.regionName.isNullOrBlank()) {
            UiText.DynamicString(bulletin.regionName)
        } else {
            UiText.DynamicString(bulletin.regionCode)
        }

        val ratingUis = mapElevationRatings(
            ratings = bulletin.ratings,
            measurementSystem = measurementSystem,
            locale = locale
        )
        val problemUis = bulletin.problems
            .map { it.type }
            .distinct()
            .map { UiText.StringResource(avalancheProblemLabelRes(it)) }

        return HzsAvalancheCardUi(
            regionCode = bulletin.regionCode,
            regionLabel = regionLabel,
            maxDangerLevel = bulletin.maxDangerLevel,
            dangerLabel = UiText.StringResource(eawsDangerLabelRes(bulletin.maxDangerLevel)),
            ratings = ratingUis,
            problemLabels = problemUis,
            dangerousAspects = bulletin.allDangerousAspects,
            tendency = bulletin.tendency,
            tendencyLabel = tendencyLabelRes(bulletin.tendency)?.let { UiText.StringResource(it) },
            tendencyComment = bulletin.tendencyComment,
            highlights = bulletin.highlights,
            activityComment = bulletin.activityComment,
            snowpackComment = bulletin.snowpackComment,
            validUntilEpochMs = bulletin.validUntilEpochMs,
            isStale = isStale,
            sectionTitle = UiText.StringResource(R.string.no_avalanche_section_title),
            sourceAttribution = UiText.StringResource(R.string.no_avalanche_source_attribution),
            expandDetailsLabel = UiText.StringResource(R.string.no_avalanche_expand_details),
            openPortalLabel = UiText.StringResource(R.string.no_avalanche_open_portal_action),
            portalUrl = VarsomAvalancheParser.VARSOM_PORTAL_URL
        )
    }

    private fun mapElevationRatings(
        ratings: List<AvalancheElevationRating>,
        measurementSystem: MeasurementSystem,
        locale: Locale
    ): List<HzsElevationRatingUi> = ratings.map { rating ->
        val bandLabel = when (rating.bandKind) {
            ElevationBandKind.ALL -> UiText.StringResource(R.string.hzs_elevation_all)
            ElevationBandKind.ABOVE_TREELINE -> UiText.StringResource(R.string.hzs_elevation_above_treeline)
            ElevationBandKind.BELOW_TREELINE -> UiText.StringResource(R.string.hzs_elevation_below_treeline)
            ElevationBandKind.ABOVE_METERS -> {
                val alt = UnitFormatter.formatAltitude(
                    meters = (rating.thresholdMeters ?: 0).toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ).toUiText()
                UiText.StringResource(R.string.hzs_elevation_above_alt, listOf(alt))
            }
            ElevationBandKind.BELOW_METERS -> {
                val alt = UnitFormatter.formatAltitude(
                    meters = (rating.thresholdMeters ?: 0).toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ).toUiText()
                UiText.StringResource(R.string.hzs_elevation_below_alt, listOf(alt))
            }
        }
        HzsElevationRatingUi(
            dangerLevel = rating.dangerLevel,
            bandLabel = bandLabel
        )
    }

    fun resolveWebcamAttribution(webcams: List<ResortWebcam>): UiText? {
        if (webcams.isEmpty()) return null
        val providers = AustrianStationsAndWebcams.detectWebcamProviders(webcams)
        val hasHolidayinfo = WebcamSourceProvider.HOLIDAYINFO in providers
        val hasChmu = WebcamSourceProvider.CHMU in providers
        val hasFotoWebcam = WebcamSourceProvider.FOTO_WEBCAM_EU in providers
        val hasFeratel = WebcamSourceProvider.FERATEL in providers
        val hasPanomax = WebcamSourceProvider.PANOMAX in providers
        val hasRoundshot = WebcamSourceProvider.ROUNDSHOT in providers
        return when {
            hasHolidayinfo && hasChmu -> UiText.StringResource(R.string.webcams_attribution_holidayinfo_chmu)
            hasHolidayinfo -> UiText.StringResource(R.string.webcams_attribution_holidayinfo)
            hasChmu -> UiText.StringResource(R.string.webcams_attribution_chmu)
            hasFotoWebcam && hasFeratel -> UiText.StringResource(R.string.webcams_attribution_foto_webcam_feratel)
            hasFotoWebcam && hasPanomax -> UiText.StringResource(R.string.webcams_attribution_foto_webcam_panomax)
            hasFotoWebcam && hasRoundshot -> UiText.StringResource(R.string.webcams_attribution_foto_webcam_roundshot)
            hasFotoWebcam -> UiText.StringResource(R.string.webcams_attribution_foto_webcam_eu)
            hasRoundshot && hasFeratel -> UiText.StringResource(R.string.webcams_attribution_roundshot_feratel)
            hasRoundshot && hasPanomax -> UiText.StringResource(R.string.webcams_attribution_roundshot_panomax)
            hasRoundshot -> UiText.StringResource(R.string.webcams_attribution_roundshot)
            hasFeratel && hasPanomax -> UiText.StringResource(R.string.webcams_attribution_feratel_panomax)
            hasFeratel -> UiText.StringResource(R.string.webcams_attribution_feratel)
            hasPanomax -> UiText.StringResource(R.string.webcams_attribution_panomax)
            else -> null
        }
    }

    fun shmuAlertSeverityColor(severity: ShmuAlertSeverity): Color = when (severity) {
        ShmuAlertSeverity.YELLOW_1 -> Color(0xFFEAB308)
        ShmuAlertSeverity.ORANGE_2 -> Color(0xFFF97316)
        ShmuAlertSeverity.RED_3 -> Color(0xFFEF4444)
    }

    @StringRes
    fun shmuAlertDegreeLabelRes(severity: ShmuAlertSeverity): Int = when (severity) {
        ShmuAlertSeverity.YELLOW_1 -> R.string.shmu_alert_degree_1
        ShmuAlertSeverity.ORANGE_2 -> R.string.shmu_alert_degree_2
        ShmuAlertSeverity.RED_3 -> R.string.shmu_alert_degree_3
    }

    @StringRes
    fun shmuAlertCategoryLabelRes(category: ShmuAlertCategory): Int = when (category) {
        ShmuAlertCategory.WIND_MOUNTAINS -> R.string.shmu_alert_category_wind_mountains
        ShmuAlertCategory.WIND -> R.string.shmu_alert_category_wind
        ShmuAlertCategory.SNOW_ICE -> R.string.shmu_alert_category_snow_ice
        ShmuAlertCategory.SNOW_DRIFTS -> R.string.shmu_alert_category_snow_drifts
        ShmuAlertCategory.LOW_TEMP -> R.string.shmu_alert_category_low_temp
        ShmuAlertCategory.FOG -> R.string.shmu_alert_category_fog
        ShmuAlertCategory.RAIN -> R.string.shmu_alert_category_rain
        ShmuAlertCategory.THUNDERSTORM -> R.string.shmu_alert_category_thunderstorm
        ShmuAlertCategory.OTHER -> R.string.shmu_alert_category_other
    }

    fun mapShmuAlerts(snapshot: ShmuAlertsSnapshot): ShmuWeatherAlertsCardUi? {
        if (snapshot.alerts.isEmpty()) return null
        val sortedAlerts = snapshot.alerts.sortedByDescending { it.severity.degree }
        val maxSeverity = sortedAlerts.first().severity
        val items = sortedAlerts.map { alert ->
            ShmuAlertItemUi(
                id = alert.id,
                districtName = alert.districtName,
                severity = alert.severity,
                degreeBadge = UiText.StringResource(shmuAlertDegreeLabelRes(alert.severity)),
                categoryLabel = UiText.StringResource(shmuAlertCategoryLabelRes(alert.category)),
                eventTitle = alert.eventTitle,
                onsetEpochMs = alert.onsetEpochMs,
                expiresEpochMs = alert.expiresEpochMs,
                detailUrl = alert.detailUrl.ifBlank { ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL }
            )
        }
        return ShmuWeatherAlertsCardUi(
            fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
            isStale = snapshot.isStale,
            maxSeverity = maxSeverity,
            alerts = items,
            portalUrl = ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL
        )
    }

    fun mapShmuCompactAlertBadge(snapshot: ShmuAlertsSnapshot): Pair<ShmuAlertSeverity, UiText>? {
        val top = snapshot.alerts.maxByOrNull { it.severity.degree } ?: return null
        val categoryUi = UiText.StringResource(shmuAlertCategoryLabelRes(top.category))
        val text = UiText.StringResource(
            R.string.shmu_alert_compact_badge_format,
            listOf(top.severity.degree, categoryUi)
        )
        return top.severity to text
    }

    fun mapWebcams(
        webcams: List<ResortWebcam>,
        bitmapsById: Map<String, Bitmap?>,
        isLoading: Boolean,
        measurementSystem: MeasurementSystem,
        locale: Locale = Locale.getDefault()
    ): List<WebcamItemUi> {
        return webcams.map { cam ->
            WebcamItemUi(
                webcam = cam,
                elevation = UnitFormatter.formatAltitude(
                    meters = cam.elevationMeters.toDouble(),
                    preference = measurementSystem,
                    locale = locale
                ),
                previewBitmap = bitmapsById[cam.id],
                isLoadingPreview = isLoading && bitmapsById[cam.id] == null
            )
        }
    }
}
