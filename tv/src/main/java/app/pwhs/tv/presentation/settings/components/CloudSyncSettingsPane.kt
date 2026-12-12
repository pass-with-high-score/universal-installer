package app.pwhs.tv.presentation.settings.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.tv.R
import app.pwhs.tv.TvButtonNoScale
import app.pwhs.tv.presentation.receive.TvCloudGateway
import app.pwhs.tv.presentation.receive.TvCloudPairState
import app.pwhs.tv.presentation.receive.components.TvCloudSyncPairDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CloudSyncSettingsPane() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gateway = remember(context) { TvCloudGateway(context.applicationContext) }

    var state by remember { mutableStateOf(TvCloudPairState()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showPairDialog by remember { mutableStateOf(false) }

    fun refreshStatus() {
        if (isRefreshing) return
        scope.launch {
            isRefreshing = true
            val linked = gateway.isVaultLinked()
            val storedEmail = gateway.getBoundEmail()
            if (!linked) {
                state = TvCloudPairState(isLinked = false)
                isRefreshing = false
                return@launch
            }
            state = state.copy(isLinked = true, boundEmail = storedEmail)
            gateway.fetchAccountStatus()
                .onSuccess { s ->
                    state = state.copy(
                        isLinked = true,
                        boundEmail = s.boundEmail.ifBlank { storedEmail },
                        isProDevice = s.isProDevice,
                        accountHasPro = s.accountHasPro,
                        proDeviceLimitReached = s.proDeviceLimitReached,
                        activeProDevices = s.activeProDevices,
                        maxProDevices = s.maxProDevices,
                        error = null,
                    )
                }
                .onFailure { err ->
                    val apiErr = err as? VirusDetecApiException
                    if (apiErr != null && (apiErr.httpCode == 401 || apiErr.errorCode == "SYNC_AUTH_REQUIRED")) {
                        SyncTokenStore.clearToken(context.applicationContext)
                        state = TvCloudPairState(
                            isLinked = false,
                            error = context.getString(R.string.tv_cloud_pair_unlinked),
                        )
                    } else {
                        state = state.copy(error = err.message)
                    }
                }
            isRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        refreshStatus()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.tv_settings_cloud_sync_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Status Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isLinked) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (state.isProDevice) Icons.Rounded.WorkspacePremium else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (state.isProDevice) MaterialTheme.colorScheme.primary else Color(0xFF4CAF50),
                        modifier = Modifier.size(24.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = state.boundEmail.ifBlank { stringResource(R.string.tv_cloud_pair_linked_badge) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val planText = when {
                            state.isProDevice && state.maxProDevices > 0 ->
                                stringResource(R.string.tv_settings_cloud_pro_active_slots, state.activeProDevices, state.maxProDevices)
                            state.isProDevice ->
                                stringResource(R.string.tv_settings_cloud_pro_active)
                            state.proDeviceLimitReached && state.maxProDevices > 0 ->
                                stringResource(R.string.tv_settings_cloud_pro_limit, state.activeProDevices, state.maxProDevices)
                            else ->
                                stringResource(R.string.tv_settings_cloud_free_badge)
                        }
                        Text(
                            text = planText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.isProDevice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.proDeviceLimitReached) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.tv_settings_cloud_pro_limit_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudSync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.tv_settings_cloud_not_linked_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = stringResource(R.string.tv_settings_cloud_not_linked_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!state.statusMessage.isNullOrBlank()) {
                Text(
                    text = state.statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF4CAF50),
                )
            }
            if (!state.error.isNullOrBlank()) {
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        // Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { showPairDialog = true },
                scale = TvButtonNoScale,
                shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isLinked) {
                        stringResource(R.string.tv_settings_cloud_switch_btn)
                    } else {
                        stringResource(R.string.tv_settings_cloud_sign_in_btn)
                    },
                )
            }

            if (state.isLinked) {
                Button(
                    onClick = { refreshStatus() },
                    enabled = !isRefreshing,
                    scale = TvButtonNoScale,
                    shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tv_settings_cloud_refresh_btn))
                }

                Button(
                    onClick = {
                        scope.launch {
                            gateway.clearSyncToken()
                            state = TvCloudPairState(
                                isLinked = false,
                                statusMessage = context.getString(R.string.tv_cloud_pair_unlinked),
                            )
                        }
                    },
                    scale = TvButtonNoScale,
                    shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                ) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tv_cloud_pair_unlink_btn))
                }
            }
        }
    }

    if (showPairDialog) {
        val deviceName = remember { "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64) }
        TvCloudSyncPairDialog(
            state = state,
            onRequestEmailOtp = { email ->
                val trimmed = email.trim()
                if (!trimmed.contains("@") || state.isClaiming) return@TvCloudSyncPairDialog
                scope.launch {
                    state = state.copy(isClaiming = true, error = null, statusMessage = null)
                    gateway.requestEmailOtp(trimmed)
                        .onSuccess { resp ->
                            val masked = resp.maskedEmail.ifBlank { trimmed }
                            state = state.copy(
                                isClaiming = false,
                                challengeId = resp.challengeId,
                                maskedEmail = masked,
                                statusMessage = context.getString(R.string.tv_cloud_email_otp_sent, masked),
                            )
                        }
                        .onFailure { err ->
                            state = state.copy(isClaiming = false, error = err.message ?: "Failed to send code")
                        }
                }
            },
            onVerifyEmailOtp = { email, otp ->
                val cid = state.challengeId ?: return@TvCloudSyncPairDialog
                val digits = otp.filter { it.isDigit() }
                if (digits.length != 6 || state.isClaiming) return@TvCloudSyncPairDialog
                scope.launch {
                    state = state.copy(isClaiming = true, error = null, statusMessage = null)
                    gateway.verifyEmailOtp(email.trim(), digits, cid, deviceName)
                        .onSuccess { s ->
                            state = TvCloudPairState(
                                isLinked = true,
                                boundEmail = s.boundEmail,
                                isProDevice = s.isProDevice,
                                accountHasPro = s.accountHasPro,
                                proDeviceLimitReached = s.proDeviceLimitReached,
                                activeProDevices = s.activeProDevices,
                                maxProDevices = s.maxProDevices,
                                statusMessage = context.getString(R.string.tv_cloud_pair_success),
                            )
                            showPairDialog = false
                        }
                        .onFailure { err ->
                            state = state.copy(isClaiming = false, error = err.message ?: "Invalid or expired code")
                        }
                }
            },
            onClaimCode = { code ->
                val clean = code.filter { it.isLetterOrDigit() }.uppercase()
                if (clean.length < 6 || state.isClaiming) return@TvCloudSyncPairDialog
                scope.launch {
                    state = state.copy(isClaiming = true, error = null, statusMessage = null)
                    gateway.claimPairing(clean, deviceName)
                        .onSuccess { s ->
                            state = TvCloudPairState(
                                isLinked = true,
                                boundEmail = s.boundEmail,
                                isProDevice = s.isProDevice,
                                accountHasPro = s.accountHasPro,
                                proDeviceLimitReached = s.proDeviceLimitReached,
                                activeProDevices = s.activeProDevices,
                                maxProDevices = s.maxProDevices,
                                statusMessage = context.getString(R.string.tv_cloud_pair_success),
                            )
                            showPairDialog = false
                        }
                        .onFailure { err ->
                            state = state.copy(isClaiming = false, error = err.message ?: "Failed to claim code")
                        }
                }
            },
            onUnlink = {
                scope.launch {
                    gateway.clearSyncToken()
                    state = TvCloudPairState(
                        isLinked = false,
                        statusMessage = context.getString(R.string.tv_cloud_pair_unlinked),
                    )
                    showPairDialog = false
                }
            },
            onDismiss = { showPairDialog = false },
        )
    }
}
