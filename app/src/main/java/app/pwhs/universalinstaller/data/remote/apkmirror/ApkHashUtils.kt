package app.pwhs.universalinstaller.data.remote.apkmirror

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Streaming MD5 utility for APKMirror `apk_uploadable` checks.
 * Reads in 64 KB chunks so large APKs never cause OOM.
 */
object ApkHashUtils {
    private const val BUFFER_SIZE = 64 * 1024

    fun computeMd5Hex(file: File): String =
        file.inputStream().use { computeMd5Hex(it) }

    fun computeMd5Hex(input: InputStream): String {
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
