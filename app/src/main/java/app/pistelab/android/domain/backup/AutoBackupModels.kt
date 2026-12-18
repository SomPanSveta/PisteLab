package app.pistelab.android.domain.backup

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class CloudBackupDestinationType {
    NONE,
    SAF_FILE,
    SAF_FOLDER,
    WEBDAV;

    companion object {
        fun fromStorageValue(raw: String?): CloudBackupDestinationType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class AutoBackupErrorKind {
    AUTH_FAILED,
    NETWORK_ERROR,
    PERMISSION_REVOKED,
    INVALID_DESTINATION,
    EMPTY_HISTORY,
    NOT_FOUND,
    IO_ERROR;

    companion object {
        fun fromStorageValue(raw: String?): AutoBackupErrorKind? =
            entries.firstOrNull { it.name == raw }
    }
}

data class AutoBackupConfig(
    val enabled: Boolean = false,
    val destinationType: CloudBackupDestinationType = CloudBackupDestinationType.NONE,
    val destinationUriOrUrl: String? = null,
    val destinationDisplayName: String? = null,
    val webDavUsername: String? = null,
    val wifiOnly: Boolean = true,
    val maxFolderSnapshots: Int = DEFAULT_MAX_FOLDER_SNAPSHOTS
) {
    val isConfigured: Boolean
        get() = destinationType != CloudBackupDestinationType.NONE &&
            !destinationUriOrUrl.isNullOrBlank()

    companion object {
        const val DEFAULT_MAX_FOLDER_SNAPSHOTS: Int = 3
    }
}

data class AutoBackupStatus(
    val lastBackupEpochMs: Long? = null,
    val lastMutationEpochMs: Long? = null,
    val lastBackedUpSessionCount: Int = 0,
    val lastErrorKind: AutoBackupErrorKind? = null,
    val isRunning: Boolean = false
) {
    val hasPendingChanges: Boolean
        get() {
            val mutatedAt = lastMutationEpochMs ?: return false
            val backedUpAt = lastBackupEpochMs ?: return true
            return mutatedAt > backedUpAt
        }
}

data class AutoBackupState(
    val config: AutoBackupConfig = AutoBackupConfig(),
    val status: AutoBackupStatus = AutoBackupStatus(),
    val hasWebDavPassword: Boolean = false
)

enum class AutoBackupSkipReason {
    DISABLED,
    NOT_CONFIGURED,
    UP_TO_DATE
}

sealed interface AutoBackupResult {
    data class Success(
        val exportedSessions: Int,
        val exportedGearCount: Int,
        val completedAtEpochMs: Long,
        val snapshotName: String? = null
    ) : AutoBackupResult

    data class Skipped(
        val reason: AutoBackupSkipReason
    ) : AutoBackupResult

    data class Failure(
        val errorKind: AutoBackupErrorKind,
        val isTransient: Boolean = false,
        val debugDetail: String? = null
    ) : AutoBackupResult
}

enum class CloudStorageProvider {
    NONE,
    GOOGLE_DRIVE,
    ONEDRIVE,
    DROPBOX,
    NEXTCLOUD,
    LOCAL_DEVICE,
    WEBDAV,
    OTHER_CLOUD;

    val isLocalOnly: Boolean
        get() = this == LOCAL_DEVICE
}

data class CloudDestinationDescriptor(
    val provider: CloudStorageProvider = CloudStorageProvider.NONE,
    val relativePathHint: String? = null
)

data class BackupSnapshotDescriptor(
    val id: String,
    val displayName: String,
    val lastModifiedEpochMs: Long
)

enum class WebDavUrlInvalidReason {
    BLANK,
    HTTPS_REQUIRED,
    INVALID_SYNTAX,
    INVALID_HOST,
    EMBEDDED_CREDENTIALS_NOT_ALLOWED
}

sealed interface WebDavUrlValidation {
    data class Valid(
        val normalizedUrl: String,
        val displayLabel: String
    ) : WebDavUrlValidation

    data class Invalid(
        val reason: WebDavUrlInvalidReason
    ) : WebDavUrlValidation
}

/**
 * Pure-Kotlin scheduling, snapshot-rotation, filename, and WebDAV URL validation rules for
 * Automatic Cloud Backup.
 */
object AutoBackupPolicy {

    const val DEFAULT_DEBOUNCE_MS: Long = 30_000L
    const val DEFAULT_MIN_INTERVAL_MS: Long = 60_000L
    const val PERIODIC_INTERVAL_HOURS: Long = 24L
    const val SNAPSHOT_FILE_PREFIX: String = "PisteLab_AutoBackup_"
    const val SNAPSHOT_FILE_SUFFIX: String = ".zip"
    const val DEFAULT_SINGLE_FILE_NAME: String = "PisteLab_AutoBackup.zip"

    private val snapshotFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm", Locale.US)

    private val dnsLabelRegex = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val ipv6BodyRegex = Regex("^[0-9A-Fa-f:.]+$")

    /**
     * Returns `true` when an automatic backup should execute given the current [config],
     * [status], current wall-clock [nowEpochMs], and minimum cooldown [minIntervalMs].
     */
    fun isBackupDue(
        config: AutoBackupConfig,
        status: AutoBackupStatus,
        nowEpochMs: Long,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS
    ): Boolean {
        if (!config.enabled || !config.isConfigured || status.isRunning) {
            return false
        }
        val lastBackup = status.lastBackupEpochMs ?: return true
        val lastMutation = status.lastMutationEpochMs ?: return false
        if (lastMutation <= lastBackup) {
            return false
        }
        val safeMinInterval = minIntervalMs.coerceAtLeast(0L)
        return (nowEpochMs - lastBackup) >= safeMinInterval
    }

    /**
     * Given snapshot entries sorted newest-first, returns the tail entries that exceed
     * [maxSnapshots] and should be pruned. Always retains at least 1 newest snapshot.
     */
    fun <T> selectSnapshotsToPrune(
        filesSortedNewestFirst: List<T>,
        maxSnapshots: Int = AutoBackupConfig.DEFAULT_MAX_FOLDER_SNAPSHOTS
    ): List<T> {
        val keepCount = maxSnapshots.coerceAtLeast(1)
        if (filesSortedNewestFirst.size <= keepCount) {
            return emptyList()
        }
        return filesSortedNewestFirst.drop(keepCount)
    }

    fun isAutoBackupSnapshotName(displayName: String?): Boolean {
        if (displayName.isNullOrBlank()) return false
        return displayName.startsWith(SNAPSHOT_FILE_PREFIX) &&
            displayName.endsWith(SNAPSHOT_FILE_SUFFIX) &&
            displayName.length > SNAPSHOT_FILE_PREFIX.length + SNAPSHOT_FILE_SUFFIX.length
    }

    /**
     * Filters to recognized PisteLab auto-backup snapshot files and orders them newest-first using
     * provider modification time with ISO-formatted snapshot filename descending as a tie-breaker.
     */
    fun sortSnapshotsNewestFirst(
        snapshots: List<BackupSnapshotDescriptor>
    ): List<BackupSnapshotDescriptor> = snapshots
        .filter { isAutoBackupSnapshotName(it.displayName) }
        .sortedWith(
            compareByDescending<BackupSnapshotDescriptor> { it.lastModifiedEpochMs }
                .thenByDescending { it.displayName }
        )

    /**
     * Formats the rotated SAF-folder snapshot filename `PisteLab_AutoBackup_yyyy-MM-dd_HHmm.zip`.
     */
    fun buildSnapshotFileName(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val stamp = snapshotFormatter
            .withZone(zoneId)
            .format(Instant.ofEpochMilli(epochMs))
        return "$SNAPSHOT_FILE_PREFIX$stamp$SNAPSHOT_FILE_SUFFIX"
    }

    /**
     * Validates a WebDAV backup target URL.
     *
     * Requires `https://`, rejects embedded credentials (`user:pass@host`), rejects malformed or
     * incomplete hosts, and appends [DEFAULT_SINGLE_FILE_NAME] when the path ends with `/` or is
     * empty so users can paste either a folder URL or a direct `.zip` file URL.
     */
    fun validateWebDavUrl(rawUrl: String): WebDavUrlValidation {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.BLANK)
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX)
        }

        val parsed = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX)
        }

        val scheme = parsed.scheme?.lowercase(Locale.US)
        if (scheme != "https") {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.HTTPS_REQUIRED)
        }

        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.EMBEDDED_CREDENTIALS_NOT_ALLOWED)
        }

        if (parsed.rawFragment != null) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX)
        }

        val host = parsed.host
        if (host.isNullOrBlank() || !isValidWebDavHost(host)) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST)
        }

        if (parsed.port != -1 && parsed.port !in 1..65535) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST)
        }

        val rawPath = parsed.rawPath.orEmpty()
        val normalizedPath = when {
            rawPath.isEmpty() -> "/$DEFAULT_SINGLE_FILE_NAME"
            rawPath.endsWith("/") -> "$rawPath$DEFAULT_SINGLE_FILE_NAME"
            else -> rawPath
        }

        val normalizedUri = try {
            URI(
                "https",
                null,
                host,
                parsed.port,
                normalizedPath,
                parsed.rawQuery,
                null
            ).toASCIIString()
        } catch (_: URISyntaxException) {
            return WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX)
        }

        val hostWithPort = if (parsed.port != -1 && parsed.port != 443) {
            "$host:${parsed.port}"
        } else {
            host
        }
        val displayLabel = "$hostWithPort$normalizedPath"

        return WebDavUrlValidation.Valid(
            normalizedUrl = normalizedUri,
            displayLabel = displayLabel
        )
    }

    /**
     * Classifies the configured backup destination (e.g. Google Drive vs. local device storage vs.
     * WebDAV) and extracts a clean relative path hint when available from Android SAF URIs.
     */
    fun describeDestination(
        destinationType: CloudBackupDestinationType,
        uriOrUrl: String?
    ): CloudDestinationDescriptor {
        val raw = uriOrUrl?.trim().orEmpty()
        if (destinationType == CloudBackupDestinationType.NONE || raw.isEmpty()) {
            return CloudDestinationDescriptor(CloudStorageProvider.NONE)
        }
        if (destinationType == CloudBackupDestinationType.WEBDAV) {
            return CloudDestinationDescriptor(CloudStorageProvider.WEBDAV)
        }

        val authority = extractContentAuthority(raw)?.lowercase(Locale.US).orEmpty()
        val provider = when {
            authority.startsWith("com.google.android.apps.docs.storage") ||
                authority.contains("google.android.apps.docs") -> CloudStorageProvider.GOOGLE_DRIVE

            authority.contains("skydrive") || authority.contains("onedrive") ->
                CloudStorageProvider.ONEDRIVE

            authority.contains("dropbox") -> CloudStorageProvider.DROPBOX

            authority.contains("nextcloud") || authority.contains("owncloud") ->
                CloudStorageProvider.NEXTCLOUD

            authority == "com.android.externalstorage.documents" ||
                authority == "com.android.providers.downloads.documents" ||
                authority == "com.android.providers.media.documents" ->
                CloudStorageProvider.LOCAL_DEVICE

            else -> CloudStorageProvider.OTHER_CLOUD
        }

        val relativePathHint = if (provider == CloudStorageProvider.LOCAL_DEVICE) {
            extractLocalSafRelativePath(authority, raw)
        } else {
            null
        }

        return CloudDestinationDescriptor(
            provider = provider,
            relativePathHint = relativePathHint
        )
    }

    fun isLocalOnlySafDestination(
        destinationType: CloudBackupDestinationType,
        uriOrUrl: String?
    ): Boolean = describeDestination(destinationType, uriOrUrl).provider.isLocalOnly

    private fun extractContentAuthority(rawUri: String): String? {
        val fromUri = try {
            URI(rawUri).authority?.takeIf { it.isNotBlank() }
        } catch (_: URISyntaxException) {
            null
        }
        if (fromUri != null) return fromUri
        val prefix = "content://"
        if (!rawUri.startsWith(prefix, ignoreCase = true)) return null
        val remainder = rawUri.substring(prefix.length)
        return remainder.substringBefore('/').takeIf { it.isNotBlank() }
    }

    private fun extractLocalSafRelativePath(authority: String, rawUri: String): String? {
        val rawPath = try {
            URI(rawUri).rawPath
        } catch (_: URISyntaxException) {
            rawUri.substringAfter(authority, missingDelimiterValue = "")
        }?.takeIf { it.isNotBlank() } ?: return null

        val encodedSegment = when {
            rawPath.contains("/document/") -> rawPath.substringAfterLast("/document/")
            rawPath.contains("/tree/") -> rawPath.substringAfterLast("/tree/")
            else -> rawPath.substringAfterLast('/')
        }.substringBefore('?').trim()
        if (encodedSegment.isEmpty()) return null

        val decoded = try {
            URLDecoder.decode(
                encodedSegment.replace("+", "%2B"),
                StandardCharsets.UTF_8.name()
            )
        } catch (_: IllegalArgumentException) {
            encodedSegment
        }.trim()

        return when (authority) {
            "com.android.externalstorage.documents" -> {
                val afterColon = decoded.substringAfter(':', missingDelimiterValue = "").trim('/')
                afterColon.takeIf { it.isNotEmpty() }
            }

            "com.android.providers.downloads.documents" -> {
                if (decoded.startsWith("raw:", ignoreCase = true)) {
                    val fsPath = decoded.substring(4)
                    val trimmed = fsPath
                        .replace(Regex("^/storage/emulated/\\d+/"), "")
                        .trim('/')
                    trimmed.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }

            else -> null
        }
    }

    private fun isValidWebDavHost(host: String): Boolean {
        if (host.startsWith("[") && host.endsWith("]")) {
            val body = host.substring(1, host.length - 1)
            return body.contains(":") && ipv6BodyRegex.matches(body)
        }
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) {
            return false
        }
        val labels = host.split('.')
        if (labels.size < 2) {
            return false
        }
        val isAllNumeric = labels.all { label -> label.isNotEmpty() && label.all { it.isDigit() } }
        if (isAllNumeric) {
            if (labels.size != 4) return false
            return labels.all { label ->
                val octet = label.toIntOrNull() ?: return false
                octet in 0..255
            }
        }
        return labels.all { dnsLabelRegex.matches(it) } &&
            labels.last().length >= 2 &&
            labels.last().any { it.isLetter() }
    }
}
