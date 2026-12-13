package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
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
import org.json.JSONObject
import org.koin.core.context.GlobalContext
import timber.log.Timber
import java.io.File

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
            restorePersistedDrops()
            refreshTier()
            refreshQuota()
            billingManager?.proEntitlement?.collect {
                refreshTier()
                refreshQuota()
            }
        }
    }

    private suspend fun restorePersistedDrops() {
        val loaded = QuickDropHistoryStore.load(appContext)
        val latestActive = loaded.firstOrNull { !it.isExpired }?.toActiveDropUi()
        _uiState.update { state ->
            state.copy(
                activeDrop = state.activeDrop ?: latestActive,
                recentDrops = loaded,
            )
        }
        if (loaded.any { !it.isExpired } || latestActive != null) {
            startCountdown()
        }
    }

    private fun refreshTier() {
        val entitlement = billingManager?.proEntitlement?.value ?: ProEntitlement.Free
        val tier = when (entitlement) {
            is ProEntitlement.Purchased -> QuickDropTier.PRO
            is ProEntitlement.Trial -> QuickDropTier.TRIAL
            else -> QuickDropTier.FREE
        }
        _uiState.update { state ->
            val resolvedTier = QuickDropTier.fromServerTier(state.quota?.tier) ?: tier
            val clearUpsell = state.showSendProUpsell && resolvedTier == QuickDropTier.PRO
            state.copy(
                tier = resolvedTier,
                sendError = if (clearUpsell) null else state.sendError,
                showSendProUpsell = if (clearUpsell) false else state.showSendProUpsell,
            )
        }
    }

    fun refreshQuota() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingQuota = true) }
            gateway.getQuota()
                .onSuccess { quota ->
                    _uiState.update { state ->
                        val resolvedTier = QuickDropTier.fromServerTier(quota.tier) ?: state.tier
                        val clearUpsell = state.showSendProUpsell &&
                            (resolvedTier == QuickDropTier.PRO || quota.remainingDrops > 0)
                        state.copy(
                            quota = quota,
                            tier = resolvedTier,
                            isLoadingQuota = false,
                            sendError = if (clearUpsell) null else state.sendError,
                            showSendProUpsell = if (clearUpsell) false else state.showSendProUpsell,
                        )
                    }
                }
                .onFailure { err ->
                    Timber.d(err, "QuickDrop quota fetch skipped/failed")
                    _uiState.update { it.copy(isLoadingQuota = false) }
                }
        }
    }

    fun sendPackageUri(uri: Uri) {
        if (_uiState.value.isPreparingSend || _uiState.value.isUploading) return
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            refreshTier()
            val tier = _uiState.value.tier
            val maxBytes = _uiState.value.effectiveMaxBytes
            _uiState.update {
                it.copy(
                    isPreparingSend = true,
                    isUploading = false,
                    uploadProgressPct = 0,
                    sendError = null,
                    showSendProUpsell = false,
                )
            }

            val meta = withContext(Dispatchers.IO) { QuickDropFileUtils.queryUriMeta(appContext, uri) }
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
            if (reportedSize > 0L && reportedSize > maxBytes) {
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
                    QuickDropFileUtils.copyAndHashUri(appContext, uri, tempFile, maxBytes)
                }
                if (actualSize > maxBytes) {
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
                    val nowMs = System.currentTimeMillis()
                    val expiresSec = created.expiresInSeconds.coerceAtLeast(60)
                    val expiresAtMs = nowMs + expiresSec * 1000L
                    val appName = pkgMeta?.appName ?: displayName
                    val savedIconPath = withContext(Dispatchers.IO) {
                        val bmp = pkgMeta?.icon ?: return@withContext ""
                        runCatching {
                            val dir = File(appContext.filesDir, "quick_drop_icons").apply { mkdirs() }
                            val iconFile = File(dir, "${created.dropId}.png")
                            iconFile.outputStream().use { out ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                            }
                            iconFile.absolutePath
                        }.getOrDefault("")
                    }
                    val historyItem = QuickDropHistoryItem(
                        dropId = created.dropId,
                        pinCode = created.pinCode,
                        fileName = displayName,
                        appName = appName,
                        fileSize = actualSize,
                        createdAtEpochMs = nowMs,
                        expiresAtEpochMs = expiresAtMs,
                        remainingSeconds = expiresSec,
                        packageName = pkgMeta?.packageName.orEmpty(),
                        iconPath = savedIconPath,
                    )
                    val updatedHistory = QuickDropHistoryStore.record(appContext, historyItem, nowMs)
                    val active = historyItem.toActiveDropUi()
                    _uiState.update { state ->
                        val updatedQuota = created.quota ?: state.quota
                        state.copy(
                            isUploading = false,
                            uploadProgressPct = 100,
                            activeDrop = active,
                            recentDrops = updatedHistory,
                            quota = updatedQuota,
                            tier = QuickDropTier.fromServerTier(updatedQuota?.tier) ?: state.tier,
                            sendError = null,
                            showSendProUpsell = false,
                        )
                    }
                    startCountdown()
                }.onFailure { err ->
                    handleSendApiError(err, tier)
                }
            } catch (e: QuickDropSizeExceededException) {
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

    fun cancelOngoingUpload() {
        uploadJob?.cancel()
        uploadJob = null
        _uiState.update {
            it.copy(
                isPreparingSend = false,
                isUploading = false,
                uploadProgressPct = 0,
            )
        }
    }

    fun cancelActiveDrop() {
        val active = _uiState.value.activeDrop ?: return
        if (_uiState.value.isCancellingDrop) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCancellingDrop = true, sendError = null) }
            gateway.deleteDrop(active.dropId)
                .onSuccess {
                    val updatedHistory = QuickDropHistoryStore.remove(appContext, active.dropId)
                    val nextActive = updatedHistory.firstOrNull { !it.isExpired }?.toActiveDropUi()
                    _uiState.update {
                        it.copy(
                            isCancellingDrop = false,
                            activeDrop = nextActive,
                            recentDrops = updatedHistory,
                            toastMessage = appContext.getString(R.string.quick_drop_deleted_toast),
                        )
                    }
                    refreshQuota()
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

    fun deleteHistoryDrop(item: QuickDropHistoryItem) {
        if (item.dropId in _uiState.value.deletingDropIds) return
        viewModelScope.launch {
            if (item.isExpired) {
                val updated = QuickDropHistoryStore.remove(appContext, item.dropId)
                _uiState.update { state ->
                    state.copy(
                        recentDrops = updated,
                        activeDrop = state.activeDrop?.takeUnless { it.dropId == item.dropId },
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(deletingDropIds = it.deletingDropIds + item.dropId, sendError = null) }
            val result = gateway.deleteDrop(item.dropId)
            val isNotFound = (result.exceptionOrNull() as? VirusDetecApiException)?.httpCode == 404
            if (result.isSuccess || isNotFound) {
                val updated = QuickDropHistoryStore.remove(appContext, item.dropId)
                val nextActive = if (_uiState.value.activeDrop?.dropId == item.dropId) {
                    updated.firstOrNull { !it.isExpired }?.toActiveDropUi()
                } else {
                    _uiState.value.activeDrop
                }
                _uiState.update { state ->
                    state.copy(
                        deletingDropIds = state.deletingDropIds - item.dropId,
                        activeDrop = nextActive,
                        recentDrops = updated,
                        toastMessage = appContext.getString(R.string.quick_drop_deleted_toast),
                    )
                }
                refreshQuota()
            } else {
                _uiState.update { state ->
                    state.copy(
                        deletingDropIds = state.deletingDropIds - item.dropId,
                        sendError = result.exceptionOrNull()?.message ?: "Failed to cancel drop",
                    )
                }
            }
        }
    }

    fun clearExpiredHistory() {
        viewModelScope.launch {
            val updated = QuickDropHistoryStore.clearExpired(appContext)
            _uiState.update { it.copy(recentDrops = updated) }
        }
    }

    private fun startCountdown() {
        if (countdownJob?.isActive == true) return
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val nowMs = System.currentTimeMillis()
                var anyActive = false
                _uiState.update { state ->
                    val updatedHistory = state.recentDrops.map { item ->
                        val rem = ((item.expiresAtEpochMs - nowMs) / 1000L).toInt().coerceAtLeast(0)
                        if (rem > 0) anyActive = true
                        item.copy(remainingSeconds = rem)
                    }
                    val updatedActive = state.activeDrop?.let { cur ->
                        val rem = ((cur.expiresAtEpochMs - nowMs) / 1000L).toInt().coerceAtLeast(0)
                        if (rem > 0) {
                            anyActive = true
                            cur.copy(remainingSeconds = rem)
                        } else {
                            updatedHistory.firstOrNull { !it.isExpired && it.dropId != cur.dropId }?.toActiveDropUi()
                        }
                    }
                    state.copy(activeDrop = updatedActive, recentDrops = updatedHistory)
                }
                if (!anyActive) break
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
                pendingProPaywallTrigger = if (upsell) it.pendingProPaywallTrigger + 1 else it.pendingProPaywallTrigger,
            )
        }
    }

    private fun handleSendApiError(err: Throwable, tier: QuickDropTier) {
        val apiErr = err as? VirusDetecApiException
        val details = apiErr?.detailsJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val serverTier = QuickDropTier.fromServerTier(details?.optString("tier")) ?: tier
        val canBuyPro = billingManager?.isBillingAvailable?.value == true
        val (msg, upsell) = when (apiErr?.errorCode) {
            "FILE_TOO_LARGE" -> {
                val maxSizeBytes = details?.optLong("max_size_bytes", 0L)?.takeIf { it > 0L }
                    ?: _uiState.value.effectiveMaxBytes
                val maxFormatted = Formatter.formatFileSize(appContext, maxSizeBytes)
                val showUpsell = canBuyPro && serverTier != QuickDropTier.PRO
                val text = if (showUpsell) {
                    appContext.getString(R.string.quick_drop_err_file_too_large_upsell, maxFormatted)
                } else {
                    appContext.getString(R.string.quick_drop_err_file_too_large, maxFormatted)
                }
                text to showUpsell
            }
            "MAX_ACTIVE_DROPS_REACHED" -> {
                val maxActive = details?.optInt("max_active_drops", 0)?.takeIf { it > 0 }
                    ?: _uiState.value.quota?.maxActiveDrops
                    ?: if (serverTier == QuickDropTier.PRO) 2 else 1
                val showUpsell = canBuyPro && serverTier != QuickDropTier.PRO
                appContext.getString(R.string.quick_drop_err_max_active_drops_count, maxActive) to showUpsell
            }
            "DROP_QUOTA_EXCEEDED" -> {
                val windowSec = details?.optLong("window_seconds", 0L)?.takeIf { it > 0L }
                    ?: _uiState.value.quota?.windowSeconds
                    ?: 0L
                val isWeekly = windowSec >= 7L * 24L * 3600L || (windowSec == 0L && serverTier == QuickDropTier.FREE)
                val showUpsell = canBuyPro && serverTier != QuickDropTier.PRO
                val text = when {
                    isWeekly && showUpsell -> appContext.getString(R.string.quick_drop_err_quota_exceeded_week)
                    isWeekly -> appContext.getString(R.string.quick_drop_err_quota_exceeded_week_opensource)
                    showUpsell -> appContext.getString(R.string.quick_drop_err_quota_exceeded)
                    else -> appContext.getString(R.string.quick_drop_err_quota_exceeded_opensource)
                }
                text to showUpsell
            }
            "DROP_DAILY_BYTES_EXCEEDED" -> {
                val maxDailyBytes = details?.optLong("max_daily_bytes", 0L)?.takeIf { it > 0L }
                    ?: _uiState.value.quota?.maxDailyBytes?.takeIf { it > 0L }
                    ?: (15L * 1024L * 1024L * 1024L)
                val formattedLimit = Formatter.formatFileSize(appContext, maxDailyBytes)
                appContext.getString(R.string.quick_drop_err_daily_bytes_exceeded, formattedLimit) to false
            }
            else -> (err.message ?: "Quick Drop upload failed") to false
        }
        _uiState.update {
            it.copy(
                isPreparingSend = false,
                isUploading = false,
                sendError = msg,
                showSendProUpsell = upsell,
                pendingProPaywallTrigger = if (upsell) it.pendingProPaywallTrigger + 1 else it.pendingProPaywallTrigger,
            )
        }
        if (apiErr?.httpCode == 429 || apiErr?.httpCode == 413) {
            refreshQuota()
        }
    }
}
