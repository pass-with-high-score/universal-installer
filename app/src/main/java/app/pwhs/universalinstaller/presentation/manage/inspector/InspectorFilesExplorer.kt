package app.pwhs.universalinstaller.presentation.manage.inspector

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

internal data class ApkArchiveEntry(
    val path: String,
    val name: String,
    val parentDir: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long,
    val isCompressed: Boolean,
    val crc: Long,
    val lastModifiedMillis: Long,
)

internal sealed interface ArchiveTreeNode {
    data class Folder(
        val path: String,
        val name: String,
        val fileCount: Int,
        val totalBytes: Long,
    ) : ArchiveTreeNode

    data class FileEntry(
        val entry: ApkArchiveEntry,
    ) : ArchiveTreeNode
}

internal enum class EntryPreviewKind {
    Text,
    BinaryXml,
    Image,
    Binary,
}

internal sealed interface EntryPreviewResult {
    data class TextContent(
        val text: String,
        val decodedFromBinaryXml: Boolean,
        val truncated: Boolean,
        val totalBytes: Long,
    ) : EntryPreviewResult

    data class ImageContent(
        val bytes: ByteArray,
        val totalBytes: Long,
    ) : EntryPreviewResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ImageContent) return false
            return totalBytes == other.totalBytes && bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int = 31 * bytes.contentHashCode() + totalBytes.hashCode()
    }

    data class BinarySummary(
        val hexPreview: String,
        val totalBytes: Long,
        val compressedBytes: Long,
        val crcHex: String,
        val isCompressed: Boolean,
    ) : EntryPreviewResult

    data class Error(val message: String) : EntryPreviewResult
}

internal object InspectorFilesExplorer {

    const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
    const val MAX_BINARY_XML_BYTES = 2 * 1024 * 1024
    const val MAX_TEXT_PREVIEW_CHARS = 250_000
    const val MAX_IMAGE_PREVIEW_BYTES = 8 * 1024 * 1024
    const val MAX_HEX_PREVIEW_BYTES = 2048

    private const val SHARE_SUBDIR = "share/inspector_files"
    private const val STALE_SHARE_MILLIS = 3_600_000L
    private const val BUFFER_SIZE = 64 * 1024

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val TEXT_EXTENSIONS = setOf(
        "txt", "json", "properties", "pro", "cfg", "conf", "ini", "yml", "yaml",
        "md", "html", "htm", "css", "js", "svg", "mf", "sf", "version", "csv",
        "tsv", "sql", "sh", "gradle", "kt", "java", "c", "h", "cpp", "py",
        "toml", "pem", "crt", "cer", "license", "notice",
    )

