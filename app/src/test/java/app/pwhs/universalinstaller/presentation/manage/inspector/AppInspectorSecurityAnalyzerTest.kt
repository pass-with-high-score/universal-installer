package app.pwhs.universalinstaller.presentation.manage.inspector

import app.pwhs.universalinstaller.domain.model.TrackerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AppInspectorSecurityAnalyzerTest {

    private fun buildSyntheticElf64(alignValues: LongArray, extraGap: Int = 0): ByteArray {
        val ehdrSize = 64
        val phEntSize = 56
        val phOff = ehdrSize + extraGap
        val totalSize = phOff + alignValues.size * phEntSize
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        buf.put(0, 0x7F.toByte())
        buf.put(1, 'E'.code.toByte())
        buf.put(2, 'L'.code.toByte())
        buf.put(3, 'F'.code.toByte())
        buf.put(4, 2.toByte()) // ELFCLASS64
        buf.put(5, 1.toByte()) // ELFDATA2LSB

        buf.putLong(32, phOff.toLong())
        buf.putShort(54, phEntSize.toShort())
        buf.putShort(56, alignValues.size.toShort())

        alignValues.forEachIndexed { idx, align ->
            val offset = phOff + idx * phEntSize
            buf.putInt(offset, 1) // PT_LOAD
            buf.putLong(offset + 48, align)
        }
        return buf.array()
    }

    @Test
    fun inspectElf64MinLoadAlign_detects16KbAnd4KbAlignment() {
        val aligned16k = buildSyntheticElf64(longArrayOf(0x4000L, 0x10000L), extraGap = 16)
        assertEquals(
            16384L,
            AppInspectorSecurityAnalyzer.inspectElf64MinLoadAlign(ByteArrayInputStream(aligned16k)),
        )

        val aligned4k = buildSyntheticElf64(longArrayOf(0x4000L, 0x1000L))
        assertEquals(
            4096L,
            AppInspectorSecurityAnalyzer.inspectElf64MinLoadAlign(ByteArrayInputStream(aligned4k)),
        )
    }

    @Test
    fun inspectElf64MinLoadAlign_returnsNullForNonElfAndElf32() {
        val notElf = "not an elf binary at all, just padding bytes to reach sixty-four bytes!!".toByteArray()
        assertNull(AppInspectorSecurityAnalyzer.inspectElf64MinLoadAlign(ByteArrayInputStream(notElf)))

        val elf32 = buildSyntheticElf64(longArrayOf(0x4000L)).also { it[4] = 1.toByte() }
        assertNull(AppInspectorSecurityAnalyzer.inspectElf64MinLoadAlign(ByteArrayInputStream(elf32)))
    }

    @Test
    fun detectTechStack_recognizesCommonFrameworksAndLibraries() {
        val flutterEntries = listOf("lib/arm64-v8a/libflutter.so", "assets/flutter_assets/kernel_blob.bin")
        val flutterNames = AppInspectorSecurityAnalyzer.detectTechStack(flutterEntries).map { it.name }
        assertTrue(flutterNames.contains("Flutter"))
        assertTrue(flutterNames.contains("Native C/C++ (NDK)"))

        val rnEntries = listOf("assets/index.android.bundle", "lib/arm64-v8a/libhermes.so")
        val rnNames = AppInspectorSecurityAnalyzer.detectTechStack(rnEntries).map { it.name }
        assertTrue(rnNames.contains("React Native"))
        assertTrue(rnNames.contains("Hermes JS"))

        val unityEntries = listOf("lib/arm64-v8a/libunity.so", "assets/bin/Data/globalgamemanagers")
        assertTrue(AppInspectorSecurityAnalyzer.detectTechStack(unityEntries).any { it.name == "Unity" })

        val composeEntries = listOf(
            "META-INF/androidx.compose.runtime_runtime.version",
            "kotlin/kotlin.kotlin_builtins",
            "firebase-analytics.properties",
        )
        val composeNames = AppInspectorSecurityAnalyzer.detectTechStack(composeEntries).map { it.name }
        assertTrue(composeNames.contains("Jetpack Compose"))
        assertTrue(composeNames.contains("Kotlin"))
        assertTrue(composeNames.contains("Firebase"))
    }

    @Test
    fun computeFileDigests_matchesKnownSha256AndMd5() {
        val temp = File.createTempFile("digest_test", ".bin")
        try {
            temp.writeText("universal-installer")
            val (sha256, md5) = AppInspectorSecurityAnalyzer.computeFileDigests(temp)
            assertEquals("a2bcd363ea0ef6f16fc37404716e16f097fc6238010d93d74082540b4409140f", sha256)
            assertEquals("e944bce889561f3e3478e6002b2efa6c", md5)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun detectSigningSchemes_readsV2AndV3FromApkSigBlock() {
        val temp = File.createTempFile("sig_test", ".apk")
        try {
            // Pair 1: v2 (0x7109871a) with 4 bytes payload
            // Pair 2: v3 (0xf05368c0) with 4 bytes payload
            val pairs = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
                putLong(8L)
                putInt(0x7109871a)
                putInt(0)
                putLong(8L)
                putInt(0xf05368c0.toInt())
                putInt(0)
            }.array()
            val blockSize = (pairs.size + 24).toLong()
            val sigBlock = ByteBuffer.allocate(pairs.size + 32).order(ByteOrder.LITTLE_ENDIAN).apply {
                putLong(blockSize)
                put(pairs)
                putLong(blockSize)
                put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
            }.array()

            val cdOffset = sigBlock.size
            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0x06054b50)
                putShort(0) // disk
                putShort(0) // cd disk
                putShort(0) // entries on disk
                putShort(0) // total entries
                putInt(0) // cd size
                putInt(cdOffset) // cd offset
                putShort(0) // comment len
            }.array()

            temp.writeBytes(sigBlock + eocd)
            val schemes = ApkBinaryMetadataReader.detectSigningSchemes(temp, hasV1JarSignature = true)
            assertEquals(listOf("v1", "v2", "v3"), schemes)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun findUnalignedStored64BitLibs_flagsOnlyMisalignedEntries() {
        val temp = File.createTempFile("align_test", ".apk")
        try {
            val out = ByteArrayOutputStream()
            val cdEntries = mutableListOf<ByteArray>()

            fun addStoredEntry(name: String, extraLen: Int, payload: ByteArray) {
                val localOffset = out.size()
                val nameBytes = name.toByteArray(Charsets.UTF_8)
                val lh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x04034b50)
                    putShort(20)
                    putShort(0)
                    putShort(0) // STORED
                    putShort(0)
                    putShort(0)
                    putInt(0)
                    putInt(payload.size)
                    putInt(payload.size)
                    putShort(nameBytes.size.toShort())
                    putShort(extraLen.toShort())
                }.array()
                out.write(lh)
                out.write(nameBytes)
                if (extraLen > 0) out.write(ByteArray(extraLen))
                out.write(payload)

                val cd = ByteBuffer.allocate(46 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x02014b50)
                    putShort(20)
                    putShort(20)
                    putShort(0)
                    putShort(0) // STORED
                    putShort(0)
                    putShort(0)
                    putInt(0)
                    putInt(payload.size)
                    putInt(payload.size)
                    putShort(nameBytes.size.toShort())
                    putShort(0)
                    putShort(0)
                    putShort(0)
                    putShort(0)
                    putInt(0)
                    putInt(localOffset)
                    put(nameBytes)
                }.array()
                cdEntries.add(cd)
            }

            // First entry: align data offset to exact multiple of 16384
            val goodName = "lib/arm64-v8a/libgood.so"
            val goodExtra = 16384 - (30 + goodName.length)
            addStoredEntry(goodName, goodExtra, byteArrayOf(1, 2, 3, 4))

            // Second entry: unaligned data offset
            val badName = "lib/arm64-v8a/libbad.so"
            addStoredEntry(badName, 0, byteArrayOf(5, 6, 7, 8))

            val cdOffset = out.size()
            cdEntries.forEach { out.write(it) }
            val cdSize = out.size() - cdOffset
            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0x06054b50)
                putShort(0)
                putShort(0)
                putShort(cdEntries.size.toShort())
                putShort(cdEntries.size.toShort())
                putInt(cdSize)
                putInt(cdOffset)
                putShort(0)
            }.array()
            out.write(eocd)
            temp.writeBytes(out.toByteArray())

            val unaligned = ApkBinaryMetadataReader.findUnalignedStored64BitLibs(temp)
            assertEquals(setOf("lib/arm64-v8a/libbad.so"), unaligned)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun parseAgpVersion_andPrettifyMetaInfName() {
        val props = "appMetadataVersion=1.1\nandroidGradlePluginVersion=8.7.2\n"
        assertEquals("8.7.2", ApkBinaryMetadataReader.parseAgpVersion(props))
        assertEquals("Compose Material3", ApkBinaryMetadataReader.prettifyMetaInfVersionName("META-INF/androidx.compose.material3_material3.version"))
        assertEquals("Room", ApkBinaryMetadataReader.prettifyMetaInfVersionName("META-INF/androidx.room_room-runtime.version"))
    }

    @Test
    fun ruleCatalog_matchesNativeAndComponentRules() {
        val json = """
            {
              "native": [
                { "pattern": "libflutter.so", "name": "Flutter", "category": "Framework", "desc": "Flutter engine", "isRisk": false },
                { "pattern": "libjiagu*.so", "name": "360 Jiagu Packer", "category": "Packer", "desc": "Packer", "isRisk": true }
              ],
              "components": [
                { "prefix": "androidx.work.", "name": "WorkManager", "category": "Jetpack", "desc": "Scheduler", "isRisk": false }
              ]
            }
        """.trimIndent()
        val parsed = InspectorRuleCatalog.parseRulesJson(ByteArrayInputStream(json.toByteArray()))
        assertEquals("Flutter", InspectorRuleCatalog.matchNativeLib(parsed, "libflutter.so")?.name)
        val packer = InspectorRuleCatalog.matchNativeLib(parsed, "libjiagu_a64.so")
        assertEquals("360 Jiagu Packer", packer?.name)
        assertTrue(packer?.isTrackerOrAd == true)
        assertEquals(
            "WorkManager",
            InspectorRuleCatalog.matchComponentRule(parsed, "androidx.work.impl.WorkManagerInitializer")?.name,
        )
    }

    @Test
    fun reportFormatter_includesCoreSections() {
        val state = AppInspectorUiState(
            isLoading = false,
            overview = AppTechnicalOverview(
                appName = "Sample App",
                packageName = "com.example.sample",
                versionName = "1.2.3",
                versionCode = 42,
                minSdk = 24,
                targetSdk = 35,
                compileSdk = 35,
                uid = 10123,
                isSystemApp = false,
                isDebuggable = false,
                enabled = true,
                abis = listOf("arm64-v8a"),
                is32BitOnly = false,
                sourceDir = "/data/app/base.apk",
                dataDir = "/data/data/com.example.sample",
                totalApkBytes = 5_000_000L,
                firstInstallTime = 1L,
                lastUpdateTime = 2L,
                installerPackage = "com.android.vending",
                initiatingPackage = null,
                originatingPackage = null,
            ),
            securityAnalysis = AppSecurityAnalysis(
                apkSha256 = "deadbeef",
                apkMd5 = "cafebabe",
                dexCount = 2,
                nativeLibCount = 1,
                trackers = listOf(TrackerInfo(1, "Demo Tracker", listOf("Analytics"))),
                detectedTech = listOf(DetectedTech("Flutter", TechCategory.Framework)),
                pageAlignment = PageAlignmentResult(PageAlignmentStatus.Compatible, checked64BitLibCount = 1),
                buildMetadata = ApkBuildMetadata(agpVersion = "8.7.2", signingSchemes = listOf("v2", "v3")),
            ),
        )
        val report = InspectorReportFormatter.formatMarkdownReport(state)
        assertTrue(report.contains("com.example.sample"))
        assertTrue(report.contains("deadbeef"))
        assertTrue(report.contains("v2, v3"))
        assertTrue(report.contains("Demo Tracker"))
    }
}
