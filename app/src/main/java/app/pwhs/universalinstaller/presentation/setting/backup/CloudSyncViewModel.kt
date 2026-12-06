package app.pwhs.universalinstaller.presentation.setting.backup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.backup.BackupRestoreManager
import app.pwhs.universalinstaller.domain.backup.CloudBackupManager
import app.pwhs.universalinstaller.domain.backup.CloudLinkedDeviceUi
import app.pwhs.universalinstaller.domain.backup.CloudVaultMetaUi
import app.pwhs.universalinstaller.domain.backup.CustomPassphraseRequiredException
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
    val isSignedIn: Boolean = false,
    val boundEmail: String = "",
    val currentLinkId: String = "",
    val hasDefaultSyncKey: Boolean = false,
    val isProDevice: Boolean = false,
    val accountHasPro: Boolean = false,
    val proDeviceLimitReached: Boolean = false,
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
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

class CloudSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val backupRestoreManager: BackupRestoreManager =
        GlobalContext.get().get<BackupRestoreManager>()
    private val cloudBackupManager = CloudBackupManager(appContext, backupRestoreManager)

    private val _uiState = MutableStateFlow(CloudSyncUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

    private var cooldownJob: Job? = null
    private var pairingTimerJob: Job? = null

    init {
        refreshAccessAndVault()
    }

    fun refreshAccessAndVault() {
        viewModelScope.launch {
            val hasToken = cloudBackupManager.hasLinkedSyncToken()
            val email = cloudBackupManager.getBoundEmail().orEmpty()
            val linkId = cloudBackupManager.getCurrentLinkId().orEmpty()
            val hasKey = !cloudBackupManager.getSyncKey().isNullOrBlank()
            _uiState.update {
                it.copy(
                    isSignedIn = hasToken,
                    boundEmail = email,
                    currentLinkId = linkId,
                    hasDefaultSyncKey = hasKey,
                )
            }
            if (hasToken) {
                loadVaultMeta()
                loadLinkedDevices()
            }
        }
    }

    fun setEmailInput(value: String) =
        _uiState.update { it.copy(emailInput = value, errorMessage = null) }

    fun setOtpInput(value: String) {
        val digits = value.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(otpInput = digits, errorMessage = null) }
    }

    fun resetOtpChallenge() {
        _uiState.update { it.copy(challengeId = null, otpInput = "", maskedEmail = "", errorMessage = null) }
    }

    fun requestEmailOtp() {
        val email = _uiState.value.emailInput.trim()
        if (email.isBlank() || !email.contains("@") || _uiState.value.isRequestingOtp) {
            _uiState.update { it.copy(errorMessage = appContext.getString(R.string.cloud_sync_err_invalid_email)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRequestingOtp = true, errorMessage = null) }
            cloudBackupManager.requestEmailOtp(email = email)
                .onSuccess { resp ->
                    val cooldown = resp.cooldownSeconds.coerceAtLeast(30)
                    _uiState.update {
                        it.copy(
                            isRequestingOtp = false,
                            challengeId = resp.challengeId,
                            maskedEmail = resp.maskedEmail.ifBlank { email },
                            otpInput = "",
                            resendCooldownSeconds = cooldown,
                            statusMessage = appContext.getString(R.string.cloud_sync_otp_sent_toast, resp.maskedEmail.ifBlank { email }),
                        )
                    }
                    startResendCooldown(cooldown)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isRequestingOtp = false, errorMessage = mapErrorMessage(err))
                    }
                }
        }
    }

    fun verifyEmailOtp() {
        val state = _uiState.value
        val challengeId = state.challengeId ?: return
        if (state.otpInput.length != 6 || state.isVerifyingOtp) return
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingOtp = true, errorMessage = null) }
            cloudBackupManager.verifyEmailOtp(
                email = state.emailInput.trim(),
                otp = state.otpInput,
                challengeId = challengeId,
            ).onSuccess { resp ->
                cooldownJob?.cancel()
                _uiState.update {
                    it.copy(
                        isVerifyingOtp = false,
                        isSignedIn = true,
                        boundEmail = resp.email.ifBlank { state.emailInput.trim() },
                        currentLinkId = resp.linkId,
                        hasDefaultSyncKey = resp.syncKey.isNotBlank(),
                        isProDevice = resp.isPro,
                        accountHasPro = resp.accountHasPro,
                        proDeviceLimitReached = resp.proDeviceLimitReached,
                        maxProDevices = resp.maxProDevices,
                        activeProDevices = resp.activeProDevices,
                        challengeId = null,
                        otpInput = "",
                        statusMessage = appContext.getString(R.string.cloud_sync_signed_in_toast, resp.email),
                    )
                }
                loadVaultMeta()
                loadLinkedDevices()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isVerifyingOtp = false, errorMessage = mapErrorMessage(err))
                }
            }
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningOut = true, errorMessage = null) }
            cloudBackupManager.signOut()
            cooldownJob?.cancel()
            pairingTimerJob?.cancel()
            _uiState.value = CloudSyncUiState(
                statusMessage = appContext.getString(R.string.cloud_sync_signed_out_toast),
            )
        }
    }

    fun setUseCustomPassphrase(enabled: Boolean) =
        _uiState.update { it.copy(useCustomPassphrase = enabled, passphraseError = null, errorMessage = null) }

    fun setPassphrase(value: String) =
        _uiState.update { it.copy(passphrase = value, passphraseError = null, errorMessage = null) }

    fun dismissRestorePassphrasePrompt() =
        _uiState.update { it.copy(showRestorePassphrasePrompt = false, passphraseError = null) }

    fun setClaimCodeInput(value: String) {
        val clean = value.filter { it.isLetterOrDigit() }.uppercase().take(8)
        _uiState.update { it.copy(claimCodeInput = clean, errorMessage = null) }
    }

    fun uploadToCloudVault() {
        val state = _uiState.value
        if (state.isUploading || state.isRestoring) return
        val customPass = if (state.useCustomPassphrase || !state.hasDefaultSyncKey) {
            if (state.passphrase.isBlank()) {
                _uiState.update {
                    it.copy(
                        useCustomPassphrase = true,
                        passphraseError = appContext.getString(R.string.cloud_vault_err_empty_passphrase),
                    )
                }
                return
            }
            state.passphrase
        } else null

        viewModelScope.launch {
            _uiState.update { it.copy(isUploading = true, errorMessage = null, statusMessage = null) }
            val expectedRev = _uiState.value.vaultMeta?.takeIf { it.exists }?.revision
            cloudBackupManager.encryptAndUploadVault(
                customPassphrase = customPass,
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
                handlePossibleAuthFailure(err)
                val message = when (err) {
                    is VaultPayloadTooLargeException ->
                        appContext.getString(R.string.cloud_vault_err_too_large, err.sizeKb)
                    else -> mapErrorMessage(err)
                }
                _uiState.update { it.copy(isUploading = false, errorMessage = message) }
            }
        }
    }

    fun restoreFromCloudVault(overridePassphrase: String? = null) {
        val state = _uiState.value
        if (state.isUploading || state.isRestoring) return
        val effectivePass = overridePassphrase?.takeIf { it.isNotBlank() }
            ?: if (state.useCustomPassphrase && state.passphrase.isNotBlank()) state.passphrase else null

        viewModelScope.launch {
            _uiState.update {
                it.copy(isRestoring = true, errorMessage = null, statusMessage = null, showRestorePassphrasePrompt = false)
            }
            cloudBackupManager.downloadAndRestoreVault(customPassphrase = effectivePass)
                .onSuccess { summary ->
                    val parts = buildList {
                        if (summary.settingsRestored) add("Settings")
                        if (summary.tokensRestored) add("Tokens")
                        if (summary.statsRestored) add("Stats")
                        if (summary.trackedAppsCount > 0) add("${summary.trackedAppsCount} apps")
                        if (summary.uninstallLogsCount > 0) add("${summary.uninstallLogsCount} logs")
                    }.joinToString(", ").ifBlank { "Cloud Sync" }
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = appContext.getString(R.string.cloud_vault_restore_success, parts),
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CustomPassphraseRequiredException) {
                        _uiState.update {
                            it.copy(isRestoring = false, showRestorePassphrasePrompt = true, passphraseError = null)
                        }
                    } else {
                        handlePossibleAuthFailure(err)
                        _uiState.update { it.copy(isRestoring = false, errorMessage = mapErrorMessage(err)) }
                    }
                }
        }
    }

    fun toggleDeviceProSlot(linkId: String, enabled: Boolean) {
        if (_uiState.value.togglingProLinkId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(togglingProLinkId = linkId, errorMessage = null) }
            cloudBackupManager.setDeviceProSlot(linkId, enabled)
                .onSuccess { resp ->
                    _uiState.update { s ->
                        val updated = s.linkedDevices.map { d ->
                            if (d.linkId == linkId) d.copy(proEnabled = resp.proEnabled) else d
                        }
                        s.copy(
                            togglingProLinkId = null,
                            linkedDevices = updated,
                            activeProDevices = resp.activeProDevices,
                            maxProDevices = resp.maxProDevices,
                            isProDevice = if (linkId == s.currentLinkId) resp.proEnabled else s.isProDevice,
                            proDeviceLimitReached = resp.activeProDevices >= resp.maxProDevices && !s.isProDevice,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(togglingProLinkId = null, errorMessage = mapErrorMessage(err)) }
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
                        it.copy(isCreatingPairingCode = false, activePairingCode = resp.pairingCode, pairingRemainingSeconds = secs)
                    }
                    startPairingCountdown(System.currentTimeMillis() + secs * 1000L)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isCreatingPairingCode = false, errorMessage = mapErrorMessage(err)) }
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
                        it.copy(isClaimingCode = false, claimCodeInput = "", statusMessage = appContext.getString(R.string.cloud_vault_claim_success))
                    }
                    refreshAccessAndVault()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isClaimingCode = false, errorMessage = mapErrorMessage(err)) }
                }
        }
    }

    fun revokeDevice(linkId: String) {
        if (_uiState.value.revokingLinkId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(revokingLinkId = linkId, errorMessage = null) }
            cloudBackupManager.revokeDevice(linkId)
                .onSuccess {
                    if (linkId == _uiState.value.currentLinkId) {
                        cloudBackupManager.clearLocalSession()
                        _uiState.value = CloudSyncUiState(statusMessage = appContext.getString(R.string.cloud_sync_signed_out_toast))
                    } else {
                        _uiState.update {
                            it.copy(
                                revokingLinkId = null,
                                linkedDevices = it.linkedDevices.filterNot { d -> d.linkId == linkId },
                                statusMessage = appContext.getString(R.string.cloud_vault_device_revoked),
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(revokingLinkId = null, errorMessage = mapErrorMessage(err)) }
                }
        }
    }

    fun clearFeedback() = _uiState.update { it.copy(statusMessage = null) }

    private fun loadVaultMeta() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMeta = true) }
            cloudBackupManager.fetchVaultMeta()
                .onSuccess { meta ->
                    _uiState.update {
                        it.copy(
                            isLoadingMeta = false,
                            vaultMeta = meta,
                            boundEmail = meta.boundEmail.ifBlank { it.boundEmail },
                            isProDevice = meta.isPro,
                            accountHasPro = meta.accountHasPro,
                            maxProDevices = meta.maxProDevices.takeIf { m -> m > 0 } ?: it.maxProDevices,
                            activeProDevices = meta.activeProDevices,
                            proDeviceLimitReached = meta.accountHasPro && !meta.isPro && meta.maxProDevices > 0 && meta.activeProDevices >= meta.maxProDevices,
                        )
                    }
                }
                .onFailure { err ->
                    handlePossibleAuthFailure(err)
                    _uiState.update { it.copy(isLoadingMeta = false) }
                }
        }
    }

    private fun loadLinkedDevices() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDevices = true) }
            cloudBackupManager.listDevicesWithQuota()
                .onSuccess { quota ->
                    _uiState.update {
                        it.copy(
                            isLoadingDevices = false,
                            linkedDevices = quota.devices,
                            maxProDevices = quota.maxProDevices.takeIf { m -> m > 0 } ?: it.maxProDevices,
                            activeProDevices = quota.activeProDevices,
                        )
                    }
                }
                .onFailure { _uiState.update { it.copy(isLoadingDevices = false) } }
        }
    }

    private suspend fun handlePossibleAuthFailure(err: Throwable) {
        val apiErr = err as? VirusDetecApiException ?: return
        if (apiErr.httpCode == 401 || apiErr.errorCode == "SYNC_AUTH_REQUIRED") {
            cloudBackupManager.clearLocalSession()
            _uiState.update { it.copy(isSignedIn = false, boundEmail = "", currentLinkId = "", hasDefaultSyncKey = false) }
        }
    }

    private fun mapErrorMessage(err: Throwable): String {
        val apiErr = err as? VirusDetecApiException
        return when (apiErr?.errorCode) {
            "INVALID_EMAIL" -> appContext.getString(R.string.cloud_sync_err_invalid_email)
            "OTP_INVALID_OR_EXPIRED" -> appContext.getString(R.string.cloud_sync_err_otp_invalid)
            "OTP_RATE_LIMITED" -> appContext.getString(R.string.cloud_sync_err_otp_rate_limited)
            "PRO_DEVICE_LIMIT_REACHED" -> appContext.getString(R.string.cloud_sync_err_pro_slot_limit)
            "SYNC_AUTH_REQUIRED" -> appContext.getString(R.string.cloud_sync_err_session_expired)
            else -> err.message ?: "Cloud Sync request failed"
        }
    }

    private fun startResendCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            var remaining = seconds
            while (isActive && remaining > 0) {
                _uiState.update { it.copy(resendCooldownSeconds = remaining) }
                delay(1000L)
                remaining--
            }
            _uiState.update { it.copy(resendCooldownSeconds = 0) }
        }
    }

    private fun startPairingCountdown(expiresAtMs: Long) {
        pairingTimerJob?.cancel()
        pairingTimerJob = viewModelScope.launch {
            while (isActive) {
                val remaining = ((expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                _uiState.update { it.copy(pairingRemainingSeconds = remaining) }
                if (remaining <= 0) break
                delay(1000L)
            }
        }
    }
}
