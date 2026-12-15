package app.pistelab.android.data.billing

import android.app.Activity
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.billing.TipJarState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Flavor-agnostic contract for optional Google Play In-App Tip Jar purchases.
 * - `github` flavor binds a zero-dependency no-op implementation.
 * - `play` flavor binds the Google Play Billing Library v7+ implementation.
 */
interface PlayTipJarManager {
    val state: StateFlow<TipJarState>
    val events: SharedFlow<TipJarPurchaseEvent>

    fun startOrRefresh()

    fun launchPurchase(activity: Activity, productId: TipJarProductId)
}
