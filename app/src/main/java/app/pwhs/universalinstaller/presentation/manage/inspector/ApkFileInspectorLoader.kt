package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.install.ApkManifestFallbackParser
import app.pwhs.core.install.BundleArchiveFallbackReader
import app.pwhs.universalinstaller.domain.trust.ApkTrustIntelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.jar.JarFile
import java.util.zip.ZipFile

internal object ApkFileInspectorLoader {

    private const val CACHE_ROOT = "inspector_file_cache"
    private val BIT_64_ABIS = setOf("arm64-v8a", "x86_64")
    private val BIT_32_ABIS = setOf("armeabi-v7a", "armeabi", "x86")

    data class ExternalApkLoadResult(
        val uiState: AppInspectorUiState,
        val tempDir: File?,
    )

    suspend fun load(context: Context, uri: Uri): ExternalApkLoadResult = withContext(Dispatchers.IO) {
        val cacheRoot = File(context.cacheDir, CACHE_ROOT).apply { mkdirs() }
        // Clean stale sessions older than 1 hour so interrupted runs never bloat cache.
        val now = System.currentTimeMillis()
        cacheRoot.listFiles()?.forEach { child ->
            if (now - child.lastModified() > 3_600_000L) {
                runCatching { child.deleteRecursively() }
            }
        }
        val sessionDir = File(cacheRoot, "s_${now}").apply { mkdirs() }

        val displayName = resolveDisplayName(context, uri).ifBlank { "app.apk" }
        val inputFile = File(sessionDir, sanitizeFileName(displayName))
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(inputFile).use { output -> input.copyTo(output, 64 * 1024) }
            } ?: return@runCatching false
            inputFile.exists() && inputFile.length() > 0L
        }.getOrDefault(false)

        if (!copied) {
            runCatching { sessionDir.deleteRecursively() }
            return@withContext ExternalApkLoadResult(
                uiState = AppInspectorUiState(isLoading = false, error = "Unable to read APK file."),
                tempDir = null,
            )
        }

        val splits = resolveSplitsFromFile(sessionDir, inputFile, displayName)
        if (splits.isEmpty()) {
            runCatching { sessionDir.deleteRecursively() }
            return@withContext ExternalApkLoadResult(
                uiState = AppInspectorUiState(isLoading = false, error = "No valid APK found inside archive."),
                tempDir = null,
            )
        }

        val baseSplit = splits.firstOrNull { it.category == SplitCategory.Base } ?: splits.first()
        val baseFile = File(baseSplit.path)
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }

        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(baseFile.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(baseFile.path, flags)
            }
        }.getOrNull()

        if (pkgInfo == null) {
            return@withContext loadViaFallbackParser(
                context = context,
                inputFile = inputFile,
                baseFile = baseFile,
                splits = splits,
                sessionDir = sessionDir,
            )
        }

        val appInfo = pkgInfo.applicationInfo?.apply {
            sourceDir = baseFile.path
            publicSourceDir = baseFile.path
        } ?: return@withContext loadViaFallbackParser(
            context = context,
            inputFile = inputFile,
            baseFile = baseFile,
            splits = splits,
            sessionDir = sessionDir,
        )

        val packageName = pkgInfo.packageName.orEmpty()
        val appName = runCatching { appInfo.loadLabel(pm).toString() }
            .getOrDefault(packageName)
            .ifBlank { packageName }
        val iconBitmap = runCatching { appInfo.loadIcon(pm)?.toBitmap(96, 96) }.getOrNull()
            ?: BundleArchiveFallbackReader.decodeBundleIcon(inputFile, maxSizePx = 128)
        val abis = AppInspectorLoader.detectAbis(appInfo, splits)
        val is32BitOnly = abis.isNotEmpty() && abis.none { it in BIT_64_ABIS } && abis.any { it in BIT_32_ABIS }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
        val compileSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) appInfo.compileSdkVersion else 0

        val manifestXml = BinaryXmlDecoder.extractFromApk(baseFile)
        val parsedInfo = if (!manifestXml.isNullOrBlank()) {
            BinaryXmlDecoder.parseManifestMetadataFromXml(manifestXml, packageName)
        } else {
            BinaryXmlDecoder.ManifestParsedInfo(emptyList(), emptySet(), false)
        }

        val certs = AppInspectorLoader.extractCertificates(pkgInfo, isPlayStore = false)
            .ifEmpty { extractSigningBlockCertInfos(baseFile) }
            .ifEmpty { extractJarFallbackCerts(baseFile) }

        val components = AppInspectorLoader.collectComponents(
            context = context,
            pm = pm,
            packageName = packageName,
            pkgInfo = pkgInfo,
            bootReceivers = parsedInfo.bootReceivers,
        )

        val manifestFlags = ManifestSecurityFlags(
            isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            allowBackup = (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            usesCleartextTraffic = (appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0,
            isTestOnly = (appInfo.flags and ApplicationInfo.FLAG_TEST_ONLY) != 0,
            hasNetworkSecurityConfig = parsedInfo.hasNetworkSecurityConfig,
            extractNativeLibs = (appInfo.flags and ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS) != 0,
        )

        val overview = AppTechnicalOverview(
            appName = appName,
            packageName = packageName,
            versionName = pkgInfo.versionName ?: "",
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = appInfo.targetSdkVersion,
            compileSdk = compileSdk,
            uid = 0,
            isSystemApp = false,
            isDebuggable = manifestFlags.isDebuggable,
            enabled = true,
            abis = abis,
            is32BitOnly = is32BitOnly,
            sourceDir = baseFile.path,
            dataDir = "",
            totalApkBytes = splits.sumOf { it.sizeBytes },
            firstInstallTime = 0L,
            lastUpdateTime = 0L,
            installerPackage = null,
            initiatingPackage = null,
            originatingPackage = null,
        )

        ExternalApkLoadResult(
            uiState = AppInspectorUiState(
                isLoading = false,
                isExternalApk = true,
                apkIconBitmap = iconBitmap,
                overview = overview,
                splits = splits,
                certificates = certs,
                components = components,
                deepLinks = parsedInfo.deepLinks.distinctBy { it.activityName to it.uriPattern },
                manifestFlags = manifestFlags,
                manifestXml = manifestXml,
            ),
            tempDir = sessionDir,
        )
    }

    private fun loadViaFallbackParser(
        context: Context,
        inputFile: File,
        baseFile: File,
        splits: List<SplitApkItem>,
        sessionDir: File,
    ): ExternalApkLoadResult {
        val manifest = ApkManifestFallbackParser.parseFromApk(baseFile)
        val bundleMeta = BundleArchiveFallbackReader.readBundleMetadata(inputFile)
        val packageName = manifest?.packageName ?: bundleMeta?.packageName
        if (packageName.isNullOrBlank()) {
            runCatching { sessionDir.deleteRecursively() }
            return ExternalApkLoadResult(
                uiState = AppInspectorUiState(isLoading = false, error = "Invalid or corrupted APK archive."),
                tempDir = null,
            )
        }
        val manifestXml = BinaryXmlDecoder.extractFromApk(baseFile)
        val parsedInfo = if (!manifestXml.isNullOrBlank()) {
            BinaryXmlDecoder.parseManifestMetadataFromXml(manifestXml, packageName)
        } else {
            BinaryXmlDecoder.ManifestParsedInfo(emptyList(), emptySet(), false)
        }
        val iconBitmap = BundleArchiveFallbackReader.decodeBundleIcon(inputFile, maxSizePx = 128)
        val certs = extractSigningBlockCertInfos(baseFile).ifEmpty { extractJarFallbackCerts(baseFile) }
        val components = if (!manifestXml.isNullOrBlank()) {
            BinaryXmlDecoder.parseComponentsFromXml(context, manifestXml, packageName, parsedInfo.bootReceivers)
                .distinctBy { it.type to it.className }
        } else emptyList()
        val abis = splits.mapNotNull { split ->
            val lower = split.name.lowercase(Locale.US)
            when {
                "arm64_v8a" in lower || "arm64-v8a" in lower -> "arm64-v8a"
                "armeabi_v7a" in lower || "armeabi-v7a" in lower -> "armeabi-v7a"
                "x86_64" in lower -> "x86_64"
                "x86" in lower -> "x86"
                else -> null
            }
        }.distinct()
        val is32BitOnly = abis.isNotEmpty() && abis.none { it in BIT_64_ABIS } && abis.any { it in BIT_32_ABIS }
        val overview = AppTechnicalOverview(
            appName = bundleMeta?.appName ?: manifest?.appLabel ?: packageName,
            packageName = packageName,
            versionName = manifest?.versionName ?: bundleMeta?.versionName.orEmpty(),
            versionCode = manifest?.versionCode?.takeIf { it > 0L } ?: bundleMeta?.versionCode ?: 0L,
            minSdk = manifest?.minSdk?.takeIf { it > 0 } ?: bundleMeta?.minSdk ?: 0,
            targetSdk = manifest?.targetSdk?.takeIf { it > 0 } ?: bundleMeta?.targetSdk ?: 0,
            compileSdk = manifest?.compileSdk ?: 0,
            uid = 0,
            isSystemApp = false,
            isDebuggable = parsedInfo.isDebuggable,
            enabled = true,
            abis = abis,
            is32BitOnly = is32BitOnly,
            sourceDir = baseFile.path,
            dataDir = "",
            totalApkBytes = splits.sumOf { it.sizeBytes },
            firstInstallTime = 0L,
            lastUpdateTime = 0L,
            installerPackage = null,
            initiatingPackage = null,
            originatingPackage = null,
        )
        return ExternalApkLoadResult(
            uiState = AppInspectorUiState(
                isLoading = false,
                isExternalApk = true,
                apkIconBitmap = iconBitmap,
                overview = overview,
                splits = splits,
                certificates = certs,
                components = components,
                deepLinks = parsedInfo.deepLinks.distinctBy { it.activityName to it.uriPattern },
                manifestFlags = ManifestSecurityFlags(
                    isDebuggable = parsedInfo.isDebuggable,
                    allowBackup = parsedInfo.allowBackup,
                    usesCleartextTraffic = parsedInfo.usesCleartextTraffic,
                    isTestOnly = parsedInfo.isTestOnly,
                    hasNetworkSecurityConfig = parsedInfo.hasNetworkSecurityConfig,
                    extractNativeLibs = parsedInfo.extractNativeLibs,
                ),
                manifestXml = manifestXml,
            ),
            tempDir = sessionDir,
        )
    }

    private fun extractSigningBlockCertInfos(apkFile: File): List<CertificateInfo> {
        val rawCerts = ApkBinaryMetadataReader.extractSigningBlockCerts(apkFile)
        if (rawCerts.isEmpty()) return emptyList()
        val factory = runCatching { CertificateFactory.getInstance("X.509") }.getOrNull() ?: return emptyList()
        val hasLineage = rawCerts.size > 1
        return rawCerts.mapNotNull { raw ->
            runCatching {
                val cert = factory.generateCertificate(ByteArrayInputStream(raw)) as X509Certificate
                certToInfo(cert, raw, hasLineage)
            }.getOrNull()
        }
    }

    private fun certToInfo(cert: X509Certificate, raw: ByteArray, hasLineage: Boolean): CertificateInfo {
        val sha256 = AppInspectorLoader.digestHex("SHA-256", raw)
        val subject = cert.subjectX500Principal?.name.orEmpty()
        val issuer = cert.issuerX500Principal?.name.orEmpty()
        val isDebug = subject.contains("CN=Android Debug", ignoreCase = true) ||
            issuer.contains("CN=Android Debug", ignoreCase = true)
        return CertificateInfo(
            sha256 = sha256,
            sha1 = AppInspectorLoader.digestHex("SHA-1", raw),
            md5 = AppInspectorLoader.digestHex("MD5", raw),
            subject = subject,
            issuer = issuer,
            serialNumber = cert.serialNumber.toString(16).uppercase(Locale.US),
            sigAlgName = cert.sigAlgName.orEmpty(),
            validFromMillis = cert.notBefore?.time ?: 0L,
            validUntilMillis = cert.notAfter?.time ?: 0L,
            isDebugCert = isDebug,
            hasSigningLineage = hasLineage,
            isPlayStoreInstalled = false,
            communityVote = ApkTrustIntelStore.getSubmittedVote(sha256),
        )
    }

    private fun resolveSplitsFromFile(sessionDir: File, inputFile: File, displayName: String): List<SplitApkItem> {
        val isSingleApk = runCatching {
            ZipFile(inputFile).use { it.getEntry("AndroidManifest.xml") != null }
        }.getOrDefault(false)

        if (isSingleApk) {
            return listOf(
                SplitApkItem(
                    name = displayName,
                    path = inputFile.path,
                    sizeBytes = inputFile.length(),
                    category = SplitCategory.Base,
                )
            )
        }

        // Bundle archive (.apks / .xapk / .apkm / .zip): extract nested *.apk entries safely.
        val extracted = mutableListOf<File>()
        val canonicalRoot = sessionDir.canonicalPath + File.separator
        runCatching {
            ZipFile(inputFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || !entry.name.lowercase(Locale.US).endsWith(".apk")) continue
                    val safeName = sanitizeFileName(entry.name.substringAfterLast('/'))
                    val target = File(sessionDir, "split_${extracted.size}_$safeName")
                    if (!target.canonicalPath.startsWith(canonicalRoot)) continue
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
                    }
                    extracted.add(target)
                }
            }
        }
        if (extracted.isEmpty()) return emptyList()

        // Identify base APK: explicit "base.apk", or manifest without split= attribute, or largest APK.
        val baseFile = extracted.firstOrNull {
            it.name.lowercase(Locale.US).endsWith("_base.apk")
        } ?: extracted.firstOrNull { apk ->
            val xml = BinaryXmlDecoder.extractFromApk(apk) ?: return@firstOrNull false
            !BinaryXmlDecoder.parseManifestMetadataFromXml(xml, "").isSplitApk
        } ?: extracted.maxByOrNull { it.length() }!!

        return extracted.map { file ->
            val cleanName = file.name.substringAfter('_').substringAfter('_').ifBlank { file.name }
            val category = if (file.absolutePath == baseFile.absolutePath) {
                SplitCategory.Base
            } else {
                AppInspectorLoader.classifySplit(cleanName)
            }
            SplitApkItem(
                name = cleanName,
                path = file.path,
                sizeBytes = file.length(),
                category = category,
            )
        }.sortedBy { if (it.category == SplitCategory.Base) 0 else 1 }
    }

    private fun extractJarFallbackCerts(apkFile: File): List<CertificateInfo> {
        return runCatching {
            JarFile(apkFile, true).use { jar ->
                val seen = linkedMapOf<String, CertificateInfo>()
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                    jar.getInputStream(entry).use { it.readBytes() }
                    val certs = entry.certificates ?: continue
                    for (c in certs) {
                        val cert = c as? X509Certificate ?: continue
                        val raw = cert.encoded
                        val sha256 = AppInspectorLoader.digestHex("SHA-256", raw)
                        if (sha256 in seen) continue
                        val subject = cert.subjectX500Principal?.name.orEmpty()
                        val issuer = cert.issuerX500Principal?.name.orEmpty()
                        val isDebug = subject.contains("CN=Android Debug", ignoreCase = true) ||
                            issuer.contains("CN=Android Debug", ignoreCase = true)
                        seen[sha256] = CertificateInfo(
                            sha256 = sha256,
                            sha1 = AppInspectorLoader.digestHex("SHA-1", raw),
                            md5 = AppInspectorLoader.digestHex("MD5", raw),
                            subject = subject,
                            issuer = issuer,
                            serialNumber = cert.serialNumber.toString(16).uppercase(Locale.US),
                            sigAlgName = cert.sigAlgName.orEmpty(),
                            validFromMillis = cert.notBefore?.time ?: 0L,
                            validUntilMillis = cert.notAfter?.time ?: 0L,
                            isDebugCert = isDebug,
                            hasSigningLineage = false,
                            isPlayStoreInstalled = false,
                            communityVote = ApkTrustIntelStore.getSubmittedVote(sha256),
                        )
                    }
                    if (seen.isNotEmpty()) break
                }
                seen.values.toList()
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) return c.getString(0).orEmpty()
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "input.apk" }
}
