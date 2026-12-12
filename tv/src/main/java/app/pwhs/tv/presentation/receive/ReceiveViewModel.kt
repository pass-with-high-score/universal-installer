package app.pwhs.tv.presentation.receive

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.data.ApkMetadataReader
import app.pwhs.core.data.DownloadsApkScanner
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.ApkFile
import app.pwhs.core.install.ApkInstaller
import app.pwhs.core.install.RootInstaller
import app.pwhs.tv.R
import app.pwhs.tv.install.TvInstallBackend
import app.pwhs.tv.install.TvShizuku
import app.pwhs.tv.install.ShizukuInstaller
import app.pwhs.core.receiver.ConnectedClient
import app.pwhs.core.receiver.ReceivedApk
import app.pwhs.core.receiver.ReceivingProgress
import app.pwhs.core.receiver.ReceiverStatus
import app.pwhs.core.receiver.TvReceiverState
import app.pwhs.core.receiver.TvReceiver
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.core.util.RootShell
import app.pwhs.core.util.SourceFileDeleter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ReceiveViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val metadataReader = ApkMetadataReader(context)
    private val installer = ApkInstaller(context)
    private val rootInstaller = RootInstaller(context)
    private val shizukuInstaller = ShizukuInstaller(context)
    private val networkDownloader = app.pwhs.core.network.NetworkApkDownloader(context)
    private val cloudGateway = TvCloudGateway(context)

    private val _quickDropState = MutableStateFlow(TvQuickDropState())
    val quickDropState: StateFlow<TvQuickDropState> = _quickDropState.asStateFlow()

    private val _cloudPairState = MutableStateFlow(TvCloudPairState())
    val cloudPairState: StateFlow<TvCloudPairState> = _cloudPairState.asStateFlow()

    val status: StateFlow<ReceiverStatus> = TvReceiverState.status
    val connectedClient: StateFlow<ConnectedClient?> = TvReceiverState.connectedClient
    val receivingProgress: StateFlow<ReceivingProgress?> = TvReceiverState.receivingProgress

    private val _pendingApk = MutableStateFlow<ReceivedApk?>(null)
    val pendingApk: StateFlow<ReceivedApk?> = _pendingApk.asStateFlow()

    private val _downloads = MutableStateFlow<List<ApkFile>>(emptyList())
    val downloads: StateFlow<List<ApkFile>> = _downloads.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _installingLabel = MutableStateFlow<String?>(null)
    val installingLabel: StateFlow<String?> = _installingLabel.asStateFlow()

    /** 0f..1f while the session is being written, null when the total size is unknown/idle. */
    private val _installProgress = MutableStateFlow<Float?>(null)
    val installProgress: StateFlow<Float?> = _installProgress.asStateFlow()

    private val _installResult = MutableStateFlow<InstallOutcome?>(null)
    val installResult: StateFlow<InstallOutcome?> = _installResult.asStateFlow()

    private val _deleteOutcome = MutableStateFlow<DeleteOutcome?>(null)
    val deleteOutcome: StateFlow<DeleteOutcome?> = _deleteOutcome.asStateFlow()

    /** Kept so the result overlay can offer a one-tap Retry without re-picking the APK. */
    private var lastInstall: InstallRequest? = null

    sealed interface InstallOutcome {
        data class Success(val label: String, val silent: Boolean = false, val packageName: String? = null) : InstallOutcome
        data class Failure(val label: String, val message: String) : InstallOutcome
    }

    sealed interface DeleteOutcome {
        data class Success(val label: String) : DeleteOutcome
        data class Failure(val label: String) : DeleteOutcome
    }

    private data class InstallRequest(val uri: Uri, val isBundle: Boolean, val label: String, val sizeBytes: Long)

    init {
        // Ensure TvReceiver is running
        if (TvReceiverState.status.value is ReceiverStatus.Stopped) {
            TvReceiver.start(context)
        }
        // Clear any stale progress from previous session
        TvReceiverState.emitReceivingProgress(null)
        viewModelScope.launch {
            context.dataStore.data
                .map { prefs ->
                    Triple(
                        prefs[SharedPrefsKeys.SYNC_EMAIL].orEmpty(),
                        prefs[SharedPrefsKeys.SYNC_TOKEN].orEmpty(),
                        prefs[SharedPrefsKeys.IS_EMAIL_PRO] == true,
                    )
                }
                .distinctUntilChanged()
                .collectLatest {
                    refreshCloudPairStatus()
                }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(3000)
                val current = TvReceiverState.connectedClient.value
                if (current != null && System.currentTimeMillis() - current.lastSeenTimestamp > 45_000L) {
                    TvReceiverState.updateConnectedClient(null)
                }
            }
        }
        viewModelScope.launch {
            TvReceiverState.received.collectLatest { received ->
                _installResult.value = null
                val ext = received.fileName.substringAfterLast('.', "")
                AnalyticsHelper.logFilePicked(
                    fileType = ext,
                    fileCount = 1,
                    source = TelemetryEvents.SOURCE_TV_RECEIVED
                )
                // Extract metadata immediately for received APK
                val metadata = metadataReader.readMetadata(Uri.fromFile(File(received.path)), received.fileName.isBundleName())
                val status = if (metadata != null) TelemetryEvents.PARSE_SUCCESS else TelemetryEvents.PARSE_CORRUPTED
                AnalyticsHelper.logPackageParseResult(
                    fileType = ext,
                    status = status,
                    hasObb = false,
                    targetSdk = metadata?.targetSdk ?: 0
                )
                _pendingApk.value = received.copy(metadata = metadata)
            }
        }
    }

    fun disconnect() {
        TvReceiverState.forceDisconnectCurrentClient()
        TvReceiverState.emitReceivingProgress(null)
    }

    private val _isDownloadingUrl = MutableStateFlow(false)
    val isDownloadingUrl: StateFlow<Boolean> = _isDownloadingUrl.asStateFlow()

    fun downloadFromUrl(url: String) {
        if (_isDownloadingUrl.value) return
        viewModelScope.launch {
            _isDownloadingUrl.value = true
            _installResult.value = null
            TvReceiverState.emitReceivingProgress(
                ReceivingProgress(bytesReceived = 0L, totalBytes = 1L)
            )
            val result = withContext(Dispatchers.IO) {
                networkDownloader.download(url) { progress ->
                    val total = progress.totalBytes.takeIf { it > 0 } ?: 0L
                    TvReceiverState.emitReceivingProgress(
                        ReceivingProgress(
                            bytesReceived = progress.bytesDownloaded,
                            totalBytes = total,
                            speedBytesPerSec = progress.speedBytesPerSec,
                            etaSeconds = progress.etaSeconds,
                        )
                    )
                }
            }
            TvReceiverState.emitReceivingProgress(null)
            _isDownloadingUrl.value = false

            when (result) {
                is app.pwhs.core.network.DownloadResult.Success -> {
                    val meta = metadataReader.readMetadata(
                        Uri.fromFile(result.file),
                        result.fileName.isBundleName()
                    )
                    val received = ReceivedApk(
                        path = result.file.absolutePath,
                        fileName = result.fileName,
                        sizeBytes = result.totalBytes,
                        metadata = meta
                    )
                    _pendingApk.value = received
                }
                is app.pwhs.core.network.DownloadResult.Error -> {
                    _installResult.value = InstallOutcome.Failure("Download", result.message)
                }
                app.pwhs.core.network.DownloadResult.Cancelled -> {
                    // Cancelled
                }
            }
        }
    }

    /** True once a scan has been kicked off, so tab revisits don't redundantly re-scan. */
    private var hasScannedOnce = false

    /** Scan only if we never have — used on screen entry; the Rescan button calls [scanLocalApks]. */
    fun scanLocalApksIfNeeded() {
        if (hasScannedOnce) return
        scanLocalApks()
    }

    fun scanLocalApks() {
        if (_isScanning.value) return
        hasScannedOnce = true
        viewModelScope.launch {
            _isScanning.value = true
            val files = withContext(Dispatchers.IO) { DownloadsApkScanner.scan(context) }
            _downloads.value = files
            
            // Optionally load metadata for local files lazily or all at once if small
            // For now, let's load them all to show icons in the list
            val enriched = files.map { file ->
                val meta = metadataReader.readMetadata(Uri.parse(file.uri), file.isBundle)
                file.copy(metadata = meta)
            }
            _downloads.value = enriched
            _isScanning.value = false
        }
    }

    fun install(uri: Uri, isBundle: Boolean, label: String, sizeBytes: Long) {
        if (_installingLabel.value != null) return
        lastInstall = InstallRequest(uri, isBundle, label, sizeBytes)
        viewModelScope.launch {
            _installResult.value = null
            _installingLabel.value = label
            _installProgress.value = if (sizeBytes > 0) 0f else null
            val prefs = context.dataStore.data.first()
            val backend = TvInstallBackend.select(
                shizukuEnabled = prefs[TvShizuku.enabledKey] ?: false,
                rootEnabled = prefs[SharedPrefsKeys.ROOT_SILENT_INSTALL] ?: true,
                shizukuReady = { TvShizuku.status(context) == TvShizuku.Status.Ready },
                rootReady = { RootShell.isAvailable() },
            )
            val useShizuku = backend == TvInstallBackend.Shizuku
            val useRoot = backend == TvInstallBackend.Root
            val startTime = System.currentTimeMillis()
            val ext = uri.lastPathSegment?.substringAfterLast('.', "") ?: "apk"
            val installMode = when {
                useShizuku -> TelemetryEvents.MODE_SHIZUKU
                useRoot -> TelemetryEvents.MODE_ROOT
                else -> TelemetryEvents.MODE_SESSION_INSTALLER
            }
            AnalyticsHelper.logInstallStarted(
                fileType = ext,
                installMode = installMode,
                isSplit = isBundle,
                fileSizeBytes = sizeBytes
            )
            val result = withContext(Dispatchers.IO) {
                if (useShizuku) {
                    shizukuInstaller.install(uri, isBundle) { _installProgress.value = it }
                } else if (useRoot) {
                    rootInstaller.install(uri, isBundle) { f -> _installProgress.value = f }
                } else {
                    installer.install(uri, isBundle, totalBytes = sizeBytes) { written, total ->
                        if (total > 0) _installProgress.value = (written.toFloat() / total).coerceIn(0f, 1f)
                    }
                }
            }
            val durationMs = System.currentTimeMillis() - startTime
            val status = if (result is ApkInstaller.Result.Success) TelemetryEvents.RESULT_SUCCESS else TelemetryEvents.RESULT_FAILURE
            val err = (result as? ApkInstaller.Result.Failure)?.message
            AnalyticsHelper.logInstallResult(
                fileType = ext,
                status = status,
                errorCode = err,
                installMode = installMode,
                durationMs = durationMs
            )
            _installingLabel.value = null
            _installProgress.value = null
            _installResult.value = when (result) {
                is ApkInstaller.Result.Success -> {
                    _pendingApk.value = null // received APK is installed — clear the hero so the QR returns
                    val deleteAfterInstall = prefs[SharedPrefsKeys.DELETE_APK_AFTER_INSTALL] ?: false
                    if (deleteAfterInstall) {
                        withContext(Dispatchers.IO) {
                            SourceFileDeleter.deleteSourceFile(context, uri)
                        }
                        _downloads.value = _downloads.value.filterNot { it.uri == uri.toString() }
                    }
                    val meta = withContext(Dispatchers.IO) {
                        metadataReader.readMetadata(uri, isBundle)
                    }
                    val pkgName = meta?.packageName
                    InstallOutcome.Success(label, silent = useRoot || useShizuku, packageName = pkgName)
                }
                is ApkInstaller.Result.Failure -> InstallOutcome.Failure(label, result.message)
            }
        }
    }

    fun retryInstall() {
        lastInstall?.let { install(it.uri, it.isBundle, it.label, it.sizeBytes) }
    }

    fun clearInstallResult() {
        _installResult.value = null
    }

    fun dismissPending() {
        _pendingApk.value = null
        _installResult.value = null
    }

    fun deleteLocalApk(apk: ApkFile) {
        viewModelScope.launch {
            val label = apk.metadata?.appName ?: apk.displayName
            val success = withContext(Dispatchers.IO) {
                app.pwhs.core.util.SourceFileDeleter.deleteSourceFile(context, Uri.parse(apk.uri))
            }
            if (success) {
                _downloads.value = _downloads.value.filterNot { it.uri == apk.uri }
                _deleteOutcome.value = DeleteOutcome.Success(label)
            } else {
                _deleteOutcome.value = DeleteOutcome.Failure(label)
            }
        }
    }

    fun clearDeleteOutcome() {
        _deleteOutcome.value = null
    }

    fun refreshCloudPairStatus() {
        viewModelScope.launch {
            val linked = cloudGateway.isVaultLinked()
            val email = if (linked) cloudGateway.getBoundEmail() else ""
            val isPro = if (linked) {
                runCatching { context.dataStore.data.first()[SharedPrefsKeys.IS_PRO_USER] == true }
                    .getOrDefault(false)
            } else {
                false
            }
            _cloudPairState.value = _cloudPairState.value.copy(
                isLinked = linked,
                boundEmail = email,
                isProDevice = isPro,
            )
        }
    }

    fun resolveQuickDropPin(pinCode: String) {
        val clean = pinCode.filter { it.isDigit() }
        if (clean.length != 6 || _quickDropState.value.isResolving) return
        viewModelScope.launch {
            _quickDropState.value = TvQuickDropState(isResolving = true)
            cloudGateway.resolveDrop(clean)
                .onSuccess { resolved ->
                    _quickDropState.value = TvQuickDropState(resolved = resolved)
                }
                .onFailure { err ->
                    _quickDropState.value = TvQuickDropState(error = err.message ?: "PIN not found or expired")
                }
        }
    }

    fun resetQuickDropState() {
        _quickDropState.value = TvQuickDropState()
    }

    fun downloadQuickDrop(onComplete: () -> Unit) {
        val resolved = _quickDropState.value.resolved ?: return
        if (_quickDropState.value.isDownloading) return
        viewModelScope.launch {
            _quickDropState.value = _quickDropState.value.copy(isDownloading = true, downloadProgressPct = 0, error = null)
            _installResult.value = null
            val result = withContext(Dispatchers.IO) {
                networkDownloader.download(resolved.downloadUrl) { progress ->
                    val pct = progress.progress?.let { (it * 100f).toInt() } ?: 0
                    _quickDropState.value = _quickDropState.value.copy(downloadProgressPct = pct.coerceIn(0, 100))
                }
            }
            when (result) {
                is app.pwhs.core.network.DownloadResult.Success -> {
                    runCatching { cloudGateway.ackDrop(resolved.dropId) }
                    val meta = metadataReader.readMetadata(
                        Uri.fromFile(result.file),
                        result.fileName.isBundleName(),
                    )
                    _pendingApk.value = ReceivedApk(
                        path = result.file.absolutePath,
                        fileName = resolved.fileName.ifBlank { result.fileName },
                        sizeBytes = result.totalBytes,
                        metadata = meta,
                    )
                    _quickDropState.value = TvQuickDropState()
                    onComplete()
                }
                is app.pwhs.core.network.DownloadResult.Error -> {
                    _quickDropState.value = _quickDropState.value.copy(
                        isDownloading = false,
                        error = result.message,
                    )
                }
                app.pwhs.core.network.DownloadResult.Cancelled -> {
                    _quickDropState.value = _quickDropState.value.copy(isDownloading = false)
                }
            }
        }
    }

    fun requestCloudEmailOtp(email: String) {
        val trimmed = email.trim()
        if (!trimmed.contains("@") || _cloudPairState.value.isClaiming) return
        viewModelScope.launch {
            _cloudPairState.value = _cloudPairState.value.copy(isClaiming = true, error = null, statusMessage = null)
            cloudGateway.requestEmailOtp(trimmed)
                .onSuccess { resp ->
                    _cloudPairState.value = _cloudPairState.value.copy(
                        isClaiming = false,
                        challengeId = resp.challengeId,
                        maskedEmail = resp.maskedEmail.ifBlank { trimmed },
                        statusMessage = context.getString(R.string.tv_cloud_email_otp_sent, resp.maskedEmail.ifBlank { trimmed }),
                    )
                }
                .onFailure { err ->
                    _cloudPairState.value = _cloudPairState.value.copy(isClaiming = false, error = err.message ?: "Failed to send code")
                }
        }
    }

    fun verifyCloudEmailOtp(email: String, otp: String) {
        val cid = _cloudPairState.value.challengeId ?: return
        val digits = otp.filter { it.isDigit() }
        if (digits.length != 6 || _cloudPairState.value.isClaiming) return
        viewModelScope.launch {
            _cloudPairState.value = _cloudPairState.value.copy(isClaiming = true, error = null, statusMessage = null)
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64)
            cloudGateway.verifyEmailOtp(email.trim(), digits, cid, deviceName)
                .onSuccess { status ->
                    _cloudPairState.value = TvCloudPairState(
                        isLinked = true,
                        boundEmail = status.boundEmail,
                        isProDevice = status.isProDevice,
                        accountHasPro = status.accountHasPro,
                        proDeviceLimitReached = status.proDeviceLimitReached,
                        activeProDevices = status.activeProDevices,
                        maxProDevices = status.maxProDevices,
                        statusMessage = context.getString(R.string.tv_cloud_pair_success),
                    )
                }
                .onFailure { err ->
                    _cloudPairState.value = _cloudPairState.value.copy(isClaiming = false, error = err.message ?: "Invalid or expired code")
                }
        }
    }

    fun claimCloudPairingCode(code: String) {
        val clean = code.filter { it.isLetterOrDigit() }.uppercase()
        if (clean.length < 6 || _cloudPairState.value.isClaiming) return
        viewModelScope.launch {
            _cloudPairState.value = _cloudPairState.value.copy(isClaiming = true, error = null, statusMessage = null)
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64)
            cloudGateway.claimPairing(clean, deviceName)
                .onSuccess { status ->
                    _cloudPairState.value = TvCloudPairState(
                        isLinked = true,
                        boundEmail = status.boundEmail,
                        isProDevice = status.isProDevice,
                        accountHasPro = status.accountHasPro,
                        proDeviceLimitReached = status.proDeviceLimitReached,
                        activeProDevices = status.activeProDevices,
                        maxProDevices = status.maxProDevices,
                        statusMessage = context.getString(R.string.tv_cloud_pair_success),
                    )
                }
                .onFailure { err ->
                    _cloudPairState.value = _cloudPairState.value.copy(
                        isClaiming = false,
                        error = err.message ?: "Failed to claim pairing code",
                    )
                }
        }
    }

    fun unlinkCloudVault() {
        viewModelScope.launch {
            cloudGateway.clearSyncToken()
            _cloudPairState.value = TvCloudPairState(
                isLinked = false,
                statusMessage = context.getString(R.string.tv_cloud_pair_unlinked),
            )
        }
    }

    fun clearCloudPairFeedback() {
        _cloudPairState.value = _cloudPairState.value.copy(statusMessage = null, error = null)
    }

    private fun String.isBundleName(): Boolean =
        substringAfterLast('.', "").lowercase() in setOf("apks", "xapk", "apkm", "apk+", "zip")
}
