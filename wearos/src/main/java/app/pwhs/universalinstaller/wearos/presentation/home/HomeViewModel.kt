package app.pwhs.universalinstaller.wearos.presentation.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.network.DownloadResult
import app.pwhs.core.network.NetworkApkDownloader
import app.pwhs.core.util.StorageStats
import app.pwhs.core.util.StorageUtil
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.data.WearApkRepository
import app.pwhs.universalinstaller.wearos.data.WearReceiveProgress
import app.pwhs.universalinstaller.wearos.data.WearReceiveState
import kotlinx.coroutines.Dispatchers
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
                    _quickDropState.value = WearQuickDropState(error = err.message ?: "Invalid or expired PIN")
                }
        }
    }

    fun downloadQuickDrop() {
        val resolved = _quickDropState.value.resolved ?: return
        if (_quickDropState.value.isDownloading) return
        viewModelScope.launch {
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

    fun resetQuickDrop() {
        _quickDropState.value = WearQuickDropState()
    }

    private suspend fun refreshStorage() {
        _queueBytes.value = repository.queueBytes()
        _storage.value = StorageUtil.getStorageStats()
    }
}
