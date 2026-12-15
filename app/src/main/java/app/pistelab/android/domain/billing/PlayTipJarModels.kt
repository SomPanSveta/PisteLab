package app.pistelab.android.domain.billing

/**
 * Consumable Google Play In-App Tip Jar product identifiers configured in Play Console.
 * Pure Kotlin domain model (zero `android.*` imports).
 */
enum class TipJarProductId(val productId: String) {
    COFFEE("tip_coffee"),
    BEER("tip_beer"),
    SKIPASS("tip_skipass");

    companion object {
        val ALL_PRODUCT_IDS: List<String> = entries.map { it.productId }

        fun fromProductId(raw: String?): TipJarProductId? =
            entries.firstOrNull { it.productId == raw }
    }
}

/**
 * UI-ready state of a single Tip Jar consumable product.
 */
data class TipJarProductUi(
    val id: TipJarProductId,
    val formattedPrice: String? = null,
    val isAvailable: Boolean = false
)

/**
 * Snapshot of Google Play Billing Tip Jar readiness and loaded localized prices.
 */
data class TipJarState(
    val isSupported: Boolean = false,
    val isLoading: Boolean = false,
    val isStoreReady: Boolean = false,
    val products: List<TipJarProductUi> = TipJarProductId.entries.map { TipJarProductUi(id = it) },
    val activePurchaseProductId: TipJarProductId? = null
)

/**
 * One-shot purchase flow events emitted by [app.pistelab.android.data.billing.PlayTipJarManager].
 */
sealed interface TipJarPurchaseEvent {
    data class ThankYou(val productId: TipJarProductId) : TipJarPurchaseEvent
    data object UserCancelled : TipJarPurchaseEvent
    data object PurchasePending : TipJarPurchaseEvent
    data object PurchaseFailed : TipJarPurchaseEvent
}
