package app.pwhs.core.billing

import android.app.Activity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ProProductType {
    YEARLY,
    LIFETIME
}

enum class DeviceSlotProduct(val productId: String, val slots: Int) {
    SLOT_1("universal_installer_device_slot_1", 1),
    SLOT_3("universal_installer_device_slot_3", 3),
    SLOT_10("universal_installer_device_slot_10", 10);

    companion object {
        fun fromProductId(id: String): DeviceSlotProduct? = entries.find { it.productId == id }
    }
}

sealed interface ProEntitlement {
    data object Free : ProEntitlement
    data class Trial(val expiresAtMillis: Long) : ProEntitlement
    data class Purchased(val planType: ProProductType? = null) : ProEntitlement
}

sealed interface BillingPurchaseResult {
    data object Success : BillingPurchaseResult
    data class UserCanceled(val message: String? = null) : BillingPurchaseResult
    data class Error(val code: Int, val message: String) : BillingPurchaseResult
    data object Pending : BillingPurchaseResult
    data object AlreadyOwned : BillingPurchaseResult
}

interface BillingManager {
    val isProUser: StateFlow<Boolean>
    val proEntitlement: StateFlow<ProEntitlement>
    val yearlyPrice: StateFlow<String?>
    val lifetimePrice: StateFlow<String?>
    val deviceSlotPrices: StateFlow<Map<DeviceSlotProduct, String>>
        get() = MutableStateFlow(emptyMap())
    val isAvailable: Boolean
    val isBillingAvailable: StateFlow<Boolean>
        get() = MutableStateFlow(isAvailable)

    fun startConnection()
    fun launchBillingFlow(
        activity: Activity,
        productType: ProProductType,
        onResult: ((BillingPurchaseResult) -> Unit)? = null,
    )
    fun launchDeviceSlotBillingFlow(
        activity: Activity,
        product: DeviceSlotProduct,
        onResult: ((BillingPurchaseResult) -> Unit)? = null,
    ) {
        onResult?.invoke(BillingPurchaseResult.Error(-1, "Billing unavailable"))
    }
    fun queryPurchases(onComplete: ((Boolean) -> Unit)? = null)
    fun destroy()
}
