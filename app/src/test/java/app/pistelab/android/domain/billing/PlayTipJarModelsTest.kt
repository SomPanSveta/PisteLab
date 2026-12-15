package app.pistelab.android.domain.billing

import app.pistelab.android.domain.engine.AppVersionComparator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlayTipJarModelsTest {

    @Test
    fun `TipJarProductId maps exact Play Console consumable IDs`() {
        assertEquals(
            listOf("tip_coffee", "tip_beer", "tip_skipass"),
            TipJarProductId.ALL_PRODUCT_IDS
        )
        assertEquals(TipJarProductId.COFFEE, TipJarProductId.fromProductId("tip_coffee"))
        assertEquals(TipJarProductId.BEER, TipJarProductId.fromProductId("tip_beer"))
        assertEquals(TipJarProductId.SKIPASS, TipJarProductId.fromProductId("tip_skipass"))
        assertNull(TipJarProductId.fromProductId("unknown_sku"))
        assertNull(TipJarProductId.fromProductId(null))
    }

    @Test
    fun `default TipJarState exposes all 3 products as unavailable until Play Billing connects`() {
        val state = TipJarState()
        assertFalse(state.isSupported)
        assertEquals(3, state.products.size)
        assertEquals(TipJarProductId.entries, state.products.map { it.id })
        assertFalse(state.products.any { it.isAvailable })
    }

    @Test
    fun `AppVersionComparator excludes play and wear APKs when picking GitHub self-update APK`() {
        val assets = listOf(
            "PisteLab-play-v0.27.0-release.apk" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.27.0/PisteLab-play-v0.27.0-release.apk",
            "PisteLab-wear-v0.27.0-release.apk" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.27.0/PisteLab-wear-v0.27.0-release.apk",
            "PisteLab-v0.27.0-release.apk" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.27.0/PisteLab-v0.27.0-release.apk"
        )
        val picked = AppVersionComparator.selectPreferredDownloadUrl(
            assets = assets,
            releaseHtmlUrl = "https://github.com/SomPanSveta/PisteLab/releases/tag/v0.27.0"
        )
        assertEquals(
            "https://github.com/SomPanSveta/PisteLab/releases/download/v0.27.0/PisteLab-v0.27.0-release.apk",
            picked
        )
    }
}
