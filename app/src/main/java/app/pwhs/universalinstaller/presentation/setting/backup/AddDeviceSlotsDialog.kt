package app.pwhs.universalinstaller.presentation.setting.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.BillingPurchaseResult
import app.pwhs.core.billing.DeviceSlotProduct
import app.pwhs.universalinstaller.R
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun AddDeviceSlotsDialog(
    billingManager: BillingManager,
    activeProDevices: Int,
    maxProDevices: Int,
    onSlotsPurchased: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val prices by billingManager.deviceSlotPrices.collectAsState()
    var purchasingProduct by remember { mutableStateOf<DeviceSlotProduct?>(null) }

    AlertDialog(
        onDismissRequest = { if (purchasingProduct == null) onDismiss() },
        modifier = Modifier.padding(horizontal = 24.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = { Icon(Icons.Rounded.DevicesOther, contentDescription = null) },
        title = { Text(stringResource(R.string.cloud_sync_add_slots_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.cloud_sync_add_slots_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (maxProDevices > 0) {
                    Text(
                        text = stringResource(R.string.cloud_sync_account_pro_slots, activeProDevices, maxProDevices),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                DeviceSlotProduct.entries.forEach { product ->
                    val title = when (product) {
                        DeviceSlotProduct.SLOT_1 -> stringResource(R.string.cloud_sync_slot_pack_1)
                        DeviceSlotProduct.SLOT_3 -> stringResource(R.string.cloud_sync_slot_pack_3)
                        DeviceSlotProduct.SLOT_10 -> stringResource(R.string.cloud_sync_slot_pack_10)
                    }
                    val priceLabel = prices[product] ?: "—"
                    val isBusy = purchasingProduct == product
                    val isRecommended = product == DeviceSlotProduct.SLOT_3

                    Surface(
                        onClick = {
                            val act = activity ?: return@Surface
                            purchasingProduct = product
                            billingManager.launchDeviceSlotBillingFlow(act, product) { result ->
                                purchasingProduct = null
                                when (result) {
                                    is BillingPurchaseResult.Success -> {
                                        onSlotsPurchased()
                                        onDismiss()
                                    }
                                    is BillingPurchaseResult.UserCanceled -> Unit
                                    is BillingPurchaseResult.Error -> onError(result.message)
                                    is BillingPurchaseResult.Pending -> onDismiss()
                                    is BillingPurchaseResult.AlreadyOwned -> {
                                        onSlotsPurchased()
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        enabled = purchasingProduct == null && activity != null,
                        shape = RoundedCornerShape(14.dp),
                        color = if (isRecommended) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isRecommended) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                if (isRecommended) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.cloud_sync_slot_popular_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = priceLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = purchasingProduct == null) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
