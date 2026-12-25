package app.pistelab.android.ui.map

import android.content.Context
import androidx.core.content.edit
import app.pistelab.android.BuildConfig
import app.pistelab.android.data.map.OkHttpPmTilesRangeFetcher
import app.pistelab.android.data.map.PmTilesClient
import app.pistelab.android.data.map.PmTilesInterceptor
import app.pistelab.android.domain.model.PisteLabConfig
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

/**
 * Idempotent initializer for MapLibre Native Android that:
 * - Enforces mandatory `User-Agent: PisteLab-Android/1.0` and `Referer: https://pistelab.app/` headers,
 * - Streams self-hosted `OpenSkiData` PMTiles v3 via HTTP `Range` requests + 64 MB disk LRU cache,
 * - Provides automatic fair-use fallback from `tiles.opensnowmap.org` to `tile.waymarkedtrails.org` on failure,
 * - Persists the user's selected [SkiMapBaseStyle] and `2D / 3D` pitch preference across app restarts.
 */
object MapLibreInitializer {

    private const val PREFS_NAME = "pistelab_map_prefs"
    private const val KEY_BASE_STYLE = "selected_base_style"
    private const val KEY_PITCH_3D_ENABLED = "pitch_3d_enabled"
    private const val HTTP_CACHE_SIZE_BYTES = 64L * 1024L * 1024L

    const val OFFLINE_STYLE_VIRTUAL_HOST = "offline.pistelab.local"
    const val OFFLINE_STYLE_VIRTUAL_URL = "https://offline.pistelab.local/style.json"
    const val OFFLINE_STYLE_FILENAME = "pistelab_offline_ski_style.json"

    @Volatile
    private var initialized = false

    @Volatile
    private var prefsLoaded = false

    @Volatile
    private var styleExplicitlyModified = false

    @Volatile
    private var pitchExplicitlyModified = false

    private val prefsLock = Any()
    private val httpClientLock = Any()

    @Volatile
    private var cachedMapHttpClient: OkHttpClient? = null

    @Volatile
    private var latestOfflineStyleJson: String? = null

    @Volatile
    private var prewarmedFallbackOfflineStyle: Pair<SkiMapBaseStyle, String>? = null

    fun registerOfflineStyleJson(styleJson: String) {
        latestOfflineStyleJson = styleJson
    }

    @Volatile
    private var pmTilesClient: PmTilesClient? = null

    private val _selectedBaseStyle = MutableStateFlow(SkiMapBaseStyle.WINTER_LIGHT)
    val selectedBaseStyle: StateFlow<SkiMapBaseStyle> = _selectedBaseStyle.asStateFlow()

    private val _is3dPitchEnabled = MutableStateFlow(false)
    val is3dPitchEnabled: StateFlow<Boolean> = _is3dPitchEnabled.asStateFlow()

    private val _isRadarOverlayEnabled = MutableStateFlow(false)
    val radarOverlayEnabled: StateFlow<Boolean> = _isRadarOverlayEnabled.asStateFlow()

    fun setRadarOverlayEnabled(enabled: Boolean) {
        _isRadarOverlayEnabled.value = enabled
    }

