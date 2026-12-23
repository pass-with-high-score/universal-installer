package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.TrackerInfo
import app.pwhs.universalinstaller.domain.scanner.DexTrackerScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

internal object AppInspectorSecurityAnalyzer {

    private const val PAGE_SIZE_16KB = 16384L
    private const val ELF_HEADER_SIZE = 64
    private const val ELF_CLASS_64 = 2
    private const val ELF_DATA_LSB = 1
    private const val PT_LOAD = 1
    private const val MIN_PHENTSIZE = 56
    private const val MAX_PHNUM = 1024
    private const val MAX_PHOFF = 16L * 1024L * 1024L
    private const val DIGEST_BUFFER_SIZE = 64 * 1024

    private val BIT_64_PREFIXES = arrayOf("lib/arm64-v8a/", "lib/x86_64/")

    suspend fun analyze(
        context: Context,
        splits: List<SplitApkItem>,
        baseApkPath: String,
        abis: List<String>,
        is32BitOnly: Boolean,
        extractNativeLibs: Boolean = true,
        onProgress: (Float, Int) -> Unit = { _, _ -> },
    ): AppSecurityAnalysis = withContext(Dispatchers.IO) {
        val baseFile = File(baseApkPath)
        onProgress(0.42f, R.string.inspector_loading_checksums)
        val (sha256, md5) = computeFileDigests(baseFile)
        onProgress(0.58f, R.string.inspector_loading_splits)

        var dexCount = 0
        var nativeLibCount = 0
        var checked64BitLibCount = 0
        var dexBytes = 0L
        var nativeBytes = 0L
        var resourcesBytes = 0L
        var assetsBytes = 0L
        var otherBytes = 0L
        var hasV1JarSignature = false
        var agpVersion: String? = null
        val versionMap = LinkedHashMap<String, String>()
        val unalignedLibs = mutableListOf<UnalignedLibInfo>()
        val nativeLibDetails = mutableListOf<NativeLibDetail>()
        val relevantEntries = mutableSetOf<String>()
        val splitsWithDex = mutableListOf<File>()

        for (split in splits) {
            val file = File(split.path)
            if (!file.exists() || !file.canRead()) continue
            val isBaseSplit = split.category == SplitCategory.Base || file.absolutePath == baseFile.absolutePath
            val unalignedStored = if (!extractNativeLibs) {
                ApkBinaryMetadataReader.findUnalignedStored64BitLibs(file)
            } else emptySet()
            var hasDex = false
            runCatching {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name

                        if (!entry.isDirectory) {
                            val entryBytes = entry.compressedSize.takeIf { it > 0L } ?: entry.size.coerceAtLeast(0L)
                            when {
                                name.startsWith("classes") && name.endsWith(".dex") && !name.contains('/') -> dexBytes += entryBytes
                                name.startsWith("lib/") && name.endsWith(".so") -> nativeBytes += entryBytes
                                name == "resources.arsc" || name.startsWith("res/") -> resourcesBytes += entryBytes
                                name.startsWith("assets/") -> assetsBytes += entryBytes
                                else -> otherBytes += entryBytes
                            }
                        }

                        if (isBaseSplit && !hasV1JarSignature && name.startsWith("META-INF/")) {
                            val upper = name.uppercase(Locale.US)
                            if (upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC")) {
                                hasV1JarSignature = true
                            }
                        }

                        if (isBaseSplit && agpVersion == null &&
                            name == "META-INF/com/android/build/gradle/app-metadata.properties"
                        ) {
                            agpVersion = runCatching {
                                zip.getInputStream(entry).bufferedReader().use {
                                    ApkBinaryMetadataReader.parseAgpVersion(it.readText())
                                }
                            }.getOrNull()
                        }

                        if (isBaseSplit && name.startsWith("META-INF/") && name.endsWith(".version") &&
                            entry.size in 1L..100L
                        ) {
                            val ver = runCatching {
                                zip.getInputStream(entry).bufferedReader().use { it.readText().trim() }
                            }.getOrNull()
                            if (!ver.isNullOrBlank() && ver.length <= 32) {
                                val prettyName = ApkBinaryMetadataReader.prettifyMetaInfVersionName(name)
                                versionMap.putIfAbsent(prettyName, ver)
                            }
                        }

                        if (name.startsWith("classes") && name.endsWith(".dex") && !name.contains('/')) {
                            dexCount++
                            hasDex = true
                        }

                        if (isRelevantForTechDetection(name)) {
                            relevantEntries.add(name)
                        }

                        if (name.startsWith("lib/") && name.endsWith(".so")) {
                            nativeLibCount++
                            val abi = name.removePrefix("lib/").substringBefore('/')
                            val libName = name.substringAfterLast('/')
                            val is64 = BIT_64_PREFIXES.any { name.startsWith(it) }
                            var minAlign: Long? = null
                            var zipAligned = true
                            if (is64) {
                                checked64BitLibCount++
                                minAlign = runCatching {
                                    zip.getInputStream(entry).use { inspectElf64MinLoadAlign(it) }
                                }.getOrNull()
                                zipAligned = name !in unalignedStored
                                if ((minAlign != null && minAlign < PAGE_SIZE_16KB) || !zipAligned) {
                                    unalignedLibs.add(
                                        UnalignedLibInfo(
                                            name = libName,
                                            abi = abi,
                                            alignBytes = minAlign,
                                            zipAligned16Kb = zipAligned,
                                        )
                                    )
                                }
                            }
                            nativeLibDetails.add(
                                NativeLibDetail(
                                    name = libName,
                                    abi = abi,
                                    sizeBytes = entry.size.coerceAtLeast(0L),
                                    elfAlignBytes = minAlign,
                                    zipAligned16Kb = zipAligned,
                                    tag = InspectorRuleCatalog.matchNativeLib(context, libName),
                                )
                            )
                        }
                    }
                }
            }
            if (hasDex) {
                splitsWithDex.add(file)
            }
        }

        onProgress(0.78f, R.string.inspector_loading_trackers)
        val trackersById = LinkedHashMap<Int, TrackerInfo>()
        for (dexSplit in splitsWithDex) {
            val found = runCatching { DexTrackerScanner.scanApk(dexSplit, context) }.getOrDefault(emptyList())
            for (tracker in found) {
                trackersById.putIfAbsent(tracker.id, tracker)
            }
        }
        onProgress(0.95f, R.string.inspector_loading_finalizing)

        val sortedUnaligned = unalignedLibs
            .distinctBy { "${it.abi}|${it.name}" }
            .sortedWith(compareBy<UnalignedLibInfo> { it.abi }.thenBy { it.name.lowercase(Locale.US) })

        val sortedNativeLibs = nativeLibDetails
            .distinctBy { "${it.abi}|${it.name}" }
            .sortedByDescending { it.sizeBytes }

        val alignmentStatus = when {
            checked64BitLibCount > 0 -> {
                if (sortedUnaligned.isEmpty()) PageAlignmentStatus.Compatible
                else PageAlignmentStatus.Incompatible
            }
            is32BitOnly -> PageAlignmentStatus.Bit32Only
            abis.isEmpty() && nativeLibCount == 0 -> PageAlignmentStatus.ArchIndependent
            else -> PageAlignmentStatus.Unknown
        }

        val signingSchemes = ApkBinaryMetadataReader.detectSigningSchemes(baseFile, hasV1JarSignature)
        val libraryVersions = versionMap.entries
            .map { LibraryVersionInfo(name = it.key, version = it.value) }
            .sortedBy { it.name.lowercase(Locale.US) }

        AppSecurityAnalysis(
            apkSha256 = sha256,
            apkMd5 = md5,
            dexCount = dexCount,
            nativeLibCount = nativeLibCount,
            trackers = trackersById.values.sortedBy { it.name.lowercase(Locale.US) },
            detectedTech = detectTechStack(relevantEntries),
            pageAlignment = PageAlignmentResult(
                status = alignmentStatus,
                checked64BitLibCount = checked64BitLibCount,
                unalignedLibs = sortedUnaligned,
            ),
            nativeLibs = sortedNativeLibs,
            buildMetadata = ApkBuildMetadata(
                agpVersion = agpVersion,
                signingSchemes = signingSchemes,
                libraryVersions = libraryVersions,
            ),
            sizeBreakdown = ApkSizeBreakdown(
                dexBytes = dexBytes,
                nativeBytes = nativeBytes,
                resourcesBytes = resourcesBytes,
                assetsBytes = assetsBytes,
                otherBytes = otherBytes,
            ),
        )
    }

    internal fun computeFileDigests(file: File): Pair<String, String> {
        if (!file.exists() || !file.isFile || !file.canRead()) return "" to ""
        return runCatching {
            val shaDigest = MessageDigest.getInstance("SHA-256")
            val md5Digest = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(DIGEST_BUFFER_SIZE)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    shaDigest.update(buffer, 0, read)
                    md5Digest.update(buffer, 0, read)
                }
            }
            shaDigest.digest().toHexLower() to md5Digest.digest().toHexLower()
        }.getOrDefault("" to "")
    }

    internal fun inspectElf64MinLoadAlign(stream: InputStream): Long? {
        val header = ByteArray(ELF_HEADER_SIZE)
        if (!readFully(stream, header, 0, ELF_HEADER_SIZE)) return null

        // Verify ELF magic: 0x7F 'E' 'L' 'F'
        if (header[0] != 0x7F.toByte() ||
            header[1] != 'E'.code.toByte() ||
            header[2] != 'L'.code.toByte() ||
            header[3] != 'F'.code.toByte()
        ) {
            return null
        }

        // Only 64-bit little-endian ELF binaries
        if (header[4].toInt() != ELF_CLASS_64 || header[5].toInt() != ELF_DATA_LSB) return null

        val ehdr = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val ePhoff = ehdr.getLong(32)
        val ePhentsize = ehdr.getShort(54).toInt() and 0xFFFF
        val ePhnum = ehdr.getShort(56).toInt() and 0xFFFF

        if (ePhentsize < MIN_PHENTSIZE || ePhnum !in 1..MAX_PHNUM || ePhoff < ELF_HEADER_SIZE || ePhoff >= MAX_PHOFF) {
            return null
        }

        val skipBytes = ePhoff - ELF_HEADER_SIZE
        if (!skipFully(stream, skipBytes)) return null

        val tableSize = ePhentsize * ePhnum
        val phTable = ByteArray(tableSize)
        if (!readFully(stream, phTable, 0, tableSize)) return null

        val phBuf = ByteBuffer.wrap(phTable).order(ByteOrder.LITTLE_ENDIAN)
        var minAlign: Long? = null
        for (i in 0 until ePhnum) {
            val offset = i * ePhentsize
            val pType = phBuf.getInt(offset)
            if (pType == PT_LOAD) {
                val pAlign = phBuf.getLong(offset + 48)
                if (pAlign > 0L && (minAlign == null || pAlign < minAlign)) {
                    minAlign = pAlign
                }
            }
        }
        return minAlign
    }

    internal fun detectTechStack(entryNames: Collection<String>): List<DetectedTech> {
        val detected = linkedSetOf<DetectedTech>()
        var hasNativeLib = false

        for (rawName in entryNames) {
            val lower = rawName.lowercase(Locale.US)
            val fileName = lower.substringAfterLast('/')

            if (lower.startsWith("lib/") && lower.endsWith(".so")) {
                hasNativeLib = true
            }

            // Frameworks
            if (fileName == "libflutter.so" || lower.startsWith("assets/flutter_assets/")) {
                detected.add(DetectedTech("Flutter", TechCategory.Framework))
            }
            if (fileName == "libreactnative.so" || fileName == "libreactnativejni.so" || lower == "assets/index.android.bundle") {
                detected.add(DetectedTech("React Native", TechCategory.Framework))
            }
            if (fileName == "libhermes.so") {
                detected.add(DetectedTech("Hermes JS", TechCategory.Framework))
            }
            if (fileName == "libunity.so" || lower.startsWith("assets/bin/data/")) {
                detected.add(DetectedTech("Unity", TechCategory.Framework))
            }
            if (fileName == "libue4.so" || fileName == "libunreal.so") {
                detected.add(DetectedTech("Unreal Engine", TechCategory.Framework))
            }
            if (fileName == "libgodot_android.so") {
                detected.add(DetectedTech("Godot", TechCategory.Framework))
            }
            if (fileName == "libcocos.so" || fileName == "libcocos2djs.so" || fileName == "libcocos2dcpp.so") {
                detected.add(DetectedTech("Cocos2d", TechCategory.Framework))
            }
            if (fileName == "libmonodroid.so" || fileName == "libxamarin-app.so" || (lower.startsWith("assemblies/") && lower.endsWith(".dll"))) {
                detected.add(DetectedTech("Xamarin / .NET MAUI", TechCategory.Framework))
            }
            if (lower == "assets/www/cordova.js" || lower.endsWith("capacitor.config.json")) {
                detected.add(DetectedTech("Capacitor / Cordova", TechCategory.Framework))
            }
            if (lower.startsWith("meta-inf/androidx.compose.")) {
                detected.add(DetectedTech("Jetpack Compose", TechCategory.Framework))
            }

            // Languages
            if (lower.startsWith("kotlin/") || lower.endsWith(".kotlin_module")) {
                detected.add(DetectedTech("Kotlin", TechCategory.Language))
            }

            // Libraries
            if (lower.startsWith("meta-inf/com.google.android.material_") || lower.contains("androidx.compose.material3")) {
                detected.add(DetectedTech("Material Design", TechCategory.Library))
            }
            if ((fileName.startsWith("firebase-") && lower.endsWith(".properties")) || lower.startsWith("meta-inf/com.google.firebase_")) {
                detected.add(DetectedTech("Firebase", TechCategory.Library))
            }
            if (lower.startsWith("okhttp3/internal/publicsuffix/") || lower.startsWith("meta-inf/okhttp")) {
                detected.add(DetectedTech("OkHttp", TechCategory.Library))
            }
            if (lower.startsWith("meta-inf/androidx.room_")) {
                detected.add(DetectedTech("Room", TechCategory.Library))
            }
            if (fileName == "libsentry.so" || lower.startsWith("meta-inf/io.sentry")) {
                detected.add(DetectedTech("Sentry", TechCategory.Library))
            }
            if (fileName == "libsqlcipher.so") {
                detected.add(DetectedTech("SQLCipher", TechCategory.Library))
            }
            if (fileName == "librealm-jni.so") {
                detected.add(DetectedTech("Realm", TechCategory.Library))
            }

            // Native engines
            if (fileName.contains("libtensorflowlite")) {
                detected.add(DetectedTech("TensorFlow Lite", TechCategory.Native))
            }
            if (fileName.contains("libonnxruntime")) {
                detected.add(DetectedTech("ONNX Runtime", TechCategory.Native))
            }
            if (fileName.contains("libopencv_")) {
                detected.add(DetectedTech("OpenCV", TechCategory.Native))
            }
            if (fileName.contains("libffmpeg") || fileName.contains("libavcodec")) {
                detected.add(DetectedTech("FFmpeg", TechCategory.Native))
            }
        }

        if (hasNativeLib) {
            detected.add(DetectedTech("Native C/C++ (NDK)", TechCategory.Language))
        }

        return detected.sortedWith(compareBy<DetectedTech> { it.category.ordinal }.thenBy { it.name })
    }

    private fun isRelevantForTechDetection(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower.startsWith("lib/") && lower.endsWith(".so") ||
            lower.startsWith("meta-inf/") ||
            lower.startsWith("assets/flutter_assets/") ||
            lower == "assets/index.android.bundle" ||
            lower.startsWith("assets/bin/data/") ||
            lower.startsWith("assemblies/") && lower.endsWith(".dll") ||
            lower == "assets/www/cordova.js" ||
            lower.endsWith("capacitor.config.json") ||
            lower.startsWith("kotlin/") ||
            lower.endsWith(".kotlin_module") ||
            (lower.endsWith(".properties") && lower.contains("firebase-")) ||
            lower.startsWith("okhttp3/internal/publicsuffix/")
    }

    private fun readFully(stream: InputStream, dest: ByteArray, offset: Int, length: Int): Boolean {
        var totalRead = 0
        while (totalRead < length) {
            val read = stream.read(dest, offset + totalRead, length - totalRead)
            if (read <= 0) return false
            totalRead += read
        }
        return true
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long): Boolean {
        var remaining = bytesToSkip
        val scratch = ByteArray(1024)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val toRead = minOf(remaining, scratch.size.toLong()).toInt()
                val read = stream.read(scratch, 0, toRead)
                if (read <= 0) return false
                remaining -= read
            }
        }
        return true
    }

    private fun ByteArray.toHexLower(): String = joinToString("") { "%02x".format(it) }
}
