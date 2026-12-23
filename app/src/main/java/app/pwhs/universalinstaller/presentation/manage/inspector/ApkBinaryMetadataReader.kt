package app.pwhs.universalinstaller.presentation.manage.inspector

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

internal object ApkBinaryMetadataReader {

    private const val PAGE_SIZE_16KB = 16384L
    private const val EOCD_SIG = 0x06054b50
    private const val CD_HEADER_SIG = 0x02014b50
    private const val LOCAL_HEADER_SIG = 0x04034b50
    private const val MAX_EOCD_SEARCH = 65557L
    private const val SIG_BLOCK_FOOTER_SIZE = 24L
    private val SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    private const val APK_SIG_V2_ID = 0x7109871a
    private const val APK_SIG_V3_ID = 0xf05368c0.toInt()
    private const val APK_SIG_V31_ID = 0x1b93ad61

    private val BIT_64_PREFIXES = arrayOf("lib/arm64-v8a/", "lib/x86_64/")

    internal data class EocdInfo(
        val entryCount: Int,
        val cdSize: Long,
        val cdOffset: Long,
    )

    internal fun findEocd(raf: RandomAccessFile): EocdInfo? {
        val fileLen = raf.length()
        if (fileLen < 22L) return null
        val searchLen = minOf(fileLen, MAX_EOCD_SEARCH).toInt()
        val startPos = fileLen - searchLen
        val tail = ByteArray(searchLen)
        raf.seek(startPos)
        raf.readFully(tail)

        val buf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        for (i in searchLen - 22 downTo 0) {
            if (buf.getInt(i) == EOCD_SIG) {
                val entryCount = buf.getShort(i + 10).toInt() and 0xFFFF
                val cdSize = buf.getInt(i + 12).toLong() and 0xFFFFFFFFL
                val cdOffset = buf.getInt(i + 16).toLong() and 0xFFFFFFFFL
                val commentLen = buf.getShort(i + 20).toInt() and 0xFFFF
                if (i + 22 + commentLen <= searchLen && cdOffset + cdSize <= fileLen) {
                    return EocdInfo(entryCount = entryCount, cdSize = cdSize, cdOffset = cdOffset)
                }
            }
        }
        return null
    }

