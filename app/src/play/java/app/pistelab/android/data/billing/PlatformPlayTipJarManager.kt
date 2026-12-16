package app.pistelab.android.data.billing

import android.app.Activity
import android.content.Context
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarPurchaseEvent
import app.pistelab.android.domain.billing.TipJarState
import app.pistelab.android.domain.billing.TipJarProductUi
import app.pistelab.android.domain.repository.UserPreferencesRepository
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Production Google Play Billing Library v8 Tip Jar manager for the `play` flavor.
 *
 * - Queries localized prices for `tip_coffee`, `tip_beer`, and `tip_skipass`.
 * - Launches native Play Billing purchase flows.
 * - Immediately consumes completed purchases via `consumeAsync` so users can tip repeatedly.
 * - Marks `isSupporter = true` in DataStore (backed up via Android Auto Backup).
 */
@Singleton
class PlatformPlayTipJarManager @Inject constructor(
    @ApplicationContext context: Context,
    private val userPreferencesRepository: UserPreferencesRepository,
    @IoDispatcher ioDispatcher: CoroutineDispatcher
) : PlayTipJarManager, PurchasesUpdatedListener {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _state = MutableStateFlow(
        TipJarState(
            isSupported = true,
            isLoading = false,
            isStoreReady = false
        )
    )
    override val state: StateFlow<TipJarState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TipJarPurchaseEvent>(extraBufferCapacity = 8)
    override val events: SharedFlow<TipJarPurchaseEvent> = _events.asSharedFlow()

    private val productDetailsMap = ConcurrentHashMap<TipJarProductId, ProductDetails>()

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    override fun startOrRefresh() {
        if (billingClient.isReady) {
            queryTipJarProducts()
            reconcileUnconsumedPurchases()
            return
        }
        _state.update { it.copy(isLoading = true) }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.update { it.copy(isStoreReady = true) }
                    queryTipJarProducts()
                    reconcileUnconsumedPurchases()
                } else {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isStoreReady = false
                        )
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                _state.update { it.copy(isStoreReady = false, isLoading = false) }
            }
        })
    }

    override fun launchPurchase(activity: Activity, productId: TipJarProductId) {
        val details = productDetailsMap[productId]
        if (!billingClient.isReady || details == null) {
            startOrRefresh()
            _events.tryEmit(TipJarPurchaseEvent.PurchaseFailed)
            return
        }
        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()

        _state.update { it.copy(activePurchaseProductId = productId) }
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update { it.copy(activePurchaseProductId = null) }
            _events.tryEmit(TipJarPurchaseEvent.PurchaseFailed)
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        _state.update { it.copy(activePurchaseProductId = null) }
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases.orEmpty().forEach { purchase ->
                    handlePurchase(purchase, emitThankYou = true)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _events.tryEmit(TipJarPurchaseEvent.UserCancelled)
            }
            else -> {
                _events.tryEmit(TipJarPurchaseEvent.PurchaseFailed)
            }
        }
    }

    private fun queryTipJarProducts() {
        val productList = TipJarProductId.entries.map { item ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(item.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                productDetailsMap.clear()
                queryProductDetailsResult.productDetailsList.forEach { details ->
                    TipJarProductId.fromProductId(details.productId)?.let { id ->
                        productDetailsMap[id] = details
                    }
                }
                val uiItems = TipJarProductId.entries.map { id ->
                    val details = productDetailsMap[id]
                    val price = details?.oneTimePurchaseOfferDetails?.formattedPrice
                    TipJarProductUi(
                        id = id,
                        formattedPrice = price,
                        isAvailable = details != null && !price.isNullOrBlank()
                    )
                }
                _state.update {
                    it.copy(
                        isLoading = false,
                        isStoreReady = true,
                        products = uiItems
                    )
                }
            } else {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun reconcileUnconsumedPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach { purchase ->
                    handlePurchase(purchase, emitThankYou = false)
                }
            }
        }
    }

    private fun handlePurchase(purchase: Purchase, emitThankYou: Boolean) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                val matchedId = purchase.products
                    .firstNotNullOfOrNull(TipJarProductId::fromProductId)
                    ?: return
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                    if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        scope.launch {
                            userPreferencesRepository.setIsSupporter(true)
                        }
                        if (emitThankYou) {
                            _events.tryEmit(TipJarPurchaseEvent.ThankYou(matchedId))
                        }
                    } else if (emitThankYou) {
                        _events.tryEmit(TipJarPurchaseEvent.PurchaseFailed)
                    }
                }
            }
            Purchase.PurchaseState.PENDING -> {
                if (emitThankYou) {
                    _events.tryEmit(TipJarPurchaseEvent.PurchasePending)
                }
            }
            else -> Unit
        }
    }
}
