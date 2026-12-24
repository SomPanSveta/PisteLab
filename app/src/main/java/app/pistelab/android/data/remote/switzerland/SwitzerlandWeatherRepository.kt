package app.pistelab.android.data.remote.switzerland

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.switzerland.MeteoSwissCsvParser
import app.pistelab.android.domain.switzerland.SlfImisParser
import app.pistelab.android.domain.switzerland.SwissStationSpec
import app.pistelab.android.domain.switzerland.SwissStationsAndWebcams
import app.pistelab.android.domain.switzerland.SwitzerlandStationReading
import app.pistelab.android.domain.switzerland.SwitzerlandStationsSnapshot
import app.pistelab.android.domain.switzerland.SwitzerlandWeatherSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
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
 * Fetches and caches real-time official Swiss mountain weather station observations from:
 * 1. **MeteoSwiss SwissMetNet (`data.geo.admin.ch/ch.meteoschweiz.messwerte-aktuell/VQHA80.csv`)** —
 *    10-minute observations across 22 alpine stations (10-minute memory + disk cache), optionally
 *    enriched with daily snow depth / 24h new snow GeoJSON feeds.
 * 2. **WSL/SLF IMIS (`measurement-api.slf.ch/public/api/imis/stations` & `.../measurements`)** —
 *    30-minute high-alpine snow depth, 24h new snow delta, snow surface temp, air temp, and wind
 *    data across ~207 Swiss alpine stations (24-hour station metadata cache, 15-minute measurements
 *    cache).
 *
 * Uses per-source mutexes, concurrent fetch across both sources, stale-cache fallback on outage,
 * and returns mapped + nearest stations within 35 km.
 */