    internal fun detectSigningSchemes(apkFile: File, hasV1JarSignature: Boolean): List<String> {
        val schemes = linkedSetOf<String>()
        if (hasV1JarSignature) schemes.add("v1")

        if (apkFile.exists() && apkFile.isFile && apkFile.canRead()) {
            runCatching {
                RandomAccessFile(apkFile, "r").use { raf ->
                    val eocd = findEocd(raf) ?: return@use
                    val footerOffset = eocd.cdOffset - SIG_BLOCK_FOOTER_SIZE
                    if (footerOffset < 8L) return@use

                    raf.seek(footerOffset)
                    val footer = ByteArray(SIG_BLOCK_FOOTER_SIZE.toInt())
                    raf.readFully(footer)
                    val magic = footer.copyOfRange(8, 24)
                    if (!magic.contentEquals(SIG_BLOCK_MAGIC)) return@use

                    val footerBuf = ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN)
                    val blockSizeFooter = footerBuf.getLong(0)
                    if (blockSizeFooter < SIG_BLOCK_FOOTER_SIZE || blockSizeFooter > eocd.cdOffset) return@use

                    val blockStart = eocd.cdOffset - blockSizeFooter - 8L
                    if (blockStart < 0L) return@use

                    raf.seek(blockStart)
                    val sizeHeaderBytes = ByteArray(8)
                    raf.readFully(sizeHeaderBytes)
                    val blockSizeHeader = ByteBuffer.wrap(sizeHeaderBytes).order(ByteOrder.LITTLE_ENDIAN).getLong(0)
                    if (blockSizeHeader != blockSizeFooter) return@use

                    val pairsSize = blockSizeFooter - SIG_BLOCK_FOOTER_SIZE
                    if (pairsSize <= 0L || pairsSize > 16L * 1024L * 1024L) return@use

                    val pairsBytes = ByteArray(pairsSize.toInt())
                    raf.readFully(pairsBytes)
                    val pairsBuf = ByteBuffer.wrap(pairsBytes).order(ByteOrder.LITTLE_ENDIAN)
                    var pos = 0
                    while (pos + 12 <= pairsBytes.size) {
                        val entryLen = pairsBuf.getLong(pos)
                        pos += 8
                        if (entryLen < 4L || entryLen > (pairsBytes.size - pos).toLong()) break
                        val id = pairsBuf.getInt(pos)
                        when (id) {
                            APK_SIG_V2_ID -> schemes.add("v2")
                            APK_SIG_V3_ID -> schemes.add("v3")
                            APK_SIG_V31_ID -> schemes.add("v3.1")
                        }
                        pos += entryLen.toInt()
                    }
                }
            }
            if (File("${apkFile.path}.idsig").exists()) {
                schemes.add("v4")
            }
        }
        return schemes.toList()
    }

    internal fun findUnalignedStored64BitLibs(apkFile: File): Set<String> {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead()) return emptySet()
        val unaligned = mutableSetOf<String>()
        runCatching {
            RandomAccessFile(apkFile, "r").use { raf ->
                val eocd = findEocd(raf) ?: return@use
                var pos = eocd.cdOffset
                val cdEnd = eocd.cdOffset + eocd.cdSize
                val cdFixed = ByteArray(46)
                val localFixed = ByteArray(30)

                repeat(eocd.entryCount) {
                    if (pos + 46L > cdEnd) return@use
                    raf.seek(pos)
                    raf.readFully(cdFixed)
                    val cdBuf = ByteBuffer.wrap(cdFixed).order(ByteOrder.LITTLE_ENDIAN)
                    if (cdBuf.getInt(0) != CD_HEADER_SIG) return@use

                    val method = cdBuf.getShort(10).toInt() and 0xFFFF
                    val nameLen = cdBuf.getShort(28).toInt() and 0xFFFF
                    val extraLen = cdBuf.getShort(30).toInt() and 0xFFFF
                    val commentLen = cdBuf.getShort(32).toInt() and 0xFFFF
                    val localHeaderOffset = cdBuf.getInt(42).toLong() and 0xFFFFFFFFL

                    if (method == 0 && nameLen in 1..1024 && pos + 46L + nameLen <= cdEnd) {
                        val nameBytes = ByteArray(nameLen)
                        raf.readFully(nameBytes)
                        val name = String(nameBytes, Charsets.UTF_8)
                        if (name.endsWith(".so") && BIT_64_PREFIXES.any { name.startsWith(it) }) {
                            if (localHeaderOffset + 30L <= raf.length()) {
                                raf.seek(localHeaderOffset)
                                raf.readFully(localFixed)
                                val lhBuf = ByteBuffer.wrap(localFixed).order(ByteOrder.LITTLE_ENDIAN)
                                if (lhBuf.getInt(0) == LOCAL_HEADER_SIG) {
                                    val lhNameLen = lhBuf.getShort(26).toInt() and 0xFFFF
                                    val lhExtraLen = lhBuf.getShort(28).toInt() and 0xFFFF
                                    val dataOffset = localHeaderOffset + 30L + lhNameLen + lhExtraLen
                                    if (dataOffset % PAGE_SIZE_16KB != 0L) {
                                        unaligned.add(name)
                                    }
                                }
                            }
                        }
                    }
                    pos += 46L + nameLen + extraLen + commentLen
                }
            }
        }
        return unaligned
    }

    internal fun parseAgpVersion(propertiesText: String): String? {
        propertiesText.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("androidGradlePluginVersion=")) {
                return trimmed.substringAfter('=').trim().takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    internal fun prettifyMetaInfVersionName(entryName: String): String {
        val raw = entryName
            .removePrefix("META-INF/")
            .removeSuffix(".version")
            .trim()
        val lower = raw.lowercase(Locale.US)
        return when {
            lower == "com.google.android.material_material" -> "Material Components"
            lower.startsWith("androidx.compose.material3_") -> "Compose Material3"
            lower.startsWith("androidx.compose.foundation_") -> "Compose Foundation"
            lower.startsWith("androidx.compose.ui_") -> "Compose UI"
            lower.startsWith("androidx.compose.runtime_") -> "Compose Runtime"
            lower.startsWith("androidx.room_") -> "Room"
            lower.startsWith("androidx.work_") -> "WorkManager"
            lower.startsWith("androidx.lifecycle_") -> "Lifecycle"
            lower.startsWith("androidx.navigation_") -> "Navigation"
            lower.startsWith("androidx.datastore_") -> "DataStore"
            lower.startsWith("androidx.camera_") -> "CameraX"
            lower.startsWith("androidx.media3_") -> "Media3"
            lower.startsWith("androidx.core_") -> "AndroidX Core"
            lower.startsWith("androidx.activity_") -> "Activity"
            lower.startsWith("androidx.fragment_") -> "Fragment"
            lower.startsWith("androidx.appcompat_") -> "AppCompat"
            lower.startsWith("androidx.recyclerview_") -> "RecyclerView"
            lower.startsWith("androidx.biometric_") -> "Biometric"
            lower.startsWith("androidx.browser_") -> "Browser Tabs"
            lower.startsWith("com.google.firebase_") -> "Firebase " + raw.substringAfter('_').replace('-', ' ').titleCase()
            lower.contains('_') -> raw.substringAfter('_').replace('-', ' ').titleCase()
            else -> raw.replace('.', ' ').replace('-', ' ').titleCase()
        }
    }

    private fun String.titleCase(): String = split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }
}
