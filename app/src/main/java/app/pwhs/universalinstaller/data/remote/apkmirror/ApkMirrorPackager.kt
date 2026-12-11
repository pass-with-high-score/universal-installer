package app.pwhs.universalinstaller.data.remote.apkmirror

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/**
 * Prepares `.apk` files for APKMirror submission:
 * - Always places the base APK first, followed by split APKs / dynamic feature modules.
 * - Strictly excludes `.obb` and any non-`.apk` files.
 * - Cleans up temporary `apkm_*` directories inside `cacheDir/apkmirror_tmp`.
 */
object ApkMirrorPackager {
    private const val TEMP_ROOT_NAME = "apkmirror_tmp"
    private const val BUFFER_SIZE = 64 * 1024

    fun tempRootDir(context: Context): File = File(context.cacheDir, TEMP_ROOT_NAME)

    /**
     * Collects `.apk` files from an installed [ApplicationInfo]: base APK first, then split APKs.
     */
    fun collectInstalledApks(appInfo: ApplicationInfo): List<File> {
        val result = mutableListOf<File>()
        File(appInfo.sourceDir)
            .takeIf { it.exists() && it.isFile && it.extension.equals("apk", ignoreCase = true) }
            ?.let { result.add(it) }

        appInfo.splitSourceDirs?.forEach { path ->
            File(path)
                .takeIf { it.exists() && it.isFile && it.extension.equals("apk", ignoreCase = true) }
                ?.let { result.add(it) }
        }
        return result
    }

    /**
     * Extracts all `.apk` entries from a bundle archive (`.apks` / `.xapk` / `.apkm` / `.zip`) into
     * a fresh `apkm_<timestamp>` directory under [tempDir], skipping `.obb` and non-APK files, and
     * ordering the base APK first.
     */
    fun extractBundleApks(archiveFile: File, tempDir: File): PreparedApkBundle {
        if (archiveFile.extension.equals("apk", ignoreCase = true)) {
            return PreparedApkBundle(files = listOf(archiveFile), tempDir = null)
        }

        val outDir = File(tempDir, "apkm_${System.currentTimeMillis()}").apply { mkdirs() }
        val extracted = extractZipApksInto(archiveFile, outDir)
        if (extracted.isEmpty()) {
            outDir.deleteRecursively()
            error("No .apk files found in archive")
        }
        return PreparedApkBundle(files = sortBaseFirst(extracted), tempDir = outDir)
    }

    /**
     * Prepares `.apk` files for any [ApkMirrorTarget] (installed package or external URI).
     */
    suspend fun prepareTarget(
        context: Context,
        target: ApkMirrorTarget,
    ): PreparedApkBundle = withContext(Dispatchers.IO) {
        when (target) {
            is ApkMirrorTarget.InstalledAppTarget -> {
                val appInfo = context.packageManager.getApplicationInfo(target.packageName, 0)
                val files = collectInstalledApks(appInfo)
                if (files.isEmpty()) error("No readable .apk files found for ${target.packageName}")
                PreparedApkBundle(files = files, tempDir = null)
            }

            is ApkMirrorTarget.UriTarget -> prepareFromUri(context, target.uri)
        }
    }

    private fun prepareFromUri(context: Context, uri: Uri): PreparedApkBundle {
        val rootDir = tempRootDir(context).apply { mkdirs() }
        val workDir = File(rootDir, "apkm_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            val displayName = resolveDisplayName(context, uri)
            val safeName = sanitizeFileName(displayName ?: "package.apk")
            val copied = File(workDir, safeName)

            val input = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open file for reading")
            input.use { src ->
                copied.outputStream().use { dst -> src.copyTo(dst, BUFFER_SIZE) }
            }

            // Determine whether the file is a single .apk or a bundle containing nested .apk files.
            val looksLikeBundle = isBundleArchive(copied, safeName)
            if (!looksLikeBundle) {
                val apkFile = if (copied.extension.equals("apk", ignoreCase = true)) {
                    copied
                } else {
                    File(workDir, "${copied.nameWithoutExtension}.apk").also { renamed ->
                        if (!copied.renameTo(renamed)) {
                            copied.copyTo(renamed, overwrite = true)
                            copied.delete()
                        }
                    }
                }
                return PreparedApkBundle(files = listOf(apkFile), tempDir = workDir)
            }

            val extractDir = File(workDir, "extracted").apply { mkdirs() }
            val extracted = extractZipApksInto(copied, extractDir)
            // Free the copied archive immediately so we don't hold 2x disk space during upload.
            copied.delete()

            if (extracted.isEmpty()) {
                error("No .apk files found inside bundle")
            }
            return PreparedApkBundle(files = sortBaseFirst(extracted), tempDir = workDir)
        } catch (t: Throwable) {
            workDir.deleteRecursively()
            throw t
        }
    }

    private fun isBundleArchive(file: File, fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in setOf("apks", "xapk", "apkm", "zip")) return true
        if (ext == "apk") return false
        // Unknown extension: inspect ZIP entries to see if it contains nested .apk files.
        return runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var hasNestedApk = false
                var hasManifest = false
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.equals("AndroidManifest.xml", ignoreCase = true)) hasManifest = true
                    if (name.endsWith(".apk", ignoreCase = true)) hasNestedApk = true
                }
                hasNestedApk && !hasManifest
            }
        }.getOrDefault(false)
    }

    private fun extractZipApksInto(archiveFile: File, outDir: File): List<File> {
        val extracted = mutableListOf<File>()
        val usedNames = mutableSetOf<String>()

        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val baseName = File(entry.name).name
                if (!baseName.endsWith(".apk", ignoreCase = true)) continue // Skip .obb, json, icons

                var targetName = sanitizeFileName(baseName)
                if (!usedNames.add(targetName.lowercase())) {
                    val stem = targetName.removeSuffix(".apk")
                    var suffix = 2
                    while (!usedNames.add("${stem}_$suffix.apk".lowercase())) suffix++
                    targetName = "${stem}_$suffix.apk"
                }

                val target = File(outDir, targetName)
                zip.getInputStream(entry).use { input ->
                    target.outputStream().use { output -> input.copyTo(output, BUFFER_SIZE) }
                }
                extracted.add(target)
            }
        }
        return extracted
    }

    internal fun sortBaseFirst(files: List<File>): List<File> =
        files.sortedWith(
            compareByDescending<File> { isLikelyBaseApk(it.name) }
                .thenBy { it.name.lowercase() }
        )

    private fun isLikelyBaseApk(fileName: String): Boolean {
        val n = fileName.lowercase()
        return n == "base.apk" ||
            n == "base-master.apk" ||
            (!n.startsWith("split_") && !n.startsWith("config.") && !n.startsWith("split-"))
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun sanitizeFileName(raw: String): String =
        raw.substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "package.apk" }

    /**
     * Safely deletes a temporary `apkm_*` folder created by [prepareTarget] or [extractBundleApks].
     */
    fun cleanup(tempDir: File?) {
        if (tempDir == null || !tempDir.exists()) return
        if (tempDir.name.startsWith("apkm_")) {
            runCatching { tempDir.deleteRecursively() }
        }
    }
}