@Singleton
class SwitzerlandWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val meteoSwissCsvUrl: String,
    private val meteoSwissTotalSnowUrl: String?,
    private val meteoSwissNewSnowUrl: String?,
    private val slfImisStationsUrl: String,
    private val slfImisMeasurementsUrl: String,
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
        meteoSwissCsvUrl = METEOSWISS_VQHA80_URL,
        meteoSwissTotalSnowUrl = METEOSWISS_TOTAL_SNOW_GEOJSON_URL,
        meteoSwissNewSnowUrl = METEOSWISS_NEW_SNOW_GEOJSON_URL,
        slfImisStationsUrl = SLF_IMIS_STATIONS_URL,
        slfImisMeasurementsUrl = SLF_IMIS_MEASUREMENTS_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        meteoSwissCsvUrl: String = METEOSWISS_VQHA80_URL,
        meteoSwissTotalSnowUrl: String? = null,
        meteoSwissNewSnowUrl: String? = null,
        slfImisStationsUrl: String = SLF_IMIS_STATIONS_URL,
        slfImisMeasurementsUrl: String = SLF_IMIS_MEASUREMENTS_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        meteoSwissCsvUrl = meteoSwissCsvUrl,
        meteoSwissTotalSnowUrl = meteoSwissTotalSnowUrl,
        meteoSwissNewSnowUrl = meteoSwissNewSnowUrl,
        slfImisStationsUrl = slfImisStationsUrl,
        slfImisMeasurementsUrl = slfImisMeasurementsUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedReadingsMap(
        val fetchedAtEpochMs: Long,
        val readingsByCode: Map<String, SwitzerlandStationReading>
    )

    @Serializable
    private data class CachedImisStations(
        val fetchedAtEpochMs: Long,
        val stations: List<SwissStationSpec>
    )

    private sealed interface SourceFetchOutcome {
        data class Available(
            val readingsByCode: Map<String, SwitzerlandStationReading>,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : SourceFetchOutcome

        data class Failed(val error: Throwable) : SourceFetchOutcome
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val meteoSwissMutex = Mutex()
    private val imisStationsMutex = Mutex()
    private val imisMeasurementsMutex = Mutex()

    @Volatile
    private var meteoSwissMemoryCache: CachedReadingsMap? = null

    @Volatile
    private var imisStationsMemoryCache: CachedImisStations? = null

    @Volatile
    private var imisMeasurementsMemoryCache: CachedReadingsMap? = null

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves and fetches real-time Swiss mountain weather stations (SLF IMIS + MeteoSwiss)
     * for the given preferred station codes and/or GPS coordinates (within 35 km).
     */
    suspend fun getStationsForLocation(
        preferredMeteoSwissIds: List<String> = emptyList(),
        preferredImisCodes: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<SwitzerlandStationsSnapshot> = withContext(ioDispatcher) {
        val hasPreferred = preferredMeteoSwissIds.isNotEmpty() || preferredImisCodes.isNotEmpty()
        if (!hasPreferred && !SwissStationsAndWebcams.isInSwissMountains(latitude, longitude)) {
            return@withContext Result.success(
                SwitzerlandStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        val (meteoOutcome, imisOutcome) = coroutineScope {
            val meteoJob = async { loadMeteoSwissReadings(forceRefresh) }
            val imisJob = async { loadSlfImisReadings(forceRefresh) }
            meteoJob.await() to imisJob.await()
        }

        val meteoAvailable = meteoOutcome as? SourceFetchOutcome.Available
        val imisAvailable = imisOutcome as? SourceFetchOutcome.Available

        if (meteoAvailable == null && imisAvailable == null) {
            val firstError = (imisOutcome as? SourceFetchOutcome.Failed)?.error
                ?: (meteoOutcome as? SourceFetchOutcome.Failed)?.error
                ?: IllegalStateException("Unable to load Swiss mountain weather stations")
            return@withContext Result.failure(firstError)
        }

        val selectedImis = selectReadings(
            readingsByCode = imisAvailable?.readingsByCode.orEmpty(),
            preferredCodes = preferredImisCodes,
            latitude = latitude,
            longitude = longitude,
            maxCandidates = maxCount * 2
        )
        val selectedMeteo = selectReadings(
            readingsByCode = meteoAvailable?.readingsByCode.orEmpty(),
            preferredCodes = preferredMeteoSwissIds,
            latitude = latitude,
            longitude = longitude,
            maxCandidates = maxCount * 2
        )

        val merged = mergeReadings(
            imisReadings = selectedImis,
            meteoSwissReadings = selectedMeteo,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount.coerceIn(1, MAX_MERGED_READINGS)
        )

        val fetchedAtMs = listOfNotNull(
            meteoAvailable?.fetchedAtEpochMs,
            imisAvailable?.fetchedAtEpochMs
        ).maxOrNull() ?: nowProvider()

        val anyStale = listOfNotNull(meteoAvailable, imisAvailable).any { it.isStale }

        Result.success(
            SwitzerlandStationsSnapshot(
                fetchedAtEpochMs = fetchedAtMs,
                readings = merged,
                isStale = anyStale
            )
        )
    }

    private suspend fun loadMeteoSwissReadings(forceRefresh: Boolean): SourceFetchOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            meteoSwissMemoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, METEOSWISS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                ?.let { cached ->
                    return SourceFetchOutcome.Available(
                        readingsByCode = cached.readingsByCode,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        return meteoSwissMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                meteoSwissMemoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METEOSWISS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                    ?.let { cached ->
                        return@withLock SourceFetchOutcome.Available(
                            readingsByCode = cached.readingsByCode,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readReadingsDiskCache(METEOSWISS_CACHE_FILE)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, METEOSWISS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                if (diskFresh != null) {
                    meteoSwissMemoryCache = diskFresh
                    return@withLock SourceFetchOutcome.Available(
                        readingsByCode = diskFresh.readingsByCode,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = meteoSwissMemoryCache ?: readReadingsDiskCache(METEOSWISS_CACHE_FILE)

            val parsedResult = when (val http = executeGetText(meteoSwissCsvUrl, MAX_METEOSWISS_CSV_CHARS, "text/csv, text/plain, */*")) {
                is HttpTextResult.Ok -> MeteoSwissCsvParser.parseVqha80Csv(http.body)
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            parsedResult.fold(
                onSuccess = { baseReadings ->
                    // Best-effort snow GeoJSON enrichment fetched concurrently (never fails primary CSV)
                    val (totalSnowMap, newSnowMap) = coroutineScope {
                        val totalJob = async {
                            meteoSwissTotalSnowUrl?.let { url ->
                                when (val res = executeGetText(url, MAX_SNOW_GEOJSON_CHARS, "application/json, */*")) {
                                    is HttpTextResult.Ok -> MeteoSwissCsvParser.parseSnowGeoJson(res.body)
                                    is HttpTextResult.Error -> emptyMap()
                                }
                            }.orEmpty()
                        }
                        val newJob = async {
                            meteoSwissNewSnowUrl?.let { url ->
                                when (val res = executeGetText(url, MAX_SNOW_GEOJSON_CHARS, "application/json, */*")) {
                                    is HttpTextResult.Ok -> MeteoSwissCsvParser.parseSnowGeoJson(res.body)
                                    is HttpTextResult.Error -> emptyMap()
                                }
                            }.orEmpty()
                        }
                        totalJob.await() to newJob.await()
                    }

                    val enriched = MeteoSwissCsvParser.enrichWithSnowDepths(
                        readings = baseReadings,
                        totalSnowMetersByCode = totalSnowMap,
                        newSnow24hMetersByCode = newSnowMap
                    )
                    val entry = CachedReadingsMap(
                        fetchedAtEpochMs = lockedNowMs,
                        readingsByCode = enriched
                    )
                    meteoSwissMemoryCache = entry
                    writeReadingsDiskCache(METEOSWISS_CACHE_FILE, entry)
                    SourceFetchOutcome.Available(
                        readingsByCode = enriched,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readingsByCode.isNotEmpty()) {
                        SourceFetchOutcome.Available(
                            readingsByCode = staleFallback.readingsByCode,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        SourceFetchOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private suspend fun loadSlfImisStations(forceRefresh: Boolean): Result<Map<String, SwissStationSpec>> {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            imisStationsMemoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, IMIS_STATIONS_CACHE_TTL_MS) && it.stations.isNotEmpty() }
                ?.let { return Result.success(it.stations.associateBy { s -> s.code }) }
        }

        return imisStationsMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                imisStationsMemoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, IMIS_STATIONS_CACHE_TTL_MS) && it.stations.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.stations.associateBy { s -> s.code }) }

                val diskFresh = readImisStationsDiskCache()
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, IMIS_STATIONS_CACHE_TTL_MS) && it.stations.isNotEmpty() }
                if (diskFresh != null) {
                    imisStationsMemoryCache = diskFresh
                    return@withLock Result.success(diskFresh.stations.associateBy { s -> s.code })
                }
            }

            val staleFallback = imisStationsMemoryCache ?: readImisStationsDiskCache()
            val parsed = when (val http = executeGetText(slfImisStationsUrl, MAX_IMIS_STATIONS_CHARS, "application/json, */*")) {
                is HttpTextResult.Ok -> SlfImisParser.parseStations(http.body)
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            parsed.fold(
                onSuccess = { stations ->
                    val entry = CachedImisStations(
                        fetchedAtEpochMs = lockedNowMs,
                        stations = stations
                    )
                    imisStationsMemoryCache = entry
                    writeImisStationsDiskCache(entry)
                    Result.success(stations.associateBy { it.code })
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.stations.isNotEmpty()) {
                        Result.success(staleFallback.stations.associateBy { it.code })
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private suspend fun loadSlfImisReadings(forceRefresh: Boolean): SourceFetchOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            imisMeasurementsMemoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, IMIS_MEASUREMENTS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                ?.let { cached ->
                    return SourceFetchOutcome.Available(
                        readingsByCode = cached.readingsByCode,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        val stationsByCode = loadSlfImisStations(forceRefresh = false)
            .getOrElse { err ->
                val staleMeasurements = imisMeasurementsMemoryCache
                    ?: readReadingsDiskCache(IMIS_MEASUREMENTS_CACHE_FILE)
                return if (staleMeasurements != null && staleMeasurements.readingsByCode.isNotEmpty()) {
                    SourceFetchOutcome.Available(
                        readingsByCode = staleMeasurements.readingsByCode,
                        fetchedAtEpochMs = staleMeasurements.fetchedAtEpochMs,
                        isStale = true
                    )
                } else {
                    SourceFetchOutcome.Failed(err)
                }
            }

        return imisMeasurementsMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                imisMeasurementsMemoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, IMIS_MEASUREMENTS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                    ?.let { cached ->
                        return@withLock SourceFetchOutcome.Available(
                            readingsByCode = cached.readingsByCode,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readReadingsDiskCache(IMIS_MEASUREMENTS_CACHE_FILE)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, IMIS_MEASUREMENTS_CACHE_TTL_MS) && it.readingsByCode.isNotEmpty() }
                if (diskFresh != null) {
                    imisMeasurementsMemoryCache = diskFresh
                    return@withLock SourceFetchOutcome.Available(
                        readingsByCode = diskFresh.readingsByCode,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = imisMeasurementsMemoryCache
                ?: readReadingsDiskCache(IMIS_MEASUREMENTS_CACHE_FILE)

            val parsed = when (val http = executeGetText(slfImisMeasurementsUrl, MAX_IMIS_MEASUREMENTS_CHARS, "application/json, */*")) {
                is HttpTextResult.Ok -> SlfImisParser.parseMeasurements(http.body, stationsByCode)
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            parsed.fold(
                onSuccess = { readingsMap ->
                    val entry = CachedReadingsMap(
                        fetchedAtEpochMs = lockedNowMs,
                        readingsByCode = readingsMap
                    )
                    imisMeasurementsMemoryCache = entry
                    writeReadingsDiskCache(IMIS_MEASUREMENTS_CACHE_FILE, entry)
                    SourceFetchOutcome.Available(
                        readingsByCode = readingsMap,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readingsByCode.isNotEmpty()) {
                        SourceFetchOutcome.Available(
                            readingsByCode = staleFallback.readingsByCode,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        SourceFetchOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private fun selectReadings(
        readingsByCode: Map<String, SwitzerlandStationReading>,
        preferredCodes: List<String>,
        latitude: Double?,
        longitude: Double?,
        maxCandidates: Int
    ): List<SwitzerlandStationReading> {
        if (readingsByCode.isEmpty() || maxCandidates <= 0) return emptyList()

        val selected = LinkedHashMap<String, SwitzerlandStationReading>()
        for (rawCode in preferredCodes) {
            val code = rawCode.trim().uppercase(Locale.ROOT)
            val reading = readingsByCode[code] ?: continue
            selected[code] = reading
            if (selected.size >= maxCandidates) return selected.values.toList()
        }

        if (hasValidCoordinates(latitude, longitude)) {
            val lat = latitude!!
            val lon = longitude!!
            val nearest = readingsByCode.entries
                .asSequence()
                .filter { (code, _) -> code !in selected }
                .map { (code, reading) ->
                    Triple(
                        code,
                        reading,
                        GeoMath.haversineDistanceMeters(lat, lon, reading.latitude, reading.longitude)
                    )
                }
                .filter { (_, _, dist) -> dist <= MAX_STATION_RADIUS_METERS }
                .sortedBy { it.third }
                .take(maxCandidates - selected.size)
            for ((code, reading, _) in nearest) {
                selected[code] = reading
            }
        }

        return selected.values.toList()
    }

    private fun mergeReadings(
        imisReadings: List<SwitzerlandStationReading>,
        meteoSwissReadings: List<SwitzerlandStationReading>,
        latitude: Double?,
        longitude: Double?,
        maxCount: Int
    ): List<SwitzerlandStationReading> {
        val merged = ArrayList<SwitzerlandStationReading>(imisReadings.size + meteoSwissReadings.size)
        val seenIds = HashSet<String>()

        for (imis in imisReadings) {
            if (seenIds.add(imis.stationId)) {
                merged.add(imis)
            }
        }

        for (ms in meteoSwissReadings) {
            if (ms.stationId in seenIds) continue
            val msNorm = normalizeStationName(ms.stationName)
            val colocatedIdx = merged.indexOfFirst { existing ->
                existing.source == SwitzerlandWeatherSource.SLF_IMIS &&
                    (normalizeStationName(existing.stationName).contains(msNorm) ||
                        msNorm.contains(normalizeStationName(existing.stationName))) &&
                    GeoMath.haversineDistanceMeters(
                        existing.latitude,
                        existing.longitude,
                        ms.latitude,
                        ms.longitude
                    ) <= COLOCATED_DEDUP_RADIUS_METERS
            }
            if (colocatedIdx >= 0) {
                val existing = merged[colocatedIdx]
                merged[colocatedIdx] = existing.copy(
                    observedAtEpochMs = maxOf(existing.observedAtEpochMs, ms.observedAtEpochMs),
                    temperatureC = existing.temperatureC ?: ms.temperatureC,
                    windSpeedMps = existing.windSpeedMps ?: ms.windSpeedMps,
                    windGustMps = existing.windGustMps ?: ms.windGustMps,
                    windDirectionDeg = existing.windDirectionDeg ?: ms.windDirectionDeg,
                    snowDepthMeters = existing.snowDepthMeters ?: ms.snowDepthMeters,
                    newSnow24hMeters = existing.newSnow24hMeters ?: ms.newSnow24hMeters,
                    relativeHumidityPct = existing.relativeHumidityPct ?: ms.relativeHumidityPct,
                    pressureHpa = existing.pressureHpa ?: ms.pressureHpa
                )
            } else {
                seenIds.add(ms.stationId)
                merged.add(ms)
            }
        }

        val hasCoords = hasValidCoordinates(latitude, longitude)
        return merged
            .sortedWith(
                compareBy<SwitzerlandStationReading>(
                    { -it.elevationMeters },
                    { reading ->
                        if (hasCoords) {
                            GeoMath.haversineDistanceMeters(
                                latitude!!,
                                longitude!!,
                                reading.latitude,
                                reading.longitude
                            )
                        } else {
                            0.0
                        }
                    },
                    { it.stationId }
                )
            )
            .take(maxCount)
    }

    private fun executeGetText(url: String, maxChars: Int, acceptHeader: String): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", acceptHeader)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Switzerland weather HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Switzerland weather HTTP response for $url")
                        )
                        body.length > maxChars -> HttpTextResult.Error(
                            IllegalStateException("Switzerland weather payload exceeds size limit for $url")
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

    private fun readReadingsDiskCache(fileName: String): CachedReadingsMap? {
        val file = File(cacheDir, fileName)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedReadingsMap.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeReadingsDiskCache(fileName: String, entry: CachedReadingsMap) {
        runCatching {
            val file = File(cacheDir, fileName)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedReadingsMap.serializer(), entry)
            atomicWriteText(file, payload)
        }
    }

    private fun readImisStationsDiskCache(): CachedImisStations? {
        val file = File(cacheDir, IMIS_STATIONS_CACHE_FILE)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedImisStations.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeImisStationsDiskCache(entry: CachedImisStations) {
        runCatching {
            val file = File(cacheDir, IMIS_STATIONS_CACHE_FILE)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedImisStations.serializer(), entry)
            atomicWriteText(file, payload)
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

    companion object {
        const val METEOSWISS_VQHA80_URL =
            "https://data.geo.admin.ch/ch.meteoschweiz.messwerte-aktuell/VQHA80.csv"
        const val METEOSWISS_TOTAL_SNOW_GEOJSON_URL =
            "https://data.geo.admin.ch/ch.meteoschweiz.messwerte-gesamtschnee-1d/ch.meteoschweiz.messwerte-gesamtschnee-1d_en.json"
        const val METEOSWISS_NEW_SNOW_GEOJSON_URL =
            "https://data.geo.admin.ch/ch.meteoschweiz.messwerte-neuschnee-1d/ch.meteoschweiz.messwerte-neuschnee-1d_en.json"
        const val SLF_IMIS_STATIONS_URL =
            "https://measurement-api.slf.ch/public/api/imis/stations"
        const val SLF_IMIS_MEASUREMENTS_URL =
            "https://measurement-api.slf.ch/public/api/imis/measurements"

        const val METEOSWISS_CACHE_TTL_MS = 10L * 60L * 1_000L
        const val IMIS_STATIONS_CACHE_TTL_MS = 24L * 60L * 60L * 1_000L
        const val IMIS_MEASUREMENTS_CACHE_TTL_MS = 15L * 60L * 1_000L
        const val MAX_STATION_RADIUS_METERS = 35_000.0
        const val MAX_MERGED_READINGS = 4

        private const val COLOCATED_DEDUP_RADIUS_METERS = 2_000.0
        private const val CACHE_DIR_NAME = "switzerland_live_cache"
        private const val METEOSWISS_CACHE_FILE = "meteoswiss_vqha80.json"
        private const val IMIS_STATIONS_CACHE_FILE = "slf_imis_stations.json"
        private const val IMIS_MEASUREMENTS_CACHE_FILE = "slf_imis_measurements.json"

        private const val MAX_METEOSWISS_CSV_CHARS = 2 * 1024 * 1024
        private const val MAX_SNOW_GEOJSON_CHARS = 2 * 1024 * 1024
        private const val MAX_IMIS_STATIONS_CHARS = 2 * 1024 * 1024
        private const val MAX_IMIS_MEASUREMENTS_CHARS = 16 * 1024 * 1024

        private fun normalizeStationName(name: String): String {
            val expanded = name.replace("ß", "ss").replace("ẞ", "ss")
            return Normalizer.normalize(expanded, Normalizer.Form.NFD)
                .replace(Regex("""\p{Mn}+"""), "")
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9]+"""), " ")
                .trim()
        }
    }
}
