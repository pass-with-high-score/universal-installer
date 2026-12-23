package app.pwhs.core.install

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class BundleManifestMetadata(
    val appName: String? = null,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
)

/**
 * Reads bundle-level metadata (`info.json` from APKM, `manifest.json` from XAPK) and root
 * icon images (`icon.png` / `icon.webp` / `icon.jpg`) directly from zip archives so apps
 * targeting newer Android versions still show accurate names, icons, and SDK levels even
 * when `PackageManager.getPackageArchiveInfo()` returns null on older ROMs.
 */
object BundleArchiveFallbackReader {

    private const val MAX_STREAM_ENTRIES = 500
    private val ICON_FILE_NAMES = setOf("icon.png", "icon.webp", "icon.jpg", "icon.jpeg")

    fun readBundleMetadata(file: File): BundleManifestMetadata? {
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            ZipFile(file).use { zip ->
                val infoEntry = zip.getEntry("info.json")
                    ?: zip.entries().asSequence().firstOrNull {
                        it.name.equals("info.json", ignoreCase = true)
                    }
                if (infoEntry != null) {
                    val json = zip.getInputStream(infoEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                    parseInfoJson(json)?.let { return@use it }
                }
                val manifestEntry = zip.getEntry("manifest.json")
                    ?: zip.entries().asSequence().firstOrNull {
                        it.name.equals("manifest.json", ignoreCase = true)
                    }
                if (manifestEntry != null) {
                    val json = zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                    parseXapkManifestJson(json)?.let { return@use it }
                }
                null
            }
        }.onFailure {
            Timber.d(it, "Failed to read bundle metadata from %s", file.name)
        }.getOrNull()
    }

    fun readBundleMetadata(context: Context, uri: Uri): BundleManifestMetadata? {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (file.exists() && file.canRead()) return readBundleMetadata(file)
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readBundleMetadataFromStream(stream)
            }
        }.onFailure {
            Timber.d(it, "Failed to stream bundle metadata from %s", uri)
        }.getOrNull()
    }

    private fun readBundleMetadataFromStream(stream: InputStream): BundleManifestMetadata? {
        var xapkFallback: BundleManifestMetadata? = null
        var count = 0
        ZipInputStream(stream.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null && count < MAX_STREAM_ENTRIES) {
                count++
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name.equals("info.json", ignoreCase = true)) {
                        val json = zip.readBytes().toString(Charsets.UTF_8)
                        parseInfoJson(json)?.let { return it }
                    } else if (name.equals("manifest.json", ignoreCase = true)) {
                        val json = zip.readBytes().toString(Charsets.UTF_8)
                        xapkFallback = parseXapkManifestJson(json)
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return xapkFallback
    }

    fun decodeBundleIcon(file: File, maxSizePx: Int = 256): Bitmap? {
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
                val preferred = entries.firstOrNull {
                    !it.name.contains('/') && it.name.lowercase(Locale.US) in ICON_FILE_NAMES
                } ?: entries.firstOrNull {
                    it.name.substringAfterLast('/').lowercase(Locale.US) in ICON_FILE_NAMES
                } ?: return@use null
                val bytes = zip.getInputStream(preferred).use { it.readBytes() }
                decodeSampledBitmap(bytes, maxSizePx)
            }
        }.onFailure {
            Timber.d(it, "Failed to decode bundle icon from %s", file.name)
        }.getOrNull()
    }

    fun decodeBundleIcon(context: Context, uri: Uri, maxSizePx: Int = 256): Bitmap? {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (file.exists() && file.canRead()) return decodeBundleIcon(file, maxSizePx)
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val iconBytes: ByteArray? = ZipInputStream(stream.buffered()).use { zip ->
                    var nestedBytes: ByteArray? = null
                    var count = 0
                    var entry = zip.nextEntry
                    while (entry != null && count < MAX_STREAM_ENTRIES) {
                        count++
                        if (!entry.isDirectory) {
                            val name = entry.name
                            val base = name.substringAfterLast('/').lowercase(Locale.US)
                            if (base in ICON_FILE_NAMES) {
                                val bytes = zip.readBytes()
                                if (!name.contains('/')) {
                                    return@use bytes
                                }
                                if (nestedBytes == null) nestedBytes = bytes
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                    nestedBytes
                }
                iconBytes?.let { decodeSampledBitmap(it, maxSizePx) }
            }
        }.onFailure {
            Timber.d(it, "Failed to stream bundle icon from %s", uri)
        }.getOrNull()
    }

    internal fun parseInfoJson(json: String): BundleManifestMetadata? = runCatching {
        val obj = JSONObject(json)
        val appName = obj.optString("app_name").trim().takeIf { it.isNotEmpty() }
            ?: obj.optString("apk_title").trim().takeIf { it.isNotEmpty() }
        val pkg = obj.optString("pname").trim().takeIf { it.isNotEmpty() }
            ?: obj.optString("package_name").trim().takeIf { it.isNotEmpty() }
        val verName = obj.optString("release_version").trim().takeIf { it.isNotEmpty() }
            ?: obj.optString("version_name").trim().takeIf { it.isNotEmpty() }
        val verCode = parseLong(obj, "versioncode") ?: parseLong(obj, "version_code")
        val minSdk = parseInt(obj, "min_api") ?: parseInt(obj, "min_sdk_version")
        val targetSdk = parseInt(obj, "target_api") ?: parseInt(obj, "target_sdk_version")
        if (appName == null && pkg == null && verName == null && verCode == null && minSdk == null) {
            null
        } else {
            BundleManifestMetadata(
                appName = appName,
                packageName = pkg,
                versionName = verName,
                versionCode = verCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
            )
        }
    }.getOrNull()

    internal fun parseXapkManifestJson(json: String): BundleManifestMetadata? = runCatching {
        val obj = JSONObject(json)
        val pkg = obj.optString("package_name").trim().takeIf { it.isNotEmpty() } ?: return@runCatching null
        val appName = obj.optString("name").trim().takeIf { it.isNotEmpty() }
        val verName = obj.optString("version_name").trim().takeIf { it.isNotEmpty() }
        val verCode = parseLong(obj, "version_code")
        val minSdk = parseInt(obj, "min_sdk_version")
        val targetSdk = parseInt(obj, "target_sdk_version")
        BundleManifestMetadata(
            appName = appName,
            packageName = pkg,
            versionName = verName,
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
        )
    }.getOrNull()

    private fun parseLong(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).trim().toLongOrNull()
    }

    private fun parseInt(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).trim().toIntOrNull()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSizePx && bounds.outHeight / (sample * 2) >= maxSizePx) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
}
