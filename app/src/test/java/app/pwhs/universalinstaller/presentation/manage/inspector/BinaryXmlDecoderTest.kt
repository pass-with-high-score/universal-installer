package app.pwhs.universalinstaller.presentation.manage.inspector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryXmlDecoderTest {

    private fun buildStringPoolChunk(strings: List<String>): ByteArray {
        val stringData = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { idx, s ->
            offsets[idx] = stringData.size()
            val utf8 = s.toByteArray(Charsets.UTF_8)
            stringData.write(s.length and 0x7F)
            stringData.write(utf8.size and 0x7F)
            stringData.write(utf8)
            stringData.write(0)
        }
        while (stringData.size() % 4 != 0) stringData.write(0)
        val rawStrings = stringData.toByteArray()

        val headerSize = 28
        val offsetsSize = strings.size * 4
        val stringsStart = headerSize + offsetsSize
        val totalSize = stringsStart + rawStrings.size

        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001) // RES_STRING_POOL_TYPE
            putShort(headerSize.toShort())
            putInt(totalSize)
            putInt(strings.size)
            putInt(0) // styleCount
            putInt(0x100) // UTF8_FLAG
            putInt(stringsStart)
            putInt(0) // stylesStart
            offsets.forEach { putInt(it) }
            put(rawStrings)
        }.array()
    }

    private fun buildNsChunk(type: Short, prefixIdx: Int, uriIdx: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(type)
            putShort(16)
            putInt(24)
            putInt(1)
            putInt(-1)
            putInt(prefixIdx)
            putInt(uriIdx)
        }.array()

    private data class AttrSpec(
        val nsIdx: Int,
        val nameIdx: Int,
        val rawValIdx: Int,
        val valType: Int,
        val valData: Int,
    )

    private fun buildStartElemChunk(nsIdx: Int, nameIdx: Int, attrs: List<AttrSpec>): ByteArray {
        val totalSize = 36 + attrs.size * 20
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0102) // START_ELEMENT
            putShort(16)
            putInt(totalSize)
            putInt(1)
            putInt(-1)
            putInt(nsIdx)
            putInt(nameIdx)
            putShort(20) // attrStart
            putShort(20) // attrSize
            putShort(attrs.size.toShort())
            putShort(0)
            putShort(0)
            putShort(0)
            attrs.forEach { a ->
                putInt(a.nsIdx)
                putInt(a.nameIdx)
                putInt(a.rawValIdx)
                putShort(8)
                put(0)
                put(a.valType.toByte())
                putInt(a.valData)
            }
        }.array()
    }

    private fun buildEndElemChunk(nsIdx: Int, nameIdx: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0103) // END_ELEMENT
            putShort(16)
            putInt(24)
            putInt(1)
            putInt(-1)
            putInt(nsIdx)
            putInt(nameIdx)
        }.array()

    @Test
    fun decode_producesFormattedXmlWithResolvedReferences() {
        val strings = listOf(
            "android",
            "http://schemas.android.com/apk/res/android",
            "manifest",
            "package",
            "com.example.demo",
            "application",
            "debuggable",
            "networkSecurityConfig",
        )
        val out = ByteArrayOutputStream()
        out.write(buildStringPoolChunk(strings))
        out.write(buildNsChunk(0x0100, 0, 1))
        out.write(buildStartElemChunk(-1, 2, listOf(AttrSpec(-1, 3, 4, 0x03, 4))))
        out.write(
            buildStartElemChunk(
                -1,
                5,
                listOf(
                    AttrSpec(1, 6, -1, 0x12, -1), // boolean true
                    AttrSpec(1, 7, -1, 0x01, 0x7f140001), // reference
                ),
            )
        )
        out.write(buildEndElemChunk(-1, 5))
        out.write(buildEndElemChunk(-1, 2))
        out.write(buildNsChunk(0x0101, 0, 1))
        val body = out.toByteArray()

        val full = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0003) // RES_XML_TYPE
            putShort(8)
            putInt(8 + body.size)
            put(body)
        }.array()

        val xml = BinaryXmlDecoder.decode(full) { id ->
            if (id == 0x7f140001) "xml/network_security_config" else null
        }

        assertTrue(xml.contains("<?xml version=\"1.0\" encoding=\"utf-8\"?>"))
        assertTrue(xml.contains("xmlns:android=\"http://schemas.android.com/apk/res/android\""))
        assertTrue(xml.contains("package=\"com.example.demo\""))
        assertTrue(xml.contains("android:debuggable=\"true\""))
        assertTrue(xml.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
    }

    @Test
    fun parseManifestMetadataFromXml_extractsDeepLinksBootAndNetworkConfig() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.demo">
              <application android:networkSecurityConfig="@xml/nsc">
                <activity android:name=".MainActivity">
                  <intent-filter>
                    <action android:name="android.intent.action.VIEW" />
                    <data android:scheme="myapp" android:host="open" android:pathPrefix="/item" />
                  </intent-filter>
                </activity>
                <receiver android:name=".BootReceiver">
                  <intent-filter>
                    <action android:name="android.intent.action.BOOT_COMPLETED" />
                  </intent-filter>
                </receiver>
              </application>
            </manifest>
        """.trimIndent()

        val parsed = BinaryXmlDecoder.parseManifestMetadataFromXml(xml, "com.example.demo")
        assertTrue(parsed.hasNetworkSecurityConfig)
        assertEquals(setOf("com.example.demo.BootReceiver"), parsed.bootReceivers)
        assertEquals(1, parsed.deepLinks.size)
        assertEquals("myapp://open/item", parsed.deepLinks.first().uriPattern)
        assertEquals("com.example.demo.MainActivity", parsed.deepLinks.first().activityName)
    }

    @Test
    fun parseManifestMetadataFromXml_extractsApplicationSecurityFlags() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.demo">
              <application
                android:debuggable="true"
                android:allowBackup="false"
                android:usesCleartextTraffic="true"
                android:testOnly="true"
                android:extractNativeLibs="false" />
            </manifest>
        """.trimIndent()

        val parsed = BinaryXmlDecoder.parseManifestMetadataFromXml(xml, "com.example.demo")
        assertTrue(parsed.isDebuggable)
        assertEquals(false, parsed.allowBackup)
        assertTrue(parsed.usesCleartextTraffic)
        assertTrue(parsed.isTestOnly)
        assertEquals(false, parsed.extractNativeLibs)
    }

    @Test
    fun extractSigningBlockCertsFromPairs_readsV3BeforeV2CertificateBytes() {
        fun lp(bytes: ByteArray): ByteArray =
            ByteBuffer.allocate(4 + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(bytes.size)
                .put(bytes)
                .array()

        fun buildBlock(certBytes: ByteArray): ByteArray {
            val digests = lp(ByteArray(0))
            val certs = lp(lp(certBytes))
            val signedData = lp(digests + certs)
            val signer = lp(signedData)
            return lp(signer)
        }

        val v2Cert = byteArrayOf(0x30, 0x02, 0x01, 0x02)
        val v3Cert = byteArrayOf(0x30, 0x03, 0x0A, 0x0B, 0x0C)
        val pairs = listOf(
            0x7109871a to buildBlock(v2Cert),
            0xf05368c0.toInt() to buildBlock(v3Cert),
        )

        val extracted = ApkBinaryMetadataReader.extractSigningBlockCertsFromPairs(pairs)
        assertEquals(1, extracted.size)
        assertTrue(extracted.first().contentEquals(v3Cert))
    }
}
