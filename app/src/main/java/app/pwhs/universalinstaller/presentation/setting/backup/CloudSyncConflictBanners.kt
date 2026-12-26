package app.pwhs.universalinstaller.presentation.setting.backup

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.backup.CloudLinkedDeviceUi
import app.pwhs.universalinstaller.domain.backup.CloudVaultMetaUi
import org.json.JSONObject
import kotlin.math.ceil
import androidx.compose.ui.window.DialogProperties

data class CloudSyncUiState(
    val isSignedIn: Boolean = false,
    val boundEmail: String = "",
    val currentLinkId: String = "",
    val hasDefaultSyncKey: Boolean = false,
    val isProDevice: Boolean = false,
    val accountHasPro: Boolean = false,
    val proDeviceLimitReached: Boolean = false,
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val proBoundToOtherAccount: Boolean = false,
    val proOwnerMaskedEmail: String = "",
    val canTransferPro: Boolean = false,
    val isTransferringPro: Boolean = false,
    val showAccountSwitchRestorePrompt: Boolean = false,
    // Email OTP auth
    val emailInput: String = "",
    val otpInput: String = "",
    val challengeId: String? = null,
    val maskedEmail: String = "",
    val isRequestingOtp: Boolean = false,
    val isVerifyingOtp: Boolean = false,
    val resendCooldownSeconds: Int = 0,
    // Vault sync
    val isLoadingMeta: Boolean = false,
    val vaultMeta: CloudVaultMetaUi? = null,
    val useCustomPassphrase: Boolean = false,
    val passphrase: String = "",
    val passphraseError: String? = null,
    val showRestorePassphrasePrompt: Boolean = false,
    val isUploading: Boolean = false,
    val isRestoring: Boolean = false,
    val isSigningOut: Boolean = false,
    // Devices & legacy pairing
    val linkedDevices: List<CloudLinkedDeviceUi> = emptyList(),
    val isLoadingDevices: Boolean = false,
    val togglingProLinkId: String? = null,
    val revokingLinkId: String? = null,
    val isCreatingPairingCode: Boolean = false,
    val activePairingCode: String? = null,
    val pairingRemainingSeconds: Int = 0,
    val claimCodeInput: String = "",
    val isClaimingCode: Boolean = false,
    // Feedback
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * Renders account-switching protection banners inside [CloudSyncBottomSheet]:
 * 1. Vault restore guard when switching from Email A -> Email B where Email B already has a cloud backup.
 * 2. Pro entitlement conflict banner when this device's Google Play Pro is linked to another email,
 *    with an optional explicit transfer flow (`POST /api/v1/sync/email/transfer-pro`).
 */
@Composable
internal fun CloudSyncAccountSwitchBanners(
    state: CloudSyncUiState,
    onRestoreNow: () -> Unit,
    onDismissSwitchPrompt: () -> Unit,
    onConfirmTransferPro: () -> Unit,
) {
    var showTransferConfirmDialog by remember { mutableStateOf(false) }

    if (state.showAccountSwitchRestorePrompt) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.cloud_sync_switch_restore_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.cloud_sync_switch_restore_desc, state.boundEmail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onRestoreNow,
                        enabled = !state.isRestoring && !state.isUploading,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_sync_switch_restore_btn),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    TextButton(
                        onClick = onDismissSwitchPrompt,
                        enabled = !state.isRestoring,
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_sync_switch_keep_local_btn),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }

    if (state.proBoundToOtherAccount) {
        val maskedOwner = state.proOwnerMaskedEmail.ifBlank { "•••" }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (state.accountHasPro) {
                            stringResource(R.string.cloud_sync_pro_conflict_own_pro_banner, maskedOwner)
                        } else {
                            stringResource(R.string.cloud_sync_pro_conflict_free_banner, maskedOwner)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (state.canTransferPro) {
                    FilledTonalButton(
                        onClick = { showTransferConfirmDialog = true },
                        enabled = !state.isTransferringPro,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        if (state.isTransferringPro) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = stringResource(R.string.cloud_sync_transfer_pro_btn),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }

    if (showTransferConfirmDialog) {
        val maskedOwner = state.proOwnerMaskedEmail.ifBlank { "•••" }
        AlertDialog(
            onDismissRequest = { showTransferConfirmDialog = false },
            modifier = Modifier.padding(horizontal = 24.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            icon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
            title = { Text(stringResource(R.string.cloud_sync_transfer_pro_dialog_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.cloud_sync_transfer_pro_dialog_desc,
                        maskedOwner,
                        state.boundEmail,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTransferConfirmDialog = false
                        onConfirmTransferPro()
                    },
                ) {
                    Text(stringResource(R.string.cloud_sync_transfer_pro_confirm_btn))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTransferConfirmDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel_btn))
                }
            },
        )
    }
}

internal const val CLOUD_SYNC_SUPPORT_URL = "https://t.me/blockads_android_chat"

@Composable
internal fun CloudSyncSupportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { uriHandler.openUriSafely(context, CLOUD_SYNC_SUPPORT_URL) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SupportAgent,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.cloud_sync_support_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.cloud_sync_support_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

internal fun mapCloudSyncErrorMessage(context: Context, err: Throwable): String {
    val apiErr = err as? VirusDetecApiException
    return when (apiErr?.errorCode) {
        "INVALID_EMAIL" -> context.getString(R.string.cloud_sync_err_invalid_email)
        "OTP_INVALID_OR_EXPIRED" -> context.getString(R.string.cloud_sync_err_otp_invalid)
        "OTP_RATE_LIMITED" -> context.getString(R.string.cloud_sync_err_otp_rate_limited)
        "PRO_DEVICE_LIMIT_REACHED" -> context.getString(R.string.cloud_sync_err_pro_slot_limit)
        "SYNC_AUTH_REQUIRED" -> context.getString(R.string.cloud_sync_err_session_expired)
        "PRO_TRANSFER_COOLDOWN" -> {
            val retrySec = runCatching {
                apiErr.detailsJson?.let { JSONObject(it).optLong("retry_after_seconds", 0L) } ?: 0L
            }.getOrDefault(0L)
            val days = ceil(retrySec / 86400.0).toInt().coerceAtLeast(1)
            context.getString(R.string.cloud_sync_err_transfer_cooldown, days)
        }
        "PURCHASE_CANCELED_OR_REFUNDED" -> context.getString(R.string.cloud_sync_err_purchase_inactive)
        "PURCHASED_PRO_REQUIRED" -> context.getString(R.string.cloud_sync_err_pro_required)
        "INVALID_PRO_TOKEN", "PRO_PURCHASE_NOT_FOUND" -> context.getString(R.string.cloud_sync_err_transfer_unavailable)
        else -> err.message ?: "Cloud Sync request failed"
    }
}
