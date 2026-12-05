package app.pwhs.universalinstaller.presentation.setting.backup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.ProEntitlement
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.backup.BackupRestoreManager
import app.pwhs.universalinstaller.domain.backup.CloudBackupManager
import app.pwhs.universalinstaller.domain.backup.CloudLinkedDeviceUi
import app.pwhs.universalinstaller.domain.backup.CloudVaultMetaUi
import app.pwhs.universalinstaller.domain.backup.VaultPayloadTooLargeException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

data class CloudSyncUiState(
    val hasCloudAccess: Boolean = false,
    val isLinkedSecondaryDevice: Boolean = false,
    val isLoadingMeta: Boolean = false,
    val vaultMeta: CloudVaultMetaUi? = null,
    val passphrase: String = "",
    val confirmPassphrase: String = "",
    val passphraseError: String? = null,
    val isUploading: Boolean = false,
    val isRestoring: Boolean = false,
    // Pairing & devices
    val isCreatingPairingCode: Boolean = false,
    val activePairingCode: String? = null,
    val pairingRemainingSeconds: Int = 0,
    val claimCodeInput: String = "",
    val isClaimingCode: Boolean = false,
    val linkedDevices: List<CloudLinkedDeviceUi> = emptyList(),
    val isLoadingDevices: Boolean = false,
    val revokingLinkId: String? = null,
    // Feedback
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class CloudSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val backupRestoreManager: BackupRestoreManager =
        GlobalContext.get().get<BackupRestoreManager>()
    private val billingManager: BillingManager? =
        runCatching { GlobalContext.get().get<BillingManager>() }.getOrNull()
    private val cloudBackupManager = CloudBackupManager(appContext, backupRestoreManager)

    private val _uiState = MutableStateFlow(CloudSyncUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

    private var pairingTimerJob: Job? = null

    init {
        viewModelScope.launch {
            refreshAccessAndVault()
            billingManager?.proEntitlement?.collect {
                refreshAccessAndVault()
            }
        }
    }

    fun refreshAccessAndVault() {
        viewModelScope.launch {
            val entitlement = billingManager?.proEntitlement?.value ?: ProEntitlement.Free
            val isPurchased = entitlement is ProEntitlement.Purchased
            val hasSyncToken = cloudBackupManager.hasLinkedSyncToken()
            val hasAccess = isPurchased || hasSyncToken
            _uiState.update {
                it.copy(
                    hasCloudAccess = hasAccess,
                    isLinkedSecondaryDevice = !isPurchased && hasSyncToken,
                )
            }
            if (hasAccess) {
                loadVaultMeta()
                loadLinkedDevices()
            }
        }
    }

    fun setPassphrase(value: String) =
        _uiState.update { it.copy(passphrase = value, passphraseError = null, errorMessage = null) }

    fun setConfirmPassphrase(value: String) =
        _uiState.update { it.copy(confirmPassphrase = value, passphraseError = null, errorMessage = null) }

    fun setClaimCodeInput(value: String) {
        val clean = value.filter { it.isLetterOrDigit() }.uppercase().take(8)
        _uiState.update { it.copy(claimCodeInput = clean, errorMessage = null) }
    }

    fun uploadToCloudVault() {
        val state = _uiState.value
        if (state.isUploading || state.isRestoring) return
        if (state.passphrase.isBlank()) {
            _uiState.update { it.copy(passphraseError = appContext.getString(R.string.cloud_vault_err_empty_passphrase)) }
            return
        }
        if (state.confirmPassphrase.isNotBlank() && state.passphrase != state.confirmPassphrase) {
            _uiState.update { it.copy(passphraseError = appContext.getString(R.string.cloud_vault_err_passphrase_mismatch)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isUploading = true, errorMessage = null, statusMessage = null) }
            val expectedRev = _uiState.value.vaultMeta?.takeIf { it.exists }?.revision
            cloudBackupManager.encryptAndUploadVault(
                passphrase = state.passphrase,
                expectedRevision = expectedRev,
            ).onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        isUploading = false,
                        statusMessage = appContext.getString(R.string.cloud_vault_sync_success, saved.revision),
                    )
                }
                loadVaultMeta()
            }.onFailure { err ->
                val message = when (err) {
                    is VaultPayloadTooLargeException ->
                        appContext.getString(R.string.cloud_vault_err_too_large, err.sizeKb)
                    else -> err.message ?: "Cloud upload failed"
                }
                _uiState.update { it.copy(isUploading = false, errorMessage = message) }
            }
        }
    }

    fun restoreFromCloudVault() {
        val state = _uiState.value
        if (state.isUploading || state.isRestoring) return
        if (state.passphrase.isBlank()) {
            _uiState.update { it.copy(passphraseError = appContext.getString(R.string.cloud_vault_err_empty_passphrase)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, errorMessage = null, statusMessage = null) }
            cloudBackupManager.downloadAndRestoreVault(passphrase = state.passphrase)
                .onSuccess { summary ->
                    val parts = buildList {
                        if (summary.settingsRestored) add("Settings")
                        if (summary.tokensRestored) add("Tokens")
                        if (summary.trackedAppsCount > 0) add("${summary.trackedAppsCount} apps")
                        if (summary.uninstallLogsCount > 0) add("${summary.uninstallLogsCount} logs")
                    }.joinToString(", ").ifBlank { "Vault" }
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = appContext.getString(R.string.cloud_vault_restore_success, parts),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            errorMessage = err.message ?: "Cloud restore failed",
                        )
                    }
                }
        }
    }

    fun generatePairingCode() {
        if (_uiState.value.isCreatingPairingCode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingPairingCode = true, errorMessage = null) }
            cloudBackupManager.createPairingCode()
                .onSuccess { resp ->
                    val secs = resp.expiresInSeconds.coerceAtLeast(60)
                    _uiState.update {
                        it.copy(
                            isCreatingPairingCode = false,
                            activePairingCode = resp.pairingCode,
                            pairingRemainingSeconds = secs,
                        )
                    }
                    startPairingCountdown(System.currentTimeMillis() + secs * 1000L)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isCreatingPairingCode = false,
                            errorMessage = err.message ?: "Failed to generate pairing code",
                        )
                    }
                }
        }
    }

    fun claimPairingCode() {
        val code = _uiState.value.claimCodeInput.trim()
        if (code.length < 6 || _uiState.value.isClaimingCode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClaimingCode = true, errorMessage = null) }
            cloudBackupManager.claimPairingCode(code)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isClaimingCode = false,
                            claimCodeInput = "",
                            statusMessage = appContext.getString(R.string.cloud_vault_claim_success),
                        )
                    }
                    refreshAccessAndVault()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isClaimingCode = false,
                            errorMessage = err.message ?: "Invalid or expired pairing code",
                        )
                    }
                }
        }
    }

    fun revokeDevice(linkId: String) {
        if (_uiState.value.revokingLinkId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(revokingLinkId = linkId, errorMessage = null) }
            cloudBackupManager.revokeDevice(linkId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            revokingLinkId = null,
                            linkedDevices = it.linkedDevices.filterNot { d -> d.linkId == linkId },
                            statusMessage = appContext.getString(R.string.cloud_vault_device_revoked),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            revokingLinkId = null,
                            errorMessage = err.message ?: "Failed to revoke device",
                        )
                    }
                }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private suspend fun loadVaultMeta() {
        _uiState.update { it.copy(isLoadingMeta = true) }
        cloudBackupManager.fetchVaultMeta()
            .onSuccess { meta -> _uiState.update { it.copy(isLoadingMeta = false, vaultMeta = meta) } }
            .onFailure { _uiState.update { it.copy(isLoadingMeta = false) } }
    }

    private suspend fun loadLinkedDevices() {
        _uiState.update { it.copy(isLoadingDevices = true) }
        cloudBackupManager.listDevices()
            .onSuccess { devices -> _uiState.update { it.copy(isLoadingDevices = false, linkedDevices = devices) } }
            .onFailure { _uiState.update { it.copy(isLoadingDevices = false) } }
    }

    private fun startPairingCountdown(expiresAtMs: Long) {
        pairingTimerJob?.cancel()
        pairingTimerJob = viewModelScope.launch {
            while (isActive) {
                val remaining = ((expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        pairingRemainingSeconds = remaining,
                        activePairingCode = if (remaining <= 0) null else it.activePairingCode,
                    )
                }
                if (remaining <= 0) break
                delay(1000L)
            }
        }
    }
}
