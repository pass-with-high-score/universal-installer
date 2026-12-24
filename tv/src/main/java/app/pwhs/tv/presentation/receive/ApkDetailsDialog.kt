package app.pwhs.tv.presentation.receive

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.ApkFile
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanOptions
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.OfflineStaticScanner
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.impl.VirusTotalScanner
import app.pwhs.core.domain.scanner.toVtResult
import app.pwhs.core.receiver.ReceivedApk
import app.pwhs.tv.BuildConfig
import app.pwhs.tv.presentation.receive.components.ApkOverviewPane
import app.pwhs.tv.presentation.receive.components.ApkPermissionsPane
import app.pwhs.tv.presentation.receive.components.ConfirmDeleteDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface TvApkItem {
    data class Received(val apk: ReceivedApk) : TvApkItem
    data class Local(val apk: ApkFile) : TvApkItem
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ApkDetailsDialog(
    apkItem: TvApkItem,
    isInstalling: Boolean,
    onDismiss: () -> Unit,
    onInstall: (Uri, Boolean, String, Long) -> Unit,
    onDelete: ((ApkFile) -> Unit)? = null
) {
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPermissions by remember { mutableStateOf(false) }
    val name: String
    val pkg: String
    val version: String
    val size: Long
    val icon: androidx.compose.ui.graphics.ImageBitmap?
    val uri: Uri
    val isBundle: Boolean
    val minSdk: Int
    val targetSdk: Int
    val versionCode: Long

    when (apkItem) {
        is TvApkItem.Received -> {
            val meta = apkItem.apk.metadata
            name = meta?.appName ?: apkItem.apk.fileName
            pkg = meta?.packageName ?: ""
            version = meta?.versionName ?: ""
            size = apkItem.apk.sizeBytes
            icon = meta?.icon?.asImageBitmap()
            uri = Uri.fromFile(File(apkItem.apk.path))
            isBundle = apkItem.apk.fileName.isBundleName()
            minSdk = meta?.minSdk ?: 0
            targetSdk = meta?.targetSdk ?: 0
            versionCode = meta?.versionCode ?: 0L
        }
        is TvApkItem.Local -> {
            val meta = apkItem.apk.metadata
            name = meta?.appName ?: apkItem.apk.displayName
            pkg = meta?.packageName ?: ""
            version = meta?.versionName ?: ""
            size = apkItem.apk.sizeBytes
            icon = meta?.icon?.asImageBitmap()
            uri = Uri.parse(apkItem.apk.uri)
            isBundle = apkItem.apk.isBundle
            minSdk = meta?.minSdk ?: 0
            targetSdk = meta?.targetSdk ?: 0
            versionCode = meta?.versionCode ?: 0L
        }
    }

    var vtResult by remember { mutableStateOf<VtResult?>(null) }
    var sha256 by remember { mutableStateOf("") }
    var md5 by remember(uri) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val scannerOrchestrator = remember {
        SecurityScannerOrchestrator(
            scanners = mapOf(
                ScannerProviderId.VIRUSDETEC to VirusDetecScanner(),
                ScannerProviderId.VIRUSTOTAL to VirusTotalScanner(),
                ScannerProviderId.OFFLINE_STATIC to OfflineStaticScanner(),
            )
        )
    }

    val permissions: List<String> = remember(apkItem) {
        val metaPerms = when (apkItem) {
            is TvApkItem.Received -> apkItem.apk.metadata?.permissions
            is TvApkItem.Local -> apkItem.apk.metadata?.permissions
        }
        if (!metaPerms.isNullOrEmpty()) {
            metaPerms
        } else {
            runCatching {
                val path = when (apkItem) {
                    is TvApkItem.Received -> apkItem.apk.path
                    is TvApkItem.Local -> apkItem.apk.uri
                }
                if (path.startsWith("/")) {
                    val flags = PackageManager.GET_PERMISSIONS
                    val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.packageManager.getPackageArchiveInfo(
                            path,
                            PackageManager.PackageInfoFlags.of(flags.toLong())
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageArchiveInfo(path, flags)
                    }
                    val piPerms = pi?.requestedPermissions?.toList().orEmpty()
                    piPerms.ifEmpty {
                        app.pwhs.core.install.ApkManifestFallbackParser.parseFromApk(File(path))?.permissions.orEmpty()
                    }
                } else emptyList()
            }.getOrDefault(emptyList())
        }
    }

    val runVtCheck: () -> Unit = {
        scope.launch {
            if (scannerOrchestrator.isScanningDisabled(context)) return@launch

            vtResult = VtResult(status = VtStatus.SCANNING)
            val (hash, computedMd5) = if (sha256.isNotBlank() && md5.isNotBlank()) {
                sha256 to md5
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val shaDigest = java.security.MessageDigest.getInstance("SHA-256")
                            val md5Digest = java.security.MessageDigest.getInstance("MD5")
                            val buffer = ByteArray(8192)
                            var read: Int
                            while (stream.read(buffer).also { read = it } != -1) {
                                shaDigest.update(buffer, 0, read)
                                md5Digest.update(buffer, 0, read)
                            }
                            val shaVal = shaDigest.digest().joinToString("") { "%02x".format(it) }
                            val md5Val = md5Digest.digest().joinToString("") { "%02x".format(it) }
                            shaVal to md5Val
                        }
                    }.getOrNull() ?: ("" to "")
                }
            }

            if (hash.isBlank()) {
                vtResult = VtResult(status = VtStatus.ERROR, errorMessage = "Could not hash file")
                return@launch
            }
            sha256 = hash
            md5 = computedMd5

            val scanMeta = ScanApkMetadata(
                sha256 = hash,
                md5 = computedMd5,
                packageName = pkg,
                appName = name,
                versionName = version,
                versionCode = versionCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                fileSizeBytes = size,
                permissions = permissions,
            )
            val lookupRes = scannerOrchestrator.lookupHash(context, hash, scanMeta)
            vtResult = lookupRes.getOrNull()?.toVtResult()
                ?: VtResult(status = VtStatus.NOT_FOUND, analysisId = hash)
        }
    }

    LaunchedEffect(uri) {
        runVtCheck()
    }

    val installedPkgInfo = remember(pkg) {
        if (pkg.isBlank()) null
        else runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
        }.getOrNull()
    }

    val installedVersion = installedPkgInfo?.versionName
    val installedVersionCode = installedPkgInfo?.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
        else @Suppress("DEPRECATION") it.versionCode.toLong()
    }

    BackHandler(enabled = showPermissions) {
        showPermissions = false
    }

    if (showDeleteConfirm && apkItem is TvApkItem.Local) {
        ConfirmDeleteDialog(
            apkName = name,
            onConfirm = {
                showDeleteConfirm = false
                onDelete?.invoke(apkItem.apk)
                onDismiss()
            },
            onCancel = { showDeleteConfirm = false }
        )
    }

    Dialog(
        onDismissRequest = {
            if (showPermissions) showPermissions = false else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val installFocus = remember { FocusRequester() }
        LaunchedEffect(showPermissions) {
            if (!showPermissions) {
                runCatching { installFocus.requestFocus() }
            }
        }

        Surface(
            modifier = Modifier
                .width(680.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(24.dp),
                ),
            shape = RoundedCornerShape(24.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            AnimatedContent(
                targetState = showPermissions,
                label = "permissionsTransition"
            ) { isPermissionsState ->
                if (isPermissionsState) {
                    ApkPermissionsPane(
                        name = name,
                        permissions = permissions,
                        isInstalling = isInstalling,
                        icon = icon,
                        onInstall = { onInstall(uri, isBundle, name, size) },
                        onBack = { showPermissions = false }
                    )
                } else {
                    ApkOverviewPane(
                        name = name,
                        pkg = pkg,
                        version = version,
                        size = size,
                        minSdk = minSdk,
                        targetSdk = targetSdk,
                        versionCode = versionCode,
                        installedVersion = installedVersion,
                        installedVersionCode = installedVersionCode,
                        isBundle = isBundle,
                        isInstalling = isInstalling,
                        hasDelete = apkItem is TvApkItem.Local && onDelete != null,
                        icon = icon,
                        installFocus = installFocus,
                        onInstall = { onInstall(uri, isBundle, name, size) },
                        onShowPermissions = { showPermissions = true },
                        onDelete = { showDeleteConfirm = true },
                        onDismiss = onDismiss,
                        vtResult = vtResult,
                        reportMd5 = md5,
                        reportSampleUri = uri,
                        onUploadAndScanVt = {
                            scope.launch {
                                vtResult = VtResult(status = VtStatus.UPLOADING, uploadProgress = 0)
                                val scanMeta = ScanApkMetadata(
                                    sha256 = sha256,
                                    md5 = md5,
                                    packageName = pkg,
                                    appName = name,
                                    versionName = version,
                                    versionCode = versionCode,
                                    minSdk = minSdk,
                                    targetSdk = targetSdk,
                                    fileSizeBytes = size,
                                    permissions = permissions,
                                )
                                val options = ScanOptions(
                                    allowUpload = true,
                                    enableFallback = true,
                                )
                                val fileName = name.ifBlank { "package.apk" }
                                scannerOrchestrator.scan(context, uri, fileName, scanMeta, options).collect { step ->
                                    vtResult = step.toVtResult(sha256)
                                }
                            }
                        },
                        onRetryVt = { runVtCheck() },
                    )
                }
            }
        }
    }
}

private fun String.isBundleName(): Boolean =
    substringAfterLast('.', "").lowercase() in setOf("apks", "xapk", "apkm", "apk+", "zip")
