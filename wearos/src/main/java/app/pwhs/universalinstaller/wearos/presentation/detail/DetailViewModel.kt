package app.pwhs.universalinstaller.wearos.presentation.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.install.ApkInstaller
import app.pwhs.core.install.RootInstaller
import app.pwhs.core.util.RootShell
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.data.WearApkRepository
import app.pwhs.universalinstaller.wearos.data.WearSettings
import app.pwhs.universalinstaller.wearos.domain.ApkCompatibilityCheck
import app.pwhs.universalinstaller.wearos.install.WearShizuku
import app.pwhs.universalinstaller.wearos.install.WearShizukuInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class DetailViewModel(
    private val apkId: String,
    private val repository: WearApkRepository,
    private val installer: ApkInstaller,
    private val compatibility: ApkCompatibilityCheck,
    private val settings: WearSettings,
    application: Application,
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val shizukuInstaller by lazy { WearShizukuInstaller(appContext) }
    private val rootInstaller by lazy { RootInstaller(appContext) }

    // Observed rather than read once: opening this screen from a notification can beat the
    // repository's disk scan.
    val apkInfo: StateFlow<WearApkInfo?> = repository.apks
        .map { list -> list.find { it.id == apkId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.getById(apkId))

    private val _installState = MutableStateFlow<InstallState>(InstallState.Idle)
    val installState: StateFlow<InstallState> = _installState.asStateFlow()

    private suspend fun resolvePrivilegedMode(): String? {
        if (settings.useShizuku.first() && WearShizuku.status(appContext) == WearShizuku.Status.Ready) {
            return "shizuku"
        }
        if (settings.useRoot.first() && RootShell.isAvailable()) {
            return "root"
        }
        return null
    }

    fun install() {
        val info = apkInfo.value ?: return

        viewModelScope.launch {
            val privilegedMode = resolvePrivilegedMode()
            if (privilegedMode == null && !appContext.packageManager.canRequestPackageInstalls()) {
                _installState.value = InstallState.NeedsUnknownSources
                return@launch
            }

            val incompatibility = compatibility.check(info)
            if (incompatibility != null) {
                _installState.value = InstallState.Incompatible(incompatibility)
                return@launch
            }

            installAnyway()
        }
    }

    fun installAnyway() {
        val info = apkInfo.value ?: return
        val apkFile = File(info.cachedFilePath)
        if (!apkFile.exists()) {
            _installState.value = InstallState.Failed("Package file not found")
            return
        }

        val ext = if (info.isBundle) "apks" else "apk"
        val startTime = System.currentTimeMillis()

        viewModelScope.launch {
            val privilegedMode = resolvePrivilegedMode()
            val installMode = privilegedMode ?: "session_installer"
            app.pwhs.core.telemetry.AnalyticsHelper.logInstallStarted(
                fileType = ext,
                installMode = installMode,
                isSplit = info.isBundle,
                fileSizeBytes = info.sizeBytes,
            )

            _installState.value = InstallState.Installing(null)
            val fileUri = android.net.Uri.fromFile(apkFile)
            val result = when (privilegedMode) {
                "shizuku" -> shizukuInstaller.install(
                    uri = fileUri,
                    isBundle = info.isBundle,
                    onProgress = { pct -> _installState.value = InstallState.Installing(pct) },
                )
                "root" -> rootInstaller.install(
                    uri = fileUri,
                    isBundle = info.isBundle,
                    onProgress = { pct -> _installState.value = InstallState.Installing(pct) },
                )
                else -> installer.install(
                    uri = fileUri,
                    isBundle = info.isBundle,
                    totalBytes = info.sizeBytes,
                    onProgress = { written, total ->
                        if (total > 0) {
                            _installState.value = InstallState.Installing(written.toFloat() / total)
                        }
                    },
                )
            }
            val durationMs = System.currentTimeMillis() - startTime
            val status = if (result is ApkInstaller.Result.Success) {
                app.pwhs.core.telemetry.TelemetryEvents.RESULT_SUCCESS
            } else {
                app.pwhs.core.telemetry.TelemetryEvents.RESULT_FAILURE
            }
            val failureMessage = (result as? ApkInstaller.Result.Failure)?.message
            val errorCode = failureMessage?.let { msg ->
                val match = Regex("""\b(INSTALL_(?:PARSE_)?FAILED_[A-Z0-9_]+)\b""").find(msg)
                match?.groupValues?.get(1) ?: "INSTALL_FAILED_UNKNOWN"
            }
            val errorType = if (errorCode != null) {
                when {
                    "SIGNATURE" in errorCode || "UPDATE_INCOMPATIBLE" in errorCode -> "signature_mismatch"
                    "DOWNGRADE" in errorCode -> "version_downgrade"
                    "STORAGE" in errorCode -> "insufficient_storage"
                    "PARSE" in errorCode || "INVALID_APK" in errorCode -> "corrupted_package"
                    "ABI" in errorCode || "SDK" in errorCode -> "incompatible_device"
                    "RESTRICTED" in errorCode -> "permission_denied"
                    else -> "os_blocked"
                }
            } else null

            app.pwhs.core.telemetry.AnalyticsHelper.logInstallResult(
                fileType = ext,
                status = status,
                errorCode = errorCode,
                errorType = errorType,
                errorReason = errorCode,
                installMode = installMode,
                durationMs = durationMs
            )

            when (result) {
                is ApkInstaller.Result.Success -> {
                    _installState.value = InstallState.Success
                    if (!settings.keepAfterInstall.first()) repository.deleteById(apkId)
                }
                // The cached file stays put so the user can retry.
                is ApkInstaller.Result.Failure ->
                    _installState.value = InstallState.Failed(result.message)
            }
        }
    }

    fun delete() {
        viewModelScope.launch { repository.deleteById(apkId) }
    }

    fun resetInstallState() {
        _installState.value = InstallState.Idle
    }
}
