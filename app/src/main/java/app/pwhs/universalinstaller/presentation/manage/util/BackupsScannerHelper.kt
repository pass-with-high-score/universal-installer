package app.pwhs.universalinstaller.presentation.manage.util

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import app.pwhs.universalinstaller.presentation.manage.BackupFile
import java.io.File

/**
 * Enumerates and deletes extracted APK backups across direct filesystem paths,
 * MediaStore.Downloads (Android 10+ scoped storage without MANAGE_EXTERNAL_STORAGE),
 * and SAF document trees (issue #222).
 */
internal object BackupsScannerHelper {

    fun scanBackups(
        context: Context,
        customPath: String,
        defaultDir: File,
        apkExtensions: Set<String>,
        splitExtensions: Set<String>,
    ): List<BackupFile> {
        if (customPath.startsWith("content://")) {
            return scanDocumentTree(context, Uri.parse(customPath), apkExtensions, splitExtensions)
        }

        val targetDir = if (customPath.startsWith("/")) File(customPath) else defaultDir
        val directFiles = targetDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in apkExtensions }
            ?.map {
                BackupFile(
                    file = it,
                    contentUri = null,
                    name = it.name,
                    sizeBytes = it.length(),
                    lastModified = it.lastModified(),
                    isSplitBundle = it.extension.lowercase() in splitExtensions,
                )
            }
            .orEmpty()

        if (directFiles.isNotEmpty()) {
            return directFiles.sortedByDescending { it.lastModified }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return scanMediaStoreDownloads(context, customPath, targetDir, apkExtensions, splitExtensions)
        }

        return emptyList()
    }

    private fun scanDocumentTree(
        context: Context,
        treeUri: Uri,
        apkExtensions: Set<String>,
        splitExtensions: Set<String>,
    ): List<BackupFile> {
        val root = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: return emptyList()
        return root.listFiles()
            .filter { doc ->
                if (!doc.isFile) return@filter false
                val name = doc.name ?: return@filter false
                name.substringAfterLast('.', "").lowercase() in apkExtensions
            }
            .mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                val ext = name.substringAfterLast('.', "").lowercase()
                BackupFile(
                    file = File(name),
                    contentUri = doc.uri,
                    name = name,
                    sizeBytes = doc.length().coerceAtLeast(0L),
                    lastModified = doc.lastModified(),
                    isSplitBundle = ext in splitExtensions,
                )
            }
            .sortedByDescending { it.lastModified }
    }

    private fun scanMediaStoreDownloads(
        context: Context,
        customPath: String,
        targetDir: File,
        apkExtensions: Set<String>,
        splitExtensions: Set<String>,
    ): List<BackupFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        val relativeLike = when {
            customPath.startsWith("/") && targetDir.absolutePath.startsWith(downloadsRoot) -> {
                val rel = targetDir.absolutePath.removePrefix(downloadsRoot).trim('/')
                if (rel.isEmpty()) "Download/%" else "%$rel%"
            }
            customPath.startsWith("/") -> return emptyList()
            else -> "%UniversalInstaller/Extracted%"
        }

        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.RELATIVE_PATH,
        )
        val results = mutableListOf<BackupFile>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf(relativeLike),
                "${MediaStore.Downloads.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameCol) ?: continue
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    if (ext !in apkExtensions) continue
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val dateModifiedMs = cursor.getLong(modCol) * 1000L
                    results.add(
                        BackupFile(
                            file = File(targetDir, displayName),
                            contentUri = uri,
                            name = displayName,
                            sizeBytes = size,
                            lastModified = dateModifiedMs,
                            isSplitBundle = ext in splitExtensions,
                        )
                    )
                }
            }
        }
        return results.sortedByDescending { it.lastModified }
    }

    fun deleteBackup(context: Context, backup: BackupFile): Boolean {
        val uri = backup.contentUri
        if (uri != null) {
            val deletedByDoc = runCatching {
                DocumentFile.fromSingleUri(context, uri)?.delete() == true
            }.getOrDefault(false)
            if (deletedByDoc) return true
            val deletedByResolver = runCatching {
                context.contentResolver.delete(uri, null, null) > 0
            }.getOrDefault(false)
            if (deletedByResolver) return true
        }
        return runCatching { backup.file.delete() }.getOrDefault(false)
    }
}
