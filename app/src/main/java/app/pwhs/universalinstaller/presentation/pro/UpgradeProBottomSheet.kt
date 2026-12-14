package app.pwhs.universalinstaller.presentation.pro

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.R
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.BillingPurchaseResult
import app.pwhs.core.billing.ProEntitlement
import app.pwhs.core.billing.ProProductType
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.util.openUriSafely
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.universalinstaller.presentation.pro.components.PaywallContent
import app.pwhs.universalinstaller.presentation.pro.components.ProBoundOtherAccountView
import app.pwhs.universalinstaller.presentation.pro.components.ProCelebrationContent
import app.pwhs.universalinstaller.presentation.pro.components.ProIssueDialog
import app.pwhs.universalinstaller.presentation.pro.components.ProSupporterView
import app.pwhs.universalinstaller.presentation.setting.backup.CloudSyncActivity

private const val SUPPORT_COMMUNITY_URL = "https://t.me/blockads_android_chat"
private const val GOOGLE_PLAY_SUBS_URL = "https://play.google.com/store/account/subscriptions"

@Composable
fun UpgradeProBottomSheet(
    billingManager: BillingManager,
    onDismissRequest: () -> Unit,
    source: String = "unknown",
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = LocalView.current
        val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
        androidx.compose.runtime.SideEffect {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            if (window != null) {
                androidx.core.view.WindowInsetsControllerCompat(window, view).apply {
                    isAppearanceLightStatusBars = isLightTheme
                    isAppearanceLightNavigationBars = isLightTheme
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                ProPaywallFlow(
                    billingManager = billingManager,
                    onDismissRequest = onDismissRequest,
                    source = source,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 12.dp, end = 16.dp),
                ) {
                    IconButton(onClick = onDismissRequest) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProPaywallFlow(
    billingManager: BillingManager,
    onDismissRequest: () -> Unit,
    source: String = "unknown",
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val activity = remember(context) { context.findActivity() }

    val proEntitlement by billingManager.proEntitlement.collectAsState()
    val yearlyPrice by billingManager.yearlyPrice.collectAsState()
    val lifetimePrice by billingManager.lifetimePrice.collectAsState()
    val storedPrefs by context.dataStore.data.collectAsState(initial = null)
    val syncEmail = storedPrefs?.get(SharedPrefsKeys.SYNC_EMAIL)?.trim().orEmpty()
    val isSignedIn = !storedPrefs?.get(SharedPrefsKeys.SYNC_TOKEN).isNullOrBlank()
    val isPlayPro = storedPrefs?.get(SharedPrefsKeys.IS_PLAY_PRO) == true
    val isEmailPro = storedPrefs?.get(SharedPrefsKeys.IS_EMAIL_PRO) == true
    val proSlotRequired = storedPrefs?.get(SharedPrefsKeys.PRO_SLOT_REQUIRED) == true
    val proBoundOwnerEmail = storedPrefs?.get(SharedPrefsKeys.PRO_BOUND_OWNER_EMAIL)?.trim()
    val isPlayProBoundToOtherAccount = (isSignedIn && !isEmailPro && (isPlayPro || !proBoundOwnerEmail.isNullOrBlank())) ||
        (!isSignedIn && proSlotRequired)

    var justPurchased by remember { mutableStateOf(false) }
    var selectedPlan by remember { mutableStateOf(ProProductType.LIFETIME) }
    var isProcessing by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    var activeIssueResult by remember { mutableStateOf<BillingPurchaseResult?>(null) }

    val restoreSuccessMsg = stringResource(R.string.pro_restore_success)
    val restoreNotFoundMsg = stringResource(R.string.pro_restore_not_found)

    val launchPurchase: () -> Unit = {
        activity?.let { act ->
            AnalyticsHelper.logCheckoutStarted(selectedPlan.name.lowercase(), source)
            isProcessing = true
            billingManager.launchBillingFlow(act, selectedPlan) { result ->
                isProcessing = false
                when (result) {
                    is BillingPurchaseResult.Success -> {
                        justPurchased = true
                        AnalyticsHelper.logProPurchaseCompleted(selectedPlan.name.lowercase(), source)
                    }
                    is BillingPurchaseResult.AlreadyOwned -> {
                        justPurchased = true
                    }
                    is BillingPurchaseResult.UserCanceled -> {
                        AnalyticsHelper.logCheckoutCanceled(selectedPlan.name.lowercase(), source)
                        activeIssueResult = result
                    }
                    is BillingPurchaseResult.Error -> {
                        AnalyticsHelper.logPurchaseFailed(selectedPlan.name.lowercase(), result.code, result.message)
                        activeIssueResult = result
                    }
                    else -> {
                        activeIssueResult = result
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        billingManager.startConnection()
        AnalyticsHelper.logPaywallViewed(source)
    }

    Crossfade(
        targetState = when {
            justPurchased -> SheetContentState.CELEBRATION
            proEntitlement is ProEntitlement.Purchased -> SheetContentState.ALREADY_PRO
            isPlayProBoundToOtherAccount -> SheetContentState.BOUND_TO_OTHER_ACCOUNT
            else -> SheetContentState.PAYWALL
        },
        label = "PaywallStateTransition",
    ) { state ->
        when (state) {
            SheetContentState.CELEBRATION -> {
                ProCelebrationContent(onDismiss = onDismissRequest)
            }

            SheetContentState.ALREADY_PRO -> {
                ProSupporterView(
                    planType = (proEntitlement as? ProEntitlement.Purchased)?.planType,
                    onManageSubscriptions = { uriHandler.openUriSafely(context, GOOGLE_PLAY_SUBS_URL) },
                    onManageCloudSync = {
                        onDismissRequest()
                        context.startActivity(Intent(context, CloudSyncActivity::class.java))
                    },
                    onDismiss = onDismissRequest,
                )
            }

            SheetContentState.BOUND_TO_OTHER_ACCOUNT -> {
                ProBoundOtherAccountView(
                    currentEmail = syncEmail,
                    ownerMaskedEmail = proBoundOwnerEmail,
                    onOpenCloudSync = {
                        onDismissRequest()
                        context.startActivity(Intent(context, CloudSyncActivity::class.java))
                    },
                    onDismiss = onDismissRequest,
                )
            }

            SheetContentState.PAYWALL -> {
                PaywallContent(
                    billingManager = billingManager,
                    trialExpiresAtMillis = (proEntitlement as? ProEntitlement.Trial)?.expiresAtMillis,
                    yearlyPrice = yearlyPrice,
                    lifetimePrice = lifetimePrice,
                    selectedPlan = selectedPlan,
                    isProcessing = isProcessing,
                    isRestoring = isRestoring,
                    onPlanSelected = {
                        selectedPlan = it
                        AnalyticsHelper.logPaywallPlanSelected(it.name.lowercase())
                    },
                    onPurchase = launchPurchase,
                    onRestore = {
                        isRestoring = true
                        billingManager.queryPurchases { hasPro ->
                            isRestoring = false
                            AnalyticsHelper.logPurchaseRestored(hasPro)
                            if (hasPro) {
                                justPurchased = true
                                Toast.makeText(context.applicationContext, restoreSuccessMsg, Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context.applicationContext, restoreNotFoundMsg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                )
            }
        }
    }

    activeIssueResult?.let { issue ->
        ProIssueDialog(
            result = issue,
            onDismissRequest = { activeIssueResult = null },
            onRetry = {
                activeIssueResult = null
                launchPurchase()
            },
            onContactSupport = {
                activeIssueResult = null
                uriHandler.openUriSafely(context, SUPPORT_COMMUNITY_URL)
            },
        )
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private enum class SheetContentState {
    PAYWALL,
    CELEBRATION,
    ALREADY_PRO,
    BOUND_TO_OTHER_ACCOUNT,
}
