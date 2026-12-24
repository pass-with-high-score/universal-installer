package app.pwhs.universalinstaller.presentation.install.util

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import app.pwhs.universalinstaller.BuildConfig
import app.pwhs.universalinstaller.presentation.install.ApkScanner
import app.pwhs.universalinstaller.presentation.install.FoundPackageFile
import app.pwhs.universalinstaller.presentation.install.ScanState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object InstallScanHelper {

    suspend fun performDeviceScan(
        context: Context,
        onProgress: (status: String, foundCount: Int, progress: Float?) -> Unit = { _, _, _ -> },
    ): ScanState {
        if (!ApkScanner.hasAllFilesAccess(context)) {
            return ScanState.PermissionNeeded
        }
        val results = try {
            ApkScanner.scan(context, onProgress)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emptyList()
        }
        return ScanState.Ready(results)
    }

    fun resolveUriForFile(context: Context, file: File): Uri {
        return runCatching {
            FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
        }.getOrElse { Uri.fromFile(file) }
    }

    /**
     * Resolves a local `file://` URI or one of this app's own FileProvider URIs directly back
     * to a readable [File] so callers can avoid copying large APKs (100-500 MB) into `cacheDir`.
     */
    fun resolveDirectFile(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            return uri.path?.let(::File)?.takeIf { it.exists() && it.isFile && it.canRead() }
        }
        if (uri.scheme != "content" || uri.authority != "${BuildConfig.APPLICATION_ID}.fileprovider") {
            return null
        }
        val segments = uri.pathSegments.takeIf { it.isNotEmpty() } ?: return null
        val baseDir = when (segments.first()) {
            "external_files" -> Environment.getExternalStorageDirectory()
            "root" -> File("/")
            "cache" -> context.cacheDir
            "downloads" -> File(context.cacheDir, "downloads")
            "share" -> File(context.cacheDir, "share")
            "apk_parse_fallback" -> File(context.cacheDir, "apk_parse_fallback")
            "external_cache" -> context.externalCacheDir
            else -> return null
        } ?: return null
        val relativeSegments = segments.drop(1)
        if (relativeSegments.any { it == ".." }) return null
        val target = if (relativeSegments.isEmpty()) {
            baseDir
        } else {
            File(baseDir, relativeSegments.joinToString(File.separator))
        }
        return target.takeIf { it.exists() && it.isFile && it.canRead() }
    }

    fun collectUrisFromScan(context: Context, found: List<FoundPackageFile>): List<Uri> {
        return found.mapNotNull { entry ->
            val f = File(entry.path)
            if (!f.exists()) return@mapNotNull null
            resolveUriForFile(context, f)
        }
    }

    suspend fun deleteFoundFiles(files: List<FoundPackageFile>) = withContext(Dispatchers.IO) {
        files.forEach { entry ->
            runCatching { File(entry.path).delete() }
            if (!entry.originalPath.isNullOrBlank() && entry.originalPath != entry.path) {
                runCatching {
                    com.topjohnwu.superuser.Shell.cmd("rm -f \"${entry.originalPath}\"").exec()
                }
            }
        }
    }
}
