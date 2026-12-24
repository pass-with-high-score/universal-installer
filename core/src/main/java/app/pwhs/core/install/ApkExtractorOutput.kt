package app.pwhs.core.install

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File

internal data class ExtractionTarget(
    val uri: Uri,
    val documentFile: DocumentFile? = null,
    val isMediaStorePending: Boolean = false,
)

/**
 * Resolves a writable extraction target for [ApkExtractor].
 *
 * On Android 10+ without `MANAGE_EXTERNAL_STORAGE`, writing directly to `Downloads` via
 * `RawDocumentFile` fails with "Could not create target file" whenever a same-named file from
 * another UID/install already exists (Scoped Storage hides it from `findFile()`).
 * Using `MediaStore.Downloads` needs zero storage permissions and auto-deduplicates names.
 */
internal fun createExtractionTarget(
    context: Context,
    targetDir: DocumentFile,
    desiredFileName: String,
    targetExt: String,
    mimeType: String,
): ExtractionTarget? {
    val downloadsRelativePath = resolveDownloadsRelativePath(targetDir)
    val needsMediaStore = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        downloadsRelativePath != null &&
        (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q || !Environment.isExternalStorageManager())

    if (needsMediaStore) {
        val msTarget = createMediaStoreDownload(context, desiredFileName, targetExt, downloadsRelativePath!!)
        if (msTarget != null) return msTarget
    }

    if (!targetDir.exists() || !targetDir.isDirectory) {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && downloadsRelativePath != null) {
            createMediaStoreDownload(context, desiredFileName, targetExt, downloadsRelativePath)
        } else {
            null
        }
    }

    val finalFileName = uniqueName(targetDir, desiredFileName)
    // Both RawDocumentFile and SAF providers append a MIME-derived extension to display names.
    // Create with the bare stem and rename to the exact name to avoid doubling extensions.
    val created = targetDir.createFile(mimeType, finalFileName.substringBeforeLast('.'))
    if (created != null) {
        if (created.name != finalFileName) {
            runCatching { created.renameTo(finalFileName) }
        }
        return ExtractionTarget(uri = created.uri, documentFile = created, isMediaStorePending = false)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && downloadsRelativePath != null) {
        return createMediaStoreDownload(context, desiredFileName, targetExt, downloadsRelativePath)
    }

    return null
}

internal fun finalizeExtractionTarget(context: Context, target: ExtractionTarget) {
    if (target.isMediaStorePending && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
        }
        runCatching { context.contentResolver.update(target.uri, values, null, null) }
    } else if (target.uri.scheme == "file") {
        val path = target.uri.path ?: return
        MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
    }
}

internal fun deleteExtractionTarget(context: Context, target: ExtractionTarget) {
    if (target.isMediaStorePending) {
        runCatching { context.contentResolver.delete(target.uri, null, null) }
    } else {
        runCatching { target.documentFile?.delete() }
    }
}

private fun createMediaStoreDownload(
    context: Context,
    desiredFileName: String,
    targetExt: String,
    relativePath: String,
): ExtractionTarget? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    // CRITICAL: Never pass application/zip for .apks/.xapk — MediaStore appends ".zip".
    val mediaMime = if (targetExt == "apk") {
        "application/vnd.android.package-archive"
    } else {
        "application/octet-stream"
    }
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, desiredFileName)
        put(MediaStore.Downloads.MIME_TYPE, mediaMime)
        put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = runCatching {
        context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    }.getOrNull() ?: return null
    return ExtractionTarget(uri = uri, documentFile = null, isMediaStorePending = true)
}

private fun resolveDownloadsRelativePath(targetDir: DocumentFile): String? {
    if (targetDir.uri.scheme != "file") return null
    val dirPath = targetDir.uri.path ?: return null
    val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    val normalizedDir = File(dirPath).absolutePath
    if (normalizedDir == downloadsRoot) {
        return Environment.DIRECTORY_DOWNLOADS
    }
    val prefix = "$downloadsRoot${File.separator}"
    if (!normalizedDir.startsWith(prefix)) return null
    val rel = normalizedDir.removePrefix(prefix).trim('/')
    return if (rel.isEmpty()) Environment.DIRECTORY_DOWNLOADS else "${Environment.DIRECTORY_DOWNLOADS}/$rel"
}

private fun uniqueName(dir: DocumentFile, desired: String): String {
    val fileDirPath = if (dir.uri.scheme == "file") dir.uri.path else null
    fun exists(name: String): Boolean =
        if (fileDirPath != null) File(fileDirPath, name).exists() else dir.findFile(name) != null

    if (!exists(desired)) return desired
    val dot = desired.lastIndexOf('.')
    val stem = if (dot > 0) desired.take(dot) else desired
    val ext = if (dot > 0) desired.substring(dot) else ""
    var i = 1
    while (exists("$stem ($i)$ext")) i++
    return "$stem ($i)$ext"
}
