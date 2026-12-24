package app.pistelab.android.data.remote.italy

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.italy.ArpaLombardiaSensorMeta
import app.pistelab.android.domain.italy.ArpaLombardiaStationParser
import app.pistelab.android.domain.italy.ArpaPiemonteStationParser
import app.pistelab.android.domain.italy.ItalianStationsAndWebcams
import app.pistelab.android.domain.italy.ItalyStationReading
import app.pistelab.android.domain.italy.ItalyStationSpec
import app.pistelab.android.domain.italy.ItalyStationsSnapshot
import app.pistelab.android.domain.italy.ItalyWeatherRegion
import app.pistelab.android.domain.italy.OdhSouthTyrolStationParser
import app.pistelab.android.domain.italy.VdaCentroFunzionaleStationParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches real-time official Italian alpine weather & snow station observations
 * using region-targeted network queries:
 * - [ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL]: ODH Mobility v2 `MeteoStation/&#42;/latest`
 *   (with required `Referer: https://pistelab.app` header), ODH Tourism `Weather/Measuringpoint`,
 *   and MeteoTrentino (`listaStazioniJson`, `listaCampiNeveJson`, `tuttiUltimiRilieviNeve` XML).
 * - [ItalyWeatherRegion.LOMBARDY]: ARPA Lombardia Socrata (`nf78-nj6b` 24h sensor registry +
 *   filtered `647i-nhxk` live values).
 * - [ItalyWeatherRegion.VALLE_DAOSTA]: Centro Funzionale Valle d'Aosta (`stazioni_anagrafica.csv`
 *   24h registry + `stazioni_dati.csv`).
 * - [ItalyWeatherRegion.PIEDMONT]: ARPA Piemonte Realtime (`pie_anag` 24h registry + targeted
 *   `data_pie` per nearest station).
 *
 * Uses 15-minute memory + disk telemetry caches (`cacheDir/italy_live_cache/`), 24-hour station
 * registry caches, per-region mutexes, and graceful stale-cache fallback on network outage.
 */