    private val sharedBaseHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .build()
    }

    private val rangeHttpClient: OkHttpClient by lazy {
        sharedBaseHttpClient.newBuilder()
            .readTimeout(18, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                    .header("Referer", "https://${PisteLabConfig.APP_DOMAIN}/")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    private fun buildMapOkHttpClient(appCtx: Context): OkHttpClient {
        val httpCacheDir = File(appCtx.cacheDir, "maplibre_http_cache")
        val pmTilesCacheDir = File(appCtx.cacheDir, "pmtiles_ski_cache")

        val clientInstance = PmTilesClient(
            archiveUrlProvider = { BuildConfig.SKI_PMTILES_URL },
            rangeFetcher = OkHttpPmTilesRangeFetcher(rangeHttpClient),
            cacheDirectory = pmTilesCacheDir
        )
        pmTilesClient = clientInstance

        return sharedBaseHttpClient.newBuilder()
            .cache(Cache(httpCacheDir, HTTP_CACHE_SIZE_BYTES))
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.host.equals(OFFLINE_STYLE_VIRTUAL_HOST, ignoreCase = true)) {
                    val activeStyle = _selectedBaseStyle.value
                    val bodyJson = latestOfflineStyleJson
                        ?: runCatching {
                            File(appCtx.filesDir, OFFLINE_STYLE_FILENAME)
                                .takeIf { it.exists() }
                                ?.readText(Charsets.UTF_8)
                                ?.also { latestOfflineStyleJson = it }
                        }.getOrNull()
                        ?: prewarmedFallbackOfflineStyle?.takeIf { it.first == activeStyle }?.second
                        ?: SkiMapStyleBuilder.buildStyleJson(
                            baseStyle = activeStyle,
                            skiPmTilesUrl = "",
                            includeFairUseRestrictedRasterOverlays = false
                        ).also { prewarmedFallbackOfflineStyle = activeStyle to it }
                    return@addInterceptor Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Cache-Control", "no-store")
                        .body(bodyJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                }
                chain.proceed(req)
            }
            .addInterceptor(PmTilesInterceptor { pmTilesClient })
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase(Locale.ROOT)

                val primaryRequest = original.newBuilder()
                    .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                    .header("Referer", "https://${PisteLabConfig.APP_DOMAIN}/")
                    .build()

                if (host == "tiles.opensnowmap.org") {
                    proceedWithWaymarkedFallback(chain, primaryRequest)
                } else {
                    chain.proceed(primaryRequest)
                }
            }
            .build()
    }

    private fun proceedWithWaymarkedFallback(
        chain: okhttp3.Interceptor.Chain,
        primaryRequest: okhttp3.Request
    ): Response {
        val fallbackUrl = buildWaymarkedSlopesFallbackUrl(primaryRequest.url.encodedPath)
        return try {
            val primaryResponse = chain.proceed(primaryRequest)
            if (primaryResponse.code >= 500 || primaryResponse.code == 403 || primaryResponse.code == 429) {
                if (fallbackUrl != null) {
                    primaryResponse.close()
                    val fallbackReq = primaryRequest.newBuilder()
                        .url(fallbackUrl)
                        .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                        .header("Referer", "https://${PisteLabConfig.APP_DOMAIN}/")
                        .build()
                    chain.proceed(fallbackReq)
                } else {
                    primaryResponse
                }
            } else {
                primaryResponse
            }
        } catch (ioe: IOException) {
            if (fallbackUrl != null) {
                val fallbackReq = primaryRequest.newBuilder()
                    .url(fallbackUrl)
                    .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                    .header("Referer", "https://${PisteLabConfig.APP_DOMAIN}/")
                    .build()
                chain.proceed(fallbackReq)
            } else {
                throw ioe
            }
        }
    }

    internal fun buildWaymarkedSlopesFallbackUrl(encodedPath: String): okhttp3.HttpUrl? {
        val match = OPENSNOWMAP_PATH_REGEX.matchEntire(encodedPath) ?: return null
        val z = match.groupValues[1]
        val x = match.groupValues[2]
        val y = match.groupValues[3]
        return "https://tile.waymarkedtrails.org/slopes/$z/$x/$y.png".toHttpUrlOrNull()
    }

    private fun ensurePrefsLoaded(appCtx: Context) {
        if (prefsLoaded) return
        synchronized(prefsLock) {
            if (prefsLoaded) return
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!styleExplicitlyModified) {
                val storedStyle = prefs.getString(KEY_BASE_STYLE, null)
                _selectedBaseStyle.value = SkiMapBaseStyle.fromStoredName(storedStyle)
            }
            if (!pitchExplicitlyModified) {
                _is3dPitchEnabled.value = prefs.getBoolean(KEY_PITCH_3D_ENABLED, false)
            }
            prefsLoaded = true
        }
    }

    private fun getOrBuildMapOkHttpClient(appCtx: Context): OkHttpClient {
        cachedMapHttpClient?.let { return it }
        return synchronized(httpClientLock) {
            cachedMapHttpClient ?: buildMapOkHttpClient(appCtx).also {
                cachedMapHttpClient = it
            }
        }
    }

    /**
     * Pre-warms MapLibre preferences, 64 MB disk-cached [OkHttpClient], offline style JSON, and
     * native library loading off the main thread so mounting a map later avoids main-thread I/O.
     */
    fun prewarm(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefsLoaded(appCtx)
        getOrBuildMapOkHttpClient(appCtx)
        if (latestOfflineStyleJson == null) {
            runCatching {
                File(appCtx.filesDir, OFFLINE_STYLE_FILENAME)
                    .takeIf { it.exists() }
                    ?.readText(Charsets.UTF_8)
            }.getOrNull()?.let { loaded ->
                if (latestOfflineStyleJson == null) {
                    latestOfflineStyleJson = loaded
                }
            }
        }
        val currentStyle = _selectedBaseStyle.value
        if (prewarmedFallbackOfflineStyle?.first != currentStyle) {
            runCatching {
                val fallbackJson = SkiMapStyleBuilder.buildStyleJson(
                    baseStyle = currentStyle,
                    skiPmTilesUrl = "",
                    includeFairUseRestrictedRasterOverlays = false
                )
                prewarmedFallbackOfflineStyle = currentStyle to fallbackJson
            }
        }
        runCatching { System.loadLibrary("maplibre") }
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            ensurePrefsLoaded(appCtx)
            val httpClient = getOrBuildMapOkHttpClient(appCtx)
            MapLibre.getInstance(appCtx)
            HttpRequestUtil.setOkHttpClient(httpClient)
            initialized = true
        }
    }

    fun selectBaseStyle(context: Context, style: SkiMapBaseStyle) {
        val appCtx = context.applicationContext
        synchronized(prefsLock) {
            styleExplicitlyModified = true
            _selectedBaseStyle.value = style
        }
        ensurePrefsLoaded(appCtx)
        appCtx
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit {
                putString(KEY_BASE_STYLE, style.name)
            }
    }

    fun togglePitch3d(context: Context) {
        selectPitch3d(context, !_is3dPitchEnabled.value)
    }

    fun set3dPitchEnabled(context: Context, enabled: Boolean) {
        selectPitch3d(context, enabled)
    }

    fun selectPitch3d(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        synchronized(prefsLock) {
            pitchExplicitlyModified = true
            _is3dPitchEnabled.value = enabled
        }
        ensurePrefsLoaded(appCtx)
        appCtx
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit {
                putBoolean(KEY_PITCH_3D_ENABLED, enabled)
            }
    }

    private val OPENSNOWMAP_PATH_REGEX =
        Regex("""^/pistes/(\d+)/(\d+)/(\d+)\.png$""", RegexOption.IGNORE_CASE)
}
