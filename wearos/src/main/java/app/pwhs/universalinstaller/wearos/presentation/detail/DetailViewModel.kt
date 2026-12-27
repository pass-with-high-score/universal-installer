package app.pwhs.universalinstaller.wearos.presentation.detail

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanOptions
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.OfflineStaticScanner
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.toVtResult
import app.pwhs.core.install.ApkInstaller
import app.pwhs.core.install.RootInstaller
import app.pwhs.core.network.VirusDetecService
import app.pwhs.core.util.RootShell
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.data.WearApkRepository
import app.pwhs.universalinstaller.wearos.data.WearSettings
import app.pwhs.universalinstaller.wearos.domain.ApkCompatibilityCheck
import app.pwhs.universalinstaller.wearos.install.WearShizuku
import app.pwhs.universalinstaller.wearos.install.WearShizukuInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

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
    private val virusDetecService by lazy { VirusDetecService() }
    private val scannerOrchestrator by lazy {
        SecurityScannerOrchestrator(
            mapOf(
                ScannerProviderId.VIRUSDETEC to VirusDetecScanner(virusDetecService),
                ScannerProviderId.OFFLINE_STATIC to OfflineStaticScanner(),
            )
        )
    }

    // Observed rather than read once: opening this screen from a notification can beat the
    // repository's disk scan.
    val apkInfo: StateFlow<WearApkInfo?> = repository.apks
        .map { list -> list.find { it.id == apkId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.getById(apkId))

    private val _installState = MutableStateFlow<InstallState>(InstallState.Idle)
    val installState: StateFlow<InstallState> = _installState.asStateFlow()

    private val _securityScanResult = MutableStateFlow<VtResult?>(null)
    val securityScanResult: StateFlow<VtResult?> = _securityScanResult.asStateFlow()

    private var scanJob: Job? = null
    private var autoScanStarted = false
    private var cachedMetadata: ScanApkMetadata? = null

    init {
        viewModelScope.launch {
            val info = apkInfo.filterNotNull().first()
            if (!autoScanStarted && settings.securityScanEnabled.first()) {
                autoScanStarted = true
                runHashLookup(info)
            }
        }
    }

    fun retryScan() {
        val info = apkInfo.value ?: return
        autoScanStarted = true
        runHashLookup(info)
    }

    fun uploadAndScan() {
        val info = apkInfo.value ?: return
        val apkFile = File(info.cachedFilePath)
        if (!apkFile.exists()) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val metadata = cachedMetadata ?: buildScanMetadata(info, apkFile).also {
                cachedMetadata = it
            }
            if (metadata == null) {
                _securityScanResult.value = VtResult(status = VtStatus.ERROR)
                return@launch
            }
            val options = ScanOptions(
                allowUpload = true,
                enableFallback = true,
                runOfflineChecks = true,
                preferredLanguage = Locale.getDefault().language.ifBlank { "en" },
            )
            try {
                scannerOrchestrator.scan(
                    context = appContext,
                    uri = Uri.fromFile(apkFile),
                    fileName = info.fileName,
                    metadata = metadata,
                    options = options,
                ).collect { step ->
                    _securityScanResult.value = step.toVtResult(metadata.sha256)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _securityScanResult.value = VtResult(
                    status = VtStatus.ERROR,
                    errorMessage = e.message.orEmpty(),
                    analysisId = metadata.sha256,
                )
            }
        }
    }

    private fun runHashLookup(info: WearApkInfo) {
        val apkFile = File(info.cachedFilePath)
        if (!apkFile.exists()) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _securityScanResult.value = VtResult(
                status = VtStatus.SCANNING,
                scanPhase = VtScanPhase.HASHING,
            )
            val metadata = cachedMetadata ?: buildScanMetadata(info, apkFile).also {
                cachedMetadata = it
            }
            if (metadata == null) {
                _securityScanResult.value = VtResult(status = VtStatus.ERROR)
                return@launch
            }
            _securityScanResult.value = VtResult(
                status = VtStatus.SCANNING,
                scanPhase = VtScanPhase.LOOKUP_CACHE,
                analysisId = metadata.sha256,
            )
            val lookupResult = scannerOrchestrator.lookupHash(
                context = appContext,
                sha256 = metadata.sha256,
                metadata = metadata,
            )
            lookupResult.fold(
                onSuccess = { scanResult ->
                    _securityScanResult.value = scanResult?.toVtResult()
                        ?: VtResult(
                            status = VtStatus.NOT_FOUND,
                            analysisId = metadata.sha256,
                        )
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _securityScanResult.value = if (error is VirusDetecScanner.ScanErrorException) {
                        error.error.toVtResult(metadata.sha256)
                    } else {
                        VtResult(
                            status = VtStatus.ERROR,
                            errorMessage = error.message.orEmpty(),
                            analysisId = metadata.sha256,
                        )
                    }
                },
            )
        }
    }

    private suspend fun buildScanMetadata(
        info: WearApkInfo,
        apkFile: File,
    ): ScanApkMetadata? = withContext(Dispatchers.IO) {
        try {
            val hashes = apkFile.inputStream().use { virusDetecService.computeHashes(it) }
            val certSha256 = if (!info.isBundle) extractCertSha256(apkFile) else ""
            ScanApkMetadata(
                sha256 = hashes.sha256,
                md5 = hashes.md5,
                packageName = info.packageName,
                appName = info.appName,
                versionName = info.versionName,
                versionCode = info.versionCode,
                minSdk = info.minSdk,
                targetSdk = info.targetSdk,
                certSha256 = certSha256,
                fileSizeBytes = apkFile.length().takeIf { it > 0L } ?: info.sizeBytes,
                permissions = info.permissions,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256(apkFile: File): String = runCatching {
        val pm = appContext.packageManager
        val archive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val signer = archive?.signingInfo?.apkContentsSigners?.firstOrNull()
            ?: archive?.signingInfo?.signingCertificateHistory?.firstOrNull()
            ?: return@runCatching ""
        MessageDigest.getInstance("SHA-256")
            .digest(signer.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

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
