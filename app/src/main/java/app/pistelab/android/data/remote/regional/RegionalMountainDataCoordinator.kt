package app.pistelab.android.data.remote.regional

import app.pistelab.android.data.remote.austria.AustriaAvalancheRepository
import app.pistelab.android.data.remote.austria.AustriaWeatherRepository
import app.pistelab.android.data.remote.croatia.CroatiaWeatherRepository
import app.pistelab.android.data.remote.czechia.ChmuWeatherRepository
import app.pistelab.android.data.remote.czechia.HsCzAvalancheRepository
import app.pistelab.android.data.remote.germany.GermanyAvalancheRepository
import app.pistelab.android.data.remote.germany.GermanyWeatherRepository
import app.pistelab.android.data.remote.italy.ItalyAvalancheRepository
import app.pistelab.android.data.remote.italy.ItalyWeatherRepository
import app.pistelab.android.data.remote.poland.PolandAvalancheRepository
import app.pistelab.android.data.remote.poland.PolandWeatherRepository
import app.pistelab.android.data.remote.slovakia.HzsAvalancheRepository
import app.pistelab.android.data.remote.slovakia.ShmuAlertsRepository
import app.pistelab.android.data.remote.slovakia.ShmuWeatherRepository
import app.pistelab.android.data.remote.slovenia.SloveniaAvalancheRepository
import app.pistelab.android.data.remote.slovenia.SloveniaWeatherRepository
import app.pistelab.android.data.remote.switzerland.SwitzerlandAvalancheRepository
import app.pistelab.android.data.remote.switzerland.SwitzerlandWeatherRepository
import app.pistelab.android.domain.austria.AustriaStationsSnapshot
import app.pistelab.android.domain.austria.AustrianAvalancheCatalog
import app.pistelab.android.domain.austria.AustrianFederalState
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.croatia.CroatiaStationsSnapshot
import app.pistelab.android.domain.czechia.ChmuStationsSnapshot
import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.germany.GermanAvalancheCatalog
import app.pistelab.android.domain.germany.GermanAvalancheRegion
import app.pistelab.android.domain.germany.GermanStationsAndWebcams
import app.pistelab.android.domain.germany.GermanyStationsSnapshot
import app.pistelab.android.domain.italy.ItalianAvalancheCatalog
import app.pistelab.android.domain.italy.ItalianAvalancheScope
import app.pistelab.android.domain.italy.ItalianStationsAndWebcams
import app.pistelab.android.domain.italy.ItalyStationsSnapshot
import app.pistelab.android.domain.poland.PolandStationsSnapshot
import app.pistelab.android.domain.poland.PolishAvalancheCatalog
import app.pistelab.android.domain.poland.PolishAvalancheRegion
import app.pistelab.android.domain.regional.RegionalSkiResortPreset
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovakia.ShmuAlertsSnapshot
import app.pistelab.android.domain.slovakia.ShmuStationsSnapshot
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovenia.SloveniaStationsSnapshot
import app.pistelab.android.domain.slovenia.SlovenianAvalancheCatalog
import app.pistelab.android.domain.slovenia.SlovenianAvalancheRegion
import app.pistelab.android.domain.switzerland.SwissAvalancheCatalog
import app.pistelab.android.domain.switzerland.SwissAvalancheRegion
import app.pistelab.android.domain.switzerland.SwissStationsAndWebcams
import app.pistelab.android.domain.switzerland.SwitzerlandStationsSnapshot
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Country-tagged real-time official mountain weather station snapshot across Slovakia (SHMÚ),
 * Czechia (ČHMÚ), and Austria (GeoSphere Austria TAWES + LWD Tirol).
 */
sealed interface RegionalWeatherResult {
    val country: ResortCountry
    val isStale: Boolean

