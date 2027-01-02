package app.pwhs.core.install

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

data class FallbackManifestInfo(
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val compileSdk: Int = 0,
    val appLabel: String? = null,
    val permissions: List<String> = emptyList(),
    val isWearOsSupported: Boolean = false,
    val isAndroidAutoSupported: Boolean = false,
    val isTestOnly: Boolean = false,
)

/**
 * Pure-Kotlin binary AndroidManifest.xml (AXML) fallback parser for APKs that
 * `PackageManager.getPackageArchiveInfo()` refuses to parse (e.g. APKs with
 * `minSdkVersion > Build.VERSION.SDK_INT` or preview `compileSdkVersionCodename`).
 */
object ApkManifestFallbackParser {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val STRING_POOL_UTF8_FLAG = 0x100

    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_MIN_SDK = 0x0101020c
    private const val ATTR_VERSION_CODE = 0x0101021b
    private const val ATTR_VERSION_NAME = 0x0101021c
    private const val ATTR_TARGET_SDK = 0x01010270
    private const val ATTR_TEST_ONLY = 0x01010272
    private const val ATTR_COMPILE_SDK = 0x01010572
    private const val ATTR_VERSION_CODE_MAJOR = 0x01010576

    private val CAR_META_KEYS = setOf(
        "com.google.android.gms.car.application",
        "androidx.car.app.minCarApiLevel",
        "com.google.android.gms.car.notification.SmallIcon",
    )

