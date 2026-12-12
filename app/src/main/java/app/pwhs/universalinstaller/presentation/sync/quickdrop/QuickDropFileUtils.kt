package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

internal class QuickDropSizeExceededException(val sizeBytes: Long) : Exception()

internal object QuickDropFileUtils {
    fun queryUriMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "package_${System.currentTimeMillis()}.apk"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx != -1) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    fun copyAndHashUri(context: Context, uri: Uri, target: File, maxBytes: Long): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) throw QuickDropSizeExceededException(total)
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
            }
        } ?: throw IllegalStateException("Cannot open selected package file")
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return total to hex
    }
}
