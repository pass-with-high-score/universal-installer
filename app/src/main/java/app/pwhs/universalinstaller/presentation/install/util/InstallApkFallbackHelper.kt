package app.pwhs.universalinstaller.presentation.install.util

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import app.pwhs.core.install.ApkManifestFallbackParser
import app.pwhs.core.install.BundleArchiveFallbackReader
import app.pwhs.universalinstaller.presentation.manage.inspector.ApkBinaryMetadataReader
import app.pwhs.universalinstaller.util.SignatureCertInfo
import app.pwhs.universalinstaller.util.SignatureCheck
import java.io.File
import java.util.zip.ZipFile

internal data class FallbackApkParsed(
    val appName: String? = null,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val icon: Drawable? = null,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val permissions: List<String> = emptyList(),
    val isAndroidAutoSupported: Boolean = false,
    val isWearOsSupported: Boolean = false,
    val isTestOnly: Boolean = false,
)

/**
 * Fallback metadata resolver used when `PackageManager.getPackageArchiveInfo()` returns null
 * (most commonly when an APK/APKM requires a higher Android API level or preview SDK than
 * the current device ROM).
 */
internal object InstallApkFallbackHelper {

    fun resolve(
        context: Context,
        originalUri: Uri,
        parseFile: File,
        isBundle: Boolean,
    ): FallbackApkParsed {
        val bundleMeta = if (isBundle) {
            BundleArchiveFallbackReader.readBundleMetadata(context, originalUri)
        } else null
        val bundleIcon = if (isBundle) {
            BundleArchiveFallbackReader.decodeBundleIcon(context, originalUri, maxSizePx = 256)
                ?.let { BitmapDrawable(context.resources, it) }
        } else null
        val manifest = if (parseFile.exists()) {
            ApkManifestFallbackParser.parseFromApk(parseFile)
        } else null

        return FallbackApkParsed(
            appName = bundleMeta?.appName ?: manifest?.appLabel,
            packageName = manifest?.packageName ?: bundleMeta?.packageName,
            versionName = manifest?.versionName ?: bundleMeta?.versionName,
            versionCode = manifest?.versionCode?.takeIf { it > 0L } ?: bundleMeta?.versionCode ?: 0L,
            icon = bundleIcon,
            minSdk = manifest?.minSdk?.takeIf { it > 0 } ?: bundleMeta?.minSdk ?: 0,
            targetSdk = manifest?.targetSdk?.takeIf { it > 0 } ?: bundleMeta?.targetSdk ?: 0,
            permissions = manifest?.permissions.orEmpty(),
            isAndroidAutoSupported = manifest?.isAndroidAutoSupported == true,
            isWearOsSupported = manifest?.isWearOsSupported == true,
            isTestOnly = manifest?.isTestOnly == true,
        )
    }

    fun loadBundleIconDrawable(context: Context, originalUri: Uri): Drawable? =
        BundleArchiveFallbackReader.decodeBundleIcon(context, originalUri, maxSizePx = 256)
            ?.let { BitmapDrawable(context.resources, it) }

    fun extractDensitySplitForIcon(
        context: Context,
        splitEntries: List<app.pwhs.universalinstaller.domain.model.SplitEntry>,
    ): File? {
        val density = splitEntries.firstOrNull {
            it.type == app.pwhs.universalinstaller.domain.model.SplitType.ScreenDensity && it.selected
        } ?: splitEntries.firstOrNull {
            it.type == app.pwhs.universalinstaller.domain.model.SplitType.ScreenDensity
        } ?: return null
        val temp = File(context.cacheDir, "temp_density_split_${System.nanoTime()}.apk")
        return runCatching {
            context.contentResolver.openInputStream(density.uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
            } ?: return@runCatching null
            temp.takeIf { it.exists() && it.length() > 0L }
        }.onFailure {
            runCatching { temp.delete() }
        }.getOrNull()
    }

    fun detectSigningSchemes(apkFile: File): List<String> {
        if (!apkFile.exists() || !apkFile.isFile) return emptyList()
        val hasV1 = runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name.uppercase()
                    if (name.startsWith("META-INF/") &&
                        (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))
                    ) {
                        return@use true
                    }
                }
                false
            }
        }.getOrDefault(false)
        return ApkBinaryMetadataReader.detectSigningSchemes(apkFile, hasV1)
    }

    fun extractFallbackSignatureInfo(
        apkFile: File,
        signingSchemes: List<String>,
    ): Pair<String, SignatureCertInfo?> {
        if (!apkFile.exists() || !apkFile.isFile) return "" to null
        val rawCert = ApkBinaryMetadataReader.extractSigningBlockCerts(apkFile).firstOrNull()
            ?: return "" to null
        val info = SignatureCheck.extractCertInfoFromBytes(rawCert, signingSchemes)
            ?: return "" to null
        return info.sha256 to info
    }

    private val ABI_TOKENS = setOf(
        "armeabi_v7a", "arm64_v8a", "x86_64", "armeabi", "x86", "mips64", "mips",
    )
    private val DPI_TOKENS = setOf(
        "ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi",
    )

    fun reclassifyOtherSplit(splitName: String): Pair<app.pwhs.universalinstaller.domain.model.SplitType, String>? {
        if (splitName.isBlank()) return null
        for (token in splitName.lowercase().split('.')) {
            if (token in ABI_TOKENS) return app.pwhs.universalinstaller.domain.model.SplitType.Libs to token.uppercase()
            if (token in DPI_TOKENS) return app.pwhs.universalinstaller.domain.model.SplitType.ScreenDensity to "${token.uppercase()}dpi"

            val langToken = token.replace('-', '_').replace('+', '_').removePrefix("b_")
            val locale = java.util.Locale.forLanguageTag(langToken.replace('_', '-'))
            if (locale.language.isNotEmpty() && locale.language.length in 2..3) {
                if (java.util.Locale.getISOLanguages().contains(locale.language)) {
                    return app.pwhs.universalinstaller.domain.model.SplitType.Locale to locale.toLanguageTag()
                }
            }
        }
        return null
    }
}
