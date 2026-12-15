package app.pistelab.android.data.remote.update

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import app.pistelab.android.BuildConfig
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.ApkIntegrityVerifier
import app.pistelab.android.domain.engine.AppVersionComparator
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Immutable
data class AvailableAppUpdate(
    val versionName: String,
    val tagName: String,
    val directApkUrl: String,
    val releasePageUrl: String,
    val releaseSummary: String,
    val apkFileName: String? = null,
    val expectedSizeBytes: Long? = null,
    val expectedSha256: String? = null,
    val checksumAssetUrl: String? = null
) {
    val hasDirectApkAsset: Boolean
        get() = directApkUrl.endsWith(".apk", ignoreCase = true) || !apkFileName.isNullOrBlank()
}

@Immutable
data class AppUpdateState(
    val installedVersion: String = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME),
    val availableUpdate: AvailableAppUpdate? = null,
    val isChecking: Boolean = false,
    val hasCheckedSuccessfully: Boolean = false,
    val lastCheckFailed: Boolean = false,
    val dismissedBannerTag: String? = null
) {
    val shouldShowInAppBanner: Boolean
        get() = BuildConfig.ENABLE_SELF_UPDATER &&
            availableUpdate != null &&
            dismissedBannerTag != availableUpdate.tagName
}

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("body") val body: String? = null,
    @SerialName("draft") val draft: Boolean = false,
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("assets") val assets: List<GitHubReleaseAssetDto> = emptyList()
)

@Serializable
internal data class GitHubReleaseAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    @SerialName("size") val size: Long = 0L,
    @SerialName("digest") val digest: String? = null
)

/**
 * Checks GitHub Releases (`SomPanSveta/PisteLab`) for newer APK builds, posts a system update
 * notification (once per release version), and exposes reactive state for the in-app banner and
 * Settings update card.
 */