    fun parseFromApk(apkFile: File): FallbackManifestInfo? {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead()) return null
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return@use null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                parseBinaryXml(bytes)
            }
        }.getOrNull()
    }

    internal fun parseBinaryXml(bytes: ByteArray): FallbackManifestInfo? {
        if (bytes.size < 8) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if ((buf.getShort(0).toInt() and 0xFFFF) != RES_XML_TYPE) return null
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), bytes.size)
        if (headerSize < 8 || headerSize >= totalSize) return null

        var pos = headerSize
        var strings = emptyList<String>()
        var resIds = IntArray(0)

        var packageName: String? = null
        var versionName: String? = null
        var versionCodeLow = 0L
        var versionCodeMajor = 0L
        var minSdk = 0
        var targetSdk = 0
        var compileSdk = 0
        var appLabel: String? = null
        val permissions = LinkedHashSet<String>()
        var isWearOs = false
        var isCar = false
        var isTestOnly = false

        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) break

            when (chunkType) {
                RES_STRING_POOL_TYPE -> strings = parseStringPool(buf, pos, chunkHeaderSize, chunkSize)
                RES_XML_RESOURCE_MAP_TYPE -> {
                    val count = (chunkSize - chunkHeaderSize) / 4
                    if (count > 0 && chunkHeaderSize >= 8) {
                        resIds = IntArray(count) { i -> buf.getInt(pos + chunkHeaderSize + i * 4) }
                    }
                }
                RES_XML_START_ELEMENT_TYPE -> if (chunkSize >= 36) {
                    val elemName = getString(strings, buf.getInt(pos + 20))
                    val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                    val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                    val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                    val attrBase = pos + 16 + attrStart

                    if (attrSize >= 20 && attrCount >= 0) {
                        for (i in 0 until attrCount) {
                            val aPos = attrBase + i * attrSize
                            if (aPos + 20 > pos + chunkSize) break
                            val nameIdx = buf.getInt(aPos + 4)
                            val rawValueIdx = buf.getInt(aPos + 8)
                            val valueType = buf.get(aPos + 15).toInt() and 0xFF
                            val data = buf.getInt(aPos + 16)
                            val attrName = getString(strings, nameIdx)
                            val resId = if (nameIdx in resIds.indices) resIds[nameIdx] else 0

                            val strVal = when {
                                valueType == TYPE_STRING -> getString(strings, data)
                                rawValueIdx >= 0 -> getString(strings, rawValueIdx)
                                else -> null
                            }?.takeIf { it.isNotBlank() }

                            val intVal = if (valueType == TYPE_INT_DEC || valueType == TYPE_INT_HEX) {
                                data
                            } else {
                                strVal?.toIntOrNull()
                            }

                            when (elemName) {
                                "manifest" -> when {
                                    attrName == "package" -> packageName = strVal ?: packageName
                                    resId == ATTR_VERSION_NAME || attrName == "versionName" ->
                                        versionName = strVal ?: versionName
                                    resId == ATTR_VERSION_CODE || attrName == "versionCode" ->
                                        if (intVal != null) versionCodeLow = intVal.toLong() and 0xFFFFFFFFL
                                    resId == ATTR_VERSION_CODE_MAJOR || attrName == "versionCodeMajor" ->
                                        if (intVal != null) versionCodeMajor = intVal.toLong() and 0xFFFFFFFFL
                                    resId == ATTR_COMPILE_SDK || attrName == "compileSdkVersion" ->
                                        if (intVal != null && intVal > 0) compileSdk = intVal
                                }
                                "uses-sdk" -> when {
                                    resId == ATTR_MIN_SDK || attrName == "minSdkVersion" ->
                                        if (intVal != null && intVal > 0) minSdk = intVal
                                    resId == ATTR_TARGET_SDK || attrName == "targetSdkVersion" ->
                                        if (intVal != null && intVal > 0) targetSdk = intVal
                                }
                                "uses-permission", "uses-permission-sdk-23" -> {
                                    if ((resId == ATTR_NAME || attrName == "name") && strVal != null) {
                                        permissions.add(strVal)
                                    }
                                }
                                "uses-feature" -> {
                                    if ((resId == ATTR_NAME || attrName == "name") &&
                                        strVal == "android.hardware.type.watch"
                                    ) {
                                        isWearOs = true
                                    }
                                }
                                "application" -> {
                                    // Accept literal strings only; resource references cannot be resolved without resources.arsc.
                                    if ((resId == ATTR_LABEL || attrName == "label") && valueType == TYPE_STRING && strVal != null) {
                                        appLabel = strVal
                                    }
                                    if (resId == ATTR_TEST_ONLY || attrName == "testOnly") {
                                        isTestOnly = if (valueType == TYPE_INT_BOOLEAN || valueType == TYPE_INT_DEC || valueType == TYPE_INT_HEX) {
                                            data != 0
                                        } else {
                                            strVal.equals("true", ignoreCase = true)
                                        }
                                    }
                                }
                                "meta-data" -> {
                                    if ((resId == ATTR_NAME || attrName == "name") && strVal in CAR_META_KEYS) {
                                        isCar = true
                                    }
                                }
                                "service" -> {
                                    if ((resId == ATTR_NAME || attrName == "name") && strVal != null &&
                                        (strVal.contains("MediaBrowserService", ignoreCase = true) ||
                                            strVal.contains("CarAppService", ignoreCase = true) ||
                                            strVal.contains("CarService", ignoreCase = true))
                                    ) {
                                        isCar = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
            pos += chunkSize
        }

        val combinedVersionCode = (versionCodeMajor shl 32) or versionCodeLow
        return FallbackManifestInfo(
            packageName = packageName,
            versionName = versionName,
            versionCode = combinedVersionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            compileSdk = compileSdk,
            appLabel = appLabel,
            permissions = permissions.toList(),
            isWearOsSupported = isWearOs,
            isAndroidAutoSupported = isCar,
            isTestOnly = isTestOnly,
        )
    }

    private fun parseStringPool(buf: ByteBuffer, pos: Int, headerSize: Int, chunkSize: Int): List<String> {
        if (headerSize < 28 || chunkSize < headerSize) return emptyList()
        val stringCount = buf.getInt(pos + 8)
        val flags = buf.getInt(pos + 16)
        val stringsStart = buf.getInt(pos + 20)
        val isUtf8 = (flags and STRING_POOL_UTF8_FLAG) != 0
        if (stringCount <= 0 || stringCount > 100_000) return emptyList()

        val offsetsBase = pos + headerSize
        val dataBase = pos + stringsStart
        val limit = pos + chunkSize
        val result = ArrayList<String>(stringCount)

        for (i in 0 until stringCount) {
            if (offsetsBase + i * 4 + 4 > limit) {
                result.add("")
                continue
            }
            val off = buf.getInt(offsetsBase + i * 4)
            val strPos = dataBase + off
            if (strPos < dataBase || strPos >= limit) {
                result.add("")
                continue
            }
            result.add(if (isUtf8) readUtf8String(buf, strPos, limit) else readUtf16String(buf, strPos, limit))
        }
        return result
    }

    private fun readUtf8String(buf: ByteBuffer, start: Int, limit: Int): String {
        var p = start
        if (p >= limit) return ""
        val u16 = buf.get(p).toInt() and 0xFF
        p += if ((u16 and 0x80) != 0) 2 else 1
        if (p >= limit) return ""
        var byteLen = buf.get(p).toInt() and 0xFF
        p++
        if ((byteLen and 0x80) != 0) {
            if (p >= limit) return ""
            byteLen = ((byteLen and 0x7F) shl 8) or (buf.get(p).toInt() and 0xFF)
            p++
        }
        if (byteLen <= 0 || p + byteLen > limit) return ""
        val arr = ByteArray(byteLen)
        for (i in 0 until byteLen) arr[i] = buf.get(p + i)
        return String(arr, Charsets.UTF_8)
    }

    private fun readUtf16String(buf: ByteBuffer, start: Int, limit: Int): String {
        var p = start
        if (p + 2 > limit) return ""
        var charLen = buf.getShort(p).toInt() and 0xFFFF
        p += 2
        if ((charLen and 0x8000) != 0) {
            if (p + 2 > limit) return ""
            charLen = ((charLen and 0x7FFF) shl 16) or (buf.getShort(p).toInt() and 0xFFFF)
            p += 2
        }
        val byteLen = charLen * 2
        if (byteLen <= 0 || p + byteLen > limit) return ""
        val chars = CharArray(charLen)
        for (i in 0 until charLen) chars[i] = buf.getShort(p + i * 2).toInt().toChar()
        return String(chars)
    }

    private fun getString(strings: List<String>, index: Int): String =
        if (index in strings.indices) strings[index] else ""
}
