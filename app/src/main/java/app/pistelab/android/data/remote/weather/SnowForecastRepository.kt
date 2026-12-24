package app.pistelab.android.data.remote.weather

import android.content.Context
import app.pistelab.android.data.remote.offline.DownloadedResortPack
import app.pistelab.android.data.remote.offline.ResortOfflineManager
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.common.TextNormalizer
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.season.SeasonPassportCalculator
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.HourlySnowForecastInput
import app.pistelab.android.domain.weather.ResortSnowForecast
import app.pistelab.android.domain.weather.ResortSource
import app.pistelab.android.domain.weather.SnowForecastCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Coordinates 7–10 day mountain snow forecasts via free Open-Meteo Forecast & Geocoding APIs:
 * - Persists user-pinned favorite ski resorts in `filesDir/favorite_resorts.json` (zero Room DB
 *   migration).
 * - Automatically merges pinned favorites + visited resorts (centroids + summit/base elevations
 *   from recorded sessions) + downloaded offline resort packs, cleanly deduplicated.
 * - Caches each resort's forecast to `cacheDir/snow_forecast_cache/<safeId>.json` (2-hour TTL)
 *   and falls back gracefully to stale cached data (`isStale = true`) when offline in valleys.
 */
@Singleton
class SnowForecastRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val openMeteoApi: OpenMeteoApi,
    private val geocodingApi: OpenMeteoGeocodingApi,
    private val skiSessionRepository: SkiSessionRepository,
    private val resortOfflineManager: ResortOfflineManager,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val favoritesMutex = Mutex()
    private val forecastLocks = ConcurrentHashMap<String, Mutex>()
    private val pinnedFavoritesState = MutableStateFlow<List<FavoriteResort>>(emptyList())
    @Volatile
    private var favoritesLoaded = false

    private val favoritesFile: File by lazy {
        File(context.filesDir, FAVORITE_RESORTS_FILENAME)
    }

    private val forecastCacheDir: File by lazy {
        File(context.cacheDir, FORECAST_CACHE_DIR_NAME).apply { mkdirs() }
    }

    /**
     * Reactive stream of deduplicated resorts ordered by priority:
     * 1. User-pinned favorites (`filesDir/favorite_resorts.json`)
     * 2. Visited resorts derived from completed sessions & GPS centroids
     * 3. Downloaded offline resort packs (`ResortOfflineManager`)
     */
    fun observeAvailableResorts(): Flow<List<FavoriteResort>> {
        val favoritesFlow = pinnedFavoritesState.onStart {
            ensureFavoritesLoaded()
        }
        return combine(
            favoritesFlow,
            skiSessionRepository.observeAllSessions(),
            skiSessionRepository.observeAllSessionSilhouettePoints(),
            resortOfflineManager.downloadedPacks
        ) { pinned, sessions, silhouettes, offlinePacks ->
            val visited = extractVisitedResorts(sessions, silhouettes)
            val offline = extractOfflinePackResorts(offlinePacks)
            val presets = RegionalResortCatalog.orderedPresetsForLocale(
                Locale.getDefault().toLanguageTag()
            ).map { it.toFavoriteResort() }
            mergeAndDeduplicateResorts(
                pinned = pinned,
                visited = visited,
                offlinePacks = offline,
                presets = presets
            )
        }.flowOn(ioDispatcher)
    }

    fun refreshOfflinePacks() {
        resortOfflineManager.refreshDownloadedPacks()
    }

    suspend fun getPinnedResorts(): List<FavoriteResort> {
        ensureFavoritesLoaded()
        return pinnedFavoritesState.value
    }

    suspend fun pinFavoriteResort(resort: FavoriteResort): List<FavoriteResort> =
        withContext(ioDispatcher) {
            ensureFavoritesLoaded()
            favoritesMutex.withLock {
                val pinnedEntry = resort.copy(
                    isPinned = true,
                    source = ResortSource.PINNED
                )
                val current = pinnedFavoritesState.value
                val existingIdx = current.indexOfFirst { existing ->
                    existing.id == pinnedEntry.id || areSameResort(existing, pinnedEntry)
                }
                val updated = if (existingIdx >= 0) {
                    current.toMutableList().apply {
                        val existing = this[existingIdx]
                        this[existingIdx] = pinnedEntry.copy(
                            summitElevationMeters = pinnedEntry.summitElevationMeters
                                ?: existing.summitElevationMeters,
                            baseElevationMeters = pinnedEntry.baseElevationMeters
                                ?: existing.baseElevationMeters,
                            countryCode = pinnedEntry.countryCode ?: existing.countryCode,
                            adminRegion = pinnedEntry.adminRegion ?: existing.adminRegion
                        )
                    }
                } else {
                    listOf(pinnedEntry) + current
                }
                persistPinnedLocked(updated)
                pinnedFavoritesState.value = updated
                updated
            }
        }

    suspend fun unpinFavoriteResort(resortId: String): List<FavoriteResort> =
        withContext(ioDispatcher) {
            ensureFavoritesLoaded()
            favoritesMutex.withLock {
                val updated = pinnedFavoritesState.value.filterNot { it.id == resortId }
                persistPinnedLocked(updated)
                pinnedFavoritesState.value = updated
                updated
            }
        }

    /**
     * Searches worldwide ski resorts, valleys, and alpine summits via Open-Meteo Geocoding API
     * (no API key required).
     */
    suspend fun searchResorts(
        query: String,
        language: String = Locale.getDefault().language.ifBlank { "en" }
    ): Result<List<FavoriteResort>> = withContext(ioDispatcher) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_QUERY_LENGTH) {
            return@withContext Result.success(emptyList())
        }
        ensureFavoritesLoaded()
        val pinned = pinnedFavoritesState.value
        val normalizedLang = language.lowercase(Locale.ROOT).take(2).ifBlank { "en" }

        val localPresetMatches = RegionalResortCatalog.searchPresets(trimmed).map { preset ->
            val candidate = preset.toFavoriteResort()
            val alreadyPinned = pinned.any { existing ->
                existing.id == candidate.id || areSameResort(existing, candidate)
            }
            candidate.copy(isPinned = alreadyPinned)
        }

        try {
            val response = geocodingApi.searchLocations(
                query = trimmed,
                count = SEARCH_RESULT_LIMIT,
                language = normalizedLang
            )
            val mapped = response.results.map { dto ->
                val adminRegion = listOfNotNull(
                    dto.admin1?.trim()?.takeIf {
                        it.isNotEmpty() && !it.equals(dto.name, ignoreCase = true)
                    },
                    dto.country?.trim()?.takeIf { it.isNotEmpty() }
                ).joinToString(", ").takeIf { it.isNotEmpty() }

                val candidate = FavoriteResort(
                    id = "geo_${dto.id}",
                    name = dto.name.trim(),
                    countryCode = dto.countryCode?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() },
                    latitude = dto.latitude,
                    longitude = dto.longitude,
                    summitElevationMeters = dto.elevation?.roundToInt()?.takeIf { it > 0 },
                    baseElevationMeters = null,
                    isPinned = false,
                    source = ResortSource.SEARCH,
                    adminRegion = adminRegion
                )
                val alreadyPinned = pinned.any { existing ->
                    existing.id == candidate.id || areSameResort(existing, candidate)
                }
                candidate.copy(isPinned = alreadyPinned)
            }
            val mergedResults = ArrayList<FavoriteResort>(localPresetMatches.size + mapped.size)
            mergedResults.addAll(localPresetMatches)
            for (remote in mapped) {
                if (mergedResults.none { areSameResort(it, remote) }) {
                    mergedResults.add(remote)
                }
            }
            Result.success(mergedResults)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (localPresetMatches.isNotEmpty()) {
                Result.success(localPresetMatches)
            } else {
                Result.failure(t)
            }
        }
    }

    /**
     * Loads the 7–10 day ski snow forecast for [resort]. Serves fresh JSON disk cache (2-hour TTL)
     * unless [forceRefresh] is `true`, and degrades gracefully to stale cached data (`isStale = true`)
     * whenever the network is unreachable.
     */
    suspend fun getForecast(
        resort: FavoriteResort,
        forceRefresh: Boolean = false
    ): Result<ResortSnowForecast> = withContext(ioDispatcher) {
        val lockKey = buildSafeCacheId(resort)
        val mutex = forecastLocks.computeIfAbsent(lockKey) { Mutex() }
        mutex.withLock {
            val nowMs = System.currentTimeMillis()
            val cached = readCachedForecast(resort)
            if (!forceRefresh && cached != null && (nowMs - cached.fetchedAtEpochMs) < CACHE_TTL_MS) {
                return@withLock Result.success(cached.copy(resort = resort, isStale = false))
            }

            try {
                val elevationQuery = resort.summitElevationMeters?.takeIf { it > 0 }
                val response = openMeteoApi.getMountainSnowForecast(
                    latitude = resort.latitude,
                    longitude = resort.longitude,
                    elevationMeters = elevationQuery
                )
                val hourly = response.hourly
                val timezoneId = response.timezone?.trim()?.takeIf { it.isNotEmpty() }
                    ?: ZoneId.systemDefault().id
                val zoneId = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.systemDefault())
                val resolvedElevation = elevationQuery ?: response.elevation?.roundToInt()?.takeIf { it > 0 }

                val input = HourlySnowForecastInput(
                    timeIso = hourly?.time.orEmpty(),
                    temperatureC = hourly?.temperatureC.orEmpty(),
                    snowfallCm = hourly?.snowfallCm.orEmpty(),
                    snowDepthMeters = hourly?.snowDepthMeters.orEmpty(),
                    freezingLevelMeters = hourly?.freezingLevelMeters.orEmpty(),
                    windSpeedMps = hourly?.windSpeedMps.orEmpty(),
                    windGustsMps = hourly?.windGustsMps.orEmpty(),
                    weatherCode = hourly?.weatherCode.orEmpty(),
                    precipProbabilityPct = hourly?.precipProbabilityPct.orEmpty()
                )

                val forecast = SnowForecastCalculator.calculate(
                    resort = resort.copy(
                        summitElevationMeters = resort.summitElevationMeters ?: resolvedElevation
                    ),
                    input = input,
                    fetchedAtEpochMs = nowMs,
                    timezoneId = timezoneId,
                    resolvedSummitElevationMeters = resolvedElevation,
                    nowLocalDateTime = LocalDateTime.now(zoneId)
                )
                writeCachedForecast(resort, forecast)
                Result.success(forecast.copy(isStale = false))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (cached != null) {
                    Result.success(cached.copy(resort = resort, isStale = true))
                } else {
                    Result.failure(t)
                }
            }
        }
    }

    private suspend fun ensureFavoritesLoaded() {
        if (favoritesLoaded) return
        withContext(ioDispatcher) {
            favoritesMutex.withLock {
                if (favoritesLoaded) return@withLock
                val loaded = readPinnedLocked()
                pinnedFavoritesState.value = loaded
                favoritesLoaded = true
            }
        }
    }

    private fun readPinnedLocked(): List<FavoriteResort> {
        if (!favoritesFile.isFile || favoritesFile.length() == 0L) return emptyList()
        return runCatching {
            json.decodeFromString(
                ListSerializer(FavoriteResort.serializer()),
                favoritesFile.readText(Charsets.UTF_8)
            ).map { it.copy(isPinned = true, source = ResortSource.PINNED) }
        }.getOrDefault(emptyList())
    }

    private fun persistPinnedLocked(resorts: List<FavoriteResort>) {
        runCatching {
            val payload = json.encodeToString(
                ListSerializer(FavoriteResort.serializer()),
                resorts
            )
            val tmpFile = File(context.filesDir, "$FAVORITE_RESORTS_FILENAME.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            if (!tmpFile.renameTo(favoritesFile)) {
                favoritesFile.writeText(payload, Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    private fun readCachedForecast(resort: FavoriteResort): ResortSnowForecast? {
        val file = cacheFileFor(resort)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(
                ResortSnowForecast.serializer(),
                file.readText(Charsets.UTF_8)
            )
        }.getOrNull()
    }

    private fun writeCachedForecast(resort: FavoriteResort, forecast: ResortSnowForecast) {
        runCatching {
            val file = cacheFileFor(resort)
            val payload = json.encodeToString(ResortSnowForecast.serializer(), forecast)
            val tmpFile = File(file.parentFile, "${file.name}.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    private fun cacheFileFor(resort: FavoriteResort): File {
        val safeId = buildSafeCacheId(resort)
        return File(forecastCacheDir, "$safeId.json")
    }

    companion object {
        private const val FAVORITE_RESORTS_FILENAME = "favorite_resorts.json"
        private const val FORECAST_CACHE_DIR_NAME = "snow_forecast_cache"
        private const val CACHE_TTL_MS = 2L * 60L * 60L * 1_000L
        private const val MIN_SEARCH_QUERY_LENGTH = 2
        private const val SEARCH_RESULT_LIMIT = 15
        private const val HARD_PROXIMITY_DEDUPE_METERS = 1_500.0
        private const val SOFT_PROXIMITY_DEDUPE_METERS = 4_000.0

        private val SAFE_CACHE_ID_REGEX = Regex("[^A-Za-z0-9._-]")

        internal fun buildSafeCacheId(resort: FavoriteResort): String {
            val base = resort.id.trim().ifEmpty {
                String.format(Locale.US, "coord_%.3f_%.3f", resort.latitude, resort.longitude)
            }
            return SAFE_CACHE_ID_REGEX.replace(base, "_").take(80)
        }

        internal fun normalizeResortName(name: String): String =
            TextNormalizer.normalizeAlphanumeric(name)

        internal fun extractVisitedResorts(
            sessions: List<SkiSession>,
            silhouettesBySession: Map<String, List<SessionSilhouetteSample>>
        ): List<FavoriteResort> {
            data class VisitedAcc(
                val displayName: String,
                var latSum: Double = 0.0,
                var lonSum: Double = 0.0,
                var centroidCount: Int = 0,
                var maxAltMeters: Double = Double.NEGATIVE_INFINITY,
                var minAltMeters: Double = Double.POSITIVE_INFINITY,
                var lastVisitedEpochMs: Long = Long.MIN_VALUE
            )

            val grouped = LinkedHashMap<String, VisitedAcc>()
            for (session in sessions) {
                if (session.isRecording) continue
                val rawName = session.resortName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val key = normalizeResortName(rawName)
                if (key.isEmpty()) continue

                val acc = grouped.getOrPut(key) { VisitedAcc(displayName = rawName) }
                if (session.startTimeEpochMs > acc.lastVisitedEpochMs) {
                    acc.lastVisitedEpochMs = session.startTimeEpochMs
                }
                if (session.maxAltitudeMeters.isFinite() && session.maxAltitudeMeters > 50.0) {
                    if (session.maxAltitudeMeters > acc.maxAltMeters) {
                        acc.maxAltMeters = session.maxAltitudeMeters
                    }
                }
                if (session.minAltitudeMeters.isFinite() && session.minAltitudeMeters > 0.0) {
                    if (session.minAltitudeMeters < acc.minAltMeters) {
                        acc.minAltMeters = session.minAltitudeMeters
                    }
                }
                val samples = silhouettesBySession[session.id].orEmpty()
                if (samples.isNotEmpty()) {
                    val centroid = SeasonPassportCalculator.computeCentroid(
                        samples.map { it.latitude to it.longitude }
                    )
                    if (centroid != null && centroid.isValid()) {
                        acc.latSum += centroid.latitude
                        acc.lonSum += centroid.longitude
                        acc.centroidCount += 1
                    }
                }
            }

            return grouped.entries
                .sortedByDescending { it.value.lastVisitedEpochMs }
                .mapNotNull { (normalizedKey, acc) ->
                    if (acc.centroidCount <= 0) return@mapNotNull null
                    val summit = acc.maxAltMeters.takeIf { it.isFinite() && it > 50.0 }?.roundToInt()
                    val base = acc.minAltMeters.takeIf { it.isFinite() && it > 0.0 }?.roundToInt()
                    FavoriteResort(
                        id = "visited_${normalizedKey.replace(' ', '_')}",
                        name = acc.displayName,
                        countryCode = null,
                        latitude = acc.latSum / acc.centroidCount,
                        longitude = acc.lonSum / acc.centroidCount,
                        summitElevationMeters = summit,
                        baseElevationMeters = base,
                        isPinned = false,
                        source = ResortSource.VISITED
                    )
                }
        }

        internal fun extractOfflinePackResorts(
            packs: List<DownloadedResortPack>
        ): List<FavoriteResort> {
            return packs
                .sortedByDescending { it.downloadedAtEpochMs }
                .mapNotNull { pack ->
                    val lat = pack.centerLat ?: return@mapNotNull null
                    val lon = pack.centerLon ?: return@mapNotNull null
                    if (!lat.isFinite() || !lon.isFinite() || (lat == 0.0 && lon == 0.0)) {
                        return@mapNotNull null
                    }
                    FavoriteResort(
                        id = "offline_${pack.regionId}",
                        name = pack.name.trim(),
                        countryCode = null,
                        latitude = lat,
                        longitude = lon,
                        summitElevationMeters = null,
                        baseElevationMeters = null,
                        isPinned = false,
                        source = ResortSource.OFFLINE_PACK
                    )
                }
        }

        private data class ResortDedupeIdentity(
            val resort: FavoriteResort,
            val normName: String,
            val presetId: String?,
            val isNameMatchedToPreset: Boolean
        )

        private fun buildDedupeIdentity(resort: FavoriteResort): ResortDedupeIdentity {
            val norm = normalizeResortName(resort.name)
            val directPreset = RegionalResortCatalog.findById(resort.id)
            val matchedPreset = directPreset ?: RegionalResortCatalog.matchPreset(
                resortName = resort.name,
                latitude = resort.latitude,
                longitude = resort.longitude
            )
            val nameMatched = matchedPreset != null && (
                resort.source == ResortSource.PRESET ||
                    directPreset != null ||
                    RegionalResortCatalog.matchPreset(resortName = resort.name)?.id == matchedPreset.id
                )
            return ResortDedupeIdentity(
                resort = resort,
                normName = norm,
                presetId = matchedPreset?.id,
                isNameMatchedToPreset = nameMatched
            )
        }

        private fun areIdentitiesSameResort(
            a: ResortDedupeIdentity,
            b: ResortDedupeIdentity
        ): Boolean {
            if (a.resort.id == b.resort.id) return true
            if (a.normName.isNotEmpty() && a.normName == b.normName) return true
            if (a.presetId != null && a.presetId == b.presetId &&
                (a.isNameMatchedToPreset || b.isNameMatchedToPreset)
            ) {
                return true
            }
            val distMeters = GeoMath.haversineDistanceMeters(
                lat1 = a.resort.latitude,
                lon1 = a.resort.longitude,
                lat2 = b.resort.latitude,
                lon2 = b.resort.longitude
            )
            if (distMeters <= HARD_PROXIMITY_DEDUPE_METERS) return true
            if (distMeters <= SOFT_PROXIMITY_DEDUPE_METERS &&
                a.normName.isNotEmpty() && b.normName.isNotEmpty()
            ) {
                if (a.normName.contains(b.normName) || b.normName.contains(a.normName)) return true
                if (a.normName.startsWith("resort ") || b.normName.startsWith("resort ")) return true
            }
            return false
        }

        internal fun mergeAndDeduplicateResorts(
            pinned: List<FavoriteResort>,
            visited: List<FavoriteResort>,
            offlinePacks: List<FavoriteResort>,
            presets: List<FavoriteResort> = emptyList()
        ): List<FavoriteResort> {
            val totalCapacity = pinned.size + visited.size + offlinePacks.size + presets.size
            val result = ArrayList<ResortDedupeIdentity>(totalCapacity)

            for (item in pinned) {
                val identity = buildDedupeIdentity(
                    item.copy(isPinned = true, source = ResortSource.PINNED)
                )
                if (result.none { areIdentitiesSameResort(it, identity) }) {
                    result.add(identity)
                }
            }

            val candidates = ArrayList<FavoriteResort>(visited.size + offlinePacks.size + presets.size)
            candidates.addAll(visited)
            candidates.addAll(offlinePacks)
            candidates.addAll(presets)

            for (candidate in candidates) {
                val candidateId = buildDedupeIdentity(candidate)
                val matchIdx = result.indexOfFirst { existing ->
                    areIdentitiesSameResort(existing, candidateId)
                }
                if (matchIdx >= 0) {
                    val existingIdentity = result[matchIdx]
                    val existing = existingIdentity.resort
                    // Enrich existing pinned/visited entry with summit/base elevations and metadata if missing.
                    if (existing.summitElevationMeters == null ||
                        existing.baseElevationMeters == null ||
                        existing.countryCode == null ||
                        existing.adminRegion == null
                    ) {
                        result[matchIdx] = existingIdentity.copy(
                            resort = existing.copy(
                                summitElevationMeters = existing.summitElevationMeters
                                    ?: candidate.summitElevationMeters,
                                baseElevationMeters = existing.baseElevationMeters
                                    ?: candidate.baseElevationMeters,
                                countryCode = existing.countryCode ?: candidate.countryCode,
                                adminRegion = existing.adminRegion ?: candidate.adminRegion
                            )
                        )
                    }
                } else {
                    result.add(candidateId)
                }
            }

            return result.map { it.resort }
        }

        internal fun areSameResort(a: FavoriteResort, b: FavoriteResort): Boolean =
            areIdentitiesSameResort(buildDedupeIdentity(a), buildDedupeIdentity(b))
    }
}
