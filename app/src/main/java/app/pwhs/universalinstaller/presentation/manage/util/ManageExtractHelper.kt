package app.pwhs.universalinstaller.presentation.manage.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.install.ApkExtractor
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.manage.BatchExtractState
import app.pwhs.universalinstaller.presentation.manage.ExtractMode
import app.pwhs.universalinstaller.presentation.manage.ExtractState
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

object ManageExtractHelper {

    suspend fun extractApp(
        context: Context,
        packageName: String,
        appName: String,
        mode: ExtractMode,
        outputDir: File?,
        onProgress: (Long, Long) -> Unit,
    ): ExtractState {
        val useConfiguredPath = mode == ExtractMode.Backup
        val result = performExtract(
            context = context,
            packageName = packageName,
            cacheOutputDir = outputDir,
            useConfiguredPath = useConfiguredPath,
            onProgress = onProgress,
        )
        if (useConfiguredPath && result is ApkExtractor.Result.Success) {
            runCatching {
                val prefs = context.dataStore.data.first()
                val maxKeep = prefs[PreferencesKeys.BACKUP_MAX_VERSIONS_PER_PKG] ?: 0
                if (maxKeep > 0) {
                    val customPath = prefs[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH]
                    val targetDir = if (!customPath.isNullOrBlank() && customPath.startsWith("/")) {
                        File(customPath)
                    } else {
                        File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            DEFAULT_EXTRACTED_SUBFOLDER,
                        )
                    }
                    BackupRetentionHelper.pruneDirectoryForPackage(context, targetDir, packageName, maxKeep)
                }
            }
        }
        return when (result) {
            is ApkExtractor.Result.Success -> ExtractState.Done(appName, result.uri, mode)
            is ApkExtractor.Result.Failure -> ExtractState.Error(appName, result.message, mode)
        }
    }

    suspend fun extractBatch(
        context: Context,
        packages: List<String>,
        apps: List<InstalledApp>,
        onProgress: (BatchExtractState.Running) -> Unit,
    ): BatchExtractState.Done {
        val lookup = apps.associateBy { it.packageName }
        var success = 0
        var failed = 0
        val total = packages.size
        packages.forEachIndexed { index, pkg ->
            val name = lookup[pkg]?.appName ?: pkg
            onProgress(
                BatchExtractState.Running(
                    completed = index,
                    total = total,
                    currentName = name,
                    bytesCopied = 0L,
                    totalBytes = 1L,
                )
            )
            val result = performExtract(
                context = context,
                packageName = pkg,
                cacheOutputDir = null,
                useConfiguredPath = true,
            ) { bytes, totalBytes ->
                onProgress(
                    BatchExtractState.Running(
                        completed = index,
                        total = total,
                        currentName = name,
                        bytesCopied = bytes,
                        totalBytes = totalBytes,
                    )
                )
            }
            when (result) {
                is ApkExtractor.Result.Success -> success++
                is ApkExtractor.Result.Failure -> {
                    failed++
                    Timber.w("Bulk extract failed for $pkg: ${result.message}")
                }
            }
        }
        return BatchExtractState.Done(success = success, failed = failed)
    }

    suspend fun performExtract(
        context: Context,
        packageName: String,
        cacheOutputDir: File?,
        useConfiguredPath: Boolean,
        onProgress: (Long, Long) -> Unit,
    ): ApkExtractor.Result {
        val prefs = context.dataStore.data.first()
        val customPathUri = prefs[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH]
        val template = prefs[PreferencesKeys.APK_EXTRACTOR_FILENAME_TEMPLATE] ?: "{name}-{version}"
        val splitFormat = if (prefs[PreferencesKeys.APK_EXTRACTOR_SPLIT_FORMAT] == "xapk") {
            ApkExtractor.SplitFormat.XAPK
        } else {
            ApkExtractor.SplitFormat.APKS
        }
        val includeObb = prefs[PreferencesKeys.APK_EXTRACTOR_INCLUDE_OBB] ?: false
        return ApkExtractor.extract(
            context = context,
            packageName = packageName,
            outputDir = resolveOutputDir(
                context = context,
                cacheOutputDir = cacheOutputDir,
                customPathUri = customPathUri,
                useConfiguredPath = useConfiguredPath,
            ),
            filenameTemplate = template,
            splitFormat = splitFormat,
            includeObb = includeObb,
            onProgress = onProgress,
        )
    }

    private fun resolveOutputDir(
        context: Context,
        cacheOutputDir: File?,
        customPathUri: String?,
        useConfiguredPath: Boolean,
    ): DocumentFile? {
        if (!useConfiguredPath) {
            return cacheOutputDir?.apply { mkdirs() }?.let { DocumentFile.fromFile(it) }
        }

        val configured = resolveConfiguredOutputDir(context, customPathUri)
        if (
            configured != null &&
            configured.exists() &&
            configured.isDirectory &&
            configured.canWrite()
        ) {
            return configured
        }

        val fallback = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            DEFAULT_EXTRACTED_SUBFOLDER,
        ).apply { mkdirs() }
        return DocumentFile.fromFile(fallback)
    }

    fun resolveConfiguredOutputDir(context: Context, path: String?): DocumentFile? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("content://")) {
            DocumentFile.fromTreeUri(context, Uri.parse(path))
        } else {
            val dir = File(path).apply { if (!exists()) mkdirs() }
            if (dir.isDirectory) DocumentFile.fromFile(dir) else null
        }
    }

    private const val DEFAULT_EXTRACTED_SUBFOLDER = "UniversalInstaller/Extracted"
}
