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
import java.util.concurrent.atomic.AtomicBoolean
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
 * - Lazily builds [BillingClient] off the main thread only when [startOrRefresh] or [launchPurchase]
 *   is requested so cold app startup never touches Google Play Billing IPC.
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

    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val clientLock = Any()
    private val isConnecting = AtomicBoolean(false)

    @Volatile
    private var billingClientInstance: BillingClient? = null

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

    private fun obtainBillingClient(): BillingClient {
        billingClientInstance?.let { return it }
        return synchronized(clientLock) {
            billingClientInstance ?: BillingClient.newBuilder(appContext)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
                .also { billingClientInstance = it }
        }
    }

    override fun startOrRefresh() {
        scope.launch {
            val client = obtainBillingClient()
            if (client.isReady) {
                queryTipJarProducts(client)
                reconcileUnconsumedPurchases(client)
                return@launch
            }
            if (!isConnecting.compareAndSet(false, true)) {
                return@launch
            }
            _state.update { it.copy(isLoading = true) }
            runCatching {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: BillingResult) {
                        isConnecting.set(false)
                        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            _state.update { it.copy(isStoreReady = true) }
                            queryTipJarProducts(client)
                            reconcileUnconsumedPurchases(client)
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
                        isConnecting.set(false)
                        _state.update { it.copy(isStoreReady = false, isLoading = false) }
                    }
                })
            }.onFailure {
                isConnecting.set(false)
                _state.update { it.copy(isLoading = false, isStoreReady = false) }
            }
        }
    }

    override fun launchPurchase(activity: Activity, productId: TipJarProductId) {
        val client = billingClientInstance
        val details = productDetailsMap[productId]
        if (client == null || !client.isReady || details == null) {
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
        val result = client.launchBillingFlow(activity, flowParams)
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
        val client = billingClientInstance
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (client != null) {
                    purchases.orEmpty().forEach { purchase ->
                        handlePurchase(client, purchase, emitThankYou = true)
                    }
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

    private fun queryTipJarProducts(client: BillingClient) {
        val productList = TipJarProductId.entries.map { item ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(item.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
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

    private fun reconcileUnconsumedPurchases(client: BillingClient) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach { purchase ->
                    handlePurchase(client, purchase, emitThankYou = false)
                }
            }
        }
    }

    private fun handlePurchase(
        client: BillingClient,
        purchase: Purchase,
        emitThankYou: Boolean
    ) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                val matchedId = purchase.products
                    .firstNotNullOfOrNull(TipJarProductId::fromProductId)
                    ?: return
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                client.consumeAsync(consumeParams) { consumeResult, _ ->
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
