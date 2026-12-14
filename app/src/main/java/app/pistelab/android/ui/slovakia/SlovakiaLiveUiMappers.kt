package app.pistelab.android.ui.slovakia

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.pistelab.android.R
import app.pistelab.android.data.remote.czechia.HsCzAvalancheRepository
import app.pistelab.android.data.remote.czechia.HsCzRegionalBulletinResult
import app.pistelab.android.data.remote.slovakia.HzsAvalancheRepository
import app.pistelab.android.data.remote.slovakia.HzsRegionalBulletinResult
import app.pistelab.android.domain.czechia.ChmuStationReading
import app.pistelab.android.domain.czechia.ChmuStationsSnapshot
import app.pistelab.android.domain.czechia.CzechAvalancheRegion
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.EawsAvalancheRegion
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.slovakia.ShmuStationReading
import app.pistelab.android.domain.slovakia.ShmuStationsSnapshot
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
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
    val visibility: FormattedQuantity?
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

    fun resolveWebcamAttribution(webcams: List<ResortWebcam>): UiText? {
        if (webcams.isEmpty()) return null
        val hasHolidayinfo = CzechStationsAndWebcams.hasHolidayinfoWebcams(webcams)
        val hasChmu = CzechStationsAndWebcams.hasChmuWebcams(webcams)
        return when {
            hasHolidayinfo && hasChmu -> UiText.StringResource(R.string.webcams_attribution_holidayinfo_chmu)
            hasHolidayinfo -> UiText.StringResource(R.string.webcams_attribution_holidayinfo)
            hasChmu -> UiText.StringResource(R.string.webcams_attribution_chmu)
            else -> null
        }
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
