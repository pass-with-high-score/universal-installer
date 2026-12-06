package app.pwhs.universalinstaller.billing

import android.app.Activity
import android.content.Context
import app.pwhs.core.billing.BillingPurchaseResult
import app.pwhs.core.billing.DeviceSlotProduct
import app.pwhs.core.network.DeviceIdProvider
import app.pwhs.core.network.ProTokenStore
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.VirusDetecService
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

internal class PlayDeviceSlotBillingHelper(
    private val context: Context,
    private val billingClient: BillingClient,
    private val scope: CoroutineScope,
) {
    private val productDetailsMap = ConcurrentHashMap<DeviceSlotProduct, ProductDetails>()
    private val _prices = MutableStateFlow<Map<DeviceSlotProduct, String>>(emptyMap())
    val prices: StateFlow<Map<DeviceSlotProduct, String>> = _prices.asStateFlow()

    fun queryProductDetails() {
        if (!billingClient.isReady) return
        val products = DeviceSlotProduct.entries.map { slot ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(slot.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()
        billingClient.queryProductDetailsAsync(params) { result, detailsResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val updatedPrices = mutableMapOf<DeviceSlotProduct, String>()
                detailsResult.productDetailsList.forEach { details ->
                    val slot = DeviceSlotProduct.fromProductId(details.productId) ?: return@forEach
                    productDetailsMap[slot] = details
                    details.oneTimePurchaseOfferDetails?.formattedPrice?.let { price ->
                        updatedPrices[slot] = price
                    }
                }
                _prices.value = updatedPrices
                Timber.d("PlayDeviceSlotBillingHelper: Loaded slot prices=$updatedPrices")
            } else {
                Timber.w("PlayDeviceSlotBillingHelper: Query failed: ${result.debugMessage}")
            }
        }
    }

    fun launchFlow(
        activity: Activity,
        product: DeviceSlotProduct,
        onError: (BillingPurchaseResult.Error) -> Unit,
    ): Boolean {
        val details = productDetailsMap[product]
        if (details == null) {
            queryProductDetails()
            onError(
                BillingPurchaseResult.Error(
                    BillingClient.BillingResponseCode.ITEM_UNAVAILABLE,
                    "Product details not loaded yet. Please try again.",
                )
            )
            return false
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        val response = billingClient.launchBillingFlow(activity, params)
        if (response.responseCode != BillingClient.BillingResponseCode.OK) {
            onError(BillingPurchaseResult.Error(response.responseCode, response.debugMessage))
            return false
        }
        return true
    }

    fun isDeviceSlotPurchase(purchase: Purchase): Boolean =
        purchase.products.any { DeviceSlotProduct.fromProductId(it) != null }

    fun verifyAndConsumePurchase(
        purchase: Purchase,
        onComplete: ((BillingPurchaseResult) -> Unit)? = null,
    ) {
        val productId = purchase.products.firstOrNull { DeviceSlotProduct.fromProductId(it) != null } ?: return
        scope.launch(Dispatchers.IO) {
            val service = VirusDetecService(
                deviceIdProvider = { DeviceIdProvider.getDeviceId(context) },
                proTokenProvider = { ProTokenStore.getValidToken(context) },
                syncTokenProvider = { SyncTokenStore.getValidToken(context) },
            )
            val result = service.verifyGooglePlayPurchase(
                purchaseToken = purchase.purchaseToken,
                productId = productId,
                productType = "inapp",
                packageName = context.packageName,
            )
            result.onSuccess { verified ->
                if (verified.shouldConsume || verified.type == "device_slot_addon") {
                    val consumeParams = ConsumeParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                    billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                        Timber.i("PlayDeviceSlotBillingHelper: Consumed $productId (code=${consumeResult.responseCode})")
                        scope.launch(Dispatchers.Main) {
                            onComplete?.invoke(BillingPurchaseResult.Success)
                        }
                    }
                } else {
                    scope.launch(Dispatchers.Main) {
                        onComplete?.invoke(BillingPurchaseResult.Success)
                    }
                }
            }.onFailure { err ->
                Timber.w(err, "PlayDeviceSlotBillingHelper: Verify failed for $productId")
                scope.launch(Dispatchers.Main) {
                    onComplete?.invoke(
                        BillingPurchaseResult.Error(-1, err.message ?: "Failed to verify device slot purchase")
                    )
                }
            }
        }
    }
}
