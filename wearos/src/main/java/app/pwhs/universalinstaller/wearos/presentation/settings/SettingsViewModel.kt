package app.pwhs.universalinstaller.wearos.presentation.settings

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.util.RootShell
import app.pwhs.core.util.StorageUtil
import app.pwhs.universalinstaller.wearos.data.WearApkRepository
import app.pwhs.universalinstaller.wearos.data.WearInstallFlags
import app.pwhs.universalinstaller.wearos.data.WearSettings
import app.pwhs.universalinstaller.wearos.install.WearShizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import app.pwhs.universalinstaller.wearos.presentation.theme.WearAccent
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val repository: WearApkRepository,
    private val settings: WearSettings,
    application: Application,
) : AndroidViewModel(application) {

    val keepAfterInstall: StateFlow<Boolean> =
        settings.keepAfterInstall.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val securityScanEnabled: StateFlow<Boolean> =
        settings.securityScanEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val useShizuku: StateFlow<Boolean> =
        settings.useShizuku.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val useRoot: StateFlow<Boolean> =
        settings.useRoot.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val installFlags: StateFlow<WearInstallFlags> =
        settings.installFlags.stateIn(viewModelScope, SharingStarted.Eagerly, WearInstallFlags())

    val accent: StateFlow<WearAccent> = settings.accentId
        .map { WearAccent.fromId(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, WearAccent.Default)

    val languageTag: StateFlow<String> =
        settings.languageTag.stateIn(viewModelScope, SharingStarted.Eagerly, AppLocale.SYSTEM)

    private val _queueBytes = MutableStateFlow(0L)
    val queueBytes: StateFlow<Long> = _queueBytes.asStateFlow()

    private val _freeBytes = MutableStateFlow(0L)
    val freeBytes: StateFlow<Long> = _freeBytes.asStateFlow()

    private val _shizukuStatus = MutableStateFlow(WearShizuku.Status.Missing)
    val shizukuStatus: StateFlow<WearShizuku.Status> = _shizukuStatus.asStateFlow()

    private val _rootAvailable = MutableStateFlow(false)
    val rootAvailable: StateFlow<Boolean> = _rootAvailable.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _queueBytes.value = repository.queueBytes()
            _freeBytes.value = StorageUtil.getStorageStats().freeBytes
            val appCtx = getApplication<Application>().applicationContext
            _shizukuStatus.value = WearShizuku.status(appCtx)
            _rootAvailable.value = withContext(Dispatchers.IO) { RootShell.isAvailable() }
        }
    }

    fun refreshShizukuStatus() {
        val appCtx = getApplication<Application>().applicationContext
        _shizukuStatus.value = WearShizuku.status(appCtx)
    }

    fun setUseShizuku(enabled: Boolean) {
        viewModelScope.launch {
            val appCtx = getApplication<Application>().applicationContext
            if (!enabled) {
                settings.setUseShizuku(false)
                return@launch
            }
            val status = WearShizuku.status(appCtx)
            _shizukuStatus.value = status
            when (status) {
                WearShizuku.Status.Ready -> {
                    settings.setUseShizuku(true)
                    settings.setUseRoot(false)
                }
                WearShizuku.Status.PermissionRequired -> {
                    WearShizuku.requestPermission()
                }
                else -> Unit
            }
        }
    }

    fun onShizukuPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            refreshShizukuStatus()
            if (granted) {
                settings.setUseShizuku(true)
                settings.setUseRoot(false)
            }
        }
    }

    fun setUseRoot(enabled: Boolean) {
        viewModelScope.launch {
            settings.setUseRoot(enabled)
            if (enabled) settings.setUseShizuku(false)
        }
    }

    fun selectPackageInstaller() {
        viewModelScope.launch {
            settings.setUseShizuku(false)
            settings.setUseRoot(false)
        }
    }

    fun updateInstallFlags(transform: (WearInstallFlags) -> WearInstallFlags) {
        viewModelScope.launch { settings.updateInstallFlags(transform) }
    }

    fun setAccent(accent: WearAccent) {
        viewModelScope.launch { settings.setAccent(accent.id) }
    }

    /** The locale is applied in attachBaseContext, so the activity has to come back to see it. */
    fun setLanguage(tag: String, onApplied: () -> Unit) {
        viewModelScope.launch {
            settings.setLanguage(tag)
            onApplied()
        }
    }

    fun setKeepAfterInstall(keep: Boolean) {
        viewModelScope.launch { settings.setKeepAfterInstall(keep) }
    }

    fun setSecurityScanEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setSecurityScanEnabled(enabled) }
    }

    fun clearQueue() {
        viewModelScope.launch {
            repository.clearAll()
            refresh()
        }
    }

    /** The watch hides this behind Settings, so offer it before an install fails rather than after. */
    fun openInstallPermission() {
        val app = getApplication<Application>()
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${app.packageName}".toUri(),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent) }
    }
}