@Singleton
class AppUpdateChecker @Inject constructor(
    @ApplicationContext context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val notificationHelper: UpdateNotificationHelper
) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val appScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var lastLaunchTriggerMs: Long = 0L

    private val _state = MutableStateFlow(
        AppUpdateState(
            installedVersion = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME),
            availableUpdate = loadCachedUpdateIfStillNewer(),
            dismissedBannerTag = prefs.getString(KEY_DISMISSED_BANNER_TAG, null)
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    /**
     * Triggers a silent background check on every app launch (cold start or foreground resume),
     * guarded only by a short in-memory debounce so simultaneous `Application.onCreate` and
     * `MainActivity.onStart` calls do not fire duplicate requests. Uses conditional `If-None-Match`
     * ETags so unchanged checks return HTTP 304 without counting toward GitHub API rate limits.
     */
    fun checkOnAppLaunch() {
        if (!BuildConfig.ENABLE_SELF_UPDATER) return
        val now = System.currentTimeMillis()
        if (now - lastLaunchTriggerMs < LAUNCH_DEBOUNCE_MS) {
            return
        }
        lastLaunchTriggerMs = now
        appScope.launch {
            performCheck(forceNotify = false)
        }
    }

    /**
     * Backwards-compatible alias for [checkOnAppLaunch].
     */
    fun checkOnStartupIfDue() {
        checkOnAppLaunch()
    }

    /**
     * Explicitly triggered by the user from Settings ("Check for updates").
     */
    suspend fun checkNowManual() {
        if (!BuildConfig.ENABLE_SELF_UPDATER) return
        performCheck(forceNotify = true)
    }

    fun dismissBannerForVersion(tagName: String) {
        prefs.edit { putString(KEY_DISMISSED_BANNER_TAG, tagName) }
        _state.update { it.copy(dismissedBannerTag = tagName) }
    }

    private suspend fun performCheck(forceNotify: Boolean) {
        if (!BuildConfig.ENABLE_SELF_UPDATER) return
        if (_state.value.isChecking) return
        _state.update { it.copy(isChecking = true, lastCheckFailed = false) }

        val fetchResult = runCatching { fetchLatestRelease(useConditionalEtag = !forceNotify) }
        val installed = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME)

        fetchResult.onSuccess { outcome ->
            val now = System.currentTimeMillis()
            prefs.edit { putLong(KEY_LAST_CHECK_EPOCH_MS, now) }

            when (outcome) {
                is LatestReleaseFetchOutcome.NotModified -> {
                    val cached = loadCachedUpdateIfStillNewer()
                    _state.update {
                        it.copy(
                            installedVersion = installed,
                            availableUpdate = cached,
                            isChecking = false,
                            hasCheckedSuccessfully = true,
                            lastCheckFailed = false,
                            dismissedBannerTag = prefs.getString(KEY_DISMISSED_BANNER_TAG, null)
                        )
                    }
                    return
                }
                is LatestReleaseFetchOutcome.Release -> {
                    val dto = outcome.dto
                    outcome.etag?.takeIf { it.isNotBlank() }?.let { etag ->
                        prefs.edit { putString(KEY_LAST_ETAG, etag) }
                    }
                    val remoteTag = dto.tagName.trim()
                    val remoteVersion = AppVersionComparator.normalizeVersion(remoteTag)
                    val isEligible = !dto.draft &&
                        !dto.prerelease &&
                        remoteVersion.isNotEmpty() &&
                        AppVersionComparator.isNewerVersion(installed, remoteTag)

                    if (isEligible) {
                        val releasePageUrl = dto.htmlUrl
                            .takeIf { it.startsWith("https://", ignoreCase = true) }
                            ?: FALLBACK_RELEASES_URL
                        val assetPairs = dto.assets.map { it.name to it.browserDownloadUrl }
                        val directApkUrl = AppVersionComparator.selectPreferredDownloadUrl(
                            assets = assetPairs,
                            releaseHtmlUrl = releasePageUrl
                        )
                        val selectedAsset = dto.assets.firstOrNull { it.browserDownloadUrl == directApkUrl }
                        val apkFileName = selectedAsset?.name?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                        val expectedSha256 = ApkIntegrityVerifier.parseDigest(selectedAsset?.digest)
                        val checksumAssetUrl = ApkIntegrityVerifier.selectChecksumAssetUrl(
                            assets = assetPairs,
                            apkAssetName = apkFileName
                        )
                        val summary = AppVersionComparator.extractShortReleaseSummary(dto.body)
                        val update = AvailableAppUpdate(
                            versionName = remoteVersion,
                            tagName = remoteTag.ifEmpty { "v$remoteVersion" },
                            directApkUrl = directApkUrl,
                            releasePageUrl = releasePageUrl,
                            releaseSummary = summary,
                            apkFileName = apkFileName,
                            expectedSizeBytes = selectedAsset?.size?.takeIf { it > 0L },
                            expectedSha256 = expectedSha256,
                            checksumAssetUrl = checksumAssetUrl
                        )
                        persistCachedUpdate(update)

                        val previouslyNotifiedTag = prefs.getString(KEY_LAST_NOTIFIED_TAG, null)
                        if (forceNotify || previouslyNotifiedTag != update.tagName) {
                            val posted = notificationHelper.showUpdateAvailableNotification(update)
                            if (posted) {
                                prefs.edit { putString(KEY_LAST_NOTIFIED_TAG, update.tagName) }
                            }
                        }

                        val dismissedTag = if (forceNotify) {
                            prefs.edit { remove(KEY_DISMISSED_BANNER_TAG) }
                            null
                        } else {
                            prefs.getString(KEY_DISMISSED_BANNER_TAG, null)
                        }

                        _state.update {
                            it.copy(
                                installedVersion = installed,
                                availableUpdate = update,
                                isChecking = false,
                                hasCheckedSuccessfully = true,
                                lastCheckFailed = false,
                                dismissedBannerTag = dismissedTag
                            )
                        }
                    } else {
                        clearCachedUpdate()
                        _state.update {
                            it.copy(
                                installedVersion = installed,
                                availableUpdate = null,
                                isChecking = false,
                                hasCheckedSuccessfully = true,
                                lastCheckFailed = false
                            )
                        }
                    }
                }
            }
        }.onFailure {
            _state.update {
                it.copy(
                    installedVersion = installed,
                    isChecking = false,
                    lastCheckFailed = true
                )
            }
        }
    }

    private sealed interface LatestReleaseFetchOutcome {
        data object NotModified : LatestReleaseFetchOutcome
        data class Release(val dto: GitHubReleaseDto, val etag: String?) : LatestReleaseFetchOutcome
    }

    private suspend fun fetchLatestRelease(
        useConditionalEtag: Boolean
    ): LatestReleaseFetchOutcome = withContext(ioDispatcher) {
        val requestBuilder = Request.Builder()
            .url(LATEST_RELEASE_API_URL)
            .header("Accept", "application/vnd.github+json")
            .get()
        if (useConditionalEtag) {
            prefs.getString(KEY_LAST_ETAG, null)
                ?.takeIf { it.isNotBlank() }
                ?.let { requestBuilder.header("If-None-Match", it) }
        }

        okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == 304) {
                return@use LatestReleaseFetchOutcome.NotModified
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("GitHub releases API returned HTTP ${response.code}")
            }
            val bodyStr = response.body?.string()
                ?: throw IllegalStateException("Empty GitHub releases response")
            LatestReleaseFetchOutcome.Release(
                dto = json.decodeFromString<GitHubReleaseDto>(bodyStr),
                etag = response.header("ETag")
            )
        }
    }

    private fun persistCachedUpdate(update: AvailableAppUpdate) {
        prefs.edit {
            putString(KEY_CACHED_VERSION, update.versionName)
            putString(KEY_CACHED_TAG, update.tagName)
            putString(KEY_CACHED_APK_URL, update.directApkUrl)
            putString(KEY_CACHED_PAGE_URL, update.releasePageUrl)
            putString(KEY_CACHED_SUMMARY, update.releaseSummary)
            putString(KEY_CACHED_APK_NAME, update.apkFileName)
            if (update.expectedSizeBytes != null && update.expectedSizeBytes > 0L) {
                putLong(KEY_CACHED_APK_SIZE, update.expectedSizeBytes)
            } else {
                remove(KEY_CACHED_APK_SIZE)
            }
            putString(KEY_CACHED_EXPECTED_SHA256, update.expectedSha256)
            putString(KEY_CACHED_CHECKSUM_URL, update.checksumAssetUrl)
        }
    }

    private fun clearCachedUpdate() {
        prefs.edit {
            remove(KEY_CACHED_VERSION)
            remove(KEY_CACHED_TAG)
            remove(KEY_CACHED_APK_URL)
            remove(KEY_CACHED_PAGE_URL)
            remove(KEY_CACHED_SUMMARY)
            remove(KEY_CACHED_APK_NAME)
            remove(KEY_CACHED_APK_SIZE)
            remove(KEY_CACHED_EXPECTED_SHA256)
            remove(KEY_CACHED_CHECKSUM_URL)
        }
    }

    private fun loadCachedUpdateIfStillNewer(): AvailableAppUpdate? {
        val version = prefs.getString(KEY_CACHED_VERSION, null).orEmpty()
        val tag = prefs.getString(KEY_CACHED_TAG, null).orEmpty()
        val apkUrl = prefs.getString(KEY_CACHED_APK_URL, null).orEmpty()
        val pageUrl = prefs.getString(KEY_CACHED_PAGE_URL, null).orEmpty()
        val summary = prefs.getString(KEY_CACHED_SUMMARY, null).orEmpty()
        val apkName = prefs.getString(KEY_CACHED_APK_NAME, null)
        val apkSize = prefs.getLong(KEY_CACHED_APK_SIZE, 0L).takeIf { it > 0L }
        val expectedSha256 = prefs.getString(KEY_CACHED_EXPECTED_SHA256, null)
        val checksumUrl = prefs.getString(KEY_CACHED_CHECKSUM_URL, null)
        if (version.isBlank() || apkUrl.isBlank()) return null

        val installed = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME)
        if (!AppVersionComparator.isNewerVersion(installed, tag.ifBlank { version })) {
            clearCachedUpdate()
            return null
        }
        return AvailableAppUpdate(
            versionName = version,
            tagName = tag.ifBlank { "v$version" },
            directApkUrl = apkUrl,
            releasePageUrl = pageUrl.ifBlank { FALLBACK_RELEASES_URL },
            releaseSummary = summary,
            apkFileName = apkName,
            expectedSizeBytes = apkSize,
            expectedSha256 = expectedSha256,
            checksumAssetUrl = checksumUrl
        )
    }

    companion object {
        const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/SomPanSveta/PisteLab/releases/latest"
        const val FALLBACK_RELEASES_URL =
            "https://github.com/SomPanSveta/PisteLab/releases/latest"

        private const val PREFS_NAME = "pistelab_app_updates"
        private const val LAUNCH_DEBOUNCE_MS = 15_000L // Prevents duplicate back-to-back calls within 15s

        private const val KEY_LAST_CHECK_EPOCH_MS = "last_check_epoch_ms"
        private const val KEY_LAST_ETAG = "last_etag"
        private const val KEY_LAST_NOTIFIED_TAG = "last_notified_tag"
        private const val KEY_DISMISSED_BANNER_TAG = "dismissed_banner_tag"
        private const val KEY_CACHED_VERSION = "cached_version"
        private const val KEY_CACHED_TAG = "cached_tag"
        private const val KEY_CACHED_APK_URL = "cached_apk_url"
        private const val KEY_CACHED_PAGE_URL = "cached_page_url"
        private const val KEY_CACHED_SUMMARY = "cached_summary"
        private const val KEY_CACHED_APK_NAME = "cached_apk_name"
        private const val KEY_CACHED_APK_SIZE = "cached_apk_size"
        private const val KEY_CACHED_EXPECTED_SHA256 = "cached_expected_sha256"
        private const val KEY_CACHED_CHECKSUM_URL = "cached_checksum_url"
    }
}
