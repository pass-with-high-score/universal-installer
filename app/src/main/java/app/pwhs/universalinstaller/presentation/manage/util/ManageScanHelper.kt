package app.pwhs.universalinstaller.presentation.manage.util

import android.content.Context
import android.net.Uri
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanOptions
import app.pwhs.core.domain.scanner.ScanStep
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.toVtResult
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.install.util.InstallVirusTotalHelper
import app.pwhs.universalinstaller.util.SignatureCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.security.MessageDigest

object ManageScanHelper {

    suspend fun scanInstalledApp(
        context: Context,
        app: InstalledApp,
        scannerOrchestrator: SecurityScannerOrchestrator,
        notifier: VirusTotalNotifier,
        onUpdateSha256: (String) -> Unit = {},
        onProgress: (VtResult) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (InstallVirusTotalHelper.isDisabled(context, scannerOrchestrator)) {
            onProgress(VtResult(status = VtStatus.NO_API_KEY, errorMessage = "Scanning disabled"))
            return@withContext
        }

        val scanNotifId: Int = runCatching { notifier.notifyHashing(app.appName) }.getOrDefault(0)
        var scanFinished = false

        try {
            onProgress(VtResult(status = VtStatus.SCANNING))

            val appInfo = context.packageManager.getApplicationInfo(app.packageName, 0)
            val baseApkFile = File(appInfo.sourceDir)
            if (!baseApkFile.exists()) {
                scanFinished = true
                onProgress(VtResult(status = VtStatus.ERROR, errorMessage = "APK file not found"))
                return@withContext
            }

            val shaDigest = MessageDigest.getInstance("SHA-256")
            val md5Digest = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(8192)
            baseApkFile.inputStream().use { input ->
                var bytes = input.read(buffer)
                while (bytes >= 0) {
                    shaDigest.update(buffer, 0, bytes)
                    md5Digest.update(buffer, 0, bytes)
                    bytes = input.read(buffer)
                }
            }
            val sha256 = shaDigest.digest().joinToString("") { "%02x".format(it) }
            val md5 = md5Digest.digest().joinToString("") { "%02x".format(it) }
            InstallVirusTotalHelper.cacheMd5(sha256, md5)
            onUpdateSha256(sha256)

            val pkgInfo = runCatching {
                context.packageManager.getPackageInfo(app.packageName, SignatureCheck.archiveFlag)
            }.getOrNull()
            val certSha256 = SignatureCheck.extractCertSha256(pkgInfo)
            val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: 0L
            } else {
                @Suppress("DEPRECATION")
                pkgInfo?.versionCode?.toLong() ?: 0L
            }
            val installerPkg = TrustDoctorServiceProvider.resolveInstallerPackage(context, app.packageName)

            val metadata = ScanApkMetadata(
                sha256 = sha256,
                md5 = md5,
                packageName = app.packageName,
                appName = app.appName,
                versionName = app.versionName,
                versionCode = versionCode,
                minSdk = appInfo.minSdkVersion,
                targetSdk = appInfo.targetSdkVersion,
                certSha256 = certSha256,
                fileSizeBytes = baseApkFile.length(),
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

            val uri = Uri.fromFile(baseApkFile)

            scannerOrchestrator.scan(context, uri, "${app.appName}.apk", metadata, options).collect { step ->
                val vtResult = step.toVtResult(sha256)
                when (step) {
                    is ScanStep.Hashing,
                    is ScanStep.LookupCache -> {
                        onProgress(vtResult)
                    }
                    is ScanStep.Uploading -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyUploading(scanNotifId, app.appName, step.progressPercent) }
                    }
                    is ScanStep.Queued -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyQueued(scanNotifId, app.appName) }
                    }
                    is ScanStep.Analyzing,
                    is ScanStep.FallbackTriggered -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyAnalyzing(scanNotifId, app.appName) }
                    }
                    is ScanStep.Completed -> {
                        scanFinished = true
                        val (title, text) = runCatching { InstallVirusTotalHelper.resultNotifCopy(context, vtResult) }.getOrDefault("" to "")
                        runCatching { notifier.notifyResult(scanNotifId, app.appName, title, text, sha256) }
                        onProgress(vtResult)
                    }
                    is ScanStep.Failed -> {
                        scanFinished = true
                        val (title, text) = runCatching { InstallVirusTotalHelper.resultNotifCopy(context, vtResult) }.getOrDefault("" to "")
                        runCatching { notifier.notifyResult(scanNotifId, app.appName, title, text, sha256) }
                        onProgress(vtResult)
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Security scan error for ${app.packageName}")
            scanFinished = true
            onProgress(VtResult(status = VtStatus.ERROR, errorMessage = e.message.orEmpty()))
        } finally {
            if (!scanFinished) {
                runCatching { notifier.cancel(scanNotifId) }
            }
        }
    }

    suspend fun scanApkOverview(
        context: Context,
        baseApkPath: String,
        packageName: String,
        appName: String,
        versionName: String,
        versionCode: Long,
        minSdk: Int,
        targetSdk: Int,
        precomputedSha256: String,
        precomputedMd5: String = "",
        certSha256: String,
        installerPackage: String?,
        scannerOrchestrator: SecurityScannerOrchestrator,
        notifier: VirusTotalNotifier,
        onUpdateSha256: (String) -> Unit = {},
        onProgress: (VtResult) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (InstallVirusTotalHelper.isDisabled(context, scannerOrchestrator)) {
            onProgress(VtResult(status = VtStatus.NO_API_KEY, errorMessage = "Scanning disabled"))
            return@withContext
        }

        val scanNotifId: Int = runCatching { notifier.notifyHashing(appName) }.getOrDefault(0)
        var scanFinished = false
        try {
            onProgress(VtResult(status = VtStatus.SCANNING))
            val baseApkFile = File(baseApkPath)
            if (!baseApkFile.exists()) {
                scanFinished = true
                onProgress(VtResult(status = VtStatus.ERROR, errorMessage = "APK file not found"))
                return@withContext
            }

            val (sha256, md5) = if (precomputedSha256.length == 64 && precomputedMd5.length == 32) {
                precomputedSha256 to precomputedMd5
            } else {
                val shaDigest = MessageDigest.getInstance("SHA-256")
                val md5Digest = MessageDigest.getInstance("MD5")
                val buffer = ByteArray(8192)
                baseApkFile.inputStream().use { input ->
                    var bytes = input.read(buffer)
                    while (bytes >= 0) {
                        shaDigest.update(buffer, 0, bytes)
                        md5Digest.update(buffer, 0, bytes)
                        bytes = input.read(buffer)
                    }
                }
                val computedSha = shaDigest.digest().joinToString("") { "%02x".format(it) }
                val computedMd5 = md5Digest.digest().joinToString("") { "%02x".format(it) }
                (precomputedSha256.takeIf { it.length == 64 } ?: computedSha) to computedMd5
            }
            InstallVirusTotalHelper.cacheMd5(sha256, md5)
            onUpdateSha256(sha256)

            val metadata = ScanApkMetadata(
                sha256 = sha256,
                md5 = md5,
                packageName = packageName,
                appName = appName,
                versionName = versionName,
                versionCode = versionCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                certSha256 = certSha256,
                fileSizeBytes = baseApkFile.length(),
                installerPackage = installerPackage.orEmpty(),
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

            scannerOrchestrator.scan(context, Uri.fromFile(baseApkFile), "$appName.apk", metadata, options).collect { step ->
                val vtResult = step.toVtResult(sha256)
                when (step) {
                    is ScanStep.Hashing, is ScanStep.LookupCache -> onProgress(vtResult)
                    is ScanStep.Uploading -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyUploading(scanNotifId, appName, step.progressPercent) }
                    }
                    is ScanStep.Queued -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyQueued(scanNotifId, appName) }
                    }
                    is ScanStep.Analyzing, is ScanStep.FallbackTriggered -> {
                        onProgress(vtResult)
                        runCatching { notifier.notifyAnalyzing(scanNotifId, appName) }
                    }
                    is ScanStep.Completed, is ScanStep.Failed -> {
                        scanFinished = true
                        val (title, text) = runCatching { InstallVirusTotalHelper.resultNotifCopy(context, vtResult) }.getOrDefault("" to "")
                        runCatching { notifier.notifyResult(scanNotifId, appName, title, text, sha256) }
                        onProgress(vtResult)
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Security scan error for $packageName")
            scanFinished = true
            onProgress(VtResult(status = VtStatus.ERROR, errorMessage = e.message.orEmpty()))
        } finally {
            if (!scanFinished) runCatching { notifier.cancel(scanNotifId) }
        }
    }
}
