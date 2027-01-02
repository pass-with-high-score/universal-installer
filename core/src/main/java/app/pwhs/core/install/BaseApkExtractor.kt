package app.pwhs.core.install

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import ru.solrudev.ackpine.splits.Apk
import ru.solrudev.ackpine.splits.ZippedApkSplits
import java.io.File
import java.util.Locale

/**
 * PackageManager can only parse a real APK, so anything that reads a package's manifest has to
 * unwrap a split bundle first. Callers that get a temp file back own deleting it.
 */
object BaseApkExtractor {

    private val DENSITY_REGEX = Regex("""(?:^|[._-])(xxxhdpi|xxhdpi|xhdpi|hdpi|tvdpi|mdpi|ldpi)\.apk$""")

    private val DENSITY_DPI = mapOf(
        "ldpi" to 120,
        "mdpi" to 160,
        "tvdpi" to 213,
        "hdpi" to 240,
        "xhdpi" to 320,
        "xxhdpi" to 480,
        "xxxhdpi" to 640,
    )

    /**
     * Picks the best matching density split APK name for [deviceDpi]: the smallest density
     * `>= deviceDpi` (lowest overshoot), or the highest available if all are `< deviceDpi`.
     */
    fun selectBestDensitySplitName(names: Collection<String>, deviceDpi: Int): String? {
        val candidates = names.mapNotNull { name ->
            val base = name.substringAfterLast('/').lowercase(Locale.US)
            val qualifier = DENSITY_REGEX.find(base)?.groupValues?.get(1) ?: return@mapNotNull null
            val dpi = DENSITY_DPI[qualifier] ?: return@mapNotNull null
            name to dpi
        }
        if (candidates.isEmpty()) return null
        val atLeastDevice = candidates.filter { it.second >= deviceDpi }
        return if (atLeastDevice.isNotEmpty()) {
            atLeastDevice.minByOrNull { it.second }?.first
        } else {
            candidates.maxByOrNull { it.second }?.first
        }
    }

    /**
     * A path PackageManager can parse: [apkPath] itself for a plain APK, or a freshly extracted
     * copy of the bundle's base APK (and optionally its best matching density split for icon
     * resource resolution). Null when the bundle holds no base split or cannot be read.
     */
    fun pathForParsing(
        context: Context,
        apkPath: String,
        prefix: String,
        includeDensitySplit: Boolean = false,
    ): Extracted? {
        val file = File(apkPath)
        if (!file.name.isBundleFileName()) return Extracted(apkPath, temp = null)

        val ext = file.extension.lowercase()
        if (ext == "zip") {
            val inspection = ZipPackageInspector.inspect(file)
            if (inspection.type is ZipPackageType.SingleApk) {
                return Extracted(apkPath, temp = null)
            }
            if (inspection.type is ZipPackageType.NotAPackage) {
                return null
            }
        }

        val createdTemps = mutableListOf<File>()
        return runCatching {
            val apks = ZippedApkSplits.getApksForUri(Uri.fromFile(file), context)
            val baseUri: Uri
            val densityUri: Uri?
            try {
                var foundBase: Uri? = null
                val densityCandidates = mutableListOf<Pair<String, Uri>>()
                for (apk in apks) {
                    if (apk is Apk.Base && foundBase == null) {
                        foundBase = apk.uri
                    } else if (includeDensitySplit && apk is Apk.ScreenDensity) {
                        densityCandidates.add(apk.name to apk.uri)
                    } else if (includeDensitySplit && apk !is Apk.Base) {
                        densityCandidates.add(apk.name to apk.uri)
                    }
                }
                baseUri = foundBase ?: return null
                densityUri = if (includeDensitySplit) {
                    val bestName = selectBestDensitySplitName(
                        densityCandidates.map { it.first },
                        context.resources.displayMetrics.densityDpi,
                    )
                    bestName?.let { target -> densityCandidates.firstOrNull { it.first == target }?.second }
                } else {
                    null
                }
            } finally {
                apks.close()
            }

            val stamp = System.nanoTime()
            val temp = File(context.cacheDir, "${prefix}_${stamp}.apk")
            createdTemps.add(temp)
            context.contentResolver.openInputStream(baseUri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: run {
                temp.delete()
                return null
            }

            val extraTemps = mutableListOf<File>()
            if (densityUri != null) {
                val densityTemp = File(context.cacheDir, "${prefix}_density_${stamp}.apk")
                val copied = runCatching {
                    context.contentResolver.openInputStream(densityUri)?.use { input ->
                        densityTemp.outputStream().use { output -> input.copyTo(output) }
                    } != null
                }.getOrDefault(false)
                if (copied && densityTemp.exists() && densityTemp.length() > 0L) {
                    createdTemps.add(densityTemp)
                    extraTemps.add(densityTemp)
                } else {
                    runCatching { densityTemp.delete() }
                }
            }

            Extracted(
                path = temp.absolutePath,
                temp = temp,
                splitPaths = extraTemps.map { it.absolutePath },
                extraTemps = extraTemps,
            )
        }.onFailure {
            createdTemps.forEach { runCatching { it.delete() } }
        }.getOrNull()
    }

    /** [temp] and [extraTemps] are non-empty only when copies were made and the caller must delete them. */
    data class Extracted(
        val path: String,
        val temp: File?,
        val splitPaths: List<String> = emptyList(),
        val extraTemps: List<File> = emptyList(),
    ) {
        fun applyTo(appInfo: ApplicationInfo) {
            appInfo.sourceDir = path
            appInfo.publicSourceDir = path
            if (splitPaths.isNotEmpty()) {
                val arr = splitPaths.toTypedArray()
                appInfo.splitSourceDirs = arr
                appInfo.splitPublicSourceDirs = arr
            }
        }

        fun cleanup() {
            runCatching { temp?.delete() }
            extraTemps.forEach { runCatching { it.delete() } }
        }
    }
}
