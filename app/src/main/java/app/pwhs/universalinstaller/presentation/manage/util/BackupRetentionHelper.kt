package app.pwhs.universalinstaller.presentation.manage.util

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import app.pwhs.core.data.ApkMetadataReader
import app.pwhs.universalinstaller.presentation.manage.BackupFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class BackupVersionStatus {
    Unknown,
    SameVersion,
    NewerThanInstalled,
    OlderThanInstalled,
    NotInstalled,
}

data class CachedBackupMeta(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
)

object BackupRetentionHelper {

    private val metaCache = ConcurrentHashMap<String, CachedBackupMeta>()

    fun compareWithInstalled(
        backupVersionCode: Long,
        installedVersionCode: Long?,
    ): BackupVersionStatus {
        if (backupVersionCode <= 0L) return BackupVersionStatus.Unknown
        if (installedVersionCode == null) return BackupVersionStatus.NotInstalled
        return when {
            backupVersionCode > installedVersionCode -> BackupVersionStatus.NewerThanInstalled
            backupVersionCode < installedVersionCode -> BackupVersionStatus.OlderThanInstalled
            else -> BackupVersionStatus.SameVersion
        }
    }

    /**
     * Returns backup files that exceed [maxPerPackage] for the same packageName.
     * Keeps the newest [maxPerPackage] backups sorted by (versionCode DESC, lastModified DESC).
     */
    fun findOldBackupsToDelete(
        files: List<BackupFile>,
        maxPerPackage: Int,
    ): List<BackupFile> {
        if (maxPerPackage <= 0) return emptyList()
        return files
            .filter { !it.packageName.isNullOrBlank() }
            .groupBy { it.packageName!! }
            .values
            .flatMap { group ->
                if (group.size <= maxPerPackage) {
                    emptyList()
                } else {
                    group
                        .sortedWith(
                            compareByDescending<BackupFile> { it.versionCode }
                                .thenByDescending { it.lastModified }
                        )
                        .drop(maxPerPackage)
                }
            }
    }

    suspend fun readMetadataCached(
        context: Context,
        file: File,
        isSplitBundle: Boolean,
    ): CachedBackupMeta? = withContext(Dispatchers.IO) {
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}"
        metaCache[key]?.let { return@withContext it }
        val reader = ApkMetadataReader(context)
        val parsed = runCatching {
            reader.readMetadata(Uri.fromFile(file), isBundle = isSplitBundle)
        }.getOrNull() ?: return@withContext null
        val meta = CachedBackupMeta(
            packageName = parsed.packageName,
            versionName = parsed.versionName,
            versionCode = parsed.versionCode,
        )
        metaCache[key] = meta
        meta
    }

    fun getInstalledVersionCode(context: Context, packageName: String): Long? = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrNull()

    suspend fun pruneDirectoryForPackage(
        context: Context,
        dir: File,
        targetPackageName: String,
        maxPerPackage: Int,
    ) = withContext(Dispatchers.IO) {
        if (maxPerPackage <= 0 || !dir.isDirectory) return@withContext
        val apkExts = setOf("apk", "apks", "xapk", "apkm")
        val splitExts = setOf("apks", "xapk", "apkm")
        val candidates = dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in apkExts }
            ?.mapNotNull { file ->
                val isSplit = file.extension.lowercase() in splitExts
                val meta = readMetadataCached(context, file, isSplit) ?: return@mapNotNull null
                if (meta.packageName != targetPackageName) return@mapNotNull null
                BackupFile(
                    file = file,
                    name = file.name,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    isSplitBundle = isSplit,
                    packageName = meta.packageName,
                    versionName = meta.versionName,
                    versionCode = meta.versionCode,
                )
            }
            ?: return@withContext
        findOldBackupsToDelete(candidates, maxPerPackage).forEach { old ->
            runCatching { old.file.delete() }
        }
    }
}
