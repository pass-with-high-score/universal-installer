package app.pwhs.universalinstaller.presentation.setting.backup

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pwhs.core.billing.BillingManager
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.backup.CloudVaultMetaUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.koin.compose.koinInject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncScreen(
    onBack: () -> Unit,
    onUpgradePro: () -> Unit,
    cloudViewModel: CloudSyncViewModel = viewModel(),
    billingManager: BillingManager = koinInject(),
) {
    val context = LocalContext.current
    val state by cloudViewModel.uiState.collectAsState()
    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
    var showPassphrase by remember { mutableStateOf(false) }
    var showMoreOptions by remember { mutableStateOf(false) }
    var showAddSlotsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cloudViewModel.refreshAccessAndVault()
    }

    LaunchedEffect(state.isSignedIn) {
        if (!state.isSignedIn) return@LaunchedEffect
        while (isActive) {
            delay(5_000L)
            cloudViewModel.pollLinkedDevicesQuietly()
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            cloudViewModel.clearFeedback()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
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
                            text = stringResource(R.string.cloud_vault_sheet_title),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {

            if (!state.isSignedIn) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(app.pwhs.core.R.drawable.ic_feature_cloud_sync),
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                    )
                }
                CloudSyncEmailAuthSection(
                    emailInput = state.emailInput,
                    otpInput = state.otpInput,
                    challengeId = state.challengeId,
                    maskedEmail = state.maskedEmail,
                    isRequestingOtp = state.isRequestingOtp,
                    isVerifyingOtp = state.isVerifyingOtp,
                    resendCooldownSeconds = state.resendCooldownSeconds,
                    onEmailChanged = cloudViewModel::setEmailInput,
                    onOtpChanged = cloudViewModel::setOtpInput,
                    onRequestOtp = cloudViewModel::requestEmailOtp,
                    onVerifyOtp = cloudViewModel::verifyEmailOtp,
                    onResetChallenge = cloudViewModel::resetOtpChallenge,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                CloudSyncClaimCodeSection(
                    claimCode = state.claimCodeInput,
                    isClaiming = state.isClaimingCode,
                    onCodeChanged = cloudViewModel::setClaimCodeInput,
                    onClaimClick = cloudViewModel::claimPairingCode,
                )
            } else {
                // 1. Clean Account Row (no heavy nested border)
                CloudSyncAccountHeaderCard(
                    boundEmail = state.boundEmail,
                    accountHasPro = state.accountHasPro,
                    activeProDevices = state.activeProDevices,
                    maxProDevices = state.maxProDevices,
                    isSigningOut = state.isSigningOut,
                    onSignOut = cloudViewModel::signOut,
                )

                CloudSyncAccountSwitchBanners(
                    state = state,
                    onRestoreNow = { cloudViewModel.restoreFromCloudVault() },
                    onDismissSwitchPrompt = cloudViewModel::dismissAccountSwitchRestorePrompt,
                    onConfirmTransferPro = cloudViewModel::transferProToCurrentAccount,
                )

                if (state.accountHasPro && state.proDeviceLimitReached && state.maxProDevices > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(
                                        R.string.cloud_sync_pro_limit_banner,
                                        state.activeProDevices,
                                        state.maxProDevices,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                            if (isBillingAvailable) {
                                TextButton(onClick = { showAddSlotsDialog = true }) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.cloud_sync_add_slots_title))
                                }
                            }
                        }
                    }
                }

                // 2. Unified Backup Status + 1-Tap Action Card
                CloudSyncBackupActionCard(
                    isLoadingMeta = state.isLoadingMeta,
                    meta = state.vaultMeta,
                    isUploading = state.isUploading,
                    isRestoring = state.isRestoring,
                    onBackup = cloudViewModel::uploadToCloudVault,
                    onRestore = { cloudViewModel.restoreFromCloudVault() },
                )

                // 3. Clean Flat Devices Section + Add Pro Slots action
                CloudSyncDevicesSection(
                    linkedDevices = state.linkedDevices,
                    currentLinkId = state.currentLinkId,
                    accountHasPro = state.accountHasPro,
                    canBuySlots = isBillingAvailable && state.accountHasPro,
                    togglingProLinkId = state.togglingProLinkId,
                    isLoadingDevices = state.isLoadingDevices,
                    revokingLinkId = state.revokingLinkId,
                    onAddSlotsClick = { showAddSlotsDialog = true },
                    onToggleProSlot = cloudViewModel::toggleDeviceProSlot,
                    onRevokeDevice = cloudViewModel::revokeDevice,
                )

                // 4. Collapsible "More options" (Custom Passphrase + 8-Char TV Code)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showMoreOptions = !showMoreOptions }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.cloud_sync_more_options),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        imageVector = if (showMoreOptions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                AnimatedVisibility(visible = showMoreOptions || state.useCustomPassphrase) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.cloud_sync_advanced_passphrase_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = stringResource(R.string.cloud_sync_advanced_passphrase_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = state.useCustomPassphrase,
                                onCheckedChange = cloudViewModel::setUseCustomPassphrase,
                            )
                        }
                        if (state.useCustomPassphrase) {
                            OutlinedTextField(
                                value = state.passphrase,
                                onValueChange = cloudViewModel::setPassphrase,
                                label = { Text(stringResource(R.string.cloud_vault_passphrase_label)) },
                                supportingText = {
                                    Text(state.passphraseError ?: stringResource(R.string.cloud_vault_passphrase_hint))
                                },
                                isError = state.passphraseError != null,
                                singleLine = true,
                                visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                        Icon(
                                            imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null,
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (state.accountHasPro) {
                            CloudSyncTvPairingCodeSection(
                                activePairingCode = state.activePairingCode,
                                remainingSeconds = state.pairingRemainingSeconds,
                                isCreatingCode = state.isCreatingPairingCode,
                                onGenerateCode = cloudViewModel::generatePairingCode,
                            )
                        }
                    }
                }
            }

            if (state.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            CloudSyncSupportCard()
        }
    }

    if (state.showRestorePassphrasePrompt) {
        RestorePassphraseDialog(
            onConfirm = { pass -> cloudViewModel.restoreFromCloudVault(overridePassphrase = pass) },
            onDismiss = cloudViewModel::dismissRestorePassphrasePrompt,
        )
    }

    if (showAddSlotsDialog) {
        AddDeviceSlotsDialog(
            billingManager = billingManager,
            activeProDevices = state.activeProDevices,
            maxProDevices = state.maxProDevices,
            onSlotsPurchased = {
                Toast.makeText(context, context.getString(R.string.cloud_sync_slot_added_toast), Toast.LENGTH_SHORT).show()
                cloudViewModel.refreshAccessAndVault()
            },
            onError = { msg ->
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showAddSlotsDialog = false },
        )
    }
}

