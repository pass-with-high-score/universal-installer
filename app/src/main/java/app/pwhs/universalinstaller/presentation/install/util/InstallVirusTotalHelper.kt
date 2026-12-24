package app.pwhs.universalinstaller.presentation.install.util

import android.content.Context
import android.net.Uri
import app.pwhs.core.domain.scanner.DefaultSecurityPreferencesDataSource
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanError
import app.pwhs.core.domain.scanner.ScanOptions
import app.pwhs.core.domain.scanner.ScanStep
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.impl.VirusTotalScanner
import app.pwhs.core.domain.scanner.toVtResult
import app.pwhs.core.network.VirusDetecService
import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

object InstallVirusTotalHelper {

    private val md5BySha256 = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun cachedMd5(sha256: String): String =
        if (sha256.isBlank()) "" else md5BySha256[sha256.trim().lowercase()].orEmpty()

    fun cacheMd5(sha256: String, md5: String) {
        val cleanSha = sha256.trim().lowercase()
        val cleanMd5 = md5.trim().lowercase()
        if (cleanSha.length == 64 && cleanMd5.length == 32) {
            md5BySha256[cleanSha] = cleanMd5
        }
    }

    suspend fun isDisabled(context: Context, orchestrator: SecurityScannerOrchestrator? = null): Boolean {
        return try {
            orchestrator?.isScanningDisabled(context)
                ?: DefaultSecurityPreferencesDataSource().isScanningDisabled(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
    }

    suspend fun computeHashes(context: Context, uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val shaDigest = java.security.MessageDigest.getInstance("SHA-256")
                val md5Digest = java.security.MessageDigest.getInstance("MD5")
                val buffer = ByteArray(64 * 1024)
                var read = input.read(buffer)
                while (read >= 0) {
                    ensureActive()
                    shaDigest.update(buffer, 0, read)
                    md5Digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
                val sha256 = shaDigest.digest().joinToString("") { "%02x".format(it) }
                val md5 = md5Digest.digest().joinToString("") { "%02x".format(it) }
                if (sha256.isNotBlank() && md5.isNotBlank()) {
                    md5BySha256[sha256] = md5
                }
                sha256 to md5
            } ?: ("" to "")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "" to ""
        }
    }

    suspend fun computeSha256(context: Context, uri: Uri): String = computeHashes(context, uri).first

    suspend fun launchHashLookupOnly(
        context: Context,
        originalUri: Uri,
        scannerOrchestrator: SecurityScannerOrchestrator,
        apkInfo: ApkInfo? = null,
        onHashingStart: () -> Unit = {},
        onAutoLookupStart: () -> Unit = {},
    ): Pair<String, VtResult?> = withContext(Dispatchers.IO) {
        if (isDisabled(context, scannerOrchestrator)) return@withContext "" to null
        return@withContext try {
            onHashingStart()
            val (sha256, md5) = computeHashes(context, originalUri)
            if (sha256.isBlank()) {
                "" to VtResult(status = VtStatus.ERROR, errorMessage = "Could not hash file")
            } else {
                onAutoLookupStart()
                val installerPkg = TrustDoctorServiceProvider.resolveInstallerPackage(
                    context = context,
                    packageName = apkInfo?.packageName.orEmpty(),
                )
                val metadata = ScanApkMetadata(
                    sha256 = sha256,
                    md5 = md5,
                    packageName = apkInfo?.packageName.orEmpty(),
                    appName = apkInfo?.appName.orEmpty(),
                    versionName = apkInfo?.versionName.orEmpty(),
                    versionCode = apkInfo?.versionCode ?: 0L,
                    minSdk = apkInfo?.minSdkVersion ?: 0,
                    targetSdk = apkInfo?.targetSdkVersion ?: 0,
                    certSha256 = apkInfo?.certSha256.orEmpty(),
                    fileSizeBytes = apkInfo?.fileSizeBytes ?: 0L,
                    permissions = apkInfo?.permissions.orEmpty(),
                    installerPackage = installerPkg,
                )
                val lookupResult = scannerOrchestrator.lookupHash(context, sha256, metadata)
                if (lookupResult.isSuccess) {
                    val scanResult = lookupResult.getOrThrow()
                    if (scanResult != null) {
                        sha256 to scanResult.toVtResult()
                    } else {
                        sha256 to VtResult(status = VtStatus.NOT_FOUND)
                    }
                } else {
                    val err = lookupResult.exceptionOrNull()
                    Timber.w(err, "SecurityScanner lookup failed")
                    val scanError = when (err) {
                        is VirusDetecScanner.ScanErrorException -> err.error
                        is VirusTotalScanner.ScanErrorException -> err.error
                        is SecurityScannerOrchestrator.NoConfiguredScannerException -> err.error
                        else -> null
                    }
                    val errorResult = scanError?.toVtResult(sha256)
                        ?: VtResult(
                            status = VtStatus.ERROR,
                            errorMessage = err?.message.orEmpty(),
                        )
                    sha256 to errorResult
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "SecurityScanner lookup error")
            "" to VtResult(status = VtStatus.ERROR, errorMessage = e.message.orEmpty())
        }
    }

    suspend fun launchHashLookupOnly(
        context: Context,
        originalUri: Uri,
        virusDetecService: VirusDetecService,
        apkInfo: ApkInfo? = null,
        onAutoLookupStart: () -> Unit = {},
    ): Pair<String, VtResult?> = launchHashLookupOnly(
        context = context,
        originalUri = originalUri,
        scannerOrchestrator = SecurityScannerOrchestrator(
            mapOf(ScannerProviderId.VIRUSDETEC to VirusDetecScanner(virusDetecService))
        ),
        apkInfo = apkInfo,
        onAutoLookupStart = onAutoLookupStart,
    )

    suspend fun scanVirusTotal(
        context: Context,
        uri: Uri,
        fileName: String,
        current: ApkInfo,
        scannerOrchestrator: SecurityScannerOrchestrator,
        virusTotalNotifier: VirusTotalNotifier,
        onUpdateSha256: (String) -> Unit,
        onProgress: (VtResult) -> Unit,
    ) {
        if (isDisabled(context, scannerOrchestrator)) return
        val sizeBytes = current.fileSizeBytes
        if (sizeBytes > 650L * 1024 * 1024) {
            onProgress(
                VtResult(
                    status = VtStatus.TOO_LARGE,
                    errorMessage = "${sizeBytes / (1024 * 1024)} MB",
                )
            )
            return
        }

        val scanNotifId = runCatching { virusTotalNotifier.notifyHashing(fileName) }.getOrDefault(0)
        var scanFinished = false

        try {
            onProgress(
                VtResult(
                    status = VtStatus.SCANNING,
                    scanPhase = if (current.sha256.isBlank()) VtScanPhase.HASHING else VtScanPhase.LOOKUP_CACHE,
                )
            )

            val (sha256, md5) = if (current.sha256.isBlank()) {
                computeHashes(context, uri)
            } else {
                current.sha256 to md5BySha256[current.sha256].orEmpty()
            }
            if (sha256.isBlank()) {
                scanFinished = true
                finishScanWithError(context, virusTotalNotifier, scanNotifId, fileName, "Could not hash file", sha256, onProgress)
                return
            }
            onUpdateSha256(sha256)

            val installerPkg = TrustDoctorServiceProvider.resolveInstallerPackage(
                context = context,
                packageName = current.packageName,
            )
            val metadata = ScanApkMetadata(
                sha256 = sha256,
                md5 = md5,
                packageName = current.packageName,
                appName = current.appName,
                versionName = current.versionName,
                versionCode = current.versionCode,
                minSdk = current.minSdkVersion,
                targetSdk = current.targetSdkVersion,
                certSha256 = current.certSha256,
                fileSizeBytes = current.fileSizeBytes,
                permissions = current.permissions,
                installerPackage = installerPkg,
            )
            val preferredLanguage = try {
                context.resources.configuration.locales[0]?.language ?: "vi"
            } catch (_: Exception) {
                "vi"
            }
            val options = ScanOptions(
                forceRecheck = false,
                allowUpload = true,
                preferredLanguage = preferredLanguage,
                enableFallback = true,
                runOfflineChecks = false,
            )

            scannerOrchestrator.scan(context, uri, fileName, metadata, options).collect { step ->
                val vtResult = step.toVtResult(sha256)
                when (step) {
                    is ScanStep.Hashing,
                    is ScanStep.LookupCache -> {
                        onProgress(vtResult)
                    }
                    is ScanStep.Uploading -> {
                        onProgress(vtResult)
                        runCatching { virusTotalNotifier.notifyUploading(scanNotifId, fileName, step.progressPercent) }
                    }
                    is ScanStep.Queued -> {
                        onProgress(vtResult)
                        runCatching { virusTotalNotifier.notifyQueued(scanNotifId, fileName) }
                    }
                    is ScanStep.Analyzing -> {
                        onProgress(vtResult)
                        runCatching { virusTotalNotifier.notifyAnalyzing(scanNotifId, fileName) }
                    }
                    is ScanStep.FallbackTriggered -> {
                        onProgress(vtResult)
                        runCatching { virusTotalNotifier.notifyAnalyzing(scanNotifId, fileName) }
                    }
                    is ScanStep.Completed -> {
                        scanFinished = true
                        finishScan(context, virusTotalNotifier, scanNotifId, fileName, vtResult, sha256, onProgress)
                    }
                    is ScanStep.Failed -> {
                        scanFinished = true
                        finishScan(context, virusTotalNotifier, scanNotifId, fileName, vtResult, sha256, onProgress)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Security scan error")
            scanFinished = true
            finishScanWithError(context, virusTotalNotifier, scanNotifId, fileName, e.message.orEmpty(), current.sha256, onProgress)
        } finally {
            if (!scanFinished) {
                runCatching { virusTotalNotifier.cancel(scanNotifId) }
            }
        }
    }

    suspend fun scanVirusTotal(
        context: Context,
        uri: Uri,
        fileName: String,
        current: ApkInfo,
        virusDetecService: VirusDetecService,
        virusTotalNotifier: VirusTotalNotifier,
        onUpdateSha256: (String) -> Unit,
        onProgress: (VtResult) -> Unit,
    ) = scanVirusTotal(
        context = context,
        uri = uri,
        fileName = fileName,
        current = current,
        scannerOrchestrator = SecurityScannerOrchestrator(
            mapOf(ScannerProviderId.VIRUSDETEC to VirusDetecScanner(virusDetecService))
        ),
        virusTotalNotifier = virusTotalNotifier,
        onUpdateSha256 = onUpdateSha256,
        onProgress = onProgress,
    )

    private fun finishScan(
        context: Context,
        notifier: VirusTotalNotifier,
        scanNotifId: Int,
        fileName: String,
        result: VtResult,
        sha256: String,
        onProgress: (VtResult) -> Unit,
    ) {
        onProgress(result)
        val (title, text) = runCatching { resultNotifCopy(context, result) }.getOrDefault("" to "")
        runCatching { notifier.notifyResult(scanNotifId, fileName, title, text, sha256) }
    }

    private fun finishScanWithError(
        context: Context,
        notifier: VirusTotalNotifier,
        scanNotifId: Int,
        fileName: String,
        message: String,
        sha256: String,
        onProgress: (VtResult) -> Unit,
    ) {
        finishScan(
            context,
            notifier,
            scanNotifId,
            fileName,
            VtResult(status = VtStatus.ERROR, errorMessage = message),
            sha256,
            onProgress,
        )
    }

    fun resultNotifCopy(context: Context, result: VtResult): Pair<String, String> {
        return when (result.status) {
            VtStatus.CLEAN -> context.getString(R.string.vt_notif_result_clean) to
                    context.getString(R.string.apk_info_vt_clean)
            VtStatus.MALICIOUS -> context.getString(R.string.vt_notif_result_malicious) to
                    context.getString(R.string.apk_info_vt_malicious, result.malicious)
            VtStatus.SUSPICIOUS -> context.getString(R.string.vt_notif_result_suspicious) to
                    context.getString(R.string.apk_info_vt_suspicious, result.suspicious)
            VtStatus.NOT_FOUND -> context.getString(R.string.vt_notif_result_done) to
                    context.getString(R.string.apk_info_vt_not_found)
            VtStatus.RATE_LIMITED,
            VtStatus.NO_API_KEY,
            VtStatus.INVALID_API_KEY,
            VtStatus.TOO_LARGE,
            VtStatus.ERROR -> context.getString(R.string.vt_notif_result_error) to when {
                result.errorMessage == VirusDetecService.NETWORK_ERROR_TAG ->
                    context.getString(R.string.apk_info_vt_network_error)
                else -> result.errorMessage.ifBlank { "" }
            }
            else -> context.getString(R.string.vt_notif_result_done) to ""
        }
    }
}
