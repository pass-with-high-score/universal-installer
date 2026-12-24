package app.pwhs.universalinstaller.billing

import android.app.Activity
import android.content.Context
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.BillingPurchaseResult
import app.pwhs.core.billing.DeviceSlotProduct
import app.pwhs.core.billing.ProEntitlement
import app.pwhs.core.billing.ProProductType
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.DeviceIdProvider
import app.pwhs.core.network.ProTokenStore
import app.pwhs.core.network.VirusDetecService
import app.pwhs.core.network.VirusTotalQuotaStore
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber

fun createBillingManager(context: Context): BillingManager = PlayBillingManager(context)

private class PlayBillingManager(
    private val context: Context,
) : BillingManager, PurchasesUpdatedListener, BillingClientStateListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isProUser = MutableStateFlow(false)
    override val isProUser: StateFlow<Boolean> = _isProUser.asStateFlow()

    private val _proEntitlement = MutableStateFlow<ProEntitlement>(ProEntitlement.Free)
    override val proEntitlement: StateFlow<ProEntitlement> = _proEntitlement.asStateFlow()

    private val _yearlyPrice = MutableStateFlow<String?>(null)
    override val yearlyPrice: StateFlow<String?> = _yearlyPrice.asStateFlow()

    private val _lifetimePrice = MutableStateFlow<String?>(null)
    override val lifetimePrice: StateFlow<String?> = _lifetimePrice.asStateFlow()

    private val _isBillingAvailable = MutableStateFlow(true)
    override val isBillingAvailable: StateFlow<Boolean> = _isBillingAvailable.asStateFlow()
    override val isAvailable: Boolean get() = _isBillingAvailable.value

    @Volatile private var subsQueriedOk = false
    @Volatile private var inAppQueriedOk = false

    private var subscriptionDetails: ProductDetails? = null
    private var lifetimeDetails: ProductDetails? = null

    private var pendingPurchaseCallback: ((BillingPurchaseResult) -> Unit)? = null

    private val billingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    private val slotHelper = PlayDeviceSlotBillingHelper(context, billingClient, scope)

    override val deviceSlotPrices: StateFlow<Map<DeviceSlotProduct, String>>
        get() = slotHelper.prices

    init {
        scope.launch {
            context.dataStore.data.collectLatest { prefs ->
                val isPurchasedPro = prefs[SharedPrefsKeys.IS_PRO_USER] ?: false
                val planName = prefs[SharedPrefsKeys.PRO_PLAN_TYPE]
                val planType = ProProductType.entries.find { it.name == planName }
                val trialExp = prefs[SharedPrefsKeys.PRO_TRIAL_EXPIRATION_TIMESTAMP] ?: 0L
                val isTrial = trialExp > VirusTotalQuotaStore.currentTrueTimeMillis()
                _proEntitlement.value = when {
                    isPurchasedPro -> ProEntitlement.Purchased(planType)
                    isTrial -> ProEntitlement.Trial(trialExp)
                    else -> ProEntitlement.Free
                }
                _isProUser.value = isPurchasedPro || isTrial
            }
        }
        startConnection()
    }

    override fun startConnection() {
        if (!billingClient.isReady) {
            billingClient.startConnection(this)
        } else {
            queryProductDetails()
            queryPurchases()
        }
    }

    override fun onBillingSetupFinished(billingResult: BillingResult) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                queryProductDetails()
                queryPurchases()
            }
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> {
                _isBillingAvailable.value = false
                Timber.w("PlayBillingManager: Billing unavailable (${billingResult.responseCode})")
            }
            else -> {
                Timber.w("PlayBillingManager: Connection failed (${billingResult.responseCode}): ${billingResult.debugMessage}")
            }
        }
    }

    private fun evaluateBillingAvailability() {
        if (subsQueriedOk && inAppQueriedOk) {
            _isBillingAvailable.value = subscriptionDetails != null || lifetimeDetails != null
        }
    }

    override fun onBillingServiceDisconnected() {
        Timber.w("PlayBillingManager: Billing service disconnected")
    }

    private fun buildProductParams(productId: String, productType: String) =
        QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(productId)
                    .setProductType(productType)
                    .build()
            )
        ).build()

    private fun queryProductDetails() {
        if (!billingClient.isReady) return
        billingClient.queryProductDetailsAsync(buildProductParams(SUBSCRIPTION_PRODUCT_ID, BillingClient.ProductType.SUBS)) { result, res ->
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    subsQueriedOk = true
                    subscriptionDetails = res.productDetailsList.firstOrNull()
                    _yearlyPrice.value = subscriptionDetails?.subscriptionOfferDetails
                        ?.firstOrNull()?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice
                    evaluateBillingAvailability()
                }
                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> _isBillingAvailable.value = false
            }
        }
        billingClient.queryProductDetailsAsync(buildProductParams(LIFETIME_PRODUCT_ID, BillingClient.ProductType.INAPP)) { result, res ->
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    inAppQueriedOk = true
                    lifetimeDetails = res.productDetailsList.firstOrNull()
                    _lifetimePrice.value = lifetimeDetails?.oneTimePurchaseOfferDetails?.formattedPrice
                    evaluateBillingAvailability()
                }
                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> _isBillingAvailable.value = false
            }
        }
        slotHelper.queryProductDetails()
    }

    override fun queryPurchases(onComplete: ((Boolean) -> Unit)?) {
        if (!billingClient.isReady) {
            scope.launch(Dispatchers.Main) {
                onComplete?.invoke(_isProUser.value)
            }
            return
        }

        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(subsParams) { subsResult, subsPurchases ->
            val subsOk = subsResult.responseCode == BillingClient.BillingResponseCode.OK
            for (p in subsPurchases) {
                Timber.d("PlayBillingManager: SUBS purchase details: state=${p.purchaseState}, autoRenew=${p.isAutoRenewing}, time=${p.purchaseTime}, json=${p.originalJson}")
            }
            val hasValidSub = subsOk && subsPurchases.any { purchase ->
                purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                        purchase.products.contains(SUBSCRIPTION_PRODUCT_ID)
            }

            subsPurchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }
                .forEach { acknowledge(it) }

            billingClient.queryPurchasesAsync(inAppParams) { inAppResult, inAppPurchases ->
                val inAppOk = inAppResult.responseCode == BillingClient.BillingResponseCode.OK
                val hasValidInApp = inAppOk && inAppPurchases.any { purchase ->
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                            purchase.products.contains(LIFETIME_PRODUCT_ID)
                }

                inAppPurchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    .forEach { purchase ->
                        if (slotHelper.isDeviceSlotPurchase(purchase)) {
                            slotHelper.verifyAndConsumePurchase(purchase)
                        } else if (!purchase.isAcknowledged) {
                            acknowledge(purchase)
                        }
                    }

                val deliver = { res: Boolean ->
                    scope.launch(Dispatchers.Main) {
                        onComplete?.invoke(res)
                    }
                }

                val detectedPlan = when {
                    hasValidInApp -> ProProductType.LIFETIME
                    hasValidSub -> ProProductType.YEARLY
                    else -> null
                }

                val validSubPurchase = if (subsOk) {
                    subsPurchases.firstOrNull { purchase ->
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                            purchase.products.contains(SUBSCRIPTION_PRODUCT_ID)
                    }
                } else null
                val validInAppPurchase = if (inAppOk) {
                    inAppPurchases.firstOrNull { purchase ->
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                            purchase.products.contains(LIFETIME_PRODUCT_ID)
                    }
                } else null

                if (subsOk && inAppOk) {
                    val isPro = hasValidSub || hasValidInApp
                    Timber.d("PlayBillingManager: queryPurchases result isPro=$isPro (subs=$hasValidSub, inApp=$hasValidInApp)")
                    updateProStatus(isPro, detectedPlan)
                    if (validInAppPurchase != null) {
                        syncProTokenWithBackend(validInAppPurchase, LIFETIME_PRODUCT_ID, "inapp")
                    } else if (validSubPurchase != null) {
                        syncProTokenWithBackend(validSubPurchase, SUBSCRIPTION_PRODUCT_ID, "subs")
                    }
                    deliver(isPro)
                } else if (hasValidSub || hasValidInApp) {
                    Timber.d("PlayBillingManager: Found valid purchase despite partial query failure (subs=$hasValidSub, inApp=$hasValidInApp)")
                    updateProStatus(true, detectedPlan)
                    if (validInAppPurchase != null) {
                        syncProTokenWithBackend(validInAppPurchase, LIFETIME_PRODUCT_ID, "inapp")
                    } else if (validSubPurchase != null) {
                        syncProTokenWithBackend(validSubPurchase, SUBSCRIPTION_PRODUCT_ID, "subs")
                    }
                    deliver(true)
                } else {
                    Timber.w("PlayBillingManager: Failed to query purchases (subs=${subsResult.responseCode}, inApp=${inAppResult.responseCode})")
                    deliver(_isProUser.value)
                }
            }
        }
    }

    override fun launchBillingFlow(
        activity: Activity,
        productType: ProProductType,
        onResult: ((BillingPurchaseResult) -> Unit)?
    ) {
        pendingPurchaseCallback = onResult
        val details = if (productType == ProProductType.YEARLY) subscriptionDetails else lifetimeDetails
        if (details != null) {
            launchFlowWithDetails(activity, productType, details, onResult)
            return
        }
        if (!billingClient.isReady) {
            Timber.w("PlayBillingManager: Billing client not ready for $productType; reconnecting")
            startConnection()
            onResult?.invoke(BillingPurchaseResult.Error(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED, "Billing service not ready"))
            pendingPurchaseCallback = null
            return
        }
        // On-demand fetch before failing so tapping Buy right after opening the sheet doesn't hit false ITEM_UNAVAILABLE.
        val (productId, billingType) = if (productType == ProProductType.YEARLY) {
            SUBSCRIPTION_PRODUCT_ID to BillingClient.ProductType.SUBS
        } else {
            LIFETIME_PRODUCT_ID to BillingClient.ProductType.INAPP
        }
        billingClient.queryProductDetailsAsync(buildProductParams(productId, billingType)) { result, res ->
            val fetched = if (result.responseCode == BillingClient.BillingResponseCode.OK) res.productDetailsList.firstOrNull() else null
            activity.runOnUiThread {
                if (fetched != null) {
                    if (productType == ProProductType.YEARLY) {
                        subscriptionDetails = fetched
                        _yearlyPrice.value = fetched.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice
                    } else {
                        lifetimeDetails = fetched
                        _lifetimePrice.value = fetched.oneTimePurchaseOfferDetails?.formattedPrice
                    }
                    launchFlowWithDetails(activity, productType, fetched, onResult)
                } else {
                    val code = if (result.responseCode == BillingClient.BillingResponseCode.OK) BillingClient.BillingResponseCode.ITEM_UNAVAILABLE else result.responseCode
                    Timber.w("PlayBillingManager: On-demand query failed for $productType ($code): ${result.debugMessage}")
                    onResult?.invoke(BillingPurchaseResult.Error(code, result.debugMessage.ifBlank { "Product details unavailable" }))
                    pendingPurchaseCallback = null
                }
            }
        }
    }

    private fun launchFlowWithDetails(
        activity: Activity,
        productType: ProProductType,
        details: ProductDetails,
        onResult: ((BillingPurchaseResult) -> Unit)?
    ) {
        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .apply { if (productType == ProProductType.YEARLY) setOfferToken(details.subscriptionOfferDetails?.firstOrNull()?.offerToken.orEmpty()) }
            .build()
        val response = billingClient.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productDetailsParams)).build())
        if (response.responseCode != BillingClient.BillingResponseCode.OK) {
            Timber.e("PlayBillingManager: launchBillingFlow failed: ${response.debugMessage}")
            onResult?.invoke(BillingPurchaseResult.Error(response.responseCode, response.debugMessage))
            pendingPurchaseCallback = null
        }
    }

    override fun launchDeviceSlotBillingFlow(
        activity: Activity,
        product: DeviceSlotProduct,
        onResult: ((BillingPurchaseResult) -> Unit)?,
    ) {
        pendingPurchaseCallback = onResult
        val launched = slotHelper.launchFlow(activity, product) { err ->
            onResult?.invoke(err)
            pendingPurchaseCallback = null
        }
        if (!launched) pendingPurchaseCallback = null
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        Timber.i("PlayBillingManager: onPurchasesUpdated response=${billingResult.responseCode}, msg=${billingResult.debugMessage}")
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    val slotPurchase = purchases.firstOrNull {
                        it.purchaseState == Purchase.PurchaseState.PURCHASED && slotHelper.isDeviceSlotPurchase(it)
                    }
                    if (slotPurchase != null) {
                        val cb = pendingPurchaseCallback
                        pendingPurchaseCallback = null
                        slotHelper.verifyAndConsumePurchase(slotPurchase, cb)
                        return
                    }
                    val hasPending = purchases.any { it.purchaseState == Purchase.PurchaseState.PENDING }
                    handlePurchases(purchases)
                    if (hasPending && !_isProUser.value) {
                        pendingPurchaseCallback?.invoke(BillingPurchaseResult.Pending)
                    } else {
                        pendingPurchaseCallback?.invoke(BillingPurchaseResult.Success)
                    }
                } else {
                    pendingPurchaseCallback?.invoke(BillingPurchaseResult.Success)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                pendingPurchaseCallback?.invoke(
                    BillingPurchaseResult.UserCanceled(billingResult.debugMessage)
                )
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryPurchases {
                    pendingPurchaseCallback?.invoke(BillingPurchaseResult.AlreadyOwned)
                    pendingPurchaseCallback = null
                }
                return
            }
            else -> {
                pendingPurchaseCallback?.invoke(
                    BillingPurchaseResult.Error(
                        billingResult.responseCode,
                        billingResult.debugMessage
                    )
                )
            }
        }
        pendingPurchaseCallback = null
    }

    private fun handlePurchases(purchases: List<Purchase>?) {
        if (purchases.isNullOrEmpty()) return

        var hasValidPro = false
        for (purchase in purchases) {
            if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                val matchesProduct = purchase.products.contains(SUBSCRIPTION_PRODUCT_ID) ||
                        purchase.products.contains(LIFETIME_PRODUCT_ID)
                if (matchesProduct) {
                    hasValidPro = true
                    val productId = purchase.products.firstOrNull { it == SUBSCRIPTION_PRODUCT_ID || it == LIFETIME_PRODUCT_ID } ?: "unknown"
                    if (!purchase.isAcknowledged) {
                        acknowledge(purchase)
                    }
                    val productType = if (productId == SUBSCRIPTION_PRODUCT_ID) "subs" else "inapp"
                    syncProTokenWithBackend(purchase, productId, productType, forceRefresh = true)
                }
            }
        }

        if (hasValidPro) {
            updateProStatus(true)
        }
    }

    private fun acknowledge(purchase: Purchase) {
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(params) { result ->
            Timber.i("PlayBillingManager: Purchase acknowledged: ${result.responseCode}")
        }
    }

    private fun updateProStatus(isPro: Boolean, planType: ProProductType? = null) {
        scope.launch {
            ProStatusStore.updatePlayPro(context, isPro, planType)
            if (!isPro) {
                ProTokenStore.clearToken(context)
            }
        }
    }

    private fun syncProTokenWithBackend(
        purchase: Purchase,
        productId: String,
        productType: String,
        forceRefresh: Boolean = false,
    ) {
        // Register the barrier synchronously BEFORE launching on IO so updateProStatus(true)
        // cannot trigger a lookup/scan that races ahead of verifyGooglePlayPurchase + saveToken.
        val syncGate = ProTokenStore.beginSync()
        scope.launch(Dispatchers.IO) {
            try {
                if (!forceRefresh && !ProTokenStore.needsRefresh(context)) return@launch
                val service = VirusDetecService(
                    deviceIdProvider = { DeviceIdProvider.getDeviceId(context) },
                )
                val result = service.verifyGooglePlayPurchase(
                    purchaseToken = purchase.purchaseToken,
                    productId = productId,
                    productType = productType,
                    packageName = context.packageName,
                )
                result.onSuccess { verified ->
                    if (verified.proToken.isNotBlank()) {
                        ProTokenStore.saveToken(context, verified.proToken, verified.expiresAt)
                        Timber.i("PlayBillingManager: Synced backend Pro token (order=${verified.orderId}, exp=${verified.expiresAt})")
                    }
                }.onFailure { err ->
                    Timber.w(err, "PlayBillingManager: Failed to sync backend Pro token")
                }
            } finally {
                ProTokenStore.endSync(syncGate)
            }
        }
    }

    override fun destroy() {
        billingClient.endConnection()
        scope.cancel()
    }

    companion object {
        private const val SUBSCRIPTION_PRODUCT_ID = "universal_installer_pro_subscription"
        private const val LIFETIME_PRODUCT_ID = "universal_installer_pro_lifetime"
    }
}