@Composable
private fun CloudSyncBackupActionCard(
    isLoadingMeta: Boolean,
    meta: CloudVaultMetaUi?,
    isUploading: Boolean,
    isRestoring: Boolean,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                isLoadingMeta -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.cloud_vault_downloading),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                meta == null || !meta.exists -> {
                    Text(
                        text = stringResource(R.string.cloud_vault_status_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(
                                R.string.cloud_vault_status_revision,
                                formatLocalBackupTime(meta.updatedAt),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val displayDevice = meta.updatedByDeviceName
                            .ifBlank { "Device" }
                            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                        Text(
                            text = stringResource(
                                R.string.cloud_vault_status_device,
                                displayDevice,
                                meta.trackedAppsCount,
                                meta.profilesCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onBackup,
                    enabled = !isUploading && !isRestoring,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (isUploading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.cloud_vault_backup_now_btn), maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onRestore,
                    enabled = !isUploading && !isRestoring && (meta?.exists != false),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (isRestoring) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.cloud_vault_restore_now_btn), maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun formatLocalBackupTime(isoTimestamp: String): String {
    if (isoTimestamp.isBlank()) return "—"
    return runCatching {
        val instant = Instant.parse(isoTimestamp)
        val local = instant.atZone(ZoneId.systemDefault())
        DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault()).format(local)
    }.getOrElse {
        isoTimestamp.take(16).replace('T', ' ')
    }
}