@Singleton
class ItalyWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val odhMobilityBaseUrl: String,
    private val odhTourismMeasuringPointsUrl: String,
    private val meteoTrentinoStationsUrl: String,
    private val meteoTrentinoSnowFieldsUrl: String,
    private val meteoTrentinoSnowXmlUrl: String,
    private val vdaRegistryCsvUrl: String,
    private val vdaDataCsvUrl: String,
    private val arpaLombardiaRegistryUrl: String,
    private val arpaLombardiaValuesBaseUrl: String,
    private val arpaPiemonteRegistryUrl: String,
    private val arpaPiemonteDataBaseUrl: String,
    private val cacheDirProvider: () -> File,
    private val nowProvider: () -> Long
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        baseOkHttpClient: OkHttpClient,
        json: Json,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        odhMobilityBaseUrl = ODH_MOBILITY_LATEST_BASE_URL,
        odhTourismMeasuringPointsUrl = ODH_TOURISM_MEASURING_POINTS_URL,
        meteoTrentinoStationsUrl = METEO_TRENTINO_STATIONS_URL,
        meteoTrentinoSnowFieldsUrl = METEO_TRENTINO_SNOW_FIELDS_URL,
        meteoTrentinoSnowXmlUrl = METEO_TRENTINO_SNOW_XML_URL,
        vdaRegistryCsvUrl = VDA_REGISTRY_CSV_URL,
        vdaDataCsvUrl = VDA_DATA_CSV_URL,
        arpaLombardiaRegistryUrl = ARPA_LOMBARDIA_REGISTRY_URL,
        arpaLombardiaValuesBaseUrl = ARPA_LOMBARDIA_VALUES_BASE_URL,
        arpaPiemonteRegistryUrl = ARPA_PIEMONTE_REGISTRY_URL,
        arpaPiemonteDataBaseUrl = ARPA_PIEMONTE_DATA_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        odhMobilityBaseUrl: String = ODH_MOBILITY_LATEST_BASE_URL,
        odhTourismMeasuringPointsUrl: String = ODH_TOURISM_MEASURING_POINTS_URL,
        meteoTrentinoStationsUrl: String = METEO_TRENTINO_STATIONS_URL,
        meteoTrentinoSnowFieldsUrl: String = METEO_TRENTINO_SNOW_FIELDS_URL,
        meteoTrentinoSnowXmlUrl: String = METEO_TRENTINO_SNOW_XML_URL,
        vdaRegistryCsvUrl: String = VDA_REGISTRY_CSV_URL,
        vdaDataCsvUrl: String = VDA_DATA_CSV_URL,
        arpaLombardiaRegistryUrl: String = ARPA_LOMBARDIA_REGISTRY_URL,
        arpaLombardiaValuesBaseUrl: String = ARPA_LOMBARDIA_VALUES_BASE_URL,
        arpaPiemonteRegistryUrl: String = ARPA_PIEMONTE_REGISTRY_URL,
        arpaPiemonteDataBaseUrl: String = ARPA_PIEMONTE_DATA_BASE_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        odhMobilityBaseUrl = odhMobilityBaseUrl,
        odhTourismMeasuringPointsUrl = odhTourismMeasuringPointsUrl,
        meteoTrentinoStationsUrl = meteoTrentinoStationsUrl,
        meteoTrentinoSnowFieldsUrl = meteoTrentinoSnowFieldsUrl,
        meteoTrentinoSnowXmlUrl = meteoTrentinoSnowXmlUrl,
        vdaRegistryCsvUrl = vdaRegistryCsvUrl,
        vdaDataCsvUrl = vdaDataCsvUrl,
        arpaLombardiaRegistryUrl = arpaLombardiaRegistryUrl,
        arpaLombardiaValuesBaseUrl = arpaLombardiaValuesBaseUrl,
        arpaPiemonteRegistryUrl = arpaPiemonteRegistryUrl,
        arpaPiemonteDataBaseUrl = arpaPiemonteDataBaseUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedReadings(
        val fetchedAtEpochMs: Long,
        val readings: List<ItalyStationReading>
    )

    @Serializable
    private data class CachedStationSpecs(
        val fetchedAtEpochMs: Long,
        val stations: List<ItalyStationSpec>
    )

    @Serializable
    private data class CachedLombardiaSensors(
        val fetchedAtEpochMs: Long,
        val sensors: List<ArpaLombardiaSensorMeta>
    )

    private sealed interface RegionOutcome {
        data class Available(
            val readings: List<ItalyStationReading>,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : RegionOutcome

        data class Failed(val error: Throwable) : RegionOutcome
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val regionMutexes = ConcurrentHashMap<String, Mutex>()
    private val regionReadingsCache = ConcurrentHashMap<String, CachedReadings>()

    private val metadataMutexes = ConcurrentHashMap<String, Mutex>()
    private val stationSpecsCache = ConcurrentHashMap<String, CachedStationSpecs>()
    @Volatile
    private var lombardiaSensorsCache: CachedLombardiaSensors? = null

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads real-time Italian alpine weather & snow stations for ([latitude], [longitude]) and
     * optional explicit [weatherRegion], returning up to [maxCount] nearest/highest stations
     * within 40 km. Returns an empty snapshot without network requests for non-Italian coordinates.
     */
    suspend fun getStationsForLocation(
        weatherRegion: ItalyWeatherRegion? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<ItalyStationsSnapshot> = withContext(ioDispatcher) {
        val resolvedRegion = weatherRegion
            ?: ItalianStationsAndWebcams.resolveWeatherRegion(latitude, longitude)
            ?: return@withContext Result.success(
                ItalyStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )

        val outcome = when (resolvedRegion) {
            ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL ->
                loadDolomitesTrentinoSouthTyrol(forceRefresh)
            ItalyWeatherRegion.VALLE_DAOSTA ->
                loadValleDaosta(forceRefresh)
            ItalyWeatherRegion.LOMBARDY ->
                loadLombardy(latitude, longitude, forceRefresh)
            ItalyWeatherRegion.PIEDMONT ->
                loadPiedmont(latitude, longitude, forceRefresh)
        }

        when (outcome) {
            is RegionOutcome.Failed -> Result.failure(outcome.error)
            is RegionOutcome.Available -> {
                val selected = selectAndRankReadings(
                    readings = outcome.readings,
                    latitude = latitude,
                    longitude = longitude,
                    maxCount = maxCount.coerceIn(1, MAX_RETURNED_READINGS)
                )
                Result.success(
                    ItalyStationsSnapshot(
                        fetchedAtEpochMs = outcome.fetchedAtEpochMs,
                        readings = selected,
                        isStale = outcome.isStale
                    )
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Region 1: Dolomites / South Tyrol / Trentino (ODH + MeteoTrentino)
    // -------------------------------------------------------------------------

    private suspend fun loadDolomitesTrentinoSouthTyrol(forceRefresh: Boolean): RegionOutcome {
        val cacheKey = "dolomites_bz_tn"
        return loadCachedRegion(cacheKey, forceRefresh) { nowMs ->
            val sinceIso = Instant.ofEpochMilli(nowMs - TWENTY_FOUR_HOURS_MS)
                .atZone(ROME_ZONE)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            val mobilityUrl = buildOdhMobilityUrl(odhMobilityBaseUrl, sinceIso)

            val (trentinoSpecs, snowFieldsSpecs, telemetry) = coroutineScope {
                val specsJob = async {
                    loadStationSpecsMetadata(
                        key = "trentino_stations",
                        url = meteoTrentinoStationsUrl,
                        maxChars = MAX_METADATA_CHARS,
                        parser = { OdhSouthTyrolStationParser.parseMeteoTrentinoStationList(it) }
                    ).getOrDefault(emptyMap())
                }
                val snowFieldsJob = async {
                    loadStationSpecsMetadata(
                        key = "trentino_snow_fields",
                        url = meteoTrentinoSnowFieldsUrl,
                        maxChars = MAX_METADATA_CHARS,
                        parser = { OdhSouthTyrolStationParser.parseMeteoTrentinoSnowFieldsList(it) }
                    ).getOrDefault(emptyMap())
                }
                val mobJob = async {
                    executeGetText(
                        url = mobilityUrl,
                        maxChars = MAX_TELEMETRY_CHARS,
                        acceptHeader = "application/json, */*",
                        refererHeader = ODH_REFERER_HEADER
                    )
                }
                val tourJob = async {
                    executeGetText(
                        url = odhTourismMeasuringPointsUrl,
                        maxChars = MAX_TELEMETRY_CHARS,
                        acceptHeader = "application/json, */*"
                    )
                }
                val tnSnowJob = async {
                    executeGetText(
                        url = meteoTrentinoSnowXmlUrl,
                        maxChars = MAX_METADATA_CHARS,
                        acceptHeader = "application/xml, text/xml, */*"
                    )
                }
                Triple(
                    specsJob.await(),
                    snowFieldsJob.await(),
                    Triple(mobJob.await(), tourJob.await(), tnSnowJob.await())
                )
            }
            val (mobilityRes, tourismRes, trentinoSnowRes) = telemetry
            val elevationByCode = trentinoSpecs.mapValues { it.value.elevationMeters }

            val combined = ArrayList<ItalyStationReading>()
            var lastError: Throwable? = null

            when (mobilityRes) {
                is HttpTextResult.Ok -> {
                    OdhSouthTyrolStationParser.parseMobilityLatest(mobilityRes.body, elevationByCode)
                        .onSuccess { combined.addAll(it.values) }
                        .onFailure { lastError = it }
                }
                is HttpTextResult.Error -> lastError = mobilityRes.error
            }

            if (tourismRes is HttpTextResult.Ok) {
                OdhSouthTyrolStationParser.parseTourismMeasuringPoints(tourismRes.body)
                    .onSuccess { combined.addAll(it.values) }
            }

            if (trentinoSnowRes is HttpTextResult.Ok && snowFieldsSpecs.isNotEmpty()) {
                OdhSouthTyrolStationParser.parseMeteoTrentinoSnowObservationsXml(
                    xmlPayload = trentinoSnowRes.body,
                    stationsByCode = snowFieldsSpecs
                ).onSuccess { combined.addAll(it.values) }
            }

            if (combined.isNotEmpty()) {
                Result.success(combined)
            } else {
                Result.failure(
                    lastError ?: IllegalStateException("No Dolomites/South Tyrol/Trentino station readings available")
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Region 2: Valle d'Aosta (Centro Funzionale CSV)
    // -------------------------------------------------------------------------

    private suspend fun loadValleDaosta(forceRefresh: Boolean): RegionOutcome {
        val cacheKey = "vda_cf"
        return loadCachedRegion(cacheKey, forceRefresh) { _ ->
            val specs = loadStationSpecsMetadata(
                key = "vda_anagrafica",
                url = vdaRegistryCsvUrl,
                maxChars = MAX_METADATA_CHARS,
                parser = { VdaCentroFunzionaleStationParser.parseStationRegistryCsv(it) }
            ).getOrElse { return@loadCachedRegion Result.failure(it) }

            when (val http = executeGetText(vdaDataCsvUrl, MAX_TELEMETRY_CHARS, "text/csv, text/plain, */*")) {
                is HttpTextResult.Ok -> {
                    VdaCentroFunzionaleStationParser.parseStationDataCsv(http.body, specs)
                        .map { it.values.toList() }
                }
                is HttpTextResult.Error -> Result.failure(http.error)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Region 3: Lombardy (ARPA Lombardia Socrata)
    // -------------------------------------------------------------------------

    private suspend fun loadLombardy(
        latitude: Double?,
        longitude: Double?,
        forceRefresh: Boolean
    ): RegionOutcome {
        val bucketKey = coordinateBucketKey("lombardy", latitude, longitude)
        return loadCachedRegion(bucketKey, forceRefresh) { _ ->
            val allSensors = loadLombardiaSensorRegistry()
                .getOrElse { return@loadCachedRegion Result.failure(it) }

            val targetSensors = selectNearestLombardiaSensors(allSensors, latitude, longitude)
            if (targetSensors.isEmpty()) {
                return@loadCachedRegion Result.failure(
                    IllegalStateException("No ARPA Lombardia sensors found near location")
                )
            }

            val sensorsById = targetSensors.associateBy { it.sensorId }
            val valuesUrl = buildArpaLombardiaValuesUrl(
                baseUrl = arpaLombardiaValuesBaseUrl,
                sensorIds = targetSensors.map { it.sensorId }
            )

            when (val http = executeGetText(valuesUrl, MAX_TELEMETRY_CHARS, "application/json, */*")) {
                is HttpTextResult.Ok -> {
                    ArpaLombardiaStationParser.parseSensorValues(http.body, sensorsById)
                        .map { it.values.toList() }
                }
                is HttpTextResult.Error -> Result.failure(http.error)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Region 4: Piedmont (ARPA Piemonte Realtime)
    // -------------------------------------------------------------------------

    private suspend fun loadPiedmont(
        latitude: Double?,
        longitude: Double?,
        forceRefresh: Boolean
    ): RegionOutcome {
        val bucketKey = coordinateBucketKey("piedmont", latitude, longitude)
        return loadCachedRegion(bucketKey, forceRefresh) { nowMs ->
            val specs = loadStationSpecsMetadata(
                key = "piedmont_anag",
                url = arpaPiemonteRegistryUrl,
                maxChars = MAX_METADATA_CHARS,
                parser = { ArpaPiemonteStationParser.parseStationRegistry(it) }
            ).getOrElse { return@loadCachedRegion Result.failure(it) }

            val targetCodes = selectNearestStationCodes(specs, latitude, longitude, maxStations = 4)
            if (targetCodes.isEmpty()) {
                return@loadCachedRegion Result.failure(
                    IllegalStateException("No ARPA Piemonte stations found near location")
                )
            }

            val dateFrom = Instant.ofEpochMilli(nowMs - TWENTY_FOUR_HOURS_MS)
                .atZone(ROME_ZONE)
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)

            val combined = ArrayList<ItalyStationReading>()
            var lastError: Throwable? = null
            val httpResults = coroutineScope {
                targetCodes.map { code ->
                    async {
                        val url = buildArpaPiemonteDataUrl(arpaPiemonteDataBaseUrl, code, dateFrom)
                        executeGetText(url, MAX_METADATA_CHARS, "application/json, */*")
                    }
                }.map { it.await() }
            }
            for (http in httpResults) {
                when (http) {
                    is HttpTextResult.Ok -> {
                        ArpaPiemonteStationParser.parseStationData(http.body, specs)
                            .onSuccess { combined.addAll(it.values) }
                            .onFailure { lastError = it }
                    }
                    is HttpTextResult.Error -> lastError = http.error
                }
            }

            if (combined.isNotEmpty()) {
                Result.success(combined)
            } else {
                Result.failure(lastError ?: IllegalStateException("No ARPA Piemonte readings available"))
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shared Caching, Metadata Loading & Ranking Helpers
    // -------------------------------------------------------------------------

    private suspend fun loadCachedRegion(
        cacheKey: String,
        forceRefresh: Boolean,
        fetcher: suspend (nowMs: Long) -> Result<List<ItalyStationReading>>
    ): RegionOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            regionReadingsCache[cacheKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, TELEMETRY_CACHE_TTL_MS) && it.readings.isNotEmpty() }
                ?.let { cached ->
                    return RegionOutcome.Available(cached.readings, cached.fetchedAtEpochMs, isStale = false)
                }
        }

        val mutex = regionMutexes.computeIfAbsent(cacheKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                regionReadingsCache[cacheKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, TELEMETRY_CACHE_TTL_MS) && it.readings.isNotEmpty() }
                    ?.let { cached ->
                        return@withLock RegionOutcome.Available(cached.readings, cached.fetchedAtEpochMs, isStale = false)
                    }

                val diskFresh = readReadingsDiskCache(cacheKey)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, TELEMETRY_CACHE_TTL_MS) && it.readings.isNotEmpty() }
                if (diskFresh != null) {
                    regionReadingsCache[cacheKey] = diskFresh
                    return@withLock RegionOutcome.Available(diskFresh.readings, diskFresh.fetchedAtEpochMs, isStale = false)
                }
            }

            val staleFallback = regionReadingsCache[cacheKey] ?: readReadingsDiskCache(cacheKey)
            val fetched = fetcher(lockedNowMs)
            fetched.fold(
                onSuccess = { readings ->
                    val entry = CachedReadings(lockedNowMs, readings)
                    regionReadingsCache[cacheKey] = entry
                    writeReadingsDiskCache(cacheKey, entry)
                    RegionOutcome.Available(readings, lockedNowMs, isStale = false)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        RegionOutcome.Available(staleFallback.readings, staleFallback.fetchedAtEpochMs, isStale = true)
                    } else {
                        RegionOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private suspend fun loadStationSpecsMetadata(
        key: String,
        url: String,
        maxChars: Int,
        parser: (String) -> Result<Map<String, ItalyStationSpec>>
    ): Result<Map<String, ItalyStationSpec>> {
        val nowMs = nowProvider()
        stationSpecsCache[key]
            ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, METADATA_CACHE_TTL_MS) && it.stations.isNotEmpty() }
            ?.let { return Result.success(it.stations.associateBy { s -> s.code }) }

        val mutex = metadataMutexes.computeIfAbsent(key) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            stationSpecsCache[key]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METADATA_CACHE_TTL_MS) && it.stations.isNotEmpty() }
                ?.let { return@withLock Result.success(it.stations.associateBy { s -> s.code }) }

            val diskFresh = readStationSpecsDiskCache(key)
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METADATA_CACHE_TTL_MS) && it.stations.isNotEmpty() }
            if (diskFresh != null) {
                stationSpecsCache[key] = diskFresh
                return@withLock Result.success(diskFresh.stations.associateBy { it.code })
            }

            val stale = stationSpecsCache[key] ?: readStationSpecsDiskCache(key)
            val parsed = when (val http = executeGetText(url, maxChars, "application/json, text/csv, */*")) {
                is HttpTextResult.Ok -> parser(http.body)
                is HttpTextResult.Error -> Result.failure(http.error)
            }
            parsed.fold(
                onSuccess = { map ->
                    val entry = CachedStationSpecs(lockedNowMs, map.values.toList())
                    stationSpecsCache[key] = entry
                    writeStationSpecsDiskCache(key, entry)
                    Result.success(map)
                },
                onFailure = { err ->
                    if (stale != null && stale.stations.isNotEmpty()) {
                        Result.success(stale.stations.associateBy { it.code })
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private suspend fun loadLombardiaSensorRegistry(): Result<List<ArpaLombardiaSensorMeta>> {
        val nowMs = nowProvider()
        lombardiaSensorsCache
            ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, METADATA_CACHE_TTL_MS) && it.sensors.isNotEmpty() }
            ?.let { return Result.success(it.sensors) }

        val mutex = metadataMutexes.computeIfAbsent("lombardia_sensors") { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            lombardiaSensorsCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METADATA_CACHE_TTL_MS) && it.sensors.isNotEmpty() }
                ?.let { return@withLock Result.success(it.sensors) }

            val diskFresh = readLombardiaSensorsDiskCache()
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METADATA_CACHE_TTL_MS) && it.sensors.isNotEmpty() }
            if (diskFresh != null) {
                lombardiaSensorsCache = diskFresh
                return@withLock Result.success(diskFresh.sensors)
            }

            val stale = lombardiaSensorsCache ?: readLombardiaSensorsDiskCache()
            val parsed = when (val http = executeGetText(arpaLombardiaRegistryUrl, MAX_TELEMETRY_CHARS, "application/json, */*")) {
                is HttpTextResult.Ok -> ArpaLombardiaStationParser.parseSensorRegistry(http.body)
                is HttpTextResult.Error -> Result.failure(http.error)
            }
            parsed.fold(
                onSuccess = { sensors ->
                    val entry = CachedLombardiaSensors(lockedNowMs, sensors)
                    lombardiaSensorsCache = entry
                    writeLombardiaSensorsDiskCache(entry)
                    Result.success(sensors)
                },
                onFailure = { err ->
                    if (stale != null && stale.sensors.isNotEmpty()) {
                        Result.success(stale.sensors)
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun selectNearestLombardiaSensors(
        sensors: List<ArpaLombardiaSensorMeta>,
        latitude: Double?,
        longitude: Double?
    ): List<ArpaLombardiaSensorMeta> {
        if (!hasValidCoordinates(latitude, longitude)) {
            return sensors.sortedByDescending { it.elevationMeters }.take(MAX_LOMBARDIA_SENSORS_QUERY)
        }
        val lat = latitude!!
        val lon = longitude!!
        val nearestStationIds = sensors
            .groupBy { it.stationId }
            .entries
            .map { (stId, list) ->
                val sample = list.first()
                stId to GeoMath.haversineDistanceMeters(lat, lon, sample.latitude, sample.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_RADIUS_METERS }
            .sortedBy { it.second }
            .take(6)
            .map { it.first }
            .toSet()

        if (nearestStationIds.isEmpty()) {
            return sensors
                .sortedBy { GeoMath.haversineDistanceMeters(lat, lon, it.latitude, it.longitude) }
                .take(MAX_LOMBARDIA_SENSORS_QUERY)
        }
        return sensors.filter { it.stationId in nearestStationIds }.take(MAX_LOMBARDIA_SENSORS_QUERY)
    }

    private fun selectNearestStationCodes(
        specs: Map<String, ItalyStationSpec>,
        latitude: Double?,
        longitude: Double?,
        maxStations: Int
    ): List<String> {
        if (!hasValidCoordinates(latitude, longitude)) {
            return specs.values.sortedByDescending { it.elevationMeters }.take(maxStations).map { it.code }
        }
        val lat = latitude!!
        val lon = longitude!!
        return specs.values
            .map { it to GeoMath.haversineDistanceMeters(lat, lon, it.latitude, it.longitude) }
            .filter { (_, dist) -> dist <= MAX_STATION_RADIUS_METERS }
            .sortedBy { it.second }
            .take(maxStations)
            .map { it.first.code }
            .ifEmpty {
                specs.values
                    .sortedBy { GeoMath.haversineDistanceMeters(lat, lon, it.latitude, it.longitude) }
                    .take(maxStations)
                    .map { it.code }
            }
    }

    private fun selectAndRankReadings(
        readings: List<ItalyStationReading>,
        latitude: Double?,
        longitude: Double?,
        maxCount: Int
    ): List<ItalyStationReading> {
        if (readings.isEmpty()) return emptyList()
        val hasCoords = hasValidCoordinates(latitude, longitude)
        val filtered = if (hasCoords) {
            val lat = latitude!!
            val lon = longitude!!
            readings.filter { r ->
                GeoMath.haversineDistanceMeters(lat, lon, r.latitude, r.longitude) <= MAX_STATION_RADIUS_METERS
            }
        } else {
            readings
        }

        val deduped = filtered.distinctBy { it.stationId }
        return deduped
            .sortedWith(
                compareBy<ItalyStationReading>(
                    { if (it.snowDepthMeters != null) 0 else 1 },
                    { -it.elevationMeters },
                    { r ->
                        if (hasCoords) {
                            GeoMath.haversineDistanceMeters(latitude!!, longitude!!, r.latitude, r.longitude)
                        } else {
                            0.0
                        }
                    },
                    { it.stationId }
                )
            )
            .take(maxCount)
    }

    private fun executeGetText(
        url: String,
        maxChars: Int,
        acceptHeader: String,
        refererHeader: String? = null
    ): HttpTextResult {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("Accept", acceptHeader)
                .get()
            if (!refererHeader.isNullOrBlank()) {
                builder.header("Referer", refererHeader)
            }
            httpClient.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Italy weather HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Italy weather response for $url")
                        )
                        body.length > maxChars -> HttpTextResult.Error(
                            IllegalStateException("Italy weather payload exceeds size limit for $url")
                        )
                        else -> HttpTextResult.Ok(body)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HttpTextResult.Error(t)
        }
    }

    private fun isCacheFresh(fetchedAtEpochMs: Long, nowMs: Long, ttlMs: Long): Boolean {
        val ageMs = nowMs - fetchedAtEpochMs
        return ageMs in 0..ttlMs
    }

    private fun readReadingsDiskCache(key: String): CachedReadings? {
        val file = File(cacheDir, "weather_$key.json")
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedReadings.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeReadingsDiskCache(key: String, entry: CachedReadings) {
        runCatching {
            val file = File(cacheDir, "weather_$key.json")
            file.parentFile?.mkdirs()
            atomicWriteText(file, json.encodeToString(CachedReadings.serializer(), entry))
        }
    }

    private fun readStationSpecsDiskCache(key: String): CachedStationSpecs? {
        val file = File(cacheDir, "meta_$key.json")
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedStationSpecs.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeStationSpecsDiskCache(key: String, entry: CachedStationSpecs) {
        runCatching {
            val file = File(cacheDir, "meta_$key.json")
            file.parentFile?.mkdirs()
            atomicWriteText(file, json.encodeToString(CachedStationSpecs.serializer(), entry))
        }
    }

    private fun readLombardiaSensorsDiskCache(): CachedLombardiaSensors? {
        val file = File(cacheDir, "meta_lombardia_sensors.json")
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedLombardiaSensors.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeLombardiaSensorsDiskCache(entry: CachedLombardiaSensors) {
        runCatching {
            val file = File(cacheDir, "meta_lombardia_sensors.json")
            file.parentFile?.mkdirs()
            atomicWriteText(file, json.encodeToString(CachedLombardiaSensors.serializer(), entry))
        }
    }

    private fun atomicWriteText(file: File, payload: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun hasValidCoordinates(lat: Double?, lon: Double?): Boolean =
        lat != null && lon != null && lat.isFinite() && lon.isFinite()

    private fun coordinateBucketKey(prefix: String, lat: Double?, lon: Double?): String {
        if (!hasValidCoordinates(lat, lon)) return "${prefix}_default"
        val latBucket = (lat!! * 10.0).toInt()
        val lonBucket = (lon!! * 10.0).toInt()
        return "${prefix}_${latBucket}_${lonBucket}"
    }

    companion object {
        const val ODH_REFERER_HEADER = "https://pistelab.app"
        const val ODH_MOBILITY_LATEST_BASE_URL =
            "https://mobility.api.opendatahub.com/v2/flat/MeteoStation/*/latest"
        const val ODH_TOURISM_MEASURING_POINTS_URL =
            "https://tourism.api.opendatahub.com/v1/Weather/Measuringpoint?language=en&pagesize=100"
        const val METEO_TRENTINO_STATIONS_URL =
            "https://dati.meteotrentino.it/service.asmx/listaStazioniJson"
        const val METEO_TRENTINO_SNOW_FIELDS_URL =
            "https://dati.meteotrentino.it/service.asmx/listaCampiNeveJson"
        const val METEO_TRENTINO_SNOW_XML_URL =
            "https://dati.meteotrentino.it/service.asmx/tuttiUltimiRilieviNeve"
        const val VDA_REGISTRY_CSV_URL =
            "https://cf.regione.vda.it/app3r/stazioni_anagrafica.csv"
        const val VDA_DATA_CSV_URL =
            "https://cf.regione.vda.it/app3r/stazioni_dati.csv"
        const val ARPA_LOMBARDIA_REGISTRY_URL =
            "https://www.dati.lombardia.it/resource/nf78-nj6b.json?\$limit=5000"
        const val ARPA_LOMBARDIA_VALUES_BASE_URL =
            "https://www.dati.lombardia.it/resource/647i-nhxk.json"
        const val ARPA_PIEMONTE_REGISTRY_URL =
            "https://utility.arpa.piemonte.it/api_realtime/pie_anag"
        const val ARPA_PIEMONTE_DATA_BASE_URL =
            "https://utility.arpa.piemonte.it/api_realtime/data_pie"

        const val TELEMETRY_CACHE_TTL_MS = 15L * 60L * 1_000L
        const val METADATA_CACHE_TTL_MS = 24L * 60L * 60L * 1_000L
        const val MAX_STATION_RADIUS_METERS = 40_000.0
        const val MAX_RETURNED_READINGS = 4

        private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1_000L
        private const val MAX_LOMBARDIA_SENSORS_QUERY = 24
        private const val CACHE_DIR_NAME = "italy_live_cache"
        private const val MAX_METADATA_CHARS = 4 * 1024 * 1024
        private const val MAX_TELEMETRY_CHARS = 12 * 1024 * 1024
        private val ROME_ZONE: ZoneId = ZoneId.of("Europe/Rome")

        internal fun buildOdhMobilityUrl(baseUrl: String, sinceIso: String): String {
            val sep = if (baseUrl.contains('?')) '&' else '?'
            val encoded = URLEncoder.encode("mvalidtime.gt.$sinceIso", "UTF-8")
            return "${baseUrl}${sep}where=$encoded&limit=2000"
        }

        internal fun buildArpaLombardiaValuesUrl(baseUrl: String, sensorIds: List<String>): String {
            val quotedIds = sensorIds.joinToString(",") { "'${it.trim()}'" }
            val whereClause = "idsensore in($quotedIds) AND stato='VA'"
            val encodedWhere = URLEncoder.encode(whereClause, "UTF-8")
            val encodedOrder = URLEncoder.encode("data DESC", "UTF-8")
            val sep = if (baseUrl.contains('?')) '&' else '?'
            return "${baseUrl}${sep}\$where=$encodedWhere&\$order=$encodedOrder&\$limit=500"
        }

        internal fun buildArpaPiemonteDataUrl(baseUrl: String, stationCode: String, dateFrom: String): String {
            val sep = if (baseUrl.contains('?')) '&' else '?'
            val encodedCode = URLEncoder.encode(stationCode.trim(), "UTF-8")
            val encodedDate = URLEncoder.encode(dateFrom.trim(), "UTF-8")
            return "${baseUrl}${sep}station_code=$encodedCode&date_from=$encodedDate"
        }
    }
}
