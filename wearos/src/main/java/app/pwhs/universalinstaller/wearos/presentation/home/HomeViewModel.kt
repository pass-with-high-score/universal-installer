package app.pwhs.universalinstaller.wearos.presentation.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.network.DownloadResult
import app.pwhs.core.network.NetworkApkDownloader
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.core.util.StorageStats
import app.pwhs.core.util.StorageUtil
import app.pwhs.core.util.TransferFormatter
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.data.WearApkRepository
import app.pwhs.universalinstaller.wearos.data.WearReceiveProgress
import app.pwhs.universalinstaller.wearos.data.WearReceiveState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(
    private val context: Context,
    private val repository: WearApkRepository,
) : ViewModel() {

    private val quickDropGateway = WearQuickDropGateway(context.applicationContext)
    private val downloader = NetworkApkDownloader(context.applicationContext)

    val apks: StateFlow<List<WearApkInfo>> = repository.apks
    val isLoading: StateFlow<Boolean> = repository.isLoading
    val receiveState: StateFlow<WearReceiveState> = WearReceiveProgress.state

    private val _storage = MutableStateFlow(StorageStats(0L, 0L, 0L, 0f))
    val storage: StateFlow<StorageStats> = _storage.asStateFlow()

    private val _queueBytes = MutableStateFlow(0L)
    val queueBytes: StateFlow<Long> = _queueBytes.asStateFlow()

    private val _quickDropState = MutableStateFlow(WearQuickDropState())
    val quickDropState: StateFlow<WearQuickDropState> = _quickDropState.asStateFlow()

    private val _urlDownloadState = MutableStateFlow(WearUrlDownloadState())
    val urlDownloadState: StateFlow<WearUrlDownloadState> = _urlDownloadState.asStateFlow()

    private var quickDropDownloadJob: Job? = null
    private var urlDownloadJob: Job? = null

    init {
        viewModelScope.launch {
            repository.refresh()
            refreshStorage()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            repository.deleteById(id)
            refreshStorage()
        }
    }

    fun resolveQuickDrop(pin: String) {
        val clean = pin.filter { it.isDigit() }
        if (clean.length != 6 || _quickDropState.value.isResolving) return
        viewModelScope.launch {
            _quickDropState.value = WearQuickDropState(isResolving = true)
            quickDropGateway.resolveDrop(clean)
                .onSuccess { resolved ->
                    _quickDropState.value = WearQuickDropState(resolved = resolved)
                }
                .onFailure { err ->
                    _quickDropState.value = WearQuickDropState(error = formatQuickDropError(err))
                }
        }
    }

    fun downloadQuickDrop() {
        val resolved = _quickDropState.value.resolved ?: return
        if (_quickDropState.value.isDownloading) return
        quickDropDownloadJob?.cancel()
        quickDropDownloadJob = viewModelScope.launch {
            if (resolved.fileSize > 0 && !StorageUtil.hasSufficientStorage(resolved.fileSize)) {
                _quickDropState.value = _quickDropState.value.copy(error = "Not enough free space on watch")
                return@launch
            }
            _quickDropState.value = _quickDropState.value.copy(
                isDownloading = true,
                downloadProgressPct = 0,
                error = null,
            )
            val result = withContext(Dispatchers.IO) {
                downloader.download(resolved.downloadUrl) { progress ->
                    val pct = progress.progress?.let { (it * 100f).toInt() } ?: 0
                    _quickDropState.value = _quickDropState.value.copy(downloadProgressPct = pct.coerceIn(0, 100))
                }
            }
            when (result) {
                is DownloadResult.Success -> {
                    val staged = withContext(Dispatchers.IO) {
                        val target = repository.createTempApkFile(resolved.fileName.ifBlank { result.fileName })
                        result.file.inputStream().use { input ->
                            target.outputStream().use { out -> input.copyTo(out) }
                        }
                        result.file.delete()
                        target
                    }
                    val apkInfo = repository.addApk(staged)
                    if (apkInfo == null) {
                        staged.delete()
                        _quickDropState.value = _quickDropState.value.copy(
                            isDownloading = false,
                            error = "Could not parse downloaded package",
                        )
                        return@launch
                    }
                    runCatching { quickDropGateway.ackDrop(resolved.dropId) }
                    refreshStorage()
                    _quickDropState.value = WearQuickDropState(completedApkId = apkInfo.id)
                }
                is DownloadResult.Error -> {
                    _quickDropState.value = _quickDropState.value.copy(
                        isDownloading = false,
                        error = result.message,
                    )
                }
                DownloadResult.Cancelled -> {
                    _quickDropState.value = _quickDropState.value.copy(isDownloading = false)
                }
            }
        }
    }

    fun cancelQuickDropDownload() {
        quickDropDownloadJob?.cancel()
        quickDropDownloadJob = null
        _quickDropState.value = _quickDropState.value.copy(isDownloading = false, downloadProgressPct = 0)
    }

    fun downloadFromUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || _urlDownloadState.value.isDownloading) return
        urlDownloadJob?.cancel()
        urlDownloadJob = viewModelScope.launch {
            _urlDownloadState.value = WearUrlDownloadState(isDownloading = true, progressPct = 0)
            val result = withContext(Dispatchers.IO) {
                downloader.download(trimmed) { progress ->
                    val pct = progress.progress?.let { (it * 100f).toInt() } ?: 0
                    val speed = TransferFormatter.formatSpeed(progress.speedBytesPerSec)
                    _urlDownloadState.value = _urlDownloadState.value.copy(
                        progressPct = pct.coerceIn(0, 100),
                        speedText = speed,
                    )
                }
            }
            when (result) {
                is DownloadResult.Success -> {
                    val staged = withContext(Dispatchers.IO) {
                        val target = repository.createTempApkFile(result.fileName)
                        result.file.inputStream().use { input ->
                            target.outputStream().use { out -> input.copyTo(out) }
                        }
                        result.file.delete()
                        target
                    }
                    val apkInfo = repository.addApk(staged)
                    if (apkInfo == null) {
                        staged.delete()
                        _urlDownloadState.value = WearUrlDownloadState(
                            error = "Could not parse downloaded package",
                        )
                        return@launch
                    }
                    refreshStorage()
                    _urlDownloadState.value = WearUrlDownloadState(completedApkId = apkInfo.id)
                }
                is DownloadResult.Error -> {
                    _urlDownloadState.value = WearUrlDownloadState(error = result.message)
                }
                DownloadResult.Cancelled -> {
                    _urlDownloadState.value = WearUrlDownloadState()
                }
            }
        }
    }

    fun cancelUrlDownload() {
        urlDownloadJob?.cancel()
        urlDownloadJob = null
        _urlDownloadState.value = WearUrlDownloadState()
    }

    fun resetUrlDownload() {
        urlDownloadJob?.cancel()
        urlDownloadJob = null
        _urlDownloadState.value = WearUrlDownloadState()
    }

    fun resetQuickDrop() {
        _quickDropState.value = WearQuickDropState()
    }

    private fun formatQuickDropError(err: Throwable): String {
        val fallbackPinError = context.getString(R.string.wear_quick_drop_error)
        if (err is VirusDetecApiException) {
            val code = (err.errorCode ?: err.message).orEmpty().trim().uppercase()
            return when {
                err.httpCode == 404 || err.httpCode == 410 ||
                    code in setOf(
                        "DROP_NOT_FOUND",
                        "DROP_EXPIRED",
                        "DROP_INVALID_PIN",
                        "INVALID_PIN",
                        "DROP_ALREADY_CLAIMED",
                        "DROP_GONE",
                    ) -> fallbackPinError
                err.httpCode == 429 || code == "RATE_LIMITED" -> "Too many attempts"
                err.message.isNullOrBlank() ||
                    RAW_ERROR_CODE_REGEX.matches(err.message.orEmpty().trim()) ||
                    err.message.orEmpty().startsWith("Request failed with HTTP") -> fallbackPinError
                else -> err.message!!
            }
        }
        val msg = err.message?.trim().orEmpty()
        return when {
            msg.isEmpty() || RAW_ERROR_CODE_REGEX.matches(msg) -> fallbackPinError
            err is java.io.IOException -> context.getString(R.string.receive_failed)
            else -> msg
        }
    }

    private suspend fun refreshStorage() {
        _queueBytes.value = repository.queueBytes()
        _storage.value = StorageUtil.getStorageStats()
    }

    companion object {
        private val RAW_ERROR_CODE_REGEX = Regex("^[A-Z0-9_]+$")
    }
}
