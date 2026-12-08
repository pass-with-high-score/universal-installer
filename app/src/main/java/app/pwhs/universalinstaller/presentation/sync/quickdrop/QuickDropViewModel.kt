package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.app.Application
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.ProEntitlement
import app.pwhs.core.data.ApkMetadataReader
import app.pwhs.core.install.ZipPackageInspector
import app.pwhs.core.install.isBundleFileName
import app.pwhs.core.network.DownloadResult
import app.pwhs.core.network.NetworkApkDownloader
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import timber.log.Timber
import java.io.File
import java.security.MessageDigest

class QuickDropViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val gateway = QuickDropGateway(appContext)
    private val metadataReader = ApkMetadataReader(appContext)
    private val downloader = NetworkApkDownloader(appContext)
    private val billingManager: BillingManager? =
        runCatching { GlobalContext.get().get<BillingManager>() }.getOrNull()

    private val validExtensions = setOf("apk", "apks", "xapk", "apkm", "zip", "apk+")

    private val _uiState = MutableStateFlow(QuickDropUiState())
    val uiState: StateFlow<QuickDropUiState> = _uiState.asStateFlow()

    private var countdownJob: Job? = null
    private var uploadJob: Job? = null

    init {
        viewModelScope.launch {
            refreshTier()
            billingManager?.proEntitlement?.collect {
                refreshTier()
            }
        }
    }

    private suspend fun refreshTier() {
        val entitlement = billingManager?.proEntitlement?.value ?: ProEntitlement.Free
        val hasSyncToken = gateway.hasLinkedSyncToken()
        val tier = when {
            entitlement is ProEntitlement.Purchased || hasSyncToken -> QuickDropTier.PRO
            entitlement is ProEntitlement.Trial -> QuickDropTier.TRIAL
            else -> QuickDropTier.FREE
        }
        _uiState.update { it.copy(tier = tier) }
    }

    fun sendPackageUri(uri: Uri) {
        if (_uiState.value.isPreparingSend || _uiState.value.isUploading) return
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            refreshTier()
            val tier = _uiState.value.tier
            _uiState.update {
                it.copy(
                    isPreparingSend = true,
                    isUploading = false,
                    uploadProgressPct = 0,
                    sendError = null,
                    showSendProUpsell = false,
                )
            }

            val meta = withContext(Dispatchers.IO) { queryUriMeta(uri) }
            val displayName = meta.first
            val reportedSize = meta.second
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in validExtensions && !displayName.endsWith(".apk+", true)) {
                _uiState.update {
                    it.copy(
                        isPreparingSend = false,
                        sendError = "Unsupported file format. Select an APK, APKS, XAPK, or APKM package.",
                    )
                }
                return@launch
            }
            if (reportedSize > 0L && reportedSize > tier.maxBytes) {
                emitSizeLimitError(reportedSize, tier)
                return@launch
            }

            val stageDir = File(appContext.cacheDir, "quick_drop_send").apply { mkdirs() }
            val tempFile = File(stageDir, "${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
            try {
                val (actualSize, sha256) = withContext(Dispatchers.IO) {
                    if (ext == "zip" && !ZipPackageInspector.isZipPackage(appContext, uri)) {
                        throw IllegalArgumentException("Selected ZIP does not contain an installable APK package.")
                    }
                    copyAndHashUri(uri, tempFile, tier.maxBytes)
                }
                if (actualSize > tier.maxBytes) {
                    emitSizeLimitError(actualSize, tier)
                    return@launch
                }

                val pkgMeta = withContext(Dispatchers.IO) {
                    metadataReader.readMetadata(Uri.fromFile(tempFile), displayName.isBundleFileName())
                }
                val senderLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(48)

                _uiState.update { it.copy(isPreparingSend = false, isUploading = true, uploadProgressPct = 0) }

                val result = gateway.uploadPackage(
                    payload = QuickDropUploadPayload(
                        file = tempFile,
                        fileName = displayName,
                        sha256 = sha256,
                        packageName = pkgMeta?.packageName.orEmpty(),
                        appName = pkgMeta?.appName ?: displayName,
                        versionName = pkgMeta?.versionName.orEmpty(),
                        senderLabel = senderLabel,
                    ),
                    onProgress = { pct ->
                        _uiState.update { it.copy(uploadProgressPct = pct.coerceIn(0, 100)) }
                    },
                )

                result.onSuccess { created ->
                    val expiresSec = created.expiresInSeconds.coerceAtLeast(60)
                    val active = ActiveDropUi(
                        dropId = created.dropId,
                        pinCode = created.pinCode,
                        fileName = displayName,
                        appName = pkgMeta?.appName ?: displayName,
                        fileSize = actualSize,
                        expiresAtEpochMs = System.currentTimeMillis() + expiresSec * 1000L,
                        remainingSeconds = expiresSec,
                    )
                    _uiState.update {
                        it.copy(
                            isUploading = false,
                            uploadProgressPct = 100,
                            activeDrop = active,
                            sendError = null,
                            showSendProUpsell = false,
                        )
                    }
                    startCountdown(active.expiresAtEpochMs)
                }.onFailure { err ->
                    handleSendApiError(err, tier)
                }
            } catch (e: SizeExceededException) {
                emitSizeLimitError(e.sizeBytes, tier)
            } catch (e: Exception) {
                Timber.w(e, "QuickDrop send failed")
                _uiState.update {
                    it.copy(
                        isPreparingSend = false,
                        isUploading = false,
                        sendError = e.message ?: "Quick Drop upload failed",
                    )
                }
            } finally {
                tempFile.delete()
            }
        }
    }

    fun cancelActiveDrop() {
        val active = _uiState.value.activeDrop ?: return
        if (_uiState.value.isCancellingDrop) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCancellingDrop = true, sendError = null) }
            gateway.deleteDrop(active.dropId)
                .onSuccess {
                    countdownJob?.cancel()
                    _uiState.update {
                        it.copy(
                            isCancellingDrop = false,
                            activeDrop = null,
                            toastMessage = appContext.getString(R.string.quick_drop_deleted_toast),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isCancellingDrop = false,
                            sendError = err.message ?: "Failed to cancel drop",
                        )
                    }
                }
        }
    }

    fun onPinInputChanged(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(6)
        _uiState.update {
            it.copy(
                pinInput = digits,
                receiveError = null,
                resolvedDrop = if (digits != it.resolvedDrop?.pinCode) null else it.resolvedDrop,
            )
        }
    }

    fun resolvePin() {
        val pin = _uiState.value.pinInput
        if (pin.length != 6 || _uiState.value.isResolving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isResolving = true, receiveError = null, resolvedDrop = null) }
            gateway.resolvePin(pin)
                .onSuccess { resolved ->
                    _uiState.update { it.copy(isResolving = false, resolvedDrop = resolved) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isResolving = false,
                            receiveError = err.message ?: "PIN not found or expired",
                        )
                    }
                }
        }
    }

    fun downloadResolvedDrop() {
        val resolved = _uiState.value.resolvedDrop ?: return
        if (_uiState.value.isDownloading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloading = true, downloadProgressPct = 0, receiveError = null) }
            val result = withContext(Dispatchers.IO) {
                downloader.download(resolved.downloadUrl) { progress ->
                    val pct = progress.progress?.let { (it * 100f).toInt() } ?: 0
                    _uiState.update { it.copy(downloadProgressPct = pct.coerceIn(0, 100)) }
                }
            }
            when (result) {
                is DownloadResult.Success -> {
                    runCatching { gateway.ackDrop(resolved.dropId) }
                    _uiState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgressPct = 100,
                            downloadedFile = result.file,
                        )
                    }
                }
                is DownloadResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isDownloading = false,
                            receiveError = result.message,
                        )
                    }
                }
                DownloadResult.Cancelled -> {
                    _uiState.update { it.copy(isDownloading = false) }
                }
            }
        }
    }

    fun clearResolvedDrop() {
        _uiState.update {
            it.copy(
                pinInput = "",
                resolvedDrop = null,
                receiveError = null,
                downloadProgressPct = 0,
            )
        }
    }

    fun consumeDownloadedFile() {
        _uiState.update { it.copy(downloadedFile = null) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun startCountdown(expiresAtMs: Long) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val remaining = ((expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                _uiState.update { state ->
                    val current = state.activeDrop ?: return@update state
                    state.copy(activeDrop = current.copy(remainingSeconds = remaining))
                }
                if (remaining <= 0) break
                delay(1000L)
            }
        }
    }

    private fun emitSizeLimitError(sizeBytes: Long, tier: QuickDropTier) {
        val formatted = Formatter.formatFileSize(appContext, sizeBytes)
        val canBuyPro = billingManager?.isBillingAvailable?.value == true
        val (msg, upsell) = when (tier) {
            QuickDropTier.FREE -> if (canBuyPro) {
                appContext.getString(R.string.quick_drop_err_size_exceeded_free, formatted) to true
            } else {
                appContext.getString(R.string.quick_drop_err_size_exceeded_opensource, formatted) to false
            }
            QuickDropTier.TRIAL -> appContext.getString(R.string.quick_drop_err_size_exceeded_trial, formatted) to canBuyPro
            QuickDropTier.PRO -> appContext.getString(R.string.quick_drop_err_size_exceeded_pro, formatted) to false
        }
        _uiState.update {
            it.copy(
                isPreparingSend = false,
                isUploading = false,
                sendError = msg,
                showSendProUpsell = upsell,
            )
        }
    }

    private fun handleSendApiError(err: Throwable, tier: QuickDropTier) {
        val apiErr = err as? VirusDetecApiException
        val canBuyPro = billingManager?.isBillingAvailable?.value == true
        val (msg, upsell) = when (apiErr?.errorCode) {
            "MAX_ACTIVE_DROPS_REACHED" -> appContext.getString(R.string.quick_drop_err_max_active_drops) to false
            "DROP_QUOTA_EXCEEDED" -> if (canBuyPro) {
                appContext.getString(R.string.quick_drop_err_quota_exceeded) to (tier != QuickDropTier.PRO)
            } else {
                appContext.getString(R.string.quick_drop_err_quota_exceeded_opensource) to false
            }
            else -> (err.message ?: "Quick Drop upload failed") to false
        }
        _uiState.update {
            it.copy(
                isPreparingSend = false,
                isUploading = false,
                sendError = msg,
                showSendProUpsell = upsell,
            )
        }
    }

    private fun queryUriMeta(uri: Uri): Pair<String, Long> {
        var name = "package_${System.currentTimeMillis()}.apk"
        var size = -1L
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx != -1) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun copyAndHashUri(uri: Uri, target: File, maxBytes: Long): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) throw SizeExceededException(total)
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
            }
        } ?: throw IllegalStateException("Cannot open selected package file")
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return total to hex
    }

    private class SizeExceededException(val sizeBytes: Long) : Exception()
}
