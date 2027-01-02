package app.pwhs.core.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.domain.PackageMetadata
import app.pwhs.core.install.ApkManifestFallbackParser
import app.pwhs.core.install.BaseApkExtractor
import app.pwhs.core.install.BundleArchiveFallbackReader
import app.pwhs.core.install.ZipPackageInspector
import app.pwhs.core.install.ZipPackageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.solrudev.ackpine.splits.Apk
import ru.solrudev.ackpine.splits.ZippedApkSplits
import java.io.File

/**
 * Utility to extract app metadata (icon, label, version) from an APK or bundle URI.
 * Uses Ackpine to handle split APKs by identifying and reading the base APK.
 */
class ApkMetadataReader(private val context: Context) {

    suspend fun readMetadata(uri: Uri, isBundle: Boolean): PackageMetadata? = withContext(Dispatchers.IO) {
        val inspection = ZipPackageInspector.inspect(context, uri)
        if (inspection.type is ZipPackageType.SingleApk) {
            return@withContext readSingleApkMetadata(uri, isBundle = false)
        }
        if (inspection.type is ZipPackageType.NotAPackage && isBundle) {
            return@withContext null
        }
        if (isBundle) {
            readBundleMetadata(uri)
        } else {
            readSingleApkMetadata(uri)
        }
    }

    private fun readBundleMetadata(uri: Uri): PackageMetadata? {
        var foundBase: Uri? = null
        val densityCandidates = mutableListOf<Pair<String, Uri>>()
        runCatching {
            val apks = ZippedApkSplits.getApksForUri(uri, context)
            try {
                for (apk in apks) {
                    if (apk is Apk.Base && foundBase == null) {
                        foundBase = apk.uri
                    } else if (apk !is Apk.Base) {
                        densityCandidates.add(apk.name to apk.uri)
                    }
                }
            } finally {
                apks.close()
            }
        }

        val baseApkUri = foundBase
        if (baseApkUri != null) {
            val bestName = BaseApkExtractor.selectBestDensitySplitName(
                densityCandidates.map { it.first },
                context.resources.displayMetrics.densityDpi,
            )
            val densityUri = bestName?.let { target ->
                densityCandidates.firstOrNull { it.first == target }?.second
            }
            return readSingleApkMetadata(
                uri = baseApkUri,
                isBundle = true,
                sourceBundleUri = uri,
                densitySplitUri = densityUri,
            )
        }

        // Fallback for generic ZIPs containing any standalone .apk
        return readZipArchiveMetadata(uri)
    }

    private fun readZipArchiveMetadata(uri: Uri): PackageMetadata? {
        val tempFile = File(context.cacheDir, "temp_zip_entry_${System.currentTimeMillis()}.apk")
        try {
            val stream = context.contentResolver.openInputStream(uri) ?: return null
            java.util.zip.ZipInputStream(stream.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.substringAfterLast('/')
                    if (!entry.isDirectory && name.endsWith(".apk", ignoreCase = true)) {
                        tempFile.outputStream().use { zip.copyTo(it) }
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            if (!tempFile.exists() || tempFile.length() == 0L) return null
            return readSingleApkMetadata(Uri.fromFile(tempFile), isBundle = true, sourceBundleUri = uri)
        } catch (_: Exception) {
            return null
        } finally {
            tempFile.delete()
        }
    }

    private fun readSingleApkMetadata(
        uri: Uri,
        isBundle: Boolean = false,
        sourceBundleUri: Uri? = null,
        densitySplitUri: Uri? = null,
    ): PackageMetadata? {
        val directFile = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) File(uri.path!!) else null
        val targetFile = if (directFile != null && directFile.exists() && directFile.canRead()) {
            directFile
        } else {
            val tempFile = File(context.cacheDir, "temp_metadata_${System.currentTimeMillis()}.apk")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                } ?: return null
                tempFile
            } catch (_: Exception) {
                tempFile.delete()
                return null
            }
        }
        val isTemp = targetFile != directFile
        var densityTempFile: File? = null

        try {
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(targetFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(targetFile.absolutePath, flags)
            }
            if (pi == null) {
                val bundleMeta = sourceBundleUri?.let { BundleArchiveFallbackReader.readBundleMetadata(context, it) }
                val manifest = ApkManifestFallbackParser.parseFromApk(targetFile)
                val pkg = manifest?.packageName ?: bundleMeta?.packageName ?: return null
                val fallbackIcon = sourceBundleUri?.let { BundleArchiveFallbackReader.decodeBundleIcon(context, it, 192) }
                return PackageMetadata(
                    packageName = pkg,
                    appName = bundleMeta?.appName ?: manifest?.appLabel ?: pkg,
                    versionName = manifest?.versionName ?: bundleMeta?.versionName.orEmpty(),
                    versionCode = manifest?.versionCode?.takeIf { it > 0L } ?: bundleMeta?.versionCode ?: 0L,
                    icon = fallbackIcon,
                    isBundle = isBundle,
                    minSdk = manifest?.minSdk?.takeIf { it > 0 } ?: bundleMeta?.minSdk ?: 0,
                    targetSdk = manifest?.targetSdk?.takeIf { it > 0 } ?: bundleMeta?.targetSdk ?: 0,
                    permissions = manifest?.permissions.orEmpty(),
                )
            }
            val appInfo = pi.applicationInfo ?: return null
            
            // Important: set source paths so loadIcon/loadLabel work correctly
            appInfo.sourceDir = targetFile.absolutePath
            appInfo.publicSourceDir = targetFile.absolutePath
            if (densitySplitUri != null) {
                val tempSplit = File(context.cacheDir, "temp_meta_density_${System.nanoTime()}.apk")
                val copied = runCatching {
                    context.contentResolver.openInputStream(densitySplitUri)?.use { input ->
                        tempSplit.outputStream().use { output -> input.copyTo(output) }
                    } != null
                }.getOrDefault(false)
                if (copied && tempSplit.exists() && tempSplit.length() > 0L) {
                    densityTempFile = tempSplit
                    val arr = arrayOf(tempSplit.absolutePath)
                    appInfo.splitSourceDirs = arr
                    appInfo.splitPublicSourceDirs = arr
                } else {
                    runCatching { tempSplit.delete() }
                }
            }

            val requestedPerms = pi.requestedPermissions?.toList().orEmpty()

            return PackageMetadata(
                packageName = pi.packageName,
                appName = appInfo.loadLabel(pm).toString(),
                versionName = pi.versionName ?: "",
                versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong(),
                icon = appInfo.loadIcon(pm).toBitmap(192, 192),
                isBundle = isBundle,
                minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0,
                targetSdk = appInfo.targetSdkVersion,
                permissions = requestedPerms,
            )
        } catch (e: Exception) {
            return null
        } finally {
            if (isTemp) {
                targetFile.delete()
            }
            densityTempFile?.delete()
        }
    }
}
