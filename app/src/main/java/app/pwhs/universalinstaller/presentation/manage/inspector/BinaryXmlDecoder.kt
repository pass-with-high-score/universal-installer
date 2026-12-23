package app.pwhs.universalinstaller.presentation.manage.inspector

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

internal object BinaryXmlDecoder {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103
    private const val RES_XML_CDATA_TYPE = 0x0104
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180

    private const val STRING_POOL_UTF8_FLAG = 0x100

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_STRING = 0x03
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_DIMENSION = 0x05
    private const val TYPE_FRACTION = 0x06
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_FIRST_COLOR_INT = 0x1C
    private const val TYPE_LAST_COLOR_INT = 0x1F

    private val DIM_UNITS = arrayOf("px", "dip", "sp", "pt", "in", "mm")
    private val FRAC_UNITS = arrayOf("%", "%p")
    private val BOOT_ACTIONS = setOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.LOCKED_BOOT_COMPLETED",
        "android.intent.action.QUICKBOOT_POWERON",
    )

    internal data class ManifestParsedInfo(
        val deepLinks: List<DeepLinkInfo>,
        val bootReceivers: Set<String>,
        val hasNetworkSecurityConfig: Boolean,
        val isSplitApk: Boolean = false,
        val isDebuggable: Boolean = false,
        val allowBackup: Boolean = true,
        val usesCleartextTraffic: Boolean = false,
        val isTestOnly: Boolean = false,
        val extractNativeLibs: Boolean = true,
    )

    fun extractFromApk(apkFile: File, resNameResolver: ((Int) -> String?)? = null): String? {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead()) return null
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (bytes.size >= 8 &&
                    bytes[0].toInt() and 0xFF == RES_XML_TYPE &&
                    bytes[1].toInt() == 0
                ) {
                    decode(bytes, resNameResolver)
                } else {
                    String(bytes, Charsets.UTF_8).takeIf { it.trimStart().startsWith("<") }
                }
            }
        }.getOrNull()
    }

    internal fun decode(bytes: ByteArray, resNameResolver: ((Int) -> String?)? = null): String {
        if (bytes.size < 8) return ""
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getShort(0).toInt() and 0xFFFF
        if (fileType != RES_XML_TYPE) return ""
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), bytes.size)
        if (headerSize < 8 || headerSize >= totalSize) return ""

        var pos = headerSize
        var strings = emptyList<String>()
        val nsUriToPrefix = LinkedHashMap<String, String>()
        val pendingNsDecls = mutableListOf<Pair<String, String>>()
        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        var indent = 0

        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) break

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    strings = parseStringPool(buf, pos, chunkHeaderSize, chunkSize)
                }
                RES_XML_RESOURCE_MAP_TYPE -> {
                    // Resource IDs are optional metadata for attribute names; string pool already carries names.
                }
                RES_XML_START_NAMESPACE_TYPE -> if (chunkSize >= 24) {
                    val prefix = getString(strings, buf.getInt(pos + 16))
                    val uri = getString(strings, buf.getInt(pos + 20))
                    if (uri.isNotEmpty() && prefix.isNotEmpty()) {
                        nsUriToPrefix[uri] = prefix
                        pendingNsDecls.add(prefix to uri)
                    }
                }
                RES_XML_END_NAMESPACE_TYPE -> if (chunkSize >= 24) {
                    val uri = getString(strings, buf.getInt(pos + 20))
                    nsUriToPrefix.remove(uri)
                }
                RES_XML_START_ELEMENT_TYPE -> if (chunkSize >= 36) {
                    val elemNs = getString(strings, buf.getInt(pos + 16))
                    val elemName = getString(strings, buf.getInt(pos + 20))
                    val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                    val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                    val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF

                    val fullElemName = qualName(nsUriToPrefix, elemNs, elemName)
                    appendIndent(sb, indent)
                    sb.append('<').append(fullElemName)

                    if (pendingNsDecls.isNotEmpty()) {
                        pendingNsDecls.forEach { (prefix, uri) ->
                            sb.append(' ').append("xmlns:").append(prefix)
                                .append("=\"").append(escapeXml(uri)).append('"')
                        }
                        pendingNsDecls.clear()
                    }

                    val attrsBase = pos + 16 + attrStart
                    val step = if (attrSize >= 20) attrSize else 20
                    for (i in 0 until attrCount) {
                        val aPos = attrsBase + i * step
                        if (aPos + 20 > pos + chunkSize) break
                        val aNs = getString(strings, buf.getInt(aPos))
                        val aName = getString(strings, buf.getInt(aPos + 4))
                        val rawValIdx = buf.getInt(aPos + 8)
                        val valType = buf.get(aPos + 15).toInt() and 0xFF
                        val valData = buf.getInt(aPos + 16)

                        val attrValue = if (rawValIdx in strings.indices) {
                            strings[rawValIdx]
                        } else {
                            formatTypedValue(valType, valData, strings, resNameResolver)
                        }
                        val fullAttrName = qualName(nsUriToPrefix, aNs, aName)
                        if (attrCount > 1) {
                            sb.append('\n')
                            appendIndent(sb, indent + 2)
                        } else {
                            sb.append(' ')
                        }
                        sb.append(fullAttrName).append("=\"").append(escapeXml(attrValue)).append('"')
                    }
                    sb.append(">\n")
                    indent++
                }
                RES_XML_END_ELEMENT_TYPE -> if (chunkSize >= 24) {
                    if (indent > 0) indent--
                    val elemNs = getString(strings, buf.getInt(pos + 16))
                    val elemName = getString(strings, buf.getInt(pos + 20))
                    appendIndent(sb, indent)
                    sb.append("</").append(qualName(nsUriToPrefix, elemNs, elemName)).append(">\n")
                }
                RES_XML_CDATA_TYPE -> if (chunkSize >= 20) {
                    val data = getString(strings, buf.getInt(pos + 16))
                    if (data.isNotBlank()) {
                        appendIndent(sb, indent)
                        sb.append(escapeXml(data.trim())).append('\n')
                    }
                }
            }
            pos += chunkSize
        }
        return sb.toString().trimEnd()
    }

    private fun parseStringPool(buf: ByteBuffer, pos: Int, headerSize: Int, chunkSize: Int): List<String> {
        if (headerSize < 28 || pos + 28 > buf.limit()) return emptyList()
        val stringCount = buf.getInt(pos + 8)
        val flags = buf.getInt(pos + 16)
        val stringsStart = buf.getInt(pos + 20)
        if (stringCount <= 0 || stringCount > 100_000) return emptyList()
        val isUtf8 = (flags and STRING_POOL_UTF8_FLAG) != 0
        val offsetsStart = pos + headerSize
        val poolStart = pos + stringsStart
        val chunkEnd = pos + chunkSize
        if (offsetsStart + stringCount * 4 > chunkEnd || poolStart > chunkEnd) return emptyList()

        val result = ArrayList<String>(stringCount)
        val bytes = buf.array()
        for (i in 0 until stringCount) {
            val relOff = buf.getInt(offsetsStart + i * 4)
            val sPos = poolStart + relOff
            if (relOff < 0 || sPos >= chunkEnd) {
                result.add("")
                continue
            }
            result.add(if (isUtf8) readUtf8String(bytes, sPos, chunkEnd) else readUtf16String(buf, sPos, chunkEnd))
        }
        return result
    }

    private fun readUtf8String(bytes: ByteArray, start: Int, limit: Int): String {
        var cursor = start
        if (cursor >= limit) return ""
        // Skip UTF-16 length (1 or 2 bytes)
        val u16Len = bytes[cursor++].toInt() and 0xFF
        if ((u16Len and 0x80) != 0 && cursor < limit) cursor++
        if (cursor >= limit) return ""
        // Read UTF-8 byte length (1 or 2 bytes)
        var byteLen = bytes[cursor++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0 && cursor < limit) {
            byteLen = ((byteLen and 0x7F) shl 8) or (bytes[cursor++].toInt() and 0xFF)
        }
        val safeLen = minOf(byteLen, (limit - cursor).coerceAtLeast(0))
        return String(bytes, cursor, safeLen, Charsets.UTF_8)
    }

    private fun readUtf16String(buf: ByteBuffer, start: Int, limit: Int): String {
        var cursor = start
        if (cursor + 2 > limit) return ""
        var charLen = buf.getShort(cursor).toInt() and 0xFFFF
        cursor += 2
        if ((charLen and 0x8000) != 0 && cursor + 2 <= limit) {
            charLen = ((charLen and 0x7FFF) shl 16) or (buf.getShort(cursor).toInt() and 0xFFFF)
            cursor += 2
        }
        val byteLen = minOf(charLen * 2, (limit - cursor).coerceAtLeast(0))
        return String(buf.array(), cursor, byteLen, Charsets.UTF_16LE)
    }

    private fun formatTypedValue(
        type: Int,
        data: Int,
        strings: List<String>,
        resNameResolver: ((Int) -> String?)?,
    ): String = when (type) {
        TYPE_STRING -> getString(strings, data)
        TYPE_REFERENCE -> {
            if (data == 0) "@null"
            else resNameResolver?.invoke(data)?.let { "@$it" } ?: String.format("@0x%08x", data)
        }
        TYPE_ATTRIBUTE -> String.format("?0x%08x", data)
        TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
        TYPE_DIMENSION -> {
            val unit = DIM_UNITS.getOrElse(data and 0x0F) { "" }
            "${complexToFloat(data)}$unit"
        }
        TYPE_FRACTION -> {
            val unit = FRAC_UNITS.getOrElse(data and 0x0F) { "" }
            "${complexToFloat(data) * 100f}$unit"
        }
        TYPE_INT_DEC -> data.toString()
        TYPE_INT_HEX -> String.format("0x%x", data)
        TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
        in TYPE_FIRST_COLOR_INT..TYPE_LAST_COLOR_INT -> String.format("#%08x", data)
        else -> String.format("0x%x", data)
    }

    private fun complexToFloat(complex: Int): Float {
        val mantissa = complex and 0xFFFFFF00.toInt()
        val radix = (complex shr 4) and 0x03
        val scale = when (radix) {
            0 -> 1f / (1 shl 8)
            1 -> 1f / (1 shl 15)
            2 -> 1f / (1 shl 23)
            else -> 1f / (1 shl 31)
        }
        return mantissa * scale
    }

    internal fun parseManifestMetadataFromXml(xmlText: String, packageName: String): ManifestParsedInfo {
        val deepLinks = mutableListOf<DeepLinkInfo>()
        val bootReceivers = mutableSetOf<String>()
        var hasNetworkSecurityConfig = false
        var isSplitApk = false
        var isDebuggable = false
        var allowBackup = true
        var usesCleartextTraffic = false
        var isTestOnly = false
        var extractNativeLibs = true

        runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
            val root = doc.documentElement ?: return@runCatching
            if (root.tagName == "manifest") {
                isSplitApk = root.getAttribute("split").isNotBlank()
            }

            fun childElements(parent: Element): List<Element> {
                val list = mutableListOf<Element>()
                val nodes = parent.childNodes
                for (i in 0 until nodes.length) {
                    val n = nodes.item(i)
                    if (n.nodeType == Node.ELEMENT_NODE && n is Element) list.add(n)
                }
                return list
            }

            fun androidAttr(el: Element, name: String): String? =
                el.getAttribute("android:$name").takeIf { it.isNotBlank() }

            for (appEl in childElements(root)) {
                if (appEl.tagName != "application") continue
                if (appEl.hasAttribute("android:networkSecurityConfig")) {
                    hasNetworkSecurityConfig = true
                }
                if (appEl.hasAttribute("android:debuggable")) {
                    isDebuggable = androidAttr(appEl, "debuggable").equals("true", ignoreCase = true)
                }
                if (appEl.hasAttribute("android:allowBackup")) {
                    allowBackup = !androidAttr(appEl, "allowBackup").equals("false", ignoreCase = true)
                }
                if (appEl.hasAttribute("android:usesCleartextTraffic")) {
                    usesCleartextTraffic = androidAttr(appEl, "usesCleartextTraffic").equals("true", ignoreCase = true)
                }
                if (appEl.hasAttribute("android:testOnly")) {
                    isTestOnly = androidAttr(appEl, "testOnly").equals("true", ignoreCase = true)
                }
                if (appEl.hasAttribute("android:extractNativeLibs")) {
                    extractNativeLibs = !androidAttr(appEl, "extractNativeLibs").equals("false", ignoreCase = true)
                }
                for (compEl in childElements(appEl)) {
                    val tag = compEl.tagName
                    if (tag != "activity" && tag != "activity-alias" && tag != "receiver") continue
                    val compName = AppInspectorLoader.resolveClassName(packageName, androidAttr(compEl, "name")) ?: continue
                    for (filterEl in childElements(compEl)) {
                        if (filterEl.tagName != "intent-filter") continue
                        val schemes = mutableListOf<String>()
                        val hosts = mutableListOf<String>()
                        val paths = mutableListOf<String>()
                        for (child in childElements(filterEl)) {
                            when (child.tagName) {
                                "action" -> if (tag == "receiver") {
                                    val action = androidAttr(child, "name")
                                    if (action in BOOT_ACTIONS) bootReceivers.add(compName)
                                }
                                "data" -> if (tag == "activity" || tag == "activity-alias") {
                                    androidAttr(child, "scheme")?.let { schemes.add(it) }
                                    androidAttr(child, "host")?.let { hosts.add(it) }
                                    val path = androidAttr(child, "path")
                                        ?: androidAttr(child, "pathPrefix")
                                        ?: androidAttr(child, "pathPattern")
                                    path?.let { paths.add(it) }
                                }
                            }
                        }
                        if (schemes.isNotEmpty()) {
                            val hostList = if (hosts.isEmpty()) listOf(null) else hosts.distinct()
                            val pathList = if (paths.isEmpty()) listOf(null) else paths.distinct()
                            for (scheme in schemes.distinct()) {
                                for (host in hostList) {
                                    for (path in pathList) {
                                        val uri = buildString {
                                            append(scheme).append("://")
                                            if (!host.isNullOrBlank()) append(host)
                                            if (!path.isNullOrBlank()) append(path)
                                        }
                                        deepLinks.add(DeepLinkInfo(compName, uri, scheme, host, path))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return ManifestParsedInfo(
            deepLinks = deepLinks.distinctBy { "${it.activityName}|${it.uriPattern}" },
            bootReceivers = bootReceivers,
            hasNetworkSecurityConfig = hasNetworkSecurityConfig,
            isSplitApk = isSplitApk,
            isDebuggable = isDebuggable,
            allowBackup = allowBackup,
            usesCleartextTraffic = usesCleartextTraffic,
            isTestOnly = isTestOnly,
            extractNativeLibs = extractNativeLibs,
        )
    }

    internal fun parseComponentsFromXml(
        context: android.content.Context,
        xmlText: String,
        packageName: String,
        bootReceivers: Set<String>,
    ): List<AppComponentItem> {
        val items = mutableListOf<AppComponentItem>()
        runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
            val root = doc.documentElement ?: return@runCatching
            val nodes = root.childNodes
            for (i in 0 until nodes.length) {
                val appEl = nodes.item(i) as? Element ?: continue
                if (appEl.tagName != "application") continue
                val appChildren = appEl.childNodes
                for (j in 0 until appChildren.length) {
                    val compEl = appChildren.item(j) as? Element ?: continue
                    val type = when (compEl.tagName) {
                        "activity", "activity-alias" -> ComponentType.Activity
                        "service" -> ComponentType.Service
                        "receiver" -> ComponentType.Receiver
                        "provider" -> ComponentType.Provider
                        else -> continue
                    }
                    val rawName = compEl.getAttribute("android:name").takeIf { it.isNotBlank() } ?: continue
                    val className = AppInspectorLoader.resolveClassName(packageName, rawName) ?: continue
                    val exportedAttr = compEl.getAttribute("android:exported").takeIf { it.isNotBlank() }
                    var hasIntentFilter = false
                    val compChildren = compEl.childNodes
                    for (k in 0 until compChildren.length) {
                        if ((compChildren.item(k) as? Element)?.tagName == "intent-filter") {
                            hasIntentFilter = true
                            break
                        }
                    }
                    val exported = if (exportedAttr != null) exportedAttr.equals("true", ignoreCase = true) else hasIntentFilter
                    val enabled = !compEl.getAttribute("android:enabled").equals("false", ignoreCase = true)
                    val perm = if (type == ComponentType.Provider) {
                        compEl.getAttribute("android:readPermission").takeIf { it.isNotBlank() }
                            ?: compEl.getAttribute("android:permission").takeIf { it.isNotBlank() }
                    } else {
                        compEl.getAttribute("android:permission").takeIf { it.isNotBlank() }
                    }
                    val rawLabel = compEl.getAttribute("android:label").takeIf { it.isNotBlank() && !it.startsWith("@") }.orEmpty()
                    items.add(
                        AppComponentItem(
                            className = className,
                            shortName = className.removePrefix(packageName).ifBlank { className },
                            label = rawLabel,
                            packageName = packageName,
                            type = type,
                            exported = exported,
                            enabled = enabled,
                            permission = perm,
                            isBootReceiver = type == ComponentType.Receiver && className in bootReceivers,
                            libraryTag = InspectorRuleCatalog.matchComponent(context, className),
                        )
                    )
                }
            }
        }
        return items.sortedWith(compareBy<AppComponentItem> { it.type.ordinal }.thenBy { it.shortName.lowercase(java.util.Locale.US) })
    }

    private fun getString(strings: List<String>, idx: Int): String =
        if (idx in strings.indices) strings[idx] else ""

    private fun qualName(nsMap: Map<String, String>, nsUri: String, name: String): String {
        if (nsUri.isEmpty()) return name
        val prefix = nsMap[nsUri] ?: return name
        return "$prefix:$name"
    }

    private fun appendIndent(sb: StringBuilder, indent: Int) {
        repeat(indent) { sb.append("  ") }
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }
}