    data class Slovakia(val snapshot: ShmuStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.SK
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Czechia(val snapshot: ChmuStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.CZ
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Austria(val snapshot: AustriaStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.AT
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Germany(val snapshot: GermanyStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.DE
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Switzerland(val snapshot: SwitzerlandStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.CH
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Italy(val snapshot: ItalyStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.IT
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Poland(val snapshot: PolandStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.PL
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Slovenia(val snapshot: SloveniaStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.SI
        override val isStale: Boolean get() = snapshot.isStale
    }

    data class Croatia(val snapshot: CroatiaStationsSnapshot) : RegionalWeatherResult {
        override val country: ResortCountry = ResortCountry.HR
        override val isStale: Boolean get() = snapshot.isStale
    }
}

/**
 * Country-tagged official EAWS avalanche bulletin across Slovakia (HZS), Czechia (HS ČR),
 * Austria (ALBINA / EAWS across `AT-02`..`AT-08`), Germany (Lawinenwarndienst Bayern `DE-BY`),
 * and Switzerland (WSL/SLF `CH-*`).
 */
data class RegionalAvalancheResult(
    val country: ResortCountry,
    val bulletin: RegionalAvalancheBulletin,
    val isStale: Boolean,
    val austrianState: AustrianFederalState? = null,
    val germanRegion: GermanAvalancheRegion? = null,
    val swissRegion: SwissAvalancheRegion? = null,
    val italianScope: ItalianAvalancheScope? = null,
    val polishRegion: PolishAvalancheRegion? = null,
    val slovenianRegion: SlovenianAvalancheRegion? = null
)

/**
 * Thin facade unifying SK + CZ + AT + DE + CH official mountain weather station and EAWS avalanche
 * repositories so ViewModels (`SnowForecastViewModel`, `ResortExplorerViewModel`,
 * `ResortLiveStatusViewModel`) inject a single regional coordinator instead of 10 repositories.
 */
@Singleton
class RegionalMountainDataCoordinator @Inject constructor(
    private val shmuWeatherRepository: ShmuWeatherRepository,
    private val shmuAlertsRepository: ShmuAlertsRepository,
    private val chmuWeatherRepository: ChmuWeatherRepository,
    private val austriaWeatherRepository: AustriaWeatherRepository,
    private val germanyWeatherRepository: GermanyWeatherRepository,
    private val switzerlandWeatherRepository: SwitzerlandWeatherRepository,
    private val italyWeatherRepository: ItalyWeatherRepository,
    private val polandWeatherRepository: PolandWeatherRepository,
    private val sloveniaWeatherRepository: SloveniaWeatherRepository,
    private val croatiaWeatherRepository: CroatiaWeatherRepository,
    private val hzsAvalancheRepository: HzsAvalancheRepository,
    private val hsCzAvalancheRepository: HsCzAvalancheRepository,
    private val austriaAvalancheRepository: AustriaAvalancheRepository,
    private val germanyAvalancheRepository: GermanyAvalancheRepository,
    private val switzerlandAvalancheRepository: SwitzerlandAvalancheRepository,
    private val italyAvalancheRepository: ItalyAvalancheRepository,
    private val polandAvalancheRepository: PolandAvalancheRepository,
    private val sloveniaAvalancheRepository: SloveniaAvalancheRepository
) {

    /**
     * Fetches real-time official mountain weather stations for [country], returning `null` when
     * outside station coverage or when no readings could be loaded.
     */
    suspend fun getWeatherStations(
        country: ResortCountry,
        preset: RegionalSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): RegionalWeatherResult? {
        val effectiveLat = latitude ?: preset?.latitude
        val effectiveLon = longitude ?: preset?.longitude
        return when (country) {
            ResortCountry.SK -> {
                val skPreset = preset?.slovakPreset
                val hasCoverage = SlovakResortCatalog.resolveShmuStations(
                    preset = skPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount
                ).isNotEmpty()
                if (!hasCoverage) return null
                shmuWeatherRepository.getStationsForResort(
                    preset = skPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let { snap ->
                        RegionalWeatherResult.Slovakia(
                            if (maxCount < snap.readings.size) snap.copy(readings = snap.readings.take(maxCount)) else snap
                        )
                    }
            }

            ResortCountry.CZ -> {
                val czPreset = preset?.czechPreset
                val hasCoverage = CzechResortCatalog.resolveChmuStations(
                    preset = czPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount
                ).isNotEmpty()
                if (!hasCoverage) return null
                chmuWeatherRepository.getStationsForLocation(
                    preferredWsis = czPreset?.chmuStationWsis.orEmpty(),
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Czechia)
            }

            ResortCountry.AT -> {
                val atPreset = preset?.austrianPreset
                val preferredIds = atPreset?.geoSphereStationIds.orEmpty()
                val includeLwd = atPreset?.includeLwdTirol == true ||
                    AustrianAvalancheCatalog.resolveStateForCoordinate(effectiveLat, effectiveLon) == AustrianFederalState.AT_07
                val hasCoverage = AustrianStationsAndWebcams.resolveGeoSphereStations(
                    preferredIds = preferredIds,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount
                ).isNotEmpty() || includeLwd
                if (!hasCoverage) return null
                austriaWeatherRepository.getStationsForLocation(
                    preferredStationIds = preferredIds,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount,
                    includeLwdTirol = includeLwd,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Austria)
            }

            ResortCountry.DE -> {
                val dePreset = preset?.germanPreset
                val preferredLwd = dePreset?.lwdBayernStationIds.orEmpty()
                val preferredDwd = dePreset?.dwdStationIds.orEmpty()
                val hasCoverage = GermanStationsAndWebcams.resolveLwdBayernStations(
                    preferredIds = preferredLwd,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount
                ).isNotEmpty() || GermanStationsAndWebcams.resolveDwdStations(
                    preferredIds = preferredDwd,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount
                ).isNotEmpty()
                if (!hasCoverage) return null
                germanyWeatherRepository.getStationsForLocation(
                    preferredLwdStationIds = preferredLwd,
                    preferredDwdStationIds = preferredDwd,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Germany)
            }

            ResortCountry.CH -> {
                val chPreset = preset?.swissPreset
                val preferredMeteoSwiss = chPreset?.meteoSwissStationIds.orEmpty()
                val preferredImis = chPreset?.slfImisStationCodes.orEmpty()
                val hasCoverage = preferredMeteoSwiss.isNotEmpty() ||
                    preferredImis.isNotEmpty() ||
                    SwissStationsAndWebcams.isInSwissMountains(effectiveLat, effectiveLon)
                if (!hasCoverage) return null
                switzerlandWeatherRepository.getStationsForLocation(
                    preferredMeteoSwissIds = preferredMeteoSwiss,
                    preferredImisCodes = preferredImis,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Switzerland)
            }

            ResortCountry.IT -> {
                val itPreset = preset?.italianPreset
                val weatherRegion = itPreset?.weatherRegion
                    ?: ItalianStationsAndWebcams.resolveWeatherRegion(effectiveLat, effectiveLon)
                    ?: return null
                italyWeatherRepository.getStationsForLocation(
                    weatherRegion = weatherRegion,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.readings.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Italy)
            }

            ResortCountry.PL -> {
                val plPreset = preset?.polishPreset
                polandWeatherRepository.getStationsForLocation(
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    preferredIds = plPreset?.imgwStationIds.orEmpty(),
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.stations.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Poland)
            }

            ResortCountry.SI -> {
                val siPreset = preset?.slovenianPreset
                sloveniaWeatherRepository.getStationsForLocation(
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    preferredIds = siPreset?.arsoStationIds.orEmpty(),
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.stations.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Slovenia)
            }

            ResortCountry.HR -> {
                val hrPreset = preset?.croatianPreset
                croatiaWeatherRepository.getStationsForLocation(
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    preferredDhmzNames = hrPreset?.dhmzStationNames.orEmpty(),
                    maxCount = maxCount,
                    forceRefresh = forceRefresh
                ).getOrNull()
                    ?.takeIf { it.stations.isNotEmpty() }
                    ?.let(RegionalWeatherResult::Croatia)
            }
        }
    }

    /**
     * Fetches the official EAWS daily avalanche bulletin for [country], returning `null` for
     * non-avalanche ranges (e.g. Czech Šumava/Krušné hory) or when unreachable without cache.
     */
    suspend fun getAvalancheBulletin(
        country: ResortCountry,
        preset: RegionalSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        languageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): RegionalAvalancheResult? {
        val effectiveLat = latitude ?: preset?.latitude
        val effectiveLon = longitude ?: preset?.longitude
        return when (country) {
            ResortCountry.SK -> {
                val region = SlovakResortCatalog.resolveAvalancheRegion(
                    preset = preset?.slovakPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon
                ) ?: return null
                hzsAvalancheRepository.getBulletinForRegion(
                    region = region,
                    languageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.SK,
                        bulletin = res.bulletin,
                        isStale = res.isStale
                    )
                }
            }

            ResortCountry.CZ -> {
                val region = CzechResortCatalog.resolveAvalancheRegion(
                    preset = preset?.czechPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon
                ) ?: return null
                hsCzAvalancheRepository.getBulletinForRegion(
                    region = region,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.CZ,
                        bulletin = res.bulletin,
                        isStale = res.isStale
                    )
                }
            }

            ResortCountry.AT -> {
                val atPreset = preset?.austrianPreset
                val state = atPreset?.federalState
                    ?: AustrianAvalancheCatalog.resolveStateForCoordinate(effectiveLat, effectiveLon)
                    ?: return null
                austriaAvalancheRepository.getBulletinForResort(
                    state = state,
                    preferredRegionCode = atPreset?.avalancheRegionCode,
                    appLanguageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.AT,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        austrianState = res.state
                    )
                }
            }

            ResortCountry.DE -> {
                val dePreset = preset?.germanPreset
                val regionCode = if (dePreset != null) {
                    dePreset.avalancheRegionCode ?: return null
                } else {
                    GermanAvalancheCatalog.resolveRegionForCoordinate(effectiveLat, effectiveLon)?.code
                        ?: return null
                }
                germanyAvalancheRepository.getBulletinForRegion(
                    preferredRegionCode = regionCode,
                    appLanguageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.DE,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        germanRegion = res.region
                    )
                }
            }

            ResortCountry.CH -> {
                val chPreset = preset?.swissPreset
                val regionCode = chPreset?.slfAvalancheRegionCode
                    ?: SwissAvalancheCatalog.resolveRegionForCoordinate(effectiveLat, effectiveLon)?.code
                    ?: return null
                switzerlandAvalancheRepository.getBulletinForRegion(
                    preferredRegionCode = regionCode,
                    appLanguageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.CH,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        swissRegion = res.region
                    )
                }
            }

            ResortCountry.IT -> {
                val itPreset = preset?.italianPreset
                val scope = itPreset?.avalancheScope
                    ?: ItalianAvalancheCatalog.resolveScopeForCoordinate(effectiveLat, effectiveLon)
                    ?: return null
                italyAvalancheRepository.getBulletinForResort(
                    scope = scope,
                    preferredRegionCode = itPreset?.avalancheRegionCode,
                    appLanguageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.IT,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        italianScope = res.scope
                    )
                }
            }

            ResortCountry.PL -> {
                val plPreset = preset?.polishPreset
                val region = if (plPreset != null) {
                    plPreset.avalancheRegion ?: return null
                } else {
                    PolishAvalancheCatalog.resolveRegionOrNull(effectiveLat, effectiveLon)
                        ?: return null
                }
                polandAvalancheRepository.getBulletinForRegion(
                    region = region,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.PL,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        polishRegion = res.region
                    )
                }
            }

            ResortCountry.SI -> {
                val siPreset = preset?.slovenianPreset
                val region = if (siPreset != null) {
                    siPreset.avalancheRegion ?: return null
                } else {
                    SlovenianAvalancheCatalog.resolveRegionOrNull(effectiveLat, effectiveLon)
                        ?: return null
                }
                sloveniaAvalancheRepository.getBulletinForRegion(
                    region = region,
                    appLanguageTag = languageTag,
                    forceRefresh = forceRefresh
                ).getOrNull()?.let { res ->
                    RegionalAvalancheResult(
                        country = ResortCountry.SI,
                        bulletin = res.bulletin,
                        isStale = res.isStale,
                        slovenianRegion = res.region
                    )
                }
            }

            // Croatia publishes no official daily EAWS / CAAMLv6 avalanche bulletin.
            ResortCountry.HR -> null
        }
    }

    /**
     * Fetches official SHMÚ district weather warnings (Meteoalarm Atom+CAP) for a Slovak resort
     * preset or Slovak mountain coordinates. Returns `null` when no active warnings exist or
     * when unreachable without cache.
     */
    suspend fun getSlovakiaWeatherAlerts(
        presetId: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        forceRefresh: Boolean = false
    ): ShmuAlertsSnapshot? {
        return shmuAlertsRepository.getAlertsForResort(
            presetId = presetId,
            latitude = latitude,
            longitude = longitude,
            forceRefresh = forceRefresh
        ).getOrNull()?.takeIf { it.alerts.isNotEmpty() }
    }
}
