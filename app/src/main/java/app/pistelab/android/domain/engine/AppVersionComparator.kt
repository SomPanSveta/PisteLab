package app.pistelab.android.domain.engine

/**
 * Pure-Kotlin Semantic Version comparator and GitHub Release asset selector for PisteLab updates.
 * Zero Android dependencies so it runs directly in fast JVM unit tests.
 */
object AppVersionComparator {

    /**
     * Normalizes a version string or Git tag (e.g. `"v0.10.2"`, `"0.10.2-debug"`, `"0.11.0+1"`)
     * into its clean numeric semver core (e.g. `"0.10.2"`).
     */
    fun normalizeVersion(raw: String): String {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        val core = trimmed
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        return core
    }

    /**
     * Parses dot-separated numeric version parts (`"0.10.2"` -> `[0, 10, 2]`).
     * Returns an empty list if no valid numeric components exist.
     */
    fun parseNumericParts(raw: String): List<Int> {
        val core = normalizeVersion(raw)
        if (core.isEmpty()) return emptyList()
        val segments = core.split('.')
        val parsed = ArrayList<Int>(segments.size)
        for (segment in segments) {
            val digits = segment.takeWhile { it.isDigit() }
            if (digits.isEmpty()) return emptyList()
            val value = digits.toIntOrNull() ?: return emptyList()
            parsed.add(value)
        }
        return parsed
    }

    /**
     * Compares two version strings numerically.
     * Returns positive if [left] > [right], negative if [left] < [right], 0 if equal.
     */
    fun compareVersions(left: String, right: String): Int {
        val a = parseNumericParts(left)
        val b = parseNumericParts(right)
        if (a.isEmpty() && b.isEmpty()) return 0
        if (a.isEmpty()) return -1
        if (b.isEmpty()) return 1

        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    /**
     * Returns true strictly when [remoteTagOrVersion] is newer than [installedVersion].
     */
    fun isNewerVersion(installedVersion: String, remoteTagOrVersion: String): Boolean {
        val installedParts = parseNumericParts(installedVersion)
        val remoteParts = parseNumericParts(remoteTagOrVersion)
        if (installedParts.isEmpty() || remoteParts.isEmpty()) return false
        return compareVersions(remoteTagOrVersion, installedVersion) > 0
    }

    private fun isWearCompanionApkName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("-wear-") ||
            lower.contains("_wear_") ||
            lower.startsWith("wear-") ||
            lower.contains("wearos") ||
            lower.contains("wear-os")
    }

    private fun isPlayStoreApkName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("-play-") ||
            lower.contains("_play_") ||
            lower.startsWith("play-")
    }

    /**
     * Selects the best direct phone APK download URL from GitHub Release assets
     * `(assetName, downloadUrl)`, strictly excluding Wear OS companion APKs (`*-wear-*.apk`)
     * and Google Play flavor APKs (`*-play-*.apk`).
     * Prefers `*-release.apk`, then any non-debug phone `.apk`, then any phone `.apk`, and finally
     * falls back to [releaseHtmlUrl].
     */
    fun selectPreferredDownloadUrl(
        assets: List<Pair<String, String>>,
        releaseHtmlUrl: String
    ): String {
        val phoneApkAssets = assets.filter { (name, url) ->
            name.endsWith(".apk", ignoreCase = true) &&
                url.startsWith("https://", ignoreCase = true) &&
                !isWearCompanionApkName(name) &&
                !isPlayStoreApkName(name)
        }
        val releaseApk = phoneApkAssets.firstOrNull { (name, _) ->
            name.contains("release", ignoreCase = true) && !name.contains("debug", ignoreCase = true)
        }
        if (releaseApk != null) return releaseApk.second

        val nonDebugApk = phoneApkAssets.firstOrNull { (name, _) ->
            !name.contains("debug", ignoreCase = true)
        }
        if (nonDebugApk != null) return nonDebugApk.second

        val anyApk = phoneApkAssets.firstOrNull()
        if (anyApk != null) return anyApk.second

        return releaseHtmlUrl
    }

    /**
     * Selects the Wear OS companion release APK URL from GitHub Release assets, if attached.
     */
    fun selectWearDownloadUrl(
        assets: List<Pair<String, String>>
    ): String? {
        val wearApks = assets.filter { (name, url) ->
            name.endsWith(".apk", ignoreCase = true) &&
                url.startsWith("https://", ignoreCase = true) &&
                isWearCompanionApkName(name)
        }
        return wearApks.firstOrNull { (name, _) ->
            name.contains("release", ignoreCase = true) && !name.contains("debug", ignoreCase = true)
        }?.second ?: wearApks.firstOrNull()?.second
    }

    /**
     * Extracts a compact plain-text release summary from Markdown release notes.
     */
    fun extractShortReleaseSummary(markdownBody: String?, maxLength: Int = 180): String {
        if (markdownBody.isNullOrBlank()) return ""
        val lines = markdownBody
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { line ->
                line.removePrefix("- ")
                    .removePrefix("* ")
                    .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                    .replace("**", "")
                    .replace("`", "")
                    .trim()
            }
            .filter { it.isNotEmpty() }
            .take(2)
            .toList()
        val joined = lines.joinToString(" • ")
        if (joined.length <= maxLength) return joined
        return joined.take((maxLength - 1).coerceAtLeast(1)).trimEnd() + "…"
    }
}