    fun loadEntries(apkFile: File): List<ApkArchiveEntry> {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead()) {
            return emptyList()
        }
        return ZipFile(apkFile).use { zip ->
            val result = mutableListOf<ApkArchiveEntry>()
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) {
                val entry = enumeration.nextElement()
                if (entry.isDirectory) continue
                val cleanPath = sanitizeEntryPath(entry.name) ?: continue
                val slashIdx = cleanPath.lastIndexOf('/')
                val parentDir = if (slashIdx >= 0) cleanPath.substring(0, slashIdx) else ""
                val name = if (slashIdx >= 0) cleanPath.substring(slashIdx + 1) else cleanPath
                val size = entry.size.coerceAtLeast(0L)
                val compressedSize = entry.compressedSize.coerceAtLeast(0L)
                result.add(
                    ApkArchiveEntry(
                        path = cleanPath,
                        name = name,
                        parentDir = parentDir,
                        sizeBytes = size,
                        compressedSizeBytes = compressedSize,
                        isCompressed = entry.method != ZipEntry.STORED,
                        crc = entry.crc,
                        lastModifiedMillis = entry.time,
                    )
                )
            }
            result.sortBy { it.path.lowercase(Locale.ROOT) }
            result
        }
    }

    fun buildDirectoryNodes(
        entries: List<ApkArchiveEntry>,
        currentDir: String,
    ): List<ArchiveTreeNode> {
        val normalizedDir = currentDir.trim('/')
        val prefix = if (normalizedDir.isEmpty()) "" else "$normalizedDir/"

        val folderStats = HashMap<String, Pair<Int, Long>>()
        val files = mutableListOf<ApkArchiveEntry>()

        for (entry in entries) {
            if (prefix.isNotEmpty() && !entry.path.startsWith(prefix)) continue
            val relative = if (prefix.isEmpty()) entry.path else entry.path.removePrefix(prefix)
            val slashIdx = relative.indexOf('/')
            if (slashIdx >= 0) {
                val folderName = relative.substring(0, slashIdx)
                val prev = folderStats[folderName]
                val addedSize = entry.sizeBytes.coerceAtLeast(0L)
                folderStats[folderName] = if (prev == null) {
                    1 to addedSize
                } else {
                    (prev.first + 1) to (prev.second + addedSize)
                }
            } else {
                files.add(entry)
            }
        }

        val folderNodes = folderStats.entries
            .map { (name, stats) ->
                val fullPath = if (normalizedDir.isEmpty()) name else "$normalizedDir/$name"
                ArchiveTreeNode.Folder(
                    path = fullPath,
                    name = name,
                    fileCount = stats.first,
                    totalBytes = stats.second,
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

        val fileNodes = files
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { ArchiveTreeNode.FileEntry(it) }

        return folderNodes + fileNodes
    }

    fun filterEntries(entries: List<ApkArchiveEntry>, query: String): List<ApkArchiveEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return entries.filter { it.path.contains(trimmed, ignoreCase = true) }
    }

    fun breadcrumbs(currentDir: String): List<Pair<String, String>> {
        val normalized = currentDir.trim('/')
        val result = mutableListOf("" to "/")
        if (normalized.isEmpty()) return result
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        val builder = StringBuilder()
        for (segment in segments) {
            if (builder.isNotEmpty()) builder.append('/')
            builder.append(segment)
            result.add(builder.toString() to segment)
        }
        return result
    }

    fun classifyPreview(path: String): EntryPreviewKind {
        val normalized = path.trimStart('/')
        val name = normalized.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in IMAGE_EXTENSIONS -> EntryPreviewKind.Image
            ext == "xml" -> EntryPreviewKind.BinaryXml
            ext in TEXT_EXTENSIONS -> EntryPreviewKind.Text
            normalized.startsWith("META-INF/services/", ignoreCase = true) -> EntryPreviewKind.Text
            else -> EntryPreviewKind.Binary
        }
    }

    fun readPreview(
        apkFile: File,
        entryPath: String,
        resNameResolver: ((Int) -> String?)? = null,
    ): EntryPreviewResult {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead()) {
            return EntryPreviewResult.Error("APK file is not readable.")
        }
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = findZipEntry(zip, entryPath)
                    ?: return@use EntryPreviewResult.Error("Entry not found in archive.")
                val totalBytes = entry.size.coerceAtLeast(0L)
                val compressedBytes = entry.compressedSize.coerceAtLeast(0L)
                val isCompressed = entry.method != ZipEntry.STORED
                val crcHex = formatCrcHex(entry.crc)

                when (classifyPreview(entry.name)) {
                    EntryPreviewKind.BinaryXml -> {
                        val rawBytes = readUpToBytes(zip, entry, MAX_BINARY_XML_BYTES + 1)
                        val exceedsLimit = rawBytes.size > MAX_BINARY_XML_BYTES
                        if (!exceedsLimit && isBinaryXml(rawBytes)) {
                            val decoded = BinaryXmlDecoder.decode(rawBytes, resNameResolver)
                            if (decoded.isNotEmpty()) {
                                val truncated = decoded.length > MAX_TEXT_PREVIEW_CHARS
                                val text = if (truncated) decoded.substring(0, MAX_TEXT_PREVIEW_CHARS) else decoded
                                return@use EntryPreviewResult.TextContent(
                                    text = text,
                                    decodedFromBinaryXml = true,
                                    truncated = truncated,
                                    totalBytes = maxOf(totalBytes, rawBytes.size.toLong()),
                                )
                            }
                        }
                        readUtf8Preview(zip, entry, totalBytes)
                    }

                    EntryPreviewKind.Text -> readUtf8Preview(zip, entry, totalBytes)

                    EntryPreviewKind.Image -> {
                        if (totalBytes > MAX_IMAGE_PREVIEW_BYTES) {
                            val sample = readUpToBytes(zip, entry, MAX_HEX_PREVIEW_BYTES)
                            EntryPreviewResult.BinarySummary(
                                hexPreview = formatHexDump(sample),
                                totalBytes = totalBytes,
                                compressedBytes = compressedBytes,
                                crcHex = crcHex,
                                isCompressed = isCompressed,
                            )
                        } else {
                            val bytes = readUpToBytes(zip, entry, MAX_IMAGE_PREVIEW_BYTES + 1)
                            if (bytes.size > MAX_IMAGE_PREVIEW_BYTES) {
                                EntryPreviewResult.BinarySummary(
                                    hexPreview = formatHexDump(bytes.copyOf(MAX_HEX_PREVIEW_BYTES)),
                                    totalBytes = maxOf(totalBytes, bytes.size.toLong()),
                                    compressedBytes = compressedBytes,
                                    crcHex = crcHex,
                                    isCompressed = isCompressed,
                                )
                            } else {
                                EntryPreviewResult.ImageContent(
                                    bytes = bytes,
                                    totalBytes = maxOf(totalBytes, bytes.size.toLong()),
                                )
                            }
                        }
                    }

                    EntryPreviewKind.Binary -> {
                        val sample = readUpToBytes(zip, entry, MAX_HEX_PREVIEW_BYTES)
                        EntryPreviewResult.BinarySummary(
                            hexPreview = formatHexDump(sample),
                            totalBytes = maxOf(totalBytes, sample.size.toLong()),
                            compressedBytes = compressedBytes,
                            crcHex = crcHex,
                            isCompressed = isCompressed,
                        )
                    }
                }
            }
        }.getOrElse { err ->
            EntryPreviewResult.Error(err.message ?: "Unable to read entry.")
        }
    }

    fun extractEntryToStream(
        apkFile: File,
        entryPath: String,
        outputStream: OutputStream,
    ): Long {
        ZipFile(apkFile).use { zip ->
            val entry = findZipEntry(zip, entryPath)
                ?: throw IllegalArgumentException("Entry not found: $entryPath")
            zip.getInputStream(entry).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    outputStream.write(buffer, 0, read)
                    total += read
                }
                outputStream.flush()
                return total
            }
        }
    }

    fun extractEntryToShareFile(
        apkFile: File,
        entryPath: String,
        cacheRoot: File,
    ): File {
        val shareDir = File(cacheRoot, SHARE_SUBDIR).apply { mkdirs() }
        val now = System.currentTimeMillis()
        shareDir.listFiles()?.forEach { child ->
            if (now - child.lastModified() > STALE_SHARE_MILLIS) {
                runCatching { child.delete() }
            }
        }
        val rawName = entryPath.substringAfterLast('/')
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "entry.bin" }
        val target = File(shareDir, safeName)
        FileOutputStream(target).use { out ->
            extractEntryToStream(apkFile, entryPath, out)
        }
        return target
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "xml" -> "text/xml"
            "json" -> "application/json"
            "txt", "md", "pro", "properties", "cfg", "conf", "ini", "mf", "sf", "csv", "tsv", "log" -> "text/plain"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js" -> "application/javascript"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            "apk" -> "application/vnd.android.package-archive"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    fun formatCrcHex(crc: Long): String {
        return if (crc < 0L) "—" else String.format(Locale.ROOT, "%08X", crc and 0xFFFFFFFFL)
    }

    internal fun formatHexDump(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder()
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + 16, bytes.size)
            sb.append(String.format(Locale.ROOT, "%08X  ", offset))
            for (i in 0 until 16) {
                if (offset + i < end) {
                    sb.append(String.format(Locale.ROOT, "%02X ", bytes[offset + i].toInt() and 0xFF))
                } else {
                    sb.append("   ")
                }
                if (i == 7) sb.append(' ')
            }
            sb.append(" |")
            for (i in offset until end) {
                val b = bytes[i].toInt() and 0xFF
                sb.append(if (b in 0x20..0x7E) b.toChar() else '.')
            }
            sb.append('|')
            if (end < bytes.size) sb.append('\n')
            offset += 16
        }
        return sb.toString()
    }

    private fun isBinaryXml(bytes: ByteArray): Boolean {
        return bytes.size >= 8 && (bytes[0].toInt() and 0xFF) == 0x03 && bytes[1].toInt() == 0
    }

    private fun readUtf8Preview(
        zip: ZipFile,
        entry: ZipEntry,
        reportedTotalBytes: Long,
    ): EntryPreviewResult.TextContent {
        val raw = readUpToBytes(zip, entry, MAX_TEXT_PREVIEW_BYTES + 1)
        val byteTruncated = raw.size > MAX_TEXT_PREVIEW_BYTES
        val slice = if (byteTruncated) raw.copyOf(MAX_TEXT_PREVIEW_BYTES) else raw
        val decoded = String(slice, Charsets.UTF_8)
        val charTruncated = decoded.length > MAX_TEXT_PREVIEW_CHARS
        val text = if (charTruncated) decoded.substring(0, MAX_TEXT_PREVIEW_CHARS) else decoded
        return EntryPreviewResult.TextContent(
            text = text,
            decodedFromBinaryXml = false,
            truncated = byteTruncated || charTruncated,
            totalBytes = maxOf(reportedTotalBytes, slice.size.toLong()),
        )
    }

    private fun readUpToBytes(zip: ZipFile, entry: ZipEntry, maxBytes: Int): ByteArray {
        zip.getInputStream(entry).use { input ->
            val out = ByteArrayOutputStream(minOf(maxBytes, 8192))
            val buffer = ByteArray(minOf(BUFFER_SIZE, maxBytes.coerceAtLeast(1)))
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read <= 0) break
                out.write(buffer, 0, read)
                remaining -= read
            }
            return out.toByteArray()
        }
    }

    private fun findZipEntry(zip: ZipFile, entryPath: String): ZipEntry? {
        return zip.getEntry(entryPath) ?: zip.getEntry(entryPath.trimStart('/'))
    }

    private fun sanitizeEntryPath(rawPath: String): String? {
        val normalized = rawPath.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) return null
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) return null
        return normalized
    }
}
