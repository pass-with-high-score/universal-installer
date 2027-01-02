package app.pwhs.tv.presentation.install

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.data.ApkMetadataReader
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanOptions
import app.pwhs.core.domain.scanner.ScanStep
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.OfflineStaticScanner
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.impl.VirusTotalScanner
import app.pwhs.core.domain.scanner.toVtResult
import app.pwhs.core.install.ApkInstaller
import app.pwhs.core.install.RootInstaller
import app.pwhs.core.network.DownloadResult
import app.pwhs.core.network.NetworkApkDownloader
import app.pwhs.core.network.SegmentedDownloadEngine
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.core.util.RootShell
import app.pwhs.core.util.SourceFileDeleter
import app.pwhs.tv.BuildConfig
import app.pwhs.tv.install.ShizukuInstaller
import app.pwhs.tv.install.TvInstallBackend
import app.pwhs.tv.install.TvShizuku
import app.pwhs.tv.presentation.receive.ExternalApkIntake
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class TvDialogInstallViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context = application.applicationContext
    private val metadataReader = ApkMetadataReader(context)
    private val installer = ApkInstaller(context)
    private val rootInstaller = RootInstaller(context)
    private val shizukuInstaller = ShizukuInstaller(context)
    private val scannerOrchestrator = SecurityScannerOrchestrator(
        scanners = mapOf(
            ScannerProviderId.VIRUSDETEC to VirusDetecScanner(),
            ScannerProviderId.VIRUSTOTAL to VirusTotalScanner(),
            ScannerProviderId.OFFLINE_STATIC to OfflineStaticScanner(),
        )
    )

    private val _state = MutableStateFlow<TvInstallState>(TvInstallState.Loading)
    val state: StateFlow<TvInstallState> = _state.asStateFlow()

    private var initialUri: Uri? = null
    private var vtJob: Job? = null
    private var currentMd5: String = ""

    override fun onCleared() {
        super.onCleared()
    }

    fun loadApk(uri: Uri) {
        initialUri = uri
        viewModelScope.launch {
            _state.value = TvInstallState.Loading
            val staged = stageApk(uri)
            if (staged == null) {
                _state.value = TvInstallState.ParseError("Could not read APK file.")
                return@launch
            }

            val (stagedUri, sizeBytes, fileName) = staged
            var isBundle = fileName.isBundleName()
            var meta = metadataReader.readMetadata(stagedUri, isBundle)
            if (meta == null && !isBundle) {
                val stagedFile = stagedUri.path?.let(::File)
                if (stagedFile != null && ExternalApkIntake.containsNestedApkEntries(stagedFile)) {
                    isBundle = true
                    meta = metadataReader.readMetadata(stagedUri, isBundle = true)
                }
            }

            if (meta == null) {
                _state.value = TvInstallState.ParseError("Could not parse APK metadata.")
                return@launch
            }

            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(meta.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(meta.packageName, 0)
                }
            }.getOrNull()

            val installedVersion = pkgInfo?.versionName
            val installedVersionCode = pkgInfo?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
                else @Suppress("DEPRECATION") it.versionCode.toLong()
            }

            _state.value = TvInstallState.Ready(
                uri = stagedUri,
                metadata = meta,
                isBundle = isBundle,
                sizeBytes = sizeBytes,
                installedVersion = installedVersion,
                installedVersionCode = installedVersionCode,
                showPermissions = false
            )
            startVirusTotalScan(stagedUri, meta.appName, sizeBytes)
        }
    }

    private fun startVirusTotalScan(uri: Uri, appName: String, sizeBytes: Long) {
        vtJob?.cancel()
        currentMd5 = ""
        vtJob = viewModelScope.launch {
            if (scannerOrchestrator.isScanningDisabled(context)) return@launch

            val (sha256, md5) = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val shaDigest = java.security.MessageDigest.getInstance("SHA-256")
                        val md5Digest = java.security.MessageDigest.getInstance("MD5")
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            shaDigest.update(buffer, 0, read)
                            md5Digest.update(buffer, 0, read)
                        }
                        val computedSha = shaDigest.digest().joinToString("") { "%02x".format(it) }
                        val computedMd5 = md5Digest.digest().joinToString("") { "%02x".format(it) }
                        computedSha to computedMd5
                    } ?: ("" to "")
                } catch (e: Exception) {
                    "" to ""
                }
            }
            currentMd5 = md5

            val current = _state.value as? TvInstallState.Ready ?: return@launch
            if (sha256.isBlank()) {
                _state.value = current.copy(
                    vtResult = VtResult(status = VtStatus.ERROR, errorMessage = "Could not hash file")
                )
                return@launch
            }

            _state.value = current.copy(
                sha256 = sha256,
                md5 = md5,
                vtResult = VtResult(status = VtStatus.SCANNING)
            )

            val meta = current.metadata
            val scanMeta = ScanApkMetadata(
                sha256 = sha256,
                md5 = md5,
                packageName = meta.packageName,
                appName = appName,
                versionName = meta.versionName,
                versionCode = meta.versionCode,
                minSdk = meta.minSdk,
                targetSdk = meta.targetSdk,
                fileSizeBytes = sizeBytes,
                permissions = meta.permissions,
            )

            val lookupRes = scannerOrchestrator.lookupHash(context, sha256, scanMeta)
            val result = lookupRes.getOrNull()?.toVtResult()
                ?: VtResult(status = VtStatus.NOT_FOUND, analysisId = sha256)
            val updatedReady = _state.value as? TvInstallState.Ready ?: return@launch
            _state.value = updatedReady.copy(vtResult = result)
        }
    }

    fun uploadAndScanVirusTotal() {
        val current = _state.value as? TvInstallState.Ready ?: return
        val sha256 = current.sha256
        val uri = current.uri
        val sizeBytes = current.sizeBytes
        val meta = current.metadata

        vtJob?.cancel()
        vtJob = viewModelScope.launch {
            _state.value = current.copy(
                isUploadingVt = true,
                vtUploadProgress = 0,
                vtResult = VtResult(status = VtStatus.UPLOADING, uploadProgress = 0)
            )

            val scanMeta = ScanApkMetadata(
                sha256 = sha256,
                md5 = currentMd5,
                packageName = meta.packageName,
                appName = meta.appName,
                versionName = meta.versionName,
                versionCode = meta.versionCode,
                minSdk = meta.minSdk,
                targetSdk = meta.targetSdk,
                fileSizeBytes = sizeBytes,
                permissions = meta.permissions,
            )
            val options = ScanOptions(
                allowUpload = true,
                enableFallback = true,
            )
            val fileName = meta.appName.ifBlank { "package.apk" }

            scannerOrchestrator.scan(context, uri, fileName, scanMeta, options).collect { step ->
                val ready = _state.value as? TvInstallState.Ready ?: return@collect
                val vtRes = step.toVtResult(sha256)
                when (step) {
                    is ScanStep.Uploading -> {
                        _state.value = ready.copy(
                            isUploadingVt = true,
                            vtUploadProgress = step.progressPercent,
                            vtResult = vtRes
                        )
                    }
                    is ScanStep.Completed,
                    is ScanStep.Failed -> {
                        _state.value = ready.copy(
                            isUploadingVt = false,
                            vtResult = vtRes
                        )
                    }
                    else -> {
                        _state.value = ready.copy(vtResult = vtRes)
                    }
                }
            }
        }
    }

    fun retryVirusTotal() {
        val current = _state.value as? TvInstallState.Ready ?: return
        startVirusTotalScan(current.uri, current.metadata.appName, current.sizeBytes)
    }

    fun togglePermissions() {
        val current = _state.value as? TvInstallState.Ready ?: return
        _state.value = current.copy(showPermissions = !current.showPermissions)
    }

    fun install() {
        val current = _state.value as? TvInstallState.Ready ?: return
        val uri = current.uri
        val meta = current.metadata
        val isBundle = current.isBundle
        val sizeBytes = current.sizeBytes

        _state.value = TvInstallState.Installing(meta.appName, if (sizeBytes > 0) 0f else null)

        viewModelScope.launch {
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
                    shizukuInstaller.install(uri, isBundle) { progress ->
                        _state.value = TvInstallState.Installing(meta.appName, progress)
                    }
                } else if (useRoot) {
                    rootInstaller.install(uri, isBundle) { progress ->
                        _state.value = TvInstallState.Installing(meta.appName, progress)
                    }
                } else {
                    installer.install(uri, isBundle, totalBytes = sizeBytes) { written, total ->
                        val progress = if (total > 0) (written.toFloat() / total).coerceIn(0f, 1f) else null
                        _state.value = TvInstallState.Installing(meta.appName, progress)
                    }
                }
            }

            val durationMs = System.currentTimeMillis() - startTime
            val status = if (result is ApkInstaller.Result.Success) {
                TelemetryEvents.RESULT_SUCCESS
            } else {
                TelemetryEvents.RESULT_FAILURE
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

            AnalyticsHelper.logInstallResult(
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
                    val deleteAfterInstall = prefs[SharedPrefsKeys.DELETE_APK_AFTER_INSTALL] ?: false
                    if (deleteAfterInstall) {
                        withContext(Dispatchers.IO) {
                            SourceFileDeleter.deleteSourceFile(context, uri)
                        }
                    }
                    _state.value = TvInstallState.Success(meta.appName, meta.packageName)
                }
                is ApkInstaller.Result.Failure -> {
                    _state.value = TvInstallState.Failure(meta.appName, result.message)
                }
            }
        }
    }

    fun retry() {
        initialUri?.let { loadApk(it) }
    }

    private suspend fun stageApk(uri: Uri): Triple<Uri, Long, String>? = withContext(Dispatchers.IO) {
        if (uri.scheme == "http" || uri.scheme == "https") {
            val downloader = NetworkApkDownloader(context)
            val maxConnections = if (ExternalApkIntake.isLocalProxyHost(uri.host)) {
                1
            } else {
                SegmentedDownloadEngine.DEFAULT_MAX_CONNECTIONS
            }
            return@withContext when (val result = downloader.download(uri.toString(), maxConnections = maxConnections)) {
                is DownloadResult.Success -> Triple(Uri.fromFile(result.file), result.totalBytes, result.fileName)
                else -> null
            }
        }
        val fileName = getDisplayName(uri)
        if (uri.scheme == "file") {
            val existing = uri.path?.let(::File)
            if (existing != null && existing.canRead()) {
                return@withContext Triple(uri, existing.length(), fileName)
            }
        }

        val dir = File(context.cacheDir, "incoming").apply { mkdirs() }
        val target = File(dir, fileName)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            Triple(Uri.fromFile(target), target.length(), fileName)
        } catch (e: Exception) {
            null
        }
    }

    private fun getDisplayName(uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "package.apk"
        val fromProvider = runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return fromProvider ?: uri.lastPathSegment ?: "package.apk"
    }

    private fun String.isBundleName(): Boolean =
        substringAfterLast('.', "").lowercase() in setOf("apks", "xapk", "apkm", "apk+", "zip")
}
