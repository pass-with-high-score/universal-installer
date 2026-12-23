package app.pwhs.core.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BundleAndManifestFallbackTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parseInfoJson reads apkm metadata`() {
        val json = """
            {
                "apkm_version": 5,
                "apk_title": "Google Antigravity 2026.12.18",
                "app_name": "Google Antigravity",
                "release_version": "2026.12.18.1048586977",
                "versioncode": "1000000144",
                "pname": "com.google.android.apps.antigravity",
                "min_api": "34"
            }
        """.trimIndent()

        val meta = BundleArchiveFallbackReader.parseInfoJson(json)
        assertNotNull(meta)
        assertEquals("Google Antigravity", meta?.appName)
        assertEquals("com.google.android.apps.antigravity", meta?.packageName)
        assertEquals("2026.12.18.1048586977", meta?.versionName)
        assertEquals(1000000144L, meta?.versionCode)
        assertEquals(34, meta?.minSdk)
    }

    @Test
    fun `parseXapkManifestJson reads xapk metadata`() {
        val json = """
            {
                "package_name": "com.example.xapk",
                "name": "Example XAPK",
                "version_name": "2.1.0",
                "version_code": "210",
                "min_sdk_version": "26",
                "target_sdk_version": "35"
            }
        """.trimIndent()

        val meta = BundleArchiveFallbackReader.parseXapkManifestJson(json)
        assertNotNull(meta)
        assertEquals("Example XAPK", meta?.appName)
        assertEquals("com.example.xapk", meta?.packageName)
        assertEquals(26, meta?.minSdk)
        assertEquals(35, meta?.targetSdk)
    }

    @Test
    fun `readBundleMetadata reads info json from synthetic apkm zip`() {
        val apkm = tempFolder.newFile("sample.apkm")
        val infoJson = """
            {"app_name":"Sample App","pname":"com.sample.app","release_version":"1.0","versioncode":"10","min_api":"34"}
        """.trimIndent()
        ZipOutputStream(FileOutputStream(apkm)).use { zos ->
            zos.putNextEntry(ZipEntry("info.json"))
            zos.write(infoJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val meta = BundleArchiveFallbackReader.readBundleMetadata(apkm)
        assertNotNull(meta)
        assertEquals("Sample App", meta?.appName)
        assertEquals("com.sample.app", meta?.packageName)
        assertEquals(34, meta?.minSdk)
    }

    @Test
    fun `parseBinaryXml extracts manifest sdk permissions and label`() {
        val axml = buildTestAxml()
        val parsed = ApkManifestFallbackParser.parseBinaryXml(axml)
        assertNotNull(parsed)
        assertEquals("com.google.android.apps.antigravity", parsed?.packageName)
        assertEquals("2026.12.18", parsed?.versionName)
        assertEquals(1000000144L, parsed?.versionCode)
        assertEquals(34, parsed?.minSdk)
        assertEquals(37, parsed?.targetSdk)
        assertEquals(37, parsed?.compileSdk)
        assertEquals("Antigravity", parsed?.appLabel)
        assertTrue(parsed?.permissions?.contains("android.permission.INTERNET") == true)
    }

    private fun buildTestAxml(): ByteArray {
        val strings = listOf(
            "manifest",
            "package",
            "com.google.android.apps.antigravity",
            "versionCode",
            "versionName",
            "2026.12.18",
            "compileSdkVersion",
            "uses-sdk",
            "minSdkVersion",
            "targetSdkVersion",
            "uses-permission",
            "name",
            "android.permission.INTERNET",
            "application",
            "label",
            "Antigravity",
        )
        fun idx(s: String) = strings.indexOf(s)

        val strPool = buildUtf16StringPool(strings)
        val body = ByteArrayOutputStream()
        body.write(strPool)
        body.write(
            startElement(
                idx("manifest"),
                listOf(
                    Attr(idx("package"), idx("com.google.android.apps.antigravity"), 0x03, idx("com.google.android.apps.antigravity")),
                    Attr(idx("versionCode"), -1, 0x10, 1000000144),
                    Attr(idx("versionName"), idx("2026.12.18"), 0x03, idx("2026.12.18")),
                    Attr(idx("compileSdkVersion"), -1, 0x10, 37),
                ),
            )
        )
        body.write(
            startElement(
                idx("uses-sdk"),
                listOf(
                    Attr(idx("minSdkVersion"), -1, 0x10, 34),
                    Attr(idx("targetSdkVersion"), -1, 0x10, 37),
                ),
            )
        )
        body.write(
            startElement(
                idx("uses-permission"),
                listOf(
                    Attr(idx("name"), idx("android.permission.INTERNET"), 0x03, idx("android.permission.INTERNET")),
                ),
            )
        )
        body.write(
            startElement(
                idx("application"),
                listOf(
                    Attr(idx("label"), idx("Antigravity"), 0x03, idx("Antigravity")),
                ),
            )
        )

        val bodyBytes = body.toByteArray()
        val totalSize = 8 + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(0x0003)
        out.putShort(8)
        out.putInt(totalSize)
        out.put(bodyBytes)
        return out.array()
    }

    private data class Attr(val nameIdx: Int, val rawValueIdx: Int, val type: Int, val data: Int)

    private fun startElement(elemNameIdx: Int, attrs: List<Attr>): ByteArray {
        val chunkSize = 36 + attrs.size * 20
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0102)
        buf.putShort(16)
        buf.putInt(chunkSize)
        buf.putInt(1) // lineNumber
        buf.putInt(-1) // comment
        buf.putInt(-1) // ns
        buf.putInt(elemNameIdx)
        buf.putShort(20) // attrStart relative to pos+16
        buf.putShort(20) // attrSize
        buf.putShort(attrs.size.toShort())
        buf.putShort(0) // idIndex
        buf.putShort(0) // classIndex
        buf.putShort(0) // styleIndex
        for (a in attrs) {
            buf.putInt(-1) // ns
            buf.putInt(a.nameIdx)
            buf.putInt(a.rawValueIdx)
            buf.putShort(8) // value size
            buf.put(0) // res0
            buf.put(a.type.toByte())
            buf.putInt(a.data)
        }
        return buf.array()
    }

    private fun buildUtf16StringPool(strings: List<String>): ByteArray {
        val data = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        for (i in strings.indices) {
            offsets[i] = data.size()
            val s = strings[i]
            val b = ByteBuffer.allocate(2 + s.length * 2 + 2).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(s.length.toShort())
            s.forEach { ch -> b.putShort(ch.code.toShort()) }
            b.putShort(0)
            data.write(b.array())
        }
        val strBytes = data.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val paddedLen = (strBytes.size + 3) and 3.inv()
        val chunkSize = stringsStart + paddedLen
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0001)
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(0) // flags (UTF-16)
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(strBytes)
        return buf.array()
    }
}
