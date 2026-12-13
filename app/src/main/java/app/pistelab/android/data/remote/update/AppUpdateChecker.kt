package app.pistelab.android.data.remote.update

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import app.pistelab.android.BuildConfig
import app.pistelab.android.di.IoDispatcher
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
    val releaseSummary: String
)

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
        get() = availableUpdate != null && dismissedBannerTag != availableUpdate.tagName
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
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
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

    private val _state = MutableStateFlow(
        AppUpdateState(
            installedVersion = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME),
            availableUpdate = loadCachedUpdateIfStillNewer(),
            dismissedBannerTag = prefs.getString(KEY_DISMISSED_BANNER_TAG, null)
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    /**
     * Triggers a silent background check on app startup if at least [AUTO_CHECK_INTERVAL_MS]
     * has elapsed since the previous check.
     */
    fun checkOnStartupIfDue() {
        val now = System.currentTimeMillis()
        val lastChecked = prefs.getLong(KEY_LAST_CHECK_EPOCH_MS, 0L)
        if (now - lastChecked < AUTO_CHECK_INTERVAL_MS) {
            return
        }
        appScope.launch {
            performCheck(forceNotify = false)
        }
    }

    /**
     * Explicitly triggered by the user from Settings ("Check for updates").
     */
    suspend fun checkNowManual() {
        performCheck(forceNotify = true)
    }

    fun dismissBannerForVersion(tagName: String) {
        prefs.edit { putString(KEY_DISMISSED_BANNER_TAG, tagName) }
        _state.update { it.copy(dismissedBannerTag = tagName) }
    }

    private suspend fun performCheck(forceNotify: Boolean) {
        if (_state.value.isChecking) return
        _state.update { it.copy(isChecking = true, lastCheckFailed = false) }

        val fetchResult = runCatching { fetchLatestRelease() }
        val installed = AppVersionComparator.normalizeVersion(BuildConfig.VERSION_NAME)

        fetchResult.onSuccess { dto ->
            val now = System.currentTimeMillis()
            prefs.edit { putLong(KEY_LAST_CHECK_EPOCH_MS, now) }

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
                val directApkUrl = AppVersionComparator.selectPreferredDownloadUrl(
                    assets = dto.assets.map { it.name to it.browserDownloadUrl },
                    releaseHtmlUrl = releasePageUrl
                )
                val summary = AppVersionComparator.extractShortReleaseSummary(dto.body)
                val update = AvailableAppUpdate(
                    versionName = remoteVersion,
                    tagName = remoteTag.ifEmpty { "v$remoteVersion" },
                    directApkUrl = directApkUrl,
                    releasePageUrl = releasePageUrl,
                    releaseSummary = summary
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

    private suspend fun fetchLatestRelease(): GitHubReleaseDto = withContext(ioDispatcher) {
        val request = Request.Builder()
            .url(LATEST_RELEASE_API_URL)
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("GitHub releases API returned HTTP ${response.code}")
            }
            val bodyStr = response.body?.string()
                ?: throw IllegalStateException("Empty GitHub releases response")
            json.decodeFromString<GitHubReleaseDto>(bodyStr)
        }
    }

    private fun persistCachedUpdate(update: AvailableAppUpdate) {
        prefs.edit {
            putString(KEY_CACHED_VERSION, update.versionName)
            putString(KEY_CACHED_TAG, update.tagName)
            putString(KEY_CACHED_APK_URL, update.directApkUrl)
            putString(KEY_CACHED_PAGE_URL, update.releasePageUrl)
            putString(KEY_CACHED_SUMMARY, update.releaseSummary)
        }
    }

    private fun clearCachedUpdate() {
        prefs.edit {
            remove(KEY_CACHED_VERSION)
            remove(KEY_CACHED_TAG)
            remove(KEY_CACHED_APK_URL)
            remove(KEY_CACHED_PAGE_URL)
            remove(KEY_CACHED_SUMMARY)
        }
    }

    private fun loadCachedUpdateIfStillNewer(): AvailableAppUpdate? {
        val version = prefs.getString(KEY_CACHED_VERSION, null).orEmpty()
        val tag = prefs.getString(KEY_CACHED_TAG, null).orEmpty()
        val apkUrl = prefs.getString(KEY_CACHED_APK_URL, null).orEmpty()
        val pageUrl = prefs.getString(KEY_CACHED_PAGE_URL, null).orEmpty()
        val summary = prefs.getString(KEY_CACHED_SUMMARY, null).orEmpty()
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
            releaseSummary = summary
        )
    }

    companion object {
        const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/SomPanSveta/PisteLab/releases/latest"
        const val FALLBACK_RELEASES_URL =
            "https://github.com/SomPanSveta/PisteLab/releases/latest"

        private const val PREFS_NAME = "pistelab_app_updates"
        private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours

        private const val KEY_LAST_CHECK_EPOCH_MS = "last_check_epoch_ms"
        private const val KEY_LAST_NOTIFIED_TAG = "last_notified_tag"
        private const val KEY_DISMISSED_BANNER_TAG = "dismissed_banner_tag"
        private const val KEY_CACHED_VERSION = "cached_version"
        private const val KEY_CACHED_TAG = "cached_tag"
        private const val KEY_CACHED_APK_URL = "cached_apk_url"
        private const val KEY_CACHED_PAGE_URL = "cached_page_url"
        private const val KEY_CACHED_SUMMARY = "cached_summary"
    }
}
