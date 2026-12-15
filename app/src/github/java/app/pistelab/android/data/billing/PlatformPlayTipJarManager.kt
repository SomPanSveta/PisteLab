package app.pistelab.android.data.billing

import android.app.Activity
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.billing.TipJarState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * No-op [PlayTipJarManager] for the `github` distribution flavor so GitHub / Obtainium APKs
 * carry zero Google Play Billing SDK dependencies.
 */
@Singleton
class PlatformPlayTipJarManager @Inject constructor() : PlayTipJarManager {

    private val _state = MutableStateFlow(TipJarState(isSupported = false))
    override val state: StateFlow<TipJarState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TipJarPurchaseEvent>(extraBufferCapacity = 4)
    override val events: SharedFlow<TipJarPurchaseEvent> = _events.asSharedFlow()

    override fun startOrRefresh() = Unit

    override fun launchPurchase(activity: Activity, productId: TipJarProductId) = Unit
}
