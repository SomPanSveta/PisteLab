package app.pistelab.android.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionComparatorTest {

    @Test
    fun isNewerVersion_comparesSemverNumericallyAcrossDebugAndTaggedStrings() {
        assertTrue(AppVersionComparator.isNewerVersion("0.10.1", "v0.10.2"))
        assertTrue(AppVersionComparator.isNewerVersion("0.9.9", "v0.10.0"))
        assertTrue(AppVersionComparator.isNewerVersion("0.10.1-debug", "v0.11.0"))
        assertTrue(AppVersionComparator.isNewerVersion("0.99.9", "1.0.0"))

        assertFalse(AppVersionComparator.isNewerVersion("0.10.1-debug", "v0.10.1"))
        assertFalse(AppVersionComparator.isNewerVersion("0.11.0", "v0.10.9"))
        assertFalse(AppVersionComparator.isNewerVersion("0.11.0", ""))
        assertFalse(AppVersionComparator.isNewerVersion("0.11.0", "draft-tag"))
    }

    @Test
    fun selectPreferredDownloadUrl_prefersReleaseApkOverDebugAndHtmlFallback() {
        val htmlUrl = "https://github.com/SomPanSveta/PisteLab/releases/tag/v0.11.0"
        val assets = listOf(
            "PisteLab-v0.11.0-debug.apk" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.11.0/PisteLab-v0.11.0-debug.apk",
            "PisteLab-v0.11.0-release.apk" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.11.0/PisteLab-v0.11.0-release.apk",
            "checksums.txt" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.11.0/checksums.txt"
        )

        assertEquals(
            "https://github.com/SomPanSveta/PisteLab/releases/download/v0.11.0/PisteLab-v0.11.0-release.apk",
            AppVersionComparator.selectPreferredDownloadUrl(assets, htmlUrl)
        )

        assertEquals(
            htmlUrl,
            AppVersionComparator.selectPreferredDownloadUrl(emptyList(), htmlUrl)
        )
    }

    @Test
    fun selectPreferredDownloadUrl_neverSelectsWearCompanionApkForPhoneUpdater() {
        val htmlUrl = "https://github.com/SomPanSveta/PisteLab/releases/tag/v0.13.3"
        val wearUrl = "https://github.com/SomPanSveta/PisteLab/releases/download/v0.13.3/PisteLab-wear-v0.13.3-release.apk"
        val phoneUrl = "https://github.com/SomPanSveta/PisteLab/releases/download/v0.13.3/PisteLab-v0.13.3-release.apk"

        // Even if Wear APK appears first in assets list, phone updater must pick phone APK
        val bothAssets = listOf(
            "PisteLab-wear-v0.13.3-release.apk" to wearUrl,
            "PisteLab-v0.13.3-release.apk" to phoneUrl
        )
        assertEquals(phoneUrl, AppVersionComparator.selectPreferredDownloadUrl(bothAssets, htmlUrl))
        assertEquals(wearUrl, AppVersionComparator.selectWearDownloadUrl(bothAssets))

        // If only a Wear APK is present, phone updater must fall back to the release HTML page
        val wearOnlyAssets = listOf("PisteLab-wear-v0.13.3-release.apk" to wearUrl)
        assertEquals(htmlUrl, AppVersionComparator.selectPreferredDownloadUrl(wearOnlyAssets, htmlUrl))
    }

    @Test
    fun extractShortReleaseSummary_stripsMarkdownAndTruncatesCleanly() {
        val md = """
            ### Added
            - **App Update Notifications (`AppUpdateChecker`):** Checks [GitHub Releases](https://github.com/SomPanSveta/PisteLab/releases) automatically.
            - Direct 1-tap APK download link.
            - Third line ignored.
        """.trimIndent()

        val summary = AppVersionComparator.extractShortReleaseSummary(md, maxLength = 200)
        assertEquals(
            "App Update Notifications (AppUpdateChecker): Checks GitHub Releases automatically. • Direct 1-tap APK download link.",
            summary
        )
    }
}
